package com.framework.pages.auditor.components;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

/**
 * The application-wide alert popup (".error-container").
 *
 * TPTrac reuses this same markup for both success and failure messages, so it is
 * modelled once here rather than duplicated across page objects. Structure:
 *
 *   .error-container
 *     .alrt-title   -> "Failure" / "Success"
 *     .alrt-msg     -> the message text
 *     .alrt-btn     -> the "OK" dismiss button
 */
public class AlertDialog {

    private final Page page;
    private final Locator root;
    private final Locator title;
    private final Locator message;
    private final Locator okButton;

    public AlertDialog(Page page) {
        this.page = page;
        this.root = page.locator(".error-container");
        this.title = root.locator(".alrt-title");
        this.message = root.locator(".alrt-msg");
        this.okButton = root.locator(".alrt-btn");
    }

    /** Waits for the popup to appear. Call before reading the title or message. */
    @Step("Wait for the alert popup")
    public AlertDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.isVisible();
    }

    /** "Failure" or "Success". */
    public String getTitle() {
        return title.textContent().trim();
    }

    public String getMessage() {
        return message.textContent().trim();
    }

    @Step("Dismiss the alert popup")
    public void dismiss() {
        com.framework.utils.Interactions.click(page, okButton);
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }
}
