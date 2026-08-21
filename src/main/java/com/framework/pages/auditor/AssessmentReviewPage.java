package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Auditor → Assessment → Assessment Review (/Assessmentlist).
 *
 * The queue of assessments a vendor has submitted and an auditor has still to review. Distinct
 * from {@link AssessmentCalendarPage}, which is where assessments are SCHEDULED — this is where
 * they come back.
 *
 * COLUMNS: # | Vendor | Deployment model | Assessment Name | Vendor Status | Assessment Status |
 *          Observation Status | Actions
 *
 * STATUS TEXT IS COMPARED CASE-INSENSITIVELY. The application writes "Review pending" here and
 * "Review Pending" inside the report screen, for the same state. Asserting on exact case would
 * fail on a difference that means nothing.
 */
public class AssessmentReviewPage extends BasePage {

    private static final String PATH = "/Assessmentlist";

    public static final String COL_VENDOR = "Vendor";
    public static final String COL_MODEL = "Deployment model";
    public static final String COL_NAME = "Assessment Name";
    public static final String COL_VENDOR_STATUS = "Vendor Status";
    public static final String COL_STATUS = "Assessment Status";
    public static final String COL_OBSERVATION_STATUS = "Observation Status";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator grid;
    private final Locator gridRows;
    private final Locator headerCells;

    public AssessmentReviewPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        // Identified by a header only this grid carries; the page also renders a statistics
        // panel and an overdue table.
        this.grid = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText(COL_OBSERVATION_STATUS)).first();
        this.gridRows = grid.locator("tbody tr");
        this.headerCells = grid.locator("thead th");
    }

    @Step("Wait for the Assessment Review page")
    public AssessmentReviewPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        grid.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        waitForRowsToLoad();
        return this;
    }

    private void waitForRowsToLoad() {
        for (int i = 0; i < 40 && gridRows.count() == 0; i++) {
            page.waitForTimeout(500);
        }
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on Assessment Review.");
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
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public int getRowCount() {
        return gridRows.count();
    }

    /** Every displayed row as header→value. */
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

    /**
     * The row for one assessment OF ONE VENDOR.
     *
     * Both are required because an assessment name is not unique across vendors — the live grid
     * shows the same template raised against several — so matching on name alone could return a
     * different vendor's assessment and quietly review the wrong record.
     */
    public Map<String, String> getRowFor(String vendor, String assessmentName) {
        return getDisplayedRows().stream()
                .filter(r -> vendor.equalsIgnoreCase(r.getOrDefault(COL_VENDOR, ""))
                        && assessmentName.equalsIgnoreCase(r.getOrDefault(COL_NAME, "")))
                .findFirst().orElse(null);
    }

    public boolean hasAssessment(String vendor, String assessmentName) {
        return getRowFor(vendor, assessmentName) != null;
    }

    public String getStatusOf(String vendor, String assessmentName) {
        Map<String, String> row = getRowFor(vendor, assessmentName);
        return row == null ? null : row.get(COL_STATUS);
    }

    public String getObservationStatusOf(String vendor, String assessmentName) {
        Map<String, String> row = getRowFor(vendor, assessmentName);
        return row == null ? null : row.get(COL_OBSERVATION_STATUS);
    }

    /** Names of every assessment listed, for a failure message that shows what WAS there. */
    public List<String> getDisplayedAssessmentNames() {
        return getDisplayedRows().stream()
                .map(r -> r.getOrDefault(COL_VENDOR, "?") + " / " + r.getOrDefault(COL_NAME, "?"))
                .toList();
    }

    // ------------------------------------------------------------------
    // Row actions
    // ------------------------------------------------------------------

    /**
     * Opens an assessment through its own row's view icon.
     *
     * The row is found by vendor AND name, then the icon is taken from THAT row, so the review
     * cannot open a different assessment than the one whose details were just validated.
     */
    @Step("Open the assessment {assessmentName} of {vendor} for review")
    public AssessmentReportPage openForReview(String vendor, String assessmentName) {
        int index = indexOf(vendor, assessmentName);
        if (index < 0) {
            throw new IllegalStateException("Cannot open '" + assessmentName + "' for '" + vendor
                    + "': it is not listed. Rows present: " + getDisplayedAssessmentNames());
        }
        // The FIRST icon in the row is the view action. Deliberately not matched on a class or
        // an src: this page's icon carries neither of the ones the vendor application uses, and
        // a locator copied from there silently matched nothing — the click went nowhere and the
        // failure surfaced sixty seconds later as an unexplained navigation timeout.
        //
        // Position matters for safety as well as correctness. The Actions cell also holds a
        // DELETE control, so this takes the first icon rather than searching the row for
        // whichever image happens to match a pattern.
        Locator icons = gridRows.nth(index).locator("img");
        if (icons.count() == 0) {
            throw new IllegalStateException("The row for '" + vendor + " / " + assessmentName
                    + "' offers no view action.");
        }
        click(icons.first());
        waitForLoadingToFinish();

        // Confirm the click actually went somewhere before handing over to the report page,
        // whose own wait would otherwise expire with no indication of what went wrong.
        if (page.url().contains(PATH) && !page.url().contains("reports")) {
            throw new IllegalStateException("Opening '" + assessmentName + "' for '" + vendor
                    + "' did not leave the listing. Still at: " + page.url()
                    + ". Icons in that row: " + icons.evaluateAll(
                            "els => els.map(e => e.getAttribute('src') + '#' + e.className).join(' | ')"));
        }
        return new AssessmentReportPage(page).waitUntilLoaded();
    }

    public boolean hasViewActionFor(String vendor, String assessmentName) {
        int index = indexOf(vendor, assessmentName);
        return index >= 0 && gridRows.nth(index).locator("img").count() > 0;
    }

    private int indexOf(String vendor, String assessmentName) {
        List<Map<String, String>> rows = getDisplayedRows();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> row = rows.get(i);
            if (vendor.equalsIgnoreCase(row.getOrDefault(COL_VENDOR, ""))
                    && assessmentName.equalsIgnoreCase(row.getOrDefault(COL_NAME, ""))) {
                return i;
            }
        }
        return -1;
    }
}
