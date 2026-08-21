package com.framework.tests.vendor;

import com.framework.base.VendorBaseTest;
import com.framework.pages.vendor.AssessmentPage;
import com.framework.pages.vendor.DashboardPage;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

/**
 * Vendor → Assessment (/Assessment).
 *
 * THIS CLASS IS THE FAR SIDE OF THE AUDITOR FLOW. Everything it asserts against was created by
 * the auditor suite in the same run: Vendor created "Citrus V", VendorUserManagement created the
 * account these tests sign in with, and QuestionnaireAssessmentCreation scheduled the assessment
 * that must now appear here. That is what makes the assertions specific — the expected name,
 * window and periodicity are read from the same properties files the auditor tests wrote them
 * from, rather than restated as literals that could drift.
 *
 * ORDERING IS A HARD DEPENDENCY, not a preference. The cleanup layer hard-deletes the vendor,
 * its users and its assessments before every run (plan orders 1-10, 32-38 and 50), and the
 * auditor suite recreates them. So:
 *
 *   - in testng.xml this class runs AFTER the auditor block;
 *   - run on its own it needs -Dcleanup.enabled=false, or cleanup will delete the very records
 *     it is about to look for.
 *
 * SESSION: the vendor application is a separate deployment with its own login, handled by
 * {@link VendorBaseTest}. The auditor suite's session is irrelevant here and vice versa.
 */
