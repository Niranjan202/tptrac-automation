package com.framework.db;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Static safety checks applied to every statement the cleanup layer runs.
 *
 * The whole point of this class is that a typo in a cleanup query must not be able to
 * empty a table. A statement is only allowed through if it is scoped by a WHERE clause
 * that is itself bound to at least one parameter — which, by the cleanup layer's
 * construction, is always the automation prefix.
 */
public final class SqlGuard {

    /** Matches WHERE clauses that are true for every row, e.g. "WHERE 1=1", "WHERE TRUE". */
    private static final Pattern TAUTOLOGY = Pattern.compile(
            "\\bwhere\\s+(1\\s*=\\s*1|true|'[^']*'\\s*=\\s*'[^']*')\\s*(;|$)", Pattern.CASE_INSENSITIVE);

    private static final Pattern MULTI_STATEMENT = Pattern.compile(";\\s*\\S");

    private SqlGuard() {
    }

    /**
     * Rejects any DELETE that could remove rows the automation did not create.
     *
     * @param sql        the statement about to run
     * @param paramCount how many values will be bound to it
     * @throws IllegalArgumentException if the statement is unsafe; the caller should let this propagate
     */
    public static void assertSafeDelete(String sql, int paramCount) {
        String statement = normalise(sql);

        if (!statement.trim().startsWith("delete from")) {
            throw new IllegalArgumentException(
                    "Cleanup statements must be DELETE FROM statements. Got: " + sql);
        }
        if (MULTI_STATEMENT.matcher(statement).find()) {
            throw new IllegalArgumentException(
                    "Cleanup statements must be a single statement — no ';'-chained SQL. Got: " + sql);
        }
        if (!statement.contains(" where ")) {
            throw new IllegalArgumentException(
                    "Refusing to run an unscoped DELETE (no WHERE clause), which would empty the table. Got: " + sql);
        }
        if (TAUTOLOGY.matcher(statement).find()) {
            throw new IllegalArgumentException(
                    "Refusing to run a DELETE whose WHERE clause matches every row. Got: " + sql);
        }
        if (paramCount < 1 || countPlaceholders(statement) < 1) {
            throw new IllegalArgumentException(
                    "Cleanup DELETEs must be parameterised — the WHERE clause needs at least one '?' bound "
                            + "to the automation prefix, so only automation data can match. Got: " + sql);
        }
        if (countPlaceholders(statement) != paramCount) {
            throw new IllegalArgumentException(
                    "Parameter count mismatch: statement has " + countPlaceholders(statement)
                            + " placeholder(s) but " + paramCount + " value(s) were supplied. Got: " + sql);
        }
    }

    /** Rejects anything that is not a read. Used by the row-count/verification helpers. */
    public static void assertReadOnly(String sql) {
        String statement = normalise(sql);
        if (!statement.trim().startsWith("select")) {
            throw new IllegalArgumentException("Expected a SELECT statement. Got: " + sql);
        }
        if (MULTI_STATEMENT.matcher(statement).find()) {
            throw new IllegalArgumentException("Expected a single SELECT statement. Got: " + sql);
        }
    }

    private static String normalise(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL must not be blank");
        }
        // collapse whitespace/newlines so the checks below work on multi-line SQL
        return " " + sql.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT) + " ";
    }

    private static int countPlaceholders(String statement) {
        int count = 0;
        for (int i = 0; i < statement.length(); i++) {
            if (statement.charAt(i) == '?') {
                count++;
            }
        }
        return count;
    }
}
