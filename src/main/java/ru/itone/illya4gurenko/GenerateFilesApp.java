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
 * Главная точка входа в приложение {@code app-generator}.
 * Инициализирует HTTP-сервер, пул PostgreSQL, фоновый синхронизатор с диспетчером и сервер метрик.
 */
public class GenerateFilesApp extends Base {

    /**
     * Запускает приложение и поднимает встроенный HTTP-сервер.
     */
    public static void main(String[] args) {
        new GenerateFilesApp().startServer();
    }

    /**
     * Настраивает маршруты HTTP-сервера, запускает инфраструктурные компоненты и регистрирует shutdown hook.
     */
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

            info("HTTP server started on port={} with endpoint={}", port, endpoint);
        } catch (Throwable e) {
            error("Failed to start application", e);
            System.exit(1);
        }
    }

    /**
     * Поднимает отдельный management-сервер метрик на порту {@code app-generator.metrics.port}.
     * При ошибке запуска логирует проблему и позволяет основному приложению продолжить работу.
     */
    private MetricsHttpServer startMetricsServer() {
        int metricsPort = config.getMetricsPort();

        try {
            MetricsHttpServer metricsServer = new MetricsHttpServer(metricsPort);
            metricsServer.start();
            return metricsServer;
        } catch (IOException e) {
            error("Failed to start metrics server on port={}", metricsPort, e);
            return null;
        }
    }
}
