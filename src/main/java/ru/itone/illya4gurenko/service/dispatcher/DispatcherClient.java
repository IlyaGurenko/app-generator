package ru.itone.illya4gurenko.service.dispatcher;

import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.dto.DispatcherRegisterRequestDto;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * HTTP-клиент для взаимодействия с сервисом маршрутизации {@code app-dispatcher}.
 */
public class DispatcherClient extends Base {

    private static final DispatcherClient INSTANCE = new DispatcherClient();

    private final HttpClient httpClient;

    /**
     * Инициализирует встроенный {@link HttpClient} с таймаутом установления соединения.
     */
    private DispatcherClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Возвращает единственный экземпляр HTTP-клиента диспетчера.
     */
    public static DispatcherClient getInstance() {
        return INSTANCE;
    }

    /**
     * Отправляет JSON-запрос регистрации пачки счетов на настроенный URL {@code app-dispatcher}.
     */
    public HttpResponse<String> registerAccount(String jsonBody) throws IOException, InterruptedException {
        return registerAccount(config.getDispatcherUrl(), jsonBody);
    }

    /**
     * Отправляет JSON-запрос регистрации пачки счетов на указанный базовый URL эндпоинта {@code POST /register-account}.
     */
    public HttpResponse<String> registerAccount(String baseUrl, String jsonBody)
            throws IOException, InterruptedException {
        String url = normalizeBaseUrl(baseUrl) + "/register-account";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header("Authorization", buildBasicAuthHeader())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Запрашивает статус регистрации пачки счетов по идентификатору пачки на настроенном URL {@code app-dispatcher}.
     */
    public HttpResponse<String> checkRegister(UUID batchUuid) throws IOException, InterruptedException {
        return checkRegister(config.getDispatcherUrl(), batchUuid);
    }

    /**
     * Запрашивает статус регистрации пачки счетов по указанному базовому URL эндпоинта {@code GET /check-register/{uuid}}.
     */
    public HttpResponse<String> checkRegister(String baseUrl, UUID batchUuid)
            throws IOException, InterruptedException {
        String url = normalizeBaseUrl(baseUrl) + "/check-register/" + batchUuid;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", buildBasicAuthHeader())
                .GET()
                .build();

        return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Сериализует DTO запроса регистрации пачки счетов в JSON-строку.
     */
    public String serializeRequest(DispatcherRegisterRequestDto dto) throws IOException {
        return objectMapper.writeValueAsString(dto);
    }

    /**
     * Формирует заголовок HTTP Basic-авторизации на основе учётных данных диспетчера.
     */
    private String buildBasicAuthHeader() {
        String raw = config.getDispatcherUsername() + ":" + config.getDispatcherPassword();
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Удаляет завершающий символ {@code /} из базового URL сервиса.
     */
    private String normalizeBaseUrl(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
