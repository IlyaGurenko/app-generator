package ru.itone.illya4gurenko.service.dispatcher;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.itone.illya4gurenko.dto.DispatcherRegisterRequestDto;
import ru.itone.illya4gurenko.dto.DispatcherTargetDto;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты DispatcherClient")
class DispatcherClientTest {

    private HttpServer mockServer;
    private final int port = 8095;
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        mockServer = HttpServer.create(new InetSocketAddress(port), 0);
        mockServer.createContext("/register-account", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"batchUuid\":\"550e8400-e29b-41d4-a716-446655440000\",\"status\":\"ACCEPTED\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        mockServer.createContext("/check-register/", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] resp = "{\"batchUuid\":\"550e8400-e29b-41d4-a716-446655440000\",\"status\":\"COMPLETED\",\"errorMessage\":null}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        mockServer.start();
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop(0);
        }
    }

    @Test
    @DisplayName("Отправка JSON и Basic Auth на POST /register-account")
    void testRegisterAccount() throws Exception {
        DispatcherClient client = DispatcherClient.getInstance();
        UUID batchUuid = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

        DispatcherRegisterRequestDto dto = new DispatcherRegisterRequestDto(
                batchUuid,
                "generate_files",
                OffsetDateTime.now(),
                List.of(new DispatcherTargetDto(
                        "jdbc:postgresql://localhost:5432/itone_db",
                        "POSTGRESQL",
                        List.of("40817810099910004312")
                ))
        );

        String json = client.serializeRequest(dto);
        HttpResponse<String> response = client.registerAccount("http://localhost:" + port, json);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("ACCEPTED"));
        assertTrue(lastAuthHeader.get().startsWith("Basic "));
        assertTrue(lastBody.get().contains("generate_files"));
        assertTrue(lastBody.get().contains("40817810099910004312"));
    }

    @Test
    @DisplayName("Получение статуса регистрации с Basic Auth на GET /check-register/{uuid}")
    void testCheckRegister() throws Exception {
        DispatcherClient client = DispatcherClient.getInstance();
        UUID batchUuid = UUID.fromString("550e8400-e29b-41d4-a716-446655440000");

        HttpResponse<String> response = client.checkRegister("http://localhost:" + port, batchUuid);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("COMPLETED"));
        assertTrue(lastAuthHeader.get().startsWith("Basic "));
    }
}
