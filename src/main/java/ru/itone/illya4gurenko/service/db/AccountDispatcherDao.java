package ru.itone.illya4gurenko.service.db;

import ru.itone.illya4gurenko.config.Base;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DAO для сохранения сгенерированных счетов во временную таблицу, переливки уникальных счетов
 * в {@code ACC_GEN_FILES.generate_account} и ведения журнала синхронизации с {@code app-dispatcher}.
 */
public class AccountDispatcherDao extends Base {

    private static final AccountDispatcherDao INSTANCE = new AccountDispatcherDao();

    private static final String INSERT_TEMP_SQL =
            "INSERT INTO \"ACC_GEN_FILES\".temp_generate_account (account) VALUES (?)";

    private static final String FLUSH_TEMP_TO_TARGET_SQL = """
            WITH moved AS (
                DELETE FROM "ACC_GEN_FILES".temp_generate_account
                RETURNING account
            )
            INSERT INTO "ACC_GEN_FILES".generate_account (account)
            SELECT DISTINCT account FROM moved
            ON CONFLICT (account) DO NOTHING
            """;

    private static final String CLAIM_ACCOUNTS_SQL = """
            WITH picked AS (
                SELECT id
                FROM "ACC_GEN_FILES".generate_account
                WHERE is_register_dispatcher = false
                  AND batch_uuid IS NULL
                ORDER BY id
                LIMIT ?
                FOR UPDATE SKIP LOCKED
            )
            UPDATE "ACC_GEN_FILES".generate_account ga
            SET batch_uuid = ?, updated_at = now()
            FROM picked
            WHERE ga.id = picked.id
            RETURNING ga.account
            """;

    private static final String MARK_REGISTERED_SQL =
            "UPDATE \"ACC_GEN_FILES\".generate_account " +
            "SET is_register_dispatcher = true, updated_at = now() " +
            "WHERE batch_uuid = ?";

    private static final String RELEASE_BATCH_ACCOUNTS_SQL =
            "UPDATE \"ACC_GEN_FILES\".generate_account " +
            "SET batch_uuid = NULL, updated_at = now() " +
            "WHERE batch_uuid = ? AND is_register_dispatcher = false";

    private static final String INSERT_TX_SQL =
            "INSERT INTO \"ACC_GEN_FILES\".transaction_dispatcher " +
            "(batch_uuid, status, request_payload, accounts_count) VALUES (?, ?, ?, ?)";

    private static final String UPDATE_TX_SQL =
            "UPDATE \"ACC_GEN_FILES\".transaction_dispatcher " +
            "SET status = ?, response_payload = ?, http_status = ?, updated_at = now() " +
            "WHERE batch_uuid = ?";

    /**
     * Запрещает прямое создание экземпляров синглтона DAO.
     */
    private AccountDispatcherDao() {
    }

    /**
     * Возвращает единственный экземпляр DAO для работы со счетами диспетчера.
     */
    public static AccountDispatcherDao getInstance() {
        return INSTANCE;
    }

