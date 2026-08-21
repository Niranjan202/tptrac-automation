package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.AssessmentReportPage;
import com.framework.pages.auditor.AssessmentReviewPage;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The auditor approves the vendor's observation responses and closes them.
 *
 * THE LAST LINK IN THE CHAIN. Each earlier module leaves the state this one needs:
 *
 *   AssessmentReview            raises five observations against the reviewed assessment
 *   VendorObservationResponse   answers each as "Claim Closed" and submits it
 *   this class                  approves each response, submits it, and closes the assessment
 *
 * So the observation lifecycle ends here: Open -> Claim Closed -> Claim Closed Approved ->
 * Closed, with the assessment moving to Closed and its observations to Completed.
 *
 * ORDERING IS A HARD DEPENDENCY, and the failure is not subtle: run this class on its own and
 * every test fails at the first step, because no assessment is sitting in the state it needs.
 * It is registered after VendorObservationRegression in testng.xml for that reason.
 *
 * ONE-WAY, LIKE THE VENDOR SUBMISSION IT FOLLOWS. An approved observation cannot be
 * un-approved and a closed one cannot be reopened, so this class passes against FRESHLY CREATED
 * data — a full chain run with the cleanup layer enabled — and not against a database where it
 * has already run. That is a property of the application, not a shortcoming of the tests.
 *
 * WHAT IS VERIFIED, AND WHY IT IS NOT THE CLICK. Approve and Submit are both confirmed by the
 * observation's own status reaching the expected value, never by the click having been issued.
 * The vendor half of this same screen taught that lesson expensively: a click the application
 * silently drops is indistinguishable from one it accepts, and a run once reported five
 * submissions where only one had been recorded.
 */
