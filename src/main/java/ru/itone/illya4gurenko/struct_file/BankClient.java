package ru.itone.illya4gurenko.struct_file;

/**
 * Структура клиентской записи банковского реестра с фиксированной шириной полей.
 * Содержит ФИО клиента, номер счёта, тип операции и сумму транзакции.
 */
public record BankClient(
        String fullName,
        String account,
        Type type,
        String amount
) {
    /**
     * Форматирует клиентскую запись в строку фиксированной ширины длиной 152 символа.
     */
    @Override
    public String toString() {
        return String.format("%-100s%-30s%2s%20s",
                fullName, account, type, amount);
    }
}
