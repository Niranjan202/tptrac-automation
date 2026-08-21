package com.framework.tests.vendor;

import com.framework.base.VendorBaseTest;
import com.framework.pages.vendor.AssessmentDetailPage;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.LoginPage;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Vendor → Assessment → answering and submitting an assessment (TC01-TC13).
 *
 * ONE JOURNEY, NOT A BAG OF TESTS. Every method here is a step in a single business flow that
 * runs start to finish: find the assessment the auditor scheduled, open it, answer all of its
 * questions, submit it, confirm it reaches Submitted, and log out. That is why they are chained
 * with {@code dependsOnMethods} — a later step asserted against an assessment that an earlier
 * step failed to answer would report a defect that is really just fallout. Separate from
 * {@link VendorAssessment}, which only READS the listing and can run any time.
 *
 * SUBMISSION IS ONE-WAY. Once submitted the assessment is Submitted for good; it only returns
 * to Pending when the auditor suite schedules a new one. So this class expects a freshly
 * scheduled assessment, and re-running it without one will correctly fail at TC03, where the
 * questions are no longer Not Started.
 *
 * NOTHING IS HARDCODED TO FIVE. The question count comes from the application, and the expected
 * pending count and progress percentage are computed from it, so a template with a different
 * number of questions needs no change here.
 */
