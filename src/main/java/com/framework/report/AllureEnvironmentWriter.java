package com.framework.report;

import com.framework.utils.ConfigReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Writes the ENVIRONMENT panel of the Allure report.
 *
 * Allure populates that panel from {@code environment.properties} inside the results
 * directory. Nothing creates it automatically, which is why the panel reads
 * "There are no environment variables" — the data was never written, not lost.
 *
 * Must run BEFORE the report is generated, so it is called from a TestNG suite listener at
 * the end of the run rather than from the emailer, which runs after generation.
 *
 * Deliberately records no credentials. A report gets forwarded around; the username is
 * included because it identifies which account produced the data, but no password,
 * connection string or token is written here.
 */
public final class AllureEnvironmentWriter {

    private static final Logger log = LoggerFactory.getLogger(AllureEnvironmentWriter.class);
    private static final Path RESULTS_DIR = Path.of("target", "allure-results");

    private AllureEnvironmentWriter() {
    }

    /** The vendor app under test, or a note when this environment does not define one. */
    private static String vendorUrl() {
        try {
            return ConfigReader.getVendorBaseUrl();
        } catch (RuntimeException e) {
            return "(not configured)";
        }
    }

    /**
     * The Node runtime version, from {@code node --version}.
     *
     * Read from the machine rather than declared in config so it cannot drift out of date. If
     * Node is not on the PATH this says so rather than guessing — a wrong version in a report is
     * worse than an absent one. Never throws: the environment panel is not worth losing a report
     * over, let alone failing a run.
     */
    private static String nodeVersion() {
        try {
            Process process = new ProcessBuilder("node", "--version")
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes()).trim();

            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return "(not detected)";
            }
            return process.exitValue() == 0 && !output.isBlank() ? output : "(not detected)";

        } catch (IOException e) {
            return "(not installed)";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "(not detected)";
        }
    }

    public static void write() {
        Properties env = new Properties();

        env.setProperty("Environment", ConfigReader.getEnv());

        // BOTH applications, because the suite exercises both: the auditor schedules and reviews
        // an assessment, the vendor answers and submits it. Recording only the auditor URL made
        // the report look like a single-application run and left a reader with no way to tell
        // which vendor environment the second half of the chain ran against.
        env.setProperty("Auditor.Application.URL", ConfigReader.getBaseUrl());
        env.setProperty("Vendor.Application.URL", vendorUrl());
        env.setProperty("Browser", ConfigReader.getBrowser());
        env.setProperty("Headless", String.valueOf(ConfigReader.isHeadless()));
        env.setProperty("Action.Interval.ms", String.valueOf(ConfigReader.getClickIntervalMs()));
        env.setProperty("Default.Timeout.ms", String.valueOf(ConfigReader.getTimeout()));

        env.setProperty("Test.Data.Cleanup", ConfigReader.isCleanupEnabled()
                && ConfigReader.isDbEnabled() ? "enabled" : "disabled");

        // TPTrac is a Node-based application, so the Node runtime is the version worth recording
        // against a run. The OS and Java version of the machine driving the browser were dropped
        // for the same reason: they describe the test runner, not the product under test.
        env.setProperty("Node.Version", nodeVersion());

        // Useful when a report is forwarded and someone asks "which account ran this?".
        // The password is never recorded.
        try {
            env.setProperty("Auditor.User", ConfigReader.getAuditorUsername());
        } catch (RuntimeException e) {
            env.setProperty("Auditor.User", "(not configured)");
        }

        try {
            Files.createDirectories(RESULTS_DIR);
            try (OutputStream out = Files.newOutputStream(RESULTS_DIR.resolve("environment.properties"))) {
                env.store(out, "TPTrac automation run environment");
            }
            log.info("Allure environment written with {} entries.", env.size());
        } catch (IOException e) {
            // A missing environment panel must never fail a run.
            log.warn("Could not write the Allure environment file: {}", e.getMessage());
        }
    }
}
