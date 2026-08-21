package com.framework.pages;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

public abstract class BasePage {

    protected final Page page;

    protected BasePage(Page page) {
        this.page = page;
    }

    protected void navigate(String url) {
        Interactions.navigate(page, url);
    }

    /**
     * Clicks once the app is idle, after the configured settle interval.
     *
     * TPTrac overlays an ngx-spinner during every server call; while it is up it covers the
     * page, so a click either lands on the overlay or times out waiting for the target to
     * become "stable" — which is exactly how the Add New User button looked like a bad
     * locator when it was fine. Delegates to {@link Interactions} so page objects and
     * component classes share one implementation.
     */
    protected void click(Locator locator) {
        Interactions.click(page, locator);
    }

    /** Escape hatch for the rare click that must happen while the app is busy. */
    protected void clickWithoutWaiting(Locator locator) {
        locator.click();
    }

    /** Clicks an element another element may be painted over. See {@link Interactions}. */
    protected void clickThroughOverlay(Locator locator) {
        Interactions.clickThroughOverlay(page, locator);
    }

    protected void fill(Locator locator, String text) {
        Interactions.fillDirect(page, locator, text);
    }

    /**
     * Focuses the field before filling it. Required for inputs that render with a
     * {@code readonly} attribute which the app clears on focus (an anti-autofill
     * pattern) — a bare {@link #fill} throws "Element is not editable" on those.
     */
    protected void focusAndFill(Locator locator, String text) {
        Interactions.fill(page, locator, text);
    }

    protected String getText(Locator locator) {
        return locator.textContent();
    }

    protected boolean isVisible(Locator locator) {
        return locator.isVisible();
    }

    protected void waitForVisible(Locator locator) {
        locator.waitFor(new Locator.WaitForOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.VISIBLE));
    }

    protected void waitForHidden(Locator locator) {
        locator.waitFor(new Locator.WaitForOptions()
                .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN));
    }

    /**
     * Visibility check that tolerates an element which is not in the DOM yet.
     *
     * {@link #isVisible} throws when the selector matches nothing, which makes it unusable
     * for asserting that something is absent — this returns false instead.
     */
    protected boolean isPresentAndVisible(Locator locator) {
        return locator.count() > 0 && locator.first().isVisible();
    }

    /** Clears a field before typing, so a retry does not append to a previous value. */
    protected void clearAndFill(Locator locator, String text) {
        Interactions.fill(page, locator, text);
    }

    /** Selects a &lt;select&gt; option by its visible text. */
    protected void selectByLabel(Locator select, String visibleText) {
        Interactions.selectByLabel(page, select, visibleText);
    }

    /** Visible text of every option in a &lt;select&gt;, trimmed. */
    protected java.util.List<String> optionLabels(Locator select) {
        return select.locator("option").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    protected boolean isEnabled(Locator locator) {
        return locator.isEnabled();
    }

    /** Waits for the app's in-flight XHRs to settle. Used after actions that reload a grid. */
    protected void waitForNetworkIdle() {
        page.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE);
    }

    /** CSS of the ngx-spinner overlay TPTrac shows during every server round-trip. */
    public static final String LOADING_SPINNER = Interactions.LOADING_SPINNER;

    /** The modal backdrop, which also blocks clicks while a dialog is animating. */
    private static final String MODAL_BACKDROP = ".modal-backdrop";

    /**
     * Blocks until the loading spinner is gone, so the next action cannot be swallowed
     * by the overlay.
     *
     * The spinner is often absent entirely (a cached view needs no server call), so a
     * missing element is a valid "already idle" state, not a failure.
     */
    public void waitForLoadingToFinish() {
        Interactions.waitForLoadingToFinish(page);
    }

    /**
     * Waits for the spinner AND any leftover modal backdrop to clear. Use before clicking
     * something on the page behind a dialog that was just dismissed — Bootstrap leaves the
     * backdrop in the DOM for the length of its fade-out.
     */
    protected void waitForOverlaysToClear() {
        waitForLoadingToFinish();
        waitUntilGone(MODAL_BACKDROP);
    }

    private void waitUntilGone(String selector) {
        Locator overlay = page.locator(selector);
        if (overlay.count() == 0) {
            return;
        }
        try {
            overlay.first().waitFor(new Locator.WaitForOptions()
                    .setState(com.microsoft.playwright.options.WaitForSelectorState.HIDDEN)
                    .setTimeout(com.framework.utils.ConfigReader.getTimeout()));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The application is still showing '" + selector + "' after "
                            + com.framework.utils.ConfigReader.getTimeout()
                            + "ms. The page never finished loading.", e);
        }
    }
}
