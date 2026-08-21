package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Publish <template name>" modal on the Questionnaire Templates screen.
 *
 * Locators verified against the live DOM. Root is {@code #publishModal}.
 *
 * Two mutually exclusive targets, chosen by radio:
 *   value=vendorCategory "Deployment model" -> ng-multiselect #selectedPublishVendorCategory
 *   value=vendor         "Vendor"           -> its own vendor dropdown
 * Angular swaps the field, so whichever is in the DOM tells you the current mode.
 *
 * The radios carry ids #rd1/#rd2 — the SAME ids the Add to Questionnaire Template dialog uses.
 * Everything here is therefore scoped to the root and matched by the radio's value attribute,
 * never by the shared id.
 *
 * The title carries the template name ("Publish High Template"), which is the strongest
 * available confirmation that the correct row's Publish control was clicked.
 */
public class PublishTemplateDialog {

    public static final String TITLE_PREFIX = "Publish";
    public static final String LABEL_DEPLOYMENT_MODEL = "Deployment model";
    public static final String LABEL_VENDOR = "Vendor";

    private final Page page;
    private final Locator root;

    private final Locator deploymentModelRadio;
    private final Locator vendorRadio;
    private final Locator deploymentModelDropdown;
    private final Locator vendorDropdown;
    private final Locator publishButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public PublishTemplateDialog(Page page) {
        this.page = page;
        this.root = page.locator("#publishModal");

        this.deploymentModelRadio = root.locator("input[type=radio][value='vendorCategory']");
        this.vendorRadio = root.locator("input[type=radio][value='vendor']");
        this.deploymentModelDropdown =
                root.locator("ng-multiselect-dropdown#selectedPublishVendorCategory");
        // The vendor-mode dropdown is only inserted once the Vendor radio is chosen.
        this.vendorDropdown = root.locator(
                "ng-multiselect-dropdown:not(#selectedPublishVendorCategory)");

        this.publishButton = root.locator("button.submit");
        this.cancelButton = root.locator("button#publish-dismiss");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Publish dialog")
    public PublishTemplateDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        deploymentModelRadio.waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.ATTACHED));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    /** The full heading, e.g. "Publish Quality Inspection Template". */
    public String getTitle() {
        if (!isVisible()) {
            return "";
        }
        Locator header = root.locator(".modal-header").first();
        return header.count() == 0 ? "" : header.innerText().replaceAll("\\s+", " ").trim();
    }

    /** True when the heading names this template — proof the right row was clicked. */
    public boolean isForTemplate(String templateName) {
        String title = getTitle();
        return title.startsWith(TITLE_PREFIX) && title.contains(templateName);
    }

    public boolean isDeploymentModelSelected() {
        return deploymentModelRadio.count() > 0 && deploymentModelRadio.isChecked();
    }

    public boolean isVendorSelected() {
        return vendorRadio.count() > 0 && vendorRadio.isChecked();
    }

    public boolean isDeploymentModelFieldShown() {
        return deploymentModelDropdown.count() > 0 && deploymentModelDropdown.isVisible();
    }

    public boolean isVendorFieldShown() {
        return vendorDropdown.count() > 0 && vendorDropdown.first().isVisible();
    }

    public boolean hasLabel(String label) {
        return root.locator("label:visible")
                .filter(new Locator.FilterOptions().setHasText(label)).count() > 0;
    }

    public List<String> getVisibleLabels() {
        return root.locator("label:visible").allTextContents().stream()
                .map(s -> s.replace("*", "").replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** The deployment models the dropdown offers. */
    public List<String> getDeploymentModelOptions() {
        return MultiSelectDropdown.options(deploymentModelDropdown.first(),
                LABEL_DEPLOYMENT_MODEL);
    }

    /** The deployment models currently ticked, read from the checkboxes. */
    public List<String> getSelectedDeploymentModels() {
        return MultiSelectDropdown.selectedOptions(deploymentModelDropdown.first(),
                LABEL_DEPLOYMENT_MODEL);
    }

    public boolean hasInvalidFields() {
        return root.locator("ng-multiselect-dropdown.ng-invalid, input.ng-invalid").count() > 0;
    }

    public List<String> getInlineValidationMessages() {
        return root.locator(".invalid-feedback, .error-msg, .text-danger, .validation-error")
                .allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public boolean isAlertShowing() {
        return page.locator(".save-container:visible, .error-container:visible").count() > 0;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Choose the Deployment model publishing target")
    public PublishTemplateDialog chooseDeploymentModel() {
        Interactions.awaitReady(page);
        deploymentModelRadio.check(new Locator.CheckOptions().setForce(true));
        for (int i = 0; i < 20 && !isDeploymentModelFieldShown(); i++) {
            page.waitForTimeout(250);
        }
        return this;
    }

    @Step("Choose the Vendor publishing target")
    public PublishTemplateDialog chooseVendor() {
        Interactions.awaitReady(page);
        vendorRadio.check(new Locator.CheckOptions().setForce(true));
        return this;
    }

    @Step("Select the deployment model: {name}")
    public PublishTemplateDialog selectDeploymentModel(String name) {
        MultiSelectDropdown.select(deploymentModelDropdown.first(), name,
                LABEL_DEPLOYMENT_MODEL);
        return this;
    }

    @Step("Click Publish")
    public void submit() {
        Interactions.click(page, publishButton.first());
    }

    /**
     * Clicks the commit button once the application will actually accept it.
     *
     * The application disables this button while it validates the form, and a click in
     * that window does nothing at all - no error, no popup, no record. Only the happy
     * path waits: submit() above stays a plain click because the negative tests submit
     * invalid forms through it and assert the refusal.
     */
    @Step("Click Publish (template) and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, publishButton, "Publish (template)");
    }

    /** The documented happy path: publish to one deployment model. */
    @Step("Publish to deployment model {model}")
    public void publishToDeploymentModel(String model) {
        chooseDeploymentModel();
        selectDeploymentModel(model);
        submitExpectingSuccess();
    }

    @Step("Cancel the Publish dialog")
    public void cancel() {
        Interactions.clickIfActionable(page, cancelButton.first(), 5000);
        waitUntilClosed();
    }

    @Step("Close the dialog with the X icon")
    public void close() {
        Interactions.clickIfActionable(page, closeIcon, 5000);
        waitUntilClosed();
    }

    @Step("Wait for the dialog to close")
    public PublishTemplateDialog waitUntilClosed() {
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The Publish dialog did not close. Its backdrop will block the next action, "
                            + "so this is reported here rather than as a later, unrelated click "
                            + "failure.", e);
        }
        return this;
    }
}
