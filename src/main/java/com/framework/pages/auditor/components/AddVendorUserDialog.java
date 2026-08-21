package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add Vendor User" modal on the Vendor User Management screen.
 *
 * Locators verified against the live DOM. Root is {@code #frameworkModal} — the same shell
 * the app reuses for its dialogs — with the title "Add Vendor User".
 *
 * All seven fields are mandatory:
 *   Deployment model*  ng-multiselect-dropdown[formcontrolname='uSector']
 *   Vendor*            ng-multiselect-dropdown[formcontrolname='uMember']
 *   User ID*           input[formcontrolname='UserName']
 *   First Name*        input[formcontrolname='firstName']
 *   Last Name*         input[formcontrolname='lastName']
 *   Email ID*          input[formcontrolname='EmailID']
 *   Contact Number*    input[formcontrolname='contactNo']
 *
 * The dropdown names still say Sector/Member, matching the database (master.SectorMaster,
 * vendor.MemberMaster) rather than the UI wording — the same naming lag seen throughout
 * this application.
 *
 * Every field accepts null in {@link #fill}, which is what makes one method serve both the
 * happy path and every "omit exactly one mandatory field" case.
 */
public class AddVendorUserDialog {

    public static final String TITLE = "Add Vendor User";

    public static final String LABEL_DEPLOYMENT_MODEL = "Deployment model";
    public static final String LABEL_VENDOR = "Vendor";
    public static final String LABEL_USER_ID = "User ID";
    public static final String LABEL_FIRST_NAME = "First Name";
    public static final String LABEL_LAST_NAME = "Last Name";
    public static final String LABEL_EMAIL = "Email ID";
    public static final String LABEL_CONTACT = "Contact Number";

    private final Page page;
    private final Locator root;
    private final Locator title;

    private final Locator deploymentModel;
    private final Locator vendor;
    private final Locator userId;
    private final Locator firstName;
    private final Locator lastName;
    private final Locator email;
    private final Locator contactNumber;

    private final Locator addButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddVendorUserDialog(Page page) {
        this.page = page;
        this.root = page.locator("#frameworkModal");
        this.title = root.locator(".modal-title");

        this.deploymentModel = root.locator("ng-multiselect-dropdown[formcontrolname='uSector']");
        this.vendor = root.locator("ng-multiselect-dropdown[formcontrolname='uMember']");
        this.userId = root.locator("input[formcontrolname='UserName']");
        this.firstName = root.locator("input[formcontrolname='firstName']");
        this.lastName = root.locator("input[formcontrolname='lastName']");
        this.email = root.locator("input[formcontrolname='EmailID']");
        this.contactNumber = root.locator("input[formcontrolname='contactNo']");

        this.addButton = root.locator("button.modalbutton");
        this.cancelButton = root.locator("button.modalbuttoncancel");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add Vendor User dialog")
    public AddVendorUserDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        userId.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return title.count() == 0 ? "" : title.first().textContent().trim();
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

    public String getUserIdValue() {
        return userId.inputValue();
    }

    public String getFirstNameValue() {
        return firstName.inputValue();
    }

    /** True when Angular has flagged any control in the form invalid. */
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

    /** True when a result popup is on screen. Covers both container styles the app uses. */
    public boolean isAlertShowing() {
        Locator alert = page.locator(".save-container:visible, .error-container:visible");
        return alert.count() > 0;
    }

    /** Options offered by the Deployment model dropdown. */
    public List<String> getDeploymentModelOptions() {
        return MultiSelectDropdown.options(deploymentModel.first(), LABEL_DEPLOYMENT_MODEL);
    }

    /** Options offered by the Vendor dropdown. */
    public List<String> getVendorOptions() {
        return MultiSelectDropdown.options(vendor.first(), LABEL_VENDOR);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Select Deployment model: {name}")
    public AddVendorUserDialog selectDeploymentModel(String name) {
        MultiSelectDropdown.select(deploymentModel.first(), name, LABEL_DEPLOYMENT_MODEL);
        return this;
    }

    @Step("Select Vendor: {name}")
    public AddVendorUserDialog selectVendor(String name) {
        MultiSelectDropdown.select(vendor.first(), name, LABEL_VENDOR);
        return this;
    }

    @Step("Enter User ID: {value}")
    public AddVendorUserDialog enterUserId(String value) {
        Interactions.fill(page, userId, value);
        return this;
    }

    @Step("Enter First Name: {value}")
    public AddVendorUserDialog enterFirstName(String value) {
        Interactions.fill(page, firstName, value);
        return this;
    }

    @Step("Enter Last Name: {value}")
    public AddVendorUserDialog enterLastName(String value) {
        Interactions.fill(page, lastName, value);
        return this;
    }

    @Step("Enter Email ID: {value}")
    public AddVendorUserDialog enterEmail(String value) {
        Interactions.fill(page, email, value);
        return this;
    }

    @Step("Enter Contact Number: {value}")
    public AddVendorUserDialog enterContactNumber(String value) {
        Interactions.fill(page, contactNumber, value);
        return this;
    }

    /**
     * Fills the form, skipping any field passed as null or blank.
     *
     * The skipping is the point: one method covers the happy path AND every "omit exactly one
     * mandatory field" case, so the validation tests are data rather than seven near-identical
     * copies of the same code.
     */
    @Step("Fill the Add Vendor User form")
    public AddVendorUserDialog fill(String model, String vendorName, String user, String first,
                                    String last, String emailId, String contact) {
        if (isPresent(model)) {
            selectDeploymentModel(model);
        }
        // Vendor is CASCADED from Deployment model: with no model chosen the vendor list has
        // nothing to populate from and will not open at all. Attempting it anyway throws
        // "the Vendor dropdown did not open", which reports a dependency as a failure and
        // leaves the dialog open for the next test. Skipping is the correct behaviour — the
        // point of that case is the missing model, which is still asserted.
        if (isPresent(vendorName) && isPresent(model)) {
            selectVendor(vendorName);
        }
        if (isPresent(user)) {
            enterUserId(user);
        }
        if (isPresent(first)) {
            enterFirstName(first);
        }
        if (isPresent(last)) {
            enterLastName(last);
        }
        if (isPresent(emailId)) {
            enterEmail(emailId);
        }
        if (isPresent(contact)) {
            enterContactNumber(contact);
        }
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
    @Step("Click Add and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, addButton, "Add (new vendor user)");
    }

    /** Fills every field and submits — the happy path. */
    @Step("Add vendor user {user}")
    public void addVendorUser(String model, String vendorName, String user, String first,
                              String last, String emailId, String contact) {
        fill(model, vendorName, user, first, last, emailId, contact);
        submitExpectingSuccess();
    }

    @Step("Cancel the Add Vendor User dialog")
    public void cancel() {
        Interactions.click(page, cancelButton.first());
        waitUntilClosed();
    }

    @Step("Close the dialog with the X icon")
    public void close() {
        Interactions.click(page, closeIcon);
        waitUntilClosed();
    }

    @Step("Wait for the dialog to close")
    public AddVendorUserDialog waitUntilClosed() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        return this;
    }

    /**
     * Closes this dialog if it is still open, tolerating it having closed on its own.
     *
     * The application does not always close this modal automatically after a successful Add —
     * on at least one run it stayed open behind the success popup, and the leftover
     * ngb-modal-window then blocked a click on a completely different screen in the NEXT test,
     * which failed sixty seconds later with no hint that a stray modal was the cause. Escalates
     * X -> Cancel -> Escape, the same order that fixed the identical problem on the Add
     * Observation form, and waits for the backdrop itself rather than the dialog — Bootstrap
     * keeps the backdrop in the DOM for the length of its fade-out.
     */
    @Step("Close the Add Vendor User dialog if it is still open")
    public void closeIfOpen() {
        if (!isVisible()) {
            return;
        }
        Interactions.clickIfActionable(page, closeIcon, 5000);
        if (isVisible()) {
            Interactions.clickIfActionable(page, cancelButton.first(), 5000);
        }
        if (isVisible()) {
            page.keyboard().press("Escape");
        }
        try {
            page.locator(".modal-backdrop").first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN).setTimeout(10000));
        } catch (RuntimeException e) {
            System.out.println("The Add Vendor User backdrop did not clear after closing; "
                    + "the next action may be blocked by it.");
        }
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }
}
