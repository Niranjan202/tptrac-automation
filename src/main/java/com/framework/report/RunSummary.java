package com.framework.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pass/fail counts for the run that just finished.
 *
 * Read from {@code target/surefire-reports/testng-results.xml}, which TestNG writes with the
 * totals already on the root element. Counting Allure result files instead would mean
 * reconstructing retries and configuration methods by hand and getting a different answer
 * from the report the email attaches.
 */
public final class RunSummary {

    private static final Path RESULTS_XML =
            Path.of("target", "surefire-reports", "testng-results.xml");

    private final int total;
    private final int passed;
    private final int failed;
    private final int skipped;

    private RunSummary(int total, int passed, int failed, int skipped) {
        this.total = total;
        this.passed = passed;
        this.failed = failed;
        this.skipped = skipped;
    }

    /** Reads the summary, or an all-zero summary when the file is missing or unreadable. */
    public static RunSummary load() {
        try {
            if (!Files.exists(RESULTS_XML)) {
                return new RunSummary(0, 0, 0, 0);
            }
            String xml = Files.readString(RESULTS_XML, StandardCharsets.UTF_8);
            return new RunSummary(
                    attr(xml, "total"),
                    attr(xml, "passed"),
                    attr(xml, "failed"),
                    attr(xml, "skipped"));
        } catch (IOException e) {
            return new RunSummary(0, 0, 0, 0);
        }
    }

    private static int attr(String xml, String name) {
        Matcher m = Pattern.compile(name + "=\"(\\d+)\"").matcher(xml);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /**
     * The number of test cases that produced a result.
     *
     * NOT TestNG's own "total" attribute, which also counts retried and ignored entries: a run
     * of 225 tests where two were retried reported total=229 against passed=225, so the email
     * read "225/229 passed" and looked as though four tests had vanished. Passed, failed and
     * skipped are the three outcomes a test case can have, so their sum is the honest total.
     */
    public int total() {
        return passed + failed + skipped;
    }

    public int passed() {
        return passed;
    }

    public int failed() {
        return failed;
    }

    public int skipped() {
        return skipped;
    }

    public boolean isSuccessful() {
        return failed == 0 && total > 0;
    }

    /** "PASSED" / "FAILED" / "NO TESTS" — used in the subject line so it reads at a glance. */
    public String status() {
        if (total == 0) {
            return "NO TESTS";
        }
        return failed == 0 ? "PASSED" : "FAILED";
    }

    public String toHtmlTable() {
        return """
                <table cellpadding="8" cellspacing="0" border="0" style="border-collapse:collapse;font-family:Segoe UI,Arial,sans-serif;font-size:14px">
                  <tr style="background:#f4f4f4"><th align="left">Result</th><th align="right">Count</th></tr>
                  <tr><td>Total</td><td align="right"><b>%d</b></td></tr>
                  <tr><td style="color:#137333">Passed</td><td align="right"><b>%d</b></td></tr>
                  <tr><td style="color:#c5221f">Failed</td><td align="right"><b>%d</b></td></tr>
                  <tr><td style="color:#b06000">Skipped</td><td align="right"><b>%d</b></td></tr>
                </table>
                """.formatted(total, passed, failed, skipped);
    }

    @Override
    public String toString() {
        return "total=" + total + ", passed=" + passed + ", failed=" + failed + ", skipped=" + skipped;
    }
}
