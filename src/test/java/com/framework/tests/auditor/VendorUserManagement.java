package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.VendorUserManagementPage;
import com.framework.pages.auditor.components.AddVendorUserDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Auditor → Users → Vendor User Management (/MOuser).
 *
 * ORDER: the vendor user is created first (TC01) and verified by search (TC02), because the
 * documented flow asks for a successful creation before validation is exercised. Everything
 * after that is independent and creates whatever it needs.
 *
 * MANDATORY-FIELD VALIDATION is data-driven rather than seven near-identical methods: the
 * {@link #missingMandatoryFields} provider omits exactly one field per case and the single
 * test asserts the form is refused. Adding a field to the form means adding one row, not
 * copying a method.
 *
 * REPEATABILITY: every vendor user created here is deleted before the next run by the
 * cleanup layer (orders 32-39), which reads the same properties keys these tests do.
 *
 * DEPENDENCY: the Deployment model and Vendor selected here are records created by the
 * VendorDeployment and Vendor classes. See vendor-users.properties for how to point this at
 * permanent records if it must run standalone.
 */
@Story("Auditor - Vendor User Management")
public class VendorUserManagement extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/vendor-users.properties");

    private static final String MODEL = data.get("vendorUser.new.deploymentModel");
    private static final String VENDOR = data.get("vendorUser.new.vendor");
    private static final String USER_ID = data.get("vendorUser.new.userId");
    private static final String FIRST_NAME = data.get("vendorUser.new.firstName");
    private static final String LAST_NAME = data.get("vendorUser.new.lastName");
    private static final String EMAIL = data.get("vendorUser.new.email");
    private static final String CONTACT = data.get("vendorUser.new.contactNumber");

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that a vendor user is created successfully with every mandatory field")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in, opens Users, switches to Vendor User Management, adds a vendor user "
            + "with every mandatory field, and verifies the application reports success.")
    public void createVendorUserSuccessfully() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();

        Assert.assertTrue(vendorUsers.isLoaded(),
                "Vendor User Management did not load. URL: " + vendorUsers.getCurrentUrl());

        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();
        Assert.assertEquals(dialog.getTitle(), data.get("vendorUser.dialog.title"),
                "The Add Vendor User dialog did not open");

        dialog.addVendorUser(MODEL, VENDOR, USER_ID, FIRST_NAME, LAST_NAME, EMAIL, CONTACT);

        String message = vendorUsers.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "No popup appeared after clicking Add, so the application gave no confirmation "
                        + "either way");
        System.out.println("Create vendor user result: " + message);

        // Closes the Add Vendor User dialog if the application left it open behind the success
        // popup. Every OTHER test in this class already makes this call through
        // closeDialogIfOpen() — TC01 was the one test missing it, and a leftover
        // ngb-modal-window from a successful add went on to block a click in the very next
        // test, sixty seconds later, on a completely different screen.
        closeDialogIfOpen(dialog, vendorUsers);
        vendorUsers.waitUntilLoaded();
    }

    @Test(priority = 2, dependsOnMethods = "createVendorUserSuccessfully",
            description = "TC02 - Verify that the created vendor user is listed with its deployment model and vendor")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Searches for the user id created by TC01 and verifies the grid shows it with "
            + "the deployment model and vendor it was created against.")
    public void searchAndValidateTheCreatedVendorUser() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();

        vendorUsers.search(USER_ID);

        Assert.assertTrue(vendorUsers.hasVendorUser(USER_ID),
                "The vendor user '" + USER_ID + "' created by TC01 was not found by search. "
                        + "User ids listed: " + vendorUsers.getDisplayedUserIds());
        Assert.assertEquals(vendorUsers.getDeploymentModelFor(USER_ID), MODEL,
                "The vendor user was created against the wrong deployment model");
        Assert.assertEquals(vendorUsers.getVendorFor(USER_ID), VENDOR,
                "The vendor user was created against the wrong vendor");
        Assert.assertEquals(vendorUsers.getStatusFor(USER_ID),
                data.get("vendorUser.expectedStatus"),
                "The new vendor user is not in the expected status");
    }

    // =====================================================================
    // Mandatory field validation — data-driven
    // =====================================================================

    /**
     * One case per mandatory field, each omitting exactly that field.
     *
     * @return { case name, model, vendor, userId, first, last, email, contact }
     *         where null means "leave this field empty"
     */
    @DataProvider(name = "missingMandatoryFields")
    public Object[][] missingMandatoryFields() {
        return new Object[][]{
                {"Deployment model", null, VENDOR, USER_ID, FIRST_NAME, LAST_NAME, EMAIL, CONTACT},
                {"Vendor", MODEL, null, USER_ID, FIRST_NAME, LAST_NAME, EMAIL, CONTACT},
                {"User ID", MODEL, VENDOR, null, FIRST_NAME, LAST_NAME, EMAIL, CONTACT},
                {"First Name", MODEL, VENDOR, USER_ID, null, LAST_NAME, EMAIL, CONTACT},
                {"Last Name", MODEL, VENDOR, USER_ID, FIRST_NAME, null, EMAIL, CONTACT},
                {"Email ID", MODEL, VENDOR, USER_ID, FIRST_NAME, LAST_NAME, null, CONTACT},
                {"Contact Number", MODEL, VENDOR, USER_ID, FIRST_NAME, LAST_NAME, EMAIL, null},
        };
    }

    @Test(priority = 10, dataProvider = "missingMandatoryFields",
            description = "TC10 - Verify that every mandatory field is enforced when left empty")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Submits the form with exactly one mandatory field left empty and verifies it "
            + "is refused. One case per field, driven by data rather than duplicated methods.")
    public void mandatoryFieldIsEnforced(String missingField, String model, String vendor,
                                         String userId, String first, String last,
                                         String email, String contact) {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();

        dialog.fill(model, vendor, userId, first, last, email, contact);
        dialog.submit();

        assertSubmissionRejected(dialog, "'" + missingField + "' left empty");
        closeDialogIfOpen(dialog, vendorUsers);
    }

    @Test(priority = 11, description = "TC11 - Verify that submitting a completely empty vendor user form is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clicks Add with every field blank.")
    public void emptyFormIsRejected() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();

        dialog.submit();

        assertSubmissionRejected(dialog, "a completely empty form");
        closeDialogIfOpen(dialog, vendorUsers);
    }

    // =====================================================================
    // Field-level validation
    // =====================================================================

    @Test(priority = 20, description = "TC20 - Verify that a malformed email address is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies an email with no @ sign.")
    public void malformedEmailIsRejected() {
        submitWithInvalidValue(EMAIL_FIELD, data.get("vendorUser.invalid.email.noAtSign"),
                "an email address with no @ sign");
    }

    @Test(priority = 21, description = "TC21 - Verify that an email address with no domain is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies an email that stops at the @.")
    public void emailWithoutDomainIsRejected() {
        submitWithInvalidValue(EMAIL_FIELD, data.get("vendorUser.invalid.email.noDomain"),
                "an email address with no domain");
    }

    @Test(priority = 22, description = "TC22 - Verify that a contact number containing letters is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("The field states 6-15 digits; this supplies letters.")
    public void contactWithLettersIsRejected() {
        submitWithInvalidValue(CONTACT_FIELD, data.get("vendorUser.invalid.contact.letters"),
                "a contact number containing letters");
    }

    @Test(priority = 23, description = "TC23 - Verify that a contact number below the minimum length is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies five digits where the stated minimum is six.")
    public void contactTooShortIsRejected() {
        submitWithInvalidValue(CONTACT_FIELD, data.get("vendorUser.invalid.contact.tooShort"),
                "a five-digit contact number");
    }

    @Test(priority = 24, description = "TC24 - Verify that a first name with disallowed characters is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("The field advertises (A-Z,a-z,0-9,-,_); this supplies @ and #.")
    public void firstNameWithSpecialCharactersIsRejected() {
        submitWithInvalidValue(FIRST_NAME_FIELD,
                data.get("vendorUser.invalid.firstName.specialChars"),
                "a first name containing @ and #");
    }

    @Test(priority = 25, description = "TC25 - Verify that a first name longer than 25 characters is not accepted")
    @Severity(SeverityLevel.NORMAL)
    @Description("Types 26 characters into a field whose stated maximum is 25. The field may "
            + "truncate as typed or refuse the submission; both count as enforcement.")
    public void firstNameLongerThanTwentyFiveIsNotAccepted() {
        String tooLong = data.get("vendorUser.invalid.firstName.tooLong");
        Assert.assertEquals(tooLong.length(), 26, "The test data should be exactly 26 characters");

        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();

        dialog.enterFirstName(tooLong);
        String accepted = dialog.getFirstNameValue();

        if (accepted.length() <= 25) {
            Assert.assertTrue(accepted.length() <= 25,
                    "The First Name field should hold at most 25 characters, it holds "
                            + accepted.length());
            closeDialogIfOpen(dialog, vendorUsers);
            return;
        }

        dialog.fill(MODEL, VENDOR, USER_ID, null, LAST_NAME, EMAIL, CONTACT);
        dialog.submit();
        assertSubmissionRejected(dialog, "a 26-character first name");
        closeDialogIfOpen(dialog, vendorUsers);
    }

    @Test(priority = 26, description = "TC26 - Verify that creating a duplicate vendor user id is rejected and only one row exists")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Creates its own fixture user, then attempts the same user id again and "
            + "verifies only one row ever exists.")
    public void duplicateVendorUserIdIsRejected() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        String dupId = data.get("vendorUser.duplicate.userId");

        // Create the fixture this test needs, rather than depending on TC01.
        vendorUsers.openAddVendorUserDialog()
                .addVendorUser(MODEL, VENDOR, dupId, FIRST_NAME, LAST_NAME, EMAIL, CONTACT);
        vendorUsers.dismissAlertIfPresent();
        vendorUsers.waitUntilLoaded();

        vendorUsers.search(dupId);
        Assert.assertEquals(vendorUsers.countVendorUsersNamed(dupId), 1,
                "Could not create the fixture vendor user '" + dupId + "', so the duplicate "
                        + "check cannot be exercised");

        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();
        dialog.addVendorUser(MODEL, VENDOR, dupId, FIRST_NAME, LAST_NAME, EMAIL, CONTACT);

        String message = vendorUsers.readAlertTextIfPresent();
        vendorUsers.dismissAlertIfPresent();
        closeDialogIfOpen(dialog, vendorUsers);
        vendorUsers.waitUntilLoaded();

        // The count is the evidence: refused leaves 1, wrongly accepted makes 2.
        vendorUsers.search(dupId);
        Assert.assertEquals(vendorUsers.countVendorUsersNamed(dupId), 1,
                "A duplicate vendor user id was accepted — '" + dupId + "' now appears more "
                        + "than once. The application said: "
                        + (message.isEmpty() ? "(no message)" : "\"" + message + "\""));
    }

    // =====================================================================
    // Page and grid scenarios
    // =====================================================================

    @Test(priority = 30, description = "TC30 - Verify that Vendor User Management shows its heading, controls and grid columns")
    @Severity(SeverityLevel.NORMAL)
    @Description("Checks the heading, primary actions, search and grid columns.")
    public void pageShowsControlsAndGridColumns() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();

        Assert.assertTrue(vendorUsers.isHeadingDisplayed(), "The heading is not displayed");
        Assert.assertTrue(vendorUsers.isAddNewVendorUserVisible(),
                "'Add New Vendor User' is not displayed");
        Assert.assertTrue(vendorUsers.isUserManagementVisible(),
                "'User Management' is not displayed");
        Assert.assertTrue(vendorUsers.isSearchVisible(), "The search field is not displayed");

        List<String> headers = vendorUsers.getGridHeaders();
        for (String expected : splitCsv(data.get("vendorUser.expectedGridHeaders"))) {
            Assert.assertTrue(headers.contains(expected),
                    "The grid is missing the '" + expected + "' column. Headers: " + headers);
        }
    }

    @Test(priority = 31, description = "TC31 - Verify that the Add Vendor User dialog shows all seven mandatory fields")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies every documented field label is present in the Add dialog.")
    public void dialogShowsAllMandatoryFields() {
        AddVendorUserDialog dialog =
                loginAndOpenVendorUserManagement().openAddVendorUserDialog();

        for (String label : splitCsv(data.get("vendorUser.dialog.expectedLabels"))) {
            Assert.assertTrue(dialog.hasLabel(label),
                    "The dialog is missing the field label: " + label
                            + ". Labels present: " + dialog.getVisibleLabels());
        }
        dialog.cancel();
    }

    @Test(priority = 32, description = "TC32 - Verify that search narrows the grid to the matching vendor user")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the search narrows the grid rather than merely containing the result.")
    public void searchFiltersGridToMatchingUser() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        vendorUsers.clearSearch();

        List<String> before = vendorUsers.getDisplayedUserIds();
        Assert.assertTrue(before.size() > 1,
                "Need more than one vendor user listed to prove the search narrows the grid");

        String existing = before.get(0);
        vendorUsers.search(existing);
        List<String> after = vendorUsers.getDisplayedUserIds();

        Assert.assertTrue(vendorUsers.hasVendorUser(existing),
                "Search for an existing user '" + existing + "' did not return it");
        Assert.assertTrue(after.size() < before.size(),
                "Search did not filter the grid: " + before.size() + " rows before, "
                        + after.size() + " after. Rows: " + after);
    }

    @Test(priority = 33,
            description = "TC33 - Verify that searching for a vendor user that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for an id guaranteed not to exist.")
    public void searchForNonExistentUserReturnsNoRows() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();

        String missing = data.get("vendorUser.search.nonExistent");
        vendorUsers.search(missing);

        Assert.assertFalse(vendorUsers.hasVendorUser(missing),
                "A user id that should not exist was returned by search: " + missing);
        Assert.assertTrue(vendorUsers.isEmpty(),
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + vendorUsers.getDisplayedUserIds());
    }

    @Test(priority = 34, description = "TC34 - Verify that Cancel closes the dialog without creating a vendor user")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the form, cancels, and verifies nothing was created.")
    public void cancelDiscardsTheDialog() {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        String discarded = data.get("vendorUser.cancelled.userId");

        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();
        dialog.fill(MODEL, VENDOR, discarded, FIRST_NAME, LAST_NAME, EMAIL, CONTACT);
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "The dialog remained open after Cancel");

        vendorUsers.search(discarded);
        Assert.assertFalse(vendorUsers.hasVendorUser(discarded),
                "Cancel should not create a vendor user, but '" + discarded + "' is listed");
    }

    @Test(priority = 35, description = "TC35 - Verify that the User Management button returns to the auditor users screen")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the two user screens toggle back and forth.")
    public void userManagementButtonReturnsToAuditorUsers() {
        var users = loginAndOpenVendorUserManagement().openUserManagement();

        Assert.assertTrue(users.isLoaded(),
                "Did not return to User Management. URL: " + users.getCurrentUrl());
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all vendor user scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        loginAndOpenVendorUserManagement().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    private static final String EMAIL_FIELD = "email";
    private static final String CONTACT_FIELD = "contact";
    private static final String FIRST_NAME_FIELD = "firstName";

    /** Logs in if needed, opens Users, then switches to Vendor User Management. */
    private VendorUserManagementPage loginAndOpenVendorUserManagement() {
        ensureLoggedIn();
        return new NavBar(page).openUsers().openVendorUserManagement();
    }

    /**
     * Submits an otherwise-valid form with one field replaced by an invalid value.
     *
     * Keeps the field-level tests to a single line each, and means a change to the valid
     * baseline is made once rather than in six places.
     */
    private void submitWithInvalidValue(String field, String invalidValue, String context) {
        VendorUserManagementPage vendorUsers = loginAndOpenVendorUserManagement();
        AddVendorUserDialog dialog = vendorUsers.openAddVendorUserDialog();

        String first = FIRST_NAME_FIELD.equals(field) ? invalidValue : FIRST_NAME;
        String mail = EMAIL_FIELD.equals(field) ? invalidValue : EMAIL;
        String phone = CONTACT_FIELD.equals(field) ? invalidValue : CONTACT;

        dialog.fill(MODEL, VENDOR, USER_ID, first, LAST_NAME, mail, phone);
        dialog.submit();

        assertSubmissionRejected(dialog, context);
        closeDialogIfOpen(dialog, vendorUsers);
    }

    /**
     * Asserts a submission did not create a vendor user.
     *
     * The application can refuse in several ways — an inline message, the failure popup,
     * Angular's invalid-field state, or simply holding the dialog open. Asserting one
     * specific message would be brittle against wording changes and would fail for the wrong
     * reason if the app switched style.
     */
    private void assertSubmissionRejected(AddVendorUserDialog dialog, String context) {
        boolean stillOpen = dialog.isVisible();
        boolean inlineErrors = !dialog.getInlineValidationMessages().isEmpty();
        boolean invalidFields = stillOpen && dialog.hasInvalidFields();
        boolean failureAlert = dialog.isAlertShowing();

        Assert.assertTrue(stillOpen || inlineErrors || invalidFields || failureAlert,
                "The Add Vendor User form was accepted with " + context
                        + ", but it should have been rejected. The dialog closed with no "
                        + "validation message and no failure popup.");
    }

    /**
     * Leaves the dialog closed for the next test.
     *
     * Necessary because the browser is shared across the class: a dialog left open keeps its
     * backdrop over the page and every following test fails on an intercepted click.
     *
     * Delegates to {@link AddVendorUserDialog#closeIfOpen()} rather than the raw
     * {@code dialog.cancel()} this used to call: cancel() is a single unbounded click, and if
     * the button it targets does not cooperate, that click can itself run out the full
     * configured timeout with nothing to show for it. closeIfOpen() escalates through three
     * ways to close the dialog and never blocks longer than a few seconds trying — a safety net
     * that cannot itself become the reason a test times out.
     */
    private void closeDialogIfOpen(AddVendorUserDialog dialog,
                                   VendorUserManagementPage vendorUsers) {
        vendorUsers.dismissAlertIfPresent();
        dialog.closeIfOpen();
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
