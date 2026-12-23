package ru.itone.illya4gurenko.service.dispatcher;

import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.dto.DispatcherCheckResponseDto;
import ru.itone.illya4gurenko.dto.DispatcherRegisterRequestDto;
import ru.itone.illya4gurenko.dto.DispatcherRegisterResponseDto;
import ru.itone.illya4gurenko.dto.DispatcherTargetDto;
import ru.itone.illya4gurenko.metrics.MetricsRegistry;
import ru.itone.illya4gurenko.service.db.AccountDispatcherDao;

import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Фоновый воркер синхронизации счетов с {@code app-dispatcher}.
 * Выбирает незарегистрированные счета из {@code ACC_GEN_FILES.generate_account}, отправляет их пачкой и опрашивает статус завершения.
 */
public class DispatcherSyncWorker extends Base {

    private static final DispatcherSyncWorker INSTANCE = new DispatcherSyncWorker();
    private static final String SOURCE_SYSTEM = "generate-files";
    private static final String SYNC_METRIC = "itone_generator_dispatcher_sync_total";
    private static final long CHECK_POLL_DELAY_MS = 500L;
    private static final long CHECK_TIMEOUT_MS = 60_000L;

    private volatile boolean running = false;
    private Thread workerThread;

    /**
     * Запрещает прямое создание экземпляров синглтона воркера.
     */
    private DispatcherSyncWorker() {
    }

    /**
     * Возвращает единственный экземпляр воркера синхронизации с диспетчером.
     */
    public static DispatcherSyncWorker getInstance() {
        return INSTANCE;
    }

