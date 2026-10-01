package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The "Add Observation Form" an auditor raises against a reviewed question.
 *
 * FOURTEEN CONTROLS, NO IDS. Every field is located as "the first control following its printed
 * label", because that caption is the only stable thing the markup offers. A positional path
 * over the form would break the first time a field moves.
 *
 * TWO KINDS OF CHOICE, easy to confuse:
 *   Observation Type and Vulnerability Category are DROPDOWNS.
 *   Risk-Probability and Risk-Impact are BUTTON GROUPS - four buttons each
 *   (Critical / High / Medium / Low). Treating them as dropdowns silently selects nothing.
 *
 * THERE IS NO TARGET DATE ON THIS FORM. An earlier version of this class believed the
 * application filled a Target Date in from the Targeted Closure Date, and offered a getter so a
 * test could prove it. Both were wrong, and the form was probed on 29 Sep 2026 to be sure:
 * the controls it renders are obsTitle, obsDate, obsDescription, impact, recommendation,
 * closureDate, followUpDate and comments — there is no element with id targetDate anywhere in
 * the DOM. The database agrees that no such derivation exists: across 166 observations
 * ClosureDate is never null while TargetDate is null in 52 of them, and where TargetDate is set
 * it holds a DIFFERENT date from ClosureDate. TargetDate belongs to the later remediation-plan
 * workflow (Plan Awaited -> Plan Submitted -> Plan Approved), not to raising an observation.
 *
 * This mattered because Playwright's inputValue() waits for the element to be attached, so
 * reading the absent field cost a full 60s and then reported a bare TimeoutError naming nothing.
 */
public class AddObservationDialog {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Page page;
    private final Locator root;
    private final Locator title;
    private final Locator saveButton;
    private final Locator closeButton;

    public AddObservationDialog(Page page) {
        this.page = page;
        this.root = page.locator(".modal-content, .modal.show").filter(
                new Locator.FilterOptions().setHasText("Add Observation Form")).first();
        this.title = page.getByText("Add Observation Form", new Page.GetByTextOptions().setExact(false));
        // Exactly "Save" — the review screen behind this modal carries a "Save & Next" that also
        // matches a loose contains(), and clicking that instead would save the question without
        // the observation.
        this.saveButton = page.locator("button.submit:not(.savebtn)")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Save\\s*$", Pattern.CASE_INSENSITIVE)));
        // :visible matters — the page carries five button.close elements, one per modal it can
        // raise, and only this form's is on screen. An unscoped match clicks a hidden one and
        // the form stays open with its backdrop covering everything behind it.
        this.closeButton = page.locator("button.close:visible");
    }

    @Step("Wait for the Add Observation form")
    public AddObservationDialog waitUntilVisible() {
        title.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.waitForLoadingToFinish(page);
        return this;
    }

    public boolean isVisible() {
        return title.count() > 0 && title.first().isVisible();
    }

    /** "Open" — the status a brand-new observation carries. */
    public String getStatus() {
        Locator status = page.locator("xpath=//*[contains(text(),'Status :')]");
        return status.count() == 0 ? ""
                : status.first().innerText().replaceAll("\\s+", " ").replace("Status :", "").trim();
    }

    // ------------------------------------------------------------------
    // Label-anchored field lookups
    // ------------------------------------------------------------------

    /**
     * The application's own ids for this form, read from the live DOM.
     *
     * An earlier version of this class located every field by walking from its printed label,
     * because the fields were assumed to have no ids. They do, and label-walking was both
     * slower and wrong: captions here are prefixes of one another — "Impact" inside
     * "Risk-Impact", "Comment" inside "Vendor Comments" — so a loose match could fill the wrong
     * control while looking perfectly correct in the code.
     */
    private static final String TITLE = "#obsTitle";
    private static final String OBSERVATION_DATE = "#obsDate";
    private static final String CLOSURE_DATE = "#closureDate";
    private static final String FOLLOW_UP_DATE = "#followUpDate";
    private static final String DESCRIPTION = "#obsDescription";
    private static final String IMPACT = "#impact";
    private static final String RECOMMENDATION = "#recommendation";
    private static final String COMMENT = "#comments";

    /** The first select following a printed label. */
    private Locator selectAfter(String label) {
        return page.locator("xpath=//*[normalize-space(text())='" + label + "']/following::select[1]"
                + " | //*[contains(text(),'" + label + "')]/following::select[1]");
    }

    /**
     * One button of a Critical/High/Medium/Low group.
     *
     * Scoped to the FIRST such button after the group's label, so "High" under Risk-Probability
     * cannot pick up the "High" under Risk-Impact — they are identical words a few hundred
     * pixels apart.
     */
    private Locator choiceAfter(String label, String choice) {
        return page.locator("xpath=//*[contains(text(),'" + label
                + "')]/following::*[normalize-space(text())='" + choice + "'][1]");
    }

