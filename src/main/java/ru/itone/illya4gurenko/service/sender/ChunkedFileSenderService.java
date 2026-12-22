package ru.itone.illya4gurenko.service.sender;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.tracing.TracingRegistry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Сервис прямой отправки сырого содержимого файла по протоколу HTTP (Raw POST / Chunked Transfer Encoding).
 * <p>
 * Реализован на базе стандартного нативного {@link HttpClient}.
 * Передает файл в открытом текстовом формате {@code text/plain}.
 * </p>
 */
public class ChunkedFileSenderService extends Base implements FileSender{

    private static final ChunkedFileSenderService INSTANCE = new ChunkedFileSenderService();

    private final HttpClient httpClient;

    private ChunkedFileSenderService() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public static ChunkedFileSenderService getInstance() {
        return INSTANCE;
    }

    /**
     * Отправляет сырое содержимое файла на HTTP-сервер.
     *
     * @param filePath  Путь к передаваемому файлу
     * @param targetUrl Целевой URL веб-сервера
     * @throws IOException При ошибках ввода-вывода или неверных HTTP-статусах ответа
     */
    @Override
    public void sendFile(Path filePath, String targetUrl) throws IOException {
        info("starting chunked file transfer for: {} to URL: {}", filePath.getFileName(), targetUrl);

        if (!Files.exists(filePath)) {
            error("file not found for chunked transfer: {}", filePath);
            throw new IOException("file not found: " + filePath);
        }

        TracingRegistry tracing = TracingRegistry.getInstance();
        Span span = tracing.tracer().spanBuilder("POST " + targetUrl)
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("http.request.method", "POST")
                .setAttribute("url.full", targetUrl)
                .startSpan();

        try (Scope ignored = span.makeCurrent()) {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .header("Content-Type", "text/plain; charset=" + config.getFileCharset().name())
                    .header("X-File-Name", filePath.getFileName().toString())
                    //chunking
                    .POST(HttpRequest.BodyPublishers.ofFile(filePath));
            tracing.currentTraceHeaders().forEach(requestBuilder::header);
            HttpRequest request = requestBuilder.build();

            debug("Sending HTTP request for file: {}", filePath.getFileName());

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            span.setAttribute("http.response.status_code", response.statusCode());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                info("File {} successfully transmitted ({} bytes). Server Status: {}",
                        filePath.getFileName(), Files.size(filePath), response.statusCode());
            } else {
                error("Failed to send file {}. Status: {}, Response: {}",
                        filePath.getFileName(), response.statusCode(), response.body());
                span.setStatus(StatusCode.ERROR, "HTTP " + response.statusCode());
                throw new IOException("Remote server returned HTTP status: " + response.statusCode());
            }

        } catch (InterruptedException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : "interrupted");
            Thread.currentThread().interrupt();
            error("Chunked file transfer interrupted for file: {}", filePath.getFileName(), e);
            throw new IOException("Transfer interrupted", e);
        } catch (Exception e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            error("Error during chunked file transfer for file: {}", filePath.getFileName(), e);
            throw new IOException("Chunked transfer error", e);
        } finally {
            span.end();
        }
    }
}