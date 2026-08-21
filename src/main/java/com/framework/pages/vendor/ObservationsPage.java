package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.vendor.components.NavBar;
import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Vendor → Assessment → Observations (/AssessmentObservations).
 *
 * Where a vendor answers the observations an auditor raised. Reached from the assessment's
 * question screen by the left-hand "n Observations" tile, NOT from the nav bar.
 *
 * ONE OBSERVATION AT A TIME. The left column lists them by title with a Submitted /
 * Non-Submitted / All filter; the right shows the selected one under two tabs — Observation
 * (read-only detail) and Response (where the vendor acts). Responding is two separate actions:
 * Save records the answer, Submit Observation sends it. Saving alone leaves it Open.
 *
 * LOCATORS COME FROM THE LIVE DOM. Two are worth knowing about:
 *   - the "Mark Observation As" radios carry ids containing SPACES (id="Claim Closed"), which
 *     cannot be used as CSS ids at all, so they are matched on name + value;
 *   - the vendor comment box has no id and is identified by its placeholder.
 */
public class ObservationsPage extends BasePage {

    private static final String PATH = "/AssessmentObservations";

    /** "(Closed0 Out Of 5)" — the application prints no space after "Closed". */
    private static final Pattern CLOSED_BANNER =
            Pattern.compile("Closed\\s*(\\d+)\\s*Out\\s*Of\\s*(\\d+)", Pattern.CASE_INSENSITIVE);

    /** "Observation Status: Open" */
    /**
     * "Observation Status: Open" — and equally "Claim Closed", which is why this stops at the
     * NEXT CAPTION rather than at the first space.
     *
     * An earlier version ended the match at a single word and reported "Claim" for an
     * observation whose status is "Claim Closed": a status comparison against a truncated value
     * fails for a reason that has nothing to do with the application.
     */
    private static final Pattern OBSERVATION_STATUS =
            Pattern.compile("Observation Status:\\s*(.+?)\\s+(?:Observation|Title|\\()",
                    Pattern.CASE_INSENSITIVE);

    public static final String CLAIM_CLOSED = "Claim Closed";
    public static final String WAIVER_REQUEST = "Waiver Request";
    public static final String EXTENSION_REQUEST = "Extension Request";

    private final NavBar navBar;

    private final Locator observationTab;
    private final Locator responseTab;
    private final Locator vendorComments;
    private final Locator saveButton;
    private final Locator submitObservationButton;
    private final Locator uploadButton;
    private final Locator fileInput;
    private final Locator backIcon;

