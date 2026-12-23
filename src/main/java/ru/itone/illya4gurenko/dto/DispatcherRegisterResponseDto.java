package ru.itone.illya4gurenko.dto;

import java.util.UUID;

/**
 * DTO-ответ сервиса {@code app-dispatcher} на запрос регистрации пачки счетов {@code POST /register-account}.
 */
public record DispatcherRegisterResponseDto(
        UUID batchUuid,
        String status
) {
}
