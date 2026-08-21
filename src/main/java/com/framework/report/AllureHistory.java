package com.framework.report;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * Carries Allure's history between runs so the TREND panel has something to plot.
 *
 * WHY THE TREND IS EMPTY BY DEFAULT: Allure builds a trend by reading a {@code history/}
 * folder that the PREVIOUS report produced. That folder lives under {@code target/}, and
 * {@code mvn clean} deletes it — so every run looks like the first run ever, and the trend
 * has a single data point it cannot draw a line through.
 *
 * The fix is to keep history OUTSIDE target, in {@code .allure-history/}, which survives a
 * clean. Two steps per run:
 *
 *   restore()  before the report is generated — copies saved history into allure-results
 *   save()     after  the report is generated — copies the new history back out
 *
 * The trend therefore starts appearing from the SECOND run onwards; there is nothing to
 * plot after one.
 */
public final class AllureHistory {

    private static final Logger log = LoggerFactory.getLogger(AllureHistory.class);

    /** Outside target/ on purpose — this is the whole point. */
    private static final Path STORE = Path.of(".allure-history");
    private static final Path RESULTS_HISTORY = Path.of("target", "allure-results", "history");
    private static final Path GENERATED_HISTORY =
            Path.of("target", "site", "allure-maven-plugin", "history");

    private AllureHistory() {
    }

    /** Copies previously saved history into the results directory, before report generation. */
    public static void restore() {
        if (!Files.isDirectory(STORE)) {
            log.info("No saved Allure history yet — the trend will start from the next run.");
            return;
        }
        try {
            copyTree(STORE, RESULTS_HISTORY);
            log.info("Restored Allure history from {} — the trend will include previous runs.", STORE);
        } catch (IOException e) {
            log.warn("Could not restore Allure history: {}", e.getMessage());
        }
    }

    /** Copies the history the new report produced back to the durable store, after generation. */
    public static void save() {
        if (!Files.isDirectory(GENERATED_HISTORY)) {
            log.warn("No history produced at {} — nothing to carry to the next run.", GENERATED_HISTORY);
            return;
        }
        try {
            copyTree(GENERATED_HISTORY, STORE);
            log.info("Saved Allure history to {} for the next run's trend.", STORE);
        } catch (IOException e) {
            log.warn("Could not save Allure history: {}", e.getMessage());
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        Files.createDirectories(target);
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                    throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.copy(file, target.resolve(source.relativize(file).toString()),
                        StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
