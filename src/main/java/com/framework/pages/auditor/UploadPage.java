package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AlertDialog;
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
import java.util.List;

/**
 * The Upload screen, for ANY of its five tabs.
 *
 * One class serves all of them because the tabs share a layout: a hidden file input, a
 * primary submit button, Cancel, a Download Template File link, and a grid of previous
 * uploads (# | File Name | Status | Uploaded On | Action). Pick the tab with {@link UploadTab}:
 *
 * <pre>
 *   new UploadPage(page, UploadTab.RISK_TEMPLATE_QUESTIONNAIRE).open();
 *   new UploadPage(page, UploadTab.FRAMEWORK).open();
 * </pre>
 *
 * Locators avoid tab-specific wording on purpose. The submit button reads "Upload Framework"
 * on one tab and "Upload Questionnaire" on another, but every one carries {@code .btn-primary}
 * — keying off the class rather than the text is what lets a single class cover them all
 * without duplicating locators per tab.
 *
 * NO DELETE EXISTS on any tab: the grid's only row action is download, so uploads cannot be
 * removed through the UI and every successful upload is permanent.
 *
 * TAB-SPECIFIC FIELDS: the Framework tab additionally requires a "Framework Name" selection.
 * {@link #selectFrameworkName(String)} handles it and is a no-op elsewhere, so a caller
 * working with a simpler tab never has to care.
 */
public class UploadPage extends BasePage {

    /** Budget for the grid to stop changing before a row count is trusted: 12 x 250ms. */
    private static final int GRID_SETTLE_POLLS = 12;
    private static final int GRID_SETTLE_INTERVAL_MS = 250;

    private final UploadTab tab;
    private final NavBar navBar;
    private final SessionExpiredDialog sessionDialog;

    private final Locator fileInput;
    private final Locator submitButton;
    private final Locator cancelButton;
    private final Locator downloadTemplateLink;
    private final Locator noFileChosenLabel;
    private final Locator frameworkNameDropdown;
    private final Locator grid;
    private final Locator gridRows;

    public UploadPage(Page page, UploadTab tab) {
        super(page);
        this.tab = tab;
        this.navBar = new NavBar(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.fileInput = page.locator("input[type='file']#selectedFile");
        // By class, not by text: the wording differs per tab, the class does not.
        //
        // ":visible" is essential, not cosmetic. The application keeps a change-password
        // dialog in the DOM on every page, and its Cancel button also carries .btn-primary —
        // so an unfiltered locator resolves to that hidden button and every wait times out
        // against an element that will never appear.
        this.submitButton = page.locator("button.btn-primary:visible");
        this.cancelButton = page.locator("button.btn-cancel:visible");
        this.downloadTemplateLink = page.locator("text=Download Template File >> visible=true");
        this.noFileChosenLabel = page.locator("text=No file chosen >> visible=true");
        this.frameworkNameDropdown = page.locator("ng-multiselect-dropdown:visible");

        this.grid = page.locator("table.cardtbl");
        this.gridRows = grid.locator("tbody tr");
    }

    public UploadTab tab() {
        return tab;
    }

    // ------------------------------------------------------------------
    // Navigation and load state
    // ------------------------------------------------------------------

    /**
     * Opens the Upload screen from the nav bar, then this page's tab.
     *
     * Navigates by clicking rather than going to the route directly: this is an Angular SPA,
     * and a hard navigation discards the in-memory session, which the server then rejects
     * with "Invalid session, please re-login."
     */
    @Step("Open Upload → {tab}")
    public UploadPage open() {
        navBar.openTab("Upload");
        waitForLoadingToFinish();
        openTab();
        return waitUntilLoaded();
    }

    /** Switches to this page's tab from anywhere on the Upload screen. */
    @Step("Select the {tab} upload tab")
    public UploadPage openTab() {
        Locator target = tab.hasKnownRoute()
                ? page.locator("a.nav-link[href='" + tab.route() + "']")
                : page.locator("a.nav-link").filter(
                        new Locator.FilterOptions().setHasText(tab.label())).last();

        target.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, target.first());
        return this;
    }

