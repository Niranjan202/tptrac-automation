package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddQuestionDialog;
import com.framework.pages.auditor.components.AddToTemplateDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.Interactions;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * TPTrac Auditor "Questionnaire Library", served at /questionnaire-library.
 *
 * The hub for the Questionnaire module. Four actions sit along its top:
 * Add to Questionnaire Template, Questionnaire Templates, Section Management and Add Question.
 *
 * Only the navigation the Section Management tests need is modelled here. The library's own
 * grid and the other three actions are left for when those areas are automated — a page
 * object that guesses at features nobody tests is a liability, not an asset.
 */
public class QuestionnaireLibraryPage extends BasePage {

    private static final String PATH = "/questionnaire-library";
    public static final String HEADING = "Questionnaire Library";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator sectionManagementButton;
    private final Locator questionnaireTemplatesButton;
    private final Locator addQuestionButton;
    private final Locator addToTemplateButton;
    private final Locator searchInput;
    private final Locator questionsGrid;
    private final Locator questionRows;
    private final Locator sectionPanelRows;

    public QuestionnaireLibraryPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.sectionManagementButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Section Management"));
        this.questionnaireTemplatesButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Questionnaire Templates"));
        this.addQuestionButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add Question"));
        this.addToTemplateButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add to Questionnaire Template"));

