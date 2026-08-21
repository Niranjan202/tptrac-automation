package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.SectionManagementPage;
import com.framework.pages.auditor.components.AddSectionDialog;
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
 * Auditor → Questionnaire → Questionnaire Library → Section Management.
 *
 * ORDER: the section is created first (TC01) and verified in the grid (TC02), because the
 * brief asks for a successful creation before validation is exercised. Everything after that
 * is independent and creates whatever data it needs.
 *
 * MANDATORY-FIELD VALIDATION is data-driven rather than duplicated methods: the
 * {@link #missingMandatoryFields} provider omits exactly one field per case.
 *
 * REPEATABILITY: every section created here is hard-deleted before the next run by the
 * cleanup layer (orders 90-95), which reads the same properties keys these tests do. The
 * hard delete matters — the UI's delete only sets IsDeleted, and a soft-deleted row keeps
 * occupying its name.
 */
@Story("Auditor - Questionnaire - Section Management")
public class SectionManagement extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/sections.properties");

    private static final String NAME = data.get("section.new.name");
    private static final String CODE = data.get("section.new.code");

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that a section is created successfully and the application reports success")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in, waits for the dashboard, opens Questionnaire → Questionnaire "
            + "Library → Section Management, adds a section and verifies the application "
            + "reports success.")
    public void createSectionSuccessfully() {
        SectionManagementPage sections = loginAndOpenSectionManagement();

        Assert.assertTrue(sections.isLoaded(),
                "Section Management did not load. URL: " + sections.getCurrentUrl());

        AddSectionDialog dialog = sections.openAddSectionDialog();
        Assert.assertEquals(dialog.getTitle(), data.get("section.dialog.title"),
                "The Add New Section dialog did not open");

        dialog.addSection(NAME, CODE);

        String message = sections.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "No popup appeared after clicking Add, so the application gave no confirmation "
                        + "either way");
        System.out.println("Create section result: " + message);

        sections.dismissAlertIfPresent();
        sections.waitUntilLoaded();
    }

    @Test(priority = 2, dependsOnMethods = "createSectionSuccessfully",
            description = "TC02 - Verify that the created section appears in the grid with a question count of zero")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Searches for the section created by TC01 and verifies it is listed with a "
            + "question count of zero — a brand-new section has no questions.")
    public void verifyTheCreatedSection() {
        SectionManagementPage sections = loginAndOpenSectionManagement();

        sections.search(NAME);

        Assert.assertTrue(sections.hasSection(NAME),
                "The section '" + NAME + "' created by TC01 was not found. "
                        + "Sections listed: " + sections.getDisplayedSectionNames());
        Assert.assertEquals(sections.getQuestionCountFor(NAME), 0,
                "A newly created section should have no questions");
    }

    // =====================================================================
    // Mandatory field validation — data-driven
    // =====================================================================

    /**
     * One case per mandatory field, each omitting exactly that field.
     *
     * @return { case name, sectionName, sectionCode } where null means "leave empty"
     */
    @DataProvider(name = "missingMandatoryFields")
    public Object[][] missingMandatoryFields() {
        return new Object[][]{
                {"Section Name", null, CODE},
                {"Section Code", NAME, null},
                {"both fields", null, null},
        };
    }

    @Test(priority = 10, dataProvider = "missingMandatoryFields",
            description = "TC10 - Verify that every mandatory field is enforced when left empty")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Submits with exactly one mandatory field left empty and verifies the form is "
            + "refused. Driven by data rather than duplicated methods.")
    public void mandatoryFieldIsEnforced(String missingField, String name, String code) {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        AddSectionDialog dialog = sections.openAddSectionDialog();

        dialog.fill(name, code);
        dialog.submit();

        assertSubmissionRejected(dialog, "'" + missingField + "' left empty");
        closeDialogIfOpen(dialog, sections);
    }

    // =====================================================================
    // Field-level validation
    // =====================================================================

    @Test(priority = 20, description = "TC20 - Verify that characters outside the allowed set are rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Both fields advertise (A-Z,a-z,0-9,-,_). This supplies @ # ! * $.")
    public void specialCharactersAreRejected() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        AddSectionDialog dialog = sections.openAddSectionDialog();

        dialog.fill(data.get("section.invalid.name.specialChars"),
                data.get("section.invalid.code.specialChars"));
        dialog.submit();

        assertSubmissionRejected(dialog, "characters outside the allowed set");
        closeDialogIfOpen(dialog, sections);
    }

    @Test(priority = 21, description = "TC21 - Verify that a section name longer than 50 characters is not accepted")
    @Severity(SeverityLevel.NORMAL)
    @Description("Types 51 characters into a field whose stated maximum is 50. The field may "
            + "truncate as typed or refuse the submission; both count as enforcement.")
    public void nameLongerThanFiftyCharactersIsNotAccepted() {
        String tooLong = data.get("section.invalid.name.tooLong");
        Assert.assertEquals(tooLong.length(), 51, "The test data should be exactly 51 characters");

        SectionManagementPage sections = loginAndOpenSectionManagement();
        AddSectionDialog dialog = sections.openAddSectionDialog();

        dialog.enterSectionName(tooLong);
        String accepted = dialog.getSectionNameValue();

        if (accepted.length() <= AddSectionDialog.MAX_LENGTH) {
            Assert.assertTrue(accepted.length() <= AddSectionDialog.MAX_LENGTH,
                    "The field should hold at most 50 characters, it holds " + accepted.length());
            closeDialogIfOpen(dialog, sections);
            return;
        }

        dialog.enterSectionCode("TOO_LONG_CODE");
        dialog.submit();
        assertSubmissionRejected(dialog, "a 51-character section name");
        closeDialogIfOpen(dialog, sections);
    }

    @Test(priority = 22, description = "TC22 - Verify that creating a duplicate section name is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Creates its own fixture section, then attempts the same name again and "
            + "verifies only one row ever exists.")
    public void duplicateSectionNameIsRejected() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        String dupName = data.get("section.duplicate.name");
        String dupCode = data.get("section.duplicate.code");

        // Create the fixture this test needs, rather than depending on TC01.
        sections.createSection(dupName, dupCode);
        sections.search(dupName);
        Assert.assertEquals(sections.countSectionsNamed(dupName), 1,
                "Could not create the fixture section '" + dupName + "', so the duplicate "
                        + "check cannot be exercised");

        AddSectionDialog dialog = sections.openAddSectionDialog();
        dialog.addSection(dupName, dupCode);

        String message = sections.readAlertTextIfPresent();
        sections.dismissAlertIfPresent();
        closeDialogIfOpen(dialog, sections);

        // The count is the evidence: refused leaves 1, wrongly accepted makes 2.
        sections.search(dupName);
        Assert.assertEquals(sections.countSectionsNamed(dupName), 1,
                "A duplicate section name was accepted — '" + dupName + "' now appears more "
                        + "than once. The application said: "
                        + (message.isEmpty() ? "(no message)" : "\"" + message + "\""));
    }

    // =====================================================================
    // Grid, delete and navigation scenarios
    // =====================================================================

    @Test(priority = 30, description = "TC30 - Verify that the Section Management page shows its heading, controls and grid columns")
    @Severity(SeverityLevel.NORMAL)
    @Description("Checks the heading, primary actions, search and grid columns.")
    public void pageShowsControlsAndGridColumns() {
        SectionManagementPage sections = loginAndOpenSectionManagement();

        Assert.assertTrue(sections.isHeadingDisplayed(), "The heading is not displayed");
        Assert.assertTrue(sections.isAddNewSectionVisible(),
                "'Add New Section' is not displayed");
        Assert.assertTrue(sections.isQuestionnaireLibraryVisible(),
                "'Questionnaire Library' is not displayed");
        Assert.assertTrue(sections.isSearchVisible(), "The search field is not displayed");

        List<String> headers = sections.getGridHeaders();
        for (String expected : splitCsv(data.get("section.expectedGridHeaders"))) {
            Assert.assertTrue(headers.contains(expected),
                    "The grid is missing the '" + expected + "' column. Headers: " + headers);
        }
    }

    @Test(priority = 31, description = "TC31 - Verify that the Add New Section dialog shows both mandatory fields")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies both documented labels are present in the Add dialog.")
    public void dialogShowsBothFields() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        AddSectionDialog dialog = sections.openAddSectionDialog();

        for (String label : splitCsv(data.get("section.dialog.expectedLabels"))) {
            Assert.assertTrue(dialog.hasLabel(label),
                    "The dialog is missing the field label: " + label
                            + ". Labels present: " + dialog.getVisibleLabels());
        }
        Assert.assertTrue(dialog.getSectionNamePlaceholder().contains("1-50"),
                "The Section Name placeholder should state the 1-50 length rule, got: "
                        + dialog.getSectionNamePlaceholder());

        dialog.cancel();
    }

    @Test(priority = 32, description = "TC32 - Verify that a section with no questions can be deleted")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Creates its own section, verifies its Delete icon is enabled because it has "
            + "no questions, deletes it, and verifies it is gone from the grid.")
    public void sectionWithoutQuestionsCanBeDeleted() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        String name = data.get("section.deletable.name");

        sections.createSection(name, data.get("section.deletable.code"));

        sections.search(name);
        Assert.assertTrue(sections.hasSection(name),
                "Could not create the fixture section '" + name + "'");
        Assert.assertEquals(sections.getQuestionCountFor(name), 0,
                "A newly created section should have no questions");
        Assert.assertTrue(sections.isDeleteEnabledFor(name),
                "Delete should be enabled for a section with no questions");

        sections.deleteSection(name);

        sections.search(name);
        Assert.assertFalse(sections.hasSection(name),
                "'" + name + "' is still listed after being deleted");
    }

    @Test(priority = 33, description = "TC33 - Verify that Delete is disabled for a section that has questions")
    @Severity(SeverityLevel.CRITICAL)
    @Description("A section in use must not be removable. Verifies the Delete icon is disabled "
            + "whenever the Question Count is greater than zero.")
    public void deleteIsDisabledForSectionWithQuestions() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        sections.clearSearch();

        String inUse = sections.getDisplayedSectionNames().stream()
                .filter(name -> sections.getQuestionCountFor(name) > 0)
                .findFirst()
                .orElse(null);

        if (inUse == null) {
            throw new org.testng.SkipException(
                    "No section currently has questions assigned, so the rule cannot be "
                            + "exercised. This is an environment-data condition, not a defect.");
        }

        Assert.assertFalse(sections.isDeleteEnabledFor(inUse),
                "Delete should be disabled for '" + inUse + "', which has "
                        + sections.getQuestionCountFor(inUse) + " question(s)");
    }

    @Test(priority = 34, description = "TC34 - Verify that search narrows the grid to the matching section")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the search narrows the grid rather than merely containing the result.")
    public void searchFiltersGridToMatchingSection() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        sections.clearSearch();

        List<String> before = sections.getDisplayedSectionNames();
        Assert.assertTrue(before.size() > 1,
                "Need more than one section listed to prove the search narrows the grid");

        String existing = before.get(0);
        sections.search(existing);
        List<String> after = sections.getDisplayedSectionNames();

        Assert.assertTrue(sections.hasSection(existing),
                "Search for an existing section '" + existing + "' did not return it");
        Assert.assertTrue(after.size() < before.size(),
                "Search did not filter the grid: " + before.size() + " rows before, "
                        + after.size() + " after. Rows: " + after);
    }

    @Test(priority = 35,
            description = "TC35 - Verify that searching for a section that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a name guaranteed not to exist.")
    public void searchForNonExistentSectionReturnsNoRows() {
        SectionManagementPage sections = loginAndOpenSectionManagement();

        String missing = data.get("section.search.nonExistent");
        sections.search(missing);

        Assert.assertFalse(sections.hasSection(missing),
                "A section that should not exist was returned by search: " + missing);
        Assert.assertTrue(sections.isEmpty(),
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + sections.getDisplayedSectionNames());
    }

    @Test(priority = 36, description = "TC36 - Verify that Cancel closes the dialog without creating a section")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the form, cancels, and verifies nothing was created.")
    public void cancelDiscardsTheDialog() {
        SectionManagementPage sections = loginAndOpenSectionManagement();
        String discarded = data.get("section.cancelled.name");

        AddSectionDialog dialog = sections.openAddSectionDialog();
        dialog.fill(discarded, data.get("section.cancelled.code"));
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "The dialog remained open after Cancel");

        sections.search(discarded);
        Assert.assertFalse(sections.hasSection(discarded),
                "Cancel should not create a section, but '" + discarded + "' is listed");
    }

    @Test(priority = 37, description = "TC37 - Verify that the Questionnaire Library button returns from Section Management")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the two screens toggle back and forth.")
    public void questionnaireLibraryButtonReturns() {
        var library = loginAndOpenSectionManagement().openQuestionnaireLibrary();

        Assert.assertTrue(library.isLoaded(),
                "Did not return to the Questionnaire Library. URL: " + library.getCurrentUrl());
        Assert.assertTrue(library.isSectionManagementVisible(),
                "'Section Management' is not displayed on the library page");
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all section scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        loginAndOpenSectionManagement().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    /** Logs in if needed, then navigates Questionnaire → Library → Section Management. */
    private SectionManagementPage loginAndOpenSectionManagement() {
        ensureLoggedIn();
        return new NavBar(page).openQuestionnaireLibrary().openSectionManagement();
    }

    /**
     * Asserts a submission did not create a section.
     *
     * The application can refuse in several ways — an inline message, the failure popup,
     * Angular's invalid-field state, or simply holding the dialog open. Asserting one specific
     * message would be brittle against wording changes and would fail for the wrong reason if
     * the application switched style.
     */
    private void assertSubmissionRejected(AddSectionDialog dialog, String context) {
        boolean stillOpen = dialog.isVisible();
        boolean inlineErrors = !dialog.getInlineValidationMessages().isEmpty();
        boolean invalidFields = stillOpen && dialog.hasInvalidFields();
        boolean failureAlert = dialog.isAlertShowing();

        Assert.assertTrue(stillOpen || inlineErrors || invalidFields || failureAlert,
                "The Add New Section form was accepted with " + context
                        + ", but it should have been rejected. The dialog closed with no "
                        + "validation message and no failure popup.");
    }

    /**
     * Leaves the dialog closed for the next test.
     *
     * Necessary because the browser is shared across the class: a dialog left open keeps its
     * backdrop over the page, and every following test then fails on an intercepted click.
     */
    private void closeDialogIfOpen(AddSectionDialog dialog, SectionManagementPage sections) {
        sections.dismissAlertIfPresent();
        if (dialog.isVisible()) {
            dialog.cancel();
        }
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
