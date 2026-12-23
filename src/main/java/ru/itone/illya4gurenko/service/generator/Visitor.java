package ru.itone.illya4gurenko.service.generator;

import ru.itone.illya4gurenko.exception.VisitorTypeException;

/**
 * Интерфейс посетителя для выполнения алгоритма генерации файлов на основе переданного объекта запроса.
 */
public interface Visitor {

    /**
     * Выполняет генерацию файлов по переданному объекту параметров.
     */
    void visit(Object o) throws VisitorTypeException;
}
