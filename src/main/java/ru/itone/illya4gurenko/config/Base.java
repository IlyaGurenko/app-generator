package ru.itone.illya4gurenko.config;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.itone.illya4gurenko.security.AESCryptoService;
import ru.itone.illya4gurenko.security.AuthService;
import ru.itone.illya4gurenko.service.db.AccountDispatcherDao;
import ru.itone.illya4gurenko.service.db.DatabaseService;
import ru.itone.illya4gurenko.service.generator.DataFakerGeneratorService;
import ru.itone.illya4gurenko.service.generator.DataGenerator;
import ru.itone.illya4gurenko.service.generator.GenerateEnrollVisitor;
import ru.itone.illya4gurenko.service.generator.Visitor;
import ru.itone.illya4gurenko.service.sender.ApacheMultipartSenderService;
import ru.itone.illya4gurenko.service.sender.ChunkedFileSenderService;
import ru.itone.illya4gurenko.service.sender.StreamGrpcSenderService;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Базовый абстрактный класс приложения.
 * Предоставляет сервисам и обработчикам единый доступ к конфигурации, логгеру, JSON-мапперу и синглтонам сервисов.
 */
public abstract class Base {

    protected static final AppConfig config = AppConfig.getInstance();
    protected static final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule());
    private static final Logger logger = initLogger();

    /**
     * Инициализирует конфигурацию Logback из внешнего XML-файла.
     * При его отсутствии или ошибке загрузки выполняет откат к встроенному ресурсу {@code /file-logback.xml}.
     */
    private static Logger initLogger() {
        LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
        String logbackPath = config.getLogbackConfigPath();

        if (logbackPath != null && !logbackPath.isBlank()) {
            Path path = Paths.get(logbackPath);
            if (Files.exists(path)) {
                try (InputStream fileConfigLogger = Files.newInputStream(path)) {
                    loggerContext.reset();
                    JoranConfigurator configurator = new JoranConfigurator();
                    configurator.setContext(loggerContext);
                    configurator.doConfigure(fileConfigLogger);
                    return LoggerFactory.getLogger(Base.class);
                } catch (Exception e) {
                    System.err.println("Failed to load external Logback config: " + e.getMessage());
                }
            }
        }
        return defaultInitLogger(loggerContext);
    }

    /**
     * Загружает резервную конфигурацию Logback из classpath-ресурса {@code /file-logback.xml}.
     */
    private static Logger defaultInitLogger(LoggerContext loggerContext) {
        try (InputStream resourceConfigLogger = Base.class.getResourceAsStream("/file-logback.xml")) {
            if (resourceConfigLogger != null) {
                loggerContext.reset();
                JoranConfigurator configurator = new JoranConfigurator();
                configurator.setContext(loggerContext);
                configurator.doConfigure(resourceConfigLogger);
            }
        } catch (Exception ex) {
            System.err.println("Failed to initialize default Logback configuration: " + ex.getMessage());
        }
        return LoggerFactory.getLogger(Base.class);
    }

    /**
     * Возвращает экземпляр конфигурации приложения.
     */
    public static AppConfig getConfig() {
        return config;
    }

    /**
     * Возвращает сервис симметричного шифрования AES.
     */
    public static AESCryptoService getCryptoService() {
        return AESCryptoService.getInstance();
    }

    /**
     * Возвращает сервис аутентификации и авторизации клиентов.
     */
    public static AuthService getAuthService() {
        return AuthService.getInstance();
    }

    /**
     * Возвращает генератор тестовых данных клиентов и записей БД.
     */
    public static DataGenerator getDataGenerator() {
        return DataFakerGeneratorService.getInstance();
    }

    /**
     * Возвращает сервис отправки файлов по HTTP Chunked.
     */
    public static ChunkedFileSenderService getChunkedFileSenderService() {
        return ChunkedFileSenderService.getInstance();
    }

    /**
     * Возвращает сервис отправки файлов по HTTP Multipart.
     */
    public static ApacheMultipartSenderService getMultipartSenderService() {
        return ApacheMultipartSenderService.getInstance();
    }

    /**
     * Возвращает сервис потоковой отправки файлов по gRPC.
     */
    public static StreamGrpcSenderService getGrpcSenderService() {
        return StreamGrpcSenderService.getInstance();
    }

    /**
     * Возвращает посетителя, выполняющего генерацию и отправку реестров.
     */
    public static Visitor getEnrollVisitor() {
        return GenerateEnrollVisitor.getInstance();
    }

    /**
     * Возвращает сервис пакетной записи данных в базу данных Oracle.
     */
    public static DatabaseService getDatabaseService() {
        return DatabaseService.getInstance();
    }

    /**
     * Возвращает DAO для работы с таблицами счетов и журналом диспетчера в PostgreSQL.
     */
    public static AccountDispatcherDao getAccountDispatcherDao() {
        return AccountDispatcherDao.getInstance();
    }

    /**
     * Записывает информационное сообщение с параметрами в лог.
     */
    public void info(String message, Object... obj) {
        logger.info(message, obj);
    }

    /**
     * Записывает информационное сообщение в лог.
     */
    public void info(String message) {
        logger.info(message);
    }

    /**
     * Записывает отладочное сообщение с параметрами в лог.
     */
    public void debug(String message, Object... obj) {
        logger.debug(message, obj);
    }

    /**
     * Записывает предупреждение с параметрами в лог.
     */
    public void warn(String message, Object... obj) {
        logger.warn(message, obj);
    }

    /**
     * Записывает сообщение об ошибке вместе с исключением в лог.
     */
    public void error(String message, Throwable t) {
        logger.error(message, t);
    }

    /**
     * Записывает сообщение об ошибке с параметрами в лог.
     */
    public void error(String message, Object... obj) {
        logger.error(message, obj);
    }
}
