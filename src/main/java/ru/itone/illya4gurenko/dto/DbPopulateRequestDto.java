package ru.itone.illya4gurenko.dto;

/**
 * DTO-запрос для запуска прямой генерации и вставки записей в таблицу Oracle {@code GRU.GRU_VISTA_TAB}.
 */
public record DbPopulateRequestDto(
        int countRecords
) {
}
