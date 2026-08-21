package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddUserDialog;
import com.framework.pages.auditor.components.AlertDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

import java.util.List;

/**
 * TPTrac Auditor "User Management" screen, served at /User.
 *
 * Locators come from the live DOM:
 *   grid            table.landing-header.assmntlistble
 *   columns         [checkbox] | Name | User Id | User Role | Status
 *   Add New User    button.dashboardthemebutton (by text)
 *   Deactivate      button.deactivate-users
 *   Activate        button.activate-users
 *   Export          button.exportToExcel
 *   search          input.form-control.float-right[placeholder='Search']
 *
 * The search box is scoped by class on purpose: the role dropdown inside the Add User modal
 * contains its own input with placeholder "Search", so an unscoped placeholder lookup matches
 * more than one element.
 */
public class UserManagementPage extends BasePage {

    private static final String PATH = "/User";
    public static final String HEADING = "User Management";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator addNewUserButton;
    private final Locator vendorUserManagementButton;
    private final Locator searchInput;
    private final Locator exportToExcelButton;
    private final Locator deactivateUsersButton;
    private final Locator activateUsersButton;
    private final Locator grid;
    private final Locator gridRows;

    public UserManagementPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.addNewUserButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add New User"));
        this.vendorUserManagementButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Vendor User Management"));
        this.exportToExcelButton = page.locator("button.exportToExcel");
        this.deactivateUsersButton = page.locator("button.deactivate-users");
        this.activateUsersButton = page.locator("button.activate-users");
        this.searchInput = page.locator("input.form-control.float-right[placeholder='Search']");

        // The page holds several tables (nav dropdowns are tables too); the grid is the
        // one carrying the User Id column header.
        this.grid = page.locator("table.landing-header");
        this.gridRows = grid.locator("tbody tr");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the User Management page")
    public UserManagementPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(addNewUserButton.first());
        return this;
    }

    /**
     * Fails fast with a distinct exception when the app has shown the session-expiry popup.
     *
     * Without this the next action times out against a modal backdrop and reports a
     * misleading "element not visible" error, which is what made the first run look like a
     * locator problem when the session had actually dropped.
     */
    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' The test cannot continue "
                            + "on this session; it will be retried from a fresh login.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(addNewUserButton);
    }

    /** The "User Management" title in the page banner. */
    public String getHeading() {
        return page.getByText(HEADING, new Page.GetByTextOptions().setExact(true))
                .first().textContent().trim();
    }

    public boolean isHeadingDisplayed() {
        Locator h = page.getByText(HEADING, new Page.GetByTextOptions().setExact(true));
        return h.count() > 0 && h.first().isVisible();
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

    /**
     * Opens Vendor User Management, the sibling screen for vendor-side users.
     *
     * Lives here rather than in the vendor-user test so any future test can reach that screen
     * the same way, instead of each re-locating the button.
     */
    @Step("Click Vendor User Management")
    public VendorUserManagementPage openVendorUserManagement() {
        assertSessionAlive();
        click(vendorUserManagementButton.first());
        return new VendorUserManagementPage(page).waitUntilLoaded();
    }

    @Step("Click Add New User")
    public AddUserDialog openAddUserDialog() {
        assertSessionAlive();
        click(addNewUserButton.first());
        return new AddUserDialog(page).waitUntilVisible();
    }

    /**
     * Types into the grid search box and waits for the filtered result.
     *
     * The grid filters through a server call, so the spinner wait is what makes the
     * following assertion read the filtered rows rather than the pre-filter ones.
     */
    @Step("Search users for: {term}")
    public UserManagementPage search(String term) {
        clearAndFill(searchInput.first(), term);
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the user search")
    public UserManagementPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Log out of the application")
    public LoginPage logout() {
        waitForOverlaysToClear();
        navBar.logout();
        return new LoginPage(page);
    }

    // ------------------------------------------------------------------
    // Grid queries — columns are [checkbox] | Name | User Id | User Role | Status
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
        return gridRows.locator("td:nth-child(" + nthChild + ")")
                .allTextContents().stream()
                .map(String::trim)
                .toList();
    }

    public boolean hasUser(String userId) {
        return getDisplayedUserIds().stream().anyMatch(id -> id.equalsIgnoreCase(userId));
    }

    /** Role shown for a user in the grid, or null when the user is not listed. */
    public String getRoleFor(String userId) {
        return cellFor(userId, 4);
    }

    /** Status ("Active"/"Inactive") shown for a user, or null when not listed. */
    public String getStatusFor(String userId) {
        return cellFor(userId, 5);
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

    /** True when the grid is showing no data rows. */
    public boolean isEmpty() {
        return getRowCount() == 0;
    }

    // ------------------------------------------------------------------
    // Toolbar state
    // ------------------------------------------------------------------

    public boolean isAddNewUserVisible() {
        return isPresentAndVisible(addNewUserButton);
    }

    public boolean isVendorUserManagementVisible() {
        return isPresentAndVisible(vendorUserManagementButton);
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

    public boolean isSearchVisible() {
        return isPresentAndVisible(searchInput);
    }

    /** The shared success/failure popup, for flows that raise one. */
    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    /** Dismisses the success/failure popup if one is on screen; no-op otherwise. */
    public UserManagementPage dismissAlertIfPresent() {
        AlertDialog dialog = new AlertDialog(page);
        if (dialog.isVisible()) {
            dialog.dismiss();
        }
        waitForOverlaysToClear();
        return this;
    }
}