    @Step("Wait for the {tab} upload page")
    public UploadPage waitUntilLoaded() {
        if (tab.hasKnownRoute()) {
            page.waitForURL("**" + tab.route() + "**");
        }
        waitForLoadingToFinish();
        assertSessionAlive();
        waitForVisible(submitButton.first());
        return this;
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on the Upload screen.");
        }
    }

    public boolean isLoaded() {
        boolean routeOk = !tab.hasKnownRoute() || page.url().contains(tab.route());
        return routeOk && !sessionDialog.isShowing() && isPresentAndVisible(submitButton);
    }

    /** True when this tab is the highlighted one in the tab strip. */
    public boolean isTabActive() {
        Locator active = page.locator("a.nav-link.active")
                .filter(new Locator.FilterOptions().setHasText(tab.label()));
        return active.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    /** The labels of every tab in the Upload tab strip. */
    public List<String> getTabLabels() {
        return page.locator("a.nav-link.h-100").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    /**
     * Clicks "Download Template File" and saves the result.
     *
     * @param targetDirectory where to put it; created if absent
     * @return the saved file
     */
    @Step("Download the template file")
    public Path downloadTemplate(Path targetDirectory) {
        waitForLoadingToFinish();
        try {
            Files.createDirectories(targetDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Could not create " + targetDirectory, e);
        }

        // The click must happen INSIDE waitForDownload: the download event can fire before a
        // separately-issued wait starts listening, and would then never be seen.
        Download download = page.waitForDownload(
                () -> Interactions.click(page, downloadTemplateLink));

        Path saved = targetDirectory.resolve(download.suggestedFilename());
        download.saveAs(saved);
        return saved;
    }

    /**
     * Attaches a file to the hidden file input.
     *
     * setInputFiles targets the input directly, which works even though it sits behind the
     * styled "Browse..." button. Clicking that button would open the operating system's file
     * dialog, which Playwright cannot drive.
     */
    @Step("Attach file: {file}")
    public UploadPage attachFile(Path file) {
        if (!Files.exists(file)) {
            throw new IllegalArgumentException("Cannot attach a file that does not exist: " + file);
        }
        fileInput.setInputFiles(file);
        return this;
    }

    /**
     * Selects a Framework Name where the tab has that dropdown.
     *
     * A no-op on tabs without one, so a caller can call it unconditionally rather than
     * branching on which tab it happens to be working with.
     */
    @Step("Select Framework Name: {name}")
    public UploadPage selectFrameworkName(String name) {
        if (name == null || name.isBlank() || frameworkNameDropdown.count() == 0) {
            return this;
        }
        MultiSelectDropdown.select(frameworkNameDropdown.first(), name, "Framework Name");
        return this;
    }

    /** The Framework Name options this tab offers, or an empty list when it has no dropdown. */
    public List<String> getFrameworkNameOptions() {
        if (frameworkNameDropdown.count() == 0) {
            return List.of();
        }
        return MultiSelectDropdown.options(frameworkNameDropdown.first(), "Framework Name");
    }

    public boolean hasFrameworkNameDropdown() {
        return frameworkNameDropdown.count() > 0 && frameworkNameDropdown.first().isVisible();
    }

    /** True while the form still reports that nothing is attached. */
    public boolean isNoFileChosen() {
        return noFileChosenLabel.count() > 0 && noFileChosenLabel.first().isVisible();
    }

    /** The file name the form holds as attached, or "" when none is. */
    public String getAttachedFileName() {
        Object value = fileInput.evaluate(
                "el => el.files && el.files.length ? el.files[0].name : ''");
        return value == null ? "" : value.toString();
    }

    /** The submit button's wording, e.g. "Upload Framework" or "Upload Questionnaire". */
    public String getSubmitButtonLabel() {
        return submitButton.first().innerText().replaceAll("\\s+", " ").trim();
    }

    @Step("Submit the upload")
    public UploadPage submit() {
        assertSessionAlive();
        click(submitButton.first());
        return this;
    }

    @Step("Click Cancel")
    public UploadPage clickCancel() {
        click(cancelButton.first());
        waitForLoadingToFinish();
        return this;
    }

    public boolean isSubmitVisible() {
        return isPresentAndVisible(submitButton);
    }

    /**
     * True when the submit button can actually be used.
     *
     * The application does NOT set the {@code disabled} attribute — it adds the
     * {@code icon-disabled} class and lets a wrapping div swallow pointer events. Playwright
     * therefore reports the button as "visible, enabled and stable" while every click is
     * intercepted, so {@code isEnabled()} alone is misleading and a test that trusts it waits
     * out the full timeout.
     */
    public boolean isSubmitEnabled() {
        if (submitButton.count() == 0) {
            return false;
        }
        Locator button = submitButton.first();
        String classes = button.getAttribute("class");
        boolean markedDisabled = classes != null && classes.contains("icon-disabled");
        return !markedDisabled && button.isEnabled();
    }

    /** Convenience inverse of {@link #isSubmitEnabled()}. */
    public boolean isSubmitDisabled() {
        return !isSubmitEnabled();
    }

    public boolean isCancelVisible() {
        return isPresentAndVisible(cancelButton);
    }

    public boolean isDownloadTemplateVisible() {
        return isPresentAndVisible(downloadTemplateLink);
    }

    // ------------------------------------------------------------------
    // Result popup
    // ------------------------------------------------------------------

    /**
     * The popup an upload raises, whether it succeeded or failed.
     *
     * TPTrac uses TWO containers, verified against the live DOM:
     *   .save-container   the green success dialog ("File uploaded successfully with row data = 13")
     *   .error-container  the failure dialog used across the rest of the application
     *
     * Both wrap the same {@code .alrt-msg} text and {@code button.alrt-btn} OK button, but the
     * outer class differs — so matching only .error-container finds nothing on a SUCCESSFUL
     * upload and reports "no popup appeared", which is the opposite of what happened.
     *
     * {@code .modal} and {@code [role='dialog']} are deliberately not included: the page keeps
     * three of each in the DOM permanently, none of them visible, and they contribute nothing
     * but false matches.
     */
    private Locator resultPopup() {
        return page.locator(".save-container:visible, .error-container:visible").first();
    }

    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    public boolean isAlertShowing() {
        Locator popup = resultPopup();
        return popup.count() > 0 && popup.isVisible();
    }

    /**
     * The result popup's text, or "" when none appears.
     *
     * Waits first: an upload posts a file, so the response and its popup arrive only after a
     * round trip. Reading immediately would nearly always find nothing.
     */
    public String readAlertTextIfPresent() {
        Locator popup = resultPopup();
        try {
            popup.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(30000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            return "";
        }
        return popup.innerText().replaceAll("\\s+", " ").trim();
    }

    /**
     * Clicks OK on the upload result popup and waits for it to close.
     *
     * The OK button is located by its label rather than by class, because this dialog is not
     * the shared alert component and does not carry {@code .alrt-btn}. Falls back to the
     * shared alert's dismiss, then to the X, so one method handles whichever popup appears.
     */
    @Step("Click OK on the upload result popup")
    public UploadPage confirmResult() {
        Locator popup = resultPopup();
        if (popup.count() == 0 || !popup.isVisible()) {
            return this;
        }

        // Both containers use button.alrt-btn for OK; the text filter guards against a
        // Yes/No variant where .alrt-btn would be "Yes".
        Locator ok = popup.locator("button.alrt-btn:visible")
                .filter(new Locator.FilterOptions().setHasText("OK")).first();

        if (ok.count() == 0) {
            ok = popup.locator("button.alrt-btn:visible").first();
        }

        if (ok.count() > 0) {
            click(ok);
        } else {
            Locator close = popup.locator("button.close:visible, .close:visible").first();
            if (close.count() > 0) {
                click(close);
            }
        }

        try {
            popup.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // waitForOverlaysToClear below reports a genuinely stuck overlay more clearly.
        }
        waitForOverlaysToClear();
        return this;
    }

    /** Clears any result popup left on screen; no-op when there is none. */
    @Step("Dismiss the upload result popup")
    public UploadPage dismissAlertIfPresent() {
        for (int i = 0; i < 3 && isAlertShowing(); i++) {
            confirmResult();
        }
        waitForOverlaysToClear();
        return this;
    }

    // ------------------------------------------------------------------
    // Grid — # | File Name | Status | Uploaded On | Action
    // ------------------------------------------------------------------

    /**
     * Row count, read only once the grid has stopped changing.
     *
     * A bare {@code count()} reads whatever is rendered at that instant, and this grid arrives
     * in stages: the table paints first and the rows stream in behind it. TC12 compares the
     * count before an action with the count after, so a premature first read turns into a
     * false accusation against the application — a full run reported "uploading with no file
     * added a row to the grid: expected [1] but found [15]" when all that happened was that the
     * grid had finished loading in between.
     *
     * Two consecutive equal reads mean the grid has settled. Bounded, and it returns whatever
     * it last saw rather than throwing: a grid that never settles is the caller's assertion to
     * fail, not this method's.
     */
    public int getRowCount() {
        waitForLoadingToFinish();

        int previous = -1;
        for (int poll = 0; poll < GRID_SETTLE_POLLS; poll++) {
            int current = gridRows.count();
            if (current == previous) {
                return current;
            }
            previous = current;
            page.waitForTimeout(GRID_SETTLE_INTERVAL_MS);
        }
        return gridRows.count();
    }

    public List<String> getUploadedFileNames() {
        return gridRows.locator("td:nth-child(2)").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean hasUploadedFile(String fileName) {
        return getUploadedFileNames().stream().anyMatch(n -> n.equalsIgnoreCase(fileName));
    }

    /** Status shown for a file ("Pass", "Fail", ...), or null when it is not listed. */
    public String getStatusFor(String fileName) {
        int index = indexOf(fileName);
        return index < 0 ? null
                : gridRows.nth(index).locator("td:nth-child(3)").textContent().trim();
    }

    /** Upload date shown for a file, or null when it is not listed. */
    public String getUploadedOnFor(String fileName) {
        int index = indexOf(fileName);
        return index < 0 ? null
                : gridRows.nth(index).locator("td:nth-child(4)").textContent().trim();
    }

    /** True when the row offers a download icon — the only action this grid provides. */
    public boolean hasDownloadActionFor(String fileName) {
        int index = indexOf(fileName);
        return index >= 0 && gridRows.nth(index).locator("img[src*='download']").count() > 0;
    }

    public List<String> getGridHeaders() {
        return grid.locator("th").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private int indexOf(String fileName) {
        List<String> names = getUploadedFileNames();
        for (int i = 0; i < names.size(); i++) {
            if (names.get(i).equalsIgnoreCase(fileName)) {
                return i;
            }
        }
        return -1;
    }
}
