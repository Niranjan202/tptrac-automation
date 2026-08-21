package com.framework.tests.vendor;

import com.framework.base.VendorBaseTest;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.LoginPage;
import com.framework.pages.vendor.ObservationsPage;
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
 * Vendor → Assessment → Observations: answering the observations the auditor raised.
 *
 * THE FOURTH LEG OF ONE LOOP, and the one that closes it:
 *
 *   QuestionnaireAssessmentCreation  schedules the assessment      (auditor)
 *   VendorAssessmentSubmission       answers and submits it        (vendor)
 *   AssessmentReview                 reviews it, raises Title 1..n (auditor)
 *   VendorObservationResponse        answers those observations    (vendor)
 *
 * Every value it asserts against is read from the properties the earlier legs wrote from — the
 * observation titles come from assessment-review.properties, so renaming them moves both classes
 * together.
 *
 * THE GATE IS DELIBERATE. Step 3 of the specification says: verify the assessment is Approved
 * with observations In Progress, and if it is not, fail rather than proceed. That is why TC01
 * is a hard dependency of everything after it — responding to observations on an assessment in
 * the wrong state would produce failures that describe the wrong problem.
 *
 * ONE-WAY, like the two submissions before it. Once an observation is submitted it leaves Open,
 * so re-running needs a fresh assessment from a full-chain run.
 */
