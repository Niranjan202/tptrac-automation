package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Clone Template" modal on the Questionnaire Templates screen.
 *
 * Locators verified against the live DOM. Root is {@code #cloneModal}.
 * One mandatory field, {@code #cloneTemplateName}; {@code button.submit} is Save and
 * {@code #clone-dismiss} is Cancel.
 */
public class CloneTemplateDialog {

    public static final String TITLE = "Clone Template";
    public static final int NAME_MAX_LENGTH = 50;

    private final Page page;
    private final Locator root;
    private final Locator nameInput;
    private final Locator saveButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public CloneTemplateDialog(Page page) {
        this.page = page;
        this.root = page.locator("#cloneModal");
        this.nameInput = root.locator("input#cloneTemplateName");
        this.saveButton = root.locator("button.submit");
        this.cancelButton = root.locator("button#clone-dismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    @Step("Wait for the Clone Template dialog")
    public CloneTemplateDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        nameInput.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        if (!isVisible()) {
            return "";
        }
        String text = root.innerText().replaceAll("\\s+", " ").trim();
        return text.contains(TITLE) ? TITLE : "";
    }

    public String getNameValue() {
        return nameInput.count() == 0 ? "" : nameInput.inputValue();
    }

    public int getNameMaxLength() {
        if (nameInput.count() == 0) {
            return -1;
        }
        String value = nameInput.getAttribute("maxlength");
        try {
            return value == null ? -1 : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public boolean hasInvalidFields() {
        return root.locator("input.ng-invalid").count() > 0;
    }

    public List<String> getInlineValidationMessages() {
        return root.locator(".invalid-feedback, .error-msg, .text-danger, .validation-error")
                .allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean isAlertShowing() {
        return page.locator(".save-container:visible, .error-container:visible").count() > 0;
    }

    @Step("Enter the clone name: {name}")
    public CloneTemplateDialog enterName(String name) {
        Interactions.fill(page, nameInput, name);
        return this;
    }

    @Step("Click Save")
    public void submit() {
        Interactions.click(page, saveButton.first());
    }

    /**
     * Clicks the commit button once the application will actually accept it.
     *
     * The application disables this button while it validates the form, and a click in
     * that window does nothing at all - no error, no popup, no record. Only the happy
     * path waits: submit() above stays a plain click because the negative tests submit
     * invalid forms through it and assert the refusal.
     */
    @Step("Click Save (clone template) and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, saveButton, "Save (clone template)");
    }

    @Step("Clone as {name}")
    public void cloneAs(String name) {
        enterName(name);
        submitExpectingSuccess();
    }

    @Step("Cancel the Clone Template dialog")
    public void cancel() {
        Interactions.clickIfActionable(page, cancelButton.first(), 5000);
        waitUntilClosed();
    }

    @Step("Close the dialog with the X icon")
    public void close() {
        Interactions.clickIfActionable(page, closeIcon, 5000);
        waitUntilClosed();
    }

    @Step("Wait for the dialog to close")
    public CloneTemplateDialog waitUntilClosed() {
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The Clone Template dialog did not close. Its backdrop will block the next "
                            + "action, so this is reported here rather than as a later, "
                            + "unrelated click failure.", e);
        }
        return this;
    }
}
