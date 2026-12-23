package ru.itone.illya4gurenko.service.generator;

import ru.itone.illya4gurenko.struct_file.GruVistaTab;

/**
 * Интерфейс стратегии генерации тестовых клиентских записей и сущностей БД.
 */
public interface DataGenerator {

    /**
     * Генерирует одну строку клиентской записи фиксированной ширины для банковского реестра.
     */
    String generateData();

    /**
     * Генерирует одну тестовую запись для таблицы Oracle {@code GRU.GRU_VISTA_TAB}.
     */
    GruVistaTab generateGruVistaRecord();
}
