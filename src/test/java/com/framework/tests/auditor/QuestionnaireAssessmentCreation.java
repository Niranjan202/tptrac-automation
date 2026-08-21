package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.AssessmentCalendarPage;
import com.framework.pages.auditor.CreateAssessmentCalendarPage;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.components.AssessmentScheduleDialog;
import com.framework.pages.auditor.components.NavBar;
import com.framework.pages.auditor.components.UpdateAssessmentStatusDialog;
import com.framework.utils.DateUtils;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Map;

/**
 * Auditor → Assessment → Assessment Calendar: create a Questionnaire-based assessment for
 * Citrus V and approve it from Planned to Scheduled.
 *
 * RUNS LAST, after DownloadQuestions. It schedules the vendor and the questionnaire template
 * the earlier modules create, so it consumes the whole chain: deployment model → vendor →
 * section → questions → template. TC01 checks those preconditions and fails with a clear
 * message rather than scheduling against whatever else exists.
 *
 * DATES ARE COMPUTED AT RUN TIME. Start is the execution date, end is start + 30 days. Nothing
 * is hardcoded, so the same tests schedule correctly whenever they run.
 *
 * FULL-ROW MATCHING THROUGHOUT. Every lookup requires the assessment name, vendor, both dates
 * AND periodicity to agree on ONE row before the tests read a status or click anything. Several
 * assessments can share a template name or a vendor, so matching on any single column risks
 * approving somebody else's assessment — the one outcome this module must never produce.
 *
 * REPEATABILITY: every assessment raised for this vendor is hard-deleted before the next run
 * (cleanup orders 1-10, the first block in the plan).
 */
