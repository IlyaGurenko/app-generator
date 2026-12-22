package ru.itone.illya4gurenko;


import com.sun.net.httpserver.HttpServer;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.handler.DbPopulateHandler;
import ru.itone.illya4gurenko.handler.ParametersHandler;
import ru.itone.illya4gurenko.metrics.MetricsHttpServer;
import ru.itone.illya4gurenko.metrics.MetricsRegistry;
import ru.itone.illya4gurenko.service.db.PostgresDataSourceManager;
import ru.itone.illya4gurenko.service.dispatcher.DispatcherSyncWorker;
import ru.itone.illya4gurenko.tracing.TracingHttpHandler;
import ru.itone.illya4gurenko.tracing.TracingRegistry;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Главная точка входа в приложение.
 * <p>
 * Считывает конфигурацию, поднимает встроенный
 * HTTP-сервер {@link HttpServer}, регистрирует обработчик маршрутов {@link ParametersHandler}
 * и начинает прослушивание входящих подключений.
 * </p>
 */
public class GenerateFilesApp extends Base {

    public static void main(String[] args) {
        new GenerateFilesApp().startServer();
    }

    public void startServer() {
        try {
            int port = config.getServerPort();
            String endpoint = config.getServerEndpointPost();
            String dbEndpoint = config.getDbEndpointPost();

            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext(endpoint, new TracingHttpHandler(new ParametersHandler(), "POST " + endpoint));
            server.createContext(dbEndpoint, new TracingHttpHandler(new DbPopulateHandler(), "POST " + dbEndpoint));
            server.setExecutor(null);

            PostgresDataSourceManager.getInstance().init();
            DispatcherSyncWorker.getInstance().start();

            MetricsHttpServer metricsServer = startMetricsServer();

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                DispatcherSyncWorker.getInstance().stop();
                PostgresDataSourceManager.getInstance().close();
                if (metricsServer != null) {
                    metricsServer.stop();
                }
                MetricsRegistry.getInstance().close();
                TracingRegistry.getInstance().close();
            }));

            server.start();

            info("server started on port {} with endpoint: {}", port, endpoint);
        } catch (Throwable e) {
            error("failed to start application", e);
            System.exit(1);
        }
    }

    /**
     * Поднимает отдельный management-сервер метрик на порту {@code generator.metrics.port}.
     * <p>
     * Метрики — вспомогательный контур: если порт занят, приложение продолжает работу,
     * а в лог уходит ошибка.
     * </p>
     *
     * @return запущенный сервер метрик или {@code null}, если поднять не удалось
     */
    private MetricsHttpServer startMetricsServer() {
        int metricsPort = config.getMetricsPort();

        try {
            MetricsHttpServer metricsServer = new MetricsHttpServer(metricsPort);
            metricsServer.start();
            return metricsServer;
        } catch (IOException e) {
            error("failed to start metrics server on port " + metricsPort, e);
            return null;
        }
    }
}
