package ru.itone.illya4gurenko.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Синглтон для управления конфигурацией приложения.
 * Загружает настройки из внешнего файла, classpath-конфигурации YAML и sys-config-server.
 */
public class AppConfig {

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);
    private static final AppConfig INSTANCE = new AppConfig();
    private final Properties properties = new Properties();

    /**
     * Загружает конфигурацию из внешнего файла или classpath, применяет переопределения
     * из sys-config-server и инициализирует системные свойства путей логирования.
     */
    private AppConfig() {
        String externalPropPath = System.getProperty("app-generator.file.property");
        boolean loadedExternal = false;

        if (externalPropPath != null && !externalPropPath.isBlank()) {
            Path path = Paths.get(externalPropPath);
            if (Files.exists(path)) {
                try (InputStream input = Files.newInputStream(path)) {
                    loadConfigStream(input, externalPropPath.endsWith(".properties"));
                    loadedExternal = true;
                    log.info("Loaded external application config from path={}", path.toAbsolutePath());
                } catch (IOException e) {
                    log.error("Failed to load external config from path={}", externalPropPath, e);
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
                    throw new RuntimeException("Error loading " + resourceName, e);
                }
            }
            if (!loadedClasspath) {
                log.warn("Configuration file application.yaml or application.yml not found in classpath");
            }
        }

        // sys-config-server перекрывает локальные файлы, но не System.getProperty (см. геттеры ниже).
        properties.putAll(ConfigServerBootstrap.load());

        initLogPathProperties();
    }

    /**
     * Настраивает системные свойства каталога и файла логов для конфигурации Logback.
     */
    private void initLogPathProperties() {
        String configuredLogDir = getProperty("app-generator.dynamic.log.path");
        String logFilePath = getProperty("app-generator.files.log.file-path", "./logs/app.log");
        String logDir;
        String resolvedLogFile;

        if (configuredLogDir != null && !configuredLogDir.isBlank()) {
            logDir = configuredLogDir.replace('\\', '/');
            resolvedLogFile = logFilePath;
        } else if (logFilePath.endsWith(".log")) {
            Path parent = Paths.get(logFilePath).getParent();
            logDir = parent != null ? parent.toString().replace('\\', '/') : "./logs";
            resolvedLogFile = logFilePath;
        } else {
            logDir = logFilePath.replace('\\', '/');
            resolvedLogFile = logDir + "/app.log";
        }

        if (System.getProperty("app-generator.dynamic.log.path") == null) {
            System.setProperty("app-generator.dynamic.log.path", logDir);
        }
        if (System.getProperty("dynamic.log.path") == null) {
            System.setProperty("dynamic.log.path", resolvedLogFile);
        }
    }

    /**
     * Считывает поток конфигурации в формате properties или YAML.
     */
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

    /**
     * Преобразует вложенную карту YAML в плоские ключи свойств через точку.
     */
    private void flattenMap(String prefix, Map<?, ?> source) {
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = prefix.isEmpty()
                    ? String.valueOf(entry.getKey())
                    : prefix + "." + entry.getKey();
            flattenValue(key, entry.getValue());
        }
    }

    /**
     * Преобразует список YAML в плоские индексированные ключи свойств.
     */
    private void flattenList(String prefix, List<?> list) {
        for (int i = 0; i < list.size(); i++) {
            flattenValue(prefix + "[" + i + "]", list.get(i));
        }
    }

    /**
     * Рекурсивно разворачивает значение узла YAML и сохраняет скалярное свойство.
     */
    private void flattenValue(String key, Object value) {
        if (value instanceof Map<?, ?> nestedMap) {
            flattenMap(key, nestedMap);
        } else if (value instanceof List<?> nestedList) {
            flattenList(key, nestedList);
        } else {
            properties.setProperty(key, value == null ? "" : String.valueOf(value));
        }
    }

    /**
     * Возвращает единственный экземпляр конфигурации приложения.
     */
    public static AppConfig getInstance() {
        return INSTANCE;
    }

    /**
     * Возвращает значение свойства по ключу или {@code null}, если свойство не задано.
     */
    public String getProperty(String key) {
        return properties.getProperty(key);
    }

    /**
     * Возвращает значение свойства по ключу или значение по умолчанию.
     */
    public String getProperty(String key, String defaultValue) {
        return properties.getProperty(key, defaultValue);
    }

    /**
     * Возвращает порт встроенного HTTP-сервера прикладного API.
     */
    public int getServerPort() {
        return Integer.parseInt(getProperty("app-generator.files.server.port", "8080"));
    }

    /**
     * Возвращает порт отдельного management-сервера метрик ({@code /actuator/prometheus}).
     */
    public int getMetricsPort() {
        return Integer.parseInt(getProperty("app-generator.metrics.port", "8090"));
    }

    /**
     * Возвращает путь HTTP-эндпоинта для запуска генерации файлов.
     */
    public String getServerEndpointPost() {
        return getProperty("app-generator.files.server.endpoint.post", "/api/parametres");
    }

    /**
     * Возвращает каталог сохранения сгенерированных файлов.
     */
    public Path getFileOut() {
        String outPath = System.getProperty("file.out", getProperty("app-generator.files.file.out", "./generated"));
        return Path.of(outPath);
    }

    /**
     * Возвращает кодировку записываемых и отправляемых файлов.
     */
    public Charset getFileCharset() {
        return Charset.forName(getProperty("app-generator.files.file.charset", "UTF-8"));
    }

    /**
     * Возвращает локаль генератора тестовых данных Faker.
     */
    public String getFakerLocale() {
        return getProperty("app-generator.files.faker.locale", "ru");
    }

    /**
     * Возвращает путь к файлу с секретным ключом AES.
     */
    public String getCryptoKeyPath() {
        return System.getProperty("crypto.key", getProperty("app-generator.files.crypto.key.path", "./config/secret.key"));
    }

    /**
     * Возвращает путь к внешнему конфигурационному файлу Logback.
     */
    public String getLogbackConfigPath() {
        return System.getProperty("app-generator.file.logback", getProperty("app-generator.files.logback.config.path", "./config/file-logback.xml"));
    }

    /**
     * Возвращает процент генерации намеренно повреждённых файлов в диапазоне от 0 до 100.
     */
    public int getPercentageInvalid() {
        try {
            int prob = Integer.parseInt(getProperty("app-generator.files.percentage.invalid", "0"));
            return Math.max(0, Math.min(100, prob));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Проверяет, включена ли отправка файлов по протоколу HTTP Chunked.
     */
    public boolean isSendChunkedEnabled() {
        return Boolean.parseBoolean(getProperty("app-generator.files.file.send.chunked.enabled", "false"));
    }

    /**
     * Проверяет, включена ли отправка файлов по протоколу HTTP Multipart.
     */
    public boolean isSendMultipartEnabled() {
        return Boolean.parseBoolean(getProperty("app-generator.files.file.send.multipart.enabled", "false"));
    }

    /**
     * Проверяет, включена ли потоковая отправка файлов по протоколу gRPC.
     */
    public boolean isSendGrpcEnabled() {
        return Boolean.parseBoolean(getProperty("app-generator.files.file.send.grpc.enabled", "false"));
    }

    /**
     * Возвращает URL HTTP-приёмника сгенерированных файлов.
     */
    public String getReceiverUrl() {
        return getProperty("app-generator.files.receiver.url", "http://localhost:8082/api/upload/chunked");
    }

    /**
     * Возвращает адрес gRPC-приёмника сгенерированных файлов.
     */
    public String getGrpcReceiverUrl() {
        return getProperty("app-generator.files.grpc.receiver.url", "localhost:9090");
    }

    /**
     * Возвращает JDBC URL базы данных Oracle.
     */
    public String getDbUrl() {
        return getProperty("app-generator.db.url", "jdbc:oracle:thin:@//localhost:1521/XE");
    }

    /**
     * Возвращает имя пользователя базы данных Oracle.
     */
    public String getDbUser() {
        return getProperty("app-generator.db.user", "GRU");
    }

    /**
     * Возвращает пароль пользователя базы данных Oracle.
     */
    public String getDbPassword() {
        return getProperty("app-generator.db.password", "secret");
    }

    /**
     * Возвращает путь HTTP-эндпоинта прямой загрузки записей в Oracle.
     */
    public String getDbEndpointPost() {
        return getProperty("app-generator.db.endpoint.post", "/api/db/populate");
    }

    /**
     * Возвращает JDBC URL базы данных PostgreSQL.
     */
    public String getPgUrl() {
        return getProperty("app-generator.pg.url", "jdbc:postgresql://localhost:5432/itone_db");
    }

    /**
     * Возвращает имя пользователя базы данных PostgreSQL.
     */
    public String getPgUser() {
        return getProperty("app-generator.pg.user", "itone_user");
    }

    /**
     * Возвращает пароль пользователя базы данных PostgreSQL.
     */
    public String getPgPassword() {
        return getProperty("app-generator.pg.password", "root");
    }

    /**
     * Возвращает максимальный размер пула соединений PostgreSQL.
     */
    public int getPgPoolMaxSize() {
        return Integer.parseInt(getProperty("app-generator.pg.pool.max-size", "10"));
    }

    /**
     * Возвращает минимальное число простаивающих соединений пула PostgreSQL.
     */
    public int getPgPoolMinIdle() {
        return Integer.parseInt(getProperty("app-generator.pg.pool.min-idle", "2"));
    }

    /**
     * Возвращает базовый URL сервиса {@code app-dispatcher}.
     */
    public String getDispatcherUrl() {
        return getProperty("app-generator.dispatcher.url", "http://localhost:8085");
    }

    /**
     * Возвращает имя пользователя для Basic-авторизации в {@code app-dispatcher}.
     */
    public String getDispatcherUsername() {
        return getProperty("app-generator.dispatcher.username", "generate-files");
    }

    /**
     * Возвращает пароль для Basic-авторизации в {@code app-dispatcher}.
     */
    public String getDispatcherPassword() {
        return getProperty("app-generator.dispatcher.password", "12345678");
    }

    /**
     * Возвращает целевой JDBC URL, регистрируемый в {@code app-dispatcher}.
     */
    public String getDispatcherTargetJdbcUrl() {
        return getProperty("app-generator.dispatcher.target.jdbc-url", "jdbc:postgresql://postgres:5432/itone_db");
    }

    /**
     * Возвращает тип целевого источника данных для регистрации в {@code app-dispatcher}.
     */
    public String getDispatcherTargetType() {
        return getProperty("app-generator.dispatcher.target.type", "POSTGRESQL");
    }

    /**
     * Возвращает размер пачки счетов, отправляемой за один запрос в {@code app-dispatcher}.
     */
    public int getDispatcherBatchSize() {
        return Integer.parseInt(getProperty("app-generator.dispatcher.batch-size", "500"));
    }

    /**
     * Возвращает интервал опроса очереди незарегистрированных счетов в миллисекундах.
     */
    public long getDispatcherPollIntervalMs() {
        return Long.parseLong(getProperty("app-generator.dispatcher.poll-interval-ms", "3000"));
    }

    /**
     * Возвращает процент счетов, намеренно пропускаемых при регистрации в {@code app-dispatcher}.
     */
    public int getDispatcherUnregisteredPercent() {
        return Integer.parseInt(getProperty("app-generator.dispatcher.unregistered-percent", "5"));
    }

    /**
     * Возвращает процент счетов, регистрируемых с заведомо недоступным JDBC URL.
     */
    public int getDispatcherInvalidUrlPercent() {
        return Integer.parseInt(getProperty("app-generator.dispatcher.invalid-url-percent", "5"));
    }

    /**
     * Возвращает заведомо недоступный JDBC URL для негативных тестовых сценариев маршрутизации.
     */
    public String getDispatcherInvalidUrl() {
        return getProperty("app-generator.dispatcher.invalid-url", "jdbc:postgresql://localhost:5999/fake_db");
    }
}
