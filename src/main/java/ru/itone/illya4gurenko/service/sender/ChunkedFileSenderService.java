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
 * Сервис прямой отправки содержимого файла по протоколу HTTP с использованием стандартного {@link HttpClient}.
 * Передаёт файл в теле POST-запроса с типом {@code text/plain}.
 */
public class ChunkedFileSenderService extends Base implements FileSender {

    private static final ChunkedFileSenderService INSTANCE = new ChunkedFileSenderService();

    private final HttpClient httpClient;

    /**
     * Инициализирует HTTP/1.1 клиент с таймаутом установления соединения.
     */
    private ChunkedFileSenderService() {
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    /**
     * Возвращает единственный экземпляр сервиса отправки файлов по HTTP Chunked.
     */
    public static ChunkedFileSenderService getInstance() {
        return INSTANCE;
    }

    /**
     * Отправляет содержимое файла на удалённый HTTP-сервер в теле POST-запроса.
     */
    @Override
    public void sendFile(Path filePath, String targetUrl) throws IOException {
        info("Starting HTTP chunked transfer: file={}, targetUrl={}", filePath.getFileName(), targetUrl);

        if (!Files.exists(filePath)) {
            error("File not found for HTTP chunked transfer: path={}", filePath);
            throw new IOException("File not found: " + filePath);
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
                    .POST(HttpRequest.BodyPublishers.ofFile(filePath));
            tracing.currentTraceHeaders().forEach(requestBuilder::header);
            HttpRequest request = requestBuilder.build();

            debug("Sending HTTP chunked request for file={}", filePath.getFileName());

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            span.setAttribute("http.response.status_code", response.statusCode());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                info("File transmitted via HTTP chunked: file={}, sizeBytes={}, status={}",
                        filePath.getFileName(), Files.size(filePath), response.statusCode());
            } else {
                error("Failed to send file via HTTP chunked: file={}, status={}, response={}",
                        filePath.getFileName(), response.statusCode(), response.body());
                span.setStatus(StatusCode.ERROR, "HTTP " + response.statusCode());
                throw new IOException("Remote server returned HTTP status: " + response.statusCode());
            }

        } catch (InterruptedException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : "interrupted");
            Thread.currentThread().interrupt();
            error("HTTP chunked transfer interrupted: file={}", filePath.getFileName(), e);
            throw new IOException("Transfer interrupted", e);
        } catch (Exception e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            error("HTTP chunked transfer failed: file={}", filePath.getFileName(), e);
            throw new IOException("Chunked transfer error", e);
        } finally {
            span.end();
        }
    }
}
