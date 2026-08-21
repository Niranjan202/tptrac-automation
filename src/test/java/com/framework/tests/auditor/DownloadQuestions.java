package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.DownloadQuestionsPage;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.components.NavBar;
import com.framework.utils.ExcelReader;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Auditor → Questionnaire → Download Questions.
 *
 * RUNS AFTER QuestionnaireTemplateManagement, because the filtered scenarios verify that OUR
 * five Quality Inspection questions and the template they were published to appear in the
 * export. TC01 checks that precondition and fails with a clear message rather than exporting
 * whatever happens to be there.
 *
 * WHAT "VERIFY THE EXCEL AGAINST THE APPLICATION" MEANS HERE, precisely:
 *   - the export's row count equals the count the screen itself declares ("Questions (332)"),
 *     which is the application's own total across all 42 pages — not the 8 rows on screen;
 *   - every row visible on the current page is present in the workbook with the SAME Section,
 *     Question, Deployment model and Linked Template.
 * A full row-by-row comparison of all 332 would mean paging through the grid 42 times for no
 * extra signal, so the unfiltered case checks the total plus the visible page, and the FILTERED
 * cases — which fit on one page — are compared in full, both directions.
 *
 * THIS MODULE CREATES NO APPLICATION DATA. It only reads and exports, so it has no entries in
 * the cleanup plan. The one artefact it leaves is the workbook, and TC01 clears the downloads
 * folder so no assertion can pass against a file from an earlier run.
 */
