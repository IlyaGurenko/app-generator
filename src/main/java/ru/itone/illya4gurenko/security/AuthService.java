package ru.itone.illya4gurenko.security;

import ru.itone.illya4gurenko.config.Base;

import java.util.Map;

/**
 * Сервис аутентификации и авторизации клиентов HTTP API.
 * Проверяет логин по белому списку пользователей и сверяет расшифрованный пароль через {@link AESCryptoService}.
 */
public class AuthService extends Base {

    private static final AuthService INSTANCE = new AuthService();
    private final AESCryptoService cryptoService;
    private static final Map<String, String> USER_WHITELIST = Map.of(
            "q1", "12345678",
            "q2", "212121",
            "q3", "654hgfd3"
    );

    /**
     * Создаёт сервис авторизации с глобальным экземпляром {@link AESCryptoService}.
     */
    private AuthService() {
        this.cryptoService = getCryptoService();
    }

    /**
     * Возвращает единственный экземпляр сервиса авторизации.
     */
    public static AuthService getInstance() {
        return INSTANCE;
    }

    /**
     * Создаёт сервис авторизации с переданной реализацией {@link AESCryptoService} для тестирования.
     */
    AuthService(AESCryptoService cryptoService) {
        this.cryptoService = cryptoService;
    }

    /**
     * Выполняет проверку учётных данных пользователя по белому списку и расшифрованному паролю.
     */
    public boolean authorize(String username, String encryptedPassword) {
        debug("Authenticating user={}", username);
        if (username == null || encryptedPassword == null) {
            warn("Authentication failed: missing username or password header");
            return false;
        }

        String expectedPassword = USER_WHITELIST.get(username);
        if (expectedPassword == null) {
            warn("Authentication failed: user={} not found in whitelist", username);
            return false;
        }

        try {
            String decryptedPassword = this.cryptoService.decrypt(encryptedPassword);
            boolean matched = expectedPassword.equals(decryptedPassword);
            if (matched) {
                debug("User authenticated successfully: user={}", username);
            } else {
                warn("Authentication failed: invalid credentials for user={}", username);
            }
            return matched;
        } catch (Exception e) {
            error("Authentication error during password decryption for user={}", username, e);
            return false;
        }
    }
}