    /**
     * Запускает фоновый демон-поток синхронизации счетов с {@code app-dispatcher}.
     */
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        workerThread = new Thread(this::runLoop, "dispatcher-sync-worker");
        workerThread.setDaemon(true);
        workerThread.start();
        info("DispatcherSyncWorker started: batchSize={}, pollIntervalMs={}",
                config.getDispatcherBatchSize(), config.getDispatcherPollIntervalMs());
    }

    /**
     * Останавливает фоновый поток синхронизации счетов.
     */
    public synchronized void stop() {
        running = false;
        if (workerThread != null) {
            workerThread.interrupt();
        }
        info("DispatcherSyncWorker stopped");
    }

    /**
     * Выполняет бесконечный цикл опроса очереди незарегистрированных счетов до остановки воркера.
     */
    private void runLoop() {
        while (running) {
            try {
                boolean shouldSleep = !processNextBatch();
                if (shouldSleep) {
                    Thread.sleep(config.getDispatcherPollIntervalMs());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                error("Unexpected error in DispatcherSyncWorker loop", e);
                try {
                    Thread.sleep(config.getDispatcherPollIntervalMs());
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    /**
     * Захватывает и отправляет в {@code app-dispatcher} одну пачку незарегистрированных счетов.
     */
    boolean processNextBatch() {
        AccountDispatcherDao dao = getAccountDispatcherDao();
        DispatcherClient client = DispatcherClient.getInstance();

        UUID batchUuid = UUID.randomUUID();
        List<String> accounts = dao.claimUnregisteredAccounts(batchUuid, config.getDispatcherBatchSize());
        if (accounts.isEmpty()) {
            return false;
        }

        List<DispatcherTargetDto> targets = buildTargets(
                accounts,
                config.getDispatcherTargetJdbcUrl(),
                config.getDispatcherInvalidUrl(),
                config.getDispatcherTargetType(),
                config.getDispatcherInvalidUrlPercent()
        );

        DispatcherRegisterRequestDto requestDto = new DispatcherRegisterRequestDto(
                batchUuid,
                SOURCE_SYSTEM,
                OffsetDateTime.now(),
                targets
        );

        String requestPayload;
        try {
            requestPayload = client.serializeRequest(requestDto);
        } catch (Exception e) {
            error("Failed to serialize DispatcherRegisterRequestDto for batchUuid={}", batchUuid, e);
            dao.releaseBatchAccounts(batchUuid);
            countSync("error");
            return true;
        }

        dao.insertTransactionDispatcher(batchUuid, "SENT", requestPayload, accounts.size());

        try {
            HttpResponse<String> registerResp = client.registerAccount(requestPayload);
            int statusCode = registerResp.statusCode();
            String respBody = registerResp.body();

            if (statusCode < 200 || statusCode >= 300) {
                warn("POST /register-account failed for batchUuid={}, status={}, body={}",
                        batchUuid, statusCode, respBody);
                dao.updateTransactionDispatcher(batchUuid, "ERROR", respBody, statusCode);
                dao.releaseBatchAccounts(batchUuid);
                countSync("error");
                return false;
            }

            DispatcherRegisterResponseDto parsedReg = objectMapper.readValue(
                    respBody, DispatcherRegisterResponseDto.class);
            if (!"ACCEPTED".equalsIgnoreCase(parsedReg.status())) {
                warn("Unexpected status from /register-account for batchUuid={}, body={}", batchUuid, respBody);
                dao.updateTransactionDispatcher(batchUuid, "ERROR", respBody, statusCode);
                dao.releaseBatchAccounts(batchUuid);
                countSync("error");
                return false;
            }

            boolean registered = pollCheckRegister(dao, client, batchUuid);
            countSync(registered ? "success" : "error");
            return registered;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            dao.updateTransactionDispatcher(batchUuid, "ERROR", "Interrupted", null);
            dao.releaseBatchAccounts(batchUuid);
            countSync("error");
            return false;
        } catch (Exception e) {
            error("Error communicating with app-dispatcher for batchUuid={}", batchUuid, e);
            dao.updateTransactionDispatcher(batchUuid, "ERROR", e.getMessage(), null);
            dao.releaseBatchAccounts(batchUuid);
            countSync("error");
            return false;
        }
    }

    /**
     * Инкрементирует счётчик метрики результатов синхронизации пачек с {@code app-dispatcher}.
     */
    private void countSync(String result) {
        MetricsRegistry.getInstance()
                .counter(SYNC_METRIC, "result", result)
                .increment();
    }

    /**
     * Распределяет счета между рабочим и заведомо недоступным JDBC URL согласно заданному проценту ошибок.
     */
    List<DispatcherTargetDto> buildTargets(
            List<String> accounts,
            String validJdbcUrl,
            String invalidJdbcUrl,
            String type,
            int invalidUrlPercent
    ) {
        if (invalidUrlPercent <= 0) {
            return List.of(new DispatcherTargetDto(validJdbcUrl, type, accounts));
        }

        List<String> validAccounts = new ArrayList<>();
        List<String> invalidAccounts = new ArrayList<>();
        for (String account : accounts) {
            if (ThreadLocalRandom.current().nextInt(100) < invalidUrlPercent) {
                invalidAccounts.add(account);
            } else {
                validAccounts.add(account);
            }
        }

        List<DispatcherTargetDto> targets = new ArrayList<>(2);
        if (!validAccounts.isEmpty()) {
            targets.add(new DispatcherTargetDto(validJdbcUrl, type, validAccounts));
        }
        if (!invalidAccounts.isEmpty()) {
            targets.add(new DispatcherTargetDto(invalidJdbcUrl, type, invalidAccounts));
        }
        return targets;
    }

    /**
     * Периодически опрашивает статус регистрации пачки в {@code app-dispatcher} до завершения или истечения таймаута.
     */
    private boolean pollCheckRegister(AccountDispatcherDao dao, DispatcherClient client, UUID batchUuid)
            throws Exception {
        long deadline = System.currentTimeMillis() + CHECK_TIMEOUT_MS;

        while (running && System.currentTimeMillis() < deadline) {
            Thread.sleep(CHECK_POLL_DELAY_MS);

            HttpResponse<String> checkResp = client.checkRegister(batchUuid);
            int statusCode = checkResp.statusCode();
            String body = checkResp.body();

            if (statusCode < 200 || statusCode >= 300) {
                warn("GET /check-register/{} returned HTTP status={}, body={}", batchUuid, statusCode, body);
                dao.updateTransactionDispatcher(batchUuid, "ERROR", body, statusCode);
                dao.releaseBatchAccounts(batchUuid);
                return false;
            }

            DispatcherCheckResponseDto checkDto = objectMapper.readValue(body, DispatcherCheckResponseDto.class);
            String batchStatus = checkDto.status();

            if ("COMPLETED".equalsIgnoreCase(batchStatus)) {
                dao.markAccountsRegistered(batchUuid);
                dao.updateTransactionDispatcher(batchUuid, "SUCCESS", body, statusCode);
                info("Batch registered successfully in app-dispatcher: batchUuid={}", batchUuid);
                return true;
            }

            if ("FAILED".equalsIgnoreCase(batchStatus)) {
                warn("Batch registration failed in app-dispatcher: batchUuid={}, error={}", batchUuid, checkDto.errorMessage());
                dao.updateTransactionDispatcher(batchUuid, "ERROR", body, statusCode);
                dao.releaseBatchAccounts(batchUuid);
                return false;
            }
        }

        warn("Timed out waiting for app-dispatcher completion: batchUuid={}", batchUuid);
        dao.updateTransactionDispatcher(batchUuid, "ERROR", "Timeout waiting for COMPLETED", 504);
        dao.releaseBatchAccounts(batchUuid);
        return false;
    }
}
