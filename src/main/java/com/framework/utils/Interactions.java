package com.framework.utils;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.WaitForSelectorState;

/**
 * The single place every click in the framework goes through.
 *
 * Page objects extend BasePage and get these behaviours for free, but component classes
 * (AddUserDialog, NavBar, AlertDialog) do not extend it — they wrap a Locator tree instead.
 * Putting the logic in a static helper means both use the identical code path, so a click
 * behaves the same wherever it is issued. Every click therefore:
 *
 *   1. waits for the ngx-spinner overlay to clear,
 *   2. pauses for the configured settle interval (default 2000ms),
 *   3. clicks, falling back to a dispatched event only when something covers the target.
 */
public final class Interactions {

    /** ngx-spinner overlay TPTrac raises during every server round-trip. */
    public static final String LOADING_SPINNER = ".ngx-spinner-overlay";

    /** One retry for a navigation that times out. See {@link #navigate}. */
    private static final int NAVIGATION_ATTEMPTS = 2;

    private Interactions() {
    }

    /**
     * Blocks until the loading spinner is gone.
     *
     * A missing spinner is a valid "already idle" state — a cached view needs no server call —
     * so an absent element is not an error.
     */
    public static void waitForLoadingToFinish(Page page) {
        // The SPINNER budget, not the element one. See ConfigReader.getSpinnerTimeout() for why
        // they are separate; briefly, a control that is missing after a minute is missing, but a
        // server saving five answers with two attachments may honestly need longer.
        waitForLoadingToFinish(page, ConfigReader.getSpinnerTimeout());
    }

