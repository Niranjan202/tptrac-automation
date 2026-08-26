package com.framework.utils;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Configuration with a clear precedence chain (highest wins):
 *
 *   1. -D system property        mvn test -Dbrowser=firefox
 *   2. environment variable      BASE_URL / AUDITOR_USERNAME / ...
 *   3. config-local.properties   developer's own machine — GITIGNORED
 *   4. config-{env}.properties   selected by -Denv=qa|staging|prod
 *   5. config.properties         shared defaults
 *   6. hardcoded fallback
 *
 * Credentials must never be written to config.properties or config-{env}.properties —
 * those are committed. config-local.properties is listed in .gitignore precisely so a
 * developer can keep working credentials on disk without any risk of pushing them, which
 * beats re-exporting environment variables in every new terminal.
 */
public final class ConfigReader {

    private static final Properties defaults = new Properties();
    private static final Properties envSpecific = new Properties();
    private static final Properties local = new Properties();

    static {
        load(defaults, "config.properties", true);
        String env = System.getProperty("env", System.getenv().getOrDefault("ENV", "qa"));
        load(envSpecific, "config-" + env + ".properties", false);
        // Optional and gitignored: a developer's own overrides, credentials included.
        load(local, "config-local.properties", false);
    }

    private ConfigReader() {
    }