        // Scoped deliberately, NOT getByPlaceholder("Search"): every ng-multiselect dropdown on
        // the Add Question dialog carries its own hidden input with placeholder="Search"
        // (aria-label="multiselect-search"), and those stay in the DOM after the dialog closes.
        // An unscoped lookup matched one of those and every search timed out clicking a hidden
        // field. UserManagementPage scopes the same way for the same reason.
        this.searchInput = page.locator(
                "input[placeholder='Search']:not([aria-label='multiselect-search']):visible");
        // The questions grid is the one carrying the Question column; the left-hand
        // "Questionnaire Sections" panel is a separate, headerless table.
        this.questionsGrid = page.locator("table.assmntlistble")
                .filter(new Locator.FilterOptions().setHasText("Question")).first();
        this.questionRows = questionsGrid.locator("tbody tr");
        this.sectionPanelRows = page.locator("table.tblewithouthead tbody tr");
    }

    @Step("Wait for the Questionnaire Library page")
    public QuestionnaireLibraryPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(sectionManagementButton.first());
        return this;
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on the Questionnaire Library.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(sectionManagementButton);
    }

    public boolean isHeadingDisplayed() {
        Locator heading = page.getByText(HEADING, new Page.GetByTextOptions().setExact(true));
        return heading.count() > 0 && heading.first().isVisible();
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    @Step("Click Section Management")
    public SectionManagementPage openSectionManagement() {
        assertSessionAlive();
        click(sectionManagementButton.first());
        return new SectionManagementPage(page).waitUntilLoaded();
    }

    @Step("Click Add Question")
    public AddQuestionDialog openAddQuestionDialog() {
        assertSessionAlive();
        click(addQuestionButton.first());
        return new AddQuestionDialog(page).waitUntilVisible();
    }

    // ------------------------------------------------------------------
    // Questions grid — Section | Question | Linked Template | Action
    // ------------------------------------------------------------------

    /**
     * Searches the questions grid. Presses Enter because this application's grids re-query on
     * the keypress rather than filtering as you type.
     */
    @Step("Search questions for: {term}")
    public QuestionnaireLibraryPage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the question search")
    public QuestionnaireLibraryPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    public int getQuestionRowCount() {
        return questionRows.count();
    }

    // ------------------------------------------------------------------
    // Row selection — the checkboxes that feed "Add to Questionnaire Template"
    // ------------------------------------------------------------------

    /**
     * Ticks the header checkbox, selecting every row currently displayed.
     *
     * Forced because this is a Bootstrap custom-checkbox: the real input is visually hidden and
     * its label renders at zero size (the box is drawn by a ::before pseudo-element), so
     * Playwright rejects both as "not visible". Forcing the check on the input is what actually
     * drives Angular's change handler.
     *
     * Selection therefore follows the SEARCH: search the section first and this selects exactly
     * that section's questions, which is what keeps other sections out of the template.
     */
    @Step("Select all displayed questions")
    public QuestionnaireLibraryPage selectAllDisplayedQuestions() {
        Interactions.awaitReady(page);
        questionsGrid.locator("thead input[type=checkbox]").first()
                .check(new Locator.CheckOptions().setForce(true));
        page.waitForTimeout(1000);
        return this;
    }

    @Step("Deselect all displayed questions")
    public QuestionnaireLibraryPage deselectAllDisplayedQuestions() {
        Interactions.awaitReady(page);
        questionsGrid.locator("thead input[type=checkbox]").first()
                .uncheck(new Locator.UncheckOptions().setForce(true));
        page.waitForTimeout(1000);
        return this;
    }

    /** Ticks the checkbox on the row carrying a question. False when it is not listed. */
    @Step("Select the row for one question")
    public boolean selectQuestionRow(String question) {
        int index = indexOfQuestion(question);
        if (index < 0) {
            return false;
        }
        Interactions.awaitReady(page);
        questionRows.nth(index).locator("input[type=checkbox]").first()
                .check(new Locator.CheckOptions().setForce(true));
        page.waitForTimeout(500);
        return true;
    }

    /** Unticks the checkbox on the row carrying a question. False when it is not listed. */
    @Step("Deselect the row for one question")
    public boolean deselectQuestionRow(String question) {
        int index = indexOfQuestion(question);
        if (index < 0) {
            return false;
        }
        Interactions.awaitReady(page);
        questionRows.nth(index).locator("input[type=checkbox]").first()
                .uncheck(new Locator.UncheckOptions().setForce(true));
        page.waitForTimeout(500);
        return true;
    }

    public int getSelectedRowCount() {
        return questionsGrid.locator("tbody input[type=checkbox]:checked").count();
    }

    public boolean isQuestionSelected(String question) {
        int index = indexOfQuestion(question);
        return index >= 0
                && questionRows.nth(index).locator("input[type=checkbox]").first().isChecked();
    }

    /**
     * Clicks Add to Questionnaire Template and reports whether the dialog actually opened.
     *
     * Needed because with no questions selected the application makes the BUTTON inert rather
     * than letting the dialog open and refusing inside it — so the only way to observe that
     * validation is to click and see that nothing appears. A plain openAddToTemplateDialog()
     * would simply time out waiting for a modal that is never coming.
     */
    @Step("Try to open Add to Questionnaire Template")
    public boolean tryOpenAddToTemplateDialog() {
        assertSessionAlive();
        Interactions.clickIfActionable(page, addToTemplateButton.first(), 8000);
        AddToTemplateDialog dialog = new AddToTemplateDialog(page);
        for (int i = 0; i < 12; i++) {
            if (dialog.isVisible()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    @Step("Click Add to Questionnaire Template")
    public AddToTemplateDialog openAddToTemplateDialog() {
        assertSessionAlive();
        click(addToTemplateButton.first());
        return new AddToTemplateDialog(page).waitUntilVisible();
    }

    @Step("Click Questionnaire Templates")
    public QuestionnaireTemplatePage openQuestionnaireTemplates() {
        assertSessionAlive();
        click(questionnaireTemplatesButton.first());
        return new QuestionnaireTemplatePage(page).waitUntilLoaded();
    }

    /**
     * The Linked Template shown against a question — "Unlinked" until it joins one.
     *
     * @return the cell text, or null when the question is not listed
     */
    public String getLinkedTemplateFor(String question) {
        int index = indexOfQuestion(question);
        return index < 0 ? null
                : normalise(questionRows.nth(index).locator("td:nth-child(4)").innerText());
    }

    private int indexOfQuestion(String question) {
        String target = normalise(question);
        List<String> questions = getDisplayedQuestions();
        for (int i = 0; i < questions.size(); i++) {
            if (normalise(questions.get(i)).equalsIgnoreCase(target)) {
                return i;
            }
        }
        return -1;
    }

    /** The Section column of every row currently displayed. */
    public List<String> getDisplayedSections() {
        return questionRows.locator("td:nth-child(2)").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** The Question column of every row currently displayed. */
    public List<String> getDisplayedQuestions() {
        return questionRows.locator("td:nth-child(3)").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * True when a question is listed.
     *
     * Compares on normalised text because the grid collapses the whitespace that the textarea
     * preserved — an exact match against what was typed would fail on spacing alone.
     */
    public boolean hasQuestion(String question) {
        String target = normalise(question);
        return getDisplayedQuestions().stream()
                .anyMatch(q -> normalise(q).equalsIgnoreCase(target));
    }

    /** How many rows carry exactly this question — the evidence for duplicate handling. */
    public long countQuestionsMatching(String question) {
        String target = normalise(question);
        return getDisplayedQuestions().stream()
                .filter(q -> normalise(q).equalsIgnoreCase(target))
                .count();
    }

    /** The Section shown against a question, or null when it is not listed. */
    public String getSectionFor(String question) {
        String target = normalise(question);
        List<String> questions = getDisplayedQuestions();
        for (int i = 0; i < questions.size(); i++) {
            if (normalise(questions.get(i)).equalsIgnoreCase(target)) {
                return questionRows.nth(i).locator("td:nth-child(2)").textContent().trim();
            }
        }
        return null;
    }

    /**
     * The question count the left-hand panel shows against a section.
     *
     * @return the count, or -1 when the section is not listed there
     */
    public int getSectionQuestionCount(String sectionName) {
        Locator row = panelRowFor(sectionName);
        if (row == null) {
            return -1;
        }
        String value = row.locator("td").last().innerText().replaceAll("[^0-9]", "").trim();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * The panel row whose FIRST cell is exactly this section, or null when absent.
     *
     * Exact, not setHasText: "Quality Inspection" is a substring of the duplicate-test section
     * "Quality Inspection DUP", and a hasText filter silently returned that row's count instead.
     * Matched Java-side because Playwright's regex filters are JS regex, which cannot take
     * Pattern.quote's \Q..\E escaping.
     */
    private Locator panelRowFor(String sectionName) {
        String target = normalise(sectionName);
        List<String> names = getPanelSectionNames();
        for (int i = 0; i < names.size(); i++) {
            if (normalise(names.get(i)).equalsIgnoreCase(target)) {
                return sectionPanelRows.nth(i);
            }
        }
        return null;
    }

    /** The raw text of the panel row for a section — used to diagnose an unexpected count. */
    public String getSectionPanelRowText(String sectionName) {
        Locator row = panelRowFor(sectionName);
        return row == null ? "" : row.innerText().replaceAll("\\s+", " ").trim();
    }

    /**
     * How many rows in the questions grid are filed under a section.
     *
     * Counted from the grid itself rather than the left-hand panel, because the grid is the
     * mapping the tests actually assert on. Search for the section first.
     */
    public long countQuestionsInSection(String sectionName) {
        return getDisplayedSections().stream()
                .filter(s -> normalise(s).equalsIgnoreCase(normalise(sectionName)))
                .count();
    }

    /** The section names listed in the left-hand Questionnaire Sections panel. */
    public List<String> getPanelSectionNames() {
        return sectionPanelRows.locator("td:nth-child(1)").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }

    // ------------------------------------------------------------------
    // Result popup
    // ------------------------------------------------------------------

    /** Covers BOTH containers the app uses: .save-container on success, .error-container on failure. */
    private Locator resultPopup() {
        return page.locator(".save-container:visible, .error-container:visible").first();
    }

    public boolean isAlertShowing() {
        Locator popup = resultPopup();
        return popup.count() > 0 && popup.isVisible();
    }

    /** The popup's text, read before dismissing; "" when none appears. */
    public String readAlertTextIfPresent() {
        Locator popup = resultPopup();
        try {
            popup.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(20000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            return "";
        }
        return popup.innerText().replaceAll("\\s+", " ").trim();
    }

    /** Clicks OK on any result popup, then closes a dialog the app left open. */
    @Step("Dismiss the result popup")
    public QuestionnaireLibraryPage dismissAlertIfPresent() {
        for (int i = 0; i < 3; i++) {
            Locator popup = resultPopup();
            if (popup.count() == 0 || !popup.isVisible()) {
                break;
            }
            Locator ok = popup.locator("button.alrt-btn:visible").first();
            if (ok.count() == 0) {
                break;
            }
            click(ok);
        }
        // Tolerant: the dialog can close itself between the check and the click.
        com.framework.utils.Interactions.clickIfActionable(
                page, page.locator("#addEditQuestionModal button#question-dismiss"), 5000);
        try {
            waitForOverlaysToClear();
        } catch (RuntimeException e) {
            System.out.println("Warning: an overlay did not clear — " + e.getMessage());
        }
        return this;
    }

    public boolean isSectionManagementVisible() {
        return isPresentAndVisible(sectionManagementButton);
    }

    public boolean isQuestionnaireTemplatesVisible() {
        return isPresentAndVisible(questionnaireTemplatesButton);
    }

    public boolean isAddQuestionVisible() {
        return isPresentAndVisible(addQuestionButton);
    }

    public boolean isAddToTemplateVisible() {
        return isPresentAndVisible(addToTemplateButton);
    }
}
