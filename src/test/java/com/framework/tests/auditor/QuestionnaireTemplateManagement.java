package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.QuestionnaireLibraryPage;
import com.framework.pages.auditor.QuestionnaireTemplatePage;
import com.framework.pages.auditor.components.AddToTemplateDialog;
import com.framework.pages.auditor.components.CloneTemplateDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.PublishTemplateDialog;
import com.framework.pages.auditor.components.ViewTemplateDialog;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Auditor → Questionnaire → Questionnaire Library → Add to Questionnaire Template,
 * and the Questionnaire Templates screen it feeds: View, Clone and Publish.
 *
 * RUNS AFTER QuestionLibrary, which creates the five "Quality Inspection" questions this flow
 * templates. That ordering is enforced by the class order in testng.xml, and TC01 verifies the
 * questions are actually there — if they are not, the class fails with a clear message rather
 * than templating unrelated questions.
 *
 * SELECTION IS BY SEARCH: the section is searched first, so ticking the header checkbox selects
 * exactly that section's questions and nothing else. That is what keeps other sections out of
 * the template, and TC02 asserts it rather than assuming it.
 *
 * EVERY TEMPLATE IS ADDRESSED BY NAME. No test acts on "the first row" — the grid is sorted by
 * the application, and a positional lookup would silently act on somebody else's template.
 *
 * ORDERING WITHIN THE CLASS: the publish scenarios that must NOT change anything (cancel, no
 * model selected, the Vendor radio) run against the CLONE, because by then the original has
 * deliberately been published and cannot be published twice.
 *
 * REPEATABILITY: both templates and their link rows are deleted before the next run (cleanup
 * orders 80-89), ahead of the questions they contain.
 */
