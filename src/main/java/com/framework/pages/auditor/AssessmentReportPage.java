package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AddObservationDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The auditor's review of a submitted assessment (/Assessmentlist/asssessment-reports).
 *
 * The mirror of the vendor's answering screen: one question at a time, showing the vendor's
 * response, comments and evidence files, with the auditor's own comment box, an Observations
 * panel, a Rejected/Reviewed choice and Save & Next. A Submit at the top closes the review and
 * stays disabled until every question has been dealt with.
 *
 * Note the route: the application spells it "asssessment-reports", with three s's. Waiting on
 * the correct spelling would time out.
 *
 * LOCATORS ARE ANCHORED ON VISIBLE LABELS. The fields here carry no ids, but every one sits
 * under a printed caption — "Auditor Comments", "Observation Title" — so each control is found
 * as "the first field following its label". That survives restyling and reordering, which an
 * nth-child path over the form would not.
 */
public class AssessmentReportPage extends BasePage {

    private static final String PATH = "asssessment-reports";

    /** "Review Pending (5 Out Of 5)" -> pending = 5, total = 5. */
    private static final Pattern PENDING_BANNER =
            Pattern.compile("Review Pending\\s*\\(\\s*(\\d+)\\s*Out\\s+Of\\s+(\\d+)\\s*\\)",
                    Pattern.CASE_INSENSITIVE);

    private final NavBar navBar;

    private final Locator auditorComments;
    private final Locator addObservationButton;
    private final Locator reviewedRadio;
    private final Locator rejectedRadio;
    private final Locator saveAndNextButton;
    private final Locator submitButton;
    private final Locator questionsTile;
    private final Locator observationsTile;
    private final Locator backIcon;