    public ObservationsPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);

        this.observationTab = page.getByText("Observation", new Page.GetByTextOptions().setExact(true));
        this.responseTab = page.getByText("Response", new Page.GetByTextOptions().setExact(true));
        this.vendorComments = page.locator("textarea[placeholder='Vendor Comments']");
        // :visible is load-bearing. This screen keeps the panels of previously-opened
        // observations in the DOM, so an unscoped match finds several Save / Submit Observation
        // buttons and .first() resolves to a stale one — which reports itself as enabled and
        // swallows the click. That is exactly how a run submitted the first observation and
        // silently failed to submit the other four while reporting success for all five.
        this.saveButton = page.locator("button.btn-primary:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Save\\s*$", Pattern.CASE_INSENSITIVE)));
        this.submitObservationButton = page.locator("button.btn-primary:visible")
                .filter(new Locator.FilterOptions().setHasText("Submit Observation"));
        this.uploadButton = page.locator("button.newButton")
                .filter(new Locator.FilterOptions().setHasText("Upload"));
        this.fileInput = page.locator("#UploadFile");
        this.backIcon = page.locator("button.card-arrow-l, button.leftarrow").first();
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the vendor Observations screen")
    public ObservationsPage waitUntilLoaded() {
        awaitUrlContaining(PATH);
        waitForLoadingToFinish();
        responseTab.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.ATTACHED));
        return this;
    }

    /**
     * Waits for the address bar by substring rather than by glob.
     *
     * The same lesson the auditor review screen taught: a glob that looks right can fail to match
     * a real route and expire with nothing to inspect, while a substring check reports where the
     * browser actually is.
     */
    private void awaitUrlContaining(String fragment) {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (page.url().contains(fragment)) {
                return;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException("The application never reached a URL containing '"
                + fragment + "'. It is at: " + page.url());
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && responseTab.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    private String pageText() {
        return page.locator("body").innerText().replaceAll("\\s+", " ");
    }

    // ------------------------------------------------------------------
    // Counters — read from the application, never assumed
    // ------------------------------------------------------------------

    /** Total observations on this assessment, from the page's own "Out Of n" banner. */
    public int getTotalObservationCount() {
        Matcher m = CLOSED_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen does not show its '(Closed n Out Of m)' banner.");
        }
        return Integer.parseInt(m.group(2));
    }

    /** How many observations the application counts as closed. */
    public int getClosedCount() {
        Matcher m = CLOSED_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen does not show its '(Closed n Out Of m)' banner.");
        }
        return Integer.parseInt(m.group(1));
    }

    /**
     * A count from one of the status tiles, e.g. {@code getCountFor("Observation Open")} or
     * {@code getCountFor("Claim Closed")}.
     *
     * Matched as "n <label>" because that is how the tile reads — the number and its caption are
     * separate elements with no distinguishing class between them.
     */
    public int getCountFor(String tileLabel) {
        Matcher m = Pattern.compile("(\\d+)\\s+" + Pattern.quote(tileLabel) + "(?!\\s+(?:Rejected|Approved))",
                Pattern.CASE_INSENSITIVE).matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException("No tile reports a '" + tileLabel + "' count.");
        }
        return Integer.parseInt(m.group(1));
    }

    /** Waits for a tile to reach a value, returning what it settled on. */
    public int awaitCountFor(String tileLabel, int expected) {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        int actual = getCountFor(tileLabel);
        for (int waited = 0; waited < budget && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = getCountFor(tileLabel);
        }
        return actual;
    }

    // ------------------------------------------------------------------
    // Selecting an observation
    // ------------------------------------------------------------------

    /**
     * Opens one observation from the left-hand list.
     *
     * The title text appears more than once on this screen — in the list, in the breadcrumb and
     * in the detail's own title box — and the list entry is the first of them in document order,
     * which is what makes {@code .first()} the list rather than a caption.
     */
    @Step("Open the observation {title}")
    public ObservationsPage openObservation(String title) {
        Locator entry = page.getByText(title, new Page.GetByTextOptions().setExact(true));
        if (entry.count() == 0) {
            throw new IllegalStateException("The observation '" + title
                    + "' is not listed. The panel shows: "
                    + pageText().substring(0, Math.min(500, pageText().length())));
        }
        click(entry.first());
        waitForLoadingToFinish();
        return this;
    }

    /** The left panel's filter values. The application labels them exactly like this. */
    public static final String FILTER_SUBMITTED = "Submitted";
    public static final String FILTER_NOT_SUBMITTED = "Non-Submitted";
    public static final String FILTER_ALL = "All";

    /**
     * Narrows the observation list to Submitted, Non-Submitted or All.
     *
     * This filter is the ONLY place the application distinguishes a saved response from a
     * submitted one — the status tiles move on Save, so they cannot tell the two apart. A test
     * that verifies submission by watching the tiles will pass for observations that were never
     * submitted, which is precisely what happened before this method existed.
     */
    @Step("Filter the observations by {which}")
    public ObservationsPage filterBy(String which) {
        Locator radio = page.locator("input[name='filtername'][value='" + which + "']");
        if (radio.count() == 0) {
            throw new IllegalStateException("The observation list offers no '" + which
                    + "' filter.");
        }

        // check(), not click(), for the reason markObservationAs() documents: these radios sit
        // under styled wrappers that intercept pointer events, and a positional click can land
        // on the NEIGHBOURING control. That is not a hypothetical — clicking "Submitted"
        // selected "Non-Submitted", so every submission check returned the exact opposite of
        // the truth across two full runs, passing four unsubmitted observations and failing the
        // one that had actually gone through.
        radio.first().check(new Locator.CheckOptions().setForce(true));

        if (!radio.first().isChecked()) {
            throw new IllegalStateException("The '" + which + "' filter would not stay selected, "
                    + "so the observation list cannot be trusted.");
        }
        waitForLoadingToFinish();
        return this;
    }

    /**
     * The observation titles the left list is currently showing.
     *
     * Read from the panel's text between the filter row and the counters banner. The list has no
     * container class of its own to scope to, and the titles also appear in the breadcrumb and
     * the detail pane, so bounding the region is what keeps this honest.
     */
    public java.util.List<String> getListedObservationTitles() {
        String text = pageText();
        int from = text.indexOf(FILTER_ALL);
        int to = text.indexOf("(Closed");
        if (from < 0 || to < 0 || to <= from) {
            return java.util.List.of();
        }
        Matcher m = Pattern.compile("([A-Za-z]+\\s+\\d+)").matcher(text.substring(from, to));
        java.util.List<String> titles = new java.util.ArrayList<>();
        while (m.find()) {
            titles.add(m.group(1).trim());
        }
        return titles;
    }

    /**
     * True when the named observation appears under the Submitted filter.
     *
     * POLLED, because the list repopulates asynchronously after the filter changes: reading it
     * immediately returns the previous filter's contents, which made this method answer wrongly
     * for every observation on a full run — reporting four unsubmitted ones as submitted and the
     * one that had actually gone through as not. A verification that can be read too early is
     * worse than no verification, because it is trusted.
     *
     * Restores the All filter before returning so the caller finds the list as it left it.
     */
    public boolean isSubmitted(String title) {
        filterBy(FILTER_SUBMITTED);

        int budget = com.framework.utils.ConfigReader.getTimeout();
        boolean listed = false;
        for (int waited = 0; waited < budget && !listed; waited += 250) {
            listed = getListedObservationTitles().stream().anyMatch(title::equalsIgnoreCase);
            if (!listed) {
                page.waitForTimeout(250);
            }
        }

        filterBy(FILTER_ALL);
        return listed;
    }

    /** The status of the observation currently displayed, e.g. "Open". */
    public String getCurrentObservationStatus() {
        Matcher m = OBSERVATION_STATUS.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen shows no 'Observation Status:' caption.");
        }
        return m.group(1) == null ? "" : m.group(1).trim();
    }

    @Step("Open the Observation tab")
    public ObservationsPage openObservationTab() {
        click(observationTab.first());
        waitForLoadingToFinish();
        return this;
    }

    @Step("Open the Response tab")
    public ObservationsPage openResponseTab() {
        click(responseTab.first());
        waitForLoadingToFinish();
        return this;
    }

    // ------------------------------------------------------------------
    // Responding
    // ------------------------------------------------------------------

    /**
     * Chooses what the vendor is claiming — Claim Closed, Waiver Request or Extension Request.
     *
     * Matched on name and value rather than id: the application gives these radios ids that
     * contain spaces (id="Claim Closed"), which is not a usable CSS id at all.
     */
    @Step("Mark the observation as {choice}")
    public ObservationsPage markObservationAs(String choice) {
        Locator radio = page.locator("input[name='RequestTypeID'][value='" + choice + "']");
        if (radio.count() == 0) {
            throw new IllegalStateException("The Response tab offers no '" + choice
                    + "' option. It is only on the Response tab — open that first.");
        }

        // check(), not click(): the radio sits under a styled wrapper div that intercepts
        // pointer events, so a positional click can be swallowed and retried until it times
        // out. check() sets the control directly and verifies it took, which is both faster
        // and the thing actually being asked for.
        radio.first().check(new Locator.CheckOptions().setForce(true));

        if (!radio.first().isChecked()) {
            throw new IllegalStateException("'" + choice + "' would not stay selected on the "
                    + "Response tab — the form is most likely read-only because this "
                    + "observation has already been answered.");
        }
        return this;
    }

    public boolean isMarkedAs(String choice) {
        Locator radio = page.locator("input[name='RequestTypeID'][value='" + choice + "']");
        return radio.count() > 0 && radio.first().isChecked();
    }

    @Step("Enter the vendor comments")
    public ObservationsPage enterVendorComments(String text) {
        focusAndFill(vendorComments.first(), text);
        return this;
    }

    public String getVendorComments() {
        return vendorComments.first().inputValue();
    }

    /** Attaches evidence to the response. Set on the input; the button opens an OS dialog. */
    @Step("Upload evidence {file}")
    public ObservationsPage uploadFile(java.nio.file.Path file) {
        waitForLoadingToFinish();
        fileInput.first().setInputFiles(file);
        waitForLoadingToFinish();
        return this;
    }

    public boolean isUploadAvailable() {
        return isPresentAndVisible(uploadButton);
    }

    public boolean isSaveEnabled() {
        return saveButton.count() > 0 && saveButton.first().isEnabled();
    }

    @Step("Save the response")
    public ObservationsPage save() {
        click(saveButton.first());
        waitForLoadingToFinish();
        return this;
    }

    public boolean isSubmitObservationEnabled() {
        return submitObservationButton.count() > 0
                && submitObservationButton.first().isEnabled();
    }

    /**
     * Submits the saved response.
     *
     * Separate from {@link #save()} on purpose, because the application separates them: Save
     * records the answer and leaves the observation Open, Submit Observation is what sends it.
     * Submitting without saving first loses the response.
     */
    @Step("Submit the observation")
    public ObservationsPage submitObservation() {
        // WAIT for the button to become genuinely enabled before clicking it. The application
        // disables Submit Observation while it is processing the Save that must precede it, and
        // re-enables it a moment later. Clicking during that window is accepted by Playwright —
        // the element exists and looks clickable — but does nothing, so the observation is never
        // submitted and nothing reports a problem. That is how a run submitted one observation
        // out of five while claiming all five had gone through.
        awaitSubmitEnabled();

        // CLICK, THEN PROVE IT LANDED. A single click is not reliable here and the failure is
        // silent: on the first observation of a run the screen has just been navigated to twice
        // in quick succession, and a click issued before the component is bound to the saved
        // response is accepted by Playwright but dropped by the application — no request is sent
        // at all. Watching the network while submitting by hand showed the difference plainly: a
        // click that lands fires POST updateObservationStatus, a dropped one fires nothing.
        //
        // This is NOT an application defect. Submitting the same observation on a settled screen
        // works every time and the application locks it correctly; it is our click arriving too
        // early. So the click is repeated until the application shows it has taken effect,
        // rather than assumed to have worked.
        for (int attempt = 1; attempt <= SUBMIT_ATTEMPTS; attempt++) {
            click(submitObservationButton.first());
            waitForLoadingToFinish();
            confirmIfAsked();
            waitForLoadingToFinish();

            if (awaitSubmissionAccepted()) {
                return this;
            }
        }
        // Deliberately not thrown: the caller verifies against the Submitted filter, which is the
        // authoritative check, and its message names the observation. Throwing here would replace
        // that with a less useful one.
        return this;
    }

    /** How many times a submit click is repeated before giving up on it. */
    private static final int SUBMIT_ATTEMPTS = 3;

    /**
     * Waits for the application to show that a submission was accepted.
     *
     * The tell is the observation becoming READ-ONLY: once submitted, the application removes
     * Save and disables Submit Observation. Comparing a submitted observation with an unsubmitted
     * one in the browser showed exactly that — Title 2 (submitted) offered no Save and a disabled
     * Submit, while Title 1 (not submitted) still offered both.
     *
     * Checked locally rather than through the Submitted filter because this runs after every
     * click: the filter round-trip reloads the list and costs seconds each time.
     */
    private boolean awaitSubmissionAccepted() {
        for (int waited = 0; waited < ACCEPTED_BUDGET_MS; waited += 250) {
            if (saveButton.count() == 0 || !isSubmitObservationEnabled()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    /**
     * How long to wait for a submission to register before clicking again.
     *
     * Short on purpose. This is not "how slow can the server be" — a submission that has been
     * received locks the screen promptly — it is "how long before concluding the click never
     * arrived". The full timeout here would add a minute per dropped click for no benefit.
     */
    private static final int ACCEPTED_BUDGET_MS = 10_000;

    /**
     * Blocks until Submit Observation is enabled, or fails saying it never became so.
     *
     * A disabled Submit means the response was not saved, so proceeding would submit nothing;
     * naming that here is far more useful than a downstream "the observation is still listed as
     * Non-Submitted".
     */
    private void awaitSubmitEnabled() {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (isSubmitObservationEnabled()) {
                return;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException(
                "Submit Observation never became enabled, so the response was not saved and "
                        + "there is nothing to submit.");
    }

    /** Answers an "are you sure" prompt if one appears. Waited for, never probed. */
    private void confirmIfAsked() {
        Locator yes = page.locator(".alrt-btn:visible, button.modalbuttonok:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("Yes|OK", Pattern.CASE_INSENSITIVE)));
        try {
            yes.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE).setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            return;
        }
        click(yes.first());
    }

    /** The success/failure popup text, or "" when the application shows none. */
    public String readOutcomeMessageIfPresent() {
        try {
            Locator popup = page.locator(".error-container:visible, .alrt-msg:visible");
            return popup.count() == 0 ? ""
                    : popup.first().innerText().replaceAll("\\s+", " ").trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Clears the outcome popup. clickIfActionable, because the app dismisses it itself. */
    public ObservationsPage dismissOutcomePopupIfPresent() {
        Interactions.clickIfActionable(page,
                page.locator(".alrt-btn:visible, button.modalbuttoncancel:visible").first(), 5000);
        waitForOverlaysToClear();
        return this;
    }

    // ------------------------------------------------------------------
    // Leaving the screen
    // ------------------------------------------------------------------

    /**
     * Returns to the assessment listing through the header's back control.
     *
     * Falls back to the Assessment tab when the arrow cannot be actioned — the destination and
     * the assertion are identical either way, and a test should not fail over which of two
     * equivalent routes it took.
     */
    @Step("Go back to the assessment listing")
    public AssessmentPage navigateBackToAssessments() {
        if (Interactions.clickIfActionable(page, backIcon, 5000)) {
            waitForLoadingToFinish();
            if (page.url().contains("/Assessment") && !page.url().contains(PATH)) {
                return new AssessmentPage(page).waitUntilLoaded();
            }
        }
        return navBar.openAssessment();
    }
}
