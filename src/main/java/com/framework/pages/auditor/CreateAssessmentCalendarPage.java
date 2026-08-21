package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AssessmentScheduleDialog;
import com.framework.pages.auditor.components.MultiSelectDropdown;
import com.framework.pages.auditor.components.SessionExpiredDialog;
import com.framework.utils.Interactions;
import com.framework.utils.SessionExpiredException;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.ArrayList;
import java.util.List;

/**
 * TPTrac Auditor "Create Assessment Calendar", served at /CreateAssessmentCalender.
 *
 * NOTE THE ROUTE SPELLING: the application spells it "Calender", not "Calendar". Waiting on the
 * correctly spelled URL simply times out.
 *
 * TWO FORMS LIVE IN THE DOM AT ONCE. The Framework Library and Questionnaire Library tabs each
 * render a full set of controls sharing the SAME name attributes — assessmentType,
 * vendorCategory, vendorStatus, member. An unscoped [name='assessmentType'] is therefore
 * ambiguous and can drive the wrong tab's form. Everything here is scoped to {@code
 * #pills-profile}, the Questionnaire Library pane, and the tab is activated through the
 * Bootstrap pill that targets that pane rather than by its visible text (which also matches a
 * hidden table cell elsewhere on the page).
 *
 * THE FORM IS A CASCADE. Deployment model feeds Vendor Status, which feeds Vendor; and the
 * end-date field does not exist until a periodicity is chosen. Selecting out of order silently
 * leaves later dropdowns empty.
 */
public class CreateAssessmentCalendarPage extends BasePage {

    private static final String PATH = "/CreateAssessmentCalender";
    public static final String HEADING = "Assessment Calendar";

    public static final String ONBOARDING_PRE = "Pre-Onboarding";
    public static final String ONBOARDING_ONBOARDED = "Onboarded";

    public static final String PERIODICITY_ONETIME = "Onetime";
    public static final String PERIODICITY_MONTHLY = "Monthly";
    public static final String PERIODICITY_QUARTERLY = "Quarterly";
    public static final String PERIODICITY_HALF_YEARLY = "Half-Yearly";
    public static final String PERIODICITY_YEARLY = "Yearly";

    private final SessionExpiredDialog sessionDialog;

    private final Locator questionnaireTab;
    private final Locator pane;
    private final Locator assessmentType;
    private final Locator deploymentModel;
    private final Locator vendorStatus;
    private final Locator vendor;
    private final Locator questionnaireTemplate;
    private final Locator onboardingRadios;
    private final Locator startDate;
    private final Locator endDate;
    private final Locator numberOfAssessments;
    private final Locator periodicityList;
    private final Locator generateButton;
    private final Locator viewCalendarButton;
    private final Locator schedulePanel;

    public CreateAssessmentCalendarPage(Page page) {
        super(page);
        this.sessionDialog = new SessionExpiredDialog(page);

        this.questionnaireTab = page.locator(
                "a[href='#pills-profile'], [data-bs-target='#pills-profile']").first();
        this.pane = page.locator("#pills-profile");

        this.assessmentType = pane.locator("ng-multiselect-dropdown[name='assessmentType']");
        this.deploymentModel = pane.locator("ng-multiselect-dropdown[name='vendorCategory']");
        this.vendorStatus = pane.locator("ng-multiselect-dropdown[name='vendorStatus']");
        this.vendor = pane.locator("ng-multiselect-dropdown[name='member']");
        this.questionnaireTemplate = pane.locator("ng-multiselect-dropdown[name='qtemplate']");
        this.onboardingRadios = pane.locator("input[type=radio][name='onbstatus']");

        // Scoped to the pane like everything else: the two tabs duplicate these IDS as well as
        // the control names, so a page-level #startDate is ambiguous and resolves to the hidden
        // Framework field as readily as the visible one.
        this.startDate = pane.locator("#startDate");
        this.endDate = pane.locator("#endDate");
        this.numberOfAssessments = pane.locator("#numberOfAssessments");
        this.periodicityList = pane.locator(".periodicity, ul, .nav").first();

        // NOT scoped to the pane: Generate Calendar Schedule sits in the RIGHT-HAND panel,
        // outside the tab pane, and is shared by both tabs. There is exactly one on the page.
        this.generateButton = page.locator(".genbtn");
        this.viewCalendarButton = page.getByText("View Assessment Calendar",
                new Page.GetByTextOptions().setExact(false));
        // The right-hand panel as a whole. Its heading row and its data rows are separate
        // elements — the table carrying "Question(s)" holds only the headings — so the panel is
        // read as text rather than parsed as one table.
        this.schedulePanel = page.locator("table")
                .filter(new Locator.FilterOptions().setHasText("Question(s)")).first()
                .locator("../..");
    }