    public AssessmentReportPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);

        // The ONLY textarea on this screen without an id. The Add Observation form's four all
        // carry one — obsDescription, impact, recommendation, comments — and sit in the DOM even
        // while that form is closed, so "no id" identifies this one exactly.
        //
        // Two label-anchored versions of this locator failed before it: walking from the caption
        // looks more descriptive, but the caption is not unique on the page and the walk kept
        // resolving to something hidden. The distinguishing property is the missing id, so that
        // is what this matches on.
        // Selected by EXCLUDING the four the Add Observation form owns, rather than by "has no
        // id". The auditor comment box renders with id="" — an empty attribute, not an absent
        // one — so textarea:not([id]) skips it, which cost a run to discover: the page reported
        // five textareas, one of them the very box the locator claimed was missing.
        this.auditorComments = page.locator(
                "textarea:not(#obsDescription):not(#impact):not(#recommendation):not(#comments)");
        this.addObservationButton = page.locator("button, a")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*\\+?\\s*Add\\s*$", Pattern.CASE_INSENSITIVE)));

        // The application's own ids. An earlier version of this class inferred these from a
        // screenshot and cost two runs; they are read from the live DOM now.
        this.reviewedRadio = page.locator("#review");
        this.rejectedRadio = page.locator("#reject");
        this.saveAndNextButton = page.locator("button.savebtn");
        this.submitButton = page.locator("button.btn-primary")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Submit\\s*$", Pattern.CASE_INSENSITIVE)));
        this.questionsTile = page.getByText("Questions", new Page.GetByTextOptions().setExact(false));
        this.observationsTile = page.locator("xpath=//*[normalize-space(text())='Observations']");
        this.backIcon = page.locator("xpath=(//img[contains(@src,'back')] | //img[contains(@src,'arrow')]"
                + " | //*[contains(@class,'back')])[1]");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    /**
     * Waits for the review screen.
     *
     * Anchored on the review-status radio, NOT on the auditor comment box. That is a correction
     * of a real mistake: three runs failed here waiting sixty seconds for the one control on the
     * screen that carries no id, and the timeout said nothing about why. The radio is a stable
     * id the application ships (#review) and it appears with the question, so it answers the
     * only question this method should be asking — is the review form on screen.
     *
     * The comment box is then located when it is actually used, where a failure can name what it
     * found instead of expiring anonymously.
     */
    @Step("Wait for the Assessment Report screen")
    public AssessmentReportPage waitUntilLoaded() {
        awaitUrlContaining(PATH);
        waitForLoadingToFinish();
        reviewedRadio.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.ATTACHED));
        return this;
    }

    /**
     * Waits for the address bar to hold a fragment, by polling rather than by glob.
     *
     * {@code page.waitForURL("**asssessment-reports**")} expired here on five consecutive runs
     * while the browser was demonstrably ALREADY on that page — the route carries a query string
     * ({@code ?isFrameworkBased=false&previousUrl=%2FAssessmentlist}) and the glob would not
     * match it. Five minutes of wall-clock and four wrong diagnoses came out of trusting a
     * pattern match that could not be inspected.
     *
     * A substring check on the URL asks the same question with nothing to misread, and when it
     * does fail it reports where the browser actually is.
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

    /**
     * The auditor comment box, with a diagnosis rather than a timeout when it is not there.
     *
     * A locator that matches nothing produces an anonymous sixty-second expiry; this reports
     * what the screen actually holds, so the next fix starts from evidence.
     */
    private Locator auditorCommentBox() {
        if (auditorComments.count() == 0) {
            throw new IllegalStateException(
                    "The auditor comment box is not on the review screen. Textareas present: "
                            + page.locator("textarea").count() + " (ids: "
                            + page.locator("textarea").evaluateAll(
                                    "els => els.map(e => e.id || '(none)').join(', ')")
                            + "). URL: " + page.url());
        }
        return auditorComments.first();
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && reviewedRadio.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    private String pageText() {
        return page.locator("body").innerText().replaceAll("\\s+", " ");
    }

    // ------------------------------------------------------------------
    // Counters — read from the application, never assumed
    // ------------------------------------------------------------------

    public int getTotalQuestionCount() {
        Matcher m = PENDING_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The review screen does not show its 'Review Pending (x Out Of y)' banner.");
        }
        return Integer.parseInt(m.group(2));
    }

    public int getReviewPendingCount() {
        Matcher m = PENDING_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The review screen does not show its 'Review Pending (x Out Of y)' banner.");
        }
        return Integer.parseInt(m.group(1));
    }

    /**
     * Waits for the review-pending counter to reach a value, returning whatever it settled on.
     *
     * The header refreshes after Save & Next completes, not when the spinner clears, so reading
     * it straight afterwards returns the PREVIOUS question's figures. That produced a textbook
     * off-by-one across a whole run — pending 5 where 4 was expected, then 4 where 3 was, all
     * five questions — for a review the application was recording perfectly well.
     *
     * Returns the observed value rather than asserting, so the caller still owns the verdict and
     * a counter that genuinely never moves still fails.
     */
    public int awaitReviewPendingCount(int expected) {
        return awaitCount(this::getReviewPendingCount, expected);
    }

    /** As {@link #awaitReviewPendingCount}, for one of the status tiles. */
    public int awaitQuestionCountWithStatus(String status, int expected) {
        return awaitCount(() -> getQuestionCountWithStatus(status), expected);
    }

    /** As {@link #awaitReviewPendingCount}, for the progress percentage. */
    public int awaitProgressPercentage(int expected) {
        return awaitCount(this::getProgressPercentage, expected);
    }

    private int awaitCount(java.util.function.IntSupplier read, int expected) {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        int actual = read.getAsInt();
        for (int waited = 0; waited < budget && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = read.getAsInt();
        }
        return actual;
    }

    /** Count from one of the tiles, e.g. "Review Pending", "Reviewed", "Rejected". */
    public int getQuestionCountWithStatus(String status) {
        Matcher m = Pattern.compile("(\\d+)\\s+Questions\\s+" + Pattern.quote(status),
                Pattern.CASE_INSENSITIVE).matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException("No tile reports a '" + status + "' count.");
        }
        return Integer.parseInt(m.group(1));
    }

    /** The percentage shown by the review progress bar. */
    public int getProgressPercentage() {
        Locator bar = page.locator(".progress, .progress-bar, [class*='progress']");
        for (int i = 0; i < bar.count(); i++) {
            String text = bar.nth(i).innerText().replaceAll("[^0-9]", "");
            if (!text.isEmpty()) {
                return Integer.parseInt(text);
            }
        }
        // The bar can render as a filled div with no text; fall back to the counts, which are
        // the same information and are always printed.
        int total = getTotalQuestionCount();
        return total == 0 ? 0 : (int) Math.round(((total - getReviewPendingCount()) * 100.0) / total);
    }

    /** The status of the question currently displayed, e.g. "Review Pending". */
    public String getCurrentQuestionStatus() {
        Locator status = page.locator("xpath=//*[contains(text(),'Status:')]");
        if (status.count() == 0) {
            throw new IllegalStateException("The screen shows no per-question 'Status:' label.");
        }
        String raw = status.last().innerText().replaceAll("\\s+", " ").trim();
        Matcher m = Pattern.compile("Status:\\s*([A-Za-z ]+)").matcher(raw);
        return m.find() ? m.group(1).trim() : raw;
    }

    /** The question text currently under review, so a failure can name it. */
    public String getCurrentQuestionText() {
        Locator cell = page.locator("xpath=//table//td[2]").first();
        return cell.count() > 0 ? cell.innerText().trim() : "";
    }

    /** The evidence files the vendor attached to the current question. */
    public List<String> getEvidenceFileNames() {
        return page.locator("xpath=//*[contains(text(),'Evidence Files')]/following::a")
                .allTextContents().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    // ------------------------------------------------------------------
    // Reviewing a question
    // ------------------------------------------------------------------

    @Step("Enter the auditor comment")
    public AssessmentReportPage enterAuditorComment(String comment) {
        focusAndFill(auditorCommentBox(), comment);
        return this;
    }

    public String getAuditorComment() {
        return auditorCommentBox().inputValue();
    }

    @Step("Open the Add Observation form")
    public AddObservationDialog openAddObservation() {
        click(addObservationButton.first());
        waitForLoadingToFinish();
        return new AddObservationDialog(page).waitUntilVisible();
    }

    @Step("Mark the question Reviewed")
    public AssessmentReportPage selectReviewed() {
        click(reviewedRadio.first());
        return this;
    }

    @Step("Mark the question Rejected")
    public AssessmentReportPage selectRejected() {
        click(rejectedRadio.first());
        return this;
    }

    public boolean isSaveAndNextEnabled() {
        return saveAndNextButton.count() > 0 && saveAndNextButton.first().isEnabled();
    }

    @Step("Save the review and move to the next question")
    public AssessmentReportPage clickSaveAndNext() {
        click(saveAndNextButton.first());
        waitForLoadingToFinish();
        dismissOutcomePopupIfPresent();
        waitForLoadingToFinish();
        return this;
    }

    /** Observation names listed against the current question. */
    public List<String> getObservationNamesForCurrentQuestion() {
        return page.locator("xpath=//*[contains(text(),'Observation Name')]/following::td[1]")
                .allTextContents().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    // ------------------------------------------------------------------
    // Submitting the review
    // ------------------------------------------------------------------

    public boolean isSubmitEnabled() {
        return submitButton.count() > 0 && submitButton.first().isEnabled();
    }

    @Step("Submit the review")
    public AssessmentReportPage submit() {
        click(submitButton.first());
        waitForLoadingToFinish();
        confirmIfAsked();
        waitForLoadingToFinish();
        return this;
    }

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

    public String readOutcomeMessageIfPresent() {
        try {
            Locator popup = page.locator(".error-container:visible, .alrt-msg:visible");
            return popup.count() == 0 ? ""
                    : popup.first().innerText().replaceAll("\\s+", " ").trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * Clears the popup the application raises after a save.
     *
     * clickIfActionable, not count-then-click: TPTrac closes this popup itself, and a normal
     * click on an element that has already gone waits out the whole timeout. That exact mistake
     * cost a full minute on the vendor side before it was fixed.
     */
    public AssessmentReportPage dismissOutcomePopupIfPresent() {
        Interactions.clickIfActionable(page,
                page.locator(".alrt-btn:visible, button.modalbuttoncancel:visible").first(), 5000);
        waitForOverlaysToClear();
        return this;
    }

    // ------------------------------------------------------------------
    // Observations panel and leaving the screen
    /**
     * Opens the Observations view from the left-hand summary tile.
     *
     * Scoped to div.leftfilter — the clickable tile that reads "n Observations". The word also
     * appears as the label beside the +Add link on the question form, and an unscoped match
     * there opens the Add Observation modal instead, which looks like an empty panel to a test.
     */
    /**
     * Opens the Observation Planning view — a DIFFERENT tile from the Observations one above.
     *
     * The screen carries three tiles: "n Questions", "n Observation Planning" and
     * "n Observations". An observation the auditor raises lands in Observation Planning and
     * stays there while it is Initiated or Plan Awaited; the Observations tile counts the later
     * stage and reads 0 for a freshly reviewed assessment. Probed on 29 Sep 2026: with five
     * observations raised and the review submitted, the tiles read "5 Observation Planning" and
     * "0 Observations", and only the planning view lists Title 1-5.
     *
     * Note the singular: the planning tile says "Observation Planning", so it does NOT match a
     * hasText("Observations") filter — which is exactly how a test looking for the raised
     * observations ended up on the empty tile and reported that the panel listed nothing.
     */
    @Step("Open the Observation Planning panel")
    public AssessmentReportPage openObservationPlanningPanel() {
        click(page.locator("div.leftfilter")
                .filter(new Locator.FilterOptions().setHasText("Observation Planning")).first());
        waitForLoadingToFinish();
        return this;
    }

    @Step("Open the Observations panel")
    public AssessmentReportPage openObservationsPanel() {
        click(page.locator("div.leftfilter")
                .filter(new Locator.FilterOptions().setHasText("Observations")).first());
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Opens one observation by its title from the Observations view.
     *
     * The view shows observations ONE AT A TIME as a detail panel, not as a grid — which is why
     * an earlier table-based reader found nothing at all and reported "the panel lists nothing"
     * for five observations that were plainly there.
     */
    @Step("Open the observation {title}")
    public AssessmentReportPage openObservation(String title) {
        Locator entry = page.getByText(title, new Page.GetByTextOptions().setExact(true));
        if (entry.count() == 0) {
            throw new IllegalStateException("The observation '" + title
                    + "' is not listed in the Observations panel. Panel shows: "
                    + pageText().substring(0, Math.min(400, pageText().length())));
        }
        click(entry.first());
        waitForLoadingToFinish();
        return this;
    }

    /**
     * The status of the observation currently displayed, e.g. "Open".
     *
     * Read from the panel's own "Observation Status : Open" caption, the only place this view
     * states it.
     */
    public String getCurrentObservationStatus() {
        // TO THE END OF THE LINE, not [A-Za-z]+. Every status this screen shows after the vendor
        // has responded is more than one word — "Claim Closed", "Claim Closed Approved", "Waiver
        // Request Rejected" — and a single-word capture silently returned "Claim" for all three,
        // so an assertion for "Claim Closed" failed against a screen that plainly said it.
        //
        // MATCHED AGAINST THE RAW TEXT, with its line breaks intact, and NOT against pageText():
        // that helper collapses every run of whitespace — newlines included — into single
        // spaces, which turned "up to the end of the line" into "up to the end of the page". The
        // status came back as "Claim Closed Observation Title Title 1 Question Section ...".
        // The caption's value ends at the line break, so the line break has to survive to read
        // it. [^\r\n]+ then means exactly what it says.
        String raw = page.locator("body").innerText();
        Matcher m = Pattern.compile("Observation Status\\s*:\\s*([^\\r\\n]+)").matcher(raw);
        if (!m.find()) {
            throw new IllegalStateException(
                    "The Observations panel does not show an 'Observation Status :' caption.");
        }
        String status = m.group(1);
        return status == null ? "" : status.trim();
    }

    // ------------------------------------------------------------------
    // Submitting the approved remediation plans (Observation Planning)
    //
    // A DIFFERENT BUTTON FROM observationSubmitButton(). That one is "button.submitbtn", the
    // class the later Observations screen uses; the planning screen's Submit is a plain
    // "btn btn-primary", so the other locator matches NOTHING here — count 0, which reads as
    // "not enabled" and makes clickWhenEnabled wait out its whole budget before reporting
    // "the 'Submit' control never became enabled". That cost the 30 Sep 2026 investigation a
    // detour: the raw DOM plainly showed an enabled Submit while the page object insisted there
    // was none.
    //
    // :visible is load-bearing. The review's own Submit stays in the DOM behind this screen, and
    // an unscoped .first() resolves to that stale control instead.
    // ------------------------------------------------------------------

    private Locator planSubmitButton() {
        return page.locator("button.btn-primary:visible")
                .filter(new Locator.FilterOptions()
                        .setHasText(Pattern.compile("^\\s*Submit\\s*$", Pattern.CASE_INSENSITIVE)));
    }

    /** True once every plan carries a verdict and the application will accept the submission. */
    public boolean isPlanSubmitEnabled() {
        Locator submit = planSubmitButton();
        return submit.count() > 0 && submit.first().isEnabled();
    }

    /**
     * Waits for the planning Submit to become usable.
     *
     * Worth waiting rather than reading once: immediately after the last approval the screen has
     * not caught up, and a single read there returns false against a button that is enabled a
     * moment later.
     *
     * @return true if it became enabled within the timeout
     */
    public boolean awaitPlanSubmitEnabled() {
        int budget = com.framework.utils.ConfigReader.getTimeout();
        for (int waited = 0; waited < budget; waited += 250) {
            if (isPlanSubmitEnabled()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    /** Submits the approved plans, answering the confirmation the application raises. */
    @Step("Submit the approved observation plans")
    public AssessmentReportPage submitObservationPlans() {
        Interactions.clickWhenEnabled(page, planSubmitButton().first(), "Submit");
        waitForLoadingToFinish();
        confirmIfAsked();
        waitForLoadingToFinish();
        return this;
    }

    // Deliberately no getCurrentObservationTitle(): the caption "Observation Title" also appears
    // in the Add Observation modal, which this application keeps pre-rendered and hidden in the
    // DOM at all times, so any text-based read of it captures the modal's copy rather than the
    // panel's. The observation being displayed is already known — the caller opened it by name.

    /**
     * Returns to the review listing.
     *
     * Tries the header's back control first, since that is the documented path, and falls back
     * to the menu when it cannot be identified — the destination and the assertion are the same
     * either way.
     */
    @Step("Go back to the Assessment Review listing")
    public AssessmentReviewPage navigateBack() {
        if (Interactions.clickIfActionable(page, backIcon.first(), 5000)) {
            waitForLoadingToFinish();
            if (page.url().contains("/Assessmentlist")
                    && !page.url().contains(PATH)) {
                return new AssessmentReviewPage(page).waitUntilLoaded();
            }
        }
        return navBar.openAssessmentReview();
    }

    public NavBar navBar() {
        return navBar;
    }

    // ==================================================================
    // Auditor approval of the vendor's observation responses
    // ==================================================================
    //
    // The second half of the observation lifecycle. The vendor answers each observation and
    // submits it (Claim Closed); the auditor then reviews that response, APPROVES it (Claim
    // Closed Approved) and SUBMITS it, which finally closes the observation.
    //
    // Every selector below was read from the live application rather than inferred, because the
    // markup here is full of traps that look nothing like what the screen suggests:
    //
    //   - the comment box's id is "currentObservation.AuditorComments" — the dot makes "#id"
    //     invalid CSS, so it is matched by attribute;
    //   - the three list filters share ONE id ("statusObs") and all carry value="on", so neither
    //     id nor value can tell them apart — only their wrapper's text can;
    //   - the status tiles have class names that contradict their labels: the "Claim Closed
    //     Approved" tile carries class "extreqapp", the same class as "Extension Request
    //     Approved". Matching a tile by class would silently read the wrong number.

    /** The observation statuses this screen reports, as the application spells them. */
    public static final String STATUS_CLAIM_CLOSED = "Claim Closed";
    public static final String STATUS_CLAIM_CLOSED_APPROVED = "Claim Closed Approved";
    public static final String STATUS_CLOSED = "Closed";

    /** Status tile captions. */
    public static final String TILE_OBSERVATION_OPEN = "Observation Open";
    public static final String TILE_OBSERVATION_CLOSED = "Observation Closed";
    public static final String TILE_CLAIM_CLOSED = "Claim Closed";
    public static final String TILE_CLAIM_CLOSED_APPROVED = "Claim Closed Approved";
    public static final String TILE_CLAIM_CLOSED_REJECTED = "Claim Closed Rejected";

    /** Left-hand list filters. */
    public static final String FILTER_SUBMITTED = "Submitted";
    public static final String FILTER_NOT_SUBMITTED = "Not Submitted";
    public static final String FILTER_ALL = "All";

    /** "Closed Observations (0 Out Of 5)" -> closed = 0, total = 5. */
    private static final Pattern CLOSED_BANNER = Pattern.compile(
            "Closed\\s+Observations\\s*\\(\\s*(\\d+)\\s*Out\\s+Of\\s+(\\d+)\\s*\\)",
            Pattern.CASE_INSENSITIVE);

    /** How long a status may take to settle after an Approve or a Submit. */
    private static final int OBSERVATION_SETTLE_MS = 15000;

    private Locator reviewCommentsBox() {
        // By attribute, not by "#currentObservation.AuditorComments" — a dot in an id is a class
        // separator in CSS, so that selector would look for an element with id
        // "currentObservation" and class "AuditorComments", and find nothing.
        return page.locator("textarea[id='currentObservation.AuditorComments'], "
                + "textarea[name='currentObservation.AuditorComments']");
    }

    private Locator approveButton() {
        return page.locator("button.btnapproved:visible");
    }

    private Locator rejectButton() {
        return page.locator("button.btnrejected:visible");
    }

    private Locator observationSubmitButton() {
        return page.locator("button.submitbtn:visible");
    }

    // ------------------------------------------------------------------
    // Tabs
    // ------------------------------------------------------------------

    @Step("Open the Vendor Response tab")
    public AssessmentReportPage openVendorResponseTab() {
        click(page.getByText("Vendor Response", new Page.GetByTextOptions().setExact(true)).first());
        waitForLoadingToFinish();
        return this;
    }

    @Step("Open the Observation tab")
    public AssessmentReportPage openObservationDetailTab() {
        click(page.getByText("Observation", new Page.GetByTextOptions().setExact(true)).first());
        waitForLoadingToFinish();
        return this;
    }

    // ------------------------------------------------------------------
    // Reviewing one observation
    // ------------------------------------------------------------------

    /** True when the observation list offers this title. */
    public boolean isObservationListed(String title) {
        return page.getByText(title, new Page.GetByTextOptions().setExact(true)).count() > 0;
    }

    @Step("Enter the auditor's review comments")
    public AssessmentReportPage enterReviewComments(String comment) {
        focusAndFill(reviewCommentsBox().first(), comment);
        return this;
    }

    public String getReviewComments() {
        return reviewCommentsBox().first().inputValue();
    }

    public boolean isApproveEnabled() {
        return approveButton().count() > 0 && approveButton().first().isEnabled();
    }

    public boolean isRejectOffered() {
        return rejectButton().count() > 0;
    }

    /**
     * Whether Submit is available for the observation on screen.
     *
     * It stays disabled until the response has been approved, which is the application enforcing
     * the order of the flow: approve first, then submit.
     */
    public boolean isObservationSubmitEnabled() {
        return observationSubmitButton().count() > 0
                && observationSubmitButton().first().isEnabled();
    }

    /**
     * Approves the vendor's response WITHOUT waiting for a result.
     *
     * For negative tests, which need the application's refusal rather than a state change — an
     * approval with no review comments, for instance.
     */
    @Step("Click Approve")
    public AssessmentReportPage approve() {
        Interactions.click(page, approveButton().first());
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Approves and waits for the application to record it.
     *
     * The wait is on the OBSERVATION STATUS, not on the click. A click that the application
     * drops looks identical to one it accepts — that exact failure mode cost this framework a
     * full investigation on the vendor side of this same screen, where five observations were
     * reported submitted and only one had been. Proving the status moved to "Claim Closed
     * Approved" is the only honest confirmation available here.
     *
     * @return the status the observation settled on, for the caller to assert
     */
    @Step("Approve the vendor response and wait for it to be recorded")
    public String approveExpectingSuccess() {
        Interactions.clickWhenEnabled(page, approveButton(), "Approve");
        waitForLoadingToFinish();
        dismissOutcomePopupIfPresent();
        return awaitObservationStatus(STATUS_CLAIM_CLOSED_APPROVED);
    }

    @Step("Reject the vendor response")
    public AssessmentReportPage reject() {
        Interactions.click(page, rejectButton().first());
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Submits the approved observation and waits for it to close.
     *
     * Same reasoning as {@link #approveExpectingSuccess()}: confirmed by the status reaching
     * "Closed", never by the click having been issued.
     *
     * @return the status the observation settled on
     */
    @Step("Submit the approved observation")
    public String submitObservationExpectingSuccess() {
        Interactions.clickWhenEnabled(page, observationSubmitButton(), "Submit");
        waitForLoadingToFinish();
        dismissOutcomePopupIfPresent();
        return awaitObservationStatus(STATUS_CLOSED);
    }

    /** Polls the panel's status caption until it reads {@code expected}, or the budget runs out. */
    public String awaitObservationStatus(String expected) {
        String actual = safeObservationStatus();
        for (int waited = 0; waited < OBSERVATION_SETTLE_MS && !expected.equalsIgnoreCase(actual);
                waited += 250) {
            page.waitForTimeout(250);
            actual = safeObservationStatus();
        }
        return actual;
    }

    /** The status caption, or "" when the panel is not showing one. */
    private String safeObservationStatus() {
        try {
            return getCurrentObservationStatus();
        } catch (RuntimeException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------
    // Counters, tiles and the progress bar
    // ------------------------------------------------------------------

    /**
     * A count from one of the observation status tiles.
     *
     * Read from the tile ELEMENTS and matched on their text, deliberately. Two other approaches
     * are wrong here and both look reasonable:
     *
     *   - by class: the tiles' classes do not match their labels ("Claim Closed Approved" is
     *     class "extreqapp", shared with "Extension Request Approved");
     *   - by page text: each tile renders its number and caption on SEPARATE LINES ("0",
     *     "Claim Closed", "Approved"), so a regex expecting "0 Claim Closed Approved" with real
     *     spaces never matches.
     *
     * The tile's own innerText is therefore flattened to single spaces before comparing, and the
     * comparison is exact so that "Claim Closed" cannot match the "Claim Closed Approved" tile.
     */
    public int getObservationTileCount(String tileLabel) {
        Locator tiles = page.locator("div.statusfilterbox");
        int count = tiles.count();
        for (int i = 0; i < count; i++) {
            String text = tiles.nth(i).innerText().replaceAll("\\s+", " ").trim();
            Matcher m = Pattern.compile("^(\\d+)\\s+(.+)$").matcher(text);
            if (m.matches() && m.group(2).trim().equalsIgnoreCase(tileLabel)) {
                return Integer.parseInt(m.group(1));
            }
        }
        throw new IllegalStateException("No observation tile is labelled '" + tileLabel
                + "'. Tiles present: " + describeTiles());
    }

    /** Waits for a tile to reach a value, returning whatever it settled on. */
    public int awaitObservationTileCount(String tileLabel, int expected) {
        int actual = getObservationTileCount(tileLabel);
        for (int waited = 0; waited < OBSERVATION_SETTLE_MS && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = getObservationTileCount(tileLabel);
        }
        return actual;
    }

    private String describeTiles() {
        Locator tiles = page.locator("div.statusfilterbox");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < tiles.count(); i++) {
            out.append('[').append(tiles.nth(i).innerText().replaceAll("\\s+", " ").trim())
                    .append(']');
        }
        return out.length() == 0 ? "(none)" : out.toString();
    }

    /** How many observations the banner counts as closed. */
    public int getClosedObservationCount() {
        return bannerGroup(1);
    }

    /** How many observations the assessment holds, from the same banner. */
    public int getObservationTotalFromBanner() {
        return bannerGroup(2);
    }

    private int bannerGroup(int group) {
        Matcher m = CLOSED_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen does not show its 'Closed Observations (n Out Of m)' banner.");
        }
        return Integer.parseInt(m.group(group));
    }

    /** Waits for the closed count to reach a value, returning what it settled on. */
    public int awaitClosedObservationCount(int expected) {
        int actual = getClosedObservationCount();
        for (int waited = 0; waited < OBSERVATION_SETTLE_MS && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = getClosedObservationCount();
        }
        return actual;
    }

    /**
     * The observation progress bar, as a whole percentage.
     *
     * The application states it only as the bar's inline width ("width: 100%") — there is no
     * percentage text anywhere on this screen, which is why this reads a style rather than a
     * caption.
     */
    public int getObservationProgressPercentage() {
        // SCOPED TO THE OBSERVATIONS BAR, via its own container. "div.progress-bar" alone takes
        // the FIRST such element on the page, and this screen carries more than one — the
        // questions view has its own. Locally the observations bar happened to be first and the
        // reading was right by luck; on the Jenkins run it resolved to the other one and reported
        // 0% while the banner beside it already said 5 of 5 closed. A test that contradicts the
        // screen next to it is worse than no test.
        Locator bar = page.locator("div.progress.tblpro div.progress-bar").first();
        if (bar.count() == 0) {
            // The container class is the application's, so it could be restyled. Falling back
            // keeps the reading working rather than failing over a class name.
            bar = page.locator("div.progress-bar").first();
        }
        if (bar.count() == 0) {
            throw new IllegalStateException("The observations view shows no progress bar.");
        }
        // READ THE CLASS FIRST. The application states the percentage as a utility class —
        // "progress-bar w-pct-100" — and leaves the style attribute EMPTY. Reading only the
        // inline width therefore reported 0% for a bar that was plainly full, and did it twice:
        // once against a screen whose banner beside it said "Closed Observations (5 Out Of 5)".
        //
        // The inline style is still read as a fallback because the application does use it in
        // some states (an earlier reading of this same bar showed style width 0%), and the
        // rendered geometry as a last resort, so the value survives either representation.
        String classes = bar.getAttribute("class");
        if (classes != null) {
            Matcher fromClass = Pattern.compile("w-pct-(\\d+)").matcher(classes);
            if (fromClass.find()) {
                return Integer.parseInt(fromClass.group(1));
            }
        }

        String style = bar.getAttribute("style");
        if (style != null) {
            Matcher fromStyle = Pattern.compile("width\\s*:\\s*(\\d+(?:\\.\\d+)?)%").matcher(style);
            if (fromStyle.find()) {
                return (int) Math.round(Double.parseDouble(fromStyle.group(1)));
            }
        }
        return renderedPercentage(bar);
    }

    /**
     * The bar's width as a percentage of its track, measured from what the browser actually drew.
     *
     * Independent of how the application chose to express the width — class, inline style or
     * stylesheet — so it keeps working if that changes again.
     */
    private int renderedPercentage(Locator bar) {
        try {
            Object ratio = bar.evaluate(
                    "e => { const p = e.parentElement; if (!p) return 0;"
                            + " const w = e.getBoundingClientRect().width;"
                            + " const t = p.getBoundingClientRect().width;"
                            + " return t > 0 ? Math.round((w / t) * 100) : 0; }");
            return ratio instanceof Number ? ((Number) ratio).intValue() : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Waits for the progress bar to reach a percentage, returning what it settled on. */
    public int awaitObservationProgress(int expected) {
        int actual = getObservationProgressPercentage();
        for (int waited = 0; waited < OBSERVATION_SETTLE_MS && actual != expected; waited += 250) {
            page.waitForTimeout(250);
            actual = getObservationProgressPercentage();
        }
        return actual;
    }

    // ------------------------------------------------------------------
    // The Submitted / Not Submitted / All filter
    // ------------------------------------------------------------------

    /**
     * Narrows the observation list to Submitted, Not Submitted or All.
     *
     * Selected by the WRAPPER'S TEXT because nothing else distinguishes these three controls:
     * all three radios share the id "statusObs" and the value "on", and none has a
     * {@code label[for]}. An id- or value-based selector would always resolve to the first of
     * the three, silently filtering by "Submitted" whatever was asked for.
     *
     * {@code check()} rather than {@code click()}, for the reason the vendor screen documents:
     * these radios sit under styled wrappers that swallow pointer events, so a positional click
     * can land on the neighbouring control and select the exact opposite filter.
     */
    @Step("Filter the observations by {which}")
    public AssessmentReportPage filterObservationsBy(String which) {
        Locator radios = page.locator("input[type='radio'][name='status']");
        int count = radios.count();
        for (int i = 0; i < count; i++) {
            Locator radio = radios.nth(i);
            String wrapper = radio.locator("xpath=..").innerText().replaceAll("\\s+", " ").trim();
            if (wrapper.equalsIgnoreCase(which)) {
                radio.check();
                waitForLoadingToFinish();
                return this;
            }
        }
        throw new IllegalStateException("The observation list offers no '" + which + "' filter.");
    }
}
