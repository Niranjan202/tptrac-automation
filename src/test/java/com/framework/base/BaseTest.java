package com.framework.base;

import com.framework.pages.auditor.DashboardPage;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.UserManagementPage;
import com.framework.pages.auditor.components.AlertDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.ConfigReader;
import com.framework.utils.Constants;
import com.framework.utils.Interactions;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.ScreenshotType;
import io.qameta.allure.Allure;
import org.testng.ITestResult;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;

import java.io.ByteArrayInputStream;
import java.nio.file.Paths;

/**
 * Shared lifecycle and navigation helpers for every test class.
 *
 * BROWSER LIFECYCLE — one browser per TEST CLASS, not per method:
 *
 *   @BeforeClass   open the browser (only if this thread has none)
 *   @BeforeMethod  return the app to a known state, reusing the open session
 *   @AfterMethod   capture evidence on failure — the browser stays open
 *   @AfterClass    close the browser, after every method in the class has finished
 *
 * Reusing one browser across a class removes a browser launch and a fresh login from every
 * single test, which is where most of the suite's wall-clock went.
 *
 * The trade-off is that methods now share cookies and application state, which could couple
 * them to each other. {@link #resetToKnownState()} is what prevents that: it clears any
 * dialog a previous method left open and guarantees an authenticated session before the next
 * method starts. Tests therefore remain order-independent — they simply no longer pay for a
 * fresh browser to get there.
 */
public class BaseTest {

    protected Page page;

    /**
     * Attempts allowed for a single login. See {@link #performLogin()}.
     *
     * Three, because the rejection this recovers from is a server-side request check that
     * clears within an attempt or two — it is not a credential problem, which no number of
     * retries would fix.
     */
    private static final int LOGIN_ATTEMPTS = 3;

    /** How long a spinner gets to clear on its own during a state reset before a reload. */
    private static final int OVERLAY_GRACE_MS = 5000;

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    @BeforeClass(alwaysRun = true)
    public void setUpClass() {
        BrowserFactory.initBrowserIfNeeded();
        page = BrowserFactory.getPage();
    }

    /**
     * Puts the application back into a known state before each method, reusing the session.
     *
     * Runs before every method rather than only after failures, because a method that ends
     * with an alert on screen would otherwise block the next method's first click behind a
     * modal backdrop.
     */
    @BeforeMethod(alwaysRun = true)
    public void resetToKnownState() {
        // A previous method may have closed the browser through an unrecoverable error.
        BrowserFactory.initBrowserIfNeeded();
        page = BrowserFactory.getPage();

        dismissOpenDialogs();
        recoverFromStuckOverlay();
    }

    /**
     * Reloads the application when a dialog or spinner refuses to clear.
     *
     * One hung request leaves TPTrac showing its spinner over an open modal, with nothing
     * clickable underneath: {@link #dismissOpenDialogs()} cannot close that dialog, because the
     * overlay swallows the click on its own close button. The state then survives into every
     * following method, since the class shares one browser. On a full run this cost eight tests
     * in Vendor User Management — each failing with the identical "still showing its loading
     * spinner" message, none of them a real defect — and skipped two more.
     *
     * A hard navigation to the application root discards that DOM. The session cookie survives
     * it, and where the server has dropped the session, the next {@link #ensureLoggedIn()} logs
     * in again. Failure here is reported and swallowed: a reset that cannot reload must not
     * become the reported cause of the test's failure.
     */
    private void recoverFromStuckOverlay() {
        if (!BrowserFactory.isInitialised() || !isBlockedByOverlay()) {
            return;
        }
        System.out.println("State reset: a dialog or spinner would not clear — "
                + "reloading the application before the next test.");
        try {
            Interactions.navigate(page, applicationBaseUrl());
        } catch (RuntimeException e) {
            System.out.println("Could not reload the application during the state reset: "
                    + e.getMessage());
        }
        // A HARD RELOAD SILENTLY INVALIDATES THE SESSION, so the next test must sign in again.
        //
        // This is an Angular application holding its token in memory. Reloading throws that
        // token away, but the cookie survives and the shell still renders the navigation bar —
        // so the page LOOKS signed in, isAuthenticated() agreed, and no new login happened. The
        // next action that called the server came back "Invalid session, please re-login.",
        // whose popup then blocked everything behind it.
        //
        // That is the chain that cost a full run eight tests across five modules: one modal that
        // would not close, a reload to clear it, and every module after it working against a
        // session the server had already rejected.
        sessionNeedsRefresh = true;
    }

