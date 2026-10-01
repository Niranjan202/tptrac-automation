package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.vendor.components.NavBar;
import com.framework.utils.ConfigReader;
import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The vendor's Observation Planning screen — /AssessmentPlanObservations.
 *
 * This is the phase TPTrac inserted between the auditor submitting a review and the assessment
 * completing. The auditor raises observations; each one arrives here as Plan Awaited; the vendor
 * says whether it accepts the observation, commits to a target date and explains itself; and the
 * auditor then approves or rejects that plan. Only after all of it does an observation become
 * Open and the assessment Completed.
 *
 * REACHED BY A TILE, NOT A MENU. The assessment detail screen carries three tiles — "n Questions",
 * "n Observation Planning" and "n Observations" — and this screen is behind the middle one.
 * Note the singular: "Observation Planning" does not match a hasText("Observations") filter, and
 * the third tile reads 0 until the planning is finished, so a search for "Observations" lands on
 * an empty screen that looks convincingly like "there is nothing here".
 *
 * TARGET DATE IS CONDITIONAL. The form shows Observation Acceptance and Remarks only. Choosing
 * "Accepted" reveals Target Date; until then the field is not in the DOM at all, so reading it
 * first costs a full timeout and reports nothing useful. Probed against the live screen on
 * 29 Sep 2026.
 *
 * THE FIELDS CARRY NO ids. Every control is matched by its Angular formcontrolname —
 * IsVendorAccepted, TargetDate, Remark — which is the only stable handle the markup offers.
 */
public class ObservationPlanningPage extends BasePage {

    /** The application's own date format on this screen; the field's placeholder says DD/MM/YYYY. */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public static final String PATH = "/AssessmentPlanObservations";

    /** The acceptance dropdown's two options, exactly as the application spells them. */
    public static final String ACCEPTED = "Accepted";
    public static final String NOT_APPLICABLE = "Not Applicable";

    /** Status tile captions on this screen. */
    public static final String TILE_PLAN_AWAITED = "Plan Awaited";
    public static final String TILE_REVIEW_PENDING = "Review Pending";
    public static final String TILE_PLAN_REJECTED = "Plan Rejected";

    private final NavBar navBar;
    private final Locator planningTile;
    private final Locator observationTab;
    private final Locator responseTab;
    private final Locator acceptanceDropdown;
    private final Locator targetDate;
    private final Locator remarks;
    private final Locator saveAndNextButton;
    private final Locator submitButton;

