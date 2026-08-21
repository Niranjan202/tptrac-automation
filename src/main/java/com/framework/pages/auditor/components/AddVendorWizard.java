package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add New Vendor" wizard â€” a three-step modal reusing {@code #frameworkModal}.
 *
 * Steps, listed down the left of the dialog:
 *   1. Vendor              â€” code, name, deployment model, type, department, rating, RM, activity
 *   2. Contact             â€” primary and secondary contacts, then location
 *   3. Vendor Risk Rating  â€” scored questions; can be skipped, leaving the vendor "Not Rated"
 *
 * The forward button reads "Next" on steps 1 and 2 and "Add" on step 3. Only "Add" persists
 * the vendor, which is why {@link #clickNext()} and {@link #submit()} are separate â€” a test
 * that walks the wizard without creating anything must never reach the second.
 *
 * THE "OTHERS" TRAP: selecting "Others" as the Department reveals a further mandatory field,
 * "Add New Department". While it is empty the app refuses to advance and shows NO error, so
 * the wizard simply appears frozen. {@link #selectDepartment} handles the pairing.
 */
public class AddVendorWizard {

    public static final String TITLE = "Add New Vendor";

    public static final String STEP_VENDOR = "Vendor";
    public static final String STEP_CONTACT = "Contact";
    public static final String STEP_RISK_RATING = "Vendor Risk Rating";

    /** The Department option that triggers the hidden mandatory field. */
    public static final String DEPARTMENT_OTHERS = "Others";

    private final Page page;
    private final Locator root;
    private final Locator title;

    // Step 1 â€” Vendor
    private final Locator vendorCode;
    private final Locator vendorName;
    private final Locator deploymentModel;
    private final Locator vendorType;
    private final Locator department;
    private final Locator newDepartment;
    private final Locator criticalityRating;
    private final Locator relationshipManager;
    private final Locator vendorActivity;

    // Step 2 â€” Contact
    private final Locator primaryName;
    private final Locator primaryEmail;
    private final Locator primaryMobile;
    private final Locator secondaryName;
    private final Locator secondaryEmail;
    private final Locator secondaryMobile;
    private final Locator address;
    private final Locator state;
    private final Locator city;

    // Footer
    private final Locator forwardButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddVendorWizard(Page page) {
        this.page = page;
        this.root = page.locator("#frameworkModal");
        this.title = root.locator(".modal-title");

        this.vendorCode = root.locator("input[formcontrolname='memberCode']");
        this.vendorName = root.locator("input[formcontrolname='MemberName1']");
        this.deploymentModel = root.locator("ng-multiselect-dropdown[formcontrolname='vendorCategoryType']");
        this.vendorType = root.locator("ng-multiselect-dropdown[formcontrolname='vendorType']");
        this.department = root.locator("ng-multiselect-dropdown[formcontrolname='vendorAssociateType']");
        this.newDepartment = root.locator("input[formcontrolname='newVendorAssociation']");
        this.criticalityRating =
                root.locator("ng-multiselect-dropdown[formcontrolname='VendorCriticalityRating']");
        this.relationshipManager = root.locator("ng-multiselect-dropdown[formcontrolname='RMUserID']");
        this.vendorActivity = root.locator("[formcontrolname='vendorActivity']");

        this.primaryName = root.locator("input[formcontrolname='ContactName1']");
        this.primaryEmail = root.locator("input[formcontrolname='ContactEmailID1']");
        this.primaryMobile = root.locator("input[formcontrolname='ContactMobile1']");
        this.secondaryName = root.locator("input[formcontrolname='AltContactName1']");
        this.secondaryEmail = root.locator("input[formcontrolname='AltContactEmailID1']");
        this.secondaryMobile = root.locator("input[formcontrolname='AltContactMobile1']");
        this.address = root.locator("[formcontrolname='address']");
        this.state = root.locator("ng-multiselect-dropdown[formcontrolname='state']");
        this.city = root.locator("ng-multiselect-dropdown[formcontrolname='city']");

        this.forwardButton = root.locator("button.modalbutton");
        this.cancelButton = root.locator("button.modalbuttoncancel");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add New Vendor wizard")
    public AddVendorWizard waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        vendorName.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return title.textContent().trim();
    }

    /** The step names listed down the left of the dialog. */
    public List<String> getStepNames() {
        return root.locator(".form-option.lefttab").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** Text of the forward button â€” "Next" on steps 1-2, "Add" on the final step. */
    public String getForwardButtonLabel() {
        return forwardButton.first().innerText().replaceAll("\\s+", " ").trim();
    }

    /** True once the wizard has reached the step whose forward button submits. */
    public boolean isOnFinalStep() {
        return getForwardButtonLabel().equalsIgnoreCase("Add");
    }

    public boolean isOnVendorStep() {
        return vendorName.count() > 0 && vendorName.isVisible();
    }

    public boolean isOnContactStep() {
        return primaryName.count() > 0 && primaryName.isVisible();
    }

    /** True when the extra mandatory field appears after choosing "Others". */
    public boolean isAddNewDepartmentShown() {
        return newDepartment.count() > 0 && newDepartment.first().isVisible();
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

    public String getVendorNameValue() {
        return vendorName.inputValue();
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
        Locator alert = page.locator(".error-container");
        return alert.count() > 0 && alert.first().isVisible();
    }

    // ------------------------------------------------------------------
    // Step 1 â€” Vendor
    // ------------------------------------------------------------------

    @Step("Enter Vendor Name: {name}")
    public AddVendorWizard enterVendorName(String name) {
        Interactions.fill(page, vendorName, name);
        return this;
    }

    @Step("Enter Vendor Code: {code}")
    public AddVendorWizard enterVendorCode(String code) {
        Interactions.fill(page, vendorCode, code);
        return this;
    }

    @Step("Select Deployment model: {model}")
    public AddVendorWizard selectDeploymentModel(String model) {
        selectFromMultiselect(deploymentModel, model, "Deployment model");
        return this;
    }

    @Step("Select Vendor Type: {type}")
    public AddVendorWizard selectVendorType(String type) {
        selectFromMultiselect(vendorType, type, "Vendor Type");
        return this;
    }

    /**
     * Selects a department, filling the follow-up field when "Others" is chosen.
     *
     * @param newDepartmentName required only when {@code departmentName} is "Others"; the app
     *                          then demands a name for the department it will create
     */
    @Step("Select Department: {departmentName}")
    public AddVendorWizard selectDepartment(String departmentName, String newDepartmentName) {
        selectFromMultiselect(department, departmentName, "Department");

        if (DEPARTMENT_OTHERS.equalsIgnoreCase(departmentName)) {
            newDepartment.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE));
            if (newDepartmentName == null || newDepartmentName.isBlank()) {
                throw new IllegalArgumentException(
                        "Selecting 'Others' as the Department requires a new department name; "
                                + "the wizard will not advance while that field is empty.");
            }
            Interactions.fill(page, newDepartment, newDepartmentName);
        }
        return this;
    }

    /** Adds a further department without clearing what is already selected. */
    @Step("Also select Department: {departmentName}")
    public AddVendorWizard addDepartment(String departmentName) {
        selectFromMultiselect(department, departmentName, "Department");
        return this;
    }

    @Step("Select Vendor Criticality Rating: {rating}")
    public AddVendorWizard selectCriticalityRating(String rating) {
        selectFromMultiselect(criticalityRating, rating, "Vendor Criticality Rating");
        return this;
    }

    @Step("Select Relationship Manager: {rm}")
    public AddVendorWizard selectRelationshipManager(String rm) {
        selectFromMultiselect(relationshipManager, rm, "Relationship Manager");
        return this;
    }

    @Step("Enter Vendor Activity")
    public AddVendorWizard enterVendorActivity(String activity) {
        Interactions.fill(page, vendorActivity, activity);
        return this;
    }

    /** Option labels offered by a dropdown, for validation tests. */
    public List<String> getDeploymentModelOptions() {
        return readOptions(deploymentModel);
    }

    public List<String> getVendorTypeOptions() {
        return readOptions(vendorType);
    }

    public List<String> getDepartmentOptions() {
        return readOptions(department);
    }

    /** Chips currently selected in the Department control. */
    public String getSelectedDepartments() {
        return department.locator(".dropdown-btn").first().innerText()
                .replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------
    // Step 2 â€” Contact
    // ------------------------------------------------------------------

    @Step("Enter the primary contact")
    public AddVendorWizard enterPrimaryContact(String name, String email, String mobile) {
        Interactions.fill(page, primaryName, name);
        Interactions.fill(page, primaryEmail, email);
        Interactions.fill(page, primaryMobile, mobile);
        return this;
    }

    @Step("Enter the secondary contact")
    public AddVendorWizard enterSecondaryContact(String name, String email, String mobile) {
        Interactions.fill(page, secondaryName, name);
        Interactions.fill(page, secondaryEmail, email);
        Interactions.fill(page, secondaryMobile, mobile);
        return this;
    }

    @Step("Enter the address")
    public AddVendorWizard enterAddress(String value) {
        Interactions.fill(page, address, value);
        return this;
    }

    @Step("Select State: {stateName}")
    public AddVendorWizard selectState(String stateName) {
        selectFromMultiselect(state, stateName, "State");
        return this;
    }

    @Step("Select City: {cityName}")
    public AddVendorWizard selectCity(String cityName) {
        selectFromMultiselect(city, cityName, "City");
        return this;
    }

    // ------------------------------------------------------------------
    // Navigation
    // ------------------------------------------------------------------

    /** Advances one step. Does NOT create the vendor â€” see {@link #submit()}. */
    @Step("Click Next")
    public AddVendorWizard clickNext() {
        String label = getForwardButtonLabel();
        if (label.equalsIgnoreCase("Add")) {
            throw new IllegalStateException(
                    "The forward button reads 'Add', not 'Next' â€” clicking it would create the "
                            + "vendor. Use submit() when that is intended.");
        }
        Interactions.click(page, forwardButton.first());
        return this;
    }

    /** Clicks the forward button whatever it says. For negative tests on a blocked step. */
    @Step("Click the forward button")
    public AddVendorWizard clickForward() {
        Interactions.click(page, forwardButton.first());
        return this;
    }

    /** Jumps to a step using the tabs down the left of the dialog. */
    @Step("Open the {stepName} step")
    public AddVendorWizard openStep(String stepName) {
        Locator step = root.locator(".form-option.lefttab")
                .filter(new Locator.FilterOptions().setHasText(stepName))
                .first();
        Interactions.click(page, step);
        return this;
    }

    /** The only action that persists the vendor. */
    @Step("Click Add to create the vendor")
    public void submit() {
        Interactions.click(page, forwardButton.first());
        confirmNotRatedIfPrompted();
    }

    /**
     * Answers the "Vendor Risk Rating is Not Rated. Do you want to proceed and save vendor
     * details?" confirmation.
     *
     * The app raises this whenever the risk questions are left unanswered â€” which the
     * reference flow does deliberately. Leaving it unanswered is not a soft failure: the
     * dialog holds its backdrop over the page, so the NEXT action times out waiting for the
     * overlay to clear, and with one browser shared per class that stalls every following
     * test too.
     *
     * The prompt is skipped silently when the rating has been filled in, since none appears.
     */
    private void confirmNotRatedIfPrompted() {
        Locator yes = page.locator(".alrt-btn:visible")
                .filter(new Locator.FilterOptions().setHasText("Yes"));
        try {
            yes.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            return;
        }
        Interactions.click(page, yes.first());
    }

    @Step("Cancel the Add New Vendor wizard")
    public void cancel() {
        Interactions.click(page, cancelButton.first());
        waitUntilClosed();
    }

    @Step("Close the wizard with the X icon")
    public void close() {
        Interactions.click(page, closeIcon);
        waitUntilClosed();
    }

    @Step("Wait for the wizard to close")
    public AddVendorWizard waitUntilClosed() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        return this;
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    // ------------------------------------------------------------------
    // Shared multiselect handling
    // ------------------------------------------------------------------

    /**
     * Picks one option from an ng-multiselect-dropdown.
     *
     * These controls keep their list open after a click, so it is closed explicitly â€”
     * an open list covers the footer buttons underneath it.
     */
    private void selectFromMultiselect(Locator dropdown, String option, String fieldName) {
        MultiSelectDropdown.select(dropdown, option, fieldName);
    }

    private List<String> readOptions(Locator dropdown) {
        return MultiSelectDropdown.options(dropdown, "dropdown");
    }
}