    /**
     * Set when something has invalidated the in-memory session without the page looking any
     * different — currently only a hard reload. Cleared once a fresh login has been performed.
     */
    private boolean sessionNeedsRefresh = false;

    /**
     * True when the session must be re-established before the page can be trusted.
     *
     * Exposed so the vendor base class, which overrides {@link #isAuthenticated()} to look at a
     * different navigation bar, applies the same rule — otherwise the vendor half of the chain
     * would keep working against a session the server has dropped.
     */
    protected final boolean sessionRefreshRequired() {
        return sessionNeedsRefresh;
    }

    /** Called once a fresh sign-in has succeeded. */
    protected final void sessionRefreshed() {
        sessionNeedsRefresh = false;
    }

    /**
     * Everything that can cover the page and swallow the next test's clicks.
     *
     * ONE LIST, checked in both places below. They were previously two different lists, and the
     * gap was silent: a lingering alert passed the entry check but not the re-check, so the reload
     * never happened and the next test met a page where nothing was clickable.
     *
     *   - the spinner, raised during every server round-trip
     *   - ".modal.show", a dialog the application left open
     *   - ".modal-backdrop", the shade behind a dialog. It OUTLIVES the dialog when the
     *     application fails to tear it down, so the page looks usable and is not: a Jenkins run
     *     logged "still showing '.modal-backdrop' after 60000ms" six times and lost four vendor
     *     tests to it, each waiting a full minute for a field it could never reach.
     *   - ".error-container", the alert used for an expired session
     */
    private static final String[] BLOCKING_OVERLAYS = {
        Interactions.LOADING_SPINNER, ".modal.show", ".modal-backdrop", ".error-container"
    };

    /** True when an overlay is still covering the page after being given time to clear. */
    private boolean isBlockedByOverlay() {
        if (!anyOverlayShowing()) {
            return false;
        }
        try {
            // A merely slow request deserves the chance to finish before we resort to a reload.
            Interactions.waitForLoadingToFinish(page, OVERLAY_GRACE_MS);
        } catch (RuntimeException e) {
            // Still spinning: that is exactly the case the reload exists for.
        }
        return anyOverlayShowing();
    }

    private boolean anyOverlayShowing() {
        for (String selector : BLOCKING_OVERLAYS) {
            if (isShowing(selector)) {
                return true;
            }
        }
        return false;
    }

