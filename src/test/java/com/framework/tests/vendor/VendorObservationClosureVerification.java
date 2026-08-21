package com.framework.tests.vendor;

import com.framework.base.VendorBaseTest;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.LoginPage;
import com.framework.pages.vendor.components.NavBar;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Map;

/**
 * The vendor's view of an assessment the auditor has closed — step 14 of the approval flow.
 *
 * WHY THIS IS A SEPARATE CLASS FROM {@code AuditorObservationApproval}, which owns the rest of
 * that flow: it signs into a DIFFERENT APPLICATION. The two deployments have their own base
 * URLs, their own navigation and their own accounts, and the framework models that with two base
 * classes — {@link VendorBaseTest} points the browser at the vendor deployment and, importantly,
 * carries the sign-in that survives the QA server's "Request is not safe" rejection.
 *
 * That last point is not a stylistic preference. The vendor account locks after two failed
 * sign-ins, and it HAS been locked for thirty minutes in this project by a login written by hand
 * without that protection. Driving the vendor application from an auditor class would mean
 * duplicating the hardened login, which is exactly how that happened.
 *
 * DEPENDS ON THE AUDITOR HAVING CLOSED EVERYTHING. It reads state and changes nothing, so it is
 * safe to re-run, but it only passes after AuditorObservationApproval has run in the same chain.
 */
@Story("Vendor - Observation Closure Verification")
public class VendorObservationClosureVerification extends VendorBaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/auditor-observation-approval.properties");
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");

    private static final String ASSESSMENT = templates.get("template.name");

    @Test(priority = 1,
            description = "TC01 - Verify that the vendor can sign in and open the Assessment screen after the auditor has closed the observations")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Signs in to the vendor application and opens the Assessment module, the screen "
            + "that reports the assessment's status back to the vendor.")
    public void theVendorAssessmentScreenOpens() {
        AssessmentPage listing = loginAndOpenAssessments();

        Assert.assertTrue(listing.isLoaded(),
                "The vendor Assessment screen did not load. URL: " + listing.getCurrentUrl());
    }

    @Test(priority = 2, dependsOnMethods = "theVendorAssessmentScreenOpens",
            description = "TC02 - Verify that the vendor sees the assessment as Approved with its observations Completed once the auditor has closed them")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The closure must be visible to the vendor, not only to the auditor — the two "
            + "applications read the same record and this is the only check that they agree. "
            + "Note the assessment reads Approved on the vendor side while the auditor sees it "
            + "as Closed: the same state, described from each party's point of view.")
    public void theVendorSeesTheAssessmentCompleted() {
        AssessmentPage listing = loginAndOpenAssessments();

        Assert.assertTrue(listing.hasAssessment(ASSESSMENT),
                "The assessment '" + ASSESSMENT + "' is not listed for this vendor. Rows found: "
                        + listing.getDisplayedAssessmentNames());

        Map<String, String> row = listing.getRowFor(ASSESSMENT);
        assertStatusEquals(row.get(AssessmentPage.COL_STATUS),
                data.get("approval.vendor.assessment.statusAfter"),
                "The vendor should see the assessment as Approved after the auditor closed it.");
        assertStatusEquals(row.get(AssessmentPage.COL_OBSERVATION_STATUS),
                data.get("approval.vendor.assessment.observationStatusAfter"),
                "The vendor should see the observations as Completed after the auditor closed them.");
    }

    @Test(priority = 99, dependsOnMethods = "theVendorSeesTheAssessmentCompleted",
            description = "TC99 - Verify that logging out ends the vendor session and returns to the login page")
    @Severity(SeverityLevel.NORMAL)
    @Description("Leaves the vendor application signed out, so the next run starts from a clean "
            + "session rather than inheriting this one.")
    public void logoutEndsTheSession() {
        loginAndOpenAssessments().navBar().logout();

        // WAIT for the login page rather than reading the address bar the instant logout is
        // clicked. Logging out confirms a dialog and then redirects, so the URL still names the
        // previous screen for a moment afterwards — this assertion failed on exactly that,
        // reporting ".../Assessment" for a logout that was working perfectly well.
        //
        // The same two checks the vendor observation module makes, deliberately: the login page
        // being present, AND the authenticated navigation being gone. The second matters because
        // this application renders its login route with the session still live if the sign-out
        // did not actually take effect.
        LoginPage login = new LoginPage(page);
        Assert.assertTrue(login.waitUntilLoaded().isLoaded(),
                "Expected the login page after logging out, but the application is at: "
                        + page.url());
        Assert.assertFalse(new NavBar(page).isDisplayed(),
                "The authenticated navigation is still present after logout.");
    }

    /** Compares a status ignoring case — the two applications capitalise them differently. */
    private void assertStatusEquals(String actual, String expected, String message) {
        Assert.assertNotNull(actual, message + " (the status was not present at all)");
        Assert.assertTrue(expected.equalsIgnoreCase(actual.trim()),
                message + " Expected '" + expected + "' but found '" + actual + "'");
    }
}
