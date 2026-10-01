package com.framework.tests.vendor;

import com.framework.base.VendorBaseTest;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.ObservationPlanningPage;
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

/**
 * The vendor's half of Observation Planning.
 *
 * WHY THIS CLASS EXISTS. TPTrac inserted a planning phase between the auditor submitting a review
 * and the assessment completing. Before it, submitting a review carried the assessment straight to
 * Completed and its observations straight to Open. Now each observation arrives Plan Awaited and
 * the vendor owes a remediation plan — an acceptance, a target date and remarks — before the
 * auditor can approve anything. Without this module the chain stops dead at Plan Awaited, which is
 * exactly what it did on 29 Sep 2026: four downstream tests failed and twenty were skipped, all
 * for want of a phase nobody had automated.
 *
 * ORDER MATTERS INSIDE THE FORM. Target Date is not on screen until the acceptance is set to
 * Accepted. Filling the fields in screen order rather than dependency order finds no Target Date
 * and fails on a control the application has not drawn yet.
 *
 * Runs against the SAME assessment the auditor reviewed, in the vendor application. It reads the
 * observation titles from assessment-review.properties so it cannot drift from the class that
 * raised them.
 */
@Story("Vendor - Observation Planning")
public class VendorObservationPlanning extends VendorBaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/observation-planning.properties");
    private static final PropertyDataReader review =
            PropertyDataReader.of("test-data/assessment-review.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");

    private static final String ASSESSMENT = templates.get("template.name");
    private static final String TITLE_PREFIX = review.get("review.observation.titlePrefix");

    private static final String ACCEPTANCE = data.get("planning.vendor.acceptance");
    private static final String REMARKS = data.get("planning.vendor.remarks");
    private static final String PLAN_AWAITED = data.get("planning.status.planAwaited");
    private static final int TARGET_OFFSET_DAYS =
            Integer.parseInt(data.get("planning.vendor.targetDateOffsetDays"));

    /** How many observations the auditor raised — read from the screen, never assumed. */
    private static int observationCount;

    // ------------------------------------------------------------------
    // Getting to the planning screen
    // ------------------------------------------------------------------

    private ObservationPlanningPage openPlanning() {
        AssessmentPage assessments = loginAndOpenAssessments();
        assessments.openAssessment(ASSESSMENT).waitUntilLoaded();
        return new ObservationPlanningPage(page).openFromAssessment();
    }

    @Test(priority = 1,
            description = "TC01 - Verify that the vendor can open Observation Planning for the reviewed assessment")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Signs in to the vendor application, opens the assessment the auditor has just "
            + "reviewed and moves to its Observation Planning screen — the middle of the three "
            + "tiles, and the one the raised observations live behind until their plans are "
            + "approved.")
    public void observationPlanningScreenOpens() {
        ObservationPlanningPage planning = openPlanning();

        Assert.assertTrue(planning.isLoaded(),
                "The Observation Planning screen did not open. The browser is at: "
                        + planning.getCurrentUrl());

        observationCount = planning.getCountFor(ObservationPlanningPage.TILE_PLAN_AWAITED);
        Assert.assertTrue(observationCount > 0,
                "No observation is awaiting a plan, so the auditor's review either raised none "
                        + "or was never submitted. Nothing downstream of this can run.");
        System.out.println("Observations awaiting a plan: " + observationCount);
    }

    @Test(priority = 2, dependsOnMethods = "observationPlanningScreenOpens",
            description = "TC02 - Verify that every raised observation is listed as Plan Awaited")
    @Severity(SeverityLevel.NORMAL)
    @Description("Each observation the auditor raised must be listed by title and must arrive in "
            + "the Plan Awaited state — the state that says the vendor, not the auditor, owes the "
            + "next action.")
    public void everyObservationAwaitsAPlan() {
        ObservationPlanningPage planning = openPlanning();

        List<String> missing = new ArrayList<>();
        List<String> wrongStatus = new ArrayList<>();

        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;
            if (!planning.hasObservation(title)) {
                missing.add(title);
                continue;
            }
            planning.openObservation(title);
            String status = planning.getCurrentObservationStatus();
            if (!PLAN_AWAITED.equalsIgnoreCase(status.trim())) {
                wrongStatus.add(title + " is '" + status + "'");
            }
        }

        Assert.assertTrue(missing.isEmpty(),
                "The planning screen does not list: " + String.join(", ", missing));
        Assert.assertTrue(wrongStatus.isEmpty(),
                "Every observation should arrive " + PLAN_AWAITED + ", but: "
                        + String.join(", ", wrongStatus));
    }

    // ------------------------------------------------------------------
    // The negative case, before the positive one consumes the observations
    // ------------------------------------------------------------------

    @Test(priority = 3, dependsOnMethods = "everyObservationAwaitsAPlan",
            description = "TC03 - Verify that Target Date appears only once the observation is Accepted")
    @Severity(SeverityLevel.NORMAL)
    @Description("Target Date is a mandatory field the application does not draw until an "
            + "acceptance has been chosen. Checked explicitly because a test that fills the form "
            + "in screen order hits a control that is not in the DOM and reports a timeout "
            + "against a form that is behaving exactly as designed.")
    public void targetDateIsRevealedByTheAcceptanceChoice() {
        ObservationPlanningPage planning = openPlanning();
        planning.openObservation(TITLE_PREFIX + " 1").openResponseTab();

        // A retry of this class would find the acceptance a previous attempt made, and the
        // assertion below would then fail because the field is legitimately on the form. Start
        // from a known state instead of assuming a clean one.
        planning.clearAcceptance();

        Assert.assertFalse(planning.isTargetDateAvailable(),
                "Target Date is on the form before any acceptance has been chosen. The "
                        + "application is expected to reveal it only for an accepted plan.");

        planning.selectAcceptance(ACCEPTANCE);

        Assert.assertTrue(planning.isTargetDateAvailable(),
                "Choosing '" + ACCEPTANCE + "' did not reveal the Target Date field, so the "
                        + "mandatory date cannot be supplied and the plan cannot be saved.");
    }

    @Test(priority = 4, dependsOnMethods = "targetDateIsRevealedByTheAcceptanceChoice",
            description = "TC04 - Verify that Submit is withheld before any remediation plan is saved")
    @Severity(SeverityLevel.NORMAL)
    @Description("The application must not accept a submission while observations are still "
            + "unplanned. Checked before anything is saved, so that a Submit which is enabled "
            + "from the start cannot be mistaken for one that became enabled correctly.")
    public void submitIsWithheldBeforeAnyPlanIsSaved() {
        ObservationPlanningPage planning = openPlanning();

        Assert.assertFalse(planning.isSubmitEnabled(),
                "Submit is available before a single plan has been saved, so the application "
                        + "would accept an empty submission and hand the auditor nothing to "
                        + "approve. Pending: " + planning.getPendingCount());
    }

    @Test(priority = 5, dependsOnMethods = "submitIsWithheldBeforeAnyPlanIsSaved",
            description = "TC05 - Verify that a plan with no remarks is refused")
    @Severity(SeverityLevel.NORMAL)
    @Description("Remarks are mandatory on this form. Accepts an observation and dates it but "
            + "leaves the remarks empty, then attempts to save: the observation must stay Plan "
            + "Awaited. Deliberately run on the LAST observation, which the positive test below "
            + "re-opens and fills properly, so a lenient application cannot leave a half-formed "
            + "plan behind.")
    public void aPlanWithoutRemarksIsRefused() {
        ObservationPlanningPage planning = openPlanning();

        int awaitingBefore = planning.getCountFor(ObservationPlanningPage.TILE_PLAN_AWAITED);
        String title = TITLE_PREFIX + " " + observationCount;

        planning.openObservation(title).openResponseTab();
        planning.selectAcceptance(ACCEPTANCE);
        planning.enterTargetDate(LocalDate.now().plusDays(TARGET_OFFSET_DAYS));
        planning.enterRemarks("");

        if (planning.isSaveAndNextEnabled()) {
            planning.saveAndNext();
            planning.dismissOutcomePopupIfPresent();
        }

        int awaitingAfter = planning.getCountFor(ObservationPlanningPage.TILE_PLAN_AWAITED);
        Assert.assertEquals(awaitingAfter, awaitingBefore,
                "A plan with no remarks was accepted: " + title + " left Plan Awaited even though "
                        + "the mandatory Remarks field was empty. The count went from "
                        + awaitingBefore + " to " + awaitingAfter + ".");
    }

    // ------------------------------------------------------------------
    // The main flow
    // ------------------------------------------------------------------

    @Test(priority = 6, dependsOnMethods = "aPlanWithoutRemarksIsRefused",
            description = "TC06 - Verify that a remediation plan can be saved for every observation")
    @Severity(SeverityLevel.BLOCKER)
    @Description("For each observation in turn: accept it, commit to a target date five days out "
            + "and record the remarks, then Save & Next. The target date is relative to today "
            + "rather than fixed, because a hard-coded date eventually falls into the past and "
            + "the application refuses it.")
    public void everyObservationGetsAPlan() {
        ObservationPlanningPage planning = openPlanning();
        LocalDate target = LocalDate.now().plusDays(TARGET_OFFSET_DAYS);

        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;

            planning.openObservation(title).openResponseTab();

            // Acceptance FIRST: it is what makes Target Date exist.
            planning.selectAcceptance(ACCEPTANCE);
            planning.enterTargetDate(target);
            planning.enterRemarks(REMARKS);

            Assert.assertEquals(planning.getTargetDate(), target.format(
                            java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                    "The Target Date did not hold the value it was given for " + title
                            + ", so the plan would be saved against the wrong date.");

            planning.saveAndNext();

            String message = planning.readOutcomeMessageIfPresent();
            if (!message.isEmpty()) {
                System.out.println("Plan saved for " + title + ": " + message);
                planning.dismissOutcomePopupIfPresent();
            }
        }

        // ASSERTED, not merely printed. This line used to report the remaining count and move on,
        // so on 30 Sep 2026 the test passed while Title 4 sat unplanned: the panel had not caught
        // up from the previous Save & Next, its acceptance was read from the observation still on
        // screen, and the guard skipped a choice that was genuinely needed. Nothing failed until
        // TC07 found Submit disabled, several steps and one misleading message later. A test that
        // reports a number it does not check is not checking anything.
        int stillAwaiting = planning.awaitCountFor(ObservationPlanningPage.TILE_PLAN_AWAITED, 0);
        Assert.assertEquals(stillAwaiting, 0,
                "After planning every observation, " + stillAwaiting + " of " + observationCount
                        + " are still Plan Awaited, so at least one plan was not saved. The "
                        + "submission below cannot succeed while any remain.");
    }

    @Test(priority = 7, dependsOnMethods = "everyObservationGetsAPlan",
            description = "TC07 - Verify that Submit becomes available once every plan is saved")
    @Severity(SeverityLevel.NORMAL)
    @Description("The application withholds Submit until every observation carries a saved plan. "
            + "Checked separately from the submission itself so that 'the plans are incomplete' "
            + "and 'the submission was refused' cannot be confused for one another.")
    public void submitIsEnabledOnceEveryPlanIsSaved() {
        ObservationPlanningPage planning = openPlanning();

        Assert.assertTrue(planning.awaitSubmitEnabled(),
                "Submit never became available, so the application still considers at least one "
                        + "observation's plan incomplete. Pending: " + planning.getPendingCount());
    }

    @Test(priority = 8, dependsOnMethods = "submitIsEnabledOnceEveryPlanIsSaved",
            description = "TC08 - Verify that submitting the plans moves every observation to Review Pending")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Submits the completed plans. The observations must move out of Plan Awaited and "
            + "into Review Pending — the state that hands the next action back to the auditor, and "
            + "the state that enables the Approve button on the auditor's screen.")
    public void submittingThePlansHandsThemToTheAuditor() {
        ObservationPlanningPage planning = openPlanning();

        planning.submit();
        String message = planning.readOutcomeMessageIfPresent();
        System.out.println("Plan submission result: "
                + (message.isEmpty() ? "(the application showed no message)" : message));
        planning.dismissOutcomePopupIfPresent();

        int reviewPending = planning.awaitCountFor(
                ObservationPlanningPage.TILE_REVIEW_PENDING, observationCount);
        Assert.assertEquals(reviewPending, observationCount,
                "After submitting, all " + observationCount + " observations should be Review "
                        + "Pending, but the screen counts " + reviewPending + ". The auditor "
                        + "cannot approve a plan that has not reached that state.");

        int stillAwaiting = planning.getCountFor(ObservationPlanningPage.TILE_PLAN_AWAITED);
        Assert.assertEquals(stillAwaiting, 0,
                "Observations are still Plan Awaited after the submission, so the vendor's plans "
                        + "were not all submitted.");
    }
}