    private static void load(Properties target, String resource, boolean required) {
        try (InputStream in = ConfigReader.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                if (required) {
                    throw new IllegalStateException(resource + " not found on the classpath");
                }
                return;
            }
            target.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load " + resource, e);
        }
    }

    /** Resolves a key through the precedence chain. Blank values are treated as absent. */
    private static String get(String key, String envVar, String fallback) {
        String value = firstNonBlank(
                System.getProperty(key),
                envVar == null ? null : System.getenv(envVar),
                local.getProperty(key),
                envSpecific.getProperty(key),
                defaults.getProperty(key));
        return value != null ? value : fallback;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    private static String required(String key, String envVar) {
        String value = get(key, envVar, null);
        if (value == null) {
            throw new IllegalStateException(
                    "Missing required config '" + key + "'. Set it in one of:\n"
                            + "  - src/test/resources/config-local.properties  (easiest; gitignored)\n"
                            + "  - the " + envVar + " environment variable\n"
                            + "  - -D" + key + "=... on the Maven command line");
        }
        return value;
    }

    public static String getEnv() {
        return get("env", "ENV", "qa");
    }

    /** Auditor application root URL, e.g. http://host:port (no trailing slash). */
    public static String getBaseUrl() {
        return stripTrailingSlash(required("baseUrl", "BASE_URL"));
    }

    public static String getBrowser() {
        return get("browser", "BROWSER", "chromium");
    }

    public static boolean isHeadless() {
        return Boolean.parseBoolean(get("headless", "HEADLESS", "true"));
    }

    public static int getTimeout() {
        String raw = get("timeout", "TIMEOUT", "30000");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Config 'timeout' must be a whole number of milliseconds, got: " + raw, e);
        }
    }

    /**
     * How long the loading spinner may stay up before the wait gives up.
     *
     * SEPARATE FROM {@link #getTimeout()} because the two answer different questions. The element
     * timeout asks "is this control on the screen?" — if it is not there after a minute it is not
     * coming, and failing fast is right. The spinner asks "has the server finished?", and some
     * operations legitimately take longer than any element lookup should: the vendor submission
     * saves five answers with a PDF and a spreadsheet attached.
     *
     * Sharing one number made that trade-off impossible. A Jenkins run broke on exactly this —
     * "still showing its loading spinner after 60000ms" during the upload-and-save test — and
     * because the whole suite is one ordered chain, that single timeout cost 42 test results.
     *
     * Defaults to the element timeout, so nothing changes unless an environment sets it.
     */
    public static int getSpinnerTimeout() {
        String raw = get("spinner.timeout", "SPINNER_TIMEOUT", null);
        if (raw == null) {
            return getTimeout();
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Config 'spinner.timeout' must be a whole number of milliseconds, got: " + raw, e);
        }
    }

    /**
     * Timeout in ms for a whole-page navigation. Default 60000 — twice the element timeout.
     *
     * Deliberately separate from {@code timeout}: waiting for an element that should already
     * be on screen is a different question from waiting for a server to serve a page. On QA the
     * first request after an idle spell routinely takes longer than 30 seconds while the
     * application warms up, which failed three Upload tests before their first assertion. The
     * element timeout is left at 30s so a genuinely missing control still fails quickly.
     */
    public static int getNavigationTimeout() {
        String raw = get("navigation.timeout", "NAVIGATION_TIMEOUT", "60000");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Config 'navigation.timeout' must be a whole number of milliseconds, got: " + raw, e);
        }
    }

    /**
     * Settle time in ms applied before every click. Default 2000.
     *
     * Separate from slowmo: slowmo delays every Playwright action including fills and reads,
     * while this targets only clicks, which are what trigger TPTrac's re-renders. Set
     * {@code -Dclick.interval=0} for a fast CI run.
     */
    public static int getClickIntervalMs() {
        String raw = get("click.interval", "CLICK_INTERVAL", "2000");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Config 'click.interval' must be a whole number of milliseconds, got: " + raw, e);
        }
    }

    /** Delay in ms between Playwright actions; makes headed runs followable. */
    public static int getSlowMo() {
        String raw = get("slowmo", "SLOWMO", "500");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Config 'slowmo' must be a whole number of milliseconds, got: " + raw, e);
        }
    }

    /** Never commit these — supply via AUDITOR_USERNAME / AUDITOR_PASSWORD. */
    public static String getAuditorUsername() {
        return required("auditor.username", "AUDITOR_USERNAME");
    }

    public static String getAuditorPassword() {
        return required("auditor.password", "AUDITOR_PASSWORD");
    }

    // ---------------------------------------------------------------------
    // Vendor application
    //
    // A separate application from the auditor one, served from its own host with its own
    // accounts. It gets its own keys rather than reusing baseUrl/auditor.* so that a single
    // run can drive both: the auditor suite and the vendor suite read different values.
    // ---------------------------------------------------------------------

    /** Vendor application root URL (no trailing slash) — page objects append /Login etc. */
    public static String getVendorBaseUrl() {
        return stripTrailingSlash(required("vendor.baseUrl", "VENDOR_BASE_URL"));
    }

    /** Never commit these — supply via VENDOR_USERNAME / VENDOR_PASSWORD or config-local. */
    public static String getVendorUsername() {
        return required("vendor.username", "VENDOR_USERNAME");
    }

    public static String getVendorPassword() {
        return required("vendor.password", "VENDOR_PASSWORD");
    }

    // ---------------------------------------------------------------------
    // Test data
    // ---------------------------------------------------------------------

    /** Prefix stamped on every automation-created record; the cleanup layer's match key. */
    public static String getAutomationPrefix() {
        return get("automation.prefix", "AUTOMATION_PREFIX", "AUTO_");
    }

    /**
     * The application login automation uses when creating records.
     *
     * TPTrac stamps every row's CreatedBy column with this login, which is how the cleanup
     * layer identifies automation-created rows in tables that have no name column. It must
     * therefore be an account used by nothing but automation — if a human shares it, cleanup
     * will delete their records too.
     */
    public static String getAutomationAppUser() {
        return required("automation.appUser", "AUTOMATION_APP_USER");
    }

    /** Domain used for generated email addresses. Must not be a domain that can receive mail. */
    public static String getAutomationEmailDomain() {
        return get("automation.emailDomain", "AUTOMATION_EMAIL_DOMAIN", "automation.invalid");
    }

    // ---------------------------------------------------------------------
    // Test-data cleanup
    // ---------------------------------------------------------------------

    public static boolean isCleanupEnabled() {
        return Boolean.parseBoolean(get("cleanup.enabled", "CLEANUP_ENABLED", "true"));
    }

    /** When true the suite aborts if cleanup fails, rather than running against dirty data. */
    public static boolean isCleanupFailFast() {
        return Boolean.parseBoolean(get("cleanup.failFast", "CLEANUP_FAIL_FAST", "true"));
    }

    /** When true the cleanup plan is printed but not executed. Use to verify a new plan. */
    public static boolean isCleanupDryRun() {
        return Boolean.parseBoolean(get("cleanup.dryRun", "CLEANUP_DRY_RUN", "false"));
    }

    /**
     * Restricts cleanup to a range of plan orders, e.g. {@code "40-57"}. Empty means run all.
     *
     * The plan groups each module into its own order band — users 10-31, vendors 40-57,
     * deployment models 60-73 — so this narrows cleanup to one module when only that module's
     * tests are being run. Preferred over switching entities off in the JSON, because a
     * temporary scoping decision should not require editing the plan and remembering to
     * undo it.
     *
     * Usage: {@code mvn test -Dcleanup.orderRange=40-57}
     */
    public static String getCleanupOrderRange() {
        return get("cleanup.orderRange", "CLEANUP_ORDER_RANGE", "");
    }

    // ---------------------------------------------------------------------
    // Allure report email
    // ---------------------------------------------------------------------

    /** Master switch. Off until an SMTP server is configured, so a run never fails on email. */
    public static boolean isEmailEnabled() {
        return Boolean.parseBoolean(get("email.enabled", "EMAIL_ENABLED", "false"));
    }

    public static String getSmtpHost() {
        return required("email.smtp.host", "EMAIL_SMTP_HOST");
    }

    public static int getSmtpPort() {
        String raw = get("email.smtp.port", "EMAIL_SMTP_PORT", "587");
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Config 'email.smtp.port' must be a number, got: " + raw, e);
        }
    }

    public static boolean isSmtpAuthEnabled() {
        return Boolean.parseBoolean(get("email.smtp.auth", "EMAIL_SMTP_AUTH", "true"));
    }

    public static boolean isSmtpStartTlsEnabled() {
        return Boolean.parseBoolean(get("email.smtp.starttls", "EMAIL_SMTP_STARTTLS", "true"));
    }

    /** The From address. Many relays require this to match the authenticated account. */
    public static String getEmailFrom() {
        return required("email.from", "EMAIL_FROM");
    }

    /** Never commit these — supply via EMAIL_USERNAME / EMAIL_PASSWORD or config-local.properties. */
    public static String getEmailUsername() {
        return required("email.username", "EMAIL_USERNAME");
    }

    public static String getEmailPassword() {
        return required("email.password", "EMAIL_PASSWORD");
    }

    /** Comma-separated primary recipients. */
    public static String getEmailTo() {
        return required("email.to", "EMAIL_TO");
    }

    /** Comma-separated CC recipients; may be absent. */
    public static String getEmailCc() {
        return get("email.cc", "EMAIL_CC", "");
    }

    public static String getEmailSubjectPrefix() {
        return get("email.subject.prefix", "EMAIL_SUBJECT_PREFIX", "TPTrac Automation Report");
    }

    // ---------------------------------------------------------------------
    // Database (cleanup only — the suite itself drives the app through the UI)
    // ---------------------------------------------------------------------

    public static boolean isDbEnabled() {
        return Boolean.parseBoolean(get("db.enabled", "DB_ENABLED", "false"));
    }

    /** Full JDBC URL, e.g. jdbc:sqlserver://host:1433;databaseName=TPTrac;encrypt=true */
    public static String getDbUrl() {
        return required("db.url", "DB_URL");
    }

    /** Optional explicit driver class; modern JDBC drivers auto-register, so usually unset. */
    public static String getDbDriver() {
        return get("db.driver", "DB_DRIVER", null);
    }

    /** Never commit these — supply via DB_USERNAME / DB_PASSWORD. */
    public static String getDbUsername() {
        return required("db.username", "DB_USERNAME");
    }

    public static String getDbPassword() {
        return required("db.password", "DB_PASSWORD");
    }

    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