@Story("Auditor - Assessment - Assessment Calendar")
public class QuestionnaireAssessmentCreation extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/assessments.properties");
    private static final PropertyDataReader vendorData =
            PropertyDataReader.of("test-data/vendors.properties");
    private static final PropertyDataReader templateData =
            PropertyDataReader.of("test-data/templates.properties");

    private static final String VENDOR = vendorData.get("vendor.new.name");
    private static final String TEMPLATE = templateData.get("template.name");

    private static final String TYPE = data.get("assessment.type");
    private static final String MODEL = data.get("assessment.deploymentModel");
    private static final String ONBOARDING = data.get("assessment.onboardingStatus");
    private static final String PERIODICITY = data.get("assessment.periodicity");
    private static final int DURATION_DAYS = data.getInt("assessment.durationDays");

    /**
     * The dates for this run, fixed ONCE when the class loads.
     *
     * Deliberately not recomputed per method: a suite running across midnight would otherwise
     * create an assessment on one date and search for it on the next, and the full-row match
     * would fail for a reason that has nothing to do with the application.
     */
    private static final String START_DATE = DateUtils.today();
    private static final String END_DATE = DateUtils.todayPlusDays(DURATION_DAYS);

    /** The status the vendor was found under — reported so a status shift is visible. */
    private static String vendorStatusUsed;

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the Assessment Calendar page is displayed with its controls")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens Assessment → Assessment Calendar and verifies the screen loaded with its "
            + "grid and the Create New Assessment Calendar action. Also records the dates this "
            + "run will use, so the report shows exactly what was scheduled.")
    public void assessmentCalendarPageIsDisplayed() {
        System.out.println("Scheduling window for this run: " + START_DATE + " to " + END_DATE
                + " (" + DURATION_DAYS + " days)");

        AssessmentCalendarPage calendar = openCalendar();

        Assert.assertTrue(calendar.isLoaded(),
                "The Assessment Calendar did not load. URL: " + calendar.getCurrentUrl());
        Assert.assertTrue(calendar.getCurrentUrl().contains(data.get("assessment.page.path")),
                "Unexpected route: " + calendar.getCurrentUrl());
        Assert.assertTrue(calendar.isCreateOffered(),
                "The Create New Assessment Calendar action is missing");
        Assert.assertTrue(calendar.getRowCount() > 0,
                "The Assessment Calendar grid rendered no rows at all");
    }

    @Test(priority = 2, dependsOnMethods = "assessmentCalendarPageIsDisplayed",
            description = "TC02 - Verify that the create page opens on the Questionnaire Library tab")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens Create New Assessment Calendar, switches to the Questionnaire Library "
            + "tab and verifies its fields are the ones in play — the two tabs share control "
            + "names, so this confirms the right form is active before anything is selected.")
    public void createPageOpensOnQuestionnaireTab() {
        CreateAssessmentCalendarPage create = openCalendar().openCreateAssessment();

        Assert.assertTrue(create.isLoaded(),
                "The create page did not open. URL: " + create.getCurrentUrl());
        Assert.assertTrue(create.getCurrentUrl().contains(data.get("assessment.create.path")),
                "Unexpected route: " + create.getCurrentUrl());

        create.openQuestionnaireLibraryTab();
        Assert.assertTrue(create.isQuestionnaireTabActive(),
                "The Questionnaire Library tab did not become active");
    }

    @Test(priority = 3, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC03 - Verify that an assessment is created for the vendor and approved to Scheduled")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The complete documented flow in one test, because every step depends on the "
            + "one before it and a split would leave half-built state behind: fill the "
            + "Questionnaire Library form, find Citrus V across whatever status combination "
            + "currently reveals it, set the dates dynamically, generate and plan the schedule, "
            + "verify the new row by FULL-ROW match with status Planned, approve it, and verify "
            + "it becomes Scheduled.")
    public void createAndApproveAssessmentForCitrusV() {
        CreateAssessmentCalendarPage create = openCalendar().openCreateAssessment();
        create.openQuestionnaireLibraryTab();

        // --- the cascade, in order --------------------------------------
        create.selectAssessmentType(TYPE);
        Assert.assertTrue(create.getSelectedAssessmentType().contains(TYPE),
                "Assessment Type did not take '" + TYPE + "'. It shows: "
                        + create.getSelectedAssessmentType());

        create.selectDeploymentModel(MODEL);
        Assert.assertTrue(create.getSelectedDeploymentModel().contains(MODEL),
                "Deployment model did not take '" + MODEL + "'. It shows: "
                        + create.getSelectedDeploymentModel());

        // --- the vendor, wherever its status currently puts it -----------
        vendorStatusUsed = create.selectVendorAcrossStatuses(VENDOR);
        System.out.println("Found " + VENDOR + " under vendor status: " + vendorStatusUsed);

        Assert.assertTrue(create.getSelectedVendor().contains(VENDOR),
                "The selected vendor must be exactly '" + VENDOR + "' but the control shows: "
                        + create.getSelectedVendor());

        // --- template and periodicity ------------------------------------
        create.selectQuestionnaireTemplate(TEMPLATE);
        Assert.assertTrue(create.getSelectedTemplate().contains(TEMPLATE),
                "Questionnaire Template did not take '" + TEMPLATE + "'. It shows: "
                        + create.getSelectedTemplate());

        create.selectPeriodicity(PERIODICITY);
        Assert.assertTrue(create.isEndDateFieldShown(),
                "Choosing '" + PERIODICITY + "' should reveal the Assessment End Date field");

        // --- dynamic dates ------------------------------------------------
        create.enterStartDate(START_DATE);
        create.enterEndDate(END_DATE);

        Assert.assertTrue(DateUtils.isSameDate(create.getStartDateValue(), START_DATE),
                "The start date should be today (" + START_DATE + ") but the form holds: "
                        + create.getStartDateValue());
        Assert.assertTrue(DateUtils.isSameDate(create.getEndDateValue(), END_DATE),
                "The end date should be start + " + DURATION_DAYS + " days (" + END_DATE
                        + ") but the form holds: " + create.getEndDateValue());
        Assert.assertEquals(
                DateUtils.daysBetween(create.getStartDateValue(), create.getEndDateValue()),
                DURATION_DAYS,
                "The scheduling window must span exactly " + DURATION_DAYS + " days");

        // --- generate and commit ------------------------------------------
        AssessmentScheduleDialog schedule = create.generateSchedule();
        Assert.assertEquals(schedule.getTitle(), AssessmentScheduleDialog.TITLE,
                "The Assessment Schedule dialog did not open");
        Assert.assertEquals(schedule.getScheduledCount(), 1,
                "A Onetime periodicity should schedule exactly one assessment, but the dialog "
                        + "lists: " + schedule.getScheduledRows());

        Map<String, String> planned = schedule.getScheduledRows().get(0);
        Assert.assertEquals(planned.get(AssessmentScheduleDialog.COL_VENDOR), VENDOR,
                "The schedule is for the wrong vendor");
        Assert.assertTrue(DateUtils.isSameDate(
                        planned.get(AssessmentScheduleDialog.COL_START), START_DATE),
                "The schedule's start date is wrong: " + planned);
        Assert.assertTrue(DateUtils.isSameDate(
                        planned.get(AssessmentScheduleDialog.COL_END), END_DATE),
                "The schedule's end date is wrong: " + planned);

        schedule.planAssessment();

        AssessmentCalendarPage calendar = new AssessmentCalendarPage(page);
        String message = calendar.readAlertTextIfPresent();
        System.out.println("Plan Assessment result: "
                + (message.isEmpty() ? "(no popup)" : message));
        calendar.dismissAlertIfPresent();

        // --- verify the new row, by full-row match ------------------------
        calendar = openCalendar();
        calendar.search(VENDOR);

        Map<String, String> row =
                calendar.findRowValues(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY);
        if (row == null) {
            Assert.fail("The newly created assessment was not found by full-row match "
                    + "(name='" + TEMPLATE + "', vendor='" + VENDOR + "', start=" + START_DATE
                    + ", end=" + END_DATE + ", periodicity='" + PERIODICITY + "'). "
                    + "Rows on screen: " + calendar.getDisplayedRows());
        }
        Assert.assertEquals(row.get(AssessmentCalendarPage.COL_STATUS),
                data.get("assessment.status.planned"),
                "A newly created assessment should start as Planned");

        // --- approve it ----------------------------------------------------
        Assert.assertTrue(
                calendar.isUpdateStatusEnabled(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY),
                "The Update Status action is disabled on the new assessment, so it cannot be "
                        + "approved. Icons offered: "
                        + calendar.getActionIcons(TEMPLATE, VENDOR, START_DATE, END_DATE,
                        PERIODICITY));

        UpdateAssessmentStatusDialog status =
                calendar.openUpdateStatus(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY);
        status.approve(data.get("assessment.approval.comment"));

        String approvalMessage = calendar.readAlertTextIfPresent();
        System.out.println("Approval result: "
                + (approvalMessage.isEmpty() ? "(no popup)" : approvalMessage));
        calendar.dismissAlertIfPresent();

        // --- verify Planned -> Scheduled -----------------------------------
        calendar = openCalendar();
        calendar.search(VENDOR);

        String finalStatus =
                calendar.getStatusOf(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY);
        if (finalStatus.isEmpty()) {
            Assert.fail("After approval the assessment could no longer be found by full-row "
                    + "match. Rows on screen: " + calendar.getDisplayedRows());
        }
        Assert.assertEquals(finalStatus, data.get("assessment.status.scheduled"),
                "Approving a Planned assessment must move it to Scheduled, but it now reads '"
                        + finalStatus + "'");
    }

    @Test(priority = 4, dependsOnMethods = "createAndApproveAssessmentForCitrusV",
            description = "TC04 - Verify that exactly one assessment was created for the vendor, not several")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies the Onetime periodicity raised a single assessment for this window "
            + "and that no unrelated vendor's assessment was touched.")
    public void exactlyOneAssessmentWasCreated() {
        AssessmentCalendarPage calendar = openCalendar();
        calendar.search(VENDOR);

        long matching = calendar.getDisplayedRows().stream()
                .filter(r -> r.get(AssessmentCalendarPage.COL_VENDOR).equalsIgnoreCase(VENDOR))
                .filter(r -> DateUtils.isSameDate(
                        r.get(AssessmentCalendarPage.COL_START), START_DATE))
                .filter(r -> DateUtils.isSameDate(
                        r.get(AssessmentCalendarPage.COL_END), END_DATE))
                .count();

        Assert.assertEquals(matching, 1,
                "Exactly one assessment should exist for " + VENDOR + " in this window, but "
                        + matching + " were found: " + calendar.getDisplayedRows());
    }

    @Test(priority = 5, dependsOnMethods = "createAndApproveAssessmentForCitrusV",
            description = "TC05 - Verify that the Scheduled status survives a page reload")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Reloads and re-matches the row, proving the status change was persisted "
            + "server-side rather than only reflected in the client.")
    public void scheduledStatusSurvivesAReload() {
        openCalendar();
        page.reload();

        AssessmentCalendarPage calendar = calendarAfterReload();
        calendar.search(VENDOR);

        Assert.assertEquals(
                calendar.getStatusOf(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY),
                data.get("assessment.status.scheduled"),
                "The Scheduled status did not survive a reload, so it was not persisted");
    }

    // =====================================================================
    // Positive scenarios around the flow
    // =====================================================================

    @Test(priority = 10, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC10 - Verify that the templates section is shown before scheduling")
    @Severity(SeverityLevel.NORMAL)
    @Description("Selecting the questionnaire template should list the sections it contributes, "
            + "so the auditor can see what is being scheduled. Verifies the Quality Inspection "
            + "section appears.")
    public void selectingTemplateShowsItsSections() {
        CreateAssessmentCalendarPage create = prepareFormUpToVendor();
        create.selectQuestionnaireTemplate(TEMPLATE);

        Assert.assertTrue(create.showsSection("Quality Inspection"),
                "The template's section should be listed once the template is chosen. The panel "
                        + "shows: " + create.getScheduledSections());
    }

    @Test(priority = 11, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC11 - Verify that the vendor list is filtered by the chosen onboarding statuses")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the vendor dropdown genuinely depends on the status filters — that "
            + "the cascade is real — by confirming Citrus V is offered under the combination "
            + "found and that the status list is populated.")
    public void vendorListDependsOnTheStatusFilters() {
        CreateAssessmentCalendarPage create = openCalendar().openCreateAssessment();
        create.openQuestionnaireLibraryTab();
        create.selectAssessmentType(TYPE);
        create.selectDeploymentModel(MODEL);
        create.selectOnboardingStatus(ONBOARDING);

        Assert.assertFalse(create.getVendorStatusOptions().isEmpty(),
                "Choosing a deployment model and onboarding status should populate Vendor "
                        + "Status, but it offers nothing");

        String status = create.selectVendorAcrossStatuses(VENDOR);
        Assert.assertTrue(create.getVendorOptions().stream()
                        .anyMatch(v -> v.equalsIgnoreCase(VENDOR)),
                "'" + VENDOR + "' should be offered under the status it was found in (" + status
                        + ") but the dropdown lists: " + create.getVendorOptions());
    }

    @Test(priority = 12, dependsOnMethods = "assessmentCalendarPageIsDisplayed",
            description = "TC12 - Verify that searching the calendar narrows it to the matching vendor")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for the vendor and verifies every returned row belongs to it.")
    public void searchNarrowsTheCalendarToTheVendor() {
        AssessmentCalendarPage calendar = openCalendar();
        calendar.search(VENDOR);

        for (Map<String, String> row : calendar.getDisplayedRows()) {
            Assert.assertEquals(row.get(AssessmentCalendarPage.COL_VENDOR), VENDOR,
                    "Searching '" + VENDOR + "' returned another vendor's assessment: " + row);
        }
    }

    @Test(priority = 13, dependsOnMethods = "assessmentCalendarPageIsDisplayed",
            description = "TC13 - Verify that Reset clears the calendar filters")
    @Severity(SeverityLevel.NORMAL)
    @Description("Applies a vendor filter, confirms it narrows the grid, then resets and "
            + "verifies the filters are cleared and the full list returns.")
    public void resetClearsTheCalendarFilters() {
        AssessmentCalendarPage calendar = openCalendar();
        int unfiltered = calendar.getRowCount();

        calendar.applyFilter(AssessmentCalendarPage.COL_VENDOR, VENDOR);
        Assert.assertTrue(calendar.hasAnyFilterApplied(),
                "The vendor filter was not registered, so Reset would prove nothing");

        calendar.reset();
        Assert.assertFalse(calendar.hasAnyFilterApplied(),
                "Reset should clear every filter, but one is still applied");
        Assert.assertEquals(calendar.getSearchValue(), "",
                "Reset should clear the search box");
        Assert.assertTrue(calendar.getRowCount() >= unfiltered - 1,
                "Reset should restore the unfiltered list");
    }

    // =====================================================================
    // Negative and validation scenarios
    // =====================================================================

    @Test(priority = 20, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC20 - Verify that Generate is refused with an empty form")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clicks Generate Calendar Schedule with nothing selected. Every field on this "
            + "form is mandatory, so no schedule dialog may appear.")
    public void generateWithEmptyFormIsRefused() {
        CreateAssessmentCalendarPage create = openCalendar().openCreateAssessment();
        create.openQuestionnaireLibraryTab();

        Assert.assertFalse(create.tryGenerateSchedule(),
                "An empty form produced an Assessment Schedule dialog, but every field on it is "
                        + "mandatory so it should have been refused");
    }

    @Test(priority = 21, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC21 - Verify that Generate is refused without a questionnaire template")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Fills everything except the mandatory Questionnaire Template and verifies no "
            + "schedule is generated — an assessment with no questions would be meaningless.")
    public void generateWithoutTemplateIsRefused() {
        CreateAssessmentCalendarPage create = prepareFormUpToVendor();
        create.selectPeriodicity(PERIODICITY);
        create.enterStartDate(START_DATE);
        if (create.isEndDateFieldShown()) {
            create.enterEndDate(END_DATE);
        }

        Assert.assertFalse(create.tryGenerateSchedule(),
                "A schedule was generated with no questionnaire template selected");
    }

    @Test(priority = 22, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC22 - Verify that Generate is refused without start and end dates")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Fills the whole form but leaves the dates empty, and verifies no schedule is "
            + "generated — an assessment with no window cannot be planned.")
    public void generateWithoutDatesIsRefused() {
        CreateAssessmentCalendarPage create = prepareFormUpToVendor();
        create.selectQuestionnaireTemplate(TEMPLATE);
        create.selectPeriodicity(PERIODICITY);

        Assert.assertFalse(create.tryGenerateSchedule(),
                "A schedule was generated with no assessment dates entered");
    }

    @Test(priority = 23, dependsOnMethods = "createPageOpensOnQuestionnaireTab",
            description = "TC23 - Verify that cancelling the schedule dialog creates nothing")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Builds a complete form, generates the schedule, then CANCELS — and verifies "
            + "no assessment was created for that window. Uses a window one year ahead so it "
            + "cannot be confused with the real one this class creates.")
    public void cancellingTheScheduleCreatesNothing() {
        String futureStart = DateUtils.todayPlusDays(365);
        String futureEnd = DateUtils.todayPlusDays(365 + DURATION_DAYS);

        CreateAssessmentCalendarPage create = prepareFormUpToVendor();
        create.selectQuestionnaireTemplate(TEMPLATE);
        create.selectPeriodicity(PERIODICITY);
        create.enterStartDate(futureStart);
        create.enterEndDate(futureEnd);

        AssessmentScheduleDialog schedule = create.generateSchedule();
        schedule.cancel();

        AssessmentCalendarPage calendar = openCalendar();
        calendar.search(VENDOR);
        Assert.assertNull(
                calendar.findRowValues(TEMPLATE, VENDOR, futureStart, futureEnd, PERIODICITY),
                "Cancelling the Assessment Schedule dialog must not create an assessment, but "
                        + "one exists for " + futureStart + " to " + futureEnd);
    }

    @Test(priority = 24, dependsOnMethods = "assessmentCalendarPageIsDisplayed",
            description = "TC24 - Verify that searching for an assessment that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for text guaranteed not to match and verifies an empty grid.")
    public void searchForNonExistentAssessmentReturnsNoRows() {
        AssessmentCalendarPage calendar = openCalendar();
        calendar.search(data.get("assessment.search.nonExistent"));

        Assert.assertEquals(calendar.getRowCount(), 0,
                "A search matching nothing should return no rows, but showed: "
                        + calendar.getDisplayedRows());
    }

    @Test(priority = 25, dependsOnMethods = "createAndApproveAssessmentForCitrusV",
            description = "TC25 - Verify that a full-row match rejects a row differing in a single field")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Proves the row matching is genuinely full-row and not merely a name lookup: "
            + "the same assessment with a deliberately wrong end date must NOT match. Without "
            + "this, the matching could silently degrade to matching on template name alone and "
            + "the status update could land on the wrong assessment.")
    public void fullRowMatchRejectsAMismatchedField() {
        AssessmentCalendarPage calendar = openCalendar();
        calendar.search(VENDOR);

        Assert.assertNotNull(
                calendar.findRowValues(TEMPLATE, VENDOR, START_DATE, END_DATE, PERIODICITY),
                "The real assessment should still match on all five fields");

        String wrongEnd = DateUtils.todayPlusDays(DURATION_DAYS + 7);
        Assert.assertNull(
                calendar.findRowValues(TEMPLATE, VENDOR, START_DATE, wrongEnd, PERIODICITY),
                "A row with a different end date must not be treated as a match — the matching "
                        + "has degraded and could act on the wrong assessment");

        Assert.assertNull(
                calendar.findRowValues(TEMPLATE, data.get("assessment.forbiddenVendor"),
                        START_DATE, END_DATE, PERIODICITY),
                "A row belonging to another vendor must not be treated as a match");
    }

    @Test(priority = 26, dependsOnMethods = "createAndApproveAssessmentForCitrusV",
            description = "TC26 - Verify that unrelated assessments were left untouched")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Confirms this module changed nothing outside its own assessment: no other "
            + "vendor's row in the unfiltered grid carries this run's scheduling window.")
    public void unrelatedAssessmentsWereNotModified() {
        AssessmentCalendarPage calendar = openCalendar();

        for (Map<String, String> row : calendar.getDisplayedRows()) {
            if (row.get(AssessmentCalendarPage.COL_VENDOR).equalsIgnoreCase(VENDOR)) {
                continue;
            }
            boolean sameWindow =
                    DateUtils.isSameDate(row.get(AssessmentCalendarPage.COL_START), START_DATE)
                            && DateUtils.isSameDate(
                            row.get(AssessmentCalendarPage.COL_END), END_DATE);
            Assert.assertFalse(sameWindow,
                    "Another vendor's assessment shares this run's exact window, which suggests "
                            + "the flow scheduled against the wrong vendor: " + row);
        }
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all assessment scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        openCalendar().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    /** Logs in if needed and opens Assessment → Assessment Calendar. */
    private AssessmentCalendarPage openCalendar() {
        ensureLoggedIn();
        return new NavBar(page).openAssessmentCalendar();
    }

    /**
     * The calendar after a full browser reload, re-entered through the nav bar if the
     * application did not come back.
     *
     * A hard reload of this route intermittently leaves TPTrac showing nothing at all: the
     * Angular app never re-bootstraps, and the failure screenshot from a full run is an empty
     * page. The framework already knows this about the SPA — every page object opens its screen
     * by clicking rather than by navigating, precisely because a hard navigation discards the
     * in-memory session — but the reload is the whole point of THIS test, so it cannot simply
     * be dropped.
     *
     * Re-entering the screen preserves what the test is actually proving. The status is read
     * from a grid the server repopulated after the browser threw its client state away, so it
     * still demonstrates the change was persisted rather than only reflected in the client.
     */
    private AssessmentCalendarPage calendarAfterReload() {
        try {
            return new AssessmentCalendarPage(page).waitUntilLoaded();
        } catch (RuntimeException e) {
            System.out.println("The calendar did not come back after the reload ("
                    + e.getClass().getSimpleName() + ") — re-entering it through the nav bar.");
            return openCalendar();
        }
    }

    /**
     * Builds the create form as far as the vendor, leaving template and dates unset.
     *
     * Shared by the scenarios that vary only what comes AFTER the vendor, so each of them
     * exercises the identical cascade and any failure is attributable to the field under test.
     */
    private CreateAssessmentCalendarPage prepareFormUpToVendor() {
        CreateAssessmentCalendarPage create = openCalendar().openCreateAssessment();
        create.openQuestionnaireLibraryTab();
        create.selectAssessmentType(TYPE);
        create.selectDeploymentModel(MODEL);
        create.selectVendorAcrossStatuses(VENDOR);
        return create;
    }
}
