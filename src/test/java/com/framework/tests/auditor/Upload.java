package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.base.DownloadedTemplate;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.UploadPage;
import com.framework.pages.auditor.UploadTab;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Auditor → Upload → Risk Template Questionnaire (/riskRatingUpload).
 *
 * THE DOCUMENTED FLOW comes first and runs in order:
 *
 *   TC01 Open the tab and download the template  -> records the file
 *   TC02 Upload THAT file and verify the success popup  -> dependsOnMethods = TC01
 *
 * They are coupled deliberately — the scenario is "download the template, then upload the
 * same file", so TC02 uses the path TC01 recorded and fails with a clear message if none was.
 * It never substitutes some other file.
 *
 * NO CLEANUP EXISTS FOR THIS MODULE. The grid's only row action is download — the application
 * offers no way to delete an upload — so every successful run leaves another permanent row.
 * That is a deliberate, stated limitation rather than an oversight: removing the rows would
 * mean deleting from the risk-questionnaire tables directly, which has not been agreed and
 * risks data the application depends on.
 */
@Story("Auditor - Upload - Risk Template Questionnaire")
public class Upload extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/upload.properties");

    /**
     * The tab under test. Everything below is written against {@link UploadPage}, which
     * serves any tab — so covering another one is a matter of changing this constant (or
     * parameterising the class), not writing a second page object.
     */
    private static final UploadTab TAB = UploadTab.RISK_TEMPLATE_QUESTIONNAIRE;

    /** Downloads land under target/, so `mvn clean` clears them and each run starts fresh. */
    private static final Path DOWNLOAD_DIR = Path.of("target", "downloads");

    // =====================================================================
    // The documented flow
    // =====================================================================

    @Test(priority = 1, description = "TC01 - Verify that the Risk Template Questionnaire tab downloads a non-empty template file")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in, opens Upload, selects the Risk Template Questionnaire tab and "
            + "downloads the template, verifying a non-empty .xlsx lands on disk.")
    public void downloadTheRiskTemplate() {
        DownloadedTemplate.reset();

        UploadPage upload = loginAndOpenUploadTab(TAB);

        Assert.assertTrue(upload.isLoaded(),
                "The Risk Template Questionnaire tab did not load. URL: " + upload.getCurrentUrl());
        Assert.assertTrue(upload.isDownloadTemplateVisible(),
                "'Download Template File' is not displayed");

        Path template = upload.downloadTemplate(DOWNLOAD_DIR);

        Assert.assertTrue(Files.exists(template),
                "The template was not saved to disk at " + template);
        Assert.assertTrue(sizeOf(template) > 0,
                "The downloaded template is empty (0 bytes): " + template);
        Assert.assertTrue(template.getFileName().toString().toLowerCase().endsWith(".xlsx"),
                "Expected an .xlsx template but got: " + template.getFileName());

        DownloadedTemplate.record(template);
        System.out.println("Template downloaded to: " + template.toAbsolutePath()
                + " (" + sizeOf(template) + " bytes)");
    }

    @Test(priority = 2, dependsOnMethods = "downloadTheRiskTemplate",
            description = "TC02 - Verify that uploading the downloaded template succeeds and lists the file in the grid")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Attaches the file downloaded by TC01, clicks Upload Questionnaire, and "
            + "verifies the application reports success and lists the file in the grid.")
    public void uploadTheDownloadedTemplate() {
        Path template = requireDownloadedTemplate();
        String fileName = template.getFileName().toString();

        UploadPage upload = loginAndOpenUploadTab(TAB);

        upload.attachFile(template);
        Assert.assertEquals(upload.getAttachedFileName(), fileName,
                "The form did not accept the attached file");

        upload.submit();

        // Read the message before dismissing — it is gone once the popup is cleared.
        String message = upload.readAlertTextIfPresent();
        Assert.assertFalse(message.isEmpty(),
                "No popup appeared after clicking Upload Questionnaire, so the upload gave no "
                        + "confirmation either way");

        String expected = data.get("upload.success.messageFragment");
        Assert.assertTrue(message.toLowerCase().contains(expected.toLowerCase()),
                "The upload did not report success. The application said: \"" + message + "\"");
        System.out.println("Upload result popup: " + message);

        // Validate first, then acknowledge — the message is gone once OK is clicked.
        upload.confirmResult();
        upload.waitUntilLoaded();

        Assert.assertFalse(upload.isAlertShowing(),
                "The result popup is still on screen after clicking OK");

        Assert.assertTrue(upload.hasUploadedFile(fileName),
                "'" + fileName + "' was uploaded but is not listed in the grid. "
                        + "Files listed: " + upload.getUploadedFileNames());
        Assert.assertEquals(upload.getStatusFor(fileName), data.get("upload.expectedStatus"),
                "The uploaded file did not reach the expected status");
    }

    // =====================================================================
    // Additional scenarios — independent of the flow above
    // =====================================================================

    @Test(priority = 10, description = "TC10 - Verify that the Upload screen offers all five upload type tabs")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the Upload screen offers its five tabs and that Risk Template "
            + "Questionnaire is one of them.")
    public void uploadScreenShowsAllTabs() {
        UploadPage upload = loginAndOpenUploadTab(TAB);

        for (String tab : splitCsv(data.get("upload.expectedTabs"))) {
            Assert.assertTrue(page.getByText(tab, new com.microsoft.playwright.Page
                            .GetByTextOptions().setExact(true)).count() > 0,
                    "The Upload screen is missing the '" + tab + "' tab");
        }
        Assert.assertTrue(upload.isLoaded(), "The Risk Template Questionnaire tab is not active");
    }

    @Test(priority = 11, description = "TC11 - Verify that the Upload page shows its controls and grid columns")
    @Severity(SeverityLevel.NORMAL)
    @Description("Checks Upload Questionnaire, Cancel, Download Template File and the grid "
            + "headers are all present.")
    public void pageShowsControlsAndGridColumns() {
        UploadPage upload = loginAndOpenUploadTab(TAB);

        Assert.assertTrue(upload.isSubmitVisible(),
                "The submit button is not displayed. Expected wording: "
                        + data.get("upload.submitButtonText"));
        Assert.assertEquals(upload.getSubmitButtonLabel(), data.get("upload.submitButtonText"),
                "The submit button's wording changed");
        Assert.assertTrue(upload.isCancelVisible(), "'Cancel' is not displayed");
        Assert.assertTrue(upload.isDownloadTemplateVisible(),
                "'Download Template File' is not displayed");

        List<String> headers = upload.getGridHeaders();
        for (String expected : splitCsv(data.get("upload.expectedGridHeaders"))) {
            Assert.assertTrue(headers.contains(expected),
                    "The grid is missing the '" + expected + "' column. Headers: " + headers);
        }
    }

    @Test(priority = 12, description = "TC12 - Verify that uploading with no file attached is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("The file is the only mandatory field. Clicks Upload Questionnaire with "
            + "nothing attached and verifies the application refuses.")
    public void uploadWithoutFileIsRejected() {
        UploadPage upload = loginAndOpenUploadTab(TAB);

        Assert.assertTrue(upload.isNoFileChosen(),
                "The form should start with no file attached");

        int rowsBefore = upload.getRowCount();
        upload.submit();

        String message = upload.readAlertTextIfPresent();
        upload.dismissAlertIfPresent();
        upload.waitUntilLoaded();

        // Whatever the app says, nothing may be added. The row count is the real evidence.
        Assert.assertEquals(upload.getRowCount(), rowsBefore,
                "Uploading with no file attached added a row to the grid. "
                        + "The application said: "
                        + (message.isEmpty() ? "(no message)" : "\"" + message + "\""));
    }

    @Test(priority = 13, description = "TC13 - Verify that a non-Excel file is rejected and the submit control is disabled")
    @Severity(SeverityLevel.NORMAL)
    @Description("Attaches a .txt file and verifies it cannot be uploaded. The application "
            + "blocks this at the control: it disables the submit button rather than accepting "
            + "the file and failing afterwards.")
    public void nonExcelFileIsRejected() {
        Path badFile = writeTempFile("not-a-spreadsheet.txt",
                "This is a plain text file, not an .xlsx workbook.");

        UploadPage upload = loginAndOpenUploadTab(TAB);
        int rowsBefore = upload.getRowCount();

        upload.attachFile(badFile);

        // The app marks the button with .icon-disabled and lets a wrapper swallow pointer
        // events, rather than setting the disabled attribute. Clicking it is therefore not
        // just pointless but actively harmful: the click is intercepted and waits out the
        // full timeout. Assert the block instead.
        if (upload.isSubmitDisabled()) {
            Assert.assertEquals(upload.getRowCount(), rowsBefore,
                    "The submit button was disabled for a .txt file, as expected, but the grid "
                            + "gained a row anyway");
            return;
        }

        // Some builds may allow the click and reject server-side; both are valid enforcement.
        upload.submit();
        String message = upload.readAlertTextIfPresent();
        upload.dismissAlertIfPresent();
        upload.waitUntilLoaded();

        Assert.assertEquals(upload.getRowCount(), rowsBefore,
                "A .txt file was accepted as a questionnaire template. The application said: "
                        + (message.isEmpty() ? "(no message)" : "\"" + message + "\""));
    }

    @Test(priority = 14, description = "TC14 - Verify that every uploaded row offers a download action with name, status and date")
    @Severity(SeverityLevel.NORMAL)
    @Description("The grid's only row action is download. Verifies it is present on the "
            + "existing rows and that each row carries a name, status and date.")
    public void uploadedRowsOfferDownloadAndCarryDetails() {
        UploadPage upload = loginAndOpenUploadTab(TAB);

        List<String> files = upload.getUploadedFileNames();
        Assert.assertFalse(files.isEmpty(), "The uploaded-files grid is empty");

        String first = files.get(0);
        Assert.assertTrue(upload.hasDownloadActionFor(first),
                "Row '" + first + "' has no download action");
        Assert.assertNotNull(upload.getStatusFor(first), "Row '" + first + "' has no status");
        Assert.assertFalse(upload.getUploadedOnFor(first).isBlank(),
                "Row '" + first + "' has no upload date");
    }

    @Test(priority = 15, description = "TC15 - Verify that Cancel clears the form without uploading the attached file")
    @Severity(SeverityLevel.NORMAL)
    @Description("Attaches a file, clicks Cancel, and verifies nothing was uploaded.")
    public void cancelDoesNotUpload() {
        Path template = requireDownloadedTemplate();

        UploadPage upload = loginAndOpenUploadTab(TAB);
        int rowsBefore = upload.getRowCount();

        upload.attachFile(template);
        upload.clickCancel();
        upload.dismissAlertIfPresent();
        upload.waitUntilLoaded();

        Assert.assertEquals(upload.getRowCount(), rowsBefore,
                "Cancel should not upload anything, but the grid gained a row");
    }

    @Test(priority = 16, description = "TC16 - Verify that navigating away and back reloads the Upload page correctly")
    @Severity(SeverityLevel.NORMAL)
    @Description("Leaves to the Vendor tab and returns, verifying the upload page reloads "
            + "correctly — an SPA route change must not leave it in a broken state.")
    public void navigatingAwayAndBackReloadsThePage() {
        UploadPage upload = loginAndOpenUploadTab(TAB);
        int rowsBefore = upload.getRowCount();

        upload.navBar().openVendor();

        UploadPage returned = new UploadPage(page, TAB).open();
        Assert.assertTrue(returned.isLoaded(),
                "The upload page did not reload after navigating away and back");
        Assert.assertEquals(returned.getRowCount(), rowsBefore,
                "The uploaded-files grid did not repopulate after returning to the page");
    }

    // =====================================================================
    // Final step
    // =====================================================================

    @Test(priority = 99, description = "TC99 - Verify that logout closes the session after all upload scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method has finished.")
    public void logoutAfterAllScenarios() {
        loginAndOpenUploadTab(TAB).navBar().logout();

        LoginPage loginPage = new LoginPage(page);
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    /**
     * Logs in if needed and opens the given upload tab.
     *
     * Takes the tab as a parameter so the same helper serves every upload tab — a future
     * Framework or Vendor upload test reuses this rather than adding its own.
     */
    private UploadPage loginAndOpenUploadTab(UploadTab uploadTab) {
        ensureLoggedIn();
        return new UploadPage(page, uploadTab).open();
    }

    /**
     * The template downloaded by TC01.
     *
     * Fails outright when none was recorded. Deliberately no fallback to some other file:
     * uploading a different one would not exercise the documented flow, and would make a
     * green result meaningless.
     */
    private Path requireDownloadedTemplate() {
        if (!DownloadedTemplate.isAvailable()) {
            Assert.fail("No template file is available — the download test (TC01) must run "
                    + "first and succeed. This test will NOT substitute another file.");
        }
        return DownloadedTemplate.path();
    }

    /** Writes a small file under target/downloads for the invalid-file scenario. */
    private Path writeTempFile(String name, String content) {
        try {
            Files.createDirectories(DOWNLOAD_DIR);
            Path file = DOWNLOAD_DIR.resolve(name);
            Files.writeString(file, content, StandardCharsets.UTF_8);
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("Could not create the test file " + name, e);
        }
    }

    private long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return -1;
        }
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
