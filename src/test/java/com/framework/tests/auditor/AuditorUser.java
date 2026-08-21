package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.UserManagementPage;
import com.framework.pages.auditor.components.AddUserDialog;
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
 * Auditor → Users module.
 *
 * Covers the documented flow (login → Users tab → Add New User → validate the dialog →
 * create a user → search for it → log out) plus the negative cases around it.
 *
 * INDEPENDENCE: every method logs in for itself and creates only data it owns, so the
 * class can run in any order, in isolation, or repeatedly. The two methods that create
 * an account deliberately use different user ids (auditor.newUser vs auditor.duplicateUser)
 * — sharing one id would make whichever ran first change the other's outcome.
 *
 * REPEATABILITY: both accounts are removed before the next run by the cleanup layer, which
 * reads the same properties keys these tests do. See src/test/resources/db/cleanup-plan.json.
 */
@Story("Auditor - User Management")
public class AuditorUser extends BaseTest {

    private static final PropertyDataReader data = PropertyDataReader.of("test-data/users.properties");

    private static final String NEW_USER_ID = data.get("auditor.newUser.userId");
    private static final String NEW_USER_EMAIL = data.get("auditor.newUser.emailId");
    private static final String NEW_USER_CONTACT = data.get("auditor.newUser.contactNumber");
    private static final String NEW_USER_ROLE = data.get("auditor.newUser.role");

    private static final String DUP_USER_ID = data.get("auditor.duplicateUser.userId");
    private static final String DUP_USER_EMAIL = data.get("auditor.duplicateUser.emailId");
    private static final String DUP_USER_CONTACT = data.get("auditor.duplicateUser.contactNumber");
    private static final String DUP_USER_ROLE = data.get("auditor.duplicateUser.role");

