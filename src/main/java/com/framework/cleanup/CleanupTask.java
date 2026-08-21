package com.framework.cleanup;

import java.sql.Connection;

/**
 * One unit of test-data cleanup, e.g. "delete automation-created vendors".
 *
 * Tasks run in ascending {@link #order()}. Because deletes cascade upwards through
 * foreign keys, child/dependent rows must carry a LOWER order than the parent rows
 * they reference — delete the vendor's contacts before the vendor, not after.
 */
public interface CleanupTask {

    /** Human-readable label used in the cleanup log, e.g. "vendor_contact". */
    String name();

    /** Execution order; lower runs first. Children before parents. */
    int order();

    /**
     * Performs the deletion on the supplied transaction-scoped connection.
     * Must not commit, roll back, or close the connection — the manager owns those.
     *
     * @return number of rows removed
     */
    int execute(Connection connection) throws Exception;
}