    // ------------------------------------------------------------------
    // Page state
    // ------------------------------------------------------------------

    @Step("Wait for the Create Assessment Calendar page")
    public CreateAssessmentCalendarPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assertSessionAlive();
        questionnaireTab.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public void assertSessionAlive() {
        if (sessionDialog.isShowing()) {
            sessionDialog.dismiss();
            throw new SessionExpiredException(
                    "TPTrac returned 'Invalid session, please re-login.' on Create Assessment "
                            + "Calendar.");
        }
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && !sessionDialog.isShowing();
    }

    public String getCurrentUrl() {
        return page.url();
    }

    /** Opens the Questionnaire Library tab and waits for its fields to become usable. */
    @Step("Open the Questionnaire Library tab")
    public CreateAssessmentCalendarPage openQuestionnaireLibraryTab() {
        Interactions.click(page, questionnaireTab);
        assessmentType.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        waitForLoadingToFinish();
        return this;
    }

    public boolean isQuestionnaireTabActive() {
        return pane.count() > 0 && pane.first().isVisible()
                && assessmentType.count() > 0 && assessmentType.first().isVisible();
    }

    // ------------------------------------------------------------------
    // The form, in cascade order
    // ------------------------------------------------------------------

    @Step("Select Assessment Type: {value}")
    public CreateAssessmentCalendarPage selectAssessmentType(String value) {
        MultiSelectDropdown.select(assessmentType, value, "Assessment Type");
        waitForLoadingToFinish();
        return this;
    }

