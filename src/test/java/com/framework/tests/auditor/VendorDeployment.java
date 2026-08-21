package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.DeploymentModelPage;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.VendorManagementPage;
import com.framework.pages.auditor.components.AddDeploymentModelDialog;
import com.framework.utils.PropertyDataReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.List;

/**
 * Auditor → Vendor → Deployment model management.
 *
 * Covers the documented flow (login → Vendor tab → Deployment model Management → Add New →
 * create two models → delete one → log out) plus the negative cases around it.
 *
 * ORDERING: every method is independent and creates the data it needs, so the class can run
 * in any order or in isolation. The single exception is {@link #logoutAfterAllScenarios},
 * pinned to {@code priority = 99} so it runs last — the brief asks for the application to be
 * logged out once every other method has finished. TestNG runs default-priority (0) methods
 * before it, and because {@code BaseTest} reuses one browser per class, an earlier logout
 * would just cost the following methods a re-login rather than break them.
 *
 * REPEATABILITY: the models created here are hard-deleted from master.MemberCategories before
 * the next run by the cleanup layer, which reads the same properties keys these tests do.
 */
@Story("Auditor - Vendor Deployment Model")
public class VendorDeployment extends BaseTest {

    private static final PropertyDataReader data =
            PropertyDataReader.of("test-data/deployment-models.properties");

    private static final String MODEL_A = data.get("deployment.modelA.name");
    private static final String CODE_A = data.get("deployment.modelA.code");
    private static final String MODEL_B = data.get("deployment.modelB.name");
    private static final String CODE_B = data.get("deployment.modelB.code");

    private static final String DUP_NAME = data.get("deployment.duplicate.name");
    private static final String DUP_CODE = data.get("deployment.duplicate.code");

    // =====================================================================
    // Positive scenarios
    // =====================================================================

