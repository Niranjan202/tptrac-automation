package com.framework.base;

import com.framework.report.AllureEnvironmentWriter;
import com.framework.report.AllureHistory;
import org.testng.ISuite;
import org.testng.ISuiteListener;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * Populates the parts of the Allure report that nothing generates on its own.
 *
 * Everything here happens in {@code onFinish} — after the tests, but before Maven's
 * {@code allure:report} goal runs in the same phase. That ordering is the point: the report
 * generator reads these files out of {@code target/allure-results}, so writing them any later
 * would have no effect.
 *
 *   environment.properties -> the ENVIRONMENT panel
 *   categories.json        -> how failures are grouped in the CATEGORIES panel
 *   history/               -> the TREND panel (restored from the previous run)
 */
public class AllureReportListener implements ISuiteListener {

    private static final Path RESULTS_DIR = Path.of("target", "allure-results");
    private static final String CATEGORIES_RESOURCE = "allure/categories.json";

    @Override
    public void onStart(ISuite suite) {
        clearPreviousResults();
    }

    @Override
    public void onFinish(ISuite suite) {
        AllureEnvironmentWriter.write();
        copyCategories();
        AllureHistory.restore();
    }

    /**
     * Empties target/allure-results before the run.
     *
     * Allure APPENDS its result files; it never replaces them. So a run launched without
     * {@code mvn clean} — which is every scoped run like
     * {@code mvn test -Dtest=SomeClass} — leaves its results behind, and the NEXT report is
     * generated from both sets at once. That is not a cosmetic problem: a full suite that
     * passed 169/169 produced a report showing 225 tests with 4 failures and 3 broken, all of
     * them inherited from earlier debugging runs. The report contradicted the run it claimed
     * to describe.
     *
     * Deleting here rather than relying on {@code mvn clean} is deliberate: the whole reason
     * the stale results survive is that clean was not used.
     *
     * Safe with respect to the trend: history lives OUTSIDE target in {@code .allure-history}
     * (see AllureHistory) and is restored into this directory in onFinish, after the tests and
     * before the report is generated — so clearing the directory now cannot lose it.
     *
     * Failure here is logged, never fatal. A stale report is bad; a suite that refuses to run
     * because a file was locked is worse.
     */
    private void clearPreviousResults() {
        if (!Files.exists(RESULTS_DIR)) {
            return;
        }
        int removed = 0;
        try (Stream<Path> entries = Files.walk(RESULTS_DIR)) {
            // Deepest first, so directories are empty by the time they are removed.
            for (Path path : entries.sorted(java.util.Comparator.reverseOrder()).toList()) {
                if (path.equals(RESULTS_DIR)) {
                    continue;
                }
                if (Files.deleteIfExists(path)) {
                    removed++;
                }
            }
        } catch (IOException e) {
            System.out.println("Warning: could not clear " + RESULTS_DIR
                    + ", so this report may include results from an earlier run — "
                    + e.getMessage());
            return;
        }
        if (removed > 0) {
            System.out.println("Cleared " + removed
                    + " file(s) from a previous run out of " + RESULTS_DIR);
        }
    }

    /**
     * Copies the failure-classification rules into the results directory.
     *
     * Without this the CATEGORIES panel falls back to Allure's two built-in buckets, which
     * lump every failure together as "Product defects" — no help at all when the real
     * question is "was that a broken locator, a dropped session, or an actual bug?".
     */
    private void copyCategories() {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(CATEGORIES_RESOURCE)) {
            if (in == null) {
                return;
            }
            Files.createDirectories(RESULTS_DIR);
            Files.copy(in, RESULTS_DIR.resolve("categories.json"),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // A missing categories file only degrades the report; it must not fail the run.
            System.out.println("Could not copy Allure categories.json: " + e.getMessage());
        }
    }
}
