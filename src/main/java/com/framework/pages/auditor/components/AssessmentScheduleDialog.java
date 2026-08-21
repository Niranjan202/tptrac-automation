package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The "Assessment Schedule" modal, opened by Generate Calendar Schedule.
 *
 * The last confirmation before an assessment exists: it lists the vendor and one row per
 * assessment to be raised — Vendor | Assessment Name | Start Date | End Date — with a delete
 * icon per row, and Back / Plan Assessment / Cancel.
 *
 * Located by visible modal rather than by id: unlike the Questionnaire modals this one carries
 * no stable id, so it is identified by its heading text.
 */
public class AssessmentScheduleDialog {

    public static final String TITLE = "Assessment Schedule";

    public static final String COL_VENDOR = "Vendor";
    public static final String COL_NAME = "Assessment Name";
    public static final String COL_START = "Start Date";
    public static final String COL_END = "End Date";

    private final Page page;
    private final Locator root;

    public AssessmentScheduleDialog(Page page) {
        this.page = page;
        this.root = page.locator(".modal:visible, .modal-content:visible")
                .filter(new Locator.FilterOptions().setHasText(TITLE)).first();
    }

    @Step("Wait for the Assessment Schedule dialog")
    public AssessmentScheduleDialog waitUntilVisible() {
        for (int i = 0; i < 40; i++) {
            if (isVisible()) {
                return this;
            }
            page.waitForTimeout(250);
        }
        throw new IllegalStateException(
                "The Assessment Schedule dialog did not open after Generate Calendar Schedule. "
                        + "The application refuses to generate a schedule when a mandatory field "
                        + "is missing, so this usually means the form was incomplete.");
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return isVisible() ? TITLE : "";
    }

    /** The vendor named at the top of the dialog. */
    public String getVendorName() {
        if (!isVisible()) {
            return "";
        }
        List<Map<String, String>> rows = getScheduledRows();
        return rows.isEmpty() ? "" : rows.get(0).get(COL_VENDOR);
    }

    private Locator rows() {
        return root.locator("table tbody tr, table tr").filter(
                new Locator.FilterOptions().setHasNotText(COL_NAME));
    }

    /** One entry per assessment that will be raised. */
    public List<Map<String, String>> getScheduledRows() {
        List<Map<String, String>> result = new ArrayList<>();
        Locator rows = rows();
        for (int i = 0; i < rows.count(); i++) {
            Locator cells = rows.nth(i).locator("td");
            if (cells.count() < 5) {
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            row.put(COL_VENDOR, text(cells.nth(1)));
            row.put(COL_NAME, text(cells.nth(2)));
            row.put(COL_START, text(cells.nth(3)));
            row.put(COL_END, text(cells.nth(4)));
            result.add(row);
        }
        return result;
    }

    public int getScheduledCount() {
        return getScheduledRows().size();
    }

    private static String text(Locator cell) {
        return cell.count() == 0 ? ""
                : cell.innerText().replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }

    private Locator button(String label) {
        return root.locator("button:visible")
                .filter(new Locator.FilterOptions().setHasText(label)).first();
    }

    public boolean isPlanOffered() {
        return button("Plan Assessment").count() > 0;
    }

    /** Commits the schedule — this is the point at which assessments are created. */
    @Step("Click Plan Assessment")
    public void planAssessment() {
        Interactions.click(page, button("Plan Assessment"));
    }

    @Step("Click Back")
    public void back() {
        Interactions.click(page, button("Back"));
        waitUntilClosed();
    }

    @Step("Cancel the Assessment Schedule dialog")
    public void cancel() {
        Interactions.clickIfActionable(page, button("Cancel"), 6000);
        waitUntilClosed();
    }

    @Step("Close the dialog with the X icon")
    public void close() {
        Interactions.clickIfActionable(page, root.locator("button.close").first(), 6000);
        waitUntilClosed();
    }

    @Step("Wait for the Assessment Schedule dialog to close")
    public AssessmentScheduleDialog waitUntilClosed() {
        try {
            root.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            System.out.println("Warning: the Assessment Schedule dialog did not close cleanly.");
        }
        return this;
    }
}
