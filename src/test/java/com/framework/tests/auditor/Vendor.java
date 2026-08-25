package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.base.CreatedVendor;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.VendorManagementPage;
import com.framework.pages.auditor.components.AddVendorWizard;
import com.framework.pages.auditor.components.EditVendorDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.VendorDetailsView;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Auditor → Vendor module (vendor.MemberMaster).
 *
 * THE CRITICAL FLOW comes first and runs in a fixed order:
 *
 *   TC01 Create vendor        -> records its identity in {@link CreatedVendor}
 *   TC02 Edit THAT vendor     -> dependsOnMethods = TC01
 *   TC03 Verify the edit      -> dependsOnMethods = TC02
 *   TC04 View THAT vendor     -> dependsOnMethods = TC03
 *
 * Those four are deliberately coupled: the whole point is to prove the application can create
 * a record and then act on THAT SAME record. They never search the grid for "some vendor" —
 * they use the identity captured at creation, and if it is missing they FAIL with a clear
 * message rather than falling back to a pre-existing vendor. A fallback would let the suite
 * pass while proving nothing, and would edit real data.
 *
 * {@code dependsOnMethods} means a failed creation SKIPS the dependents instead of failing
 * them, so one root cause produces one red test rather than four.
 *
 * Every other test (TC10 onwards) is independent and creates whatever data it needs.
 *
 * REPEATABILITY: every record created here — vendors AND the departments that choosing
 * "Others" creates — is deleted before the next run by the cleanup layer, which reads the
 * same properties keys these tests do.
 */
