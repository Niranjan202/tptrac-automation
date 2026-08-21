package com.framework.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/**
 * Reads JSON test data files from src/test/resources/test-data/
 * Usage: JsonNode user = TestDataReader.read("users.json").get("standardUser");
 */
public class TestDataReader {

    private static final ObjectMapper mapper = new ObjectMapper();

    public static JsonNode read(String fileName) {
        try {
            File file = new File(Constants.TEST_DATA_DIR + fileName);
            return mapper.readTree(file);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read test data file: " + fileName, e);
        }
    }

    /**
     * Reads a JSON resource by classpath path, e.g. {@code "db/cleanup-plan.json"}.
     *
     * Prefer this over {@link #read} for anything that has to work from a packaged jar
     * or from a CI working directory other than the project root — {@link #read} resolves
     * against the filesystem and only works when the process runs at the project root.
     */
    public static JsonNode readFromClasspath(String resourcePath) {
        try (InputStream in = TestDataReader.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("Resource not found on the classpath: " + resourcePath);
            }
            return mapper.readTree(in);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read classpath resource: " + resourcePath, e);
        }
    }
}
