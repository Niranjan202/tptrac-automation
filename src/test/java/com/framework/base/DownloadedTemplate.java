package com.framework.base;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Carries the template file downloaded by the first Upload test to the tests that upload it.
 *
 * The documented flow is "download the template, then upload that same file", so the two
 * steps are genuinely coupled and the path has to survive between test methods. Recording it
 * here makes that dependency explicit: a test that needs the file and finds none recorded
 * fails with a clear message rather than silently uploading something else.
 *
 * Reset at the start of each download so a stale path from a previous run — pointing at a
 * file {@code mvn clean} has since deleted — can never be mistaken for a fresh one.
 */
public final class DownloadedTemplate {

    private static Path file;

    private DownloadedTemplate() {
    }

    public static void record(Path downloaded) {
        file = downloaded;
    }

    public static void reset() {
        file = null;
    }

    /** True when a template was downloaded and is still on disk. */
    public static boolean isAvailable() {
        return file != null && Files.exists(file);
    }

    /**
     * The downloaded template.
     *
     * @throws IllegalStateException when nothing was downloaded, or the file has since gone
     */
    public static Path path() {
        if (file == null) {
            throw new IllegalStateException(
                    "No template has been downloaded. The download test must run first and "
                            + "succeed; this test must NOT substitute another file.");
        }
        if (!Files.exists(file)) {
            throw new IllegalStateException(
                    "The downloaded template is no longer on disk: " + file);
        }
        return file;
    }

    public static String fileName() {
        return path().getFileName().toString();
    }
}
