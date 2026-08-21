package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add Question" modal on the Questionnaire Library screen.
 *
 * Locators verified against the live DOM. Root is {@code #addEditQuestionModal}.
 *
 * Only TWO fields are mandatory — Section and Question. The other seven dropdowns
 * (Deployment model, Vendor Type, Department, Vendor, Framework, Domain, Control) are
 * optional scoping filters, and the Framework/Domain/Control trio feeds a repeatable
 * "# | Framework Name | Control Name" table via its own inner Add button.
 *
 * Buttons follow the Add Section dialog's convention rather than the app's more common one:
 * {@code button.submit} is Save and {@code button#question-dismiss} is Cancel.
 */
public class AddQuestionDialog {

    public static final String TITLE = "Add Question";

    public static final String LABEL_SECTION = "Section";
    public static final String LABEL_QUESTION = "Question";
    public static final String LABEL_DEPLOYMENT_MODEL = "Deployment model";
    public static final String LABEL_VENDOR_TYPE = "Vendor Type";
    public static final String LABEL_DEPARTMENT = "Department";
    public static final String LABEL_VENDOR = "Vendor";
    public static final String LABEL_FRAMEWORK = "Framework";
    public static final String LABEL_DOMAIN = "Domain";
    public static final String LABEL_CONTROL = "Control";

    private final Page page;
    private final Locator root;

    private final Locator sectionDropdown;
    private final Locator questionInput;
    private final Locator deploymentModelDropdown;
    private final Locator vendorTypeDropdown;
    private final Locator departmentDropdown;
    private final Locator vendorDropdown;
    private final Locator frameworkDropdown;
    private final Locator domainDropdown;
    private final Locator controlDropdown;

    private final Locator saveButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddQuestionDialog(Page page) {
        this.page = page;
        this.root = page.locator("#addEditQuestionModal");

        this.sectionDropdown = root.locator("ng-multiselect-dropdown[formcontrolname='section']");
        this.questionInput = root.locator("[formcontrolname='question']");
        this.deploymentModelDropdown =
                root.locator("ng-multiselect-dropdown[formcontrolname='vendorCategoryType']");
        this.vendorTypeDropdown =
                root.locator("ng-multiselect-dropdown[formcontrolname='vendorType']");
        this.departmentDropdown =
                root.locator("ng-multiselect-dropdown[formcontrolname='vendorAssociationType']");
        this.vendorDropdown = root.locator("ng-multiselect-dropdown[formcontrolname='vendor']");
        this.frameworkDropdown =
                root.locator("ng-multiselect-dropdown[formcontrolname='framework']");
        this.domainDropdown = root.locator("ng-multiselect-dropdown[formcontrolname='domain']");
        this.controlDropdown = root.locator("ng-multiselect-dropdown[formcontrolname='control']");

        this.saveButton = root.locator("button.submit");
        this.cancelButton = root.locator("button#question-dismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add Question dialog")
    public AddQuestionDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        questionInput.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    /**
     * The dialog's heading, or "" when it is not showing one.
     *
     * Read from the modal's text: like the Add Section dialog, this one has no
     * {@code .modal-title} element to key off.
     */
    public String getTitle() {
        if (!isVisible()) {
            return "";
        }
        String text = root.innerText().replaceAll("\\s+", " ").trim();
        return text.contains(TITLE) ? TITLE : "";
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

    public String getQuestionValue() {
        return questionInput.inputValue();
    }

    /** The section chip currently shown, e.g. {@code "Quality Inspection x"}. */
    public String getSelectedSection() {
        return MultiSelectDropdown.chipText(sectionDropdown.first());
    }

    /** The section names the dropdown offers. */
    public List<String> getSectionOptions() {
        return MultiSelectDropdown.options(sectionDropdown.first(), LABEL_SECTION);
    }

    public boolean hasInvalidFields() {
        return root.locator("input.ng-invalid, textarea.ng-invalid, "
                + "ng-multiselect-dropdown.ng-invalid").count() > 0;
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

    @Step("Select Section: {name}")
    public AddQuestionDialog selectSection(String name) {
        MultiSelectDropdown.select(sectionDropdown.first(), name, LABEL_SECTION);
        return this;
    }

    @Step("Enter the question text")
    public AddQuestionDialog enterQuestion(String text) {
        Interactions.fill(page, questionInput, text);
        return this;
    }

    @Step("Select Deployment model: {name}")
    public AddQuestionDialog selectDeploymentModel(String name) {
        MultiSelectDropdown.select(deploymentModelDropdown.first(), name, LABEL_DEPLOYMENT_MODEL);
        return this;
    }

    @Step("Select Vendor Type: {name}")
    public AddQuestionDialog selectVendorType(String name) {
        MultiSelectDropdown.select(vendorTypeDropdown.first(), name, LABEL_VENDOR_TYPE);
        return this;
    }

    @Step("Select Department: {name}")
    public AddQuestionDialog selectDepartment(String name) {
        MultiSelectDropdown.select(departmentDropdown.first(), name, LABEL_DEPARTMENT);
        return this;
    }

    @Step("Select Vendor: {name}")
    public AddQuestionDialog selectVendor(String name) {
        MultiSelectDropdown.select(vendorDropdown.first(), name, LABEL_VENDOR);
        return this;
    }

    @Step("Select Framework: {name}")
    public AddQuestionDialog selectFramework(String name) {
        MultiSelectDropdown.select(frameworkDropdown.first(), name, LABEL_FRAMEWORK);
        return this;
    }

    @Step("Select Domain: {name}")
    public AddQuestionDialog selectDomain(String name) {
        MultiSelectDropdown.select(domainDropdown.first(), name, LABEL_DOMAIN);
        return this;
    }

    @Step("Select Control: {name}")
    public AddQuestionDialog selectControl(String name) {
        MultiSelectDropdown.select(controlDropdown.first(), name, LABEL_CONTROL);
        return this;
    }

    /**
     * Fills the two mandatory fields, skipping either if passed null or blank.
     *
     * The skipping is what lets one method serve both the happy path and each
     * "omit exactly one mandatory field" case.
     */
    @Step("Fill the Add Question form")
    public AddQuestionDialog fill(String section, String question) {
        if (section != null && !section.isBlank()) {
            selectSection(section);
        }
        if (question != null && !question.isBlank()) {
            enterQuestion(question);
        }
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
    @Step("Click Save and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, saveButton, "Save (new question)");
    }

    /** Fills the mandatory fields and saves — the documented flow. */
    @Step("Add question under section {section}")
    public void addQuestion(String section, String question) {
        fill(section, question);
        submitExpectingSuccess();
    }

    /**
     * Cancels the dialog.
     *
     * Tolerant by design: the application may already have closed it — after a successful
     * save, for instance — leaving Cancel present but invisible, where a plain click would
     * wait out its whole timeout for nothing.
     */
    @Step("Cancel the Add Question dialog")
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
    public AddQuestionDialog waitUntilClosed() {
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The Add Question dialog did not close. Its backdrop will block the next "
                            + "action, so this is reported here rather than as a later, "
                            + "unrelated click failure.", e);
        }
        return this;
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }
}
