package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.vendor.components.NavBar;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vendor → Assessment (/Assessment): the assessments an auditor has scheduled against this
 * vendor, and the way into answering one.
 *
 * THE GRID IS THE OTHER HALF OF THE AUDITOR FLOW. A row here is the assessment the auditor
 * suite raised in QuestionnaireAssessmentCreation — same template name, same window, same
 * periodicity — which is what lets the vendor tests assert against known values instead of
 * against whatever happens to be on the screen.
 *
 * COLUMNS: # | Assessment Name | Start Date | End Date | Assessment Periodicity |
 *          Assessment Status | Observation Status | Action
 *
 * The Action cell holds an eye icon and nothing else: a vendor opens an assessment, it cannot
 * delete or edit one from here.
 */
public class AssessmentPage extends BasePage {

    private static final String PATH = "/Assessment";

    public static final String COL_NAME = "Assessment Name";
    public static final String COL_START = "Start Date";
    public static final String COL_END = "End Date";
    public static final String COL_PERIODICITY = "Assessment Periodicity";
    public static final String COL_STATUS = "Assessment Status";
    public static final String COL_OBSERVATION_STATUS = "Observation Status";

    /** Column positions in the row, 1-based to match nth-child. */
    private static final int NAME_CELL = 2;

    private final NavBar navBar;
    private final Locator grid;
    private final Locator gridRows;
    private final Locator headerCells;

    public AssessmentPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);

        // Identified by a header only this grid carries. The screen renders three other tables
        // (the two observation breakdowns and a layout table), so "the first table" is not it.
        this.grid = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText(COL_PERIODICITY)).first();
        this.gridRows = grid.locator("tbody tr");
        this.headerCells = grid.locator("thead th");
    }

    // ------------------------------------------------------------------
    // Navigation and load state
    // ------------------------------------------------------------------

    /**
     * Opens the screen from the nav bar.
     *
     * Clicked rather than navigated to, for the reason the whole framework navigates by
     * clicking: this is an Angular SPA, and a hard navigation throws away the in-memory
     * session that the server then refuses.
     */
    @Step("Open Vendor → Assessment")
    public AssessmentPage open() {
        navBar.openTab(NavBar.ASSESSMENT_ROUTE);
        return waitUntilLoaded();
    }

    @Step("Wait for the vendor Assessment screen")
    public AssessmentPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        grid.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        waitForRowsToLoad();
        return this;
    }

    /**
     * Waits for the grid to be populated.
     *
     * The table paints before its rows arrive. Bounded and non-fatal: a vendor with nothing
     * scheduled has an empty grid legitimately, and that is the caller's assertion to make.
     */
    private void waitForRowsToLoad() {
        for (int i = 0; i < 40 && gridRows.count() == 0; i++) {
            page.waitForTimeout(500);
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && grid.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    // ------------------------------------------------------------------
    // Grid queries
    // ------------------------------------------------------------------

    public List<String> getGridHeaders() {
        return headerCells.allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public int getRowCount() {
        return gridRows.count();
    }

    public List<String> getDisplayedAssessmentNames() {
        return gridRows.locator("td:nth-child(" + NAME_CELL + ")").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasAssessment(String name) {
        return getDisplayedAssessmentNames().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    /**
     * Every displayed row as header→value, so a test can assert on the columns it cares about
     * without hard-coding cell positions that shift the moment a column is added.
     */
    public List<Map<String, String>> getDisplayedRows() {
        List<String> headers = getGridHeaders();
        return gridRows.all().stream().map(row -> {
            List<String> cells = row.locator("td").allTextContents();
            Map<String, String> mapped = new LinkedHashMap<>();
            for (int i = 0; i < headers.size() && i < cells.size(); i++) {
                mapped.put(headers.get(i), cells.get(i).trim());
            }
            return mapped;
        }).toList();
    }

    /** The row for an assessment, or null when it is not listed. */
    public Map<String, String> getRowFor(String assessmentName) {
        return getDisplayedRows().stream()
                .filter(r -> assessmentName.equalsIgnoreCase(r.getOrDefault(COL_NAME, "")))
                .findFirst()
                .orElse(null);
    }

    /** Assessment status shown for an assessment, or null when it is not listed. */
    public String getStatusOf(String assessmentName) {
        Map<String, String> row = getRowFor(assessmentName);
        return row == null ? null : row.get(COL_STATUS);
    }

    /** Observation status shown for an assessment, or null when it is not listed. */
    public String getObservationStatusOf(String assessmentName) {
        Map<String, String> row = getRowFor(assessmentName);
        return row == null ? null : row.get(COL_OBSERVATION_STATUS);
    }

    // ------------------------------------------------------------------
    // Row actions
    // ------------------------------------------------------------------

    /**
     * Opens an assessment through the row's eye icon.
     *
     * The icon is an {@code <img>}, not a button, so it carries no accessible name to locate
     * it by — the image's own class is the stable handle the application gives us.
     */
    @Step("Open assessment {assessmentName}")
    public AssessmentDetailPage openAssessment(String assessmentName) {
        int index = indexOf(assessmentName);
        if (index < 0) {
            throw new IllegalStateException("Cannot open '" + assessmentName
                    + "': it is not listed. Rows present: " + getDisplayedAssessmentNames());
        }
        Locator eye = gridRows.nth(index).locator("img.eye-icon");
        if (eye.count() == 0) {
            throw new IllegalStateException(
                    "The row for '" + assessmentName + "' offers no view action.");
        }
        click(eye.first());
        waitForLoadingToFinish();
        return new AssessmentDetailPage(page).waitUntilLoaded();
    }

    /**
     * Opens an assessment and goes straight to its Observations.
     *
     * Separate from {@link #openAssessment} because that one waits for the vendor response form,
     * which an assessment the auditor has already approved no longer shows — waiting for it would
     * expire with a misleading "the assessment did not open". The Observations screen is reached
     * the way a user reaches it: through the row's view icon, then the left-hand tile.
     */
    @Step("Open the observations of {assessmentName}")
    public ObservationsPage openObservations(String assessmentName) {
        int index = indexOf(assessmentName);
        if (index < 0) {
            throw new IllegalStateException("Cannot open '" + assessmentName
                    + "': it is not listed. Rows present: " + getDisplayedAssessmentNames());
        }
        Locator eye = gridRows.nth(index).locator("img.eye-icon, img");
        if (eye.count() == 0) {
            throw new IllegalStateException(
                    "The row for '" + assessmentName + "' offers no view action.");
        }
        click(eye.first());
        waitForLoadingToFinish();

        Locator observationsTile = page.locator("div.leftfilter, [class*='leftfilter']")
                .filter(new Locator.FilterOptions().setHasText("Observations"));
        if (observationsTile.count() == 0) {
            throw new IllegalStateException("The assessment opened at " + page.url()
                    + " but shows no Observations tile.");
        }
        click(observationsTile.first());
        waitForLoadingToFinish();
        return new ObservationsPage(page).waitUntilLoaded();
    }

    public boolean hasViewActionFor(String assessmentName) {
        int index = indexOf(assessmentName);
        return index >= 0 && gridRows.nth(index).locator("img.eye-icon").count() > 0;
    }

    private int indexOf(String assessmentName) {
        List<String> names = getDisplayedAssessmentNames();
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).equalsIgnoreCase(assessmentName)) {
                return i;
            }
        }
        return -1;
    }
}
