package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add New Deployment model" modal on the Deployment model Management screen.
 *
 * Locators come from the live DOM. The modal has a stable id, {@code #frameworkModal}, and
 * its two inputs are addressed by Angular's {@code formcontrolname}: {@code SectorName1} and
 * {@code SectorCode}. Those names are a leftover of the feature's original "Sector" naming —
 * the screen was relabelled "Deployment model" in the UI but not in the code, which is also
 * why the route is still /Sector.
 *
 * Both fields advertise the same rule in their placeholder:
 * {@code Range: 1-50, Allowed: (A-Z,a-z,0-9,-,_)} — so no spaces, and 50 characters maximum.
 */
public class AddDeploymentModelDialog {

    public static final String TITLE = "Add New Deployment model";
    public static final String LABEL_NAME = "Deployment model Name";
    public static final String LABEL_CODE = "Deployment model Code";

    /** The validation rule both fields advertise via their placeholder. */
    public static final int MAX_LENGTH = 50;

    private final Page page;
    private final Locator root;
    private final Locator title;
    private final Locator nameInput;
    private final Locator codeInput;
    private final Locator addButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddDeploymentModelDialog(Page page) {
        this.page = page;
        this.root = page.locator("#frameworkModal");
        this.title = root.locator(".modal-title");
        this.nameInput = root.locator("input[formcontrolname='SectorName1']");
        this.codeInput = root.locator("input[formcontrolname='SectorCode']");
        this.addButton = root.locator("button.modalbutton");
        this.cancelButton = root.locator("button#categoryDataDismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add New Deployment model dialog")
    public AddDeploymentModelDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        nameInput.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return title.textContent().trim();
    }

    public boolean hasLabel(String label) {
        return root.locator("label.dashboardformlabel")
                .filter(new Locator.FilterOptions().setHasText(label)).count() > 0;
    }

    /** Field labels in the dialog, asterisks stripped. */
    public List<String> getFieldLabels() {
        return root.locator("label.dashboardformlabel").allTextContents().stream()
                .map(s -> s.replace("*", "").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** The validation hint both inputs advertise. */
    public String getNamePlaceholder() {
        return nameInput.getAttribute("placeholder");
    }

    public String getCodePlaceholder() {
        return codeInput.getAttribute("placeholder");
    }

    /** What the field actually holds — a field with a maxlength truncates what was typed. */
    public String getNameValue() {
        return nameInput.inputValue();
    }

    public String getCodeValue() {
        return codeInput.inputValue();
    }

    /** True when Angular has marked any input in the form invalid. */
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

    /** True when an alert popup is on screen, without waiting for one to appear. */
    public boolean isAlertShowing() {
        Locator alert = page.locator(".error-container");
        return alert.count() > 0 && alert.first().isVisible();
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Enter Deployment model Name: {name}")
    public AddDeploymentModelDialog enterName(String name) {
        Interactions.fill(page, nameInput, name);
        return this;
    }

    @Step("Enter Deployment model Code: {code}")
    public AddDeploymentModelDialog enterCode(String code) {
        Interactions.fill(page, codeInput, code);
        return this;
    }

    @Step("Fill the Add Deployment model form")
    public AddDeploymentModelDialog fill(String name, String code) {
        enterName(name);
        enterCode(code);
        return this;
    }

    @Step("Click Add")
    public void submit() {
        Interactions.click(page, addButton);
    }

    /**
     * Clicks the commit button once the application will actually accept it.
     *
     * The application disables this button while it validates the form, and a click in
     * that window does nothing at all - no error, no popup, no record. Only the happy
     * path waits: submit() above stays a plain click because the negative tests submit
     * invalid forms through it and assert the refusal.
     */
    @Step("Click Add and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, addButton, "Add (new deployment model)");
    }

    /** Fills and submits in one call — the happy path. */
    @Step("Add deployment model {name}")
    public void addDeploymentModel(String name, String code) {
        fill(name, code);
        submitExpectingSuccess();
    }

    @Step("Cancel the Add New Deployment model dialog")
    public void cancel() {
        Interactions.click(page, cancelButton);
        waitUntilClosed();
    }

    @Step("Close the dialog with the X icon")
    public void close() {
        Interactions.click(page, closeIcon);
        waitUntilClosed();
    }

    @Step("Wait for the dialog to close")
    public AddDeploymentModelDialog waitUntilClosed() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        return this;
    }

    /** The shared success/failure popup the app raises on submit. */
    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }
}
