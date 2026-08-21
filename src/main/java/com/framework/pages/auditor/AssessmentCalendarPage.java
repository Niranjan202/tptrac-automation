package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.MultiSelectDropdown;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.pages.auditor.components.UpdateAssessmentStatusDialog;
import com.framework.utils.DateUtils;
import com.framework.utils.Interactions;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TPTrac Auditor "Assessment Calendar", served at /ViewAssessmentCalender.
 *
 * NOTE THE ROUTE SPELLING: the application spells it "Calender". Waiting on the correctly
 * spelled URL times out.
 *
 * Grid columns: # | Assessment Name | Assessment Type | Deployment model | Vendor | Start Date
 * | End Date | Assessment Periodicity | Status | Action.
 *
 * ROWS ARE MATCHED ON THE WHOLE ROW, never on one column. Several assessments can share a
 * template name or a vendor, so {@link #findRow} requires name, vendor, both dates and
 * periodicity to agree on the SAME row before it will act on it. That is what stops the status
 * update landing on somebody else's assessment.
 *
 * Action icons are {@code img[title=...]} and are disabled by a CSS CLASS ({@code disable}),
 * not by the disabled attribute — Playwright considers them clickable, so their class must be
 * read to know whether the application actually permits the action.
 */
public class AssessmentCalendarPage extends BasePage {

    private static final String PATH = "/ViewAssessmentCalender";
    public static final String HEADING = "Assessment Calendar";

    public static final String STATUS_PLANNED = "Planned";
    public static final String STATUS_SCHEDULED = "Scheduled";
    public static final String STATUS_IN_PROGRESS = "In Progress";
    public static final String STATUS_OVERDUE = "Overdue";
    public static final String STATUS_REJECTED = "Rejected";
    public static final String STATUS_COMPLETED = "Completed";

    public static final String COL_NAME = "Assessment Name";
    public static final String COL_TYPE = "Assessment Type";
    public static final String COL_MODEL = "Deployment model";
    public static final String COL_VENDOR = "Vendor";
    public static final String COL_START = "Start Date";
    public static final String COL_END = "End Date";
    public static final String COL_PERIODICITY = "Assessment Periodicity";
    public static final String COL_STATUS = "Status";

    private static final String ICON_UPDATE_STATUS = "Update Status";
    private static final String ICON_DELETE = "Admin Delete";
    private static final String ICON_EDIT = "Edit";
    private static final String ICON_VIEW = "View";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator grid;
    private final Locator rows;
    private final Locator createButton;
    private final Locator searchInput;
    private final Locator resetButton;
    private final Locator startDateFilter;
    private final Locator endDateFilter;

    private final Map<String, Locator> filters = new LinkedHashMap<>();

    public AssessmentCalendarPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.grid = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText(COL_PERIODICITY)).first();
        this.rows = grid.locator("tbody tr");

        this.createButton = page.getByText("Create New Assessment Calendar",
                new Page.GetByTextOptions().setExact(false));
        this.searchInput = page.locator(
                "input[placeholder='Search']:not([aria-label='multiselect-search']):visible");
        this.resetButton = page.locator("button.reset");
        this.startDateFilter = page.locator("#startDateID");
        this.endDateFilter = page.locator("#endDateID");

        filters.put(COL_NAME, page.locator("ng-multiselect-dropdown[name='selectedAssessments']"));
        filters.put(COL_MODEL,
                page.locator("ng-multiselect-dropdown[name='selectedMemberCategories']"));
        filters.put(COL_VENDOR, page.locator("ng-multiselect-dropdown[name='selectedMembers']"));
        filters.put(COL_PERIODICITY,
                page.locator("ng-multiselect-dropdown[name='selectedPeriodicity']"));
    }

    // ------------------------------------------------------------------
    // Page state
    // ------------------------------------------------------------------

    @Step("Wait for the Assessment Calendar page")
    public AssessmentCalendarPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        createButton.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        waitForRowsToLoad();
        return this;
    }

    /**
     * Waits for the grid to be populated.
     *
     * The controls render before the rows arrive. Bounded and non-fatal, because an empty grid
     * is a legitimate outcome once a filter excludes everything.
     */
    private void waitForRowsToLoad() {
        for (int i = 0; i < 40 && rows.count() == 0; i++) {
            page.waitForTimeout(500);
        }
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on the Assessment "
                            + "Calendar.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && createButton.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    public boolean isCreateOffered() {
        return createButton.count() > 0 && createButton.first().isVisible();
    }

    @Step("Click Create New Assessment Calendar")
    public CreateAssessmentCalendarPage openCreateAssessment() {
        assertSessionAlive();
        Interactions.click(page, createButton.last());
        return new CreateAssessmentCalendarPage(page).waitUntilLoaded();
    }

    // ------------------------------------------------------------------
    // Filters and search
    // ------------------------------------------------------------------

    public List<String> getFilterNames() {
        return List.copyOf(filters.keySet());
    }

    @Step("Search the calendar for: {term}")
    public AssessmentCalendarPage search(String term) {
        Interactions.fill(page, searchInput, term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        page.waitForTimeout(1000);
        return this;
    }

    public String getSearchValue() {
        return searchInput.count() == 0 ? "" : searchInput.first().inputValue();
    }

    @Step("Filter {filterName} by {value}")
    public AssessmentCalendarPage applyFilter(String filterName, String value) {
        Locator dropdown = filters.get(filterName);
        if (dropdown == null) {
            throw new IllegalArgumentException(
                    "No such filter: '" + filterName + "'. Offered: " + getFilterNames());
        }
        MultiSelectDropdown.select(dropdown.first(), value, filterName);
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    public int getSelectedChipCount(String filterName) {
        Locator dropdown = filters.get(filterName);
        return dropdown == null ? 0 : dropdown.first().locator(".selected-item").count();
    }

    public boolean hasAnyFilterApplied() {
        return filters.keySet().stream().anyMatch(f -> getSelectedChipCount(f) > 0);
    }

    @Step("Click Reset")
    public AssessmentCalendarPage reset() {
        Interactions.click(page, resetButton.first());
        waitForNetworkIdle();
        waitForLoadingToFinish();
        page.waitForTimeout(1000);
        return this;
    }

    public boolean isResetOffered() {
        return resetButton.count() > 0 && resetButton.first().isVisible();
    }

    public String getStartDateFilterValue() {
        return startDateFilter.count() == 0 ? "" : startDateFilter.first().inputValue();
    }

    public String getEndDateFilterValue() {
        return endDateFilter.count() == 0 ? "" : endDateFilter.first().inputValue();
    }

    // ------------------------------------------------------------------
    // Grid
    // ------------------------------------------------------------------

    public int getRowCount() {
        return rows.count();
    }

    /** Every displayed row, keyed by column heading. */
    public List<Map<String, String>> getDisplayedRows() {
        List<Map<String, String>> result = new ArrayList<>();
        int count = rows.count();
        for (int i = 0; i < count; i++) {
            result.add(readRow(rows.nth(i)));
        }
        return result;
    }

    /**
     * Reads one row.
     *
     * The Assessment Name and Vendor cells hold a {@code <label title="...">} whose visible text
     * is ellipsis-truncated, so the title is preferred; the remaining cells are plain text.
     */
    private Map<String, String> readRow(Locator row) {
        Locator cells = row.locator("td");
        Map<String, String> values = new LinkedHashMap<>();
        values.put(COL_NAME, cellValue(cells, 1));
        values.put(COL_TYPE, cellValue(cells, 2));
        values.put(COL_MODEL, cellValue(cells, 3));
        values.put(COL_VENDOR, cellValue(cells, 4));
        values.put(COL_START, cellValue(cells, 5));
        values.put(COL_END, cellValue(cells, 6));
        values.put(COL_PERIODICITY, cellValue(cells, 7));
        values.put(COL_STATUS, cellValue(cells, 8));
        return values;
    }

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

    /**
     * Finds the row where EVERY supplied field matches — the full-row match.
     *
     * Dates are compared as dates, not strings, so a difference in padding cannot cause a
     * false miss. Any argument passed as null is not compared.
     *
     * @return the row index, or -1 when no single row satisfies all of them
     */
    public int findRow(String assessmentName, String vendorName, String startDate,
                       String endDate, String periodicity) {
        List<Map<String, String>> displayed = getDisplayedRows();
        for (int i = 0; i < displayed.size(); i++) {
            Map<String, String> row = displayed.get(i);
            if (matches(row.get(COL_NAME), assessmentName)
                    && matches(row.get(COL_VENDOR), vendorName)
                    && matchesDate(row.get(COL_START), startDate)
                    && matchesDate(row.get(COL_END), endDate)
                    && matches(row.get(COL_PERIODICITY), periodicity)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matches(String actual, String expected) {
        return expected == null
                || normalise(actual).equalsIgnoreCase(normalise(expected));
    }

    private static boolean matchesDate(String actual, String expected) {
        return expected == null || DateUtils.isSameDate(actual, expected);
    }

    /** The full-row match as a map, or null when no row matches. */
    public Map<String, String> findRowValues(String assessmentName, String vendorName,
                                             String startDate, String endDate,
                                             String periodicity) {
        int index = findRow(assessmentName, vendorName, startDate, endDate, periodicity);
        return index < 0 ? null : readRow(rows.nth(index));
    }

    /** The status of the fully matched row, or "" when it is not present. */
    public String getStatusOf(String assessmentName, String vendorName, String startDate,
                              String endDate, String periodicity) {
        Map<String, String> row =
                findRowValues(assessmentName, vendorName, startDate, endDate, periodicity);
        return row == null ? "" : row.get(COL_STATUS);
    }

    /**
     * Opens the Update Status dialog for the fully matched row.
     *
     * @throws IllegalStateException when the row is absent, or when the application has disabled
     *                               its Update Status icon — reported here rather than as a
     *                               click that silently does nothing
     */
    @Step("Open Update Status for the matched assessment")
    public UpdateAssessmentStatusDialog openUpdateStatus(String assessmentName, String vendorName,
                                                         String startDate, String endDate,
                                                         String periodicity) {
        int index = findRow(assessmentName, vendorName, startDate, endDate, periodicity);
        if (index < 0) {
            throw new IllegalStateException(
                    "No single row matches all of name='" + assessmentName + "', vendor='"
                            + vendorName + "', start=" + startDate + ", end=" + endDate
                            + ", periodicity='" + periodicity + "'. Rows on screen: "
                            + getDisplayedRows());
        }
        Locator icon = rows.nth(index).locator("img[title='" + ICON_UPDATE_STATUS + "']").first();
        if (icon.count() == 0) {
            throw new IllegalStateException(
                    "The matched assessment offers no Update Status icon.");
        }
        if (isIconDisabled(icon)) {
            throw new IllegalStateException(
                    "The Update Status icon is disabled for the matched assessment (status is '"
                            + readRow(rows.nth(index)).get(COL_STATUS) + "'). The application "
                            + "does not permit updating it from here.");
        }
        Interactions.click(page, icon);
        return new UpdateAssessmentStatusDialog(page).waitUntilVisible();
    }

    /**
     * True when an action icon is disabled.
     *
     * The application disables icons with the CSS class {@code disable} rather than the disabled
     * attribute, so Playwright reports them as perfectly clickable and a test that just clicks
     * would wait out its timeout on a control that was never going to respond.
     */
    private boolean isIconDisabled(Locator icon) {
        String classes = icon.getAttribute("class");
        return classes != null && classes.contains("disable");
    }

    public boolean isUpdateStatusEnabled(String assessmentName, String vendorName,
                                         String startDate, String endDate, String periodicity) {
        int index = findRow(assessmentName, vendorName, startDate, endDate, periodicity);
        if (index < 0) {
            return false;
        }
        Locator icon = rows.nth(index).locator("img[title='" + ICON_UPDATE_STATUS + "']").first();
        return icon.count() > 0 && !isIconDisabled(icon);
    }

    /** The action icons offered on the matched row, by title. */
    public List<String> getActionIcons(String assessmentName, String vendorName,
                                       String startDate, String endDate, String periodicity) {
        int index = findRow(assessmentName, vendorName, startDate, endDate, periodicity);
        if (index < 0) {
            return List.of();
        }
        List<String> titles = new ArrayList<>();
        Locator icons = rows.nth(index).locator("img[title]");
        for (int i = 0; i < icons.count(); i++) {
            titles.add(icons.nth(i).getAttribute("title"));
        }
        return titles;
    }

    // ------------------------------------------------------------------
    // Result popup
    // ------------------------------------------------------------------

    private Locator resultPopup() {
        return page.locator(".save-container:visible, .error-container:visible").first();
    }

    public boolean isAlertShowing() {
        Locator popup = resultPopup();
        return popup.count() > 0 && popup.isVisible();
    }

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
    public AssessmentCalendarPage dismissAlertIfPresent() {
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
