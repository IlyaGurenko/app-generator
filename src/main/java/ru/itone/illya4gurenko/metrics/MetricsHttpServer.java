package ru.itone.illya4gurenko.metrics;

import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * Отдельный management-сервер метрик.
 * <p>
 * Бизнес-API остаётся на порту 8080, а метрики отдаются на 8090 по пути
 * {@code /actuator/prometheus} — это изолирует служебный трафик от прикладного.
 * </p>
 */
public final class MetricsHttpServer {

    private static final Logger log = LoggerFactory.getLogger(MetricsHttpServer.class);

    public static final String METRICS_PATH = "/actuator/prometheus";
    private static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    private final HttpServer server;
    private final int port;

    /**
     * Создаёт сервер метрик (без запуска).
     *
     * @param port порт management-сервера
     */
    public MetricsHttpServer(int port) throws IOException {
        this.port = port;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);

        this.server.createContext(METRICS_PATH, exchange -> {
            byte[] body = MetricsRegistry.getInstance().scrape().getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
            exchange.sendResponseHeaders(200, body.length);

            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        this.server.setExecutor(Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "metrics-http");
            thread.setDaemon(true);
            return thread;
        }));
    }

    /**
     * Запускает сервер.
     */
    public void start() {
        server.start();
        log.info("metrics server started on port {} (path {})", port, METRICS_PATH);
    }

    /**
     * Останавливает сервер.
     */
    public void stop() {
        server.stop(0);
        log.info("metrics server stopped");
    }
}
