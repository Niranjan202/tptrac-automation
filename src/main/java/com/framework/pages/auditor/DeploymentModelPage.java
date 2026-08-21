package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddDeploymentModelDialog;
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
 * TPTrac Auditor "Deployment model Management" screen, served at /Sector.
 *
 * The route and the Angular form-control names still say "Sector" because the feature was
 * relabelled "Deployment model" in the UI only. Data lives in {@code master.MemberCategories}.
 *
 * Grid columns: # | Deployment model | Vendor Count | Action
 *
 * The row Delete button is DISABLED whenever the model has vendors assigned to it — the
 * application will not let a model in use be removed. {@link #isDeleteEnabledFor} exposes
 * that so a test can assert the rule rather than trip over it.
 */
public class DeploymentModelPage extends BasePage {

    private static final String PATH = "/Sector";
    public static final String HEADING = "Deployment model Management";

    /** How long the outcome popup gets to appear after a delete is confirmed. */
    private static final int ALERT_WAIT_MS = 10000;

    /** Budget for the grid to drop a deleted row: 20 polls x 500ms. */
    private static final int GRID_REFRESH_POLLS = 20;
    private static final int GRID_REFRESH_INTERVAL_MS = 500;

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator addNewButton;
    private final Locator vendorManagementButton;
    private final Locator searchInput;
    private final Locator grid;
    private final Locator gridRows;
    private final Locator detailsName;
    private final Locator detailsCode;
    private final Locator saveButton;

    public DeploymentModelPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.addNewButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add New Deployment model"));
        this.vendorManagementButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Vendor Management"));
        this.searchInput = page.locator("input.searchText");

        this.grid = page.locator("table.landing-header");
        this.gridRows = grid.locator("tbody tr");

        this.detailsName = page.locator("input[formcontrolname='SectorName']");
        this.detailsCode = page.locator("input[formcontrolname='SectorCode1']");
        this.saveButton = page.locator("button.btn-primary")
                .filter(new Locator.FilterOptions().setHasText("Save"));
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the Deployment model Management page")
    public DeploymentModelPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(addNewButton.first());
        waitForGridToPopulate();
        return this;
    }

    /**
     * Waits for the grid to fetch its rows.
     *
     * The toolbar renders before the row data arrives, so a read taken as soon as the Add
     * button appears sees an empty grid and a test concludes "no results" when the request
     * is simply still in flight.
     */
    private void waitForGridToPopulate() {
        try {
            gridRows.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.ATTACHED)
                    .setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // A genuinely empty grid is a legitimate state — a filtered view can have no rows.
        }
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' while on Deployment model Management.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(addNewButton);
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

    @Step("Click Add New Deployment model")
    public AddDeploymentModelDialog openAddDialog() {
        assertSessionAlive();
        click(addNewButton.first());
        return new AddDeploymentModelDialog(page).waitUntilVisible();
    }

    @Step("Create deployment model {name} / {code}")
    public DeploymentModelPage createDeploymentModel(String name, String code) {
        openAddDialog().addDeploymentModel(name, code);
        dismissAlertIfPresent();
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Searches the grid.
     *
     * This box does NOT filter as you type — the grid only re-queries when Enter is pressed.
     * Without the keypress every "search" silently returns the unfiltered list, which makes a
     * "the result is present" assertion pass for the wrong reason.
     */
    @Step("Search deployment models for: {term}")
    public DeploymentModelPage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the deployment model search")
    public DeploymentModelPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Go back to Vendor Management")
    public VendorManagementPage openVendorManagement() {
        click(vendorManagementButton.first());
        return new VendorManagementPage(page).waitUntilLoaded();
    }

    /**
     * Deletes a deployment model by name, confirming the prompt the app raises.
     *
     * The confirmation must be WAITED for, not merely probed: checking whether the Yes button
     * exists immediately after the click always sees zero, because the dialog has not
     * rendered yet — the same trap that silently skipped the logout confirmation.
     */
    @Step("Delete deployment model {name}")
    public DeploymentModelPage deleteDeploymentModel(String name) {
        Locator deleteButton = deleteButtonFor(name);
        if (deleteButton == null) {
            throw new IllegalStateException(
                    "Cannot delete '" + name + "': it is not listed. Rows present: " + getDisplayedModelNames());
        }
        if (!deleteButton.isEnabled()) {
            throw new IllegalStateException(
                    "The Delete button for '" + name + "' is disabled — the application blocks "
                            + "removing a deployment model that still has vendors assigned to it.");
        }
        click(deleteButton);
        confirmDeletion();
        waitForDeletionToComplete(name);
        return this;
    }

    /**
     * Blocks until the delete has actually taken effect, rather than until the click was sent.
     *
     * The previous sequence dismissed a popup that had not appeared yet and returned
     * immediately, leaving the caller to read a grid the server had not refreshed. On a full run
     * that produced "'Deployment model B' is still listed after being deleted" — while the
     * screenshot captured moments later showed the row gone and the "Deleted successfully"
     * popup only then on screen. The assertion was right about what it saw and wrong about the
     * application.
     *
     * Waiting for the popup and then for the row to leave the grid closes that window. Both
     * waits are bounded and non-fatal: a build that deletes without announcing it still passes
     * here, and a delete that genuinely did not happen still fails at the caller's assertion,
     * which is where that verdict belongs.
     */
    private void waitForDeletionToComplete(String name) {
        waitForAlertToAppear();
        dismissAlertIfPresent();
        waitForLoadingToFinish();
        waitForRowToDisappear(name);
    }

    /** Waits briefly for the outcome popup. Its absence is not an error — some builds are silent. */
    private void waitForAlertToAppear() {
        try {
            page.locator(".error-container").first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(ALERT_WAIT_MS));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // No popup: fall through to the grid check, which is the real evidence anyway.
        }
    }

    /** Polls until the deleted name is out of the grid, or the budget runs out. */
    private void waitForRowToDisappear(String name) {
        for (int i = 0; i < GRID_REFRESH_POLLS && hasDeploymentModel(name); i++) {
            page.waitForTimeout(GRID_REFRESH_INTERVAL_MS);
        }
    }

    /** Confirms the Yes/No prompt shown before a deletion, if the app raises one. */
    private void confirmDeletion() {
        Locator yes = page.locator(".alrt-btn:visible")
                .filter(new Locator.FilterOptions().setHasText("Yes"));
        try {
            yes.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // Some builds delete without confirming; that is not an error.
            return;
        }
        click(yes.first());
    }

    /** Dismisses the success/failure popup if one is on screen; no-op otherwise. */
    public DeploymentModelPage dismissAlertIfPresent() {
        AlertDialog dialog = new AlertDialog(page);
        if (dialog.isVisible()) {
            dialog.dismiss();
        }
        waitForOverlaysToClear();
        return this;
    }

    // ------------------------------------------------------------------
    // Grid queries — columns are # | Deployment model | Vendor Count | Action
    // ------------------------------------------------------------------

    public int getRowCount() {
        return gridRows.count();
    }

    public List<String> getDisplayedModelNames() {
        return gridRows.locator("td:nth-child(2)").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasDeploymentModel(String name) {
        return getDisplayedModelNames().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    /** Vendor count shown for a model, or -1 when the model is not listed. */
    public int getVendorCountFor(String name) {
        int index = indexOf(name);
        if (index < 0) {
            return -1;
        }
        String value = gridRows.nth(index).locator("td:nth-child(3)").textContent().trim();
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * True when the row's Delete button is clickable. The application disables it for any
     * model that still has vendors assigned.
     */
    public boolean isDeleteEnabledFor(String name) {
        Locator button = deleteButtonFor(name);
        return button != null && button.isEnabled();
    }

    private Locator deleteButtonFor(String name) {
        int index = indexOf(name);
        if (index < 0) {
            return null;
        }
        Locator button = gridRows.nth(index).locator("button[title='Delete']");
        return button.count() > 0 ? button.first() : null;
    }

    private int indexOf(String name) {
        List<String> names = getDisplayedModelNames();
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }

    public boolean isEmpty() {
        return getRowCount() == 0;
    }

    // ------------------------------------------------------------------
    // Toolbar / details panel state
    // ------------------------------------------------------------------

    public boolean isAddNewVisible() {
        return isPresentAndVisible(addNewButton);
    }

    public boolean isVendorManagementVisible() {
        return isPresentAndVisible(vendorManagementButton);
    }

    public boolean isSearchVisible() {
        return isPresentAndVisible(searchInput);
    }

    public boolean isSaveVisible() {
        return isPresentAndVisible(saveButton);
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }
}