@Story("Auditor - Questionnaire - Download Questions")
public class DownloadQuestions extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/download.properties");
    private static final PropertyDataReader questionData =
            PropertyDataReader.of("test-data/questions.properties");
    private static final PropertyDataReader templateData =
            PropertyDataReader.of("test-data/templates.properties");

    private static final String SECTION = questionData.get("question.section");
    private static final int EXPECTED_QUESTIONS = questionData.getInt("question.expectedCount");
    private static final String TEMPLATE = templateData.get("template.name");
    private static final String DEPLOYMENT_MODEL = data.get("download.filter.deploymentModel");
    private static final String SHEET = data.get("download.excel.sheetName");

    private static final List<String> QUESTIONS = loadQuestions();

    private static List<String> loadQuestions() {
        List<String> questions = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            questions.add(questionData.get("question." + i));
        }
        return questions;
    }

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the Download Questions screen loads with its filters, search, Reset, Export and grid columns")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Opens Questionnaire → Download Questions and verifies the screen: the six "
            + "filters, the Search box, Reset, Export to Excel, the four grid columns and a "
            + "non-zero question count. Also clears the downloads folder so no later assertion "
            + "can pass against a workbook left by an earlier run.")
    public void downloadQuestionsScreenLoads() {
        int cleared = DownloadQuestionsPage.clearDownloads();
        System.out.println("Cleared " + cleared + " previously exported file(s)");

        DownloadQuestionsPage download = openDownloadQuestions();

        Assert.assertTrue(download.isLoaded(),
                "The Download Questions screen did not load. URL: " + download.getCurrentUrl());
        Assert.assertTrue(download.getCurrentUrl().contains(data.get("download.page.path")),
                "Unexpected route: " + download.getCurrentUrl());

        Assert.assertEquals(download.getFilterNames(), splitCsv(data.get("download.filters")),
                "The filter bar does not offer the documented filters");
        Assert.assertTrue(download.isExportOffered(), "The Export to Excel control is missing");
        Assert.assertTrue(download.isResetOffered(), "The Reset button is missing");

        int declared = download.getDeclaredQuestionCount();
        Assert.assertTrue(declared > 0,
                "The screen should declare how many questions it holds, but read: " + declared);
        Assert.assertTrue(download.getRowCount() > 0, "The grid rendered no rows");
        System.out.println("Screen declares " + declared + " questions");
    }

    @Test(priority = 2, dependsOnMethods = "downloadQuestionsScreenLoads",
            description = "TC02 - Verify that the five Quality Inspection questions are present before any export is checked")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Filters by the Quality Inspection section and verifies the five questions "
            + "created by QuestionLibrary are there, so the filtered export scenarios below are "
            + "checking known data rather than whatever the environment happens to contain.")
    public void ourQuestionsArePresent() {
        DownloadQuestionsPage download = openDownloadQuestions();
        download.applyFilter(DownloadQuestionsPage.FILTER_SECTION, SECTION);

        Assert.assertEquals(download.getDeclaredQuestionCount(), EXPECTED_QUESTIONS,
                "Filtering by '" + SECTION + "' should show " + EXPECTED_QUESTIONS
                        + " questions. QuestionLibrary must run first and succeed.");

        for (int i = 0; i < QUESTIONS.size(); i++) {
            Assert.assertTrue(download.hasQuestion(QUESTIONS.get(i)),
                    "Question " + (i + 1) + " is missing from the Download Questions screen: "
                            + QUESTIONS.get(i));
        }
    }

    @Test(priority = 3, dependsOnMethods = "downloadQuestionsScreenLoads",
            description = "TC03 - Verify that an unfiltered Export to Excel matches the question count and rows shown on screen")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Exports without touching a filter, then verifies the workbook against the "
            + "application: correct sheet, correct columns, a row count equal to the count the "
            + "screen declares, and every row on the visible page present in the file.")
    public void exportWithoutFiltersMatchesTheApplication() {
        DownloadQuestionsPage download = openDownloadQuestions();

        Assert.assertFalse(download.hasAnyFilterApplied(),
                "This case must export an unfiltered grid, but these filters are applied: "
                        + download.getAppliedFilterNames());

        int declared = download.getDeclaredQuestionCount();
        List<Map<String, String>> onScreen = download.getDisplayedRows();

        Path file = download.exportToExcel();
        assertFileLooksLikeAnExport(file);

        ExcelReader excel = ExcelReader.read(file);
        Assert.assertEquals(excel.getSheetName(), SHEET, "Unexpected sheet name in the export");
        Assert.assertEquals(excel.getHeaders(), splitCsv(data.get("download.excel.columns")),
                "The export's columns changed");

        Assert.assertEquals(excel.getRowCount(), declared,
                "The export should hold the same number of questions the screen declares ("
                        + declared + ") but holds " + excel.getRowCount());

        assertRowsAreInTheExport(onScreen, excel, "the unfiltered export");
        System.out.println("Unfiltered export verified: " + excel.getRowCount() + " rows");
    }

    /**
     * One case per filter, so a failure names the filter that broke.
     *
     * @return { filter name, value to select }
     */
    @DataProvider(name = "filters")
    public Object[][] filters() {
        return new Object[][]{
                {DownloadQuestionsPage.FILTER_SECTION, SECTION},
                {DownloadQuestionsPage.FILTER_TEMPLATE_NAME, TEMPLATE},
                {DownloadQuestionsPage.FILTER_DEPLOYMENT_MODEL, DEPLOYMENT_MODEL},
        };
    }

    @Test(priority = 4, dataProvider = "filters", dependsOnMethods = "ourQuestionsArePresent",
            description = "TC04 - Verify that a filtered export matches the filtered screen exactly in both directions")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Applies one filter, exports, and compares the workbook with the screen in "
            + "BOTH directions: every displayed row is in the file and every file row is on the "
            + "screen. A filter that leaked extra rows into the export would fail the second "
            + "check, which the count alone would not catch.")
    public void filteredExportMatchesTheScreen(String filterName, String value) {
        DownloadQuestionsPage download = openDownloadQuestions();
        download.applyFilter(filterName, value);

        int declared = download.getDeclaredQuestionCount();
        Assert.assertTrue(declared > 0,
                "Filtering " + filterName + " by '" + value + "' returned nothing, so there is "
                        + "no export to verify");

        List<Map<String, String>> onScreen = download.getDisplayedRows();
        Assert.assertEquals(onScreen.size(), declared,
                "This comparison assumes the filtered results fit on one page. The screen "
                        + "declares " + declared + " rows but shows " + onScreen.size()
                        + ", so the two-way check below would be misleading.");

        Path file = download.exportToExcel();
        ExcelReader excel = ExcelReader.read(file);

        Assert.assertEquals(excel.getRowCount(), declared,
                "The export of the " + filterName + " filter should hold " + declared
                        + " rows but holds " + excel.getRowCount());

        assertRowsAreInTheExport(onScreen, excel, "the " + filterName + " export");

        // ...and the other direction: nothing in the file that is not on the screen.
        List<String> displayed = onScreen.stream()
                .map(r -> ExcelReader.normalise(r.get(DownloadQuestionsPage.COL_QUESTION)))
                .toList();
        for (Map<String, String> row : excel.getRows()) {
            String question = ExcelReader.valueOf(row, DownloadQuestionsPage.COL_QUESTION);
            Assert.assertTrue(displayed.contains(ExcelReader.normalise(question)),
                    "The " + filterName + " export contains a question the filtered screen does "
                            + "not show, so the export ignored the filter: " + question);
        }
        System.out.println(filterName + " export verified: " + excel.getRowCount() + " rows");
    }

    @Test(priority = 5, dependsOnMethods = "ourQuestionsArePresent",
            description = "TC05 - Verify that a filtered export carries the five questions with their correct section and template")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Filters by the Quality Inspection section and verifies the exported cells "
            + "themselves: each of the five questions is present, filed under the right section, "
            + "and linked to the template created by the previous module.")
    public void filteredExportCarriesOurDataCorrectly() {
        DownloadQuestionsPage download = openDownloadQuestions();
        download.applyFilter(DownloadQuestionsPage.FILTER_SECTION, SECTION);

        Path file = download.exportToExcel();
        ExcelReader excel = ExcelReader.read(file);

        Assert.assertEquals(excel.getRowCount(), EXPECTED_QUESTIONS,
                "The section export should hold exactly the " + EXPECTED_QUESTIONS
                        + " questions of '" + SECTION + "'");

        for (int i = 0; i < QUESTIONS.size(); i++) {
            String question = QUESTIONS.get(i);
            List<Map<String, String>> matches =
                    excel.rowsWhere(DownloadQuestionsPage.COL_QUESTION, question);

            Assert.assertEquals(matches.size(), 1,
                    "Question " + (i + 1) + " should appear exactly once in the export but "
                            + "appears " + matches.size() + " time(s): " + question);

            Map<String, String> row = matches.get(0);
            Assert.assertEquals(ExcelReader.valueOf(row, DownloadQuestionsPage.COL_SECTION),
                    SECTION, "Question " + (i + 1) + " is exported under the wrong section");
            Assert.assertTrue(
                    ExcelReader.valueOf(row, DownloadQuestionsPage.COL_LINKED_TEMPLATE)
                            .contains(TEMPLATE),
                    "Question " + (i + 1) + " should be exported as linked to '" + TEMPLATE
                            + "' but its Linked Template reads: "
                            + ExcelReader.valueOf(row, DownloadQuestionsPage.COL_LINKED_TEMPLATE));
        }
    }

    @Test(priority = 6, dependsOnMethods = "ourQuestionsArePresent",
            description = "TC06 - Verify that Reset clears every filter and search term and restores the full question list")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Applies two filters and a search term, confirms the results narrowed, then "
            + "clicks Reset and verifies all filters are cleared, the search box is empty and "
            + "the count returns to the unfiltered total.")
    public void resetClearsEveryFilter() {
        DownloadQuestionsPage download = openDownloadQuestions();
        int unfiltered = download.getDeclaredQuestionCount();

        download.applyFilter(DownloadQuestionsPage.FILTER_SECTION, SECTION);
        download.applyFilter(DownloadQuestionsPage.FILTER_DEPLOYMENT_MODEL, DEPLOYMENT_MODEL);

        int filtered = download.getDeclaredQuestionCount();
        Assert.assertTrue(filtered < unfiltered,
                "The filters did not narrow the results (" + filtered + " of " + unfiltered
                        + "), so Reset would not be proving anything");
        Assert.assertTrue(download.hasAnyFilterApplied(),
                "The filters were not registered before Reset");

        download.reset();

        Assert.assertFalse(download.hasAnyFilterApplied(),
                "Reset should clear every filter, but these are still applied: "
                        + download.getAppliedFilterNames());
        Assert.assertEquals(download.getSearchValue(), "",
                "Reset should clear the search box");
        Assert.assertEquals(download.getDeclaredQuestionCount(), unfiltered,
                "Reset should restore the full list of " + unfiltered + " questions");
    }

    @Test(priority = 7, dependsOnMethods = "ourQuestionsArePresent",
            description = "TC07 - Verify that an export after Reset follows the reset state rather than the previous filter")
    @Severity(SeverityLevel.NORMAL)
    @Description("Filters, resets, then exports — verifying the export follows the RESET state "
            + "rather than the filter that was applied before it.")
    public void exportAfterResetIsUnfiltered() {
        DownloadQuestionsPage download = openDownloadQuestions();

        download.applyFilter(DownloadQuestionsPage.FILTER_SECTION, SECTION);
        download.reset();

        int declared = download.getDeclaredQuestionCount();
        Path file = download.exportToExcel();
        ExcelReader excel = ExcelReader.read(file);

        Assert.assertEquals(excel.getRowCount(), declared,
                "After Reset the export should hold the full " + declared + " questions but "
                        + "holds " + excel.getRowCount() + " — it followed the cleared filter");
    }

    // =====================================================================
    // Search and further scenarios
    // =====================================================================

    @Test(priority = 10, dependsOnMethods = "ourQuestionsArePresent",
            description = "TC10 - Verify that search narrows the grid and the resulting export follows it")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Searches for one of our questions by its exact text and verifies both the "
            + "screen and the resulting export are narrowed to it.")
    public void searchNarrowsTheGridAndTheExport() {
        DownloadQuestionsPage download = openDownloadQuestions();
        String question = QUESTIONS.get(0);

        download.search(question);

        Assert.assertTrue(download.hasQuestion(question),
                "Searching for a question did not return it. Rows shown: "
                        + download.getDisplayedQuestions());

        int declared = download.getDeclaredQuestionCount();
        Path file = download.exportToExcel();
        ExcelReader excel = ExcelReader.read(file);

        Assert.assertEquals(excel.getRowCount(), declared,
                "The export should follow the search and hold " + declared + " row(s)");
        Assert.assertTrue(excel.hasRowWhere(DownloadQuestionsPage.COL_QUESTION, question),
                "The searched question is missing from the export");
    }

    @Test(priority = 11, dependsOnMethods = "downloadQuestionsScreenLoads",
            description = "TC11 - Verify that a search matching nothing yields zero questions and no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for text guaranteed not to exist and verifies the screen reports "
            + "zero questions and renders no rows.")
    public void searchForNonExistentQuestionReturnsNothing() {
        DownloadQuestionsPage download = openDownloadQuestions();
        download.search(data.get("download.search.nonExistent"));

        Assert.assertEquals(download.getDeclaredQuestionCount(), 0,
                "A search matching nothing should report 0 questions");
        Assert.assertEquals(download.getRowCount(), 0,
                "A search matching nothing should render no rows, but showed: "
                        + download.getDisplayedQuestions());
    }

    @Test(priority = 12, dependsOnMethods = "ourQuestionsArePresent",
            description = "TC12 - Verify that combining two filters intersects rather than widens the result")
    @Severity(SeverityLevel.NORMAL)
    @Description("Applies the section filter, records the count, adds the deployment model "
            + "filter and verifies the result is not wider — combined filters must intersect, "
            + "never union.")
    public void combinedFiltersIntersect() {
        DownloadQuestionsPage download = openDownloadQuestions();

        download.applyFilter(DownloadQuestionsPage.FILTER_SECTION, SECTION);
        int afterSection = download.getDeclaredQuestionCount();

        download.applyFilter(DownloadQuestionsPage.FILTER_DEPLOYMENT_MODEL, DEPLOYMENT_MODEL);
        int afterBoth = download.getDeclaredQuestionCount();

        Assert.assertTrue(afterBoth <= afterSection,
                "Adding a second filter widened the results (" + afterSection + " -> "
                        + afterBoth + "), so the filters are being combined as a union");
    }

    @Test(priority = 13, dependsOnMethods = "downloadQuestionsScreenLoads",
            description = "TC13 - Verify that every one of the six filters is populated with values")
    @Severity(SeverityLevel.NORMAL)
    @Description("Opens each of the six filters and verifies it is populated. An empty filter "
            + "is a silent defect: the screen still works, but that filter can never be used. "
            + "The Deployment model is selected FIRST because Vendor cascades from it — the "
            + "same dependency this framework documented in the Vendor module — so Vendor "
            + "cannot even be opened until a model is chosen.")
    public void everyFilterOffersValues() {
        DownloadQuestionsPage download = openDownloadQuestions();
        download.applyFilter(DownloadQuestionsPage.FILTER_DEPLOYMENT_MODEL, DEPLOYMENT_MODEL);

        for (String name : download.getFilterNames()) {
            List<String> options = download.getFilterOptions(name);
            Assert.assertFalse(options.isEmpty(),
                    "The '" + name + "' filter offers no values, so it cannot be used");
        }
    }

    @Test(priority = 14, dependsOnMethods = "downloadQuestionsScreenLoads",
            description = "TC14 - Verify that exporting twice produces two separately named readable files")
    @Severity(SeverityLevel.NORMAL)
    @Description("Exports twice and verifies each download is saved under its own timestamped "
            + "name and both are readable — the export names files by timestamp, so a second "
            + "export must not silently replace the first.")
    public void exportingTwiceProducesTwoFiles() {
        DownloadQuestionsPage download = openDownloadQuestions();

        Path first = download.exportToExcel();
        download.search(QUESTIONS.get(1));
        Path second = download.exportToExcel();

        Assert.assertNotEquals(first.getFileName().toString(), second.getFileName().toString(),
                "The second export reused the first file's name, so one overwrote the other");
        assertFileLooksLikeAnExport(first);
        assertFileLooksLikeAnExport(second);
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all download scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        openDownloadQuestions().navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Reusable helpers
    // =====================================================================

    /**
     * Logs in if needed, opens Download Questions and CLEARS ANY FILTER LEFT BY A PREVIOUS TEST.
     *
     * Always through the menu: the screen does not initialise from a direct route load.
     *
     * The reset is not optional. This application REMEMBERS the filter selections across
     * navigation — leaving the screen and returning through the menu brings them back — and the
     * browser is shared by every method in the class. Without this, each test inherits the last
     * one's filters: the unfiltered export runs filtered, re-selecting an already-selected value
     * toggles it OFF instead of on, and the Reset test starts with nothing left to narrow.
     *
     * Placed here rather than in each test so "a known starting state" means the same thing for
     * all of them.
     */
    private DownloadQuestionsPage openDownloadQuestions() {
        ensureLoggedIn();
        DownloadQuestionsPage download = new NavBar(page).openDownloadQuestions();
        if (download.hasAnyFilterApplied() || !download.getSearchValue().isEmpty()) {
            download.reset();
        }
        return download;
    }

    /** Asserts a download actually produced a readable, non-empty .xlsx. */
    private void assertFileLooksLikeAnExport(Path file) {
        Assert.assertTrue(Files.exists(file), "The export produced no file at: " + file);
        Assert.assertTrue(file.getFileName().toString()
                        .toLowerCase().endsWith(data.get("download.excel.extension")),
                "The export is not an .xlsx file: " + file.getFileName());
        try {
            Assert.assertTrue(Files.size(file) > 0,
                    "The export produced an empty file: " + file.getFileName());
        } catch (java.io.IOException e) {
            Assert.fail("Could not read the exported file: " + file, e);
        }
    }

    /**
     * Asserts every row shown on screen appears in the workbook with the same values.
     *
     * Compares the four columns the grid shows; the export's three extra columns have no
     * on-screen counterpart to check against.
     */
    private void assertRowsAreInTheExport(List<Map<String, String>> onScreen,
                                          ExcelReader excel, String what) {
        for (Map<String, String> displayed : onScreen) {
            String question = displayed.get(DownloadQuestionsPage.COL_QUESTION);
            List<Map<String, String>> matches =
                    excel.rowsWhere(DownloadQuestionsPage.COL_QUESTION, question);

            Assert.assertFalse(matches.isEmpty(),
                    "A question shown on screen is missing from " + what + ": " + question);

            boolean matched = matches.stream().anyMatch(row ->
                    equalsNormalised(ExcelReader.valueOf(row, DownloadQuestionsPage.COL_SECTION),
                            displayed.get(DownloadQuestionsPage.COL_SECTION))
                            && equalsNormalised(ExcelReader.valueOf(row,
                            DownloadQuestionsPage.COL_DEPLOYMENT_MODEL),
                            displayed.get(DownloadQuestionsPage.COL_DEPLOYMENT_MODEL))
                            && equalsNormalised(ExcelReader.valueOf(row,
                            DownloadQuestionsPage.COL_LINKED_TEMPLATE),
                            displayed.get(DownloadQuestionsPage.COL_LINKED_TEMPLATE)));

            if (!matched) {
                Assert.fail("A row in " + what + " does not match what the screen shows for the "
                        + "same question.\n  question: " + question
                        + "\n  on screen: " + displayed
                        + "\n  in export: " + matches);
            }
        }
    }

    private static boolean equalsNormalised(String a, String b) {
        return ExcelReader.normalise(a).equalsIgnoreCase(ExcelReader.normalise(b));
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
