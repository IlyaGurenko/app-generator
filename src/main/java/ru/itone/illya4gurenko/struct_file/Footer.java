package ru.itone.illya4gurenko.struct_file;

/**
 * Структура завершающей строки (футера) банковского реестра с общим количеством клиентских записей.
 */
public record Footer(
        int countRecords
) {
    private static final char FOOTER = 'T';
    private static final char FILLER = ' ';

    /**
     * Форматирует завершающую строку файла в строку фиксированной ширины.
     */
    @Override
    public String toString() {
        return String.format("%1s%9s%10s",
                FOOTER, FILLER, countRecords);
    }
}