    public ObservationPlanningPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);

        this.planningTile = page.locator("div.leftfilter")
                .filter(new Locator.FilterOptions().setHasText("Observation Planning")).first();
        this.observationTab = page.getByText("Observation", new Page.GetByTextOptions().setExact(true));
        this.responseTab = page.getByText("Response", new Page.GetByTextOptions().setExact(true));

        this.acceptanceDropdown = page.locator("ng-multiselect-dropdown[formcontrolname='IsVendorAccepted']");
        this.targetDate = page.locator("input[formcontrolname='TargetDate']");
        this.remarks = page.locator("textarea[formcontrolname='Remark']");

        // :visible is load-bearing here for the same reason it is on ObservationsPage — this
        // screen keeps the panel of each previously-opened observation in the DOM, so an
        // unscoped match finds one Save & Next per observation visited and .first() resolves to
        // a stale one that reports itself enabled and swallows the click.
        // "Save" OR "Save & Next" — the caption depends on whether another observation follows.
        // The application drops the "& Next" on the LAST one, there being nothing to advance to.
        // Matching only the long caption cost the run of 30 Sep 2026: four observations saved,
        // the fifth found no button, and clickWhenEnabled waited out its budget and reported
        // "the 'Save & Next' control never became enabled" while an enabled "Save" sat on screen.
        // The optional group is what makes this work on every observation including the last.
        this.saveAndNextButton = page.locator("button:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Save(\\s*&\\s*Next)?\\s*$",
                                Pattern.CASE_INSENSITIVE)));
        this.submitButton = page.locator("button:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Submit\\s*$", Pattern.CASE_INSENSITIVE)));
    }

    // ------------------------------------------------------------------
    // Getting here
    // ------------------------------------------------------------------

    /**
     * Opens the screen from the assessment detail view by clicking its tile.
     *
     * The tile must be clicked through Playwright rather than dispatched: the handler is an
     * Angular binding on the tile, and a dispatched DOM click leaves the URL unchanged while the
     * screen carries on showing the questions — which reads exactly like "the planning screen is
     * empty" to a test.
     */
    @Step("Open Observation Planning")
    public ObservationPlanningPage openFromAssessment() {
        Interactions.click(page, planningTile);
        waitForLoadingToFinish();
        awaitUrlContaining(PATH);
        return this;
    }

    public boolean isLoaded() {
        return page.url().contains(PATH);
    }

    public String getCurrentUrl() {
        return page.url();
    }

    public NavBar navBar() {
        return navBar;
    }

    /**
     * Waits for the browser to reach a URL containing {@code fragment}.
     *
     * A substring check rather than a glob, and the same helper the other screens in this package
     * carry: a glob that looks right can fail to match a real route and expire with nothing to
     * inspect, while this reports where the browser actually ended up.
     */
    private void awaitUrlContaining(String fragment) {
        int budget = ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (page.url().contains(fragment)) {
                return;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException("The application never reached a URL containing '"
                + fragment + "'. It is at: " + page.url());
    }

    private String pageText() {
        return page.locator("body").innerText().replaceAll("\\s+", " ");
    }

    // ------------------------------------------------------------------
    // Reading the screen
    // ------------------------------------------------------------------

    /**
     * A count from one of the status tiles, e.g. {@code getCountFor("Plan Awaited")}.
     *
     * The tiles read "n Observation <caption>", the number and caption being separate elements,
     * so the pairing is recovered from the text rather than from the markup.
     */
    public int getCountFor(String tileLabel) {
        Matcher m = Pattern.compile("(\\d+)\\s+Observation\\s+" + Pattern.quote(tileLabel),
                Pattern.CASE_INSENSITIVE).matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException("No tile reports an 'Observation " + tileLabel
                    + "' count on the planning screen. It shows: "
                    + pageText().substring(0, Math.min(400, pageText().length())));
        }
        return Integer.parseInt(m.group(1));
    }

    /** Waits for a tile to reach a value, returning whatever it settled on. */
    public int awaitCountFor(String tileLabel, int expected) {
        int budget = ConfigReader.getTimeout();
        int actual = getCountFor(tileLabel);
        for (int waited = 0; waited < budget && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = getCountFor(tileLabel);
        }
        return actual;
    }

    /**
     * The status the detail panel prints for the observation currently open.
     *
     * Read from the RAW body text, not from {@link #pageText()}: the caption and its value sit in
     * separate elements and a collapsed reading runs the following field's label onto the end of
     * the status.
     *
     * The vendor screen writes "Observation Status:" with no space before the colon while the
     * auditor's writes "Observation Status :" with one — hence the optional whitespace.
     */
    public String getCurrentObservationStatus() {
        String raw = page.locator("body").innerText();
        Matcher m = Pattern.compile("Observation Status\\s*:\\s*([^\\r\\n]+)").matcher(raw);
        if (!m.find()) {
            throw new IllegalStateException(
                    "The planning screen does not print an observation status. It shows: "
                            + raw.substring(0, Math.min(400, raw.length())));
        }
        return m.group(1).trim();
    }

    /** How many observations are still awaiting a plan, from the "(Pending n Out Of m)" caption. */
    public int getPendingCount() {
        Matcher m = Pattern.compile("Pending\\s+(\\d+)\\s+Out\\s+Of\\s+(\\d+)",
                Pattern.CASE_INSENSITIVE).matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException("The planning screen does not print a pending count.");
        }
        return Integer.parseInt(m.group(1));
    }

    /** The observation titles the left-hand list offers. */
    public boolean hasObservation(String title) {
        return page.getByText(title, new Page.GetByTextOptions().setExact(true)).count() > 0;
    }

    // ------------------------------------------------------------------
    // Working through one observation
    // ------------------------------------------------------------------

    /**
     * Opens one observation from the left-hand list.
     *
     * The title appears in the list, in the breadcrumb and in the detail's own read-only box; the
     * list entry comes first in document order, which is what makes {@code .first()} the list.
     */
    @Step("Open the observation {title}")
    public ObservationPlanningPage openObservation(String title) {
        Locator entry = page.getByText(title, new Page.GetByTextOptions().setExact(true));
        if (entry.count() == 0) {
            throw new IllegalStateException("The observation '" + title
                    + "' is not listed on the planning screen. It shows: "
                    + pageText().substring(0, Math.min(500, pageText().length())));
        }
        click(entry.first());
        waitForLoadingToFinish();
        awaitOpenObservation(title);
        return this;
    }

    /**
     * The title the detail panel is currently showing, read from its own read-only title box.
     *
     * The panel holds the title in a plaintext textarea rather than a caption, so this reads the
     * value the application put there instead of matching page text — the title also appears in
     * the left-hand list and the breadcrumb, neither of which says which one is OPEN.
     */
    public String getOpenObservationTitle() {
        Locator box = page.locator("textarea.h-10.form-control-plaintext:visible");
        return box.count() == 0 ? "" : box.first().inputValue().trim();
    }

    /**
     * Waits until the detail panel is actually showing {@code title}.
     *
     * SAVE &amp; NEXT ADVANCES THE PANEL BY ITSELF. A caller that saves and then opens the next
     * observation is issuing a second navigation on top of the application's own, and for a
     * moment the panel still holds the PREVIOUS observation's values. Reading the form in that
     * window is how Title 4 was skipped on 30 Sep 2026: its acceptance was read as already
     * "Accepted" — Title 3's value, still on screen — so the idempotent guard correctly decided
     * there was nothing to choose, and the observation was saved without one. It stayed Plan
     * Awaited while every other observation went through, and nothing failed until Submit
     * refused to enable several tests later.
     */
    private void awaitOpenObservation(String title) {
        int budget = ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (title.equalsIgnoreCase(getOpenObservationTitle())) {
                return;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException("The planning panel never opened '" + title
                + "'. It is showing '" + getOpenObservationTitle() + "'.");
    }

    @Step("Open the Observation tab")
    public ObservationPlanningPage openObservationTab() {
        click(observationTab.first());
        waitForLoadingToFinish();
        return this;
    }

    @Step("Open the Response tab")
    public ObservationPlanningPage openResponseTab() {
        click(responseTab.first());
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Chooses a value in the Observation Acceptance dropdown.
     *
     * An ng-multiselect-dropdown, not a native select: it opens on its own button and its options
     * are list items, so selectOption would find nothing to work with. Choosing "Accepted" is
     * what makes the Target Date field appear.
     */
    /**
     * What the acceptance dropdown currently holds, or "" when nothing is chosen.
     *
     * The widget renders its placeholder as "Select" and a chosen value as a chip — "Accepted x",
     * where the trailing glyph is the chip's remove affordance and the space before it is
     * non-breaking. Both are stripped so the caller compares against the plain caption.
     */
    public String getAcceptance() {
        Locator button = acceptanceDropdown.locator("span.dropdown-btn");
        if (button.count() == 0) {
            return "";
        }
        String raw = button.first().innerText()
                .replace('\u00a0', ' ')
                .replaceAll("\\s+", " ")
                .trim();
        if (raw.isEmpty() || "Select".equalsIgnoreCase(raw)) {
            return "";
        }
        // Drops the chip's remove glyph. Safe for the two captions this dropdown offers,
        // neither of which ends in one.
        return raw.replaceAll("\\s*[x\u00d7\u2715\u2716]\\s*$", "").trim();
    }

    /**
     * Ensures the acceptance dropdown holds {@code choice}, choosing it only if it does not
     * already.
     *
     * IDEMPOTENT ON PURPOSE. This is an ng-multiselect-dropdown, so clicking an option that is
     * already selected REMOVES it. The run of 30 Sep 2026 proved how expensive that is: TC03
     * chose Accepted for Title 1, then the main loop opened the same observation and chose
     * Accepted again, which cleared it — taking Target Date off the form with it and leaving a
     * form the application would not accept. The failure surfaced far away as "the 'Save & Next'
     * control never became enabled", which reads like a broken button rather than an empty
     * mandatory field.
     */
    @Step("Set Observation Acceptance to {choice}")
    public ObservationPlanningPage selectAcceptance(String choice) {
        Interactions.awaitReady(page);

        if (choice.equalsIgnoreCase(getAcceptance())) {
            return this;
        }

        click(acceptanceDropdown.locator("span.dropdown-btn").first());
        page.waitForTimeout(500);

        // COMPARED IN JAVA, not with a hasText filter. An anchored regex filter looked right and
        // matched nothing: the run of 29 Sep 2026 failed with "the dropdown offers no 'Accepted'
        // option. It offers: [, Accepted, Not Applicable]" — the message listing the very option
        // it could not find. Playwright matches hasText against the element's textContent, which
        // here carries the option's checkbox markup around the caption, so an anchored ^...$ over
        // the whole node never matched even though the visible text is exactly "Accepted".
        //
        // Reading each item and trimming it is what the DOM probe did, and it works. It also
        // steps over the empty first item the widget renders for its search box.
        Locator options = page.locator("ng-multiselect-dropdown .dropdown-list li");
        int count = options.count();
        for (int i = 0; i < count; i++) {
            Locator option = options.nth(i);
            String label = option.innerText().replaceAll("\\s+", " ").trim();
            if (label.equalsIgnoreCase(choice)) {
                click(option);
                waitForLoadingToFinish();
                return this;
            }
        }
        throw new IllegalStateException("The Observation Acceptance dropdown offers no '"
                + choice + "' option. It offers: " + options.allInnerTexts());
    }

    /**
     * Clears whatever the acceptance dropdown holds, leaving it on "Select".
     *
     * Uses the widget's own toggle: clicking the chosen option removes it. Exists so a test that
     * needs a known starting point can get one — on a retry an observation may already carry the
     * choice a previous attempt made, and asserting "Target Date is not on the form yet" against
     * that state would fail for the wrong reason.
     */
    @Step("Clear the Observation Acceptance")
    public ObservationPlanningPage clearAcceptance() {
        String current = getAcceptance();
        if (current.isEmpty()) {
            return this;
        }
        Interactions.awaitReady(page);
        click(acceptanceDropdown.locator("span.dropdown-btn").first());
        page.waitForTimeout(500);

        Locator options = page.locator("ng-multiselect-dropdown .dropdown-list li");
        for (int i = 0; i < options.count(); i++) {
            Locator option = options.nth(i);
            if (option.innerText().replaceAll("\\s+", " ").trim().equalsIgnoreCase(current)) {
                click(option);
                waitForLoadingToFinish();
                break;
            }
        }
        // Close the list so it cannot cover the fields beneath it.
        page.keyboard().press("Escape");
        waitForLoadingToFinish();
        return this;
    }

    /** True once the application has revealed Target Date, which it does only for an accepted plan. */
    public boolean isTargetDateAvailable() {
        return targetDate.count() > 0;
    }

    /**
     * Sets Target Date.
     *
     * Escape closes the datepicker the field opens on focus; left open it covers Remarks and the
     * Save &amp; Next button beneath it, so the next action clicks the calendar instead.
     *
     * @throws IllegalStateException if the field is absent, which means the acceptance choice was
     *         never made — a far clearer failure than a sixty-second wait on a missing control
     */
    @Step("Set Target Date to {date}")
    public ObservationPlanningPage enterTargetDate(LocalDate date) {
        if (!isTargetDateAvailable()) {
            throw new IllegalStateException(
                    "Target Date is not on the form, so the observation acceptance has not been "
                            + "chosen. The application reveals this field only once a plan is "
                            + "Accepted.");
        }
        Interactions.fill(page, targetDate.first(), date.format(DATE));
        page.keyboard().press("Escape");
        waitForLoadingToFinish();
        return this;
    }

    public String getTargetDate() {
        return targetDate.count() == 0 ? "" : targetDate.first().inputValue();
    }

    @Step("Enter the planning remarks")
    public ObservationPlanningPage enterRemarks(String text) {
        Interactions.fill(page, remarks.first(), text);
        return this;
    }

    public String getRemarks() {
        return remarks.count() == 0 ? "" : remarks.first().inputValue();
    }

    public boolean isSaveAndNextEnabled() {
        return saveAndNextButton.count() > 0 && saveAndNextButton.first().isEnabled();
    }

    /**
     * Saves this observation's plan and moves to the next.
     *
     * Goes through clickWhenEnabled because the application disables this button while it
     * validates: a click during that window is accepted by Playwright and does nothing at all,
     * which would leave the plan unsaved while the test carried on believing it had saved.
     */
    @Step("Save the plan and move to the next observation")
    public ObservationPlanningPage saveAndNext() {
        Interactions.clickWhenEnabled(page, saveAndNextButton.first(), "Save / Save & Next");
        waitForLoadingToFinish();
        return this;
    }

    // ------------------------------------------------------------------
    // Submitting the whole plan
    // ------------------------------------------------------------------

    /** True once every observation has a saved plan and the application will accept a submission. */
    public boolean isSubmitEnabled() {
        return submitButton.count() > 0 && submitButton.first().isEnabled();
    }

    /**
     * Waits for Submit to become usable, which it does only once the last plan is saved.
     *
     * @return true if it became enabled within the timeout
     */
    public boolean awaitSubmitEnabled() {
        int budget = ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (isSubmitEnabled()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    @Step("Submit the observation plans")
    public ObservationPlanningPage submit() {
        Interactions.clickWhenEnabled(page, submitButton.first(), "Submit");
        waitForLoadingToFinish();
        confirmIfAsked();
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Answers the application's confirmation dialog, which Submit always raises here.
     *
     * "Confirmation — Are you sure, you want to submit the Assessment/Observation Plan? No | Yes"
     *
     * WITHOUT THIS THE SUBMISSION NEVER HAPPENS, and nothing says so. On 30 Sep 2026 the click
     * landed, the dialog opened, the test moved on, and every later check still passed: the
     * observations had reached Plan Submitted by being SAVED, so the tile the test watched already
     * read what it was waiting for. The vendor's Submit stayed enabled and the auditor's Approve
     * stayed disabled — the two facts that eventually gave it away. A confirmation left unanswered
     * is the quietest way for a step to do nothing.
     *
     * Same markup the auditor screen uses, hence the same selectors.
     */
    private void confirmIfAsked() {
        Locator yes = page.locator(".alrt-btn:visible, button.modalbuttonok:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("Yes|OK", Pattern.CASE_INSENSITIVE)));
        try {
            yes.first().waitFor(new com.microsoft.playwright.Locator.WaitForOptions()
                    .setState(com.microsoft.playwright.options.WaitForSelectorState.VISIBLE)
                    .setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            // No dialog is a legitimate outcome for callers that do not raise one.
            return;
        }
        Interactions.click(page, yes.first());
        waitForLoadingToFinish();
    }

    /** Whatever the application said after a save or a submit; empty when it said nothing. */
    public String readOutcomeMessageIfPresent() {
        Locator alert = page.locator(".error-container:visible");
        if (alert.count() == 0) {
            return "";
        }
        return alert.first().innerText().replaceAll("\\s+", " ").trim();
    }

    public void dismissOutcomePopupIfPresent() {
        Locator ok = page.locator(".error-container:visible button, .swal2-confirm:visible");
        if (ok.count() > 0) {
            Interactions.clickIfActionable(page, ok.first(), 5000);
            waitForLoadingToFinish();
        }
    }
}
