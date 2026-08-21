package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.MultiSelectDropdown;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.Interactions;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * TPTrac Auditor "Download Questions", served at /questionnaire-download.
 *
 * MUST BE REACHED THROUGH THE MENU. A direct page.navigate() to this route loads a shell with
 * an alert, no rows and no Export control — the screen is initialised by the menu click, not by
 * the route. NavBar.openDownloadQuestions() is therefore the only supported way in.
 *
 * Six filters, all ng-multiselect dropdowns identified by their name attribute:
 *   templateName | sectionName | vendorCategoryType | templateStatus
 *   | vendorAssociationType (Select Department) | vendor
 * plus a free-text Search, a Reset button and the Export to Excel control.
 *
 * CELL VALUES COME FROM title, NOT TEXT. Every cell renders a {@code <label title="...">} whose
 * visible text is ellipsis-truncated by CSS ("Quality Inspection Template, Quality Insp…"),
 * while the title attribute carries the full value. Comparing screen text against the export
 * would fail on the truncation alone, so the title is what is read.
 */
public class DownloadQuestionsPage extends BasePage {

    private static final String PATH = "/questionnaire-download";
    public static final String HEADING = "Download Questions";

    /** Where exports are saved. Relative to the project so runs are self-contained. */
    public static final Path DOWNLOAD_DIR = Paths.get("downloads");

    // Grid columns, in screen order.
    public static final String COL_SECTION = "Section";
    public static final String COL_QUESTION = "Question";
    public static final String COL_DEPLOYMENT_MODEL = "Deployment model";
    public static final String COL_LINKED_TEMPLATE = "Linked Template";

    // Filter labels, doubling as the dropdown keys.
    public static final String FILTER_TEMPLATE_NAME = "Template Name";
    public static final String FILTER_SECTION = "Section";
    public static final String FILTER_DEPLOYMENT_MODEL = "Deployment model";
    public static final String FILTER_TEMPLATE_STATUS = "Template Status";
    public static final String FILTER_DEPARTMENT = "Select Department";
    public static final String FILTER_VENDOR = "Vendor";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator grid;
    private final Locator rows;
    private final Locator searchInput;
    private final Locator resetButton;
    private final Locator exportControl;
    private final Locator heading;

    private final Map<String, Locator> filters = new LinkedHashMap<>();

