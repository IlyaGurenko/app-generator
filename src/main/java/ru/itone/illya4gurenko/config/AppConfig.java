package ru.itone.illya4gurenko.config;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Синглтон-класс для управления конфигурацией приложения.
 * Загружает настройки из YAML-конфигурации {@code application.yaml} / {@code application.yml}.
 */
public class AppConfig {

    private static final AppConfig INSTANCE = new AppConfig();
    private final Properties properties = new Properties();

    private AppConfig() {
        //java -Dgenerator.file.property=./config/application.yaml \
        //     -Dgenerator.file.logback=./config/file-logback.xml \
        //     -jar build/libs/generator_mock_file-1.0-all.jar
        String externalPropPath = System.getProperty("generator-mock-files.file.property");
        boolean loadedExternal = false;

        if (externalPropPath != null && !externalPropPath.isBlank()) {
            Path path = Paths.get(externalPropPath);
            if (Files.exists(path)) {
                try (InputStream input = Files.newInputStream(path)) {
                    loadConfigStream(input, externalPropPath.endsWith(".properties"));
                    loadedExternal = true;
                    System.out.println("Loaded external application config from: " + path.toAbsolutePath());
                } catch (IOException e) {
                    System.err.println("Failed to load external config from: " + externalPropPath);
                }
            }
        }

        if (!loadedExternal) {
            boolean loadedClasspath = false;
            for (String resourceName : List.of("application.yaml", "application.yml")) {
                try (InputStream input = AppConfig.class.getClassLoader().getResourceAsStream(resourceName)) {
                    if (input != null) {
                        loadConfigStream(input, false);
                        loadedClasspath = true;
                        break;
                    }
                } catch (IOException e) {
                    throw new RuntimeException("error loading " + resourceName, e);
                }
            }
            if (!loadedClasspath) {
                System.err.println("application.yaml / application.yml not found in classpath");
            }
        }

        // sys-config-server перекрывает локальные файлы, но не System.getProperty (см. геттеры ниже).
        properties.putAll(ConfigServerBootstrap.load());

        String logPath = getProperty("generator-mock-files.files.log.file-path", "./logs/app.log");
        System.setProperty("dynamic.log.path", logPath);
    }

    private void loadConfigStream(InputStream input, boolean asProperties) throws IOException {
        if (asProperties) {
            properties.load(input);
            return;
        }
        Yaml yaml = new Yaml();
        for (Object document : yaml.loadAll(input)) {
            if (document instanceof Map<?, ?> map) {
                flattenMap("", map);
            }
        }
    }