    // =====================================================================
    // Positive scenarios
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the Users tab opens the User Management page with its heading and primary controls")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in, clicks the Users tab from the dashboard, and verifies the "
            + "User Management page loads with its heading and primary controls.")
    public void usersTabOpensUserManagementPage() {
        UserManagementPage users = loginAndOpenUserManagement();

        Assert.assertTrue(users.isLoaded(),
                "User Management did not load. Current URL: " + users.getCurrentUrl());
        Assert.assertEquals(users.getHeading(), data.get("auditor.userManagement.heading"),
                "User Management page heading did not match");
        Assert.assertTrue(users.isAddNewUserVisible(), "'Add New User' button is not displayed");
        Assert.assertTrue(users.isSearchVisible(), "Search field is not displayed");
    }

    @Test(priority = 2, description = "TC02 - Verify that Add New User opens the Add User dialog identified by its title")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies the modal that opens is the Add User window, identified by its title label.")
    public void addNewUserOpensDialogWithCorrectTitle() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();

        Assert.assertTrue(dialog.isVisible(), "Add User dialog did not open");
        Assert.assertEquals(dialog.getTitle(), data.get("auditor.addUser.dialogTitle"),
                "Add User dialog title did not match");
    }

    @Test(priority = 3, description = "TC03 - Verify that the Add User dialog shows the User ID, Email ID, Contact Number and User Role fields")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Validates that User ID, Email ID, Contact Number and User Role are all present.")
    public void addUserDialogShowsAllRequiredFieldLabels() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();

        List<String> expected = splitCsv(data.get("auditor.addUser.expectedLabels"));
        for (String label : expected) {
            Assert.assertTrue(dialog.hasLabel(label),
                    "Add User dialog is missing the field label: " + label);
        }
    }

    @Test(priority = 4, description = "TC04 - Verify that User Role is a dropdown offering the expected roles")
    @Severity(SeverityLevel.NORMAL)
    @Description("Confirms User Role renders as a select element and lists the roles seen in the grid.")
    public void userRoleIsADropdownWithExpectedOptions() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();

        Assert.assertTrue(dialog.isUserRoleADropdown(),
                "User Role should be a dropdown (<select>) but it is not");

        List<String> options = dialog.getUserRoleOptions();
        for (String role : splitCsv(data.get("auditor.addUser.expectedRoles"))) {
            Assert.assertTrue(options.contains(role),
                    "User Role dropdown is missing '" + role + "'. Options present: " + options);
        }
    }

    @Test(priority = 5, description = "TC05 - Verify that a new user is created and appears in the grid with the chosen role when searched")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The full documented flow: opens Add User, fills every field, submits, then "
            + "searches for the new user id and verifies the row is listed with the chosen role.")
    public void addNewUserSuccessfullyAndFindItBySearch() {
        UserManagementPage users = loginAndOpenUserManagement();

        users.openAddUserDialog()
                .addUser(NEW_USER_ID, NEW_USER_EMAIL, NEW_USER_CONTACT, NEW_USER_ROLE);

        // The app confirms through the shared alert popup; clear it before touching the grid,
        // or its backdrop blocks the search box.
        users.dismissAlertIfPresent();

        users.search(NEW_USER_ID);

        Assert.assertTrue(users.hasUser(NEW_USER_ID),
                "Newly created user '" + NEW_USER_ID + "' was not found by search. "
                        + "User ids listed: " + users.getDisplayedUserIds());
        Assert.assertEquals(users.getRoleFor(NEW_USER_ID), NEW_USER_ROLE,
                "The new user was created with the wrong role");
    }

    @Test(priority = 6, description = "TC06 - Verify that searching a known user id filters the grid to that user")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a user id already present in the grid and verifies the filter applies.")
    public void searchFiltersGridToMatchingUser() {
        UserManagementPage users = loginAndOpenUserManagement();

        List<String> before = users.getDisplayedUserIds();
        Assert.assertFalse(before.isEmpty(), "The user grid is empty; cannot exercise search");

        String existing = before.get(0);
        users.search(existing);

        Assert.assertTrue(users.hasUser(existing),
                "Search for an existing user '" + existing + "' did not return it");
        Assert.assertTrue(users.getDisplayedUserIds().stream()
                        .allMatch(id -> id.equalsIgnoreCase(existing)),
                "Search returned rows that do not match the term. Rows: " + users.getDisplayedUserIds());
    }

    @Test(priority = 7, description = "TC07 - Verify that Cancel closes the Add User dialog without creating a user")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the form, clicks Cancel, and verifies the dialog closes and no user is added.")
    public void cancelDiscardsTheAddUserDialog() {
        UserManagementPage users = loginAndOpenUserManagement();

        String discardedId = "cancelled_" + NEW_USER_ID;
        AddUserDialog dialog = users.openAddUserDialog();
        dialog.fill(discardedId, NEW_USER_EMAIL, NEW_USER_CONTACT, NEW_USER_ROLE);
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "Add User dialog remained open after Cancel");

        users.search(discardedId);
        Assert.assertFalse(users.hasUser(discardedId),
                "Cancel should not create a user, but '" + discardedId + "' appears in the grid");
    }

    @Test(priority = 8, description = "TC08 - Verify that logout returns the user to the login page")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Uses the account menu to log out and verifies the login form is displayed again.")
    public void logoutReturnsToLoginPage() {
        LoginPage loginPage = loginAndOpenUserManagement().logout();

        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Negative scenarios
    // =====================================================================

    @Test(priority = 9, description = "TC09 - Verify that submitting an empty Add User form is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clicks Add with every required field blank and verifies the user is not created.")
    public void emptyFormIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.submit();

        assertSubmissionRejected(dialog, "an empty form");
    }

    @Test(priority = 10, description = "TC10 - Verify that an email address without an @ sign is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies a malformed email and verifies the submission does not succeed.")
    public void invalidEmailWithoutAtSignIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.fill(NEW_USER_ID, data.get("auditor.invalid.email.noAtSign"),
                NEW_USER_CONTACT, NEW_USER_ROLE);
        dialog.submit();

        assertSubmissionRejected(dialog, "an email address with no @ sign");
    }

    @Test(priority = 11, description = "TC11 - Verify that an email address without a domain is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies an email ending at the @ and verifies the submission does not succeed.")
    public void invalidEmailWithoutDomainIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.fill(NEW_USER_ID, data.get("auditor.invalid.email.noDomain"),
                NEW_USER_CONTACT, NEW_USER_ROLE);
        dialog.submit();

        assertSubmissionRejected(dialog, "an email address with no domain");
    }

    @Test(priority = 12, description = "TC12 - Verify that a contact number containing letters is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Types letters into the numeric-only Contact Number field.")
    public void contactNumberWithLettersIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.fill(NEW_USER_ID, NEW_USER_EMAIL,
                data.get("auditor.invalid.contact.letters"), NEW_USER_ROLE);
        dialog.submit();

        assertSubmissionRejected(dialog, "a contact number containing letters");
    }

    @Test(priority = 13, description = "TC13 - Verify that a contact number shorter than the minimum length is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies a five-digit contact number and verifies the submission does not succeed.")
    public void contactNumberTooShortIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.fill(NEW_USER_ID, NEW_USER_EMAIL,
                data.get("auditor.invalid.contact.tooShort"), NEW_USER_ROLE);
        dialog.submit();

        assertSubmissionRejected(dialog, "a contact number that is too short");
    }

    @Test(priority = 14, description = "TC14 - Verify that submitting without choosing a User Role is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Leaves the User Role dropdown on its placeholder and verifies the form is rejected.")
    public void missingUserRoleIsRejected() {
        AddUserDialog dialog = loginAndOpenUserManagement().openAddUserDialog();
        dialog.enterUserId(NEW_USER_ID)
                .enterEmail(NEW_USER_EMAIL)
                .enterContactNumber(NEW_USER_CONTACT);
        // User Role deliberately left on its "Role" placeholder.
        dialog.submit();

        assertSubmissionRejected(dialog, "no User Role selected");
    }

    @Test(priority = 15, description = "TC15 - Verify that adding a user id that already exists is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Creates an account, then attempts to create the same user id again and verifies "
            + "the second attempt is refused. Self-contained: it creates its own fixture rather "
            + "than depending on the account made by TC05.")
    public void duplicateUserIdIsRejected() {
        UserManagementPage users = loginAndOpenUserManagement();

        // Create the fixture this test needs, so it does not depend on TC05 having run.
        users.openAddUserDialog()
                .addUser(DUP_USER_ID, DUP_USER_EMAIL, DUP_USER_CONTACT, DUP_USER_ROLE);
        users.dismissAlertIfPresent();

        // Second attempt with the same user id must be refused.
        AddUserDialog dialog = users.openAddUserDialog();
        dialog.addUser(DUP_USER_ID, DUP_USER_EMAIL, DUP_USER_CONTACT, DUP_USER_ROLE);

        assertSubmissionRejected(dialog, "a duplicate user id");
    }

    @Test(priority = 16, description = "TC16 - Verify that searching for a user id that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for an id guaranteed not to exist and verifies the grid shows no match.")
    public void searchForNonExistentUserReturnsNoRows() {
        UserManagementPage users = loginAndOpenUserManagement();

        String missing = data.get("auditor.search.nonExistentUserId");
        users.search(missing);

        Assert.assertFalse(users.hasUser(missing),
                "A user id that should not exist was returned by search: " + missing);
        Assert.assertTrue(users.isEmpty(),
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + users.getDisplayedUserIds());
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    /**
     * Asserts that a submission did not create a user.
     *
     * The application can refuse input in more than one way — an inline field message, the
     * shared failure popup, or simply holding the modal open. Asserting on one specific
     * message would make the test brittle against wording changes and would fail for the
     * wrong reason if the app switches style. What actually matters, and what is asserted
     * here, is that the dialog did not complete successfully.
     */
    private void assertSubmissionRejected(AddUserDialog dialog, String context) {
        boolean stillOpen = dialog.isVisible();
        boolean inlineErrors = !dialog.getInlineValidationMessages().isEmpty();
        boolean invalidFields = stillOpen && dialog.hasInvalidFields();
        boolean failureAlert = dialog.isAlertShowing();

        Assert.assertTrue(stillOpen || inlineErrors || invalidFields || failureAlert,
                "The Add User form was accepted with " + context
                        + ", but it should have been rejected. The dialog closed with no "
                        + "validation message and no failure alert.");
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