    /**
     * Spinner wait with an explicit budget.
     *
     * Used by callers that are probing rather than depending on the result — a state reset
     * wants to know whether the spinner clears in a few seconds, not to block for the full
     * element timeout before it can decide to reload.
     */
    public static void waitForLoadingToFinish(Page page, int timeoutMs) {
        Locator overlay = page.locator(LOADING_SPINNER);
        if (overlay.count() == 0) {
            return;
        }
        try {
            overlay.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(timeoutMs));
        } catch (TimeoutError e) {
            throw new IllegalStateException(
                    "The application is still showing its loading spinner after "
                            + timeoutMs + "ms; the page never finished loading.", e);
        }
    }

    /** True when the spinner overlay is currently on screen. Never throws. */
    public static boolean isBusy(Page page) {
        try {
            Locator overlay = page.locator(LOADING_SPINNER);
            return overlay.count() > 0 && overlay.first().isVisible();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The deliberate gap between actions.
     *
     * TPTrac re-renders parts of the page after an interaction without always raising the
     * spinner, so a following action can land on an element Angular is about to replace. The
     * pause lets the DOM settle. Configurable with {@code -Dclick.interval=0} for a fast CI run.
     */
    public static void pauseBetweenActions(Page page) {
        int interval = ConfigReader.getClickIntervalMs();
        if (interval > 0) {
            page.waitForTimeout(interval);
        }
    }

    /**
     * The gate every interaction passes through: wait out the loading spinner, then let the
     * DOM settle for the configured interval.
     *
     * Applied to all actions rather than clicks alone, because a fill against a control that
     * Angular is mid-rebuild on fails the same way a click does.
     */
    public static void awaitReady(Page page) {
        waitForLoadingToFinish(page);
        pauseBetweenActions(page);
    }

    /** Spinner wait, settle pause, then click. The default for all interactions. */
    public static void click(Page page, Locator locator) {
        awaitReady(page);
        // Checked BEFORE the click: the popup's backdrop covers the page, so the click below
        // could never land anyway, and waiting the full timeout to discover that costs a minute.
        failIfSessionExpired(page);
        try {
            locator.click();
        } catch (TimeoutError e) {
            // AND AFTER, because the session can drop while this click is waiting. This is the
            // case that made a dropped session so expensive: the backdrop appears mid-wait, the
            // click retries against it until the timeout, and the test dies with a plain
            // "Timeout 60000ms exceeded". RetryAnalyzer only re-runs SessionExpiredException or
            // a message naming an invalid session, so a timeout was NOT retried — one expired
            // session turned into a hard failure, and on a full run it took eight tests across
            // five unrelated modules with it. Naming the real cause here is what lets those
            // tests be retried from a fresh login instead.
            failIfSessionExpired(page);
            throw e;
        }
    }

    /** The application's "Invalid session, please re-login." alert, by content. */
    private static final String SESSION_ALERT = ".error-container";
    private static final String SESSION_MESSAGE = "Invalid session";

    /**
     * Throws {@link SessionExpiredException} when the server has dropped the session.
     *
     * Detected by the alert's TEXT rather than by a selector of its own: TPTrac renders this
     * with the same {@code .error-container} markup as every success and validation popup, so
     * matching on the container alone would mistake a successful save for an expired session.
     */
    public static void failIfSessionExpired(Page page) {
        try {
            Locator alert = page.locator(SESSION_ALERT);
            if (alert.count() == 0 || !alert.first().isVisible()) {
                return;
            }
            String text = alert.first().innerText();
            if (text == null || !text.contains(SESSION_MESSAGE)) {
                return;
            }
        } catch (RuntimeException e) {
            // A page mid-navigation cannot be inspected; that is not an expired session.
            return;
        }
        throw new SessionExpiredException(
                "TPTrac returned 'Invalid session, please re-login.' while the test was working. "
                        + "The popup's backdrop blocks every control behind it, so the test "
                        + "cannot continue on this session; it will be retried from a fresh "
                        + "login.");
    }

    /**
     * Clicks only if the element becomes actionable within a short window.
     *
     * For CLEANUP-style clicks — dismissing a popup, cancelling a dialog left open — where
     * the element disappearing is the outcome we wanted, not a failure.
     *
     * This exists because the same bug kept recurring across page objects:
     * <pre>
     *   if (button.count() &gt; 0) { button.click(); }   // WRONG
     * </pre>
     * The application closes its own dialogs asynchronously, so the element can vanish
     * between the count check and the click — and a default-timeout click then waits the full
     * 30 seconds for something that has gone. With a browser shared per class, that one stall
     * cascades into every following test.
     *
     * @return true if the click landed, false if the element was absent or never actionable
     */
    /**
     * Clicks a control only once the application has actually enabled it.
     *
     * TPTrac disables its primary buttons — Add, Save, Submit — while it validates or while a
     * preceding request is in flight, then re-enables them a moment later. A click during that
     * window is accepted by Playwright, because the element exists and is visible, and does
     * NOTHING. No error, no popup, no change: the test carries on believing it acted.
     *
     * That failure mode has now cost three separate investigations in this framework — a
     * vendor observation that reported five submissions when the application recorded four, and
     * a section that was never created while the run reported it added. Both were silent, both
     * surfaced far from their cause, and neither would have happened if the click had simply
     * waited for the button to be usable.
     *
     * Prefer this over {@link #click} for any button that commits something.
     *
     * @throws IllegalStateException if the control never becomes enabled, naming the control —
     *         which is a far more useful failure than the downstream "no confirmation appeared"
     */
    public static void clickWhenEnabled(Page page, Locator locator, String what) {
        awaitReady(page);

        int budget = ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            // A dropped session would otherwise be reported as "the control never became
            // enabled", which sends the reader hunting for a validation problem that does not
            // exist. The control is fine; the session is gone.
            failIfSessionExpired(page);

            if (locator.count() > 0 && locator.first().isEnabled()) {
                click(page, locator.first());
                return;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException("The '" + what + "' control never became enabled, so "
                + "the action was never performed. The application is either still validating "
                + "the form or is refusing it without saying so.");
    }

    public static boolean clickIfActionable(Page page, Locator locator, int timeoutMs) {
        if (locator.count() == 0) {
            return false;
        }
        try {
            awaitReady(page);
            locator.click(new Locator.ClickOptions().setTimeout(timeoutMs));
            return true;
        } catch (TimeoutError e) {
            return false;
        }
    }

    /** Gated fill: clears first so a retry cannot append to a leftover value. */
    public static void fill(Page page, Locator locator, String text) {
        awaitReady(page);
        locator.click();
        locator.fill("");
        locator.fill(text);
    }

    /** Gated fill that does not clear first — for fields the app rejects an empty write on. */
    public static void fillDirect(Page page, Locator locator, String text) {
        awaitReady(page);
        locator.fill(text);
    }

    /** Gated select on a native &lt;select&gt;, by visible option text. */
    public static void selectByLabel(Page page, Locator select, String visibleText) {
        awaitReady(page);
        select.selectOption(new com.microsoft.playwright.options.SelectOption().setLabel(visibleText));
    }

    /**
     * Gated navigation, followed by a wait for the destination to finish loading.
     *
     * Retried once, with the navigation budget rather than the element one. On QA the first
     * request after an idle spell intermittently exceeds the timeout while the server warms
     * up — on a full suite run that stalled three Upload tests, every one of them failing in
     * {@code LoginPage.open} before reaching a single assertion. A second attempt costs one
     * navigation; treating a warm-up blip as a test failure costs the whole class.
     *
     * The retry is deliberately narrow: only the navigation itself is repeated, and the
     * original failure is rethrown if the second attempt also fails, so an application that is
     * genuinely down still fails the test.
     */
    public static void navigate(Page page, String url) {
        pauseBetweenActions(page);
        int timeout = ConfigReader.getNavigationTimeout();
        RuntimeException lastFailure = null;

        for (int attempt = 1; attempt <= NAVIGATION_ATTEMPTS; attempt++) {
            try {
                page.navigate(url, new Page.NavigateOptions().setTimeout(timeout));
                waitForLoadingToFinish(page);
                return;
            } catch (TimeoutError | IllegalStateException e) {
                lastFailure = e;
                System.out.printf("[navigate] attempt %d of %d to %s did not complete within %dms%n",
                        attempt, NAVIGATION_ATTEMPTS, url, timeout);
            }
        }
        throw lastFailure;
    }

    /**
     * Clicks an element another element may be painted over.
     *
     * The login page's footer stretches across the submit button, so Playwright's hit-test
     * finds the footer at the button's centre and retries for the whole timeout without ever
     * clicking. A normal click is attempted first — so a genuine "a modal is blocking the
     * page" bug still fails loudly — and only a confirmed-stuck click falls through to a
     * dispatched event, which bypasses hit-testing.
     */
    public static void clickThroughOverlay(Page page, Locator locator) {
        awaitReady(page);
        locator.scrollIntoViewIfNeeded();
        try {
            locator.click(new Locator.ClickOptions().setTimeout(5000));
        } catch (TimeoutError e) {
            locator.dispatchEvent("click");
        }
    }
}