@Story("Vendor - Assessment")
public class VendorAssessment extends VendorBaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/vendor-assessment.properties");

    /** Read from the auditor suite's own data, so both halves describe the same record. */
    private static final PropertyDataReader templates =
            PropertyDataReader.of("test-data/templates.properties");
    private static final PropertyDataReader assessments =
            PropertyDataReader.of("test-data/assessments.properties");

    private static final String ASSESSMENT_NAME = templates.get("template.name");
    private static final String PERIODICITY = assessments.get("assessment.periodicity");

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that a vendor user can sign in and lands on the vendor dashboard")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Signs in to the vendor application and verifies it lands on the dashboard. "
            + "Nothing else in this class can pass if this does not.")
    public void vendorUserCanSignIn() {
        DashboardPage dashboard = loginAsVendor();

        Assert.assertTrue(dashboard.isLoaded(),
                "The vendor dashboard did not load. URL: " + dashboard.getCurrentUrl());
        Assert.assertTrue(dashboard.getCurrentUrl().contains(data.get("vendorAssessment.dashboard.path")),
                "Expected to land on " + data.get("vendorAssessment.dashboard.path")
                        + " but the application is at: " + dashboard.getCurrentUrl());
    }

    @Test(priority = 2, description = "TC02 - Verify that the Assessment screen opens from the vendor navigation")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens Assessment from the nav bar and verifies the screen and its grid load.")
    public void assessmentScreenOpens() {
        AssessmentPage assessment = loginAndOpenAssessments();

        Assert.assertTrue(assessment.isLoaded(),
                "The Assessment screen did not load. URL: " + assessment.getCurrentUrl());
        Assert.assertTrue(assessment.getCurrentUrl().contains(data.get("vendorAssessment.page.path")),
                "Expected the " + data.get("vendorAssessment.page.path")
                        + " route, but the application is at: " + assessment.getCurrentUrl());
    }

    @Test(priority = 3, description = "TC03 - Verify that the assessment grid offers every documented column")
    @Severity(SeverityLevel.NORMAL)
    @Description("Checks the assessment grid's column headers against the documented set.")
    public void gridShowsTheDocumentedColumns() {
        AssessmentPage assessment = loginAndOpenAssessments();

        List<String> headers = assessment.getGridHeaders();
        for (String expected : splitCsv(data.get("vendorAssessment.expectedGridHeaders"))) {
            Assert.assertTrue(headers.contains(expected),
                    "The grid is missing the '" + expected + "' column. Headers: " + headers);
        }
    }

    @Test(priority = 4, description = "TC04 - Verify that the assessment the auditor scheduled is listed for the vendor")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The auditor suite scheduled an assessment against this vendor earlier in the "
            + "run. It must now be visible to the vendor, with the same name and periodicity it "
            + "was raised with — this is the handover between the two applications.")
    public void theScheduledAssessmentIsListed() {
        AssessmentPage assessment = loginAndOpenAssessments();

        Assert.assertTrue(assessment.hasAssessment(ASSESSMENT_NAME),
                "The assessment '" + ASSESSMENT_NAME + "' that the auditor suite scheduled is not "
                        + "listed for this vendor. Rows found: "
                        + assessment.getDisplayedAssessmentNames()
                        + ". If the auditor suite did not run first, this record does not exist.");

        Map<String, String> row = assessment.getRowFor(ASSESSMENT_NAME);
        Assert.assertEquals(row.get(AssessmentPage.COL_PERIODICITY), PERIODICITY,
                "The assessment is listed with the wrong periodicity. Row: " + row);
    }

    @Test(priority = 5, description = "TC05 - Verify that a newly scheduled assessment is Pending with no observations")
    @Severity(SeverityLevel.CRITICAL)
    @Description("An assessment the vendor has not answered yet must arrive as Pending, and "
            + "with no observations raised against it.")
    public void aNewAssessmentIsPendingWithNoObservations() {
        AssessmentPage assessment = loginAndOpenAssessments();

        Assert.assertEquals(assessment.getStatusOf(ASSESSMENT_NAME),
                data.get("vendorAssessment.status.pending"),
                "A freshly scheduled assessment should be Pending for the vendor. Row: "
                        + assessment.getRowFor(ASSESSMENT_NAME));
        Assert.assertEquals(assessment.getObservationStatusOf(ASSESSMENT_NAME),
                data.get("vendorAssessment.observationStatus.none"),
                "No observations should exist against an unanswered assessment. Row: "
                        + assessment.getRowFor(ASSESSMENT_NAME));
    }

    @Test(priority = 6, description = "TC06 - Verify that the assessment start and end dates form a valid window")
    @Severity(SeverityLevel.NORMAL)
    @Description("Both dates must parse in the format the grid advertises, and the window must "
            + "run forwards — an end date before its start would be a scheduling defect the "
            + "vendor screen would otherwise show without complaint.")
    public void theAssessmentWindowIsAValidRange() {
        AssessmentPage assessment = loginAndOpenAssessments();
        Map<String, String> row = assessment.getRowFor(ASSESSMENT_NAME);
        Assert.assertNotNull(row, "'" + ASSESSMENT_NAME + "' is not listed, so its window "
                + "cannot be checked. Rows found: " + assessment.getDisplayedAssessmentNames());

        LocalDate start = parseGridDate(row.get(AssessmentPage.COL_START), AssessmentPage.COL_START);
        LocalDate end = parseGridDate(row.get(AssessmentPage.COL_END), AssessmentPage.COL_END);

        Assert.assertFalse(end.isBefore(start),
                "The assessment window ends before it starts: " + start + " to " + end);
    }

    @Test(priority = 7, description = "TC07 - Verify that the listed assessment offers the view action")
    @Severity(SeverityLevel.NORMAL)
    @Description("The eye icon is the vendor's only way into an assessment, so its absence "
            + "would leave the assessment unanswerable.")
    public void theAssessmentOffersTheViewAction() {
        AssessmentPage assessment = loginAndOpenAssessments();

        Assert.assertTrue(assessment.hasViewActionFor(ASSESSMENT_NAME),
                "The row for '" + ASSESSMENT_NAME + "' offers no view action, so the vendor has "
                        + "no way to open it.");
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    /** Parses a grid date, failing with the offending value rather than a bare exception. */
    private LocalDate parseGridDate(String value, String column) {
        DateTimeFormatter format =
                DateTimeFormatter.ofPattern(data.get("vendorAssessment.dateFormat"));
        try {
            return LocalDate.parse(value, format);
        } catch (DateTimeParseException e) {
            throw new AssertionError("The " + column + " column holds '" + value
                    + "', which is not a " + data.get("vendorAssessment.dateFormat") + " date", e);
        }
    }

    private List<String> splitCsv(String csv) {
        return java.util.Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
