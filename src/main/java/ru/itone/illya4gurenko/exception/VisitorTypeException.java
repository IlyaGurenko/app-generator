package ru.itone.illya4gurenko.exception;

/**
 * Исключение, выбрасываемое при передаче в {@code Visitor} объекта неподдерживаемого типа.
 */
public class VisitorTypeException extends RuntimeException {

    /**
     * Создаёт исключение с текстовым описанием ошибки.
     */
    public VisitorTypeException(String message) {
        super(message);
    }

    /**
     * Создаёт исключение с текстовым описанием ошибки и первопричиной.
     */
    public VisitorTypeException(String message, Throwable cause) {
        super(message, cause);
    }
}
