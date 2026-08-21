package com.framework.pages.auditor.components;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

/**
 * The "Invalid session, please re-login." popup.
 *
 * TPTrac renders it with the same {@code .error-container} markup as every other alert,
 * distinguished only by the title "Session". It is therefore not a different widget — it
 * is the standard alert carrying a specific message — which is why it is detected by
 * content rather than by a dedicated selector.
 *
 * It appears when the server rejects the current session: after an idle period, after a
 * full page reload (this is an Angular SPA, so a hard navigation discards the in-memory
 * token), or when the same account signs in elsewhere and displaces this session.
 *
 * When it appears mid-test the test cannot continue — the page behind it is blocked by a
 * modal backdrop. The framework's answer is to detect it, fail the test with a clear
 * message, and let {@code RetryAnalyzer} re-run that test from a fresh login.
 */
public class SessionExpiredDialog {

    public static final String TITLE = "Session";
    public static final String MESSAGE_FRAGMENT = "Invalid session";

    private final Page page;
    private final Locator root;
    private final Locator okButton;

    public SessionExpiredDialog(Page page) {
        this.page = page;
        this.root = page.locator(".error-container");
        this.okButton = root.locator(".alrt-btn");
    }

    /**
     * True only when the alert currently on screen is the session-expiry one — a success
     * or validation alert uses the same container and must not be mistaken for it.
     */
    public boolean isShowing() {
        if (root.count() == 0 || !root.first().isVisible()) {
            return false;
        }
        String text = root.first().innerText();
        return text != null && text.contains(MESSAGE_FRAGMENT);
    }

    @Step("Dismiss the 'Invalid session' popup")
    public void dismiss() {
        if (!isShowing() || okButton.count() == 0) {
            return;
        }
        // A DIRECT click, deliberately not the framework's shared one. That helper now aborts
        // with SessionExpiredException the moment it sees this popup, which is right everywhere
        // else — the backdrop makes every other control unclickable — but here it would refuse
        // to close the very popup it is complaining about, and the session could never be
        // recovered. This button sits ON TOP of the backdrop, so it is clickable.
        try {
            okButton.first().click(new Locator.ClickOptions().setTimeout(10_000));
        } catch (RuntimeException e) {
            // The reset that follows reloads the application, which clears it either way.
            System.out.println("Could not dismiss the session popup: " + e.getMessage());
        }
    }
}
