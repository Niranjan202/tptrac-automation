package com.framework.db;

import com.framework.utils.ConfigReader;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Hands out JDBC connections to the application database used for test-data cleanup.
 *
 * Connection details are never hardcoded — they resolve through {@link ConfigReader}'s
 * precedence chain, and credentials are expected to come from environment variables
 * (DB_USERNAME / DB_PASSWORD) so they are never committed.
 *
 * There is no connection pool on purpose: cleanup opens one short-lived connection per
 * suite, so pooling would add a dependency for no benefit.
 */
public final class DatabaseManager {

    private DatabaseManager() {
    }

    /**
     * Whether database cleanup is switched on. When false the cleanup layer skips the
     * database entirely, so the UI suite still runs on a machine with no DB access.
     */
    public static boolean isEnabled() {
        return ConfigReader.isDbEnabled();
    }

    /**
     * Opens a new connection with auto-commit disabled, so a multi-table cleanup can be
     * committed or rolled back as one unit. The caller owns the connection and must
     * close it — use try-with-resources.
     */
    public static Connection openConnection() {
        if (!isEnabled()) {
            throw new IllegalStateException(
                    "Database access is disabled. Set db.enabled=true (or DB_ENABLED=true) to use it.");
        }

        String driver = ConfigReader.getDbDriver();
        if (driver != null) {
            try {
                Class.forName(driver);
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException(
                        "JDBC driver '" + driver + "' is not on the classpath. Add the matching driver "
                                + "dependency to pom.xml (see the commented JDBC block there).", e);
            }
        }

        Properties props = new Properties();
        props.setProperty("user", ConfigReader.getDbUsername());
        props.setProperty("password", ConfigReader.getDbPassword());

        try {
            Connection connection = DriverManager.getConnection(ConfigReader.getDbUrl(), props);
            connection.setAutoCommit(false);
            return connection;
        } catch (SQLException e) {
            // Deliberately does not echo the URL back, which may carry credentials in its query string.
            throw new IllegalStateException(
                    "Could not connect to the test database. Check db.url, DB_USERNAME and DB_PASSWORD. "
                            + "Cause: " + e.getMessage(), e);
        }
    }

    /** Opens a connection, verifies it is live, and closes it. Used by the pre-flight check. */
    public static boolean canConnect() {
        try (Connection connection = openConnection()) {
            return connection.isValid(5);
        } catch (SQLException | RuntimeException e) {
            return false;
        }
    }
}