    private boolean isShowing(String selector) {
        try {
            var locator = page.locator(selector);
            return locator.count() > 0 && locator.first().isVisible();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @AfterMethod(alwaysRun = true)
    public void captureEvidenceOnFailure(ITestResult result) {
        if (result.getStatus() != ITestResult.FAILURE || !BrowserFactory.isInitialised()) {
            return;
        }
        try {
            String screenshotPath = Constants.SCREENSHOT_DIR + result.getName() + "_"
                    + System.currentTimeMillis() + ".png";

            byte[] screenshotBytes = page.screenshot(new Page.ScreenshotOptions()
                    .setPath(Paths.get(screenshotPath))
                    .setType(ScreenshotType.PNG)
                    .setFullPage(true));

            // Saved to disk only; the report attachment is made later by
            // AllureResultsEnhancer, which puts it on the FAILED TEST itself.
            //
            // Attaching from here does not do that. By the time TestNG runs @AfterMethod, Allure
            // has already closed the test case, so the screenshot landed on the teardown fixture
            // instead — present in the report but buried under "tear down", and absent from the
            // test's own result. The video could not be attached from here at all: Playwright
            // only writes a .webm out when the browser context closes, which happens in
            // @AfterClass, long after this runs.
            System.out.println("Screenshot saved: " + screenshotPath);
        } catch (RuntimeException e) {
            // Never let evidence capture mask the actual test failure.
            System.out.println("Could not capture a failure screenshot: " + e.getMessage());
        }
        // The browser deliberately stays open — @AfterClass closes it.
    }

    @AfterClass(alwaysRun = true)
    public void tearDownClass() {
        BrowserFactory.closeBrowser();
    }

    // ------------------------------------------------------------------
    // Reusable session helpers
    // ------------------------------------------------------------------

    /**
     * The application this test class drives, for the paths shared by both suites.
     *
     * TPTrac is two deployments — the auditor host and the vendor host — and a state reset has
     * to reload the one the class is actually signed into. Overridden by {@code VendorBaseTest};
     * everything else inherits the auditor default.
     */
    protected String applicationBaseUrl() {
        return ConfigReader.getBaseUrl();
    }

    /**
     * Guarantees an authenticated session, logging in only when one is not already active.
     *
     * This is what makes browser reuse pay off: the first method in a class logs in, and the
     * rest reuse that session. It still logs in on demand, so a method that logs out (or one
     * whose session the server dropped) is handled without any ordering assumption.
     */
    protected void ensureLoggedIn() {
        if (isAuthenticated()) {
            return;
        }
        performLogin();
    }

    /** Forces a fresh login even if a session is already active. */
    protected DashboardPage loginAsAuditor() {
        if (!isAuthenticated()) {
            return performLogin();
        }
        return new DashboardPage(page);
    }

    /** Logs in if needed, then opens User Management — the entry point for the Users tests. */
    protected UserManagementPage loginAndOpenUserManagement() {
        ensureLoggedIn();
        return new NavBar(page).openUsers();
    }

    /**
     * Signs in, retrying when TPTrac refuses the attempt for a reason unrelated to the
     * credentials.
     *
     * The QA server intermittently answers a perfectly valid login with a "Failure — Request is
     * not safe" popup: a request-validation rejection raised before the credentials are ever
     * checked. The browser then simply stays on the login page, so the wait for the dashboard
     * runs out its timeout and the test fails with a misleading "the dashboard never appeared".
     * On a full run this hit Download Questions and, because eleven of its tests depend on the
     * first one, took twelve tests with it.
     *
     * Retrying is right precisely because this is not a credential failure — bad credentials
     * produce the same popup with a different message, and would simply exhaust the attempts
     * and fail, which is the correct outcome. The rejection is dismissed and the login page
     * reopened between attempts, so each try starts from a clean form.
     */
    private DashboardPage performLogin() {
        RuntimeException lastFailure = null;

        for (int attempt = 1; attempt <= LOGIN_ATTEMPTS; attempt++) {
            try {
                new LoginPage(page)
                        .open(ConfigReader.getBaseUrl())
                        .loginAs(ConfigReader.getAuditorUsername(), ConfigReader.getAuditorPassword());
                DashboardPage dashboard = new DashboardPage(page).waitUntilLoaded();
                // The session is live again, so the page can be trusted from here.
                sessionRefreshed();
                return dashboard;
            } catch (RuntimeException e) {
                lastFailure = e;
                String rejection = clearLoginRejection();
                System.out.printf("[login] attempt %d of %d did not reach the dashboard%s%n",
                        attempt, LOGIN_ATTEMPTS,
                        rejection.isEmpty() ? "" : " — the application said: \"" + rejection + "\"");
            }
        }
        throw lastFailure;
    }

    /**
     * Dismisses the popup TPTrac raises when it refuses a login, returning its message so the
     * reason appears in the log rather than being swallowed.
     */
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
            // The popup vanished while it was being read; nothing to report and nothing to clear.
            return "";
        }
    }

