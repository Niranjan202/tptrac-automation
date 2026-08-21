package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.CloneTemplateDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.PublishTemplateDialog;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.pages.auditor.components.ViewTemplateDialog;
import com.framework.utils.Interactions;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * TPTrac Auditor "Questionnaire Templates", served at /questionnaire-template.
 *
 * Grid columns: # | Questionnaire Templates | Status | Published to | Action.
 * The Action cell holds three icons keyed by their title attribute — View, Clone, Delete — and
 * a Not-Published row additionally carries a {@code span.more} reading "Publish" inside its
 * Status cell.
 *
 * EVERY row lookup here is BY TEMPLATE NAME. Nothing addresses a row by index, because the grid
 * is sorted by the application and a test that trusts "row 1" silently acts on somebody else's
 * template the moment the data changes.
 */
public class QuestionnaireTemplatePage extends BasePage {

    private static final String PATH = "/questionnaire-template";
    public static final String HEADING = "Questionnaire Templates";

    public static final String STATUS_PUBLISHED = "Published";
    public static final String STATUS_NOT_PUBLISHED = "Not Published";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator grid;
    private final Locator rows;
    private final Locator searchInput;
    private final Locator libraryButton;

    public QuestionnaireTemplatePage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        // The left-hand "Template Sections" panel is also a table, so the grid is identified by
        // a column only it has.
        this.grid = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText("Published to")).first();
        this.rows = grid.locator("tbody tr");
        // Scoped away from the ng-multiselect dropdowns, every one of which contains its own
        // hidden input with placeholder="Search".
        this.searchInput = page.locator(
                "input[placeholder='Search']:not([aria-label='multiselect-search']):visible");
        this.libraryButton = page.locator("button")
                .filter(new Locator.FilterOptions().setHasText("Questionnaire Library")).first();
    }

    // ------------------------------------------------------------------
    // Page state
    // ------------------------------------------------------------------

    @Step("Wait for the Questionnaire Templates page")
    public QuestionnaireTemplatePage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        grid.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on Questionnaire Templates.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && !sessionDialog.isShowing() && grid.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    @Step("Go back to the Questionnaire Library")
    public QuestionnaireLibraryPage openQuestionnaireLibrary() {
        assertSessionAlive();
        click(libraryButton);
        return new QuestionnaireLibraryPage(page).waitUntilLoaded();
    }

    // ------------------------------------------------------------------
    // Grid
    // ------------------------------------------------------------------

    @Step("Search templates for: {term}")
    public QuestionnaireTemplatePage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the template search")
    public QuestionnaireTemplatePage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    public int getRowCount() {
        return rows.count();
    }

    /** The template names currently displayed. */
    public List<String> getDisplayedTemplateNames() {
        return rows.locator("td:nth-child(2)").allTextContents().stream()
                .map(QuestionnaireTemplatePage::normalise)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasTemplate(String name) {
        String target = normalise(name);
        return getDisplayedTemplateNames().stream().anyMatch(n -> n.equalsIgnoreCase(target));
    }

    /** How many rows carry exactly this name — the evidence for duplicate handling. */
    public long countTemplatesNamed(String name) {
        String target = normalise(name);
        return getDisplayedTemplateNames().stream()
                .filter(n -> n.equalsIgnoreCase(target))
                .count();
    }

    /**
     * The row for a template, matched on its name cell EXACTLY.
     *
     * Exact rather than a hasText filter because template names nest: a filter for
     * "Quality Inspection Template" also matches "Quality Inspection Template CLONE", and the
     * clone tests would then act on the wrong row. Matched Java-side because Playwright's
     * regex filters are JS regex, which cannot take Pattern.quote's \Q..\E escaping.
     *
     * @return the row, or null when no template has that name
     */
    public Locator rowFor(String templateName) {
        String target = normalise(templateName);
        List<String> names = getDisplayedTemplateNames();
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).equalsIgnoreCase(target)) {
                return rows.nth(i);
            }
        }
        return null;
    }

    /** Finds a template by name, searching for it first. Null when absent. */
    public Locator findTemplate(String templateName) {
        search(templateName);
        return rowFor(templateName);
    }

    /** "Published" or "Not Published"; "" when the template is not listed. */
    public String getStatus(String templateName) {
        Locator row = rowFor(templateName);
        if (row == null) {
            return "";
        }
        String text = normalise(row.locator("td:nth-child(3)").innerText());
        // The cell holds the status AND, when not published, the "Publish" action.
        return text.startsWith(STATUS_NOT_PUBLISHED) ? STATUS_NOT_PUBLISHED
                : text.startsWith(STATUS_PUBLISHED) ? STATUS_PUBLISHED
                : text;
    }

    public boolean isPublished(String templateName) {
        return STATUS_PUBLISHED.equals(getStatus(templateName));
    }

    /** The "Published to" cell — the deployment models or vendors it reaches. "-" when none. */
    public String getPublishedTo(String templateName) {
        Locator row = rowFor(templateName);
        return row == null ? "" : normalise(row.locator("td:nth-child(4)").innerText());
    }

    /** True when the row still offers a Publish control. */
    public boolean isPublishOffered(String templateName) {
        Locator row = rowFor(templateName);
        return row != null && publishControl(row).count() > 0;
    }

    // ------------------------------------------------------------------
    // Row actions — all addressed by template name
    // ------------------------------------------------------------------

    @Step("Open the View dialog for template {templateName}")
    public ViewTemplateDialog openView(String templateName) {
        Interactions.click(page, requireRow(templateName).locator("img[title='View']").first());
        return new ViewTemplateDialog(page).waitUntilVisible();
    }

    @Step("Open the Clone dialog for template {templateName}")
    public CloneTemplateDialog openClone(String templateName) {
        Interactions.click(page, requireRow(templateName).locator("img[title='Clone']").first());
        return new CloneTemplateDialog(page).waitUntilVisible();
    }

    @Step("Open the Publish dialog for template {templateName}")
    public PublishTemplateDialog openPublish(String templateName) {
        Locator row = requireRow(templateName);
        Locator publish = publishControl(row);
        if (publish.count() == 0) {
            throw new IllegalStateException(
                    "The template '" + templateName + "' offers no Publish control. Its status "
                            + "is '" + getStatus(templateName) + "' — an already-published "
                            + "template cannot be published again.");
        }
        Interactions.click(page, publish.first());
        return new PublishTemplateDialog(page).waitUntilVisible();
    }

    public boolean isDeleteOffered(String templateName) {
        Locator row = rowFor(templateName);
        return row != null && row.locator("img[title='Delete']").count() > 0;
    }

    /**
     * The row for a template, or a clear failure naming what was actually on screen.
     *
     * This is what stops the suite acting on somebody else's template: if the one we created is
     * missing, the tests must fail here rather than quietly fall back to another row.
     */
    private Locator requireRow(String templateName) {
        Locator row = rowFor(templateName);
        if (row == null) {
            throw new IllegalStateException(
                    "The template '" + templateName + "' is not listed, so the requested action "
                            + "cannot be performed on it. Templates currently displayed: "
                            + getDisplayedTemplateNames());
        }
        return row;
    }

    private Locator publishControl(Locator row) {
        return row.locator("span.more")
                .filter(new Locator.FilterOptions().setHasText("Publish"));
    }

    // ------------------------------------------------------------------
    // Result popup — .save-container on success, .error-container on failure
    // ------------------------------------------------------------------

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

    @Step("Dismiss the result popup")
    public QuestionnaireTemplatePage dismissAlertIfPresent() {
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
        try {
            waitForOverlaysToClear();
        } catch (RuntimeException e) {
            System.out.println("Warning: an overlay did not clear — " + e.getMessage());
        }
        return this;
    }

    private static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }
}
