package com.framework.cleanup;

import com.framework.db.SqlExecutor;

import java.sql.Connection;

/**
 * Deletes automation-created rows from one table, matched by a prefix on a single column.
 *
 * The generated statement is always of the shape:
 * <pre>DELETE FROM &lt;table&gt; WHERE &lt;column&gt; LIKE ?</pre>
 * bound to {@code AUTO_%}. The prefix is a bound parameter, never concatenated, and the
 * statement is checked by {@code SqlGuard} before it runs — so this task can only ever
 * remove rows whose name starts with the automation prefix.
 *
 * For anything the single-column form cannot express — a child table with no name column
 * that must be matched through a join, for instance — supply a custom SQL template via
 * {@link #withSql}. The template must still contain exactly one '?' for the prefix.
 */
public final class DbCleanupTask implements CleanupTask {

    /** Table/column names are identifiers, so they cannot be bound; they are whitelisted instead. */
    private static final String IDENTIFIER = "[A-Za-z_][A-Za-z0-9_$]*(\\.[A-Za-z_][A-Za-z0-9_$]*)?";

    private final String name;
    private final int order;
    private final String sql;
    private final MatchBy matchBy;
    private final String matchKey;

    private DbCleanupTask(String name, int order, String sql, MatchBy matchBy, String matchKey) {
        this.name = name;
        this.order = order;
        this.sql = sql;
        this.matchBy = matchBy;
        this.matchKey = matchKey;
    }

    /**
     * @param name    label for the cleanup log
     * @param table   table to clean, schema-qualified e.g. {@code vendor.MemberMaster} —
     *                TPTrac has same-named tables in different schemas, so qualification matters
     * @param column  column to match on, e.g. {@code Name} or {@code CreatedBy}
     * @param order   lower runs first; children before parents
     * @param matchBy how the column identifies automation data
     */
    public static DbCleanupTask forTable(String name, String table, String column, int order,
                                         MatchBy matchBy, String matchKey) {
        assertIdentifier(table, "table");
        assertIdentifier(column, "column");
        // An exact-value match uses '=' rather than LIKE, so the value cannot act as a
        // pattern at all. LIKE matches pair with ESCAPE so that the '_' in 'AUTO_' and in
        // logins like 'mo_bank_6@...' is a literal underscore, not a single-char wildcard.
        String predicate = matchBy.isExactMatch() ? " = ?" : " LIKE ? ESCAPE '\\'";
        return new DbCleanupTask(name, order,
                "DELETE FROM " + table + " WHERE " + column + predicate, matchBy, matchKey);
    }

    /** Custom-SQL form for child tables that must be matched through a subquery or join. */
    public static DbCleanupTask withSql(String name, int order, String sql,
                                        MatchBy matchBy, String matchKey) {
        assertEscapeClausePresent(name, sql, matchBy);
        return new DbCleanupTask(name, order, sql, matchBy, matchKey);
    }

    /**
     * Rejects hand-written SQL that uses LIKE without an ESCAPE clause.
     *
     * NAME_PREFIX and CREATED_BY backslash-escape the {@code _} in their patterns
     * ({@code AUTO\_%}). Without a matching {@code ESCAPE '\'} the database reads that
     * backslash literally and the pattern silently matches nothing — cleanup would report
     * "0 rows deleted" and look like it worked, while the next run failed on duplicate data.
     * Catching it here turns a silent no-op into a startup error.
     */
    private static void assertEscapeClausePresent(String name, String sql, MatchBy matchBy) {
        if (matchBy.isExactMatch()) {
            return;
        }
        String normalised = sql.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
        if (normalised.contains("like ?") && !normalised.contains("escape")) {
            throw new IllegalStateException(
                    "Cleanup entity '" + name + "' uses LIKE ? with matchBy=" + matchBy
                            + ", whose pattern backslash-escapes '_'. The statement must end that "
                            + "predicate with ESCAPE '\\' or it will match nothing. SQL: " + sql);
        }
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public int order() {
        return order;
    }

    @Override
    public int execute(Connection connection) throws Exception {
        return SqlExecutor.delete(connection, sql, matchBy.pattern(matchKey));
    }

    /** How this task recognises automation data — surfaced for the dry-run log. */
    public MatchBy matchBy() {
        return matchBy;
    }

    /** The value this task will bind. Resolved fresh, for the dry-run log. */
    public String boundValue() {
        return matchBy.pattern(matchKey);
    }

    /** The statement this task will run — surfaced so a dry run can print it without executing. */
    public String sql() {
        return sql;
    }

    private static void assertIdentifier(String value, String field) {
        if (value == null || !value.matches(IDENTIFIER)) {
            throw new IllegalArgumentException(
                    "Invalid " + field + " name '" + value + "'. Table and column names must be plain SQL "
                            + "identifiers (optionally schema-qualified) — they are interpolated into the "
                            + "statement and cannot be parameterised.");
        }
    }
}