    public DownloadQuestionsPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.grid = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText(COL_LINKED_TEMPLATE)).first();
        this.rows = grid.locator("tbody tr");

        // Scoped away from the multiselects, each of which holds its own hidden "Search" input.
        this.searchInput = page.locator("input.searchText:visible");
        this.resetButton = page.locator("button.reset-btn");
        // Export is NOT a <button> — it is a span carrying .exportToExcel.
        this.exportControl = page.locator(".exportToExcel");
        this.heading = page.getByText("Questions (", new Page.GetByTextOptions().setExact(false));

        filters.put(FILTER_TEMPLATE_NAME, dropdown("templateName"));
        filters.put(FILTER_SECTION, dropdown("sectionName"));
        filters.put(FILTER_DEPLOYMENT_MODEL, dropdown("vendorCategoryType"));
        filters.put(FILTER_TEMPLATE_STATUS, dropdown("templateStatus"));
        filters.put(FILTER_DEPARTMENT, dropdown("vendorAssociationType"));
        filters.put(FILTER_VENDOR, dropdown("vendor"));
    }

    private Locator dropdown(String name) {
        return page.locator("ng-multiselect-dropdown[name='" + name + "']");
    }

    // ------------------------------------------------------------------
    // Page state
    // ------------------------------------------------------------------

    @Step("Wait for the Download Questions page")
    public DownloadQuestionsPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        exportControl.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        waitForQuestionsToLoad();
        return this;
    }

    /**
     * Waits for the grid to be populated after the screen appears.
     *
     * The controls render before the question list arrives, so the heading reads
     * "Questions (0)" for a moment. Without this a test that reads the count immediately sees
     * 0 and fails on a screen that was merely still loading.
     *
     * Bounded and non-fatal: it gives up quietly after ~20s, because zero really is the right
     * answer once a filter or search excludes everything, and this method cannot tell the two
     * apart. Polled in Java rather than with page.waitForFunction, which this application's
     * Content Security Policy forbids.
     */
    private void waitForQuestionsToLoad() {
        for (int i = 0; i < 40; i++) {
            if (getDeclaredQuestionCount() > 0 || rows.count() > 0) {
                return;
            }
            page.waitForTimeout(500);
        }
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on Download Questions.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && exportControl.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    public boolean isExportOffered() {
        return exportControl.count() > 0 && exportControl.first().isVisible();
    }

    public boolean isResetOffered() {
        return resetButton.count() > 0 && resetButton.first().isVisible();
    }

    /** The filter labels this screen offers, in display order. */
    public List<String> getFilterNames() {
        return List.copyOf(filters.keySet());
    }

    /**
     * The count the heading declares, e.g. 332 from "Questions (332)".
     *
     * This is the application's OWN total across every page, which is what makes it the right
     * thing to compare an export against — the grid itself only ever shows one page.
     *
     * @return the count, or -1 when the heading cannot be read
     */
    public int getDeclaredQuestionCount() {
        if (heading.count() == 0) {
            return -1;
        }
        String text = heading.first().innerText();
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("\\((\\d+)\\)").matcher(text);
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    // ------------------------------------------------------------------
    // Grid
    // ------------------------------------------------------------------

    public int getRowCount() {
        return rows.count();
    }

    /**
     * The rows on the CURRENT page, each keyed by column heading.
     *
     * Read from each cell's title attribute — see the class note on truncation.
     */
    public List<Map<String, String>> getDisplayedRows() {
        List<Map<String, String>> result = new ArrayList<>();
        int count = rows.count();
        for (int i = 0; i < count; i++) {
            Locator cells = rows.nth(i).locator("td");
            Map<String, String> row = new LinkedHashMap<>();
            row.put(COL_SECTION, cellValue(cells, 0));
            row.put(COL_QUESTION, cellValue(cells, 1));
            row.put(COL_DEPLOYMENT_MODEL, cellValue(cells, 2));
            row.put(COL_LINKED_TEMPLATE, cellValue(cells, 3));
            result.add(row);
        }
        return result;
    }

    /** The Question column of the current page. */
    public List<String> getDisplayedQuestions() {
        return getDisplayedRows().stream().map(r -> r.get(COL_QUESTION)).toList();
    }

    /** The Section column of the current page. */
    public List<String> getDisplayedSections() {
        return getDisplayedRows().stream().map(r -> r.get(COL_SECTION)).toList();
    }

    public boolean hasQuestion(String question) {
        String target = normalise(question);
        return getDisplayedQuestions().stream().anyMatch(q -> q.equalsIgnoreCase(target));
    }

    /**
     * One cell's full value, preferring the label's title attribute over its rendered text.
     *
     * Falls back to text so a cell the application renders without a title still reads.
     */
    private String cellValue(Locator cells, int index) {
        if (cells.count() <= index) {
            return "";
        }
        Locator cell = cells.nth(index);
        Locator label = cell.locator("label").first();
        if (label.count() > 0) {
            String title = label.getAttribute("title");
            if (title != null && !title.isBlank()) {
                return normalise(title);
            }
        }
        return normalise(cell.innerText());
    }

    // ------------------------------------------------------------------
    // Filters
    // ------------------------------------------------------------------

    private Locator filter(String name) {
        Locator dropdown = filters.get(name);
        if (dropdown == null) {
            throw new IllegalArgumentException(
                    "No such filter: '" + name + "'. This screen offers: " + getFilterNames());
        }
        return dropdown.first();
    }

    /** The values a filter offers. */
    public List<String> getFilterOptions(String filterName) {
        return MultiSelectDropdown.options(filter(filterName), filterName);
    }

    @Step("Filter {filterName} by {value}")
    public DownloadQuestionsPage applyFilter(String filterName, String value) {
        MultiSelectDropdown.select(filter(filterName), value, filterName);
        waitForResults();
        return this;
    }

    /**
     * The values currently ticked in a filter, read from its checkboxes.
     *
     * Opens the dropdown, so use {@link #getSelectedChipCount(String)} for a mere
     * "is anything selected?" — the Vendor filter cannot be opened at all until a Deployment
     * model is chosen, and opening it just to count would fail on that cascade.
     */
    public List<String> getSelectedFilterValues(String filterName) {
        return MultiSelectDropdown.selectedOptions(filter(filterName), filterName);
    }

    /**
     * How many chips a filter is showing, WITHOUT opening it.
     *
     * ng-multiselect renders each selection as a chip on the closed control, so this reads the
     * selection state from the collapsed dropdown. That matters twice over: opening six
     * dropdowns to answer one question is slow, and the Vendor dropdown refuses to open until a
     * Deployment model is selected — a cascade this framework already documented in the Vendor
     * module — so an open-to-count approach fails on a screen with no filters applied at all.
     */
    public int getSelectedChipCount(String filterName) {
        return filter(filterName).locator(".selected-item").count();
    }

    /** The label a filter is showing — its placeholder when nothing is selected. */
    public String getFilterChipText(String filterName) {
        return MultiSelectDropdown.chipText(filter(filterName));
    }

    /** True when any of the six filters holds a selection. Reads chips; opens nothing. */
    public boolean hasAnyFilterApplied() {
        return filters.keySet().stream().anyMatch(f -> getSelectedChipCount(f) > 0);
    }

    /** The filters currently holding a selection — for failure messages. */
    public List<String> getAppliedFilterNames() {
        return filters.keySet().stream().filter(f -> getSelectedChipCount(f) > 0).toList();
    }

    @Step("Search for: {term}")
    public DownloadQuestionsPage search(String term) {
        Interactions.fill(page, searchInput, term);
        searchInput.first().press("Enter");
        waitForResults();
        return this;
    }

    public String getSearchValue() {
        return searchInput.count() == 0 ? "" : searchInput.first().inputValue();
    }

    @Step("Click Reset")
    public DownloadQuestionsPage reset() {
        Interactions.click(page, resetButton.first());
        waitForResults();
        return this;
    }

    private void waitForResults() {
        waitForNetworkIdle();
        waitForLoadingToFinish();
        page.waitForTimeout(1000);
    }

    // ------------------------------------------------------------------
    // Export
    // ------------------------------------------------------------------

    /**
     * Clicks Export to Excel and saves the file.
     *
     * @return the saved path — the caller reads it with ExcelReader
     */
    @Step("Export to Excel")
    public Path exportToExcel() {
        Interactions.awaitReady(page);
        Download download = page.waitForDownload(() -> exportControl.first().click());
        try {
            Files.createDirectories(DOWNLOAD_DIR);
            Path target = DOWNLOAD_DIR.resolve(download.suggestedFilename());
            download.saveAs(target);
            return target;
        } catch (IOException e) {
            throw new IllegalStateException(
                    "The export downloaded but could not be saved to " + DOWNLOAD_DIR, e);
        }
    }

    /**
     * Deletes previously exported workbooks.
     *
     * Called before a run so an assertion can never pass against a file left by an earlier
     * execution — the download equivalent of the database cleanup the other modules do.
     *
     * @return how many files were removed
     */
    public static int clearDownloads() {
        if (!Files.exists(DOWNLOAD_DIR)) {
            return 0;
        }
        int removed = 0;
        try (Stream<Path> files = Files.list(DOWNLOAD_DIR)) {
            for (Path file : files.toList()) {
                if (Files.isRegularFile(file)) {
                    Files.deleteIfExists(file);
                    removed++;
                }
            }
        } catch (IOException e) {
            System.out.println("Warning: could not clear " + DOWNLOAD_DIR + " — " + e.getMessage());
        }
        return removed;
    }

    private static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }
}
