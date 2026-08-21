package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddVendorWizard;
import com.framework.pages.auditor.components.AlertDialog;
import com.framework.pages.auditor.components.EditVendorDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.pages.auditor.components.VendorDetailsView;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * TPTrac Auditor "Vendor Management" screen, served at /Member.
 *
 * Grid columns: # | Vendor Name | Deployment model | Onboarding Status | Vendor Status |
 *               View Details | Action
 *
 * The Action column holds two icons per row — a view (eye) and an edit (pencil).
 *
 * LOCATOR NOTE: the wizard locators were taken from the live DOM, but the grid's action
 * icons and the search controls were modelled from screenshots only. They are therefore
 * the least certain part of this page and should be confirmed against the real markup.
 */
public class VendorManagementPage extends BasePage {

    private static final String PATH = "/Member";
    public static final String HEADING = "Vendor Management";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator addNewVendorButton;
    private final Locator deploymentModelManagementButton;
    private final Locator searchInput;
    private final Locator searchFilterDropdown;
    private final Locator grid;
    private final Locator gridRows;

    public VendorManagementPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.addNewVendorButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add New Vendor"));
        this.deploymentModelManagementButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Deployment model Management"));

        // Scoped by class: the search-scope dropdown contains its own input with the same
        // "Search" placeholder, so an unscoped placeholder lookup matches more than one.
        this.searchInput = page.locator("input.searchText");
        this.searchFilterDropdown = page.locator("ng-multiselect-dropdown.member-name");