    // ------------------------------------------------------------------
    // Filling the form
    // ------------------------------------------------------------------

    @Step("Enter the observation title: {value}")
    public AddObservationDialog enterTitle(String value) {
        Interactions.fill(page, page.locator(TITLE), value);
        return this;
    }

    @Step("Set the observation date")
    public AddObservationDialog enterObservationDate(LocalDate date) {
        fillDate(OBSERVATION_DATE, date);
        return this;
    }

    @Step("Set the targeted closure date")
    public AddObservationDialog enterTargetedClosureDate(LocalDate date) {
        fillDate(CLOSURE_DATE, date);
        return this;
    }

    @Step("Set the follow up date")
    public AddObservationDialog enterFollowUpDate(LocalDate date) {
        fillDate(FOLLOW_UP_DATE, date);
        return this;
    }

    /**
     * Types a date into one of the DD/MM/YYYY fields and closes the picker it opens.
     *
     * Escape rather than a click elsewhere: these fields raise a calendar overlay on focus, and
     * leaving it open means the next click lands on a calendar cell instead of the control it
     * was aimed at.
     */
    private void fillDate(String selector, LocalDate date) {
        Interactions.fill(page, page.locator(selector), date.format(DATE));
        page.keyboard().press("Escape");
        Interactions.waitForLoadingToFinish(page);
    }

    public String getTargetedClosureDate() {
        return page.locator(CLOSURE_DATE).inputValue();
    }

    /**
     * The two dropdowns are ng-multiselect-dropdown widgets, not native selects.
     *
     * That is why an earlier hand-rolled "click the styled div, then click the option" silently
     * selected nothing and the form refused to save with no message to explain it. The framework
     * already models this exact widget in {@link MultiSelectDropdown} — with the retry that makes
     * it open reliably and an error listing the options when a value is not offered — so the
     * correct fix was to reuse it rather than write a second implementation.
     */
    @Step("Select the observation type: {value}")
    public AddObservationDialog selectObservationType(String value) {
        MultiSelectDropdown.select(page.locator("ng-multiselect-dropdown[name='obsType']"),
                value, "Observation Type");
        return this;
    }

    @Step("Select the vulnerability category: {value}")
    public AddObservationDialog selectVulnerabilityCategory(String value) {
        MultiSelectDropdown.select(page.locator("ng-multiselect-dropdown[name='vulCategory']"),
                value, "Vulnerability Category");
        return this;
    }

    /** The options each dropdown offers, so a test can report what was actually available. */
    public List<String> getObservationTypeOptions() {
        return MultiSelectDropdown.options(
                page.locator("ng-multiselect-dropdown[name='obsType']"), "Observation Type");
    }

    public List<String> getVulnerabilityCategoryOptions() {
        return MultiSelectDropdown.options(
                page.locator("ng-multiselect-dropdown[name='vulCategory']"),
                "Vulnerability Category");
    }

    @Step("Select risk probability: {value}")
    public AddObservationDialog selectRiskProbability(String value) {
        Interactions.click(page, choiceAfter("Risk-Probability", value).first());
        return this;
    }

    @Step("Select risk impact: {value}")
    public AddObservationDialog selectRiskImpact(String value) {
        Interactions.click(page, choiceAfter("Risk-Impact", value).first());
        return this;
    }

    @Step("Enter the observation description")
    public AddObservationDialog enterDescription(String value) {
        Interactions.fill(page, page.locator(DESCRIPTION), value);
        return this;
    }

    @Step("Enter the impact")
    public AddObservationDialog enterImpact(String value) {
        Interactions.fill(page, page.locator(IMPACT), value);
        return this;
    }

    @Step("Enter the recommendation")
    public AddObservationDialog enterRecommendation(String value) {
        Interactions.fill(page, page.locator(RECOMMENDATION), value);
        return this;
    }

    @Step("Enter the observation comment")
    public AddObservationDialog enterComment(String value) {
        Interactions.fill(page, page.locator(COMMENT), value);
        return this;
    }

    // ------------------------------------------------------------------
    // Saving
    // ------------------------------------------------------------------

    /** Gives Save the configured budget to become enabled. Returns either way. */
    private void awaitSaveEnabled() {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        for (int waited = 0; waited < budget && !isSaveEnabled(); waited += 250) {
            page.waitForTimeout(250);
        }
    }

    /** True when the application is willing to accept the form. */
    public boolean isSaveEnabled() {
        return saveButton.count() > 0 && saveButton.last().isEnabled();
    }