    /**
     * True when the app is showing an authenticated screen.
     *
     * Checks for the nav bar and the absence of the session-expiry popup, rather than for a
     * cookie: TPTrac can hold a cookie whose session the server has already invalidated, and
     * that state looks logged in until the next request fails.
     */
    protected boolean isAuthenticated() {
        if (!BrowserFactory.isInitialised()) {
            return false;
        }
        // Checked before anything on the page is, because the page is exactly what cannot be
        // trusted here: after a hard reload it renders as a signed-in application while the
        // server has already dropped the session.
        if (sessionRefreshRequired()) {
            return false;
        }
        try {
            if (new SessionExpiredDialog(page).isShowing()) {
                return false;
            }
            String url = page.url();
            if (url == null || url.isBlank() || url.equals("about:blank") || url.contains("/login")) {
                return false;
            }
            return new NavBar(page).isDisplayed();
        } catch (RuntimeException e) {
            // A closed page or a navigation in flight both mean "not usable" here.
            return false;
        }
    }

    /**
     * Clears any alert, session popup or open modal left behind by the previous method.
     * Safe to call when nothing is open.
     */
    protected void dismissOpenDialogs() {
        if (!BrowserFactory.isInitialised()) {
            return;
        }
        try {
            SessionExpiredDialog sessionDialog = new SessionExpiredDialog(page);
            if (sessionDialog.isShowing()) {
                sessionDialog.dismiss();
                return; // the next ensureLoggedIn() will re-authenticate
            }

            // A Yes/No confirmation must be DECLINED here, not accepted. AlertDialog.dismiss()
            // clicks .alrt-btn, which on a confirmation is "Yes" — so using it during a state
            // reset could commit whatever the previous method left half-done. Prefer "No".
            var declineButton = page.locator(".alrt-btn1:visible");
            if (declineButton.count() > 0) {
                declineButton.first().click();
                waitForBackdropToClear();
            } else {
                AlertDialog alert = new AlertDialog(page);
                if (alert.isVisible()) {
                    alert.dismiss();
                }
            }

            closeAnyOpenModal();
        } catch (RuntimeException e) {
            System.out.println("State reset could not complete cleanly: " + e.getMessage());
        }
    }

    /** Waits briefly for a dismissed dialog's backdrop to fade, ignoring it if it lingers. */
    private void waitForBackdropToClear() {
        try {
            page.locator(".modal-backdrop").first()
                    .waitFor(new com.microsoft.playwright.Locator.WaitForOptions()
                            .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN)
                            .setTimeout(5000));
        } catch (RuntimeException e) {
            // Best effort — closeAnyOpenModal() gets the next attempt.
        }
    }

    /**
     * Closes a modal a previous method left open, so its backdrop cannot block the next one.
     *
     * The click is BOUNDED and TOLERANT — {@link Interactions#clickIfActionable} rather than a
     * raw {@code .click()}. A raw click here can itself take the entire configured timeout if
     * the button does not cooperate, and because this whole method runs inside
     * {@link #dismissOpenDialogs()}'s try/catch, that failure is swallowed silently: the safety
     * net this method exists to provide would then consume the very time budget it was meant to
     * protect, and the modal survives anyway. This is exactly what let a leftover Add Vendor
     * User dialog block a click in an unrelated later test, sixty seconds later, with nothing in
     * the failure pointing back to this method.
     */
    private void closeAnyOpenModal() {
        var modal = page.locator(".modal.show");
        if (modal.count() == 0 || !modal.first().isVisible()) {
            return;
        }
        var cancel = modal.first().locator("button.modalbuttoncancel, button.close");
        if (cancel.count() > 0) {
            Interactions.clickIfActionable(page, cancel.first(), 5000);
            try {
                page.locator(".modal-backdrop").first()
                        .waitFor(new com.microsoft.playwright.Locator.WaitForOptions()
                                .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN)
                                .setTimeout(5000));
            } catch (RuntimeException e) {
                // Best effort — recoverFromStuckOverlay() gets the next attempt.
            }
        }
    }
}