@Story("Auditor - Questionnaire - Questionnaire Template")
public class QuestionnaireTemplateManagement extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader questionData =
            PropertyDataReader.of("test-data/questions.properties");

    private static final String SECTION = questionData.get("question.section");
    private static final int EXPECTED_QUESTIONS = questionData.getInt("question.expectedCount");

    private static final String TEMPLATE = data.get("template.name");
    private static final String CLONE = data.get("template.clone.name");
    private static final String DEPLOYMENT_MODEL = data.get("template.publish.deploymentModel");

    /** The five questions, read from the Add Question module's data so there is one source. */
    private static final List<String> QUESTIONS = loadQuestions();

    private static List<String> loadQuestions() {
        List<String> questions = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            questions.add(questionData.get("question." + i));
        }
        return questions;
    }

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the five Quality Inspection questions exist before templating")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Verifies the questions created by QuestionLibrary are present before anything "
            + "is templated. Checked first rather than discovered as a confusing failure later.")
    public void theQuestionsToTemplateExist() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);

        for (int i = 0; i < QUESTIONS.size(); i++) {
            Assert.assertTrue(library.hasQuestion(QUESTIONS.get(i)),
                    "Question " + (i + 1) + " is missing from the library, so there is nothing "
                            + "to template. QuestionLibrary must run first and succeed. "
                            + "Questions found: " + library.getDisplayedQuestions());
        }
    }

    @Test(priority = 2, dependsOnMethods = "theQuestionsToTemplateExist",
            description = "TC02 - Verify that searching the section selects only that sections questions")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Searches by section name and ticks the header checkbox, then verifies exactly "
            + "five rows are shown, all belong to Quality Inspection, and all are selected — "
            + "the guarantee that no other section's question can reach the template.")
    public void searchingTheSectionSelectsOnlyItsQuestions() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);

        Assert.assertEquals(library.getQuestionRowCount(), EXPECTED_QUESTIONS,
                "Searching '" + SECTION + "' should return exactly " + EXPECTED_QUESTIONS
                        + " questions but returned: " + library.getDisplayedQuestions());

        for (String section : library.getDisplayedSections()) {
            Assert.assertEquals(section, SECTION,
                    "A question from another section is in the search results, and selecting "
                            + "all rows would put it in the template");
        }

        library.selectAllDisplayedQuestions();
        Assert.assertEquals(library.getSelectedRowCount(), EXPECTED_QUESTIONS,
                "Ticking the header checkbox should select all " + EXPECTED_QUESTIONS
                        + " rows but selected " + library.getSelectedRowCount());

        for (int i = 0; i < QUESTIONS.size(); i++) {
            Assert.assertTrue(library.isQuestionSelected(QUESTIONS.get(i)),
                    "Question " + (i + 1) + " was not selected by the header checkbox");
        }
    }

    @Test(priority = 3, dependsOnMethods = "searchingTheSectionSelectsOnlyItsQuestions",
            description = "TC03 - Verify that a new template is created from the five selected questions")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Selects the five questions, opens Add to Questionnaire Template, chooses New "
            + "Template, names it and saves. Verifies the New Template mode actually swaps the "
            + "name field in before typing, then confirms the success popup.")
    public void createTemplateFromSelectedQuestions() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        AddToTemplateDialog dialog = library.openAddToTemplateDialog();
        Assert.assertEquals(dialog.getTitle(), data.get("template.dialog.add.title"),
                "The Add to Questionnaire Template dialog did not open");

        dialog.chooseNewTemplate();
        Assert.assertTrue(dialog.isNewTemplateSelected(),
                "The New Template radio did not take the selection");
        Assert.assertTrue(dialog.isNameFieldShown(),
                "Choosing New Template should reveal the Questionnaire Template Name field");

        dialog.enterName(TEMPLATE);
        dialog.submit();

        // The popup is READ AND REPORTED, not asserted on. It is a transient toast: in a full
        // suite run it can come and go inside the pause between the click and the first poll,
        // and a run where the template was created perfectly then failed here — skipping all 24
        // dependent tests — while the template sat in the database exactly as intended.
        // What matters is the OUTCOME, so that is what this asserts.
        String message = library.readAlertTextIfPresent();
        System.out.println("Template creation result: "
                + (message.isEmpty() ? "(no popup observed)" : message));
        library.dismissAlertIfPresent();

        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);
        Assert.assertTrue(templates.hasTemplate(TEMPLATE),
                "The template '" + TEMPLATE + "' was not created. The popup said: "
                        + (message.isEmpty() ? "(nothing)" : message)
                        + ". Templates listed: " + templates.getDisplayedTemplateNames());
    }

    @Test(priority = 4, dependsOnMethods = "createTemplateFromSelectedQuestions",
            description = "TC04 - Verify that the library shows the five questions linked to the new template")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Re-reads the library grid and verifies every one of the five questions has "
            + "moved from 'Unlinked' to the new template's name.")
    public void questionsShowTheNewTemplateAsLinked() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);

        for (int i = 0; i < QUESTIONS.size(); i++) {
            String linked = library.getLinkedTemplateFor(QUESTIONS.get(i));
            Assert.assertNotNull(linked, "Question " + (i + 1) + " vanished from the library");
            Assert.assertTrue(linked.contains(TEMPLATE),
                    "Question " + (i + 1) + " should be linked to '" + TEMPLATE
                            + "' but its Linked Template column reads '" + linked + "'");
        }
    }

    @Test(priority = 5, dependsOnMethods = "createTemplateFromSelectedQuestions",
            description = "TC05 - Verify that a newly created template is listed as Not Published")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Finds the template BY NAME on the Questionnaire Templates screen and verifies "
            + "its initial state: exactly one row, Not Published, published to nothing.")
    public void templateIsListedAsNotPublished() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        Assert.assertTrue(templates.hasTemplate(TEMPLATE),
                "The template '" + TEMPLATE + "' was not created — it is not listed. "
                        + "Templates found: " + templates.getDisplayedTemplateNames());
        Assert.assertEquals(templates.countTemplatesNamed(TEMPLATE), 1,
                "Exactly one template should carry this name");
        Assert.assertEquals(templates.getStatus(TEMPLATE),
                data.get("template.status.notPublished"),
                "A newly created template should not be published yet");
        Assert.assertFalse(templates.getPublishedTo(TEMPLATE).contains(DEPLOYMENT_MODEL),
                "A newly created template should not be published to anything");
    }

    @Test(priority = 6, dependsOnMethods = "templateIsListedAsNotPublished",
            description = "TC06 - Verify that View shows all five questions of the template and nothing else")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens View on the template and verifies the exact expected contents: one "
            + "section, named Quality Inspection, holding exactly the five questions and no "
            + "unintended extras.")
    public void viewShowsExactlyTheFiveQuestions() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        ViewTemplateDialog view = templates.openView(TEMPLATE);
        Assert.assertTrue(view.getTitle().contains(data.get("template.dialog.view.title")),
                "The View dialog did not open. Heading read: " + view.getTitle());

        assertTemplateContents(view, TEMPLATE);
        view.close();
    }

    @Test(priority = 7, dependsOnMethods = "viewShowsExactlyTheFiveQuestions",
            description = "TC07 - Verify that a template can be cloned under a different name")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Clones the original template with a unique name and confirms the success "
            + "popup and that both templates now exist independently.")
    public void cloneTemplateWithADifferentName() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        CloneTemplateDialog clone = templates.openClone(TEMPLATE);
        Assert.assertEquals(clone.getTitle(), data.get("template.dialog.clone.title"),
                "The Clone Template dialog did not open");

        clone.cloneAs(CLONE);

        String message = templates.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "Cloning produced no popup, so the application gave no confirmation either way");
        System.out.println("Clone result: " + message);
        templates.dismissAlertIfPresent();

        templates.search(CLONE);
        Assert.assertTrue(templates.hasTemplate(CLONE),
                "The clone '" + CLONE + "' is not listed. Templates found: "
                        + templates.getDisplayedTemplateNames());
    }

    @Test(priority = 8, dependsOnMethods = "cloneTemplateWithADifferentName",
            description = "TC08 - Verify that the cloned template carries the same five questions")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Opens View on the clone and applies the same exact-contents check used on the "
            + "original: one section, five questions, no extras.")
    public void cloneCarriesTheSameQuestions() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(CLONE);

        ViewTemplateDialog view = templates.openView(CLONE);
        assertTemplateContents(view, CLONE);
        view.close();
    }

    @Test(priority = 9, dependsOnMethods = "cloneCarriesTheSameQuestions",
            description = "TC09 - Verify that cloning leaves the original template untouched")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies the original still exists exactly once, is still Not Published, and "
            + "still holds its five questions — the clone is a copy, not a move.")
    public void cloningDidNotAffectTheOriginal() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        Assert.assertEquals(templates.countTemplatesNamed(TEMPLATE), 1,
                "The original template should still exist exactly once after cloning");
        Assert.assertEquals(templates.getStatus(TEMPLATE),
                data.get("template.status.notPublished"),
                "Cloning must not change the original's publish status");

        ViewTemplateDialog view = templates.openView(TEMPLATE);
        assertTemplateContents(view, TEMPLATE);
        view.close();
    }

    @Test(priority = 10, dependsOnMethods = "cloningDidNotAffectTheOriginal",
            description = "TC10 - Verify that the Publish dialog shows all of its documented fields")
    @Severity(SeverityLevel.NORMAL)
    @Description("Opens Publish on the ORIGINAL and validates the screen against the "
            + "specification before committing: it names the right template, offers the "
            + "Deployment model and Vendor targets, and defaults to a Deployment model field.")
    public void publishDialogShowsTheDocumentedFields() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        PublishTemplateDialog publish = templates.openPublish(TEMPLATE);

        Assert.assertTrue(publish.isForTemplate(TEMPLATE),
                "The Publish dialog should name the template being published, but its heading "
                        + "reads: " + publish.getTitle());
        Assert.assertTrue(publish.hasLabel(PublishTemplateDialog.LABEL_DEPLOYMENT_MODEL),
                "The Publish dialog is missing the Deployment model option. Labels present: "
                        + publish.getVisibleLabels());
        Assert.assertTrue(publish.hasLabel(PublishTemplateDialog.LABEL_VENDOR),
                "The Publish dialog is missing the Vendor option. Labels present: "
                        + publish.getVisibleLabels());

        publish.chooseDeploymentModel();
        Assert.assertTrue(publish.isDeploymentModelFieldShown(),
                "Choosing Deployment model should reveal the Deployment model dropdown");
        Assert.assertTrue(publish.getDeploymentModelOptions().stream()
                        .anyMatch(m -> m.equalsIgnoreCase(DEPLOYMENT_MODEL)),
                "The deployment model '" + DEPLOYMENT_MODEL + "' is not offered, so the publish "
                        + "step cannot target it. Models offered: "
                        + publish.getDeploymentModelOptions());

        publish.cancel();
    }

    @Test(priority = 11, dependsOnMethods = "publishDialogShowsTheDocumentedFields",
            description = "TC11 - Verify that cancelling Publish leaves the template status unchanged")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Opens Publish, selects a deployment model, then cancels — and verifies the "
            + "template is still Not Published. Run before the real publish, while the original "
            + "is still unpublished.")
    public void cancellingPublishLeavesTheStatusUnchanged() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        PublishTemplateDialog publish = templates.openPublish(TEMPLATE);
        publish.chooseDeploymentModel();
        publish.selectDeploymentModel(DEPLOYMENT_MODEL);
        publish.cancel();

        templates.search(TEMPLATE);
        Assert.assertEquals(templates.getStatus(TEMPLATE),
                data.get("template.status.notPublished"),
                "Cancelling the Publish dialog must not publish the template");
    }

    @Test(priority = 12, dependsOnMethods = "cancellingPublishLeavesTheStatusUnchanged",
            description = "TC12 - Verify that the original template can be published to a deployment model")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Publishes the ORIGINAL template to a deployment model and confirms the "
            + "success popup. This is deliberately one-way: the application offers no Unpublish, "
            + "so the row is removed by database cleanup rather than through the UI.")
    public void publishTheOriginalTemplate() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        PublishTemplateDialog publish = templates.openPublish(TEMPLATE);
        publish.chooseDeploymentModel();
        publish.selectDeploymentModel(DEPLOYMENT_MODEL);

        List<String> selected = publish.getSelectedDeploymentModels();
        if (selected.stream().noneMatch(m -> m.equalsIgnoreCase(DEPLOYMENT_MODEL))) {
            Assert.fail("The deployment model '" + DEPLOYMENT_MODEL + "' did not stay selected "
                    + "before publishing. Selected: " + selected);
        }

        publish.submit();

        String message = templates.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "Publishing produced no popup, so the application gave no confirmation either way");
        System.out.println("Publish result: " + message);
        templates.dismissAlertIfPresent();
    }

    @Test(priority = 13, dependsOnMethods = "publishTheOriginalTemplate",
            description = "TC13 - Verify that the published template shows as Published against the chosen deployment model")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Verifies the status changed to Published and the Published to column names "
            + "the deployment model that was chosen.")
    public void originalTemplateIsPublished() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        Assert.assertEquals(templates.getStatus(TEMPLATE),
                data.get("template.status.published"),
                "The template should be Published after publishing it");
        Assert.assertTrue(templates.getPublishedTo(TEMPLATE).contains(DEPLOYMENT_MODEL),
                "The Published to column should name '" + DEPLOYMENT_MODEL + "' but reads: "
                        + templates.getPublishedTo(TEMPLATE));
    }

    @Test(priority = 14, dependsOnMethods = "originalTemplateIsPublished",
            description = "TC14 - Verify that the Published status survives a page reload")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Reloads the page and re-reads the row, proving the status was persisted "
            + "server-side rather than only reflected in the client.")
    public void publishedStatusSurvivesAReload() {
        QuestionnaireTemplatePage templates = openTemplates();
        page.reload();
        templates.waitUntilLoaded();
        templates.search(TEMPLATE);

        Assert.assertEquals(templates.getStatus(TEMPLATE),
                data.get("template.status.published"),
                "The Published status did not survive a page reload, so it was not persisted");
    }

    @Test(priority = 15, dependsOnMethods = "originalTemplateIsPublished",
            description = "TC15 - Verify that publishing does not modify the templates questions")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Re-opens View on the published template and applies the same exact-contents "
            + "check: publishing must not add, drop or alter a question.")
    public void publishingDidNotModifyTheQuestions() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        ViewTemplateDialog view = templates.openView(TEMPLATE);
        assertTemplateContents(view, TEMPLATE);
        view.close();
    }

    @Test(priority = 16, dependsOnMethods = "originalTemplateIsPublished",
            description = "TC16 - Verify that the clone was not published along with the original")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies publishing the original left the clone Not Published and still "
            + "holding its own five questions.")
    public void cloneWasNotPublishedWithTheOriginal() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(CLONE);

        Assert.assertEquals(templates.getStatus(CLONE),
                data.get("template.status.notPublished"),
                "Publishing the original must not publish the clone");
        Assert.assertFalse(templates.getPublishedTo(CLONE).contains(DEPLOYMENT_MODEL),
                "The clone should not be published to anything, but reads: "
                        + templates.getPublishedTo(CLONE));
    }

    @Test(priority = 17, dependsOnMethods = "originalTemplateIsPublished",
            description = "TC17 - Verify that an already published template cannot be published again")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the application withdraws the Publish control once a template is "
            + "published, so it cannot be published twice.")
    public void publishedTemplateCannotBePublishedAgain() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        Assert.assertFalse(templates.isPublishOffered(TEMPLATE),
                "A published template should no longer offer a Publish control, but it does");
    }

    // =====================================================================
    // Negative and validation scenarios
    // =====================================================================

    @Test(priority = 20, description = "TC20 - Verify that Add to Template is refused when no questions are selected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clears the selection and clicks Add to Questionnaire Template. The "
            + "application refuses at the BUTTON — with nothing selected the dialog never "
            + "opens at all — so this asserts the dialog stays shut rather than looking for a "
            + "validation message inside it.")
    public void addToTemplateWithNoQuestionsSelected() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.deselectAllDisplayedQuestions();

        Assert.assertEquals(library.getSelectedRowCount(), 0,
                "The selection was not cleared, so this case would not test what it claims");

        boolean opened = library.tryOpenAddToTemplateDialog();
        if (opened) {
            // The application changed: it now lets the dialog open. Saving must still be
            // refused, so check that instead of failing on the dialog alone.
            AddToTemplateDialog dialog = new AddToTemplateDialog(page);
            dialog.chooseNewTemplate();
            dialog.enterName(TEMPLATE + " EMPTY");
            dialog.submit();

            assertRejected(dialog.isVisible(), dialog.getInlineValidationMessages(),
                    dialog.hasInvalidFields(), dialog.isAlertShowing(),
                    "no questions selected");
            closeAddDialog(library, dialog);

            QuestionnaireTemplatePage templates = openTemplates();
            templates.search(TEMPLATE + " EMPTY");
            Assert.assertFalse(templates.hasTemplate(TEMPLATE + " EMPTY"),
                    "A template was created with no questions in it");
        }
    }

    @DataProvider(name = "invalidTemplateNames")
    public Object[][] invalidTemplateNames() {
        return new Object[][]{
                // Literal "", not a property: a properties file cannot carry an empty value —
                // the reader cannot tell it apart from a missing key.
                {"an empty name", ""},
                {"a name of spaces only", "   "},
                {"a duplicate name", TEMPLATE},
                {"invalid characters", data.get("template.invalid.name")},
        };
    }

    @Test(priority = 21, dataProvider = "invalidTemplateNames",
            dependsOnMethods = "createTemplateFromSelectedQuestions",
            description = "TC21 - Verify that invalid template names are refused")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Selects the questions properly and varies only the name, so any refusal is "
            + "attributable to the name alone. The duplicate case depends on the original "
            + "having been created first.")
    public void invalidTemplateNameIsRefused(String description, String name) {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        AddToTemplateDialog dialog = library.openAddToTemplateDialog();
        dialog.chooseNewTemplate();
        if (name != null && !name.isEmpty()) {
            dialog.enterName(name);
        }
        dialog.submit();

        assertRejected(dialog.isVisible(), dialog.getInlineValidationMessages(),
                dialog.hasInvalidFields(), dialog.isAlertShowing(), description);
        closeAddDialog(library, dialog);
    }

    @Test(priority = 22, dependsOnMethods = "createTemplateFromSelectedQuestions",
            description = "TC22 - Verify that a duplicate template name does not create a second template")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Confirms the outcome of the duplicate-name attempt: exactly one template "
            + "still carries the name. Separate from the rejection check because a rejected "
            + "dialog and an unchanged database are two different guarantees.")
    public void duplicateNameDidNotCreateASecondTemplate() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        Assert.assertEquals(templates.countTemplatesNamed(TEMPLATE), 1,
                "A duplicate template name was accepted — " + TEMPLATE + " now appears "
                        + templates.countTemplatesNamed(TEMPLATE) + " times");
    }

    @Test(priority = 23, description = "TC23 - Verify that the template name field enforces its 50-character limit")
    @Severity(SeverityLevel.NORMAL)
    @Description("Types a name longer than the limit and verifies the field truncates it rather "
            + "than accepting it. The application enforces this with maxlength, so the check is "
            + "on the resulting value, not on an error message.")
    public void templateNameIsLimitedToFiftyCharacters() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        AddToTemplateDialog dialog = library.openAddToTemplateDialog();
        dialog.chooseNewTemplate();

        int limit = data.getInt("template.name.maxLength");
        Assert.assertEquals(dialog.getNameMaxLength(), limit,
                "The name field should declare a maxlength of " + limit);
        Assert.assertEquals(dialog.getNamePlaceholder(), data.get("template.name.placeholder"),
                "The name field's hint text changed");

        String tooLong = data.get("template.tooLong.name");
        dialog.enterName(tooLong);
        Assert.assertEquals(dialog.getNameValue().length(), limit,
                "A name longer than " + limit + " characters should be truncated to the limit");

        dialog.cancel();
    }

    @Test(priority = 24, description = "TC24 - Verify that the Existing Not Published Template mode offers its own dropdown")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the two radios are mutually exclusive and that each swaps in its own "
            + "field: the existing-template dropdown, or the new-name input.")
    public void existingTemplateModeOffersItsOwnDropdown() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        AddToTemplateDialog dialog = library.openAddToTemplateDialog();

        dialog.chooseExistingTemplate();
        Assert.assertTrue(dialog.isExistingTemplateDropdownShown(),
                "Choosing Existing Not Published Template should reveal its dropdown");
        Assert.assertFalse(dialog.isNameFieldShown(),
                "The new-name field should not be shown in existing-template mode");

        dialog.chooseNewTemplate();
        Assert.assertTrue(dialog.isNameFieldShown(),
                "Choosing New Template should reveal the name field");
        Assert.assertFalse(dialog.isExistingTemplateDropdownShown(),
                "The existing-template dropdown should not be shown in new-template mode");
        Assert.assertFalse(dialog.isExistingTemplateSelected(),
                "The two radios must be mutually exclusive");

        dialog.cancel();
    }

    @Test(priority = 25, description = "TC25 - Verify that cancelling Add to Template saves nothing")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the dialog fully, cancels, and verifies no template was created.")
    public void cancellingAddToTemplateSavesNothing() {
        String discarded = TEMPLATE + " CANCELLED";

        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        AddToTemplateDialog dialog = library.openAddToTemplateDialog();
        dialog.chooseNewTemplate();
        dialog.enterName(discarded);
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "The dialog remained open after Cancel");

        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(discarded);
        Assert.assertFalse(templates.hasTemplate(discarded),
                "Cancel should not create a template, but one is listed");
    }

    @Test(priority = 26, description = "TC26 - Verify that deselecting a question changes what would be added to the template")
    @Severity(SeverityLevel.NORMAL)
    @Description("Deselects one row and verifies the selection count drops, so a deselected "
            + "question genuinely leaves the set being templated. Deliberately stops short of "
            + "saving, to avoid leaving a stray template behind.")
    public void deselectedQuestionLeavesTheSelection() {
        QuestionnaireLibraryPage library = openLibrary();
        library.search(SECTION);
        library.selectAllDisplayedQuestions();

        String dropped = QUESTIONS.get(0);
        Assert.assertTrue(library.deselectQuestionRow(dropped),
                "The question to deselect is not listed: " + dropped);

        Assert.assertFalse(library.isQuestionSelected(dropped),
                "The deselected question is still selected");
        Assert.assertEquals(library.getSelectedRowCount(), EXPECTED_QUESTIONS - 1,
                "Deselecting one question should leave " + (EXPECTED_QUESTIONS - 1) + " selected");
    }

    @DataProvider(name = "invalidCloneNames")
    public Object[][] invalidCloneNames() {
        return new Object[][]{
                {"an empty name", ""},
                {"a name of spaces only", "   "},
                {"the same name as the original", TEMPLATE},
        };
    }

    @Test(priority = 27, dataProvider = "invalidCloneNames",
            dependsOnMethods = "cloneTemplateWithADifferentName",
            description = "TC27 - Verify that invalid clone names are refused")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Attempts to clone the ORIGINAL under each invalid name. A clone sharing the "
            + "original's name would make the two indistinguishable in every later lookup.")
    public void invalidCloneNameIsRefused(String description, String name) {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        CloneTemplateDialog clone = templates.openClone(TEMPLATE);
        if (!name.isEmpty()) {
            clone.enterName(name);
        }
        clone.submit();

        assertRejected(clone.isVisible(), clone.getInlineValidationMessages(),
                clone.hasInvalidFields(), clone.isAlertShowing(), description);

        templates.dismissAlertIfPresent();
        if (clone.isVisible()) {
            clone.cancel();
        }

        templates.search(TEMPLATE);
        Assert.assertEquals(templates.countTemplatesNamed(TEMPLATE), 1,
                "Cloning with " + description + " created a second template named '"
                        + TEMPLATE + "'");
    }

    @Test(priority = 28, dependsOnMethods = "cloneTemplateWithADifferentName",
            description = "TC28 - Verify that cancelling Clone saves nothing")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the clone dialog, cancels, and verifies no extra template appeared.")
    public void cancellingCloneSavesNothing() {
        String discarded = CLONE + " CANCELLED";

        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(TEMPLATE);

        CloneTemplateDialog clone = templates.openClone(TEMPLATE);
        clone.enterName(discarded);
        clone.cancel();

        templates.search(discarded);
        Assert.assertFalse(templates.hasTemplate(discarded),
                "Cancel should not create a clone, but one is listed");
    }

    @Test(priority = 29, dependsOnMethods = "cloneTemplateWithADifferentName",
            description = "TC29 - Verify that Publish is refused when no deployment model is selected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Runs against the CLONE, which is still unpublished: opens Publish, selects no "
            + "model, and verifies the mandatory field is enforced and the status is unchanged.")
    public void publishWithNoDeploymentModelIsRefused() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(CLONE);

        PublishTemplateDialog publish = templates.openPublish(CLONE);
        publish.chooseDeploymentModel();
        publish.submit();

        assertRejected(publish.isVisible(), publish.getInlineValidationMessages(),
                publish.hasInvalidFields(), publish.isAlertShowing(),
                "no deployment model selected");

        templates.dismissAlertIfPresent();
        if (publish.isVisible()) {
            publish.cancel();
        }

        templates.search(CLONE);
        Assert.assertEquals(templates.getStatus(CLONE),
                data.get("template.status.notPublished"),
                "A refused publish must leave the template unpublished");
    }

    @Test(priority = 30, dependsOnMethods = "cloneTemplateWithADifferentName",
            description = "TC30 - Verify that the Vendor radio swaps the publishing target")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the publish dialog's second mode replaces the Deployment model field "
            + "with a Vendor field, then cancels without publishing.")
    public void vendorRadioSwapsThePublishingTarget() {
        QuestionnaireTemplatePage templates = openTemplates();
        templates.search(CLONE);

        PublishTemplateDialog publish = templates.openPublish(CLONE);
        publish.chooseDeploymentModel();
        Assert.assertTrue(publish.isDeploymentModelFieldShown(),
                "Deployment model mode should show the Deployment model dropdown");

        publish.chooseVendor();
        Assert.assertTrue(publish.isVendorSelected(), "The Vendor radio did not take");
        Assert.assertFalse(publish.isDeploymentModelSelected(),
                "The two publishing targets must be mutually exclusive");

        publish.cancel();

        templates.search(CLONE);
        Assert.assertEquals(templates.getStatus(CLONE),
                data.get("template.status.notPublished"),
                "Exploring the publish dialog must not publish the template");
    }

    @Test(priority = 31, description = "TC31 - Verify that searching for a template that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a name guaranteed not to exist and verifies an empty grid.")
    public void searchForNonExistentTemplateReturnsNoRows() {
        QuestionnaireTemplatePage templates = openTemplates();
        String missing = data.get("template.search.nonExistent");
        templates.search(missing);

        Assert.assertFalse(templates.hasTemplate(missing),
                "A template that should not exist was returned by search");
        Assert.assertEquals(templates.getRowCount(), 0,
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + templates.getDisplayedTemplateNames());
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all template scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        openLibrary().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    /** Logs in if needed, then opens Questionnaire → Questionnaire Library. */
    private QuestionnaireLibraryPage openLibrary() {
        ensureLoggedIn();
        return new NavBar(page).openQuestionnaireLibrary();
    }

    /** Logs in if needed, then reaches the Questionnaire Templates screen via the library. */
    private QuestionnaireTemplatePage openTemplates() {
        ensureLoggedIn();
        if (page.url().contains("questionnaire-template")) {
            return new QuestionnaireTemplatePage(page).waitUntilLoaded();
        }
        return new NavBar(page).openQuestionnaireLibrary().openQuestionnaireTemplates();
    }

    /**
     * Asserts a template holds EXACTLY the five questions under exactly one section.
     *
     * Shared by the original, the clone and the post-publish re-check, so "correct contents"
     * means the same thing in all three and cannot drift between them.
     */
    private void assertTemplateContents(ViewTemplateDialog view, String templateName) {
        List<String> sections = view.getSectionNames();
        Assert.assertEquals(sections.size(), 1,
                "'" + templateName + "' should hold exactly one section but holds: " + sections);
        Assert.assertEquals(sections.get(0), SECTION,
                "'" + templateName + "' is filed under the wrong section");

        List<String> questions = view.getQuestionsInSection(SECTION);
        Assert.assertEquals(questions.size(), EXPECTED_QUESTIONS,
                "'" + templateName + "' should hold exactly " + EXPECTED_QUESTIONS
                        + " questions but holds " + questions.size() + ": " + questions);

        for (int i = 0; i < QUESTIONS.size(); i++) {
            Assert.assertTrue(view.hasQuestionInSection(SECTION, QUESTIONS.get(i)),
                    "'" + templateName + "' is missing question " + (i + 1) + ": "
                            + QUESTIONS.get(i) + ". It holds: " + questions);
        }
    }

    /**
     * Asserts a submission did not go through.
     *
     * The application can refuse in several ways — an inline message, the failure popup,
     * Angular's invalid-field state, or simply holding the dialog open. Asserting one specific
     * message would be brittle against wording changes.
     */
    private void assertRejected(boolean stillOpen, List<String> inlineMessages,
                                boolean invalidFields, boolean alertShowing, String context) {
        Assert.assertTrue(stillOpen || !inlineMessages.isEmpty() || invalidFields || alertShowing,
                "The form was accepted with " + context + ", but it should have been rejected. "
                        + "The dialog closed with no validation message and no failure popup.");
    }

    /**
     * Leaves the Add to Template dialog closed for the next test.
     *
     * Necessary because the browser is shared across the class: a dialog left open keeps its
     * backdrop over the page, and every following test then fails on an intercepted click.
     */
    private void closeAddDialog(QuestionnaireLibraryPage library, AddToTemplateDialog dialog) {
        library.dismissAlertIfPresent();
        if (dialog.isVisible()) {
            dialog.cancel();
        }
    }
}
