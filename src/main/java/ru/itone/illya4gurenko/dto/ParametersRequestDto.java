package ru.itone.illya4gurenko.dto;

import java.time.LocalDateTime;

/**
 * DTO-модель входящего HTTP-запроса на генерацию банковских реестров.
 * Содержит реквизиты банка и филиала, имя АС, количество записей и файлов, а также плановое время обработки.
 */
public record ParametersRequestDto(
        int codeBank,
        int codeFilial,
        String nameAES,
        int countRecords,
        int countFiles,
        LocalDateTime inTime
) {
}
