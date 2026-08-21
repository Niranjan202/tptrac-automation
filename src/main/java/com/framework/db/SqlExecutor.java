package com.framework.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin parameterised-JDBC helper. Every value is bound, never concatenated, so cleanup
 * queries cannot be broken by an apostrophe in a test name and cannot be injected into.
 *
 * All methods take an existing {@link Connection} rather than opening their own, so a
 * whole cleanup run shares one transaction and can be rolled back as a unit.
 */
public final class SqlExecutor {

    private SqlExecutor() {
    }

    /**
     * Runs a scoped DELETE and returns the number of rows removed.
     * The statement is validated by {@link SqlGuard} before it reaches the database.
     */
    public static int delete(Connection connection, String sql, Object... params) throws SQLException {
        SqlGuard.assertSafeDelete(sql, params.length);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            return statement.executeUpdate();
        }
    }

    /** Runs a SELECT and returns the rows as ordered column-name -> value maps. */
    public static List<Map<String, Object>> query(Connection connection, String sql, Object... params)
            throws SQLException {
        SqlGuard.assertReadOnly(sql);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet rs = statement.executeQuery()) {
                return toRows(rs);
            }
        }
    }

    /**
     * Returns the first column of the first row as a long, or 0 when nothing matched.
     * Intended for {@code SELECT COUNT(*) ...} verification queries.
     */
    public static long count(Connection connection, String sql, Object... params) throws SQLException {
        SqlGuard.assertReadOnly(sql);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, params);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    private static void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
        }
    }

    private static List<Map<String, Object>> toRows(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int columns = meta.getColumnCount();
        List<Map<String, Object>> rows = new ArrayList<>();
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 1; i <= columns; i++) {
                row.put(meta.getColumnLabel(i), rs.getObject(i));
            }
            rows.add(row);
        }
        return rows;
    }
}
