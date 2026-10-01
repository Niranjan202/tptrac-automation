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
 * The auditor's half of Observation Planning: approving the remediation plans the vendor filed.
 *
 * Runs immediately after {@code VendorObservationPlanning}, which leaves every observation in
 * Review Pending. Approving them all and submitting is what finally moves each observation to
 * Open and the assessment to Completed — the state the later observation modules were written
 * against and have been unable to reach since the planning phase was introduced.
 *
 * APPROVE IS DISABLED UNTIL THE VENDOR HAS SUBMITTED. While an observation is Plan Awaited the
 * button exists, is visible, and does nothing. Probed against the live screen on 29 Sep 2026 with
 * the observations in Plan Awaited: Approve, Reject and Submit were all disabled. TC01 therefore
 * checks the state before the class relies on the buttons at all, so "the vendor never submitted"
 * cannot masquerade as "approval did not work".
 */
@Story("Auditor - Observation Plan Approval")
public class AuditorObservationPlanApproval extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/observation-planning.properties");
    private static final PropertyDataReader review =
            PropertyDataReader.of("test-data/assessment-review.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader vendors =
            PropertyDataReader.of("test-data/vendors.properties");

    private static final String ASSESSMENT = templates.get("template.name");
    private static final String VENDOR = vendors.get("vendor.new.name");
    private static final String TITLE_PREFIX = review.get("review.observation.titlePrefix");

    private static final String REVIEW_COMMENTS = data.get("planning.auditor.reviewComments");
    private static final String REVIEW_PENDING = data.get("planning.status.reviewPending");
    private static final String OPEN = data.get("planning.status.open");
    private static final String TILE_REVIEW_PENDING = data.get("planning.tile.reviewPending");
    private static final String TILE_PLAN_APPROVED = data.get("planning.tile.planApproved");

    /** Read from the screen rather than assumed, so the class follows whatever the review raised. */
    private static int observationCount;

    private AssessmentReviewPage openAssessmentReview() {
        ensureLoggedIn();
        return new NavBar(page).openAssessmentReview();
    }

    private AssessmentReportPage openPlanning() {
        return openAssessmentReview()
                .openForReview(VENDOR, ASSESSMENT)
                .openObservationPlanningPanel();
    }

    // ------------------------------------------------------------------
    // Gate: the vendor must have filed its plans first
    // ------------------------------------------------------------------

    @Test(priority = 1,
            description = "TC01 - Verify that the vendor's submitted plans arrive for the auditor as Review Pending")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the assessment's Observation Planning panel and checks the vendor's plans "
            + "have arrived. Until they do, Approve is disabled — so this is checked before "
            + "anything is clicked, to keep 'the vendor never submitted' from being reported as "
            + "'approval did not work'.")
    public void theVendorsPlansAwaitApproval() {
        AssessmentReportPage planning = openPlanning();

        observationCount = planning.getObservationTileCount(TILE_REVIEW_PENDING);
        Assert.assertTrue(observationCount > 0,
                "No observation is Review Pending, so the vendor has not submitted its "
                        + "remediation plans. The auditor has nothing to approve and the "
                        + "assessment cannot reach Completed.");
        System.out.println("Plans awaiting the auditor's approval: " + observationCount);

        // The header banner is the screen's own progress indicator — "Review Pending (5 Out Of 5)"
        // — and it must agree with the tile. Two independent readings of the same fact: a tile
        // that counts right while the banner does not would mean the screen is reporting the
        // auditor's workload inconsistently, which is worth catching here rather than puzzling
        // over when the count fails to fall later.
        Assert.assertEquals(planning.getReviewPendingCount(), observationCount,
                "The Review Pending banner and the Review Pending tile disagree. The tile counts "
                        + observationCount + " plan(s) awaiting a verdict.");
    }

    @Test(priority = 2, dependsOnMethods = "theVendorsPlansAwaitApproval",
            description = "TC02 - Verify that each plan reads Review Pending and withholds Approve until the auditor comments")
    @Severity(SeverityLevel.NORMAL)
    @Description("Each observation must be listed, must read Review Pending, and must offer a "
            + "Reject control. Approve must be WITHHELD at this point: Review Comments are "
            + "mandatory, and the application keeps Approve disabled until they are supplied, "
            + "which is the guard TC05 then relies on.")
    public void everyPlanIsReadyForAVerdict() {
        AssessmentReportPage planning = openPlanning();

        List<String> problems = new ArrayList<>();

        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;

            if (!planning.isObservationListed(title)) {
                problems.add(title + " is not listed");
                continue;
            }

            planning.openObservation(title).openVendorResponseTab();

            String status = planning.getCurrentObservationStatus();
            if (!REVIEW_PENDING.equalsIgnoreCase(status.trim())) {
                problems.add(title + " is '" + status + "'");
            }

            // APPROVE IS EXPECTED TO BE DISABLED HERE, and this test used to assert the
            // opposite. Review Comments are mandatory and the application gates Approve on
            // them — probed on 30 Sep 2026 against a plan in Review Pending: Approve was false
            // with the box empty and true the moment it carried text, while Reject stayed
            // available throughout. The run before that fix reported "Title 1..5 offers no
            // enabled Approve" about an application behaving exactly as designed, and took the
            // whole closure chain down with it.
            if (planning.isApproveEnabled()) {
                problems.add(title + " offers Approve with no review comments entered");
            }
            if (!planning.isRejectOffered()) {
                problems.add(title + " offers no Reject control");
            }
        }

        Assert.assertTrue(problems.isEmpty(),
                "The vendor's plans are not ready for a verdict: " + String.join(", ", problems));
    }

    // ------------------------------------------------------------------
    // Negative checks, before any verdict is issued
    //
    // Both are READ-ONLY by design. The obvious negative here — approving with the mandatory
    // review comments empty — was deliberately not written: if the application turned out to be
    // lenient it would APPROVE that observation, and the positive test below would then find a
    // plan already decided and an Approve button correctly disabled, failing for a reason that
    // has nothing to do with what it is testing. A negative test is not worth consuming the
    // fixture the rest of the class depends on.
    // ------------------------------------------------------------------

    @Test(priority = 3, dependsOnMethods = "everyPlanIsReadyForAVerdict",
            description = "TC03 - Verify that Submit is withheld before any plan has been approved")
    @Severity(SeverityLevel.NORMAL)
    @Description("The application must not accept a submission while plans are still undecided. "
            + "Checked before any approval is issued, so a Submit that is enabled from the start "
            + "cannot be mistaken for one that became enabled because the work was done.")
    public void submitIsWithheldBeforeAnyPlanIsApproved() {
        AssessmentReportPage planning = openPlanning();

        Assert.assertFalse(planning.isPlanSubmitEnabled(),
                "Submit is available before a single plan has been approved, so the application "
                        + "would close the planning phase with " + observationCount
                        + " observations still undecided.");
    }

    @Test(priority = 4, dependsOnMethods = "submitIsWithheldBeforeAnyPlanIsApproved",
            description = "TC04 - Verify that Reject is offered alongside Approve as the alternative verdict")
    @Severity(SeverityLevel.MINOR)
    @Description("A plan the auditor disagrees with must be refusable, not merely approvable. "
            + "Checks the Reject control is present and usable for every observation without "
            + "clicking it — rejecting one here would send it back to the vendor and strand the "
            + "chain, since nothing downstream re-plans a rejected observation.")
    public void rejectIsOfferedAsTheAlternativeVerdict() {
        AssessmentReportPage planning = openPlanning();

        List<String> missing = new ArrayList<>();
        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;
            planning.openObservation(title).openVendorResponseTab();
            if (!planning.isRejectOffered()) {
                missing.add(title);
            }
        }

        Assert.assertTrue(missing.isEmpty(),
                "The auditor is offered no way to reject the vendor's plan for: "
                        + String.join(", ", missing) + ". Approve would be the only verdict "
                        + "available, which is not a review.");
    }

    // ------------------------------------------------------------------
    // Approving
    // ------------------------------------------------------------------

    @Test(priority = 5, dependsOnMethods = "rejectIsOfferedAsTheAlternativeVerdict",
            description = "TC05 - Verify that the auditor can approve every vendor plan with review comments")
    @Severity(SeverityLevel.BLOCKER)
    @Description("For each observation: open its Vendor Response tab, record the review comments "
            + "and approve the plan. The comments box is matched by attribute rather than by id "
            + "because the application's id contains a dot, which CSS reads as a class separator.")
    public void everyPlanIsApproved() {
        AssessmentReportPage planning = openPlanning();

        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;

            planning.openObservation(title).openVendorResponseTab();
            planning.enterReviewComments(REVIEW_COMMENTS);

            Assert.assertTrue(awaitApproveEnabled(planning),
                    "Approve is not available for " + title + ", so its plan cannot be approved.");

            String message = planning.approveExpectingSuccess();
            System.out.println("Approved the plan for " + title + ": "
                    + (message.isEmpty() ? "(the application showed no message)" : message));
        }

        int approved = planning.awaitObservationTileCount(TILE_PLAN_APPROVED, observationCount);
        Assert.assertEquals(approved, observationCount,
                "All " + observationCount + " plans should be Plan Approved, but the screen "
                        + "counts " + approved + ".");

        // And the banner must have emptied: "Review Pending (0 Out Of 5)". Awaited rather than
        // read once — this header refreshes after the approval completes, not when the spinner
        // clears, and reading it immediately returns the previous figure. The same off-by-one
        // caught the review screen earlier in this suite.
        int stillPending = planning.awaitReviewPendingCount(0);
        Assert.assertEquals(stillPending, 0,
                "The Review Pending banner still reports " + stillPending + " of "
                        + observationCount + " awaiting a verdict after every plan was approved.");
    }

    @Test(priority = 6, dependsOnMethods = "everyPlanIsApproved",
            description = "TC06 - Verify that Submit becomes available once every plan is approved")
    @Severity(SeverityLevel.NORMAL)
    @Description("The application withholds Submit until every plan carries a verdict. Checked "
            + "separately from the submission so an incomplete set of approvals is distinguishable "
            + "from a refused submission.")
    public void submitIsEnabledOnceEveryPlanIsApproved() {
        AssessmentReportPage planning = openPlanning();

        Assert.assertTrue(planning.awaitPlanSubmitEnabled(),
                "Submit never became available, so the application still considers at least one "
                        + "plan undecided.");
    }

    @Test(priority = 7, dependsOnMethods = "submitIsEnabledOnceEveryPlanIsApproved",
            description = "TC07 - Verify that submitting the approvals moves every observation to Open")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Submits the approved plans. This is the step that ends the planning phase: each "
            + "observation leaves the planning statuses and becomes Open, which is where the "
            + "observation response and closure modules expect to find them.")
    public void submittingTheApprovalsOpensTheObservations() {
        AssessmentReportPage planning = openPlanning();

        planning.awaitPlanSubmitEnabled();
        planning.submitObservationPlans();
        String message = planning.readOutcomeMessageIfPresent();
        System.out.println("Plan approval submission result: "
                + (message.isEmpty() ? "(the application showed no message)" : message));

        // THE OBSERVATIONS PANEL, NOT THE PLANNING ONE. Submitting the approvals is exactly the
        // moment an observation graduates out of planning: the tiles go from "5 Observation
        // Planning / 0 Observations" to "0 Observation Planning / 5 Observations". Looking for
        // them where they used to be reports "Title 1 is not listed" about five observations that
        // are present and correct one tile over.
        planning.openObservationsPanel();

        List<String> wrong = new ArrayList<>();
        for (int number = 1; number <= observationCount; number++) {
            String title = TITLE_PREFIX + " " + number;
            planning.openObservation(title);
            String status = planning.awaitObservationStatus(OPEN);
            if (!OPEN.equalsIgnoreCase(status.trim())) {
                wrong.add(title + " is '" + status + "'");
            }
        }

        Assert.assertTrue(wrong.isEmpty(),
                "Every observation should be " + OPEN + " once its plan is approved and "
                        + "submitted, but: " + String.join(", ", wrong));
    }

    @Test(priority = 8, dependsOnMethods = "submittingTheApprovalsOpensTheObservations",
            description = "TC08 - Verify that the listing shows the assessment as Completed with observations In Progress")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Back on the Assessment Review listing, the assessment must now read Completed. "
            + "This is the precondition the observation response and closure modules were written "
            + "against, and the point at which the planning phase has fully paid out.")
    public void theListingShowsTheAssessmentCompleted() {
        // THROUGH THE SCREEN'S OWN BACK CONTROL, not by re-opening the menu. That is the path a
        // user takes after submitting, and it exercises the navigation rather than sidestepping
        // it; navigateBack() falls back to the menu only if the control cannot be identified,
        // so the assertion below is reached either way.
        AssessmentReviewPage listing = openPlanning().navigateBack();

        Map<String, String> row = listing.getRowFor(VENDOR, ASSESSMENT);
        Assert.assertNotNull(row, "'" + ASSESSMENT + "' for '" + VENDOR + "' is no longer listed. "
                + "Rows: " + listing.getDisplayedAssessmentNames());

        assertStatusEquals(row.get(AssessmentReviewPage.COL_STATUS),
                data.get("planning.assessment.statusAfterApproval"),
                "The plans were approved and submitted but the assessment status did not follow. "
                        + "Row: " + row);
        assertStatusEquals(row.get(AssessmentReviewPage.COL_OBSERVATION_STATUS),
                data.get("planning.assessment.observationStatusAfterApproval"),
                "The observations should be In Progress once they are Open. Row: " + row);
    }

    /**
     * Waits briefly for Approve to become usable rather than reading it once.
     *
     * The application enables this button a moment after the Vendor Response tab renders, so an
     * immediate read returns false against a control that is perfectly fine — observed on
     * 30 Sep 2026, where every observation reported approveEnabled=false and then approved
     * successfully, because the click path waits and the bare check did not.
     */
    private boolean awaitApproveEnabled(AssessmentReportPage planning) {
        for (int waited = 0; waited < 15000; waited += 250) {
            if (planning.isApproveEnabled()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    /**
     * Compares a status the application printed against the one expected, ignoring case and
     * surrounding space, and naming both when they differ.
     *
     * The same helper the sibling auditor classes carry. A raw assertEquals on these values
     * produces "expected [true] but found [false]", which says nothing about which status was
     * wrong — and on this screen the difference between Reviewed and Completed is the whole point.
     */
    private void assertStatusEquals(String actual, String expected, String message) {
        Assert.assertNotNull(actual, message + " (the status was not present at all)");
        Assert.assertTrue(expected.equalsIgnoreCase(actual.trim()),
                message + " Expected '" + expected + "' but found '" + actual + "'");
    }
}