@Story("Vendor - Observation response")
public class VendorObservationResponse extends VendorBaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/vendor-observation.properties");
    private static final PropertyDataReader review =
            PropertyDataReader.of("test-data/assessment-review.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");

    private static final String ASSESSMENT = templates.get("template.name");
    private static final String TITLE_PREFIX = review.get("review.observation.titlePrefix");
    private static final String OPEN = data.get("vendorObservation.status.open");
    private static final String MARK_AS = data.get("vendorObservation.markAs");

    // =====================================================================
    // Positive flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the reviewed assessment is Approved with its observations In Progress")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The gate for everything below. The auditor has reviewed the assessment and "
            + "raised observations, so the vendor must see it Approved with its observation "
            + "status In Progress. If it does not, this fails here rather than letting later "
            + "tests report symptoms of the wrong state.")
    public void assessmentIsApprovedWithObservationsInProgress() {
        AssessmentPage listing = loginAndOpenAssessments();

        Assert.assertTrue(listing.hasAssessment(ASSESSMENT),
                "The assessment '" + ASSESSMENT + "' is not listed for this vendor. Rows found: "
                        + listing.getDisplayedAssessmentNames()
                        + ". The auditor suite must have reviewed one first.");

        Map<String, String> row = listing.getRowFor(ASSESSMENT);
        assertStatusEquals(row.get(AssessmentPage.COL_STATUS),
                data.get("vendorObservation.assessment.statusBefore"),
                "The assessment should be Approved before the vendor answers observations. "
                        + "Row: " + row);
        assertStatusEquals(row.get(AssessmentPage.COL_OBSERVATION_STATUS),
                data.get("vendorObservation.assessment.observationStatusBefore"),
                "Observations should be in progress, so there is something to answer. "
                        + "Row: " + row);
    }

    @Test(priority = 2, dependsOnMethods = "assessmentIsApprovedWithObservationsInProgress",
            description = "TC02 - Verify that the Observations screen opens from the assessment view icon")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens the assessment through its row's view icon and then the left-hand "
            + "Observations tile, and verifies the observations screen loads.")
    public void observationsScreenOpens() {
        ObservationsPage observations = openTheObservations();

        Assert.assertTrue(observations.isLoaded(),
                "The Observations screen did not load. URL: " + observations.getCurrentUrl());
        Assert.assertTrue(observations.getCurrentUrl()
                        .contains(data.get("vendorObservation.page.path")),
                "Expected the " + data.get("vendorObservation.page.path")
                        + " route, but the application is at: " + observations.getCurrentUrl());
    }

    @Test(priority = 3, dependsOnMethods = "observationsScreenOpens",
            description = "TC03 - Verify that every observation the auditor raised is Open before the vendor responds")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Checks each observation one by one. All of them must be Open before the "
            + "vendor answers any — the count comes from the application, so a template with a "
            + "different number of observations needs no change here.")
    public void everyObservationIsOpen() {
        ObservationsPage observations = openTheObservations();

        int total = observations.getTotalObservationCount();
        Assert.assertTrue(total > 0, "The assessment reports no observations to answer.");

        Assert.assertEquals(observations.getClosedCount(), 0,
                "No observation should be closed before the vendor has answered any.");
        Assert.assertEquals(observations.getCountFor(data.get("vendorObservation.tile.open")),
                total, "Every observation should be Open before the vendor answers.");

        List<String> wrong = new ArrayList<>();
        for (int number = 1; number <= total; number++) {
            String title = TITLE_PREFIX + " " + number;
            observations.openObservation(title);

            String status = observations.getCurrentObservationStatus();
            if (!OPEN.equalsIgnoreCase(status.trim())) {
                wrong.add(title + " is '" + status + "'");
            }
        }

        Assert.assertTrue(wrong.isEmpty(),
                "Every observation should be " + OPEN + " before the vendor answers, but: "
                        + String.join(", ", wrong));
    }

    @Test(priority = 4, dependsOnMethods = "everyObservationIsOpen",
            description = "TC04 - Verify that every observation can be answered as Claim Closed, saved and submitted successfully")
    @Severity(SeverityLevel.BLOCKER)
    @Description("For each observation: opens the Response tab, marks it Claim Closed, enters "
            + "the mandatory comments, saves, then submits it and records what the application "
            + "reports. Save and Submit are separate actions in this application — saving alone "
            + "leaves the observation Open — so both are performed and the outcome is checked "
            + "rather than assumed.")
    public void answerAndSubmitEveryObservation() {
        ObservationsPage observations = openTheObservations();
        int total = observations.getTotalObservationCount();

        List<String> problems = new ArrayList<>();

        for (int number = 1; number <= total; number++) {
            String title = TITLE_PREFIX + " " + number;

            // Re-enter the screen for EVERY observation, including the first.
            //
            // Submitting leaves client state behind that stops the next submission being
            // recorded, so each one needs a screen it has not already acted on. The first
            // observation is no exception, and proving that took a run: with this reload
            // applied only from the second onwards, Titles 2-5 submitted and Title 1 — the one
            // case still using the screen as first opened — was the single failure, twice
            // running. Title 4 had failed the run before for the same reason and passed once it
            // got a fresh screen.
            observations = openTheObservations();

            observations.openObservation(title);
            observations.openResponseTab();

            observations.markObservationAs(MARK_AS);
            if (!observations.isMarkedAs(MARK_AS)) {
                problems.add(title + ": '" + MARK_AS + "' would not stay selected");
                continue;
            }
            observations.enterVendorComments(data.get("vendorObservation.comments"));

            observations.save();
            String saveMessage = observations.readOutcomeMessageIfPresent();
            observations.dismissOutcomePopupIfPresent();

            if (!observations.isSubmitObservationEnabled()) {
                problems.add(title + ": Submit Observation is unavailable after saving"
                        + (saveMessage.isEmpty() ? "" : " (the application said: " + saveMessage + ")"));
                continue;
            }

            observations.submitObservation();
            String message = observations.readOutcomeMessageIfPresent();
            observations.dismissOutcomePopupIfPresent();

            // PROVE it, do not assume it. The click alone is worthless evidence: an earlier
            // version reported all five as submitted while the application had recorded only
            // one, because the status tiles it checked move on Save rather than on Submit. The
            // Submitted filter is the only thing that distinguishes the two.
            boolean submitted = observations.isSubmitted(title);
            System.out.println("Observation '" + title + "' submitted=" + submitted
                    + (message.isEmpty() ? " (no message shown)" : " — " + message));

            if (!submitted) {
                problems.add(title + ": still listed as " + ObservationsPage.FILTER_NOT_SUBMITTED
                        + " after Submit Observation was clicked"
                        + (message.isEmpty() ? "" : " (the application said: " + message + ")"));
            }
        }

        Assert.assertTrue(problems.isEmpty(),
                "The application did not accept every observation response:\n  "
                        + String.join("\n  ", problems));
    }

    @Test(priority = 5, dependsOnMethods = "answerAndSubmitEveryObservation",
            description = "TC05 - Verify that no observation is left Open or unsubmitted once all are submitted")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Two independent checks, because they answer different questions: the counters "
            + "prove the responses were recorded, and the Non-Submitted filter proves they were "
            + "actually SUBMITTED. The counters alone cannot tell the two apart — they move on "
            + "Save — so relying on them reported success for observations that were never sent.")
    public void noObservationRemainsOpen() {
        ObservationsPage observations = openTheObservations();
        int total = observations.getTotalObservationCount();

        int stillOpen = observations.awaitCountFor(data.get("vendorObservation.tile.open"), 0);
        Assert.assertEquals(stillOpen, 0,
                "Observations are still Open after every one was submitted, so some responses "
                        + "were not recorded.");
        Assert.assertEquals(
                observations.getCountFor(data.get("vendorObservation.tile.claimClosed")), total,
                "Every submitted observation should be counted as " + MARK_AS + ".");

        observations.filterBy(ObservationsPage.FILTER_NOT_SUBMITTED);
        List<String> notSubmitted = observations.getListedObservationTitles();
        observations.filterBy(ObservationsPage.FILTER_ALL);

        Assert.assertTrue(notSubmitted.isEmpty(),
                "These observations were saved but never submitted: " + notSubmitted
                        + ". A saved response still counts as " + MARK_AS + " on the tiles, "
                        + "which is why the counters above do not catch this.");
    }

    @Test(priority = 6, dependsOnMethods = "noObservationRemainsOpen",
            description = "TC06 - Verify that the assessment listing reflects the submitted observations")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Returns to the assessment listing through the header's back control and "
            + "verifies the assessment's status. This is the evidence the submissions reached "
            + "the server rather than only the screen.")
    public void theListingReflectsTheSubmission() {
        ObservationsPage observations = openTheObservations();
        AssessmentPage listing = observations.navigateBackToAssessments();

        Map<String, String> row = listing.getRowFor(ASSESSMENT);
        Assert.assertNotNull(row, "'" + ASSESSMENT + "' is no longer listed after the "
                + "observations were submitted. Rows: " + listing.getDisplayedAssessmentNames());

        assertStatusEquals(row.get(AssessmentPage.COL_STATUS),
                data.get("vendorObservation.assessment.statusAfter"),
                "The observations were submitted but the assessment status did not change. "
                        + "Row: " + row);
    }

    @Test(priority = 7, dependsOnMethods = "theListingReflectsTheSubmission",
            description = "TC07 - Verify that logging out ends the vendor session and returns to the login page")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Logs out, confirms the prompt, and verifies the session is genuinely over.")
    public void logoutEndsTheSession() {
        loginAndOpenAssessments().navBar().logout();

        LoginPage login = new LoginPage(page);
        Assert.assertTrue(login.waitUntilLoaded().isLoaded(),
                "Expected the login page after logging out, but the application is at: "
                        + page.url());
        Assert.assertFalse(
                new com.framework.pages.vendor.components.NavBar(page).isDisplayed(),
                "The authenticated navigation is still present after logout.");
    }

    // =====================================================================
    // Negative scenarios
    // =====================================================================

    @Test(priority = 20, dependsOnMethods = "observationsScreenOpens",
            description = "TC20 - Verify that an observation that does not exist is not reported as present")
    @Severity(SeverityLevel.MINOR)
    @Description("Guards the lookup itself: if openObservation matched loosely, every other "
            + "assertion in this class would be meaningless.")
    public void anUnknownObservationIsNotFound() {
        ObservationsPage observations = openTheObservations();

        try {
            observations.openObservation("zzqq no such observation qqzz");
            Assert.fail("The screen claims to hold an observation that cannot exist.");
        } catch (IllegalStateException expected) {
            Assert.assertTrue(expected.getMessage().contains("not listed"),
                    "Expected a 'not listed' explanation, got: " + expected.getMessage());
        }
    }

    @Test(priority = 21, dependsOnMethods = "everyObservationIsOpen",
            description = "TC21 - Verify that the response choices are only offered on the Response tab")
    @Severity(SeverityLevel.NORMAL)
    @Description("The Observation tab is a read-only view of what the auditor raised. Offering "
            + "the Claim Closed choice there would let a vendor answer without opening the "
            + "response form at all.")
    public void responseChoicesAreNotOnTheObservationTab() {
        ObservationsPage observations = openTheObservations();
        observations.openObservation(TITLE_PREFIX + " 1");
        observations.openObservationTab();

        Assert.assertFalse(observations.isMarkedAs(MARK_AS),
                "The Observation tab shows a response already selected, though nothing has been "
                        + "answered yet.");
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private ObservationsPage openTheObservations() {
        return loginAndOpenAssessments().openObservations(ASSESSMENT);
    }

    /**
     * Compares a status ignoring case, for the reason the auditor review class documents: the
     * application varies its capitalisation between screens for one and the same state.
     */
    private void assertStatusEquals(String actual, String expected, String message) {
        Assert.assertNotNull(actual, message + " (the status was not present at all)");
        Assert.assertTrue(expected.equalsIgnoreCase(actual.trim()),
                message + " Expected '" + expected + "' but found '" + actual + "'");
    }
}
