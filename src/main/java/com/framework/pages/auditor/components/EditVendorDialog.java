package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The Edit Vendor dialog, opened from the pencil icon in the grid's Action column.
 *
 * Locators verified against the live DOM. It is the same three-tab wizard as
 * {@link AddVendorWizard} — root {@code #frameworkModal}, title "Edit Vendor", identical
 * {@code formcontrolname} values — but it opens pre-populated with the vendor's data.
 *
 * THE IMPORTANT DIFFERENCE: the commit button is called "Save" and it exists ONLY on the
 * third tab, "Vendor Risk Rating". On the Vendor and Contact tabs the button reads "Next".
 * An edit made on the first tab therefore cannot be saved from there — {@link #save()}
 * navigates to the final tab first, which is why it is not simply a click.
 */
public class EditVendorDialog {

    public static final String TITLE = "Edit Vendor";

    public static final String TAB_VENDOR = "Vendor";
    public static final String TAB_CONTACT = "Contact";
    public static final String TAB_RISK_RATING = "Vendor Risk Rating";

    /** How long to wait for Angular to populate the form after the modal appears. */
    private static final long POPULATE_TIMEOUT_MS = 15000;
    private static final int POLL_INTERVAL_MS = 200;

    private final Page page;
    private final Locator root;
    private final Locator title;

    private final Locator vendorCode;
    private final Locator vendorName;
    private final Locator deploymentModel;
    private final Locator vendorType;
    private final Locator department;
    private final Locator saveButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public EditVendorDialog(Page page) {
        this.page = page;
        this.root = page.locator("#frameworkModal");
        this.title = root.locator(".modal-title");

        this.vendorCode = root.locator("input[formcontrolname='memberCode']");
        this.vendorName = root.locator("input[formcontrolname='MemberName1']");
        this.deploymentModel = root.locator("ng-multiselect-dropdown[formcontrolname='vendorCategoryType']");
        this.vendorType = root.locator("ng-multiselect-dropdown[formcontrolname='vendorType']");
        this.department = root.locator("ng-multiselect-dropdown[formcontrolname='vendorAssociateType']");

        this.saveButton = root.locator("button.modalbutton");
        this.cancelButton = root.locator("button.modalbuttoncancel");
        this.closeIcon = root.locator("button.close").first();
    }

    @Step("Wait for the Edit Vendor dialog")
    public EditVendorDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        vendorName.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        waitUntilPopulated();
        return this;
    }

    /**
     * Waits for Angular to load the vendor's data into the form.
     *
     * The modal becomes visible BEFORE its fields are populated, so a read taken as soon as
     * it appears returns "" for every field. That looks exactly like "the wrong vendor
     * opened" or "the saved value did not persist" — two conclusions that are both wrong and
     * expensive to chase.
     *
     * Polled from Java rather than with {@code page.waitForFunction}: TPTrac sends a Content
     * Security Policy without {@code unsafe-eval}, and waitForFunction evaluates its predicate
     * as a string — so it fails with an EvalError against this application, whatever the
     * predicate says.
     *
     * Exits as soon as the data appears, so it costs only as long as the app actually needs.
     * Vendor Name is the anchor because it is mandatory and therefore never legitimately
     * empty; Vendor Code can be blank on a real vendor, so it cannot serve as the signal.
     */
    private void waitUntilPopulated() {
        long deadline = System.currentTimeMillis() + POPULATE_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            String current = vendorName.inputValue();
            if (current != null && !current.isBlank()) {
                return;
            }
            page.waitForTimeout(POLL_INTERVAL_MS);
        }
        throw new IllegalStateException(
                "The Edit Vendor dialog opened but never loaded the vendor's data — Vendor Name "
                        + "was still empty after " + POPULATE_TIMEOUT_MS + "ms.");
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return title.count() == 0 ? "" : title.first().textContent().trim();
    }

    // ------------------------------------------------------------------
    // Reading current values — used to verify an edit persisted
    // ------------------------------------------------------------------

    public String getVendorName() {
        return vendorName.inputValue();
    }

    public String getVendorCode() {
        return vendorCode.inputValue();
    }

    /** The chips shown on the Vendor Type control, e.g. "Others x". */
    public String getSelectedVendorType() {
        return chipText(vendorType);
    }

    /** The chips shown on the Department control, e.g. {@code "Type A x +2"}. */
    public String getSelectedDepartments() {
        return chipText(department);
    }

    /**
     * The department names actually ticked in the dropdown.
     *
     * Needed because the control collapses its chips once more than one option is selected —
     * it renders "Type A x +2" rather than naming them all. Asserting against that button
     * text would report a saved department as missing purely because it is hidden behind a
     * counter. This opens the list and reads the checkbox state, which is the real answer.
     */
    public List<String> getSelectedDepartmentNames() {
        return getCheckedOptions(department);
    }

    /** The vendor-type names actually ticked in the dropdown. */
    public List<String> getSelectedVendorTypeNames() {
        return getCheckedOptions(vendorType);
    }

    private List<String> getCheckedOptions(Locator dropdown) {
        return MultiSelectDropdown.selectedOptions(dropdown, "dropdown");
    }

    public String getSelectedDeploymentModel() {
        return chipText(deploymentModel);
    }

    private String chipText(Locator dropdown) {
        Locator button = dropdown.locator(".dropdown-btn").first();
        return button.count() == 0 ? "" : button.innerText().replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------
    // Editing
    // ------------------------------------------------------------------

    @Step("Set Vendor Code to {code}")
    public EditVendorDialog enterVendorCode(String code) {
        Interactions.fill(page, vendorCode, code);
        return this;
    }

    @Step("Select Vendor Type: {type}")
    public EditVendorDialog selectVendorType(String type) {
        selectFromMultiselect(vendorType, type, "Vendor Type");
        return this;
    }

    /**
     * Adds departments on top of whatever is already selected.
     *
     * The control is a multi-select, so clicking an unticked option adds it rather than
     * replacing the current choice — which is what "add some multiple department type along
     * with what you selected while creating the vendor" requires.
     */
    @Step("Add departments: {departments}")
    public EditVendorDialog addDepartments(List<String> departments) {
        for (String dept : departments) {
            selectFromMultiselect(department, dept, "Department");
        }
        return this;
    }

    /** The tab names down the left of the dialog. */
    public List<String> getTabNames() {
        return root.locator(".form-option.lefttab").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    @Step("Open the {tabName} tab")
    public EditVendorDialog openTab(String tabName) {
        Locator tab = root.locator(".form-option.lefttab")
                .filter(new Locator.FilterOptions().setHasText(tabName))
                .first();
        Interactions.click(page, tab);
        return this;
    }

    /** Text of the footer's primary button — "Next" on the first two tabs, "Save" on the last. */
    public String getPrimaryButtonLabel() {
        return saveButton.first().innerText().replaceAll("\\s+", " ").trim();
    }

    /**
     * Saves the edit.
     *
     * Navigates to the "Vendor Risk Rating" tab first, because that is the only tab whose
     * footer button commits — everywhere else it reads "Next" and merely advances. Clicking
     * blindly from the Vendor tab would step forward instead of saving, and the edit would
     * be silently lost.
     */
    @Step("Save the vendor")
    public void save() {
        if (!getPrimaryButtonLabel().equalsIgnoreCase("Save")) {
            openTab(TAB_RISK_RATING);
        }
        // Waits for Save to be enabled: the application disables it while the tab settles, and
        // a click in that window is a silent no-op that loses the edit without reporting one.
        Interactions.clickWhenEnabled(page, saveButton, "Save (vendor)");
        confirmNotRatedIfPrompted();
    }

    /**
     * Answers the "Vendor Risk Rating is Not Rated" confirmation, which the app also raises
     * on save when the rating questions are unanswered. Left unanswered, its backdrop blocks
     * the page and the next action times out. No prompt appears when the vendor is rated.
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

    @Step("Cancel the Edit Vendor dialog")
    public void cancel() {
        Interactions.click(page, cancelButton.first());
        waitUntilClosed();
    }

    @Step("Close the Edit Vendor dialog")
    public void close() {
        Interactions.click(page, closeIcon);
        waitUntilClosed();
    }

    @Step("Wait for the Edit Vendor dialog to close")
    public EditVendorDialog waitUntilClosed() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        return this;
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    public boolean isAlertShowing() {
        Locator alert = page.locator(".error-container");
        return alert.count() > 0 && alert.first().isVisible();
    }

    /** Picks one option from an ng-multiselect-dropdown, then closes the list. */
    private void selectFromMultiselect(Locator dropdown, String option, String fieldName) {
        MultiSelectDropdown.select(dropdown, option, fieldName);
    }
}