        this.grid = page.locator("table.landing-header");
        this.gridRows = grid.locator("tbody tr");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the Vendor Management page")
    public VendorManagementPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(addNewVendorButton.first());
        waitForGridToPopulate();
        return this;
    }

    /**
     * Waits for the grid to fetch its rows. The toolbar renders before the row data arrives,
     * so an immediate read sees an empty grid and a test concludes "no results" while the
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
                    "TPTrac returned 'Invalid session, please re-login.' while on Vendor Management.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(addNewVendorButton);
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

    @Step("Click Add New Vendor")
    public AddVendorWizard openAddVendorWizard() {
        assertSessionAlive();
        click(addNewVendorButton.first());
        return new AddVendorWizard(page).waitUntilVisible();
    }

    @Step("Click Deployment model Management")
    public DeploymentModelPage openDeploymentModelManagement() {
        assertSessionAlive();
        click(deploymentModelManagementButton.first());
        return new DeploymentModelPage(page).waitUntilLoaded();
    }

    /**
     * Searches the grid. Presses Enter because this app's grids re-query on the keypress
     * rather than filtering as you type — without it the "results" are the unfiltered list.
     */
    @Step("Search vendors for: {term}")
    public VendorManagementPage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the vendor search")
    public VendorManagementPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    /** Opens the edit (pencil) dialog for a vendor. */
    @Step("Edit vendor {vendorName}")
    public EditVendorDialog openEdit(String vendorName) {
        int index = indexOf(vendorName);
        if (index < 0) {
            throw new IllegalStateException(
                    "Cannot edit '" + vendorName + "': it is not listed. Rows: " + getDisplayedVendorNames());
        }
        // The Action cell holds two icons; they are distinguished by their alt text.
        Locator editIcon = gridRows.nth(index).locator("img[alt='Edit']").first();
        click(editIcon);
        return new EditVendorDialog(page).waitUntilVisible();
    }

    /** Opens the view (eye) panel for a vendor. */
    @Step("View vendor {vendorName}")
    public VendorDetailsView openView(String vendorName) {
        int index = indexOf(vendorName);
        if (index < 0) {
            throw new IllegalStateException(
                    "Cannot view '" + vendorName + "': it is not listed. Rows: " + getDisplayedVendorNames());
        }
        // alt='View' is the Action-column icon that opens #viewVendorProfile. Note the
        // separate "View Details" column carries alt='View Details' and goes elsewhere.
        Locator viewIcon = gridRows.nth(index).locator("img[alt='View']").first();
        click(viewIcon);
        return new VendorDetailsView(page).waitUntilVisible();
    }

    // ------------------------------------------------------------------
    // Grid queries
    // ------------------------------------------------------------------

    public int getRowCount() {
        return gridRows.count();
    }

    public List<String> getDisplayedVendorNames() {
        return gridRows.locator("td:nth-child(2)").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasVendor(String name) {
        return getDisplayedVendorNames().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    /**
     * How many rows carry exactly this vendor name.
     *
     * The reliable way to test duplicate rejection: if a second creation attempt is refused
     * the count stays at 1, and if it is wrongly accepted the count becomes 2. That holds
     * regardless of whether the application signals the refusal with a popup, an inline
     * message, or by silently doing nothing.
     */
    public long countVendorsNamed(String name) {
        return getDisplayedVendorNames().stream()
                .filter(n -> n.equalsIgnoreCase(name))
                .count();
    }

    public String getDeploymentModelFor(String vendorName) {
        return cellFor(vendorName, 3);
    }

    public String getOnboardingStatusFor(String vendorName) {
        return cellFor(vendorName, 4);
    }

    public String getVendorStatusFor(String vendorName) {
        return cellFor(vendorName, 5);
    }

    private String cellFor(String vendorName, int nthChild) {
        int index = indexOf(vendorName);
        return index < 0 ? null
                : gridRows.nth(index).locator("td:nth-child(" + nthChild + ")").textContent().trim();
    }

    private int indexOf(String vendorName) {
        List<String> names = getDisplayedVendorNames();
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).equalsIgnoreCase(vendorName)) {
                return i;
            }
        }
        return -1;
    }

    public boolean isEmpty() {
        return getRowCount() == 0;
    }

    // ------------------------------------------------------------------
    // Toolbar state
    // ------------------------------------------------------------------

    public boolean isAddNewVendorVisible() {
        return isPresentAndVisible(addNewVendorButton);
    }

    public boolean isDeploymentModelManagementVisible() {
        return isPresentAndVisible(deploymentModelManagementButton);
    }

    public boolean isSearchVisible() {
        return isPresentAndVisible(searchInput);
    }

    public boolean isSearchFilterVisible() {
        return isPresentAndVisible(searchFilterDropdown);
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    /**
     * The text of the alert currently on screen, or "" when there is none.
     *
     * Read BEFORE dismissing, so a failed save can report what the application actually said
     * instead of leaving the test to guess. "Could not create the vendor" is far less useful
     * than the app's own reason for refusing.
     */
    public String readAlertTextIfPresent() {
        Locator alert = page.locator(".error-container");
        if (alert.count() == 0 || !alert.first().isVisible()) {
            return "";
        }
        return alert.first().innerText().replaceAll("\\s+", " ").trim();
    }

    /**
     * Clears whatever the app left on screen after a save: a confirmation, a success alert,
     * and the wizard itself.
     *
     * Loops because these stack — a save can raise the "Not Rated" confirmation and then a
     * success popup, and dismissing only the first leaves the second holding the backdrop.
     * The wizard is closed last if it is somehow still open, because its backdrop blocks
     * every subsequent click and turns one stuck dialog into a whole failed class.
     */
    public VendorManagementPage dismissAlertIfPresent() {
        AlertDialog dialog = new AlertDialog(page);
        for (int i = 0; i < 3 && dialog.isVisible(); i++) {
            dialog.dismiss();
        }
        closeWizardIfStillOpen();
        waitForOverlaysToClear();
        return this;
    }

    /**
     * Cancels a wizard the app failed to close, so its backdrop cannot block the next action.
     *
     * Waits for the spinner FIRST, then re-checks. Two reasons, and the order matters:
     * a save still in flight holds the spinner overlay, which intercepts pointer events and
     * would make the Cancel click retry for its whole timeout; and once the save finishes the
     * app usually closes the wizard itself, so there is normally nothing left to cancel.
     * Cancelling mid-save would also risk discarding the very record just submitted.
     */
    private void closeWizardIfStillOpen() {
        waitForLoadingToFinish();

        Locator wizard = page.locator("#frameworkModal");
        if (wizard.count() == 0 || !wizard.first().isVisible()) {
            return;
        }
        Locator cancel = wizard.locator("button.modalbuttoncancel:visible");
        if (cancel.count() == 0) {
            return;
        }
        try {
            // Bounded, because this is a RACE: the check above can see the button a moment
            // before the application closes the wizard on its own, and a default-timeout
            // click would then wait 30 seconds for an element that has gone. The button
            // vanishing is the outcome we wanted anyway, so a timeout here is not a failure.
            cancel.first().click(new Locator.ClickOptions().setTimeout(5000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // Wizard closed itself. If an overlay really is stuck, the caller's
            // waitForOverlaysToClear() reports it with a far clearer message than this would.
        }
    }
}
