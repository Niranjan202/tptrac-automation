package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add New Section" modal on the Section Management screen.
 *
 * Locators verified against the live DOM. Root is {@code #myAddSection} — NOT the
 * {@code #frameworkModal} the rest of the application reuses.
 *
 * SCOPING IS ESSENTIAL HERE: the Section Details panel behind this modal carries inputs with
 * the SAME {@code formcontrolname} values, {@code sectionName} and {@code sectionCode}. A
 * page-level locator therefore matches two elements and Playwright fails on strict mode, or
 * worse, types into the panel instead of the dialog. Everything below is anchored to the
 * modal root.
 *
 * Both fields advertise {@code Range: 1-50, Allowed: (A-Z,a-z,0-9,-,_)}. Existing sections
 * such as "Company Profile" contain spaces, so that rule is not enforced as written.
 */
public class AddSectionDialog {

    public static final String TITLE = "Add New Section";
    public static final String LABEL_SECTION_NAME = "Section Name";
    public static final String LABEL_SECTION_CODE = "Section Code";

    /** The length limit both fields advertise. */
    public static final int MAX_LENGTH = 50;

    private final Page page;
    private final Locator root;
    private final Locator sectionName;
    private final Locator sectionCode;
    private final Locator addButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddSectionDialog(Page page) {
        this.page = page;
        this.root = page.locator("#myAddSection");
        this.sectionName = root.locator("input[formcontrolname='sectionName']");
        this.sectionCode = root.locator("input[formcontrolname='sectionCode']");
        // This dialog uses its own button classes rather than the app's usual
        // .modalbutton / .modalbuttoncancel pair.
        this.addButton = root.locator("button.submit");
        this.cancelButton = root.locator("button#dataDismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add New Section dialog")
    public AddSectionDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        sectionName.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    /**
     * The dialog's heading, or "" when it is not showing one.
     *
     * This dialog carries NO {@code .modal-title} element — unlike every other dialog in the
     * application — and an exact-text lookup finds nothing because the heading sits in a node
     * whose text also includes the close icon's glyph. So the modal's own text is searched
     * for the title instead, which is what a reader would actually check.
     */
    public String getTitle() {
        if (!isVisible()) {
            return "";
        }
        String text = root.innerText().replaceAll("\\s+", " ").trim();
        return text.contains(TITLE) ? TITLE : "";
    }

    /** True when the dialog is showing its "Add New Section" heading. */
    public boolean hasExpectedTitle() {
        return TITLE.equals(getTitle());
    }

    public boolean hasLabel(String label) {
        return root.locator("label:visible")
                .filter(new Locator.FilterOptions().setHasText(label)).count() > 0;
    }

    public List<String> getVisibleLabels() {
        return root.locator("label:visible").allTextContents().stream()
                .map(s -> s.replace("*", "").replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public String getSectionNameValue() {
        return sectionName.inputValue();
    }

    public String getSectionCodeValue() {
        return sectionCode.inputValue();
    }

    public String getSectionNamePlaceholder() {
        return sectionName.getAttribute("placeholder");
    }

    /** True when Angular has flagged any control in the dialog invalid. */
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

    /** True when a result popup is on screen. Covers both containers the app uses. */
    public boolean isAlertShowing() {
        return page.locator(".save-container:visible, .error-container:visible").count() > 0;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Enter Section Name: {value}")
    public AddSectionDialog enterSectionName(String value) {
        Interactions.fill(page, sectionName, value);
        return this;
    }

    @Step("Enter Section Code: {value}")
    public AddSectionDialog enterSectionCode(String value) {
        Interactions.fill(page, sectionCode, value);
        return this;
    }

    /**
     * Fills the dialog, skipping any field passed as null or blank.
     *
     * The skipping is what lets one method serve both the happy path and each
     * "omit exactly one mandatory field" case, so those become data rather than duplicated
     * methods.
     */
    @Step("Fill the Add New Section form")
    public AddSectionDialog fill(String name, String code) {
        if (name != null && !name.isBlank()) {
            enterSectionName(name);
        }
        if (code != null && !code.isBlank()) {
            enterSectionCode(code);
        }
        return this;
    }

    /**
     * Clicks Add exactly as the user would, whatever state the button is in.
     *
     * Deliberately does NOT wait for the button to be enabled: the negative tests submit
     * invalid or incomplete forms through this method and assert the application refuses them.
     * If the refusal takes the form of a disabled button, waiting for it to enable would turn a
     * passing negative test into a timeout. Use {@link #submitExpectingSuccess()} for the happy
     * path, where a disabled button really is a problem.
     */
    @Step("Click Add")
    public void submit() {
        Interactions.click(page, addButton.first());
    }

    /**
     * Clicks Add once the application will actually accept it.
     *
     * The application disables Add while it validates the form, and a click in that window does
     * nothing at all — no error, no popup, no section. A full run failed with "No popup appeared
     * after clicking Add" while the screenshot showed both fields correctly filled and Add greyed
     * out; because this section is what the questions, template and assessment are all built on,
     * that one silent no-op took twenty-two tests down with it.
     */
    @Step("Click Add and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, addButton, "Add (new section)");
    }

    /** Fills and submits in one call — the happy path. */
    @Step("Add section {name}")
    public void addSection(String name, String code) {
        fill(name, code);
        submitExpectingSuccess();
    }

    /**
     * Cancels the dialog.
     *
     * Tolerant by design: the application may already have closed the dialog — after a
     * rejected submission, for instance — in which case the Cancel button is present but no
     * longer visible, and a plain click would wait out its whole timeout for nothing.
     */
    @Step("Cancel the Add New Section dialog")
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
    public AddSectionDialog waitUntilClosed() {
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The Add New Section dialog did not close. Its backdrop will block the next "
                            + "action, so this is reported here rather than as a later, unrelated "
                            + "click failure.", e);
        }
        return this;
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }
}
