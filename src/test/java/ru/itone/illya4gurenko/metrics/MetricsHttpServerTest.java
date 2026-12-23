package ru.itone.illya4gurenko.metrics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Тесты MetricsHttpServer")
class MetricsHttpServerTest {

    /**
     * management-сервер должен отдавать валидный Prometheus-текст с JVM-метриками.
     */
    @Test
    @DisplayName("Отдача Prometheus-метрик JVM на management-порту")
    void shouldExposePrometheusMetricsOnManagementPort() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }

        MetricsHttpServer server = new MetricsHttpServer(port);
        server.start();

        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + MetricsHttpServer.METRICS_PATH))
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            assertEquals(200, response.statusCode());
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("text/plain"));
            assertTrue(response.body().contains("jvm_memory_used_bytes"),
                    "expected JVM memory metrics in /actuator/prometheus output");
        } finally {
            server.stop();
        }
    }
}
