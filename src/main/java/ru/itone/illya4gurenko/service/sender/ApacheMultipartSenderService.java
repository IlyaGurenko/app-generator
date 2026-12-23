package ru.itone.illya4gurenko.service.sender;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.tracing.TracingRegistry;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Сервис отправки файлов по HTTP в формате {@code multipart/form-data} на базе Apache HttpClient 5.
 * Передаёт файл потоково с диска без загрузки всего содержимого в память.
 */
public class ApacheMultipartSenderService extends Base implements FileSender {

    private static final ApacheMultipartSenderService INSTANCE = new ApacheMultipartSenderService();

    private final CloseableHttpClient httpClient;

    /**
     * Инициализирует стандартный экземпляр {@link CloseableHttpClient} для отправки файлов.
     */
    private ApacheMultipartSenderService() {
        this.httpClient = HttpClients.createDefault();
    }

    /**
     * Возвращает единственный экземпляр сервиса отправки файлов по HTTP Multipart.
     */
    public static ApacheMultipartSenderService getInstance() {
        return INSTANCE;
    }

    /**
     * Отправляет указанный файл на удалённый HTTP-сервер в формате {@code multipart/form-data}.
     */
    @Override
    public void sendFile(Path filePath, String targetUrl) throws IOException {
        String fileName = filePath.getFileName().toString();
        File file = filePath.toFile();

        long fileSize = file.length();
        info("Starting HTTP multipart transfer: file={}, sizeBytes={}", fileName, fileSize);

        if (fileSize == 0) {
            warn("File has zero size: file={}", fileName);
        }

        if (!file.exists()) {
            error("File not found for HTTP multipart transfer: path={}", filePath);
            throw new IOException("File not found: " + filePath);
        }

        TracingRegistry tracing = TracingRegistry.getInstance();
        Span span = tracing.tracer().spanBuilder("POST " + targetUrl)
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute("http.request.method", "POST")
                .setAttribute("url.full", targetUrl)
                .startSpan();

        try (Scope ignored = span.makeCurrent()) {
            HttpPost uploadFile = new HttpPost(targetUrl);
            tracing.currentTraceHeaders().forEach(uploadFile::setHeader);

            ContentType fileContentType = ContentType.create("text/plain", config.getFileCharset());

            HttpEntity multipart = MultipartEntityBuilder.create()
                    .addTextBody("title", "Bank Client Registry", ContentType.MULTIPART_FORM_DATA)
                    .addBinaryBody("file", file, fileContentType, fileName)
                    .build();

            uploadFile.setEntity(multipart);
            debug("Sending HTTP multipart request to url={}", targetUrl);

            try (CloseableHttpResponse response = httpClient.execute(uploadFile)) {
                int statusCode = response.getCode();
                span.setAttribute("http.response.status_code", statusCode);

                String responseString = "";
                HttpEntity responseEntity = response.getEntity();
                if (responseEntity != null) {
                    responseString = EntityUtils.toString(responseEntity);
                }

                if (statusCode >= 200 && statusCode < 300) {
                    info("File transmitted via HTTP multipart: file={}, status={}, response={}",
                            fileName, statusCode, responseString);
                } else {
                    error("Failed to send file via HTTP multipart: file={}, status={}, response={}",
                            fileName, statusCode, responseString);
                    span.setStatus(StatusCode.ERROR, "HTTP " + statusCode);
                    throw new IOException("Remote server returned HTTP status: " + statusCode);
                }
            } catch (Exception e) {
                span.recordException(e);
                span.setStatus(StatusCode.ERROR, e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                error("HTTP multipart transfer failed: file={}", fileName, e);
                throw new IOException("Multipart transfer error", e);
            }
        } finally {
            span.end();
        }
    }
}
