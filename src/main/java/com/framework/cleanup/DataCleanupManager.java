package com.framework.cleanup;

import com.framework.db.DatabaseManager;
import com.framework.utils.ConfigReader;
import com.framework.utils.TestDataFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Removes data left behind by previous automation runs, so every execution starts from
 * the same known-clean state and the same deterministic test data can be reused forever.
 *
 * Runs once before the suite (see {@code CleanupListener}). The whole plan executes in a
 * single transaction: either every table is cleaned or none is, so a failure halfway
 * through cannot leave a half-deleted graph that violates foreign keys.
 *
 * Cleanup runs BEFORE tests rather than after by design. An after-run cleanup is skipped
 * whenever a run is killed, crashes, or is stopped at a breakpoint — leaving the next run
 * to fail on duplicate data. A before-run cleanup is self-healing, and it also leaves the
 * created records in place after a failure so they can be inspected.
 */
public final class DataCleanupManager {

    private static final Logger log = LoggerFactory.getLogger(DataCleanupManager.class);

    private DataCleanupManager() {
    }

    /**
     * Executes the cleanup plan.
     *
     * @return total rows deleted, or 0 when cleanup is disabled/skipped
     */
    public static int cleanAll() {
        if (!ConfigReader.isCleanupEnabled()) {
            log.warn("Test-data cleanup is DISABLED (cleanup.enabled=false). "
                    + "Tests that create records may fail on duplicate data.");
            return 0;
        }
        List<CleanupTask> tasks = CleanupPlan.load();
        if (tasks.isEmpty()) {
            log.warn("Cleanup plan contains no enabled entities — nothing to clean.");
            return 0;
        }

        // Checked before the database so a plan can be validated without any DB access.
        if (ConfigReader.isCleanupDryRun()) {
            logDryRun(tasks);
            return 0;
        }

        if (!DatabaseManager.isEnabled()) {
            log.warn("Database cleanup is disabled (db.enabled=false) — skipping. "
                    + "Set db.enabled=true and supply db.url / DB_USERNAME / DB_PASSWORD to enable it.");
            return 0;
        }

        log.info("Cleaning automation test data (name prefix '{}') across {} table(s)...",
                TestDataFactory.prefix(), tasks.size());
        return runPlan(tasks);
    }

    private static int runPlan(List<CleanupTask> tasks) {
        Connection connection = null;
        try {
            connection = DatabaseManager.openConnection();
            int total = 0;

            for (CleanupTask task : tasks) {
                int deleted = task.execute(connection);
                total += deleted;
                log.info("  [{}] {} -> {} row(s) deleted", task.order(), task.name(), deleted);
            }

            connection.commit();
            log.info("Test-data cleanup complete: {} row(s) removed.", total);
            return total;

        } catch (Exception e) {
            rollback(connection);
            String message = "Test-data cleanup failed and was rolled back — no rows were deleted. "
                    + "Check the cleanup plan's table names and delete order (children before parents). "
                    + "Cause: " + e.getMessage();

            if (ConfigReader.isCleanupFailFast()) {
                // Fail loudly: running tests against dirty data produces confusing downstream failures.
                throw new IllegalStateException(message, e);
            }
            log.error(message, e);
            return 0;

        } finally {
            close(connection);
        }
    }

    private static void logDryRun(List<CleanupTask> tasks) {
        log.info("Cleanup DRY RUN (cleanup.dryRun=true) — the following would run, "
                + "with the bound match value shown per task:");
        for (CleanupTask task : tasks) {
            if (task instanceof DbCleanupTask dbTask) {
                log.info("  [{}] {} (matchBy={}, bound to '{}')\n        {}",
                        task.order(), task.name(), dbTask.matchBy(), dbTask.boundValue(), dbTask.sql());
            } else {
                log.info("  [{}] {} -> (custom task)", task.order(), task.name());
            }
        }
    }

    private static void rollback(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } catch (SQLException e) {
            log.error("Rollback failed after a cleanup error.", e);
        }
    }

    private static void close(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            log.warn("Failed to close the cleanup database connection.", e);
        }
    }
}