    /**
     * Выполняет пакетную вставку счетов во временную таблицу {@code temp_generate_account}.
     */
    public void insertTempAccounts(List<String> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return;
        }
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            debug("PostgresDataSourceManager is not initialized; skipping insertTempAccounts");
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_TEMP_SQL)) {
            conn.setAutoCommit(false);
            for (String account : accounts) {
                ps.setString(1, account);
                ps.addBatch();
            }
            ps.executeBatch();
            conn.commit();
            debug("Inserted {} accounts into ACC_GEN_FILES.temp_generate_account", accounts.size());
        } catch (SQLException e) {
            error("Failed to insert batch into temp_generate_account", e);
            throw new RuntimeException("Error inserting temp accounts", e);
        }
    }

    /**
     * Атомарно переносит уникальные счета из временной таблицы {@code temp_generate_account}
     * в целевую таблицу {@code generate_account}.
     */
    public void flushTempToGenerateAccount() {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            debug("PostgresDataSourceManager is not initialized; skipping flushTempToGenerateAccount");
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(FLUSH_TEMP_TO_TARGET_SQL)) {
            int inserted = ps.executeUpdate();
            info("Flushed temp_generate_account to generate_account: newUniqueAccounts={}", inserted);
        } catch (SQLException e) {
            error("Failed to flush temp_generate_account to generate_account", e);
            throw new RuntimeException("Error flushing temp accounts", e);
        }
    }

    /**
     * Захватывает пачку незарегистрированных счетов с блокировкой {@code SKIP LOCKED} и привязывает их к {@code batch_uuid}.
     */
    public List<String> claimUnregisteredAccounts(UUID batchUuid, int limit) {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            return List.of();
        }

        List<String> accounts = new ArrayList<>();
        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(CLAIM_ACCOUNTS_SQL)) {
            ps.setInt(1, limit);
            ps.setObject(2, batchUuid);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    accounts.add(rs.getString("account"));
                }
            }
            return accounts;
        } catch (SQLException e) {
            error("Failed to claim unregistered accounts for batchUuid={}", batchUuid, e);
            throw new RuntimeException("Error claiming unregistered accounts", e);
        }
    }

    /**
     * Помечает все счета указанной пачки как успешно зарегистрированные в {@code app-dispatcher}.
     */
    public void markAccountsRegistered(UUID batchUuid) {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(MARK_REGISTERED_SQL)) {
            ps.setObject(1, batchUuid);
            int updated = ps.executeUpdate();
            info("Marked {} accounts as registered for batchUuid={}", updated, batchUuid);
        } catch (SQLException e) {
            error("Failed to mark accounts registered for batchUuid={}", batchUuid, e);
            throw new RuntimeException("Error marking accounts registered", e);
        }
    }

    /**
     * Снимает привязку {@code batch_uuid} со счетов пачки при ошибке регистрации для повторной обработки.
     */
    public void releaseBatchAccounts(UUID batchUuid) {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(RELEASE_BATCH_ACCOUNTS_SQL)) {
            ps.setObject(1, batchUuid);
            int released = ps.executeUpdate();
            warn("Released {} accounts back to queue for batchUuid={}", released, batchUuid);
        } catch (SQLException e) {
            error("Failed to release accounts for batchUuid={}", batchUuid, e);
        }
    }

    /**
     * Добавляет запись об отправленной пачке в журнал {@code transaction_dispatcher}.
     */
    public void insertTransactionDispatcher(UUID batchUuid, String status, String requestPayload, int accountsCount) {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_TX_SQL)) {
            ps.setObject(1, batchUuid);
            ps.setString(2, status);
            ps.setString(3, requestPayload);
            ps.setInt(4, accountsCount);
            ps.executeUpdate();
        } catch (SQLException e) {
            error("Failed to insert transaction_dispatcher record for batchUuid={}", batchUuid, e);
            throw new RuntimeException("Error inserting transaction_dispatcher", e);
        }
    }

    /**
     * Обновляет статус, тело ответа и HTTP-код записи в журнале {@code transaction_dispatcher}.
     */
    public void updateTransactionDispatcher(UUID batchUuid, String status, String responsePayload, Integer httpStatus) {
        if (!PostgresDataSourceManager.getInstance().isInitialized()) {
            return;
        }

        try (Connection conn = PostgresDataSourceManager.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_TX_SQL)) {
            ps.setString(1, status);
            ps.setString(2, responsePayload);
            if (httpStatus != null) {
                ps.setInt(3, httpStatus);
            } else {
                ps.setNull(3, Types.INTEGER);
            }
            ps.setObject(4, batchUuid);
            ps.executeUpdate();
        } catch (SQLException e) {
            error("Failed to update transaction_dispatcher record for batchUuid={}", batchUuid, e);
        }
    }
}