    private void flattenMap(String prefix, Map<?, ?> source) {
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = prefix.isEmpty()
                    ? String.valueOf(entry.getKey())
                    : prefix + "." + entry.getKey();
            flattenValue(key, entry.getValue());
        }
    }

    private void flattenList(String prefix, List<?> list) {
        for (int i = 0; i < list.size(); i++) {
            flattenValue(prefix + "[" + i + "]", list.get(i));
        }
    }

    private void flattenValue(String key, Object value) {
        if (value instanceof Map<?, ?> nestedMap) {
            flattenMap(key, nestedMap);
        } else if (value instanceof List<?> nestedList) {
            flattenList(key, nestedList);
        } else {
            properties.setProperty(key, value == null ? "" : String.valueOf(value));
        }
    }

    public static AppConfig getInstance() {
        return INSTANCE;
    }

    public String getProperty(String key) {
        return properties.getProperty(key);
    }

    public String getProperty(String key, String defaultValue) {
        return properties.getProperty(key, defaultValue);
    }

    public int getServerPort() {
        return Integer.parseInt(getProperty("generator-mock-files.files.server.port", "8080"));
    }

    /**
     * Порт отдельного management-сервера метрик ({@code /actuator/prometheus}).
     */
    public int getMetricsPort() {
        return Integer.parseInt(getProperty("generator-mock-files.metrics.port", "8090"));
    }

    public String getServerEndpointPost() {
        return getProperty("generator-mock-files.files.server.endpoint.post", "/api/parametres");
    }

    public Path getFileOut() {
        String outPath = System.getProperty("file.out", getProperty("generator-mock-files.files.file.out", "./generated"));
        return Path.of(outPath);
    }

    public Charset getFileCharset() {
        return Charset.forName(getProperty("generator-mock-files.files.file.charset", "UTF-8"));
    }

    public String getFakerLocale() {
        return getProperty("generator-mock-files.files.faker.locale", "ru");
    }

    public String getCryptoKeyPath() {
        return System.getProperty("crypto.key", getProperty("generator-mock-files.files.crypto.key.path", "./config/secret.key"));
    }

    public String getLogbackConfigPath() {
        return System.getProperty("generator-mock-files.file.logback", getProperty("generator-mock-files.files.logback.config.path", "./config/file-logback.xml"));
    }

    public int getPercentageInvalid() {
        try {
            int prob = Integer.parseInt(getProperty("generator-mock-files.files.percentage.invalid", "0"));
            return Math.max(0, Math.min(100, prob));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public boolean isSendChunkedEnabled() {
        return Boolean.parseBoolean(getProperty("generator-mock-files.files.file.send.chunked.enabled", "false"));
    }

    public boolean isSendMultipartEnabled() {
        return Boolean.parseBoolean(getProperty("generator-mock-files.files.file.send.multipart.enabled", "false"));
    }

    public boolean isSendGrpcEnabled() {
        return Boolean.parseBoolean(getProperty("generator-mock-files.files.file.send.grpc.enabled", "false"));
    }


    public String getReceiverUrl() {
        return getProperty("generator-mock-files.files.receiver.url", "http://localhost:8082/api/upload/chunked");
    }

    public String getGrpcReceiverUrl() {
        return getProperty("generator-mock-files.files.grpc.receiver.url", "localhost:9090");
    }

    public String getDbUrl() {
        return getProperty("generator-mock-files.db.url", "jdbc:oracle:thin:@//localhost:1521/XE");
    }

    public String getDbUser() {
        return getProperty("generator-mock-files.db.user", "GRU");
    }

    public String getDbPassword() {
        return getProperty("generator-mock-files.db.password", "secret");
    }

    public String getDbEndpointPost() {
        return getProperty("generator-mock-files.db.endpoint.post", "/api/db/populate");
    }

    public String getPgUrl() {
        return getProperty("generator-mock-files.pg.url", "jdbc:postgresql://localhost:5432/itone_db");
    }

    public String getPgUser() {
        return getProperty("generator-mock-files.pg.user", "itone_user");
    }

    public String getPgPassword() {
        return getProperty("generator-mock-files.pg.password", "root");
    }

    public int getPgPoolMaxSize() {
        return Integer.parseInt(getProperty("generator-mock-files.pg.pool.max-size", "10"));
    }

    public int getPgPoolMinIdle() {
        return Integer.parseInt(getProperty("generator-mock-files.pg.pool.min-idle", "2"));
    }

    public String getDispatcherUrl() {
        return getProperty("generator-mock-files.dispatcher.url", "http://localhost:8085");
    }

    public String getDispatcherUsername() {
        return getProperty("generator-mock-files.dispatcher.username", "generate-files");
    }

    public String getDispatcherPassword() {
        return getProperty("generator-mock-files.dispatcher.password", "12345678");
    }

    public String getDispatcherTargetJdbcUrl() {
        return getProperty("generator-mock-files.dispatcher.target.jdbc-url", "jdbc:postgresql://postgres:5432/itone_db");
    }

    public String getDispatcherTargetType() {
        return getProperty("generator-mock-files.dispatcher.target.type", "POSTGRESQL");
    }

    public int getDispatcherBatchSize() {
        return Integer.parseInt(getProperty("generator-mock-files.dispatcher.batch-size", "500"));
    }

    public long getDispatcherPollIntervalMs() {
        return Long.parseLong(getProperty("generator-mock-files.dispatcher.poll-interval-ms", "3000"));
    }

    public int getDispatcherUnregisteredPercent() {
        return Integer.parseInt(getProperty("generator-mock-files.dispatcher.unregistered-percent", "5"));
    }

    public int getDispatcherInvalidUrlPercent() {
        return Integer.parseInt(getProperty("generator-mock-files.dispatcher.invalid-url-percent", "5"));
    }

    public String getDispatcherInvalidUrl() {
        return getProperty("generator-mock-files.dispatcher.invalid-url", "jdbc:postgresql://localhost:5999/fake_db");
    }

}