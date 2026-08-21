package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.vendor.components.NavBar;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The screen a vendor answers an assessment on (/ControlDetails).
 *
 * ONE QUESTION AT A TIME. The left panel lists the sections and their questions, the right shows
 * the selected question with its mandatory Vendor Response and Vendor Comments, an optional
 * document upload, and "Save & Next" — which saves the current answer and advances. A separate
 * Submit at the top sends the whole assessment for review, and stays DISABLED until every
 * mandatory answer is in.
 *
 * COUNTS ARE READ, NEVER ASSUMED. The header carries "(Pending 3 Out Of 5)" and a progress
 * percentage, and four tiles count the questions by status. Tests calculate what those SHOULD
 * say from the question count the page itself reports, so the assertions hold for a template
 * with three questions or thirty.
 *
 * WHY SOME VALUES ARE PARSED FROM TEXT: the counters render as bare numbers inside layout
 * containers with no id and no distinguishing class — the number and its label are separate
 * elements. Matching "5 Questions Not Started" as text is what actually identifies the value;
 * an nth-child selector over the tile row would silently return the wrong count the moment the
 * application reorders them.
 */
public class AssessmentDetailPage extends BasePage {

    private static final String PATH = "/ControlDetails";

    /**
     * Budget for dismissing a popup that may already be closing itself. Short on purpose: this
     * is a best-effort tidy-up, not a wait the test depends on.
     */
    private static final int POPUP_DISMISS_TIMEOUT_MS = 5000;

    /** "(Pending 3 Out Of 5)" -> pending = 3, total = 5. */
    private static final Pattern PENDING_BANNER =
            Pattern.compile("Pending\\s+(\\d+)\\s+Out\\s+Of\\s+(\\d+)", Pattern.CASE_INSENSITIVE);

    /** "Question Status: Not Started" */
    private static final Pattern QUESTION_STATUS =
            Pattern.compile("Question Status:\\s*([A-Za-z ]+?)\\s{2,}|Question Status:\\s*([A-Za-z ]+)$",
                    Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);

    private final NavBar navBar;

    private final Locator responseField;
    private final Locator commentsField;
    private final Locator fileInput;
    private final Locator uploadButton;
    private final Locator saveAndNextButton;
    private final Locator submitButton;
    private final Locator progressBar;
    private final Locator questionStatusLabel;

