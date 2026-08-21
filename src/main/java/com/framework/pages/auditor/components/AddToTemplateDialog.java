package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add to Questionnaire Template" modal on the Questionnaire Library screen.
 *
 * Locators verified against the live DOM. Root is {@code #addToTemplate}.
 *
 * Two mutually exclusive modes, chosen by radio:
 *   #rd1 "Existing Not Published Template" -> reveals the ng-multiselect #exstTemplateName
 *   #rd2 "New Template"                    -> reveals the text input #newName
 * Only one of the two fields is in the DOM at a time — Angular swaps them — so a test that
 * checks which field is present is checking the mode itself.
 *
 * EVERY locator here is scoped to the root. The ids #rd1 and #rd2 are ALSO used by the Publish
 * dialog on the Templates screen, so an unscoped page.locator("#rd1") is ambiguous the moment
 * both modals exist in the DOM.
 *
 * Buttons: {@code button.submit} is Add, {@code #template-dismiss} is Cancel.
 */
public class AddToTemplateDialog {

    public static final String TITLE = "Add to Questionnaire Template";
    public static final String LABEL_EXISTING = "Existing Not Published Template";
    public static final String LABEL_NEW = "New Template";

    /** The app's own hint on the name field. Kept here so tests assert the real text. */
    public static final String NAME_PLACEHOLDER = "Range: 1-50, Allowed: (A-Z,a-z,0-9,-,_)";
    public static final int NAME_MAX_LENGTH = 50;

    private final Page page;
    private final Locator root;

    private final Locator existingTemplateRadio;
    private final Locator newTemplateRadio;
    private final Locator existingTemplateDropdown;
    private final Locator newNameInput;
    private final Locator addButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddToTemplateDialog(Page page) {
        this.page = page;
        this.root = page.locator("#addToTemplate");

        this.existingTemplateRadio = root.locator("input[type=radio][value='existingTemp']");
        this.newTemplateRadio = root.locator("input[type=radio][value='newTemp']");
        this.existingTemplateDropdown =
                root.locator("ng-multiselect-dropdown#exstTemplateName");
        this.newNameInput = root.locator("input#newName");

        this.addButton = root.locator("button.submit");
        this.cancelButton = root.locator("button#template-dismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add to Questionnaire Template dialog")
    public AddToTemplateDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        newTemplateRadio.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.ATTACHED));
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

    public boolean isNewTemplateSelected() {
        return newTemplateRadio.count() > 0 && newTemplateRadio.isChecked();
    }

    public boolean isExistingTemplateSelected() {
        return existingTemplateRadio.count() > 0 && existingTemplateRadio.isChecked();
    }

    /** True once the New Template mode has swapped the name field into the DOM. */
    public boolean isNameFieldShown() {
        return newNameInput.count() > 0 && newNameInput.isVisible();
    }

    /** True once the Existing Template mode has swapped its dropdown into the DOM. */
    public boolean isExistingTemplateDropdownShown() {
        return existingTemplateDropdown.count() > 0 && existingTemplateDropdown.isVisible();
    }

    public String getNameValue() {
        return newNameInput.count() == 0 ? "" : newNameInput.inputValue();
    }

    public String getNamePlaceholder() {
        return newNameInput.count() == 0 ? "" : newNameInput.getAttribute("placeholder");
    }

    /** The maxlength the field enforces, or -1 when it declares none. */
    public int getNameMaxLength() {
        if (newNameInput.count() == 0) {
            return -1;
        }
        String value = newNameInput.getAttribute("maxlength");
        try {
            return value == null ? -1 : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** The templates offered by the "Existing Not Published Template" dropdown. */
    public List<String> getExistingTemplateOptions() {
        return MultiSelectDropdown.options(existingTemplateDropdown.first(), LABEL_EXISTING);
    }

    public boolean hasInvalidFields() {
        return root.locator("input.ng-invalid, ng-multiselect-dropdown.ng-invalid").count() > 0;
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

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Choose the New Template option")
    public AddToTemplateDialog chooseNewTemplate() {
        Interactions.awaitReady(page);
        newTemplateRadio.check(new Locator.CheckOptions().setForce(true));
        waitForNameField();
        return this;
    }

    @Step("Choose the Existing Not Published Template option")
    public AddToTemplateDialog chooseExistingTemplate() {
        Interactions.awaitReady(page);
        existingTemplateRadio.check(new Locator.CheckOptions().setForce(true));
        return this;
    }

    @Step("Select the existing template: {name}")
    public AddToTemplateDialog selectExistingTemplate(String name) {
        MultiSelectDropdown.select(existingTemplateDropdown.first(), name, LABEL_EXISTING);
        return this;
    }

    @Step("Enter the template name: {name}")
    public AddToTemplateDialog enterName(String name) {
        Interactions.fill(page, newNameInput, name);
        return this;
    }

    @Step("Click Add")
    public void submit() {
        Interactions.click(page, addButton.first());
    }

    /**
     * Clicks the commit button once the application will actually accept it.
     *
     * The application disables this button while it validates the form, and a click in
     * that window does nothing at all - no error, no popup, no record. Only the happy
     * path waits: submit() above stays a plain click because the negative tests submit
     * invalid forms through it and assert the refusal.
     */
    @Step("Click Add (to template) and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, addButton, "Add (to template)");
    }

    /** The documented happy path: New Template, name it, Add. */
    @Step("Add the selected questions to a new template named {name}")
    public void addAsNewTemplate(String name) {
        chooseNewTemplate();
        enterName(name);
        submitExpectingSuccess();
    }

    @Step("Cancel the Add to Questionnaire Template dialog")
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
    public AddToTemplateDialog waitUntilClosed() {
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The Add to Questionnaire Template dialog did not close. Its backdrop will "
                            + "block the next action, so this is reported here rather than as a "
                            + "later, unrelated click failure.", e);
        }
        return this;
    }

    /**
     * Waits for Angular to swap the name field in.
     *
     * Polled in Java rather than with page.waitForFunction, which this application's Content
     * Security Policy forbids (it blocks unsafe-eval).
     */
    private void waitForNameField() {
        for (int i = 0; i < 20 && !isNameFieldShown(); i++) {
            page.waitForTimeout(250);
        }
    }
}