    /**
     * Saves the observation, refusing to pretend a disabled button was clicked.
     *
     * The application greys Save out until it considers every field valid, and it shows no
     * message saying why. Clicking a disabled button is a no-op that Playwright reports as
     * success, so without this check the failure surfaces later as the meaningless "the form is
     * still open" — which cost two runs. Naming the state here turns that into a fact.
     */
    @Step("Save the observation")
    public AddObservationDialog save() {
        // WAIT for the button before judging it. An earlier version rejected the moment it found
        // Save disabled, which is wrong for the common case: the application disables it briefly
        // while it validates, so a form that is perfectly valid could be declared incomplete
        // purely on timing. Only after the wait has expired is a disabled Save real news — and
        // then the message below names every value on the form, which is what makes it useful.
        awaitSaveEnabled();

        if (!isSaveEnabled()) {
            throw new IllegalStateException(
                    "The Save button is disabled, so the application considers the observation "
                            + "incomplete or invalid. Values on the form — title: '" + getTitle()
                            + "', observation date: '" + getObservationDate()
                            + "', targeted closure: '" + getTargetedClosureDate()
                            + "', follow up: '" + getFollowUpDate() + "'.");
        }
        Interactions.click(page, saveButton.last());
        Interactions.waitForLoadingToFinish(page);
        return this;
    }

    public String getTitle() {
        return page.locator(TITLE).inputValue();
    }

    public String getObservationDate() {
        return page.locator(OBSERVATION_DATE).inputValue();
    }

    public String getFollowUpDate() {
        return page.locator(FOLLOW_UP_DATE).inputValue();
    }

    /** True once the form has closed, which is the application accepting the observation. */
    public boolean isClosed() {
        return title.count() == 0 || !title.first().isVisible();
    }

    /**
     * Waits for the form to close, which is how this application signals a successful save.
     *
     * Polled rather than read once: the modal closes asynchronously after the server answers, so
     * an immediate isClosed() straight after the click reports "still open" for a save that is
     * perfectly fine. That misread cost two runs and produced the least useful failure message
     * available — "the observation was not saved. The form reports: []" — for a form that had
     * saved a moment later.
     *
     * @return true if the form closed within the budget
     */
    public boolean waitUntilClosed(int timeoutMs) {
        for (int waited = 0; waited < timeoutMs; waited += 250) {
            if (isClosed()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    /** The validation messages the form is showing, so a failure can name the missing field. */
    public List<String> getValidationMessages() {
        return page.locator(".text-danger:visible, .invalid-feedback:visible, .error:visible")
                .allTextContents().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** The popup text after saving, or "" when the application shows none. */
    public String readOutcomeMessageIfPresent() {
        try {
            Locator popup = page.locator(".error-container:visible, .alrt-msg:visible");
            return popup.count() == 0 ? ""
                    : popup.first().innerText().replaceAll("\\s+", " ").trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    public AddObservationDialog dismissOutcomePopupIfPresent() {
        Interactions.clickIfActionable(page,
                page.locator(".alrt-btn:visible, button.modalbuttoncancel:visible").first(), 5000);
        return this;
    }

    /**
     * Closes the form without saving, and does not return until it has actually gone.
     *
     * Three escalating attempts, because the first one is not reliable: the × , then Cancel,
     * then Escape. A close that merely CLICKS leaves the modal backdrop in the DOM whenever the
     * click missed, and every later action on the page behind it then waits out the full timeout
     * against an invisible sheet — which is exactly how two negative tests failed, sixty seconds
     * each, with an error naming the backdrop rather than the modal that caused it.
     */
    @Step("Close the Add Observation form without saving")
    public void close() {
        if (isClosed()) {
            return;
        }
        Interactions.clickIfActionable(page, closeButton.first(), 5000);

        if (!isClosed()) {
            Locator cancel = page.locator("button.cancel:visible, button")
                    .filter(new Locator.FilterOptions()
                            .setHasText(Pattern.compile("^\\s*Cancel\\s*$", Pattern.CASE_INSENSITIVE)));
            Interactions.clickIfActionable(page, cancel.first(), 5000);
        }
        if (!isClosed()) {
            page.keyboard().press("Escape");
        }

        // The backdrop outlives the dialog by the length of its fade, so wait for the sheet
        // itself rather than for the form, or the next click lands on a dying overlay.
        try {
            page.locator(".modal-backdrop").first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN).setTimeout(10000));
        } catch (RuntimeException e) {
            System.out.println("The Add Observation backdrop did not clear after closing the form;"
                    + " the next action may be blocked by it.");
        }
    }
}
