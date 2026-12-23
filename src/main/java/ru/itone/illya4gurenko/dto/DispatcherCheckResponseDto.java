package ru.itone.illya4gurenko.dto;

import java.util.UUID;

/**
 * DTO-ответ сервиса {@code app-dispatcher} на запрос проверки статуса регистрации {@code GET /check-register/{uuid}}.
 */
public record DispatcherCheckResponseDto(
        UUID batchUuid,
        String status,
        String errorMessage
) {
}
