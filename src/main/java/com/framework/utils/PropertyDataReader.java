package com.framework.utils;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads test data from .properties files on the classpath, e.g. {@code test-data/users.properties}.
 *
 * Files are loaded once and cached, so a suite that reads the same file from twenty test
 * methods still hits the disk once.
 *
 * A missing key throws rather than returning null. A test that silently fills a field with
 * "null" produces a confusing failure three steps later; failing at the read points straight
 * at the data file.
 */
public final class PropertyDataReader {

    private static final Map<String, Properties> cache = new ConcurrentHashMap<>();

    private final Properties properties;
    private final String fileName;

    private PropertyDataReader(String fileName, Properties properties) {
        this.fileName = fileName;
        this.properties = properties;
    }

    /**
     * @param fileName classpath path, e.g. {@code "test-data/users.properties"}
     */
    public static PropertyDataReader of(String fileName) {
        return new PropertyDataReader(fileName, cache.computeIfAbsent(fileName, PropertyDataReader::load));
    }

    private static Properties load(String fileName) {
        try (InputStream in = PropertyDataReader.class.getClassLoader().getResourceAsStream(fileName)) {
            if (in == null) {
                throw new IllegalStateException("Test data file not found on the classpath: " + fileName);
            }
            Properties loaded = new Properties();
            loaded.load(in);
            return loaded;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read test data file: " + fileName, e);
        }
    }

    /**
     * Value for a key. A {@code -D} system property of the same name wins, so a one-off run
     * can override a value without editing the file:
     * {@code mvn test -Dauditor.newUser.userId=someone@example.com}
     */
    public String get(String key) {
        String override = System.getProperty(key);
        if (override != null && !override.isBlank()) {
            return override.trim();
        }
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Missing test data key '" + key + "' in " + fileName);
        }
        return value.trim();
    }

    /** Value for a key, or the supplied default when absent. For genuinely optional data. */
    public String get(String key, String defaultValue) {
        String value = System.getProperty(key, properties.getProperty(key));
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    public int getInt(String key) {
        String raw = get(key);
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Test data key '" + key + "' in " + fileName + " must be a whole number, got: " + raw, e);
        }
    }
}
