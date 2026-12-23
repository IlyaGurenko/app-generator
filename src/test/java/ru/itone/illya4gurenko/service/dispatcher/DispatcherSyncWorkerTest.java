package ru.itone.illya4gurenko.service.dispatcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.itone.illya4gurenko.dto.DispatcherTargetDto;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * модульные тесты распределения счетов по валидному и невалидному jdbc-url
 */
@DisplayName("Тесты DispatcherSyncWorker")
class DispatcherSyncWorkerTest {

    private final DispatcherSyncWorker worker = DispatcherSyncWorker.getInstance();

    @Test
    @DisplayName("Направление всех счетов в рабочий JDBC URL при invalidUrlPercent = 0")
    void testAllValidWhenZeroPercent() {
        List<String> accounts = List.of("ACC1", "ACC2", "ACC3");
        List<DispatcherTargetDto> targets = worker.buildTargets(
                accounts,
                "jdbc:postgresql://localhost:5432/itone_db",
                "jdbc:postgresql://localhost:5999/fake_db",
                "POSTGRESQL",
                0
        );

        assertEquals(1, targets.size());
        assertEquals("jdbc:postgresql://localhost:5432/itone_db", targets.get(0).jdbcUrl());
        assertEquals(accounts, targets.get(0).accounts());
    }

    @Test
    @DisplayName("Направление всех счетов в невалидный JDBC URL при invalidUrlPercent = 100")
    void testAllInvalidWhenHundredPercent() {
        List<String> accounts = List.of("ACC1", "ACC2", "ACC3");
        List<DispatcherTargetDto> targets = worker.buildTargets(
                accounts,
                "jdbc:postgresql://localhost:5432/itone_db",
                "jdbc:postgresql://localhost:5999/fake_db",
                "POSTGRESQL",
                100
        );

        assertEquals(1, targets.size());
        assertEquals("jdbc:postgresql://localhost:5999/fake_db", targets.get(0).jdbcUrl());
        assertEquals(accounts, targets.get(0).accounts());
    }
}
