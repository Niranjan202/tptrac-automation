package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The Update Status modal, opened by the play icon on an Assessment Calendar row.
 *
 * Approving a Planned assessment moves it to Scheduled. The dialog offers a status choice and a
 * comment, then OK.
 *
 * The status control is handled BOTH ways — as a native {@code <select>} and as an
 * ng-multiselect — because this application uses both patterns across its screens and the two
 * are indistinguishable from the outside. {@link #selectStatus} tries whichever is present,
 * which keeps this working if the control is swapped.
 */
public class UpdateAssessmentStatusDialog {

    /**
     * The option is "Approve", the VERB — not "Approved".
     *
     * Verified against the live control, whose options are exactly
     * {@code [Select status, Approve, Reject]}. Selecting "Approved" matches nothing and simply
     * waits out its timeout, which reads as a broken dropdown rather than a wrong value. The
     * resulting row status is a different word again: approving moves the assessment to
     * "Scheduled".
     */
    public static final String STATUS_APPROVE = "Approve";
    public static final String STATUS_REJECT = "Reject";

    /** The placeholder option, which must never be submitted. */
    public static final String STATUS_PLACEHOLDER = "Select status";

    private final Page page;
    private final Locator root;

    public UpdateAssessmentStatusDialog(Page page) {
        this.page = page;
        // #myModal1 is this dialog's own id; the visible-modal fallback keeps it working if
        // the application renders it without one.
        Locator byId = page.locator("#myModal1");
        this.root = byId.count() > 0 ? byId.first() : page.locator(".modal:visible").first();
    }

    @Step("Wait for the Update Status dialog")
    public UpdateAssessmentStatusDialog waitUntilVisible() {
        for (int i = 0; i < 40; i++) {
            if (isVisible()) {
                page.waitForTimeout(750);
                return this;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException(
                "The Update Status dialog did not open for the selected assessment.");
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    /** The dialog's whole text — used in failure messages when a control cannot be found. */
    public String getDialogText() {
        return isVisible() ? root.first().innerText().replaceAll("\\s+", " ").trim() : "";
    }

    private Locator nativeSelect() {
        return root.locator("select:visible");
    }

    private Locator multiSelect() {
        return root.locator("ng-multiselect-dropdown");
    }

    private Locator commentBox() {
        return root.locator("textarea:visible, input[type=text]:visible").first();
    }

    /** The statuses on offer, however the control is implemented. */
    public List<String> getStatusOptions() {
        if (nativeSelect().count() > 0) {
            return nativeSelect().first().locator("option").allTextContents().stream()
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }
        if (multiSelect().count() > 0) {
            return MultiSelectDropdown.options(multiSelect().first(), "Status");
        }
        return List.of();
    }

    /**
     * Chooses a status.
     *
     * @throws IllegalStateException naming the dialog's contents when neither control is
     *                               present, so a layout change is reported plainly instead of
     *                               as a timeout
     */
    @Step("Select the status: {status}")
    public UpdateAssessmentStatusDialog selectStatus(String status) {
        Interactions.awaitReady(page);
        if (nativeSelect().count() > 0) {
            nativeSelect().first().selectOption(status);
            return this;
        }
        if (multiSelect().count() > 0) {
            MultiSelectDropdown.select(multiSelect().first(), status, "Status");
            return this;
        }
        // Some builds render the choice as radios or plain clickable text.
        // Locator.GetByTextOptions, not Page's — this is scoped to the modal root.
        Locator option = root.getByText(status, new Locator.GetByTextOptions().setExact(true));
        if (option.count() > 0) {
            Interactions.click(page, option.last());
            return this;
        }
        throw new IllegalStateException(
                "The Update Status dialog offers no recognisable control for choosing '"
                        + status + "'. Dialog contents: " + getDialogText());
    }

    @Step("Enter the approval comment")
    public UpdateAssessmentStatusDialog enterComment(String comment) {
        Locator box = commentBox();
        if (box.count() == 0) {
            throw new IllegalStateException(
                    "The Update Status dialog has no comment field. Contents: " + getDialogText());
        }
        Interactions.fill(page, box, comment);
        return this;
    }

    public String getCommentValue() {
        Locator box = commentBox();
        return box.count() == 0 ? "" : box.inputValue();
    }

    private Locator okButton() {
        Locator ok = root.locator("button:visible")
                .filter(new Locator.FilterOptions().setHasText("OK"));
        return ok.count() > 0 ? ok.first() : root.locator("button.submit:visible").first();
    }

    @Step("Click OK")
    public void confirm() {
        Interactions.click(page, okButton());
    }

    /**
     * Approves in one step: choose the status, comment, confirm.
     *
     * Waits for OK to be enabled rather than clicking blind. The application disables it while
     * it validates the status and comment, and a click in that window does nothing at all — the
     * assessment is never approved, no error is shown, and the failure surfaces much later as
     * "the assessment is not in the expected status". This is the approval the whole vendor and
     * review chain is built on, so a silent no-op here is expensive.
     */
    @Step("Approve with comment")
    public void approve(String comment) {
        selectStatus(STATUS_APPROVE);
        enterComment(comment);
        Interactions.clickWhenEnabled(page, okButton(), "OK (approve assessment)");
    }

    @Step("Cancel the Update Status dialog")
    public void cancel() {
        Locator cancel = root.locator("button:visible")
                .filter(new Locator.FilterOptions().setHasText("Cancel")).first();
        Interactions.clickIfActionable(page, cancel, 6000);
        Interactions.clickIfActionable(page, root.locator("button.close").first(), 4000);
        waitUntilClosed();
    }

    @Step("Wait for the Update Status dialog to close")
    public UpdateAssessmentStatusDialog waitUntilClosed() {
        try {
            root.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            System.out.println("Warning: the Update Status dialog did not close cleanly.");
        }
        return this;
    }

    public boolean isAlertShowing() {
        return page.locator(".save-container:visible, .error-container:visible").count() > 0;
    }
}