@Story("Auditor - Observation Approval and Closure")
public class AuditorObservationApproval extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/auditor-observation-approval.properties");
    private static final PropertyDataReader review =
            PropertyDataReader.of("test-data/assessment-review.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader vendors =
            PropertyDataReader.of("test-data/vendors.properties");

    private static final String ASSESSMENT = templates.get("template.name");
    private static final String VENDOR = vendors.get("vendor.new.name");

    /** Titles come from the module that created the observations, so the two cannot drift. */
    private static final String TITLE_PREFIX = review.get("review.observation.titlePrefix");

    // ------------------------------------------------------------------
    // Step 1-3: reach the assessment the vendor has responded to
    // ------------------------------------------------------------------

    @Test(priority = 1,
            description = "TC01 - Verify that the auditor can sign in and open the Assessment Review screen")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Signs in as the auditor and opens Assessment > Assessment Review, the entry "
            + "point for approving observations.")
    public void assessmentReviewScreenOpens() {
        AssessmentReviewPage listing = openAssessmentReview();

        Assert.assertTrue(listing.isLoaded(),
                "The Assessment Review screen did not load. URL: " + listing.getCurrentUrl());
    }

    @Test(priority = 2, dependsOnMethods = "assessmentReviewScreenOpens",
            description = "TC02 - Verify that the assessment the vendor responded to is listed as Approved with its observations In Progress")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Confirms the starting state before anything is approved: the vendor has "
            + "answered every observation, so the assessment reads Approved and its observations "
            + "In Progress. Asserted rather than assumed, because approving from any other state "
            + "would be testing something different from what this class claims to cover.")
    public void theAssessmentIsReadyForApproval() {
        AssessmentReviewPage listing = openAssessmentReview();

        Assert.assertTrue(listing.hasAssessment(VENDOR, ASSESSMENT),
                "The assessment '" + ASSESSMENT + "' is not listed for '" + VENDOR
                        + "'. Rows found: " + listing.getDisplayedAssessmentNames()
                        + ". The vendor module must have responded to its observations first.");

        Map<String, String> row = listing.getRowFor(VENDOR, ASSESSMENT);
        assertStatusEquals(row.get(AssessmentReviewPage.COL_STATUS),
                data.get("approval.assessment.statusBefore"),
                "The assessment should be Approved before the auditor approves any observation.");
        assertStatusEquals(row.get(AssessmentReviewPage.COL_OBSERVATION_STATUS),
                data.get("approval.assessment.observationStatusBefore"),
                "The observations should be In Progress before the auditor approves any.");
    }

    @Test(priority = 3, dependsOnMethods = "theAssessmentIsReadyForApproval",
            description = "TC03 - Verify that the Observations view opens and reports every observation the vendor answered")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Opens the assessment and its Observations view, and checks the banner accounts "
            + "for every observation with none yet closed.")
    public void theObservationsViewOpens() {
        AssessmentReportPage report = openTheObservations();

        int total = report.getObservationTotalFromBanner();
        Assert.assertTrue(total > 0, "The assessment reports no observations to approve.");
        Assert.assertEquals(report.getClosedObservationCount(), 0,
                "No observation should be closed before the auditor has approved any.");
        Assert.assertEquals(report.getObservationProgressPercentage(), 0,
                "Progress should be 0% before any observation is closed.");
    }

    // ------------------------------------------------------------------
    // Step 4: every observation must be Claim Closed before approving any
    // ------------------------------------------------------------------

    @Test(priority = 4, dependsOnMethods = "theObservationsViewOpens",
            description = "TC04 - Verify that every observation the vendor submitted is in Claim Closed status")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Checks each observation one at a time. All of them must read Claim Closed "
            + "before the auditor approves any — the count comes from the application, so a "
            + "template with a different number of observations needs no change here.")
    public void everyObservationIsClaimClosed() {
        AssessmentReportPage report = openTheObservations();
        int total = report.getObservationTotalFromBanner();

        Assert.assertEquals(
                report.getObservationTileCount(data.get("approval.tile.claimClosed")), total,
                "Every observation should be counted under Claim Closed before approval.");

        List<String> wrong = new ArrayList<>();
        for (int number = 1; number <= total; number++) {
            String title = observationTitle(number);

            if (!report.isObservationListed(title)) {
                wrong.add(title + ": not listed at all");
                continue;
            }
            report.openObservation(title);
            String status = report.getCurrentObservationStatus();

            if (!data.get("approval.status.claimClosed").equalsIgnoreCase(status)) {
                wrong.add(title + ": " + status);
            }
        }
        Assert.assertTrue(wrong.isEmpty(),
                "Every observation should be Claim Closed before the auditor approves any, but:\n  "
                        + String.join("\n  ", wrong));
    }

    // ------------------------------------------------------------------
    // Negative cases, run BEFORE the approvals that would invalidate them
    // ------------------------------------------------------------------

    @Test(priority = 5, dependsOnMethods = "everyObservationIsClaimClosed",
            description = "TC05 - Verify that Submit is unavailable for an observation the auditor has not approved yet")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The application enforces the order of the flow: an observation cannot be "
            + "submitted until its response has been approved. Checked before any approval "
            + "happens, because afterwards there is no unapproved observation left to check it "
            + "against.")
    public void submitIsUnavailableBeforeApproval() {
        AssessmentReportPage report = openTheObservations();
        report.openObservation(observationTitle(1));
        report.openVendorResponseTab();

        Assert.assertFalse(report.isObservationSubmitEnabled(),
                "Submit should be disabled for an observation whose response has not been "
                        + "approved, but the application offered it.");
    }

    @Test(priority = 6, dependsOnMethods = "everyObservationIsClaimClosed",
            description = "TC06 - Verify that approving without any review comments is refused and the observation stays Claim Closed")
    @Severity(SeverityLevel.NORMAL)
    @Description("Review Comments is a mandatory field on the Vendor Response tab. Approving "
            + "with it empty must be refused, and — the part that matters — the observation must "
            + "still be Claim Closed afterwards. A refusal that quietly approved anyway would "
            + "look identical from the popup alone.")
    public void approvingWithoutCommentsIsRefused() {
        AssessmentReportPage report = openTheObservations();
        report.openObservation(observationTitle(1));
        report.openVendorResponseTab();

        report.enterReviewComments("");
        report.approve();
        report.dismissOutcomePopupIfPresent();

        String status = report.getCurrentObservationStatus();
        Assert.assertTrue(data.get("approval.status.claimClosed").equalsIgnoreCase(status),
                "An approval with no review comments should leave the observation Claim Closed, "
                        + "but it now reads '" + status + "'.");
    }

    @Test(priority = 7, dependsOnMethods = "everyObservationIsClaimClosed",
            description = "TC07 - Verify that an observation that does not exist is not listed")
    @Severity(SeverityLevel.MINOR)
    @Description("Guards the check the other tests rely on. If the panel matched any title put "
            + "to it, every 'the observation is listed' assertion elsewhere would pass without "
            + "meaning anything.")
    public void anObservationThatDoesNotExistIsNotListed() {
        AssessmentReportPage report = openTheObservations();

        Assert.assertFalse(report.isObservationListed(data.get("approval.observation.absent")),
                "The panel reported an observation that was never raised.");
    }

    @Test(priority = 8, dependsOnMethods = "everyObservationIsClaimClosed",
            description = "TC08 - Verify that the auditor's decision controls are offered on the Vendor Response tab")
    @Severity(SeverityLevel.NORMAL)
    @Description("Approve and Reject belong to the vendor's response, not to the observation "
            + "itself, so they live on the Vendor Response tab. Confirms both are offered there "
            + "— Reject is checked for presence only and never clicked, since rejecting would "
            + "take the observation down a different path and break the flow under test.")
    public void theDecisionControlsAreOnTheVendorResponseTab() {
        AssessmentReportPage report = openTheObservations();
        report.openObservation(observationTitle(1));
        report.openVendorResponseTab();

        Assert.assertTrue(report.isApproveEnabled(),
                "Approve should be offered on the Vendor Response tab.");
        Assert.assertTrue(report.isRejectOffered(),
                "Reject should be offered on the Vendor Response tab.");
    }

    // ------------------------------------------------------------------
    // Step 5-8: approve every response
    // ------------------------------------------------------------------

    @Test(priority = 10, dependsOnMethods = {"submitIsUnavailableBeforeApproval",
            "approvingWithoutCommentsIsRefused", "theDecisionControlsAreOnTheVendorResponseTab"},
            description = "TC09 - Verify that every vendor response can be approved with review comments and moves to Claim Closed Approved")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The core of the module. For each observation: open it, open the Vendor "
            + "Response tab, enter review comments and approve — then confirm the application "
            + "recorded it by the status reaching Claim Closed Approved. Every observation is "
            + "reported on, so one failure does not hide the state of the others.")
    public void everyVendorResponseIsApproved() {
        AssessmentReportPage report = openTheObservations();
        int total = report.getObservationTotalFromBanner();

        List<String> problems = new ArrayList<>();

        for (int number = 1; number <= total; number++) {
            String title = observationTitle(number);

            // A fresh screen for EVERY observation, including the first. The vendor side of this
            // same screen proved the need: acting on a screen a previous submission has already
            // touched leaves the application ignoring the next one, and the very first
            // observation is no exception — it was the single failure of a full run for exactly
            // this reason.
            report = openTheObservations();
            report.openObservation(title);
            report.openVendorResponseTab();

            // Already approved? Then leave it alone and check it, rather than clicking Approve
            // at a screen that no longer offers it.
            //
            // This is not hypothetical tidiness. The negative test above deliberately attempts an
            // approval with no comments; if the application ever accepts one, that observation
            // arrives here already approved, and a blind second Approve would fail on a control
            // that has gone — reporting a missing button instead of the real finding, which the
            // negative test has already stated plainly. A retried run reaches the same state.
            String status = report.getCurrentObservationStatus();
            if (!data.get("approval.status.claimClosedApproved").equalsIgnoreCase(status)) {
                report.enterReviewComments(data.get("approval.reviewComments"));
                status = report.approveExpectingSuccess();
            }

            if (!data.get("approval.status.claimClosedApproved").equalsIgnoreCase(status)) {
                problems.add(title + ": still reads '" + status + "' after Approve");
            }
        }
        Assert.assertTrue(problems.isEmpty(),
                "The application did not approve every vendor response:\n  "
                        + String.join("\n  ", problems));
    }

    @Test(priority = 11, dependsOnMethods = "everyVendorResponseIsApproved",
            description = "TC10 - Verify that every approved observation is counted under Claim Closed Approved")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The tile is the application's own tally, so it is checked independently of the "
            + "per-observation statuses the previous test asserted — the two agreeing is what "
            + "makes the result trustworthy.")
    public void allObservationsAreCountedAsClaimClosedApproved() {
        AssessmentReportPage report = openTheObservations();
        int total = report.getObservationTotalFromBanner();

        int approved = report.awaitObservationTileCount(
                data.get("approval.tile.claimClosedApproved"), total);
        Assert.assertEquals(approved, total,
                "Every observation should be counted under Claim Closed Approved after approval.");

        Assert.assertEquals(
                report.getObservationTileCount(data.get("approval.tile.claimClosedRejected")), 0,
                "No observation should have been rejected.");
    }

    // ------------------------------------------------------------------
    // Step 9-11: submit every approved observation
    // ------------------------------------------------------------------

    @Test(priority = 12, dependsOnMethods = "allObservationsAreCountedAsClaimClosedApproved",
            description = "TC11 - Verify that every approved observation can be submitted and moves to Closed")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Submits each approved observation one at a time and confirms it reaches "
            + "Closed. Confirmed by the observation's own status, not by the click: a submit the "
            + "application drops leaves no trace at the point of clicking.")
    public void everyApprovedObservationIsSubmitted() {
        AssessmentReportPage report = openTheObservations();
        int total = report.getObservationTotalFromBanner();

        List<String> problems = new ArrayList<>();

        for (int number = 1; number <= total; number++) {
            String title = observationTitle(number);

            report = openTheObservations();
            report.openObservation(title);
            report.openVendorResponseTab();

            if (!report.isObservationSubmitEnabled()) {
                problems.add(title + ": Submit is unavailable even though the response was approved");
                continue;
            }
            String status = report.submitObservationExpectingSuccess();

            if (!data.get("approval.status.closed").equalsIgnoreCase(status)) {
                problems.add(title + ": still reads '" + status + "' after Submit");
            }
        }
        Assert.assertTrue(problems.isEmpty(),
                "The application did not close every observation:\n  "
                        + String.join("\n  ", problems));
    }

    @Test(priority = 13, dependsOnMethods = "everyApprovedObservationIsSubmitted",
            description = "TC12 - Verify that the closed count and progress bar report every observation as closed")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Two independent readings of the same fact — the 'Closed Observations (n Out Of "
            + "m)' banner and the progress bar — because either alone can lag behind the other, "
            + "and a module that claims everything is closed should be able to show it twice.")
    public void everyObservationIsReportedClosed() {
        AssessmentReportPage report = openTheObservations();
        int total = report.getObservationTotalFromBanner();

        int closed = report.awaitClosedObservationCount(total);
        Assert.assertEquals(closed, total,
                "The banner should report every observation as closed.");

        int progress = report.awaitObservationProgress(
                Integer.parseInt(data.get("approval.progress.complete")));
        Assert.assertEquals(progress, Integer.parseInt(data.get("approval.progress.complete")),
                "The progress bar should read 100% once every observation is closed.");

        Assert.assertEquals(
                report.awaitObservationTileCount(data.get("approval.tile.observationClosed"), total),
                total, "Every observation should be counted under Observation Closed.");
        Assert.assertEquals(
                report.getObservationTileCount(data.get("approval.tile.observationOpen")), 0,
                "No observation should still be Open once all are closed.");
    }

    // ------------------------------------------------------------------
    // Step 13: the assessment itself closes
    // ------------------------------------------------------------------

    @Test(priority = 14, dependsOnMethods = "everyObservationIsReportedClosed",
            description = "TC13 - Verify that the assessment reads Closed with its observations Completed after every observation is closed")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Returns to the Assessment Review listing and checks the assessment's own two "
            + "statuses. This is what the closure was for: the observations are an internal "
            + "detail, the listing is what a reader of the application actually sees.")
    public void theAssessmentIsClosed() {
        AssessmentReportPage report = openTheObservations();
        AssessmentReviewPage listing = report.navigateBack();

        Assert.assertTrue(listing.isLoaded(),
                "The application did not return to the Assessment Review listing. URL: "
                        + listing.getCurrentUrl());

        Map<String, String> row = listing.getRowFor(VENDOR, ASSESSMENT);
        Assert.assertNotNull(row, "The assessment is no longer listed after being closed.");

        assertStatusEquals(row.get(AssessmentReviewPage.COL_STATUS),
                data.get("approval.assessment.statusAfter"),
                "The assessment should be Closed once every observation is closed.");
        assertStatusEquals(row.get(AssessmentReviewPage.COL_OBSERVATION_STATUS),
                data.get("approval.assessment.observationStatusAfter"),
                "The observations should be Completed once every one of them is closed.");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** "Title 3" — built from the prefix the module that created the observations used. */
    private String observationTitle(int number) {
        return TITLE_PREFIX + " " + number;
    }

    private AssessmentReviewPage openAssessmentReview() {
        ensureLoggedIn();
        return new NavBar(page).openAssessmentReview();
    }

    /** Opens the assessment and its Observations view — the screen this module works on. */
    private AssessmentReportPage openTheObservations() {
        return openAssessmentReview()
                .openForReview(VENDOR, ASSESSMENT)
                .openObservationsPanel();
    }

    /**
     * Compares a status ignoring case.
     *
     * The application varies its capitalisation for one and the same state between screens, so a
     * case-sensitive comparison fails on a difference no reader would consider a defect.
     */
    private void assertStatusEquals(String actual, String expected, String message) {
        Assert.assertNotNull(actual, message + " (the status was not present at all)");
        Assert.assertTrue(expected.equalsIgnoreCase(actual.trim()),
                message + " Expected '" + expected + "' but found '" + actual + "'");
    }
}
