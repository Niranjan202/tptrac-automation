package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.QuestionnaireLibraryPage;
import com.framework.pages.auditor.components.AddQuestionDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Auditor → Questionnaire → Questionnaire Library → Add Question.
 *
 * RUNS AFTER SectionManagement, which creates the "Quality Inspection" section these
 * questions are filed under. That ordering is enforced by the class order in testng.xml, and
 * TC01 verifies the section is actually there — if it is not, the class fails with a clear
 * message rather than filing questions under some other section.
 *
 * ONE AT A TIME: the five questions are created by a single data-driven method, so each is
 * entered, saved and verified on its own pass before the next begins — never all five at
 * once. Adding a sixth question is one row of data, not another test method.
 *
 * REPEATABILITY: the questions and their link rows are deleted before the next run (cleanup
 * orders 90-102), ahead of the sections they belong to at 103-106.
 */
@Story("Auditor - Questionnaire - Add Question")
public class QuestionLibrary extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/questions.properties");

    private static final String SECTION = data.get("question.section");
    private static final int EXPECTED_COUNT = data.getInt("question.expectedCount");

    /** The five questions, in the order the brief lists them. */
    private static final List<String> QUESTIONS = loadQuestions();

    private static List<String> loadQuestions() {
        List<String> questions = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            questions.add(data.get("question." + i));
        }
        return questions;
    }

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the Quality Inspection section exists and is offered by the Add Question dialog")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Verifies the section created by SectionManagement is present and offered by "
            + "the Add Question dialog. Everything below files questions under it, so this is "
            + "checked first rather than discovered as a confusing failure later.")
    public void theTargetSectionExists() {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();

        Assert.assertTrue(library.isLoaded(),
                "The Questionnaire Library did not load. URL: " + library.getCurrentUrl());

        AddQuestionDialog dialog = library.openAddQuestionDialog();
        Assert.assertEquals(dialog.getTitle(), data.get("question.dialog.title"),
                "The Add Question dialog did not open");

        List<String> sections = dialog.getSectionOptions();
        Assert.assertTrue(sections.stream().anyMatch(s -> s.equalsIgnoreCase(SECTION)),
                "The section '" + SECTION + "' is not offered by the Section dropdown, so the "
                        + "questions cannot be filed under it. SectionManagement must run first "
                        + "and succeed. Sections offered: " + sections);

        dialog.cancel();
    }

    /**
     * One case per question, so each is created and verified on its own pass.
     *
     * @return { question number, question text }
     */
    @DataProvider(name = "questions")
    public Object[][] questions() {
        Object[][] cases = new Object[QUESTIONS.size()][2];
        for (int i = 0; i < QUESTIONS.size(); i++) {
            cases[i] = new Object[]{i + 1, QUESTIONS.get(i)};
        }
        return cases;
    }

    @Test(priority = 2, dependsOnMethods = "theTargetSectionExists", dataProvider = "questions",
            description = "TC02 - Verify that each question is created one at a time and saved under the correct section")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Enters ONE question, saves it, confirms the success popup, then searches for "
            + "it and verifies it is listed under the correct section. Repeated per question — "
            + "never all five at once.")
    public void createQuestionAndVerifyItSaved(int number, String question) {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();

        AddQuestionDialog dialog = library.openAddQuestionDialog();
        dialog.selectSection(SECTION);
        Assert.assertTrue(dialog.getSelectedSection().contains(SECTION),
                "The Section dropdown did not take '" + SECTION + "'. It shows: "
                        + dialog.getSelectedSection());

        dialog.enterQuestion(question);
        dialog.submit();

        String message = library.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "Question " + number + " produced no popup, so the application gave no "
                        + "confirmation either way");
        System.out.println("Question " + number + " save result: " + message);

        library.dismissAlertIfPresent();
        library.waitUntilLoaded();

        // Verify THIS question saved before the next one is entered.
        library.search(question);
        Assert.assertTrue(library.hasQuestion(question),
                "Question " + number + " was not saved — it is not listed after searching for "
                        + "it. Questions returned: " + library.getDisplayedQuestions());
        Assert.assertEquals(library.getSectionFor(question), SECTION,
                "Question " + number + " was saved under the wrong section");
    }

    @Test(priority = 3, dependsOnMethods = "createQuestionAndVerifyItSaved",
            description = "TC03 - Verify that all five questions are listed under the section and the question count reflects them")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Verifies every one of the five questions is present and mapped to "
            + "'Quality Inspection', and that the section's question count reflects them.")
    public void allQuestionsAreMappedToTheSection() {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();

        for (int i = 0; i < QUESTIONS.size(); i++) {
            String question = QUESTIONS.get(i);
            library.search(question);

            Assert.assertTrue(library.hasQuestion(question),
                    "Question " + (i + 1) + " is missing from the library: " + question);
            Assert.assertEquals(library.getSectionFor(question), SECTION,
                    "Question " + (i + 1) + " is mapped to the wrong section");
        }

        // Two independent tallies. The grid, filtered by section, proves exactly the five
        // landed under it and nothing stray did...
        library.search(SECTION);
        long inSection = library.countQuestionsInSection(SECTION);
        Assert.assertEquals(inSection, EXPECTED_COUNT,
                "The '" + SECTION + "' section should hold " + EXPECTED_COUNT
                        + " questions but the grid lists " + inSection + ": "
                        + library.getDisplayedQuestions());

        // ...and the left-hand panel is the application's own count, computed server-side, so
        // agreeing with it rules out the grid merely echoing the search term.
        library.clearSearch();
        int panelCount = library.getSectionQuestionCount(SECTION);
        Assert.assertEquals(panelCount, EXPECTED_COUNT,
                "The Questionnaire Sections panel reports " + panelCount + " question(s) against '"
                        + SECTION + "' but " + EXPECTED_COUNT + " were created. Panel row: "
                        + library.getSectionPanelRowText(SECTION));
    }

    // =====================================================================
    // Validation scenarios
    // =====================================================================

    @DataProvider(name = "missingMandatoryFields")
    public Object[][] missingMandatoryFields() {
        return new Object[][]{
                {"Section", null, QUESTIONS.get(0)},
                {"Question", SECTION, null},
                {"both fields", null, null},
        };
    }

    @Test(priority = 10, dataProvider = "missingMandatoryFields",
            description = "TC10 - Verify that both mandatory fields are enforced when left empty")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Saves with exactly one mandatory field left empty and verifies the form is "
            + "refused. Section and Question are the only mandatory fields on this dialog.")
    public void mandatoryFieldIsEnforced(String missingField, String section, String question) {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();
        AddQuestionDialog dialog = library.openAddQuestionDialog();

        dialog.fill(section, question);
        dialog.submit();

        assertSubmissionRejected(dialog, "'" + missingField + "' left empty");
        closeDialogIfOpen(dialog, library);
    }

    @Test(priority = 11, description = "TC11 - Verify that the Add Question dialog shows all of its fields")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies every documented label is present, mandatory and optional alike.")
    public void dialogShowsAllFields() {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();
        AddQuestionDialog dialog = library.openAddQuestionDialog();

        for (String label : splitCsv(data.get("question.dialog.expectedLabels"))) {
            Assert.assertTrue(dialog.hasLabel(label),
                    "The dialog is missing the field label: " + label
                            + ". Labels present: " + dialog.getVisibleLabels());
        }
        dialog.cancel();
    }

    @Test(priority = 12, description = "TC12 - Verify that Cancel closes the dialog without saving the question")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the form, cancels, and verifies nothing was saved.")
    public void cancelDoesNotSaveTheQuestion() {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();
        String discarded = data.get("question.cancelled");

        AddQuestionDialog dialog = library.openAddQuestionDialog();
        dialog.fill(SECTION, discarded);
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "The dialog remained open after Cancel");

        library.search(discarded);
        Assert.assertFalse(library.hasQuestion(discarded),
                "Cancel should not save a question, but it is listed in the library");
    }

    @Test(priority = 13,
            description = "TC13 - Verify that searching for a question that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for text guaranteed not to exist.")
    public void searchForNonExistentQuestionReturnsNoRows() {
        QuestionnaireLibraryPage library = loginAndOpenLibrary();

        String missing = data.get("question.search.nonExistent");
        library.search(missing);

        Assert.assertFalse(library.hasQuestion(missing),
                "A question that should not exist was returned by search");
        Assert.assertEquals(library.getQuestionRowCount(), 0,
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + library.getDisplayedQuestions());
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all question scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        loginAndOpenLibrary().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    /** Logs in if needed, then opens Questionnaire → Questionnaire Library. */
    private QuestionnaireLibraryPage loginAndOpenLibrary() {
        ensureLoggedIn();
        return new NavBar(page).openQuestionnaireLibrary();
    }

    /**
     * Asserts a submission did not save a question.
     *
     * The application can refuse in several ways — an inline message, the failure popup,
     * Angular's invalid-field state, or simply holding the dialog open. Asserting one specific
     * message would be brittle against wording changes.
     */
    private void assertSubmissionRejected(AddQuestionDialog dialog, String context) {
        boolean stillOpen = dialog.isVisible();
        boolean inlineErrors = !dialog.getInlineValidationMessages().isEmpty();
        boolean invalidFields = stillOpen && dialog.hasInvalidFields();
        boolean failureAlert = dialog.isAlertShowing();

        Assert.assertTrue(stillOpen || inlineErrors || invalidFields || failureAlert,
                "The Add Question form was accepted with " + context
                        + ", but it should have been rejected. The dialog closed with no "
                        + "validation message and no failure popup.");
    }

    /**
     * Leaves the dialog closed for the next test.
     *
     * Necessary because the browser is shared across the class: a dialog left open keeps its
     * backdrop over the page, and every following test then fails on an intercepted click.
     */
    private void closeDialogIfOpen(AddQuestionDialog dialog, QuestionnaireLibraryPage library) {
        library.dismissAlertIfPresent();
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