    @Step("Select Deployment model: {value}")
    public CreateAssessmentCalendarPage selectDeploymentModel(String value) {
        MultiSelectDropdown.select(deploymentModel, value, "Deployment model");
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Chooses an onboarding status by its visible label.
     *
     * The radios carry no value attribute, so they are addressed by position — first is
     * Pre-Onboarding, second is Onboarded, matching the order on screen. Forced because these
     * are custom-styled inputs the browser reports as not visible.
     */
    @Step("Select Onboarding Status: {label}")
    public CreateAssessmentCalendarPage selectOnboardingStatus(String label) {
        int index = ONBOARDING_ONBOARDED.equalsIgnoreCase(label) ? 1 : 0;
        Interactions.awaitReady(page);
        onboardingRadios.nth(index).check(new Locator.CheckOptions().setForce(true));
        waitForLoadingToFinish();
        page.waitForTimeout(500);
        return this;
    }

    public boolean isOnboardingStatusSelected(String label) {
        int index = ONBOARDING_ONBOARDED.equalsIgnoreCase(label) ? 1 : 0;
        return onboardingRadios.count() > index && onboardingRadios.nth(index).isChecked();
    }

    public List<String> getVendorStatusOptions() {
        return MultiSelectDropdown.options(vendorStatus, "Vendor Status");
    }

    @Step("Select Vendor Status: {value}")
    public CreateAssessmentCalendarPage selectVendorStatus(String value) {
        MultiSelectDropdown.select(vendorStatus, value, "Vendor Status");
        waitForLoadingToFinish();
        return this;
    }

    public List<String> getVendorOptions() {
        return MultiSelectDropdown.options(vendor, "Vendor");
    }

    @Step("Select Vendor: {value}")
    public CreateAssessmentCalendarPage selectVendor(String value) {
        MultiSelectDropdown.select(vendor, value, "Vendor");
        waitForLoadingToFinish();
        return this;
    }

    /** The vendor chip currently on the control, e.g. {@code "Citrus V x"}. */
    public String getSelectedVendor() {
        return MultiSelectDropdown.chipText(vendor);
    }

    public String getSelectedAssessmentType() {
        return MultiSelectDropdown.chipText(assessmentType);
    }

    public String getSelectedDeploymentModel() {
        return MultiSelectDropdown.chipText(deploymentModel);
    }

    public String getSelectedVendorStatus() {
        return MultiSelectDropdown.chipText(vendorStatus);
    }

    public String getSelectedTemplate() {
        return MultiSelectDropdown.chipText(questionnaireTemplate);
    }

    public List<String> getTemplateOptions() {
        return MultiSelectDropdown.options(questionnaireTemplate, "Questionnaire Template");
    }

    @Step("Select Questionnaire Template: {value}")
    public CreateAssessmentCalendarPage selectQuestionnaireTemplate(String value) {
        MultiSelectDropdown.select(questionnaireTemplate, value, "Questionnaire Template");
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Finds a vendor by trying every Onboarding Status and Vendor Status combination.
     *
     * NECESSARY, not defensive. A vendor's status moves as work happens to it: a new vendor with
     * no assessment is Pre-Onboarding/Unassessed; once an assessment exists it becomes
     * Being Assessed; once onboarding completes it becomes Onboarded/Active. Cleanup removes the
     * assessment row but does not necessarily wind the vendor's status back, so the combination
     * that reveals a given vendor differs from run to run. Assuming one fixed combination is the
     * single most likely way this flow breaks.
     *
     * Leaves the matching combination selected and the vendor chosen.
     *
     * @return the vendor status under which the vendor was found
     * @throws IllegalStateException naming every combination tried, and what each offered
     */
    @Step("Find and select the vendor {vendorName} across status combinations")
    public String selectVendorAcrossStatuses(String vendorName) {
        List<String> tried = new ArrayList<>();

        for (String onboarding : new String[]{ONBOARDING_PRE, ONBOARDING_ONBOARDED}) {
            selectOnboardingStatus(onboarding);

            List<String> statuses = getVendorStatusOptions();
            for (String status : statuses) {
                try {
                    selectVendorStatus(status);
                    List<String> vendors = getVendorOptions();
                    tried.add(onboarding + " / " + status + " -> " + vendors);

                    if (vendors.stream().anyMatch(v -> v.equalsIgnoreCase(vendorName))) {
                        selectVendor(vendorName);
                        return status;
                    }
                    // Untick before trying the next status, or the filters accumulate.
                    selectVendorStatus(status);
                } catch (RuntimeException e) {
                    tried.add(onboarding + " / " + status + " -> failed: " + e.getMessage());
                }
            }
        }
        throw new IllegalStateException(
                "The vendor '" + vendorName + "' was not offered under ANY combination of "
                        + "Onboarding Status and Vendor Status, so the assessment cannot be "
                        + "created for it. Combinations tried: " + tried);
    }

    // ------------------------------------------------------------------
    // Periodicity and dates
    // ------------------------------------------------------------------

    /**
     * Chooses a periodicity from the list on the left of the date panel.
     *
     * Selecting one is what causes the end-date field to be inserted, so this must happen
     * BEFORE any attempt to type dates.
     */
    @Step("Select periodicity: {value}")
    public CreateAssessmentCalendarPage selectPeriodicity(String value) {
        // Scoped to the pane: the Framework tab renders the same periodicity list, and the
        // calendar grid elsewhere shows "Onetime" as a cell value too.
        Interactions.click(page, pane.getByText(value,
                new Locator.GetByTextOptions().setExact(true)).last());
        waitForLoadingToFinish();
        // Poll for the field Angular inserts, rather than a fixed sleep.
        for (int i = 0; i < 20 && endDate.count() == 0; i++) {
            page.waitForTimeout(250);
        }
        return this;
    }

    public boolean isEndDateFieldShown() {
        return endDate.count() > 0 && endDate.first().isVisible();
    }

    public boolean isNumberOfAssessmentsShown() {
        return numberOfAssessments.count() > 0 && numberOfAssessments.first().isVisible();
    }

    @Step("Enter the assessment start date: {date}")
    public CreateAssessmentCalendarPage enterStartDate(String date) {
        Interactions.fill(page, startDate, date);
        dismissDatePicker();
        waitForLoadingToFinish();
        return this;
    }

    @Step("Enter the assessment end date: {date}")
    public CreateAssessmentCalendarPage enterEndDate(String date) {
        Interactions.fill(page, endDate, date);
        dismissDatePicker();
        waitForLoadingToFinish();
        return this;
    }

    /**
     * Closes the bsDatePicker overlay.
     *
     * Both date fields are bsDatePicker inputs that open a calendar on focus, and that calendar
     * is rendered ON TOP of the field below it. Without dismissing it, the click on the end-date
     * field is intercepted by a {@code <td role="gridcell">} of the start date's calendar and
     * simply times out — the failure reads as an unclickable field when the field is fine.
     *
     * Escape rather than a click elsewhere, because clicking a neutral area risks landing on
     * another control.
     */
    private void dismissDatePicker() {
        page.keyboard().press("Escape");
        Locator overlay = page.locator("bs-datepicker-container");
        for (int i = 0; i < 20; i++) {
            if (overlay.count() == 0 || !overlay.first().isVisible()) {
                return;
            }
            page.waitForTimeout(250);
        }
    }

    public String getStartDateValue() {
        return startDate.count() == 0 ? "" : startDate.first().inputValue();
    }

    public String getEndDateValue() {
        return endDate.count() == 0 ? "" : endDate.first().inputValue();
    }

    // ------------------------------------------------------------------
    // The template's contents, shown on the right
    // ------------------------------------------------------------------

    /**
     * The lines the right-hand panel is showing, with its column headings dropped.
     *
     * Read as text because the panel's headings and its rows are separate elements: the table
     * carrying "Section | Question(s)" holds ONLY those headings, and the sections themselves
     * render beneath it in an accordion. Parsing that one table returned just the heading row.
     */
    public List<String> getScheduledSections() {
        if (schedulePanel.count() == 0) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        for (String line : schedulePanel.first().innerText().split("\\R")) {
            String text = line.replace(' ', ' ').replaceAll("\\s+", " ").trim();
            if (!text.isEmpty()
                    && !text.equalsIgnoreCase("Section")
                    && !text.equalsIgnoreCase("Question(s)")
                    && !text.equalsIgnoreCase("Section Question(s)")) {
                lines.add(text);
            }
        }
        return lines;
    }

    public boolean showsSection(String sectionName) {
        if (schedulePanel.count() == 0) {
            return false;
        }
        return schedulePanel.first().innerText().toLowerCase()
                .contains(sectionName.toLowerCase());
    }

    // ------------------------------------------------------------------
    // Generate / navigate away
    // ------------------------------------------------------------------

    public boolean isGenerateOffered() {
        return generateButton.count() > 0 && generateButton.first().isVisible();
    }

    /**
     * Clicks Generate Calendar Schedule and returns the dialog it opens.
     *
     * @throws IllegalStateException when no dialog appears — which is how the application
     *                               refuses an incomplete form, so the caller can assert on it
     */
    @Step("Click Generate Calendar Schedule")
    public AssessmentScheduleDialog generateSchedule() {
        Interactions.click(page, generateButton.first());
        waitForLoadingToFinish();
        return new AssessmentScheduleDialog(page).waitUntilVisible();
    }

    /** Clicks Generate and reports whether the schedule dialog opened. Never throws. */
    @Step("Try to generate the calendar schedule")
    public boolean tryGenerateSchedule() {
        Interactions.clickIfActionable(page, generateButton.first(), 8000);
        waitForLoadingToFinish();
        AssessmentScheduleDialog dialog = new AssessmentScheduleDialog(page);
        for (int i = 0; i < 16; i++) {
            if (dialog.isVisible()) {
                return true;
            }
            page.waitForTimeout(250);
        }
        return false;
    }

    @Step("Go back to the Assessment Calendar list")
    public AssessmentCalendarPage openAssessmentCalendar() {
        Interactions.click(page, viewCalendarButton.last());
        return new AssessmentCalendarPage(page).waitUntilLoaded();
    }
}
