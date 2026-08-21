package com.framework.base;

import com.framework.pages.auditor.components.AlertDialog;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.DashboardPage;
import com.framework.pages.vendor.LoginPage;
import com.framework.pages.vendor.components.NavBar;
import com.framework.utils.ConfigReader;

/**
 * Shared session handling for the VENDOR application.
 *
 * Everything about the browser lifecycle — one browser per class, evidence capture on failure,
 * the state reset before each method — is inherited from {@link BaseTest} unchanged, because
 * none of it is specific to which TPTrac deployment is open. What differs is only the three
 * things that identify an application: its URL, its login, and how you tell a signed-in screen
 * from a signed-out one. Those are what this class overrides.
 *
 * WHY A SUBCLASS RATHER THAN A FLAG: a boolean on BaseTest would leave every session helper
 * asking which application it is talking to, and one missed branch would silently log the
 * vendor suite into the auditor host. Here a vendor test cannot reach the auditor login even
 * by accident — {@link #ensureLoggedIn()} is overridden, so the inherited helpers resolve to
 * the vendor implementation.
 *
 * DATA DEPENDENCY: the vendor account, its vendor record and the assessment it answers are all
 * created by the AUDITOR suite and hard-deleted by the cleanup layer before every run. The
 * vendor classes therefore run after the auditor ones in testng.xml, and a vendor class run on
 * its own needs {@code -Dcleanup.enabled=false} so cleanup does not delete the very data it
 * is about to look for.
 */
public class VendorBaseTest extends BaseTest {

    /** Attempts allowed for a single vendor login, for the reason given in BaseTest. */
    private static final int LOGIN_ATTEMPTS = 3;

    @Override
    protected String applicationBaseUrl() {
        return ConfigReader.getVendorBaseUrl();
    }

    /**
     * True when the vendor application is showing an authenticated screen.
     *
     * Checks the vendor nav bar, not the auditor one: the two applications render different
     * navigation, so the inherited check would report "not logged in" for a perfectly good
     * vendor session and log in again on every single method.
     */
    @Override
    protected boolean isAuthenticated() {
        if (!BrowserFactory.isInitialised()) {
            return false;
        }
        // Same rule as the auditor side: after a hard reload the vendor shell still renders its
        // navigation, so the page looks signed in while the server has already dropped the
        // session. Only a fresh login clears this.
        if (sessionRefreshRequired()) {
            return false;
        }
        try {
            String url = page.url();
            if (url == null || url.isBlank() || url.equals("about:blank")
                    || url.toLowerCase().contains("/login")) {
                return false;
            }
            return new NavBar(page).isDisplayed();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Guarantees a vendor session, logging in only when one is not already active. */
    @Override
    protected void ensureLoggedIn() {
        if (isAuthenticated()) {
            return;
        }
        performVendorLogin();
    }

    /** Logs in if needed, then opens the Assessment screen — the vendor suite's entry point. */
    protected AssessmentPage loginAndOpenAssessments() {
        ensureLoggedIn();
        return new NavBar(page).openAssessment();
    }

    /** Logs in if needed and returns the dashboard. */
    protected DashboardPage loginAsVendor() {
        ensureLoggedIn();
        return new DashboardPage(page);
    }

    /**
     * Signs in, retrying when the application refuses the attempt for a reason unrelated to the
     * credentials — the same "Request is not safe" rejection the auditor login recovers from,
     * since both deployments sit behind the same request validation.
     */
    private DashboardPage performVendorLogin() {
        RuntimeException lastFailure = null;

        for (int attempt = 1; attempt <= LOGIN_ATTEMPTS; attempt++) {
            try {
                LoginPage login = new LoginPage(page).open(ConfigReader.getVendorBaseUrl());
                login.loginAs(ConfigReader.getVendorUsername(), ConfigReader.getVendorPassword());
                DashboardPage dashboard = new DashboardPage(page).waitUntilLoaded();
                sessionRefreshed();
                return dashboard;
            } catch (RuntimeException e) {
                lastFailure = e;

                // An expired password is not a retryable condition: it needs a human to set a
                // new one, and retrying would just fail three times and report a timeout.
                if (new LoginPage(page).isPasswordChangeRequired()) {
                    throw new IllegalStateException(
                            "The vendor account " + ConfigReader.getVendorUsername()
                                    + " must change its password before it can sign in. "
                                    + "Set a new one manually, then update vendor.password in "
                                    + "config-local.properties.", e);
                }

                String rejection = clearLoginRejection();
                System.out.printf("[vendor login] attempt %d of %d did not reach the dashboard%s%n",
                        attempt, LOGIN_ATTEMPTS,
                        rejection.isEmpty() ? "" : " — the application said: \"" + rejection + "\"");
            }
        }
        throw lastFailure;
    }

    /** Dismisses the popup shown when a login is refused, returning its message for the log. */
    private String clearLoginRejection() {
        try {
            AlertDialog alert = new AlertDialog(page);
            if (!alert.isVisible()) {
                return "";
            }
            String message = alert.getMessage();
            alert.dismiss();
            return message;
        } catch (RuntimeException e) {
            return "";
        }
    }
}