    public AssessmentDetailPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);

        this.responseField = page.locator("#vendorresponse");
        this.commentsField = page.locator("#vendorcomments");
        this.fileInput = page.locator("#UploadFile");
        this.uploadButton = page.locator("button.newButton")
                .filter(new Locator.FilterOptions().setHasText("Upload Document"));
        this.saveAndNextButton = page.locator("button")
                .filter(new Locator.FilterOptions().setHasText("Save & Next"));
        this.submitButton = page.locator("button.btn-primary.float-right")
                .filter(new Locator.FilterOptions().setHasText("Submit"));
        this.progressBar = page.locator(".progress.tblpro");
        this.questionStatusLabel = page.getByText("Question Status:");
    }

    // ------------------------------------------------------------------
    // Load state
    // ------------------------------------------------------------------

    @Step("Wait for the assessment question screen")
    public AssessmentDetailPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        responseField.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && responseField.count() > 0;
    }

    public String getCurrentUrl() {
        return page.url();
    }

    /** The assessment's name as shown in this screen's header. */
    public String getAssessmentName() {
        Locator heading = page.locator("h1, h2, h3, .assessment-title, .page-title").first();
        return heading.count() > 0 ? heading.textContent().trim() : "";
    }

    // ------------------------------------------------------------------
    // Counts and progress — all read from the application, never assumed
    // ------------------------------------------------------------------

    private String pageText() {
        return page.locator("body").innerText().replaceAll("\\s+", " ");
    }

    /** Total questions in this assessment, from the page's own "Out Of n" banner. */
    public int getTotalQuestionCount() {
        Matcher m = PENDING_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen does not show its 'Pending x Out Of y' banner, so the question "
                            + "count cannot be read.");
        }
        return Integer.parseInt(m.group(2));
    }

    /** Questions still awaiting an answer, from the same banner. */
    public int getPendingCount() {
        Matcher m = PENDING_BANNER.matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "The screen does not show its 'Pending x Out Of y' banner.");
        }
        return Integer.parseInt(m.group(1));
    }

    /** The percentage the progress bar displays, e.g. 40 for "40%". */
    public int getProgressPercentage() {
        String text = progressBar.first().innerText().replaceAll("[^0-9]", "");
        if (text.isEmpty()) {
            throw new IllegalStateException("The progress bar shows no percentage.");
        }
        return Integer.parseInt(text);
    }

    /**
     * How many questions the tiles report in a given state, e.g. {@code "Not Started"}.
     *
     * Matched as "<n> Questions <state>" because that is how the tile reads; the number alone
     * appears in half a dozen places on this screen.
     */
    public int getQuestionCountWithStatus(String status) {
        Matcher m = Pattern.compile("(\\d+)\\s+Questions\\s+" + Pattern.quote(status),
                Pattern.CASE_INSENSITIVE).matcher(pageText());
        if (!m.find()) {
            throw new IllegalStateException(
                    "No tile reports a '" + status + "' count on this screen.");
        }
        return Integer.parseInt(m.group(1));
    }

    /**
     * Waits for the pending counter to reach a value, returning whatever it settled on.
     *
     * The header refreshes when the save completes, not when the spinner clears, so reading it
     * straight after Save & Next returns the PREVIOUS question's figures. That is a race this
     * class won on four consecutive runs and then lost, producing a textbook off-by-one on every
     * question — pending 5 where 4 was expected, then 4 where 3 was — for answers the application
     * had recorded perfectly. The auditor's review screen carries the same behaviour and the same
     * remedy.
     *
     * Returns the observed value rather than asserting, so the caller still owns the verdict and
     * a counter that genuinely never moves still fails.
     */
    public int awaitPendingCount(int expected) {
        return awaitCount(this::getPendingCount, expected);
    }

    /** As {@link #awaitPendingCount}, for one of the status tiles. */
    public int awaitQuestionCountWithStatus(String status, int expected) {
        return awaitCount(() -> getQuestionCountWithStatus(status), expected);
    }

    /** As {@link #awaitPendingCount}, for the progress percentage. */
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

    /** The status of the question currently displayed, e.g. "Not Started". */
    public String getCurrentQuestionStatus() {
        if (questionStatusLabel.count() == 0) {
            throw new IllegalStateException("The screen shows no 'Question Status:' label.");
        }
        String raw = questionStatusLabel.first().innerText().replaceAll("\\s+", " ").trim();
        return raw.replaceFirst("(?i)^Question Status:\\s*", "").trim();
    }

    /** The question text currently displayed, so a test can report WHICH question failed. */
    public String getCurrentQuestionText() {
        Locator readOnly = page.locator("textarea[readonly], .question-text").first();
        return readOnly.count() > 0 ? readOnly.textContent().trim() : "";
    }

    // ------------------------------------------------------------------
    // Answering
    // ------------------------------------------------------------------

    @Step("Enter the vendor response")
    public AssessmentDetailPage enterVendorResponse(String text) {
        focusAndFill(responseField.first(), text);
        return this;
    }

    @Step("Enter the vendor comments")
    public AssessmentDetailPage enterVendorComments(String text) {
        focusAndFill(commentsField.first(), text);
        return this;
    }

    public String getVendorResponse() {
        return responseField.first().inputValue();
    }

    public String getVendorComments() {
        return commentsField.first().inputValue();
    }

    /**
     * Attaches a document to the current question.
     *
     * Set straight on the file input rather than by clicking "Upload Document" first: that
     * button opens the operating system's file chooser, which is outside the page and cannot be
     * driven. Playwright's setInputFiles is the supported way to do this and is what the
     * auditor suite's UploadPage already does.
     */
    @Step("Upload {file}")
    public AssessmentDetailPage uploadFile(Path file) {
        waitForLoadingToFinish();
        fileInput.first().setInputFiles(file);
        waitForLoadingToFinish();
        return this;
    }

    public boolean isUploadAvailable() {
        return fileInput.count() > 0;
    }

    public boolean isUploadButtonVisible() {
        return isPresentAndVisible(uploadButton);
    }

    /** The names of documents currently attached to this question. */
    public java.util.List<String> getAttachedFileNames() {
        Locator attachments = page.locator("a[href*='Attachment'], .attachment-name, .filename");
        return attachments.allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    // ------------------------------------------------------------------
    // Saving and submitting
    // ------------------------------------------------------------------

    @Step("Save the answer and move to the next question")
    public AssessmentDetailPage clickSaveAndNext() {
        click(saveAndNextButton.first());
        waitForLoadingToFinish();
        dismissOutcomePopupIfPresent();
        waitForLoadingToFinish();
        return this;
    }

    public boolean isSaveAndNextEnabled() {
        return saveAndNextButton.count() > 0 && saveAndNextButton.first().isEnabled();
    }

    /**
     * True when Submit is offered.
     *
     * The application disables it until every mandatory answer is saved, which is the behaviour
     * TC10 exists to prove — so this reports the button's real state rather than trying to
     * work out whether it OUGHT to be enabled.
     */
    public boolean isSubmitEnabled() {
        return submitButton.count() > 0 && submitButton.first().isEnabled();
    }

    @Step("Submit the assessment")
    public AssessmentDetailPage submit() {
        click(submitButton.first());
        waitForLoadingToFinish();
        confirmIfAsked();
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Answers the "are you sure" prompt, if the application raises one.
     *
     * Waited for rather than probed: checking immediately after the click always sees nothing,
     * because the dialog has not rendered yet — the trap this framework has hit before with
     * logout and with deleting a deployment model.
     */
    private void confirmIfAsked() {
        Locator yes = page.locator(".alrt-btn:visible, button.modalbuttonok:visible")
                .filter(new Locator.FilterOptions().setHasText(
                        Pattern.compile("Yes|OK", Pattern.CASE_INSENSITIVE)));
        try {
            yes.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(15000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            return; // Some builds submit without confirming; that is not an error.
        }
        click(yes.first());
    }

    /**
     * The text of the success/failure popup, or "" when none is shown.
     *
     * Tolerates the popup closing itself while it is being read — that is a message we simply
     * did not catch, not a failure of the thing under test.
     */
    public String readOutcomeMessageIfPresent() {
        try {
            Locator popup = page.locator(".error-container:visible, .alrt-msg:visible");
            if (popup.count() == 0) {
                return "";
            }
            return popup.first().innerText().replaceAll("\\s+", " ").trim();
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * Clears the popup the application raises after a save or a submission, if there is one.
     *
     * Uses {@link com.framework.utils.Interactions#clickIfActionable} rather than a
     * count-then-click, because TPTrac dismisses this popup on its own: the element can vanish
     * between the check and the click, and a normal click then waits out the ENTIRE timeout for
     * something that has already gone. That is exactly what happened on the first run of this
     * class — the submission itself worked, and the test failed 60 seconds later trying to close
     * a popup that had closed itself. The framework provides clickIfActionable for precisely
     * this case; the vanished popup is the outcome we wanted, not an error.
     */
    public AssessmentDetailPage dismissOutcomePopupIfPresent() {
        com.framework.utils.Interactions.clickIfActionable(
                page, page.locator(".alrt-btn:visible, button.modalbuttoncancel:visible").first(),
                POPUP_DISMISS_TIMEOUT_MS);
        waitForOverlaysToClear();
        return this;
    }

    // ------------------------------------------------------------------
    // Leaving the screen
    // ------------------------------------------------------------------

    /**
     * Returns to the assessment listing.
     *
     * Goes through the Assessment tab rather than the header's back chevron: the chevron is an
     * unlabelled image with no stable handle, and the tab is a documented route that lands on
     * the same screen. If a reliable selector for the chevron turns up, this is the one place
     * that has to change.
     */
    @Step("Go back to the assessment listing")
    public AssessmentPage navigateBackToAssessments() {
        navBar.openTab(NavBar.ASSESSMENT_ROUTE);
        return new AssessmentPage(page).waitUntilLoaded();
    }

    public NavBar navBar() {
        return navBar;
    }
}