    @Test(description = "TC01 - Verify that the Vendor tab opens Vendor Management with its primary actions")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in, waits for the dashboard to finish loading, then opens the Vendor tab "
            + "and verifies Vendor Management is displayed with its primary actions.")
    public void vendorTabOpensVendorManagement() {
        VendorManagementPage vendor = loginAndOpenVendor();

        Assert.assertTrue(vendor.isLoaded(),
                "Vendor Management did not load. Current URL: " + vendor.getCurrentUrl());
        Assert.assertTrue(vendor.isHeadingDisplayed(),
                "The 'Vendor Management' heading is not displayed");
        Assert.assertTrue(vendor.isAddNewVendorVisible(), "'Add New Vendor' is not displayed");
        Assert.assertTrue(vendor.isDeploymentModelManagementVisible(),
                "'Deployment model Management' is not displayed");
    }

    @Test(description = "TC02 - Verify that Deployment model Management opens its screen with the grid")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Clicks Deployment model Management and verifies the screen loads with its grid.")
    public void deploymentModelManagementOpens() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        Assert.assertTrue(models.isLoaded(),
                "Deployment model Management did not load. URL: " + models.getCurrentUrl());
        Assert.assertTrue(models.isHeadingDisplayed(),
                "The 'Deployment model Management' heading is not displayed");
        Assert.assertTrue(models.isAddNewVisible(), "'Add New Deployment model' is not displayed");
        Assert.assertTrue(models.isSearchVisible(), "The search field is not displayed");
        Assert.assertTrue(models.getRowCount() > 0, "The deployment model grid is empty");
    }

    @Test(description = "TC03 - Verify that Add New Deployment model opens a dialog showing both Name and Code fields")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Verifies the modal title and that both Name and Code labels are present.")
    public void addDialogShowsTitleAndBothFields() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();

        Assert.assertTrue(dialog.isVisible(), "The Add New Deployment model dialog did not open");
        Assert.assertEquals(dialog.getTitle(), data.get("deployment.dialog.title"),
                "The dialog title did not match");

        for (String label : splitCsv(data.get("deployment.dialog.expectedLabels"))) {
            Assert.assertTrue(dialog.hasLabel(label),
                    "The dialog is missing the field label: " + label
                            + ". Labels present: " + dialog.getFieldLabels());
        }
    }

    @Test(description = "TC04 - Verify that both fields advertise the 1-50 length and allowed character rule")
    @Severity(SeverityLevel.MINOR)
    @Description("Checks the placeholder that documents the accepted length and character set.")
    public void bothFieldsAdvertiseTheirValidationRule() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();

        Assert.assertTrue(dialog.getNamePlaceholder().contains("1-50"),
                "The Name placeholder should state the 1-50 length rule, got: "
                        + dialog.getNamePlaceholder());
        Assert.assertTrue(dialog.getCodePlaceholder().contains("1-50"),
                "The Code placeholder should state the 1-50 length rule, got: "
                        + dialog.getCodePlaceholder());
    }

    @Test(description = "TC05 - Verify that two deployment models can be created and one deleted while the other remains")
    @Severity(SeverityLevel.BLOCKER)
    @Description("The full documented flow: creates Deployment model A and B, verifies both are "
            + "listed, deletes B, then verifies B is gone while A remains. Self-contained — it "
            + "creates both models itself rather than relying on another test.")
    public void createTwoDeploymentModelsAndDeleteOne() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        models.createDeploymentModel(MODEL_A, CODE_A);
        models.createDeploymentModel(MODEL_B, CODE_B);

        models.search(MODEL_A);
        Assert.assertTrue(models.hasDeploymentModel(MODEL_A),
                "'" + MODEL_A + "' was not created. Rows found: " + models.getDisplayedModelNames());

        models.search(MODEL_B);
        Assert.assertTrue(models.hasDeploymentModel(MODEL_B),
                "'" + MODEL_B + "' was not created. Rows found: " + models.getDisplayedModelNames());

        // A brand-new model has no vendors, so its Delete must be available.
        Assert.assertEquals(models.getVendorCountFor(MODEL_B), 0,
                "A newly created deployment model should have no vendors");
        Assert.assertTrue(models.isDeleteEnabledFor(MODEL_B),
                "Delete should be enabled for a model with no vendors assigned");

        models.deleteDeploymentModel(MODEL_B);

        models.search(MODEL_B);
        Assert.assertFalse(models.hasDeploymentModel(MODEL_B),
                "'" + MODEL_B + "' is still listed after being deleted");

        models.search(MODEL_A);
        Assert.assertTrue(models.hasDeploymentModel(MODEL_A),
                "Deleting '" + MODEL_B + "' should not have removed '" + MODEL_A + "'");
    }

    @Test(description = "TC06 - Verify that search filters the grid to the matching deployment model")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a model already present and verifies the filter applies.")
    public void searchFiltersGridToMatchingModel() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        List<String> before = models.getDisplayedModelNames();
        Assert.assertTrue(before.size() > 1,
                "Need more than one model listed to prove the search narrows the grid");

        String existing = before.get(0);
        models.search(existing);
        List<String> after = models.getDisplayedModelNames();

        Assert.assertTrue(models.hasDeploymentModel(existing),
                "Search for an existing model '" + existing + "' did not return it");
        // Asserting only "the result is present" would pass even if the search did nothing,
        // because an unfiltered grid also contains it. The grid must actually have narrowed.
        Assert.assertTrue(after.size() < before.size(),
                "Search did not filter the grid: " + before.size() + " rows before, "
                        + after.size() + " after. Rows: " + after);
        Assert.assertTrue(after.stream().allMatch(n -> n.toLowerCase().contains(existing.toLowerCase())),
                "Search returned rows not matching '" + existing + "': " + after);
    }

    @Test(description = "TC07 - Verify that the Vendor Management button returns from the Deployment model screen")
    @Severity(SeverityLevel.NORMAL)
    @Description("Verifies the Vendor Management button navigates back to /Member.")
    public void vendorManagementButtonReturnsToVendorPage() {
        VendorManagementPage vendor = loginAndOpenDeploymentModels().openVendorManagement();

        Assert.assertTrue(vendor.isLoaded(),
                "Did not return to Vendor Management. URL: " + vendor.getCurrentUrl());
    }

    @Test(description = "TC08 - Verify that Cancel closes the dialog without creating a deployment model")
    @Severity(SeverityLevel.NORMAL)
    @Description("Fills the form, clicks Cancel, and verifies nothing was created.")
    public void cancelDiscardsTheDialog() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        String discarded = data.get("deployment.cancelled.name");
        AddDeploymentModelDialog dialog = models.openAddDialog();
        dialog.fill(discarded, data.get("deployment.cancelled.code"));
        dialog.cancel();

        Assert.assertFalse(dialog.isVisible(), "The dialog remained open after Cancel");

        models.search(discarded);
        Assert.assertFalse(models.hasDeploymentModel(discarded),
                "Cancel should not create a model, but '" + discarded + "' is listed");
    }

    // =====================================================================
    // Negative scenarios
    // =====================================================================

    @Test(description = "TC09 - Verify that submitting an empty deployment model form is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Clicks Add with both required fields blank.")
    public void emptyFormIsRejected() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();
        dialog.submit();

        assertSubmissionRejected(dialog, "an empty form");
    }

    @Test(description = "TC10 - Verify that a deployment model name with no code is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies only the Name and verifies the required Code blocks submission.")
    public void nameWithoutCodeIsRejected() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();
        dialog.enterName("Model_Without_Code");
        dialog.submit();

        assertSubmissionRejected(dialog, "a name but no code");
    }

    @Test(description = "TC11 - Verify that a deployment model code with no name is rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Supplies only the Code and verifies the required Name blocks submission.")
    public void codeWithoutNameIsRejected() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();
        dialog.enterCode("CODE_WITHOUT_NAME");
        dialog.submit();

        assertSubmissionRejected(dialog, "a code but no name");
    }

    @Test(description = "TC12 - Verify that characters outside the allowed set are rejected")
    @Severity(SeverityLevel.NORMAL)
    @Description("Both fields advertise (A-Z,a-z,0-9,-,_). This supplies @ # ! * $ and verifies "
            + "the form does not accept them.")
    public void specialCharactersAreRejected() {
        AddDeploymentModelDialog dialog = loginAndOpenDeploymentModels().openAddDialog();
        dialog.fill(data.get("deployment.invalid.specialChars"),
                data.get("deployment.invalid.code.specialChars"));
        dialog.submit();

        assertSubmissionRejected(dialog, "characters outside the allowed set");
    }

    @Test(description = "TC13 - Verify that a deployment model name longer than 50 characters is not accepted")
    @Severity(SeverityLevel.NORMAL)
    @Description("Types 51 characters into a field whose stated maximum is 50. The field may "
            + "either truncate the input or reject the submission; both are valid enforcement.")
    public void nameLongerThanFiftyCharactersIsNotAccepted() {
        String tooLong = data.get("deployment.invalid.tooLong");
        Assert.assertEquals(tooLong.length(), 51, "The test data should be exactly 51 characters");

        DeploymentModelPage models = loginAndOpenDeploymentModels();
        AddDeploymentModelDialog dialog = models.openAddDialog();
        dialog.fill(tooLong, "TOO_LONG_CODE");

        String accepted = dialog.getNameValue();
        if (accepted.length() <= AddDeploymentModelDialog.MAX_LENGTH) {
            // The field enforced the limit by truncating as it was typed.
            Assert.assertTrue(accepted.length() <= AddDeploymentModelDialog.MAX_LENGTH,
                    "The field should hold at most 50 characters, it holds " + accepted.length());
            return;
        }

        // Nothing was truncated, so the submission itself must be refused.
        dialog.submit();
        assertSubmissionRejected(dialog, "a name of 51 characters");
    }

    @Test(description = "TC14 - Verify that creating a duplicate deployment model name is rejected")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Creates a model, then attempts the same name again. Self-contained: it creates "
            + "its own fixture rather than depending on TC05.")
    public void duplicateDeploymentModelIsRejected() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        // Create the fixture this test needs, so it does not depend on another test.
        models.createDeploymentModel(DUP_NAME, DUP_CODE);
        models.search(DUP_NAME);
        Assert.assertTrue(models.hasDeploymentModel(DUP_NAME),
                "Could not create the fixture model '" + DUP_NAME + "'");

        AddDeploymentModelDialog dialog = models.openAddDialog();
        dialog.addDeploymentModel(DUP_NAME, DUP_CODE);

        assertSubmissionRejected(dialog, "a duplicate deployment model name");
    }

    @Test(description = "TC15 - Verify that Delete is disabled for a deployment model that has vendors assigned")
    @Severity(SeverityLevel.CRITICAL)
    @Description("A deployment model in use must not be removable. Verifies the row's Delete "
            + "button is disabled whenever the Vendor Count is greater than zero.")
    public void deleteIsDisabledForModelWithVendors() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        String inUse = models.getDisplayedModelNames().stream()
                .filter(name -> models.getVendorCountFor(name) > 0)
                .findFirst()
                .orElse(null);

        if (inUse == null) {
            throw new org.testng.SkipException(
                    "No deployment model currently has vendors assigned, so the rule cannot be "
                            + "exercised. This is an environment-data condition, not a defect.");
        }

        Assert.assertFalse(models.isDeleteEnabledFor(inUse),
                "Delete should be disabled for '" + inUse + "', which has "
                        + models.getVendorCountFor(inUse) + " vendor(s) assigned");
    }

    @Test(description = "TC16 - Verify that searching for a deployment model that does not exist returns no rows")
    @Severity(SeverityLevel.NORMAL)
    @Description("Searches for a name guaranteed not to exist and verifies the grid shows no match.")
    public void searchForNonExistentModelReturnsNoRows() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        String missing = data.get("deployment.search.nonExistent");
        models.search(missing);

        Assert.assertFalse(models.hasDeploymentModel(missing),
                "A model that should not exist was returned by search: " + missing);
        Assert.assertTrue(models.isEmpty(),
                "Expected an empty grid for a non-matching search, but rows were shown: "
                        + models.getDisplayedModelNames());
    }

    // =====================================================================
    // Final step — runs after every other method in this class
    // =====================================================================

    @Test(priority = 99,
            description = "TC17 - Verify that logout returns to the login page after all deployment model scenarios have run")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Closes the session once every other method in the class has finished, and "
            + "verifies the login page is displayed again.")
    public void logoutAfterAllScenarios() {
        DeploymentModelPage models = loginAndOpenDeploymentModels();

        models.navBar().logout();
        LoginPage loginPage = new LoginPage(page);

        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "Expected the login page after logout, but the app is at: " + page.url());
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    private VendorManagementPage loginAndOpenVendor() {
        ensureLoggedIn();
        return new com.framework.pages.auditor.components.NavBar(page).openVendor();
    }

    private DeploymentModelPage loginAndOpenDeploymentModels() {
        return loginAndOpenVendor().openDeploymentModelManagement();
    }

    /**
     * Asserts that a submission did not create a deployment model.
     *
     * The application can refuse input in several ways — an inline message, the shared failure
     * popup, Angular's invalid-field state, or simply holding the dialog open. Asserting one
     * specific message would be brittle against wording changes and would fail for the wrong
     * reason if the app switched style. What matters, and what is asserted, is that the dialog
     * did not complete successfully.
     */
    private void assertSubmissionRejected(AddDeploymentModelDialog dialog, String context) {
        boolean stillOpen = dialog.isVisible();
        boolean inlineErrors = !dialog.getInlineValidationMessages().isEmpty();
        boolean invalidFields = stillOpen && dialog.hasInvalidFields();
        boolean failureAlert = dialog.isAlertShowing();

        Assert.assertTrue(stillOpen || inlineErrors || invalidFields || failureAlert,
                "The Add New Deployment model form was accepted with " + context
                        + ", but it should have been rejected. The dialog closed with no "
                        + "validation message and no failure alert.");
    }

    private static List<String> splitCsv(String csv) {
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
