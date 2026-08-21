package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddSectionDialog;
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
 * TPTrac Auditor "Section Management", served at /questionnaire-section.
 *
 * Reached from the Questionnaire Library; the two screens toggle back and forth.
 *
 * Grid columns: # | Section | Question Count | Action (a delete icon)
 *
 * THE DELETE ICON IS DISABLED for any section that has questions — it carries the
 * {@code disable-img} class rather than the {@code disabled} attribute, so Playwright still
 * reports it clickable. {@link #isDeleteEnabledFor} reads the class, which is the only
 * reliable signal.
 *
 * Deletion through the UI is a SOFT delete: the row gains {@code IsDeleted = 1} in
 * master.QuestionnaireSection rather than disappearing, which is why cleanup hard-deletes.
 */
public class SectionManagementPage extends BasePage {

    private static final String PATH = "/questionnaire-section";
    public static final String HEADING = "Section Management";

    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator addNewSectionButton;
    private final Locator questionnaireLibraryButton;
    private final Locator searchInput;
    private final Locator detailsSectionName;
    private final Locator detailsSectionCode;
    private final Locator saveButton;
    private final Locator grid;
    private final Locator gridRows;

    public SectionManagementPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.addNewSectionButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Add New Section"));
        this.questionnaireLibraryButton = page.locator("button.dashboardthemebutton")
                .filter(new Locator.FilterOptions().setHasText("Questionnaire Library"));
        this.searchInput = page.locator("input.searchText");

        // The Section Details panel shares its form-control names with the Add dialog, so
        // these are scoped OUTSIDE the modal to avoid matching both.
        this.detailsSectionName =
                page.locator("input[formcontrolname='sectionName']:not(#myAddSection input)");
        this.detailsSectionCode =
                page.locator("input[formcontrolname='sectionCode']:not(#myAddSection input)");
        this.saveButton = page.locator("button.btn-primary")
                .filter(new Locator.FilterOptions().setHasText("Save"));

        this.grid = page.locator("table.cardtbl");
        this.gridRows = grid.locator("tbody tr");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the Section Management page")
    public SectionManagementPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(addNewSectionButton.first());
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
                    "TPTrac returned 'Invalid session, please re-login.' on Section Management.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH)
                && !sessionDialog.isShowing()
                && isPresentAndVisible(addNewSectionButton);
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

    @Step("Click Add New Section")
    public AddSectionDialog openAddSectionDialog() {
        assertSessionAlive();
        click(addNewSectionButton.first());
        return new AddSectionDialog(page).waitUntilVisible();
    }

    /** Creates a section and clears the resulting popup. */
    @Step("Create section {name}")
    public SectionManagementPage createSection(String name, String code) {
        openAddSectionDialog().addSection(name, code);
        dismissAlertIfPresent();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Go back to the Questionnaire Library")
    public QuestionnaireLibraryPage openQuestionnaireLibrary() {
        click(questionnaireLibraryButton.first());
        return new QuestionnaireLibraryPage(page).waitUntilLoaded();
    }

    /**
     * Searches the grid. Presses Enter because this application's grids re-query on the
     * keypress rather than filtering as you type.
     */
    @Step("Search sections for: {term}")
    public SectionManagementPage search(String term) {
        clearAndFill(searchInput.first(), term);
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Clear the section search")
    public SectionManagementPage clearSearch() {
        clearAndFill(searchInput.first(), "");
        searchInput.first().press("Enter");
        waitForNetworkIdle();
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Deletes a section by name, confirming the prompt the application raises.
     *
     * The confirmation must be WAITED for: probing whether the Yes button exists immediately
     * after the click always sees zero, because the dialog has not rendered yet.
     */
    @Step("Delete section {name}")
    public SectionManagementPage deleteSection(String name) {
        Locator deleteIcon = deleteIconFor(name);
        if (deleteIcon == null) {
            throw new IllegalStateException(
                    "Cannot delete '" + name + "': it is not listed. Sections shown: "
                            + getDisplayedSectionNames());
        }
        if (!isDeleteEnabledFor(name)) {
            throw new IllegalStateException(
                    "The Delete icon for '" + name + "' is disabled — the application blocks "
                            + "removing a section that still has questions assigned.");
        }
        click(deleteIcon);
        confirmDeletion();
        dismissAlertIfPresent();
        waitForLoadingToFinish();
        return this;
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
            return; // some builds delete without confirming
        }
        click(yes.first());
    }

    // ------------------------------------------------------------------
    // Grid — # | Section | Question Count | Action
    // ------------------------------------------------------------------

    public int getRowCount() {
        return gridRows.count();
    }

    public List<String> getDisplayedSectionNames() {
        return gridRows.locator("td:nth-child(2)").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasSection(String name) {
        return getDisplayedSectionNames().stream().anyMatch(n -> n.equalsIgnoreCase(name));
    }

    /** How many rows carry exactly this name — the evidence for duplicate rejection. */
    public long countSectionsNamed(String name) {
        return getDisplayedSectionNames().stream()
                .filter(n -> n.equalsIgnoreCase(name))
                .count();
    }

    /** Question count shown for a section, or -1 when it is not listed. */
    public int getQuestionCountFor(String name) {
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
     * True when the row's Delete icon is usable.
     *
     * The application marks it with the {@code disable-img} class instead of disabling the
     * control, so Playwright reports it clickable either way — reading the class is the only
     * reliable signal, and clicking a disabled icon silently does nothing.
     */
    public boolean isDeleteEnabledFor(String name) {
        Locator icon = deleteIconFor(name);
        if (icon == null) {
            return false;
        }
        String classes = icon.getAttribute("class");
        return classes == null || !classes.contains("disable-img");
    }

    private Locator deleteIconFor(String name) {
        int index = indexOf(name);
        if (index < 0) {
            return null;
        }
        Locator icon = gridRows.nth(index).locator("img[alt='delete']");
        return icon.count() > 0 ? icon.first() : null;
    }

    private int indexOf(String name) {
        List<String> names = getDisplayedSectionNames();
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

    public List<String> getGridHeaders() {
        return grid.locator("th").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    // ------------------------------------------------------------------
    // Toolbar and details panel
    // ------------------------------------------------------------------

    public boolean isAddNewSectionVisible() {
        return isPresentAndVisible(addNewSectionButton);
    }

    public boolean isQuestionnaireLibraryVisible() {
        return isPresentAndVisible(questionnaireLibraryButton);
    }

    public boolean isSearchVisible() {
        return isPresentAndVisible(searchInput);
    }

    public boolean isSaveVisible() {
        return isPresentAndVisible(saveButton);
    }

    /** The Section Name shown in the details panel, or "" when nothing is selected. */
    public String getDetailsSectionName() {
        return detailsSectionName.count() == 0 ? "" : detailsSectionName.first().inputValue();
    }

    public String getDetailsSectionCode() {
        return detailsSectionCode.count() == 0 ? "" : detailsSectionCode.first().inputValue();
    }

    // ------------------------------------------------------------------
    // Result popup
    // ------------------------------------------------------------------

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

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
    public SectionManagementPage dismissAlertIfPresent() {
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
        closeDialogIfStillOpen();
        return this;
    }

    /**
     * Closes a dialog left open by a previous step and waits for its backdrop to clear.
     *
     * This is what stops ONE stuck dialog failing an entire class: with a browser shared
     * across methods, an abandoned modal keeps its backdrop over the page and every following
     * click is intercepted. A backdrop that refuses to clear is logged rather than thrown,
     * because by then the test's own assertion has already produced a real result.
     */
    private void closeDialogIfStillOpen() {
        Locator dialog = page.locator("#myAddSection");
        if (dialog.count() > 0 && dialog.first().isVisible()) {
            // Tolerant: the dialog can close itself between the check and the click.
            com.framework.utils.Interactions.clickIfActionable(
                    page, dialog.locator("button#dataDismiss").first(), 5000);
        }
        try {
            waitForOverlaysToClear();
        } catch (RuntimeException e) {
            System.out.println("Warning: an overlay did not clear — " + e.getMessage());
        }
    }
}