@Story("Vendor - Assessment submission")
public class VendorAssessmentSubmission extends VendorBaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/vendor-assessment.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader assessments =
            PropertyDataReader.of("test-data/assessments.properties");

    private static final String ASSESSMENT_NAME = templates.get("template.name");
    private static final String PERIODICITY = assessments.get("assessment.periodicity");

    private static final String RESPONSE = data.get("vendorAssessment.response.text");
    private static final String COMMENTS = data.get("vendorAssessment.comments.text");
    private static final String NOT_STARTED = data.get("vendorAssessment.question.notStarted");
    private static final String REVIEW_PENDING = data.get("vendorAssessment.question.reviewPending");

    /** Carried between the ordered steps of this one journey. */
    private static int totalQuestions;

    // =====================================================================
    // TC01 - Login and assessment listing validation
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the scheduled assessment is listed as Pending with No Observations and a valid window")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Signs in, opens the Assessment tab, and identifies the assessment the auditor "
            + "scheduled — by name, not by position — then validates every column it shows. A "
            + "first-time scheduled assessment must be Pending with No Observations.")
    public void assessmentIsListedWithExpectedDetails() {
        AssessmentPage listing = loginAndOpenAssessments();

        Assert.assertTrue(listing.hasAssessment(ASSESSMENT_NAME),
                "The assessment '" + ASSESSMENT_NAME + "' is not listed for this vendor. Rows "
                        + "found: " + listing.getDisplayedAssessmentNames() + ". It is created by "
                        + "the auditor suite, so this means no assessment was scheduled.");

        Map<String, String> row = listing.getRowFor(ASSESSMENT_NAME);
        Assert.assertEquals(row.get(AssessmentPage.COL_PERIODICITY), PERIODICITY,
                "Wrong periodicity. Row: " + row);
        Assert.assertEquals(row.get(AssessmentPage.COL_STATUS),
                data.get("vendorAssessment.status.pending"),
                "A first-time scheduled assessment must be Pending. Row: " + row);
        Assert.assertEquals(row.get(AssessmentPage.COL_OBSERVATION_STATUS),
                data.get("vendorAssessment.observationStatus.none"),
                "A first-time scheduled assessment must have no observations. Row: " + row);
        Assert.assertFalse(row.get(AssessmentPage.COL_START).isBlank(), "Start Date is empty");
        Assert.assertFalse(row.get(AssessmentPage.COL_END).isBlank(), "End Date is empty");
    }

    // =====================================================================
    // TC02 - Open the correct assessment
    // =====================================================================

    @Test(priority = 2, dependsOnMethods = "assessmentIsListedWithExpectedDetails",
            description = "TC02 - Verify that the view action opens the same assessment that was validated")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the assessment through its own row's eye icon and confirms the screen "
            + "that opens belongs to that assessment — not to whichever row happened to be first.")
    public void viewActionOpensTheCorrectAssessment() {
        AssessmentDetailPage detail = loginAndOpenAssessments().openAssessment(ASSESSMENT_NAME);

        Assert.assertTrue(detail.isLoaded(),
                "The assessment did not open. URL: " + detail.getCurrentUrl());

        String opened = detail.getAssessmentName();
        Assert.assertTrue(opened.isEmpty() || opened.contains(ASSESSMENT_NAME),
                "The view action opened '" + opened + "' instead of '" + ASSESSMENT_NAME + "'.");
    }

    // =====================================================================
    // TC03 / TC04 - Initial state before any response is entered
    // =====================================================================

    @Test(priority = 3, dependsOnMethods = "viewActionOpensTheCorrectAssessment",
            description = "TC03 - Verify that every question starts Not Started with the full pending count and 0% progress")
    @Severity(SeverityLevel.BLOCKER)
    @Description("An unanswered assessment must report every question as Not Started, a pending "
            + "count equal to the question count, and 0% progress. The expected values are "
            + "derived from the number of questions the application itself reports.")
    public void everyQuestionStartsNotStarted() {
        AssessmentDetailPage detail = openTheAssessment();

        totalQuestions = detail.getTotalQuestionCount();
        Assert.assertTrue(totalQuestions > 0,
                "The assessment reports no questions, so there is nothing to answer.");

        Assert.assertEquals(detail.getPendingCount(), totalQuestions,
                "Before any answer, every question should be pending.");
        Assert.assertEquals(detail.getQuestionCountWithStatus(NOT_STARTED), totalQuestions,
                "Before any answer, every question should be Not Started.");
        Assert.assertEquals(detail.getQuestionCountWithStatus(REVIEW_PENDING), 0,
                "No question should be Review Pending before the vendor has answered anything.");
        Assert.assertEquals(detail.getProgressPercentage(), 0,
                "Progress should be 0% before any answer.");
        Assert.assertEquals(detail.getCurrentQuestionStatus(), NOT_STARTED,
                "The first question should be Not Started.");
    }

    // =====================================================================
    // TC10 (negative half) - Submit is refused while answers are missing
    // =====================================================================

    @Test(priority = 4, dependsOnMethods = "everyQuestionStartsNotStarted",
            description = "TC04 - Verify that Submit is disabled while mandatory answers are missing")
    @Severity(SeverityLevel.CRITICAL)
    @Description("With no question answered, the application must not offer Submit at all.")
    public void submitIsDisabledBeforeAnyAnswer() {
        AssessmentDetailPage detail = openTheAssessment();

        Assert.assertFalse(detail.isSubmitEnabled(),
                "Submit is enabled on an assessment where no question has been answered, so the "
                        + "application would accept an empty submission.");
    }

    // =====================================================================
    // TC05-TC09 - Answer every question, validating each transition
    // =====================================================================

    @Test(priority = 5, dependsOnMethods = "submitIsDisabledBeforeAnyAnswer",
            description = "TC05 - Verify that every question can be answered with response, comments and evidence, updating status, pending count and progress after each save")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Walks every question: enters the mandatory response and comments, attaches the "
            + "PDF to the first and the Excel to the second, saves, and then verifies the "
            + "application actually recorded it — the question leaves Not Started, the pending "
            + "count drops by exactly one, and the progress percentage matches "
            + "(completed / total) x 100. Expected values are calculated, never hardcoded.")
    public void answerEveryQuestionAndValidateProgress() {
        AssessmentDetailPage detail = openTheAssessment();

        int total = detail.getTotalQuestionCount();
        List<String> problems = new ArrayList<>();

        for (int completed = 0; completed < total; completed++) {
            int questionNumber = completed + 1;
            String questionText = detail.getCurrentQuestionText();

            Assert.assertEquals(detail.getCurrentQuestionStatus(), NOT_STARTED,
                    "Question " + questionNumber + " should be Not Started before it is answered. "
                            + "Question: " + questionText);

            detail.enterVendorResponse(RESPONSE);
            detail.enterVendorComments(COMMENTS);

            // Attachments are documented per question: PDF on the first, Excel on the second.
            if (questionNumber == 1) {
                detail.uploadFile(fixture("vendorAssessment.upload.pdf"));
                detail.enterVendorComments(data.get("vendorAssessment.upload.pdf.comment"));
            } else if (questionNumber == 2) {
                detail.uploadFile(fixture("vendorAssessment.upload.excel"));
                detail.enterVendorComments(data.get("vendorAssessment.upload.excel.comment"));
            }

            detail.clickSaveAndNext();

            // The save is only real if the application's own counters moved. Each is WAITED for
            // rather than read once: the header refreshes after the save completes, so an
            // immediate read returns the previous question's figures.
            int expectedPending = total - questionNumber;
            int expectedProgress = (int) Math.round((questionNumber * 100.0) / total);

            int actualPending = detail.awaitPendingCount(expectedPending);
            if (actualPending != expectedPending) {
                problems.add("After question " + questionNumber + " the pending count was "
                        + actualPending + ", expected " + expectedPending);
            }

            int actualProgress = detail.awaitProgressPercentage(expectedProgress);
            if (actualProgress != expectedProgress) {
                problems.add("After question " + questionNumber + " progress was "
                        + actualProgress + "%, expected " + expectedProgress + "%");
            }

            int stillNotStarted =
                    detail.awaitQuestionCountWithStatus(NOT_STARTED, expectedPending);
            if (stillNotStarted != expectedPending) {
                problems.add("After question " + questionNumber + ", " + stillNotStarted
                        + " questions are still Not Started, expected " + expectedPending);
            }
        }

        Assert.assertTrue(problems.isEmpty(),
                "The application did not record the answers as expected:\n  "
                        + String.join("\n  ", problems));

        // Waited for, like the per-question checks above: these run immediately after the last
        // save, which is exactly when the header is still catching up.
        Assert.assertEquals(detail.awaitQuestionCountWithStatus(NOT_STARTED, 0), 0,
                "Every question should have been answered, but some are still Not Started.");
        Assert.assertEquals(detail.awaitQuestionCountWithStatus(REVIEW_PENDING, total), total,
                "Every answered question should now be Review Pending.");
        Assert.assertEquals(detail.awaitPendingCount(0), 0, "No question should remain pending.");
        Assert.assertEquals(detail.awaitProgressPercentage(100), 100, "Progress should be 100%.");
    }

    // =====================================================================
    // TC10 (positive half) - Submit becomes available
    // =====================================================================

    @Test(priority = 6, dependsOnMethods = "answerEveryQuestionAndValidateProgress",
            description = "TC06 - Verify that Submit becomes enabled once every question has been answered")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The same button that was refused before any answer must now be offered.")
    public void submitIsEnabledOnceEveryQuestionIsAnswered() {
        AssessmentDetailPage detail = openTheAssessment();

        Assert.assertEquals(detail.getPendingCount(), 0,
                "Questions are still pending, so this test cannot judge Submit's state.");
        Assert.assertTrue(detail.isSubmitEnabled(),
                "Every question is answered but Submit is still disabled, so the assessment "
                        + "cannot be sent for review.");
    }

    // =====================================================================
    // TC11 - Final submission
    // =====================================================================

    @Test(priority = 7, dependsOnMethods = "submitIsEnabledOnceEveryQuestionIsAnswered",
            description = "TC07 - Verify that submitting the completed assessment is accepted")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Submits the assessment, answers the confirmation, and records whatever the "
            + "application says. A click alone is not success — TC12 checks the status actually "
            + "changed.")
    public void theCompletedAssessmentIsSubmitted() {
        AssessmentDetailPage detail = openTheAssessment();

        Assert.assertTrue(detail.isSubmitEnabled(),
                "Submit is not available, so the assessment cannot be submitted.");

        detail.submit();

        String message = detail.readOutcomeMessageIfPresent();
        System.out.println("Submission result: "
                + (message.isEmpty() ? "(the application showed no message)" : message));
        detail.dismissOutcomePopupIfPresent();
    }

    // =====================================================================
    // TC12 - The listing reflects the submission
    // =====================================================================

    @Test(priority = 8, dependsOnMethods = "theCompletedAssessmentIsSubmitted",
            description = "TC08 - Verify that the assessment shows as Submitted in the listing after submission")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Returns to the listing and verifies the SAME assessment now reads Submitted. "
            + "This is the evidence the submission was persisted, not merely accepted by the UI.")
    public void theAssessmentShowsAsSubmitted() {
        AssessmentPage listing = loginAndOpenAssessments();

        Assert.assertTrue(listing.hasAssessment(ASSESSMENT_NAME),
                "'" + ASSESSMENT_NAME + "' is no longer listed after submission. Rows: "
                        + listing.getDisplayedAssessmentNames());

        String status = listing.getStatusOf(ASSESSMENT_NAME);
        Assert.assertEquals(status, data.get("vendorAssessment.status.afterSubmission"),
                "The assessment was submitted but the listing still shows '" + status + "'. "
                        + "Row: " + listing.getRowFor(ASSESSMENT_NAME));
    }

    // =====================================================================
    // TC13 - Logout
    // =====================================================================

    @Test(priority = 9, dependsOnMethods = "theAssessmentShowsAsSubmitted",
            description = "TC09 - Verify that logging out ends the vendor session and returns to the login page")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Logs out, confirms the prompt, and verifies the session is genuinely over — "
            + "the login form is shown and the authenticated navigation is gone.")
    public void logoutEndsTheSession() {
        AssessmentPage listing = loginAndOpenAssessments();
        listing.navBar().logout();

        LoginPage login = new LoginPage(page);
        Assert.assertTrue(login.waitUntilLoaded().isLoaded(),
                "Expected the login page after logging out, but the application is at: "
                        + page.url());
        Assert.assertFalse(new com.framework.pages.vendor.components.NavBar(page).isDisplayed(),
                "The authenticated navigation is still present after logout, so the session was "
                        + "not ended.");
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    /** Reopens the assessment, so each step starts from the screen it needs. */
    private AssessmentDetailPage openTheAssessment() {
        return loginAndOpenAssessments().openAssessment(ASSESSMENT_NAME);
    }

    /**
     * Resolves an attachment from src/test/resources.
     *
     * Fails with the key and the resolved name rather than a bare NullPointerException, because
     * "the upload fixture is missing" and "the upload failed" are different problems and the
     * report should not confuse them.
     */
    private Path fixture(String key) {
        String relative = data.get(key);
        java.net.URL resource = getClass().getClassLoader().getResource(relative);
        if (resource == null) {
            throw new IllegalStateException("The upload fixture '" + relative + "' (from " + key
                    + ") is not on the classpath. It belongs in src/test/resources/" + relative);
        }
        try {
            return Paths.get(resource.toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException("Could not resolve the fixture " + relative, e);
        }
    }
}
