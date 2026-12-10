package ru.itone.illya4gurenko.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Загружает базовые настройки из sys-config-server.
 *
 * Слой имеет НИЗШИЙ приоритет: внешний application.properties
 * (-Dgenerator.file.property) и System.getProperty перекрывают эти значения.
 *
 * Активация: SYS_CONFIG_ENABLED=true или задан SYS_CONFIG_SERVER_URL.
 */
public final class ConfigServerBootstrap {

    private static final String APPLICATION = "generator-mock-files";
    private static final String DEFAULT_URL = "http://sys-config-server:8080";

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    private ConfigServerBootstrap() {
    }

    public static Map<String, String> load() {
        String explicitUrl = setting("SYS_CONFIG_SERVER_URL");
        boolean enabledByFlag = Boolean.parseBoolean(settingOrDefault("SYS_CONFIG_ENABLED", "false"));
        boolean disabled = "false".equalsIgnoreCase(settingOrDefault("SYS_CONFIG_ENABLED", "false").trim());
        boolean enabled = !disabled && (explicitUrl != null || enabledByFlag);

        if (!enabled) {
            return Map.of();
        }

        String baseUrl = stripTrailingSlash(explicitUrl != null ? explicitUrl : DEFAULT_URL);
        String profile = settingOrDefault("SYS_CONFIG_PROFILE", "docker");
        String application = settingOrDefault("SYS_CONFIG_APPLICATION", APPLICATION);
        int retries = intSetting("SYS_CONFIG_RETRIES", 10);
        long delayMs = longSetting("SYS_CONFIG_RETRY_DELAY_MS", 3000);
        boolean failFast = !"false".equalsIgnoreCase(settingOrDefault("SYS_CONFIG_FAIL_FAST", "true"));

        String url = baseUrl + "/api/v1/config/" + application + "/" + profile;
        try {
            Map<String, String> properties = fetch(url, retries, delayMs);
            if (!properties.isEmpty()) {
                System.out.println("Loaded " + properties.size() + " properties from " + url
                        + " (application=" + application + ", profile=" + profile + ")");
            }
            return properties;
        } catch (Exception e) {
            if (failFast) {
                throw new IllegalStateException("Failed to load configuration from " + url, e);
            }
            System.err.println("Failed to load configuration from " + url
                    + ". Continuing with local configuration: " + e);
            return Map.of();
        }
    }

    private static Map<String, String> fetch(String url, int retries, long delayMs) {
        Exception last = null;
        for (int attempt = 1; attempt <= retries; attempt++) {
            try {
                return fetchOnce(url);
            } catch (Exception e) {
                last = e;
                System.err.println("sys-config-server: attempt " + attempt + "/" + retries
                        + " to load " + url + " failed: " + e);
                if (attempt < retries && delayMs > 0) {
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        throw last != null ? new IllegalStateException(last) : new IllegalStateException("Failed to fetch config: " + url);
    }

    private static Map<String, String> fetchOnce(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("sys-config-server returned HTTP " + response.statusCode());
        }

        JsonNode root = new ObjectMapper().readTree(response.body());
        JsonNode propertiesNode = root.get("properties");
        Map<String, String> result = new LinkedHashMap<>();
        if (propertiesNode != null && propertiesNode.isObject()) {
            propertiesNode.fields().forEachRemaining(entry -> {
                JsonNode value = entry.getValue();
                if (value != null && !value.isNull()) {
                    result.put(entry.getKey(), value.asText());
                }
            });
        }
        return result;
    }

    private static String setting(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            value = System.getProperty(name);
        }
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String settingOrDefault(String name, String defaultValue) {
        String value = setting(name);
        return value == null ? defaultValue : value;
    }

    private static int intSetting(String name, int defaultValue) {
        String value = setting(name);
        try {
            return value == null ? defaultValue : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static long longSetting(String name, long defaultValue) {
        String value = setting(name);
        try {
            return value == null ? defaultValue : Long.parseLong(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
