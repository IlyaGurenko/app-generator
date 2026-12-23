package ru.itone.illya4gurenko.handler;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.dto.ParametersRequestDto;
import ru.itone.illya4gurenko.exception.VisitorTypeException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * HTTP-обработчик POST-запросов для запуска асинхронной генерации банковских реестров.
 * Проверяет HTTP-метод, авторизацию и параметры тела запроса, затем ставит задачу в пул фоновых воркеров.
 */
public class ParametersHandler extends Base implements HttpHandler {

    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(1);

    private static final ExecutorService fileGenExecutor = Executors.newFixedThreadPool(10, r -> {
        Thread thread = new Thread(r);
        thread.setName("file-gen-worker-" + THREAD_COUNTER.getAndIncrement());
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Инициализирует обработчик HTTP-запросов генерации файлов.
     */
    public ParametersHandler() {
        info("ParametersHandler initialized");
    }

    /**
     * Обрабатывает входящий HTTP-запрос на генерацию файлов и запускает фоновую задачу через посетителя.
     */
    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String remoteAddress = exchange.getRemoteAddress().toString();
        String method = exchange.getRequestMethod();

        debug("Received HTTP request: method={}, client={}, uri={}", method, remoteAddress, exchange.getRequestURI());

        try {
            if (!"POST".equalsIgnoreCase(method)) {
                warn("Unsupported HTTP method={} from client={}, expected POST", method, remoteAddress);
                sendResponse(exchange, 405, "method not POST");
                return;
            }

            Headers headers = exchange.getRequestHeaders();
            String authUser = headers.getFirst("X-Auth-User");
            String authPasswordEncrypted = headers.getFirst("X-Auth-Password");

            if (!getAuthService().authorize(authUser, authPasswordEncrypted)) {
                warn("Unauthorized access attempt from client={}, user={}", remoteAddress, authUser);
                sendResponse(exchange, 401, "unauthorized access.");
                return;
            }

            ParametersRequestDto request;
            try (InputStream is = exchange.getRequestBody()) {
                request = objectMapper.readValue(is, ParametersRequestDto.class);
            } catch (JsonProcessingException e) {
                warn("Invalid JSON payload from client={}: {}", remoteAddress, e.getMessage());
                sendResponse(exchange, 400, "bad request:, invalid json");
                return;
            } catch (IOException e) {
                error("Error reading request body from client={}", remoteAddress, e);
                sendResponse(exchange, 400, "bad request: unread request body");
                return;
            }

            if (request == null || request.countFiles() <= 0 || request.countRecords() <= 0) {
                warn("Validation failed for client={}, request={}", remoteAddress, request);
                sendResponse(exchange, 400, "bad request: countFiles and countRecords must be better 0");
                return;
            }

            info("Accepted file generation request: client={}, bank={}, files={}, records={}",
                    remoteAddress, request.codeBank(), request.countFiles(), request.countRecords());

            fileGenExecutor.submit(() -> {
                try {
                    debug("Starting background file generation task for client={}", remoteAddress);
                    getEnrollVisitor().visit(request);
                    info("Background file generation finished successfully for client={}", remoteAddress);
                } catch (VisitorTypeException e) {
                    error("Invalid object type passed to visitor", e);
                } catch (Exception e) {
                    error("Background file generation failed for client={}", remoteAddress, e);
                }
            });

            sendResponse(exchange, 200, "request accepted, file generation started.");
            info("Processed file generation request from client={}, HTTP 200 sent", remoteAddress);

        } catch (Exception e) {
            error("Unexpected internal error processing request from client={}", remoteAddress, e);
            sendResponse(exchange, 500, "internal server error");
        }
    }

    /**
     * Отправляет клиенту текстовый HTTP-ответ с указанным статус-кодом в кодировке UTF-8.
     */
    private void sendResponse(HttpExchange exchange, int statusCode, String responseText) throws IOException {
        byte[] bytes = responseText.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
