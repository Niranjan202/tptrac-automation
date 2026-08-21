package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddVendorUserDialog;
import com.framework.pages.auditor.components.AlertDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * TPTrac Auditor "Vendor User Management", served at /MOuser.
 *
 * Reached from User Management via its "Vendor User Management" button; the two screens
 * toggle back and forth. Vendor users are separate records from auditor users — they live in
 * {@code vendor.UserMaster} rather than {@code auditor.UserMaster}, which is why this is its
 * own page object rather than a mode of {@link UserManagementPage}.
 *
 * Grid columns: [checkbox] | Name | User Id | Deployment model | Vendor | Status
 *
 * Locators verified against the live DOM.
 */
public class VendorUserManagementPage extends BasePage {

    private static final String PATH = "/MOuser";
    public static final String HEADING = "Vendor User Management";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator addNewVendorUserButton;
    private final Locator userManagementButton;
    private final Locator searchInput;
    private final Locator deactivateUsersButton;
    private final Locator activateUsersButton;
    private final Locator exportToExcelButton;
    private final Locator grid;
    private final Locator gridRows;

    public VendorUserManagementPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.addNewVendorUserButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add New Vendor User"));
        this.userManagementButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("User Management"));
        this.deactivateUsersButton = page.locator("button.deactivate-users");
        this.activateUsersButton = page.locator("button.activate-users");
        this.exportToExcelButton = page.locator("button.exportToExcel");
        this.searchInput = page.locator("input.searchText");

        this.grid = page.locator("table.landing-header");
        this.gridRows = grid.locator("tbody tr");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the Vendor User Management page")
    public VendorUserManagementPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(addNewVendorUserButton.first());
        waitForGridToPopulate();
        return this;
    }

    /**
     * Waits for the grid to fetch its rows. The toolbar renders before the data arrives, so
     * an immediate read sees an empty grid and a test concludes "no results" while the
     * request is still in flight.
     */
    private void waitForGridToPopulate() {
        try {
            gridRows.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.ATTACHED)
                    .setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // A genuinely empty grid is legitimate — a filtered view can have no rows.
        }
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on Vendor User Management.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(addNewVendorUserButton);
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

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Click Add New Vendor User")
    public AddVendorUserDialog openAddVendorUserDialog() {
        assertSessionAlive();
        click(addNewVendorUserButton.first());
        return new AddVendorUserDialog(page).waitUntilVisible();
    }

    /** Returns to the auditor User Management screen. */
    @Step("Go back to User Management")
    public UserManagementPage openUserManagement() {
        click(userManagementButton.first());
        return new UserManagementPage(page).waitUntilLoaded();
    }

    /**
     * Searches the grid. Presses Enter because this application's grids re-query on the
     * keypress rather than filtering as you type.
     */
    @Step("Search vendor users for: {term}")
    public VendorUserManagementPage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the vendor user search")
    public VendorUserManagementPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    // ------------------------------------------------------------------
    // Grid — [checkbox] | Name | User Id | Deployment model | Vendor | Status
    // ------------------------------------------------------------------

    public int getRowCount() {
        return gridRows.count();
    }

    public List<String> getDisplayedNames() {
        return columnValues(2);
    }

    public List<String> getDisplayedUserIds() {
        return columnValues(3);
    }

    private List<String> columnValues(int nthChild) {
        return gridRows.locator("td:nth-child(" + nthChild + ")").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasVendorUser(String userId) {
        return getDisplayedUserIds().stream().anyMatch(id -> id.equalsIgnoreCase(userId));
    }

    /** How many rows carry exactly this user id — the evidence for duplicate rejection. */
    public long countVendorUsersNamed(String userId) {
        return getDisplayedUserIds().stream()
                .filter(id -> id.equalsIgnoreCase(userId))
                .count();
    }

    public String getDeploymentModelFor(String userId) {
        return cellFor(userId, 4);
    }

    public String getVendorFor(String userId) {
        return cellFor(userId, 5);
    }

    public String getStatusFor(String userId) {
        return cellFor(userId, 6);
    }

    private String cellFor(String userId, int nthChild) {
        List<String> ids = getDisplayedUserIds();
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).equalsIgnoreCase(userId)) {
                return gridRows.nth(i).locator("td:nth-child(" + nthChild + ")").textContent().trim();
            }
        }
        return null;
    }

    public boolean isEmpty() {
        return getRowCount() == 0;
    }

    public List<String> getGridHeaders() {
        return grid.locator("th").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    // ------------------------------------------------------------------
    // Toolbar state
    // ------------------------------------------------------------------

    public boolean isAddNewVendorUserVisible() {
        return isPresentAndVisible(addNewVendorUserButton);
    }

    public boolean isUserManagementVisible() {
        return isPresentAndVisible(userManagementButton);
    }

    public boolean isSearchVisible() {
        return isPresentAndVisible(searchInput);
    }

    public boolean isExportToExcelVisible() {
        return isPresentAndVisible(exportToExcelButton);
    }

    public boolean isDeactivateUsersVisible() {
        return isPresentAndVisible(deactivateUsersButton);
    }

    public boolean isActivateUsersVisible() {
        return isPresentAndVisible(activateUsersButton);
    }

    // ------------------------------------------------------------------
    // Result popup
    // ------------------------------------------------------------------

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    /**
     * The result popup, covering BOTH containers this application uses: {@code .save-container}
     * for success and {@code .error-container} for failure. Matching only one reports "no
     * message" for exactly half of all outcomes.
     */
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

    /** Clicks OK / dismisses whatever popup is on screen; no-op when there is none. */
    @Step("Dismiss the result popup")
    public VendorUserManagementPage dismissAlertIfPresent() {
        for (int i = 0; i < 3; i++) {
            Locator popup = resultPopup();
            if (popup.count() == 0 || !popup.isVisible()) {
                break;
            }
            Locator ok = popup.locator("button.alrt-btn:visible").first();
            if (ok.count() > 0) {
                click(ok);
            } else {
                // Bounded: the popup can close itself between the count check and the click,
                // and a default-timeout click then waits 30 seconds for an element that has
                // gone. Its disappearance is the outcome we wanted, so a timeout is not a
                // failure here.
                Locator close = popup.locator("button.close:visible").first();
                if (close.count() > 0) {
                    try {
                        close.click(new Locator.ClickOptions().setTimeout(5000));
                    } catch (com.microsoft.playwright.TimeoutError e) {
                        // Already gone.
                    }
                }
                break;
            }
        }
        closeDialogIfStillOpen();
        return this;
    }

    /**
     * Closes a dialog left open by a previous step and waits for its backdrop to clear.
     *
     * This is what stops ONE stuck dialog failing an entire class. With a browser shared per
     * method, an abandoned modal keeps its backdrop over the page and every following click
     * is intercepted — a single root cause then reports as a dozen unrelated failures.
     *
     * A backdrop that refuses to clear is logged rather than thrown: by this point the test's
     * own assertion has already run, and turning cleanup into an exception replaces a real
     * result with a misleading one.
     */
    private void closeDialogIfStillOpen() {
        Locator dialog = page.locator("#frameworkModal");
        if (dialog.count() > 0 && dialog.first().isVisible()) {
            Locator cancel = dialog.locator("button.modalbuttoncancel:visible").first();
            if (cancel.count() > 0) {
                try {
                    cancel.click(new Locator.ClickOptions().setTimeout(5000));
                } catch (com.microsoft.playwright.TimeoutError e) {
                    // The dialog closed itself between the check and the click.
                }
            }
        }
        try {
            waitForOverlaysToClear();
        } catch (RuntimeException e) {
            System.out.println("Warning: an overlay did not clear on this page — "
                    + e.getMessage());
        }
    }
}