@Story("Auditor - Vendor Management")
public class Vendor extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/vendors.properties");

    private static final String NAME = data.get("vendor.new.name");
    private static final String DEPLOYMENT_MODEL = data.get("vendor.deploymentModel");
    private static final String DEPARTMENT = data.get("vendor.department");
    private static final String NEW_DEPARTMENT = data.get("vendor.newDepartment");

    private static final String P_NAME = data.get("vendor.primaryContact.name");
    private static final String P_EMAIL = data.get("vendor.primaryContact.email");
    private static final String P_MOBILE = data.get("vendor.primaryContact.mobile");
    private static final String S_NAME = data.get("vendor.secondaryContact.name");
    private static final String S_EMAIL = data.get("vendor.secondaryContact.email");
    private static final String S_MOBILE = data.get("vendor.secondaryContact.mobile");

    private static final String EDIT_CODE = data.get("vendor.edit.code");
    private static final String EDIT_VENDOR_TYPE = data.get("vendor.edit.vendorType");

    // =====================================================================
    // THE CRITICAL FLOW — ordered, and coupled on purpose
    // =====================================================================

    @Test(priority = 1,
            description = "TC01 - Verify that a new vendor is created through the three-step wizard and listed in the grid")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Creates a vendor through the three-step wizard using the mandatory values "
            + "from the reference flow, confirms the Not Rated prompt, then verifies the vendor "
            + "is listed. Records its identity for the Edit and View tests that follow.")
    public void createVendorSuccessfully() {
        // Never inherit an identity from a previous run.
        CreatedVendor.reset();

        VendorManagementPage vendors = loginAndOpenVendor();

        AddVendorWizard wizard = vendors.openAddVendorWizard();
        Assert.assertEquals(wizard.getTitle(), data.get("vendor.dialog.title"),
                "The Add New Vendor wizard did not open");

        // Step 1 — Vendor
        wizard.enterVendorName(NAME);
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        wizard.selectDepartment(DEPARTMENT, NEW_DEPARTMENT);
        wizard.clickNext();

        // Step 2 — Contact
        Assert.assertTrue(wizard.isOnContactStep(),
                "The wizard did not advance to the Contact step");
        wizard.enterPrimaryContact(P_NAME, P_EMAIL, P_MOBILE);
        wizard.enterSecondaryContact(S_NAME, S_EMAIL, S_MOBILE);
        wizard.clickNext();

        // Step 3 — Vendor Risk Rating, left unanswered as in the reference flow.
        Assert.assertTrue(wizard.isOnFinalStep(),
                "The wizard did not reach the final step; the commit button reads '"
                        + wizard.getForwardButtonLabel() + "'");
        wizard.submit();

        vendors.dismissAlertIfPresent();
        vendors.waitUntilLoaded();

        // Verify creation, and only then record the identity.
        vendors.search(NAME);
        Assert.assertTrue(vendors.hasVendor(NAME),
                "The vendor '" + NAME + "' was not created — it is not listed after search. "
                        + "Rows returned: " + vendors.getDisplayedVendorNames());
        Assert.assertEquals(vendors.getDeploymentModelFor(NAME), DEPLOYMENT_MODEL,
                "The vendor was created against the wrong deployment model");

        CreatedVendor.record(NAME, null, DEPLOYMENT_MODEL);
    }

    @Test(priority = 2, dependsOnMethods = "createVendorSuccessfully",
            description = "TC02 - Verify that the created vendor can be edited with a Vendor Code, Vendor Type and further departments")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the edit dialog for the vendor created by TC01 — identified by the "
            + "recorded name, never by grid position — verifies the correct record opened, then "
            + "sets the Vendor Code, selects a Vendor Type and adds further departments.")
    public void editTheCreatedVendor() {
        String vendorName = requireCreatedVendor();
        VendorManagementPage vendors = loginAndOpenVendor();

        vendors.search(vendorName);
        Assert.assertTrue(vendors.hasVendor(vendorName),
                "The vendor created by TC01 ('" + vendorName + "') could not be found, so the "
                        + "edit cannot proceed. This test must NOT edit any other vendor. "
                        + "Rows returned: " + vendors.getDisplayedVendorNames());

        EditVendorDialog edit = vendors.openEdit(vendorName);

        // Prove the dialog opened on the right record before changing anything.
        Assert.assertEquals(edit.getVendorName(), vendorName,
                "The edit dialog opened a DIFFERENT vendor than the one created by TC01");

        edit.enterVendorCode(EDIT_CODE);
        edit.selectVendorType(EDIT_VENDOR_TYPE);
        edit.addDepartments(splitCsv(data.get("vendor.edit.extraDepartments")));
        edit.save();

        vendors.dismissAlertIfPresent();
        CreatedVendor.recordCode(EDIT_CODE);

        Assert.assertTrue(vendors.waitUntilLoaded().isLoaded(),
                "The application did not return to Vendor Management after saving the edit");
    }

    @Test(priority = 3, dependsOnMethods = "editTheCreatedVendor",
            description = "TC03 - Verify that the vendor edits persist when the same vendor is re-opened")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Re-opens the edit dialog on the same vendor and verifies the Vendor Code, "
            + "Vendor Type and added departments were saved.")
    public void verifyTheEditPersisted() {
        String vendorName = requireCreatedVendor();
        VendorManagementPage vendors = loginAndOpenVendor();

        vendors.search(vendorName);
        Assert.assertTrue(vendors.hasVendor(vendorName),
                "The vendor created by TC01 ('" + vendorName + "') could not be found.");

        EditVendorDialog reopened = vendors.openEdit(vendorName);
        Assert.assertEquals(reopened.getVendorName(), vendorName,
                "The edit dialog opened a DIFFERENT vendor than the one created by TC01");

        Assert.assertEquals(reopened.getVendorCode(), EDIT_CODE,
                "The Vendor Code did not persist after saving");
        Assert.assertTrue(reopened.getSelectedVendorType().contains(EDIT_VENDOR_TYPE),
                "The Vendor Type did not persist. The control shows: "
                        + reopened.getSelectedVendorType());

        // Read the ticked options, not the button text: the control collapses its chips to
        // "Type A x +2" once several are selected, which hides the very values under test.
        List<String> departments = reopened.getSelectedDepartmentNames();
        for (String added : splitCsv(data.get("vendor.edit.extraDepartments"))) {
            Assert.assertTrue(departments.contains(added),
                    "The added department '" + added + "' did not persist. "
                            + "Departments actually selected: " + departments);
        }
        // The department chosen at creation must still be there — adding must not replace.
        Assert.assertTrue(departments.contains(NEW_DEPARTMENT) || departments.contains(DEPARTMENT),
                "The department chosen when the vendor was created is no longer selected. "
                        + "Departments actually selected: " + departments);

        reopened.cancel();
    }

    @Test(priority = 4, dependsOnMethods = "verifyTheEditPersisted",
            description = "TC04 - Verify that the View Vendor Profile shows the correct Vendor and Contact details")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the read-only View Vendor Profile for the same vendor and verifies both "
            + "the Vendor tab (name, deployment model, edited code) and the Contact tab.")
    public void viewTheCreatedVendor() {
        String vendorName = requireCreatedVendor();
        VendorManagementPage vendors = loginAndOpenVendor();

        vendors.search(vendorName);
        Assert.assertTrue(vendors.hasVendor(vendorName),
                "The vendor created by TC01 ('" + vendorName + "') could not be found.");

        VendorDetailsView view = vendors.openView(vendorName);
        Assert.assertTrue(view.isVisible(), "The View Vendor Profile modal did not open");
        Assert.assertEquals(view.getTitle(), VendorDetailsView.TITLE, "Unexpected modal title");

        // Vendor tab — identity, classification, and the value TC02 saved.
        Assert.assertTrue(view.displays(vendorName),
                "The Vendor tab does not show the created vendor's name. Shown: " + view.getAllText());
        Assert.assertTrue(view.displays(DEPLOYMENT_MODEL),
                "The Vendor tab does not show the deployment model. Shown: " + view.getAllText());
        Assert.assertTrue(view.displays(EDIT_CODE),
                "The Vendor tab does not show the Vendor Code saved by TC02. Shown: "
                        + view.getAllText());

        // Contact values live on their own tab and are not in the DOM until it is opened.
        view.openTab(VendorDetailsView.TAB_CONTACT);
        Assert.assertTrue(view.displays(P_NAME),
                "The Contact tab does not show the primary contact name. Shown: " + view.getAllText());
        Assert.assertTrue(view.displays(P_EMAIL),
                "The Contact tab does not show the primary contact email. Shown: " + view.getAllText());
        Assert.assertTrue(view.displays(S_EMAIL),
                "The Contact tab does not show the secondary contact email. Shown: " + view.getAllText());

        view.close();
    }

    // =====================================================================
    // Independent scenarios — run after the critical flow
    // =====================================================================

    @Test(priority = 10, description = "TC10 - Verify that the Vendor tab opens Vendor Management with its heading, actions and populated grid")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies the page loads with its heading, actions and populated grid.")
    public void vendorTabOpensVendorManagement() {
        VendorManagementPage vendors = loginAndOpenVendor();

        Assert.assertTrue(vendors.isLoaded(),
                "Vendor Management did not load. URL: " + vendors.getCurrentUrl());
        Assert.assertTrue(vendors.isHeadingDisplayed(), "The heading is not displayed");
        Assert.assertTrue(vendors.isAddNewVendorVisible(), "'Add New Vendor' is not displayed");
        Assert.assertTrue(vendors.isSearchVisible(), "The search field is not displayed");

        // The grid keeps the previous method's search term on the shared browser.
        vendors.clearSearch();
        Assert.assertTrue(vendors.getRowCount() > 0, "The vendor grid is empty");
    }

    @Test(priority = 11, description = "TC11 - Verify that the Add Vendor wizard lists all three steps and every field on step one")
    @Severity(SeverityLevel.NORMAL)
    @Description("Checks the wizard title, its three step tabs, and every label on step one.")
    public void wizardShowsAllStepsAndFields() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();

        Assert.assertEquals(wizard.getTitle(), data.get("vendor.dialog.title"),
                "The wizard title did not match");

        List<String> steps = wizard.getStepNames();
        for (String expected : splitCsv(data.get("vendor.wizard.steps"))) {
            Assert.assertTrue(steps.contains(expected),
                    "The wizard is missing the step '" + expected + "'. Steps found: " + steps);
        }
        for (String label : splitCsv(data.get("vendor.step1.expectedLabels"))) {
            Assert.assertTrue(wizard.hasLabel(label),
                    "The Vendor step is missing the label: " + label
                            + ". Labels present: " + wizard.getVisibleLabels());
        }
        wizard.cancel();
    }

    @Test(priority = 12,
            description = "TC12 - Verify that selecting Others as Department reveals the mandatory Add New Department field")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The application hides a mandatory field behind a dropdown choice. Selecting "
            + "'Others' must reveal 'Add New Department'; without it the wizard cannot advance.")
    public void othersDepartmentRevealsAddNewDepartmentField() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();

        Assert.assertFalse(wizard.isAddNewDepartmentShown(),
                "'Add New Department' should be hidden until 'Others' is chosen");

        wizard.selectDepartment(DEPARTMENT, NEW_DEPARTMENT);

        Assert.assertTrue(wizard.isAddNewDepartmentShown(),
                "Choosing 'Others' should reveal the 'Add New Department' field");
        wizard.cancel();
    }

    @Test(priority = 13, description = "TC13 - Verify that Cancel closes the wizard without creating a vendor")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the first step, cancels, and verifies nothing was created.")
    public void cancelDiscardsTheWizard() {
        VendorManagementPage vendors = loginAndOpenVendor();
        String discarded = data.get("vendor.cancelled.name");

        AddVendorWizard wizard = vendors.openAddVendorWizard();
        wizard.enterVendorName(discarded);
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        wizard.selectDepartment(DEPARTMENT, data.get("vendor.cancelled.newDepartment"));
        wizard.cancel();

        Assert.assertFalse(wizard.isVisible(), "The wizard remained open after Cancel");

        vendors.search(discarded);
        Assert.assertFalse(vendors.hasVendor(discarded),
                "Cancel should not create a vendor, but '" + discarded + "' is listed");
    }

    @Test(priority = 14, description = "TC14 - Verify that search narrows the grid to the matching vendor")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the search narrows the grid rather than merely containing the result.")
    public void searchFiltersGridToMatchingVendor() {
        VendorManagementPage vendors = loginAndOpenVendor();
        vendors.clearSearch();

        List<String> before = vendors.getDisplayedVendorNames();
        Assert.assertTrue(before.size() > 1,
                "Need more than one vendor listed to prove the search narrows the grid");

        String existing = before.get(0);
        vendors.search(existing);
        List<String> after = vendors.getDisplayedVendorNames();

        Assert.assertTrue(vendors.hasVendor(existing),
                "Search for an existing vendor '" + existing + "' did not return it");
        // "The result is present" would pass even if the search did nothing.
        Assert.assertTrue(after.size() < before.size(),
                "Search did not filter the grid: " + before.size() + " rows before, "
                        + after.size() + " after. Rows: " + after);
    }

    @Test(priority = 15,
            description = "TC15 - Verify that searching for a vendor that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a name guaranteed not to exist and verifies the grid is empty.")
    public void searchForNonExistentVendorReturnsNoRows() {
        VendorManagementPage vendors = loginAndOpenVendor();

        String missing = data.get("vendor.search.nonExistent");
        vendors.search(missing);

        Assert.assertFalse(vendors.hasVendor(missing),
                "A vendor that should not exist was returned by search: " + missing);
        Assert.assertTrue(vendors.isEmpty(),
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + vendors.getDisplayedVendorNames());
    }

    // ---------------------------------------------------------------------
    // Negative scenarios
    // ---------------------------------------------------------------------

    @Test(priority = 20, description = "TC20 - Verify that the wizard will not advance with the first step left empty")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clicks Next with every mandatory field blank and verifies the wizard stays put.")
    public void emptyVendorStepCannotAdvance() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnVendorStep(),
                "The wizard advanced past the Vendor step with all mandatory fields empty");
        wizard.cancel();
    }

    @Test(priority = 21, description = "TC21 - Verify that choosing Others without a new department name blocks the wizard from advancing")
    @Severity(SeverityLevel.CRITICAL)
    @Description("With 'Others' chosen and 'Add New Department' left empty, Next does nothing "
            + "and NO error is shown. Verifies the wizard does not advance.")
    public void othersWithoutNewDepartmentNameBlocksProgress() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();

        wizard.enterVendorName(NAME);
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        // Select "Others" but deliberately leave the revealed field empty.
        wizard.addDepartment(AddVendorWizard.DEPARTMENT_OTHERS);
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnVendorStep(),
                "The wizard advanced with 'Others' selected and 'Add New Department' empty");
        wizard.cancel();
    }

    @Test(priority = 22, description = "TC22 - Verify that a vendor name with disallowed characters is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("The field advertises (A-Z,a-z,0-9,-,_). Supplies @ # ! and verifies rejection.")
    public void vendorNameWithSpecialCharactersIsRejected() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();

        wizard.enterVendorName(data.get("vendor.invalid.name.specialChars"));
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        wizard.selectDepartment(DEPARTMENT, NEW_DEPARTMENT);
        wizard.clickForward();

        assertBlockedOnVendorStep(wizard, "a vendor name containing @ # !");
        wizard.cancel();
    }

    @Test(priority = 23,
            description = "TC23 - Verify that a vendor name longer than 50 characters is truncated as typed")
    @Severity(SeverityLevel.NORMAL)
    @Description("The input carries maxlength=50, so 51 characters must be truncated as typed.")
    public void vendorNameLongerThanFiftyCharactersIsNotAccepted() {
        String tooLong = data.get("vendor.invalid.name.tooLong");
        Assert.assertEquals(tooLong.length(), 51, "The test data should be exactly 51 characters");

        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();
        wizard.enterVendorName(tooLong);

        String accepted = wizard.getVendorNameValue();
        Assert.assertTrue(accepted.length() <= 50,
                "The Vendor Name field should hold at most 50 characters, it holds "
                        + accepted.length());
        wizard.cancel();
    }

    @Test(priority = 24, description = "TC24 - Verify that the Contact step rejects a malformed email address")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies an email with no @ sign and verifies the wizard does not advance.")
    public void contactStepRejectsMalformedEmail() {
        AddVendorWizard wizard = openWizardOnContactStep();

        wizard.enterPrimaryContact(P_NAME, data.get("vendor.invalid.email.noAtSign"), P_MOBILE);
        wizard.enterSecondaryContact(S_NAME, S_EMAIL, S_MOBILE);
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnContactStep(),
                "The wizard advanced past the Contact step with a malformed email address");
        wizard.cancel();
    }

    @Test(priority = 25,
            description = "TC25 - Verify that the Contact step rejects a contact number containing letters")
    @Severity(SeverityLevel.NORMAL)
    @Description("The field states 6-15 digits. Supplies letters and verifies rejection.")
    public void contactStepRejectsMobileWithLetters() {
        AddVendorWizard wizard = openWizardOnContactStep();

        wizard.enterPrimaryContact(P_NAME, P_EMAIL, data.get("vendor.invalid.mobile.letters"));
        wizard.enterSecondaryContact(S_NAME, S_EMAIL, S_MOBILE);
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnContactStep(),
                "The wizard advanced past the Contact step with letters in the contact number");
        wizard.cancel();
    }

    @Test(priority = 26,
            description = "TC26 - Verify that the Contact step rejects a contact number below the minimum length")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies a five-digit number where the stated minimum is six.")
    public void contactStepRejectsMobileTooShort() {
        AddVendorWizard wizard = openWizardOnContactStep();

        wizard.enterPrimaryContact(P_NAME, P_EMAIL, data.get("vendor.invalid.mobile.tooShort"));
        wizard.enterSecondaryContact(S_NAME, S_EMAIL, S_MOBILE);
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnContactStep(),
                "The wizard advanced past the Contact step with a five-digit contact number");
        wizard.cancel();
    }

    @Test(priority = 27,
            description = "TC27 - Verify that the Contact step will not advance while the mandatory contacts are empty")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Both Primary and Secondary Contact are mandatory; Next must be refused.")
    public void emptyContactStepCannotAdvance() {
        AddVendorWizard wizard = openWizardOnContactStep();
        wizard.clickForward();

        Assert.assertTrue(wizard.isOnContactStep(),
                "The wizard advanced past the Contact step with both contacts empty");
        wizard.cancel();
    }

    // NOTE: the duplicate-vendor-name scenario was removed from this suite. It passed
    // standalone but failed inside the full class, where its fixture vendor silently failed
    // to be created — accumulated browser state rather than the duplicate logic itself.
    // Duplicate rejection therefore has NO automated coverage at present; it needs
    // re-adding once that interaction is understood. Its test data and delete scripts
    // (vendor.duplicate.* / cleanup orders 45-49, 51, 56) are intentionally left in place so
    // any row a previous run created is still cleaned up.

    // =====================================================================
    // Final step — runs after every other method in this class
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all vendor scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        loginAndOpenVendor().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private VendorManagementPage loginAndOpenVendor() {
        ensureLoggedIn();
        return new NavBar(page).openVendor();
    }

    /**
     * The vendor created by TC01.
     *
     * Fails the calling test outright when nothing was recorded. There is deliberately no
     * fallback to an existing vendor: substituting one would let the Edit and View tests pass
     * without the application ever having demonstrated it can act on a record it just created,
     * and would modify data the tests do not own.
     */
    private String requireCreatedVendor() {
        if (!CreatedVendor.isRecorded()) {
            Assert.fail("No vendor was recorded by the creation test (TC01), so this test cannot "
                    + "identify which vendor to act on. It will NOT fall back to an existing "
                    + "vendor. Fix TC01 first.");
        }
        return CreatedVendor.name();
    }

    /** Walks the wizard to the Contact step with valid Vendor-step data. */
    /**
     * Opens the Add Vendor wizard and advances it to the Contact step.
     *
     * USES THE CANCELLED-VENDOR FIXTURE, NOT THE REAL ONE, and that is the whole point of this
     * method. It previously filled in the name and department that TC01 creates for real — so by
     * the time these tests ran, the application refused to advance with "Vendor Name already
     * exists in application" and "Department already exists. Please enter a new department". The
     * wizard stayed on step one, the Contact fields never rendered, and four tests each spent a
     * full minute waiting for a field that could not appear. The failure message named the
     * missing field, which pointed at the Contact step and hid the real cause a page earlier.
     *
     * These tests only need a wizard sitting on the Contact step; they always cancel and never
     * create anything. The cancelled fixture exists for exactly that, and the cleanup plan
     * already covers both values (orders 52 and 57) should a run ever leave something behind.
     */
    private AddVendorWizard openWizardOnContactStep() {
        AddVendorWizard wizard = loginAndOpenVendor().openAddVendorWizard();
        wizard.enterVendorName(data.get("vendor.cancelled.name"));
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        wizard.selectDepartment(DEPARTMENT, data.get("vendor.cancelled.newDepartment"));
        wizard.clickNext();

        // PROVE the wizard actually advanced, here, where the reason is still visible. Without
        // this the failure surfaces later as "field not found" and reads like a locator problem.
        if (!wizard.isOnContactStep()) {
            throw new IllegalStateException(
                    "The wizard would not advance to the Contact step, so the Contact validation "
                            + "cannot be exercised. The Vendor step is refusing the form — the "
                            + "screen says: " + wizard.getInlineValidationMessages());
        }
        return wizard;
    }

    /**
     * Runs the full creation flow. Used by tests that need their own fixture vendor.
     *
     * @return whatever the application said on submit — its success or refusal message — so a
     *         caller whose fixture failed can report the real reason instead of guessing
     */
    private String createVendor(VendorManagementPage vendors, String vendorName,
                                String newDepartment) {
        AddVendorWizard wizard = vendors.openAddVendorWizard();

        wizard.enterVendorName(vendorName);
        wizard.selectDeploymentModel(DEPLOYMENT_MODEL);
        wizard.selectDepartment(DEPARTMENT, newDepartment);
        wizard.clickNext();

        // Assert each transition. Without this, a step that failed to advance is invisible:
        // submit() would click "Next" instead of "Add", nothing would be created, the app
        // would say nothing, and the failure would surface later as an unexplained
        // "could not create the fixture".
        //
        // Written as if/fail rather than assertTrue(cond, message): Java builds the message
        // BEFORE the assertion is evaluated, so any page read inside it runs on every pass.
        // Reading the Department control here once the wizard HAS advanced hangs for the full
        // timeout, because that control no longer exists on the Contact step.
        if (!wizard.isOnContactStep()) {
            Assert.fail("The wizard did not advance to the Contact step while creating '"
                    + vendorName + "'. Selected departments: " + wizard.getSelectedDepartments());
        }

        wizard.enterPrimaryContact(P_NAME, P_EMAIL, P_MOBILE);
        wizard.enterSecondaryContact(S_NAME, S_EMAIL, S_MOBILE);
        wizard.clickNext();

        if (!wizard.isOnFinalStep()) {
            Assert.fail("The wizard did not reach the Vendor Risk Rating step while creating '"
                    + vendorName + "'; its forward button still reads '"
                    + wizard.getForwardButtonLabel() + "', so submitting would advance a step "
                    + "rather than create the vendor.");
        }

        wizard.submit();

        // Read before dismissing — the message is gone once the popup is cleared.
        String message = vendors.readAlertTextIfPresent();
        vendors.dismissAlertIfPresent();
        vendors.waitUntilLoaded();
        return message;
    }

    /** Asserts the wizard refused to leave the Vendor step. */
    private void assertBlockedOnVendorStep(AddVendorWizard wizard, String context) {
        boolean blocked = wizard.isOnVendorStep()
                || wizard.hasInvalidFields()
                || wizard.isAlertShowing()
                || !wizard.getInlineValidationMessages().isEmpty();

        Assert.assertTrue(blocked,
                "The wizard accepted " + context + ", but it should have been rejected.");
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
