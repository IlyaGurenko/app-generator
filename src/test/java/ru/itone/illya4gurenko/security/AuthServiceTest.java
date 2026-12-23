package ru.itone.illya4gurenko.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Тесты AuthService")
class AuthServiceTest {

    @Mock
    private AESCryptoService cryptoServiceMock;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(cryptoServiceMock);
    }

    @Test
    @DisplayName("Успешная авторизация пользователя из белого списка")
    void testAuthorizeSuccess() {
        String username = "q1";
        String encryptedPass = "e12345678";
        String decryptedPass = "12345678";

        when(cryptoServiceMock.decrypt(encryptedPass)).thenReturn(decryptedPass);

        boolean isAuthorized = authService.authorize(username, encryptedPass);

        assertTrue(isAuthorized, "q1 from whiteList success authorize");
    }

    @Test
    @DisplayName("Отказ в авторизации при неверном пароле")
    void testAuthorizeWrongPassword() {

        String username = "q1";
        String encryptedPass = "e12345";
        String decryptedPass = "12345";

        when(cryptoServiceMock.decrypt(encryptedPass)).thenReturn(decryptedPass);

        boolean isAuthorized = authService.authorize(username, encryptedPass);

        assertFalse(isAuthorized, "incorrect password");
    }

    @Test
    @DisplayName("Отказ в авторизации неизвестного пользователя")
    void testAuthorizeUnknownUser() {

        boolean isAuthorized = authService.authorize("qqq", "123");

        assertFalse(isAuthorized, "unknown user");
        verifyNoInteractions(cryptoServiceMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    @DisplayName("Отказ в авторизации при пустых или null-учётных данных")
    void testAuthorizeEmptyInputs(String emptyInput) {
        assertAll(
                () -> assertFalse(authService.authorize(emptyInput, "pass"), "empty user"),
                () -> assertFalse(authService.authorize("q1", emptyInput), "empty user"),
                () -> assertFalse(authService.authorize(null, "pass"), "null user")
        );



    }


}