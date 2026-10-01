package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.AssessmentReportPage;
import com.framework.pages.auditor.AssessmentReviewPage;
import com.framework.pages.auditor.components.AddObservationDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Auditor → Assessment → Assessment Review: reviewing the assessment the vendor submitted.
 *
 * THE THIRD LEG OF ONE LOOP. The auditor suite schedules an assessment, the vendor answers and
 * submits it, and this class reviews it: a comment and an observation on every question, then a
 * final submit that moves the assessment to Reviewed. Every value it asserts against is read
 * from the properties files the other two legs already use, so all three describe one record.
 *
 * ORDERING IS A HARD DEPENDENCY. This class needs an assessment in "Review pending", which only
 * exists after VendorAssessmentSubmission has run. In testng.xml it therefore sits last, after
 * the vendor block.
 *
 * ONE-WAY, LIKE THE VENDOR SUBMISSION. Once the review is submitted the assessment is Reviewed,
 * and re-running needs a fresh assessment from a full-suite run.
 *
 * OBSERVATIONS ARE NAMED "Title 1", "Title 2", ... one per question, so a failure names the
 * exact observation and the cleanup layer can match them all by prefix.
 */
@Story("Auditor - Assessment Review")
public class AssessmentReview extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/assessment-review.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader vendors =
            PropertyDataReader.of("test-data/vendors.properties");

    private static final String ASSESSMENT = templates.get("template.name");
    private static final String VENDOR = vendors.get("vendor.new.name");
    private static final String TITLE_PREFIX = data.get("review.observation.titlePrefix");

    /** How long the application gets to accept an observation and close its form. */
    private static final int OBSERVATION_SAVE_TIMEOUT_MS = 20000;

    /**
     * How long a REFUSAL is given to prove itself. Shorter than the save timeout on purpose:
     * a negative test that waits the full budget for something that should never happen turns
     * every run into a stall.
     */
    private static final int REFUSAL_WINDOW_MS = 6000;

    // =====================================================================
    // Positive flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the vendor-submitted assessment awaits review with no observations raised")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens Assessment → Assessment Review and finds the assessment the vendor "
            + "submitted — matched by vendor AND name, because the same template is raised "
            + "against several vendors. It must read Review pending with No Observations.")
    public void submittedAssessmentAwaitsReview() {
        AssessmentReviewPage review = loginAndOpenAssessmentReview();

        Assert.assertTrue(review.hasAssessment(VENDOR, ASSESSMENT),
                "No assessment '" + ASSESSMENT + "' for vendor '" + VENDOR + "' is awaiting "
                        + "review. Rows found: " + review.getDisplayedAssessmentNames()
                        + ". The vendor suite must have submitted one first.");

        Map<String, String> row = review.getRowFor(VENDOR, ASSESSMENT);
        assertStatusEquals(row.get(AssessmentReviewPage.COL_STATUS),
                data.get("review.assessment.statusBefore"),
                "A vendor-submitted assessment should be awaiting review. Row: " + row);
        assertStatusEquals(row.get(AssessmentReviewPage.COL_OBSERVATION_STATUS),
                data.get("review.assessment.observationStatusBefore"),
                "No observations should exist before the auditor raises any. Row: " + row);
    }

    @Test(priority = 2, dependsOnMethods = "submittedAssessmentAwaitsReview",
            description = "TC02 - Verify that the view action opens that same assessment for review")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the assessment through its own row's view icon and confirms the review "
            + "screen loads with the vendor's answers.")
    public void viewActionOpensTheAssessmentForReview() {
        AssessmentReviewPage review = loginAndOpenAssessmentReview();
        Assert.assertTrue(review.hasViewActionFor(VENDOR, ASSESSMENT),
                "The row offers no view action, so the assessment cannot be reviewed.");

        AssessmentReportPage report = review.openForReview(VENDOR, ASSESSMENT);
        Assert.assertTrue(report.isLoaded(),
                "The review screen did not load. URL: " + report.getCurrentUrl());
    }

    @Test(priority = 3, dependsOnMethods = "viewActionOpensTheAssessmentForReview",
            description = "TC03 - Verify that every question arrives Review Pending after the vendor submits")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The vendor answered every question, so every one must now be waiting on the "
            + "auditor: the pending count equals the question count and nothing is Reviewed yet.")
    public void everyQuestionArrivesReviewPending() {
        AssessmentReportPage report = openTheReview();

        int total = report.getTotalQuestionCount();
        Assert.assertTrue(total > 0, "The review screen reports no questions.");

        Assert.assertEquals(report.getReviewPendingCount(), total,
                "Every question should be awaiting review before the auditor starts.");
        Assert.assertEquals(report.getQuestionCountWithStatus(data.get("review.question.pending")),
                total, "Every question should be Review Pending.");
        Assert.assertEquals(report.getQuestionCountWithStatus(data.get("review.question.reviewed")),
                0, "No question should be Reviewed before the auditor reviews it.");
        assertStatusEquals(report.getCurrentQuestionStatus(), data.get("review.question.pending"),
                "The first question should be Review Pending.");
    }

    @Test(priority = 4, dependsOnMethods = "everyQuestionArrivesReviewPending",
            description = "TC04 - Verify that the evidence the vendor attached is visible to the auditor")
    @Severity(SeverityLevel.NORMAL)
    @Description("The file the vendor attached must reach the auditor — without it the reviewer "
            + "has nothing to judge the response against.")
    public void theVendorsEvidenceIsVisible() {
        AssessmentReportPage report = openTheReview();

        List<String> evidence = report.getEvidenceFileNames();
        Assert.assertFalse(evidence.isEmpty(),
                "The auditor sees no evidence files, though the vendor attached one.");
    }

    @Test(priority = 5, dependsOnMethods = "everyQuestionArrivesReviewPending",
            description = "TC05 - Verify that Submit is disabled while questions remain unreviewed")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The review cannot be submitted before every question has been dealt with.")
    public void submitIsDisabledBeforeAnyReview() {
        AssessmentReportPage report = openTheReview();

        Assert.assertFalse(report.isSubmitEnabled(),
                "Submit is offered although no question has been reviewed, so an empty review "
                        + "could be sent.");
    }

    @Test(priority = 6, dependsOnMethods = "submitIsDisabledBeforeAnyReview",
            description = "TC06 - Verify that every question can be reviewed with a comment and an observation, updating the counters and progress")
    @Severity(SeverityLevel.BLOCKER)
    @Description("For each question: enters the auditor comment, raises an observation with "
            + "every mandatory field, marks the question Reviewed and saves. After each save the "
            + "pending count and the reviewed count must both move by exactly one — calculated "
            + "from the question count, never hardcoded.")
    public void reviewEveryQuestionWithAnObservation() {
        AssessmentReportPage report = openTheReview();

        int total = report.getTotalQuestionCount();
        List<String> problems = new ArrayList<>();

        for (int reviewed = 0; reviewed < total; reviewed++) {
            int questionNumber = reviewed + 1;
            String observationTitle = TITLE_PREFIX + " " + questionNumber;

            assertStatusEquals(report.getCurrentQuestionStatus(),
                    data.get("review.question.pending"),
                    "Question " + questionNumber + " should be Review Pending before review.");

            report.enterAuditorComment(data.get("review.auditor.comment"));
            raiseObservation(report, observationTitle);

            report.selectReviewed();
            Assert.assertTrue(report.isSaveAndNextEnabled(),
                    "Save & Next is still disabled after choosing Reviewed on question "
                            + questionNumber);
            report.clickSaveAndNext();

            // Each counter is WAITED for rather than read once: the header refreshes after the
            // save completes, so an immediate read returns the previous question's figures.
            int expectedPending = total - questionNumber;
            int actualPending = report.awaitReviewPendingCount(expectedPending);
            if (actualPending != expectedPending) {
                problems.add("After question " + questionNumber + " the review-pending count was "
                        + actualPending + ", expected " + expectedPending);
            }
            int actualReviewed = report.awaitQuestionCountWithStatus(
                    data.get("review.question.reviewed"), questionNumber);
            if (actualReviewed != questionNumber) {
                problems.add("After question " + questionNumber + ", " + actualReviewed
                        + " questions are Reviewed, expected " + questionNumber);
            }
            int expectedProgress = (int) Math.round((questionNumber * 100.0) / total);
            int actualProgress = report.awaitProgressPercentage(expectedProgress);
            if (actualProgress != expectedProgress) {
                problems.add("After question " + questionNumber + " progress was " + actualProgress
                        + "%, expected " + expectedProgress + "%");
            }
        }

        Assert.assertTrue(problems.isEmpty(),
                "The application did not record the review as expected:\n  "
                        + String.join("\n  ", problems));

        Assert.assertEquals(report.getReviewPendingCount(), 0,
                "No question should remain Review Pending.");
        Assert.assertEquals(report.getQuestionCountWithStatus(data.get("review.question.reviewed")),
                total, "Every question should be Reviewed.");
    }

    @Test(priority = 7, dependsOnMethods = "reviewEveryQuestionWithAnObservation",
            description = "TC07 - Verify that Submit becomes enabled once every question is reviewed")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The button refused in TC05 must now be offered.")
    public void submitIsEnabledOnceEveryQuestionIsReviewed() {
        AssessmentReportPage report = openTheReview();

        Assert.assertEquals(report.getReviewPendingCount(), 0,
                "Questions are still pending review, so Submit's state cannot be judged.");
        Assert.assertTrue(report.isSubmitEnabled(),
                "Every question is reviewed but Submit is still disabled.");
    }

    // RUNS AFTER THE REVIEW IS SUBMITTED, which is why its priority is above TC09's despite the
    // lower TC number. An observation is not Open the moment it is raised: the application saves
    // it as Initiated (StatusID 1) and it reaches Open (StatusID 6) later. Checking before the
    // submission therefore failed on 29 Sep against observations the run had genuinely saved —
    // all five were in the database, simply not yet Open, so the Observations panel's
    // Open/Closed buckets had nothing to list.
    //
    // Initiated is new: of the 166 observations on QA, the 38 Initiated ones all date from
    // 15 Sep 2026 or later, while every other status reaches back to July. The state did not
    // exist when this suite last ran green on 26 Aug, which is why the order was fine until now.
    //
    // The TC numbers are left alone deliberately — they identify the cases across historical
    // reports, and renaming them would break the Allure trend for both.
    // The method name still says "Open" because Allure matches a test's history by its full
    // name: renaming it would start this case's trend over and lose every prior run. The
    // description below is what the reports print, and that says what is actually verified.
    @Test(priority = 9, dependsOnMethods = "theReviewIsSubmitted",
            description = "TC08 - Verify that every observation is Plan Awaited once the review is submitted")
    @Severity(SeverityLevel.NORMAL)
    @Description("Opens the Observation Planning panel and checks each observation the review "
            + "raised. The panel presents them ONE AT A TIME as a detail view rather than as a "
            + "grid, so each is opened by its title and its status read from the panel's own "
            + "caption, which reads 'Observation Status : Plan Awaited' at this stage.")
    public void everyObservationIsOpen() {
        AssessmentReportPage report = openTheReview();
        int total = report.getTotalQuestionCount();

        // The PLANNING tile, not the Observations one. A raised observation sits in Observation
        // Planning until its remediation plan is approved; the Observations tile counts the later
        // stage and reads 0 here, so opening it found an empty panel and reported that the
        // observations were missing when all five were present and correct.
        report.openObservationPlanningPanel();

        String expected = data.get("review.observation.statusAfterReviewSubmitted");
        List<String> wrong = new ArrayList<>();

        for (int number = 1; number <= total; number++) {
            String title = TITLE_PREFIX + " " + number;
            report.openObservation(title);

            String status = report.getCurrentObservationStatus();
            if (!expected.equalsIgnoreCase(status.trim())) {
                wrong.add(title + " is '" + status + "'");
            }
        }

        Assert.assertTrue(wrong.isEmpty(),
                "Every newly raised observation should be " + expected + ", but: "
                        + String.join(", ", wrong));
    }

    @Test(priority = 8, dependsOnMethods = "submitIsEnabledOnceEveryQuestionIsReviewed",
            description = "TC09 - Verify that submitting the completed review is accepted")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Submits the completed review and records whatever the application reports. "
            + "The click alone is not success — TC10 checks the status actually changed.")
    public void theReviewIsSubmitted() {
        AssessmentReportPage report = openTheReview();

        Assert.assertTrue(report.isSubmitEnabled(), "Submit is not available.");
        report.submit();

        String message = report.readOutcomeMessageIfPresent();
        System.out.println("Review submission result: "
                + (message.isEmpty() ? "(the application showed no message)" : message));
        report.dismissOutcomePopupIfPresent();
    }

    @Test(priority = 10, dependsOnMethods = "theReviewIsSubmitted",
            description = "TC10 - Verify that the listing shows the assessment as Completed with observations In Progress")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Back on the listing, the same assessment must now read Reviewed, with its "
            + "observation status moved to In Progress — the evidence the review was persisted.")
    public void theListingShowsReviewedAndInProgress() {
        AssessmentReviewPage review = loginAndOpenAssessmentReview();

        Map<String, String> row = review.getRowFor(VENDOR, ASSESSMENT);
        Assert.assertNotNull(row, "'" + ASSESSMENT + "' for '" + VENDOR + "' is no longer listed "
                + "after the review. Rows: " + review.getDisplayedAssessmentNames());

        assertStatusEquals(row.get(AssessmentReviewPage.COL_STATUS),
                data.get("review.assessment.statusAfter"),
                "The review was submitted but the assessment status did not change. Row: " + row);
        assertStatusEquals(row.get(AssessmentReviewPage.COL_OBSERVATION_STATUS),
                data.get("review.assessment.observationStatusAfter"),
                "Observations were raised, so the observation status should have moved on. "
                        + "Row: " + row);
    }

    // =====================================================================
    // Negative scenarios
    // =====================================================================

    @Test(priority = 20, dependsOnMethods = "submittedAssessmentAwaitsReview",
            description = "TC20 - Verify that an assessment that does not exist is not reported as present")
    @Severity(SeverityLevel.MINOR)
    @Description("Guards the lookup itself: if hasAssessment() matched loosely, every other "
            + "assertion in this class would be meaningless.")
    public void anUnknownAssessmentIsNotFound() {
        AssessmentReviewPage review = loginAndOpenAssessmentReview();

        Assert.assertFalse(review.hasAssessment(VENDOR, "zzqq no such assessment qqzz"),
                "The listing claims to hold an assessment that cannot exist.");
        Assert.assertFalse(review.hasAssessment("zzqq no such vendor qqzz", ASSESSMENT),
                "The listing matched the assessment against a vendor that does not exist, so "
                        + "the vendor is not being taken into account.");
    }

    @Test(priority = 4, dependsOnMethods = "everyQuestionArrivesReviewPending",
            description = "TC21 - Verify that an observation with no data is refused")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Opens the Add Observation form and saves it empty. Every field is mandatory, "
            + "so the application must not create an observation. Runs before the review itself "
            + "so it exercises a question that is genuinely still awaiting review.")
    public void anEmptyObservationIsRefused() {
        AssessmentReportPage report = openTheReview();
        AddObservationDialog observation = report.openAddObservation();

        // The application does NOT withhold the Save button on an incomplete form — it accepts
        // the click and refuses server-side. So the evidence of a refusal is the form STAYING
        // OPEN, not a disabled control. Asserting on the button's state instead reported a
        // defect that does not exist.
        observation.save();
        boolean accepted = observation.waitUntilClosed(REFUSAL_WINDOW_MS);

        // Closed BEFORE asserting: a failed assertion would otherwise leave the modal and its
        // backdrop covering the page for every test that follows in this class.
        observation.dismissOutcomePopupIfPresent();
        observation.close();

        Assert.assertFalse(accepted,
                "The Add Observation form accepted a completely empty observation, so one with "
                        + "no title, dates, risk rating or description was raised.");
    }

    @Test(priority = 4, dependsOnMethods = "everyQuestionArrivesReviewPending",
            description = "TC22 - Verify that an observation missing one mandatory field is refused")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Fills everything except the Comment and saves. The form must still refuse — "
            + "this is the case an empty-form test cannot catch, where all but one field is "
            + "present and the application might let it through.")
    public void anObservationMissingOneMandatoryFieldIsRefused() {
        AssessmentReportPage report = openTheReview();
        AddObservationDialog observation = report.openAddObservation();

        fillObservationExceptComment(observation, TITLE_PREFIX + " NEGATIVE");

        // Everything but the Comment is present, which is the case an empty-form test cannot
        // catch: an application that merely checked "some fields are filled" would let this pass.
        observation.save();
        boolean accepted = observation.waitUntilClosed(REFUSAL_WINDOW_MS);

        observation.dismissOutcomePopupIfPresent();
        observation.close();

        Assert.assertFalse(accepted,
                "The Add Observation form saved an observation with no Comment, though the field "
                        + "is marked mandatory.");
    }

    @Test(priority = 4, dependsOnMethods = "everyQuestionArrivesReviewPending",
            description = "TC23 - Verify that Save and Next is withheld on a question the auditor has not touched")
    @Severity(SeverityLevel.CRITICAL)
    @Description("A question the auditor has not acted on cannot be saved: the application "
            + "arrives with Save & Next disabled, so an unreviewed question cannot be advanced "
            + "past by accident.")
    public void saveAndNextIsWithheldOnAnUntouchedQuestion() {
        AssessmentReportPage report = openTheReview();

        // Asserted on the question AS OPENED, with nothing entered. An earlier version typed a
        // comment first and then expected the button to still be refused — but the application
        // enables it as soon as the auditor supplies anything, so that test was asserting a rule
        // the application does not have and reporting a defect that did not exist.
        Assert.assertFalse(report.isSaveAndNextEnabled(),
                "Save & Next is offered on a question the auditor has not touched, so an "
                        + "unreviewed question could be advanced past without a decision.");
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private AssessmentReviewPage loginAndOpenAssessmentReview() {
        ensureLoggedIn();
        return new NavBar(page).openAssessmentReview();
    }

    private AssessmentReportPage openTheReview() {
        return loginAndOpenAssessmentReview().openForReview(VENDOR, ASSESSMENT);
    }

    /** Fills every mandatory field and saves, retrying once if the form reports a gap. */
    private void raiseObservation(AssessmentReportPage report, String observationTitle) {
        AddObservationDialog observation = report.openAddObservation();

        // Read at the moment the form OPENS — nothing has been typed or saved yet, so this is
        // the lifecycle's first state, not the state a saved observation reaches. TC08 checks
        // the saved state separately, and that is the assertion that carries the meaning.
        //
        // The empty-status ternary that used to stand here substituted the EXPECTED value when
        // the caption could not be read, so the assertion could not fail: a missing caption and
        // a correct one were indistinguishable. That is why this only surfaced on 29 Sep,
        // having silently verified nothing before then. Compared directly now — an unreadable
        // caption is a genuine failure and should say so.
        Assert.assertEquals(observation.getStatus(),
                data.get("review.observation.statusOnOpen"),
                "A newly opened Add Observation form should show the first state of the "
                        + "observation lifecycle before anything is saved.");

        fillObservationExceptComment(observation, observationTitle);
        observation.enterComment(data.get("review.observation.comment"));

        // A Target Date assertion used to stand here, on the belief that the application derives
        // one from the Targeted Closure Date. It does not, and there is no such field on this
        // form — see AddObservationDialog's class comment for the probe and the data behind that.
        // The save below is the real check: the application refuses an incomplete observation,
        // so a form that saves is a form whose mandatory fields were satisfied.
        observation.save();

        // Waited for, not probed: the form closes once the server answers, and checking straight
        // after the click reads "still open" for a save that succeeds a moment later.
        if (!observation.waitUntilClosed(OBSERVATION_SAVE_TIMEOUT_MS)) {
            Assert.fail("The observation '" + observationTitle + "' was not saved within "
                    + (OBSERVATION_SAVE_TIMEOUT_MS / 1000) + "s. The form reports: "
                    + observation.getValidationMessages());
        }

        String message = observation.readOutcomeMessageIfPresent();
        System.out.println("Observation '" + observationTitle + "' saved: "
                + (message.isEmpty() ? "(no message shown)" : message));
        observation.dismissOutcomePopupIfPresent();
    }

    /** Everything except Comment — shared by the positive flow and the negative TC22. */
    private void fillObservationExceptComment(AddObservationDialog observation, String title) {
        LocalDate today = LocalDate.now();
        int closureOffset = Integer.parseInt(data.get("review.observation.targetClosureOffsetDays"));
        int followUpOffset = Integer.parseInt(data.get("review.observation.followUpOffsetDays"));

        observation.enterTitle(title);
        observation.enterObservationDate(today);
        observation.selectObservationType(data.get("review.observation.type"));
        observation.selectVulnerabilityCategory(
                data.get("review.observation.vulnerabilityCategory"));
        observation.selectRiskProbability(data.get("review.observation.riskProbability"));
        observation.selectRiskImpact(data.get("review.observation.riskImpact"));
        observation.enterDescription(data.get("review.observation.description"));
        observation.enterImpact(data.get("review.observation.impact"));
        observation.enterRecommendation(data.get("review.observation.recommendation"));
        observation.enterTargetedClosureDate(today.plusDays(closureOffset));
        observation.enterFollowUpDate(today.plusDays(followUpOffset));
    }

    /**
     * Compares a status ignoring case.
     *
     * The application writes "Review pending" on the listing and "Review Pending" inside the
     * report, for one state. Asserting on exact case would fail on a difference that carries no
     * meaning, and would send whoever reads the report hunting for a defect that is not there.
     */
    private void assertStatusEquals(String actual, String expected, String message) {
        Assert.assertNotNull(actual, message + " (the status was not present at all)");
        Assert.assertTrue(expected.equalsIgnoreCase(actual.trim()),
                message + " Expected '" + expected + "' but found '" + actual + "'");
    }
}
