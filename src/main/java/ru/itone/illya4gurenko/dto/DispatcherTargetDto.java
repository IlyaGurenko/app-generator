package ru.itone.illya4gurenko.dto;

import java.util.List;

/**
 * DTO целевого источника данных и привязанного к нему списка счетов для отправки в {@code app-dispatcher}.
 */
public record DispatcherTargetDto(
        String jdbcUrl,
        String type,
        List<String> accounts
) {
}
