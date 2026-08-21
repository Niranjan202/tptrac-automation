package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;
import java.util.Locale;

/**
 * The read-only "View Vendor Profile" modal, opened by the View icon in the Action column.
 *
 * Locators verified against the live DOM. Root is {@code #viewVendorProfile} — a DIFFERENT
 * modal from the Add/Edit wizard's {@code #frameworkModal}, which is why it needs its own
 * class rather than a flag on the editor.
 *
 * Two tabs, not three: Vendor and Contact. The rating is shown as a value on the Vendor tab
 * rather than as its own tab.
 *
 *   Vendor  — Vendor Code, Vendor Name, Deployment model, Vendor Type, Department,
 *             Vendor Risk Rating, Vendor Criticality Rating, Relationship Manager,
 *             Vendor Activity
 *   Contact — Primary Contact (Name / Email Id / Contact Number), Secondary Contact,
 *             Location (Address / State / City)
 *
 * Values are rendered as a {@code .headline} label followed by a plain value div, with no
 * id or form-control name to key off — so {@link #getValueFor} pairs them positionally.
 */
public class VendorDetailsView {

    public static final String TITLE = "View Vendor Profile";
    public static final String TAB_VENDOR = "Vendor";
    public static final String TAB_CONTACT = "Contact";

    private final Page page;
    private final Locator root;
    private final Locator title;
    private final Locator closeIcon;
    private final Locator cancelButton;

    public VendorDetailsView(Page page) {
        this.page = page;
        this.root = page.locator("#viewVendorProfile");
        this.title = root.locator(".modal-title");
        this.closeIcon = root.locator("button.close").first();
        this.cancelButton = root.locator("button.modalbuttoncancel").first();
    }

    @Step("Wait for the View Vendor Profile modal")
    public VendorDetailsView waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        return title.count() == 0 ? "" : title.first().textContent().trim();
    }

    public List<String> getTabNames() {
        return root.locator(".form-option.lefttab").allTextContents().stream()
                .map(s -> s.replaceAll("\\s+", " ").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    @Step("Open the {tabName} tab")
    public VendorDetailsView openTab(String tabName) {
        Locator tab = root.locator(".form-option.lefttab")
                .filter(new Locator.FilterOptions().setHasText(tabName))
                .first();
        Interactions.click(page, tab);
        return this;
    }

    /** The field labels shown on the current tab. */
    public List<String> getLabels() {
        return root.locator(".headline").allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * The value displayed under a label on the current tab.
     *
     * The Contact tab repeats "Name", "Email Id" and "Contact Number" for both the primary
     * and secondary contact, so this returns the FIRST match. Use {@link #displays} when the
     * question is simply whether a value appears anywhere.
     *
     * @return the value, or null when the label is not on the current tab
     */
    public String getValueFor(String label) {
        Locator headline = root.locator(".headline")
                .filter(new Locator.FilterOptions().setHasText(label)).first();
        if (headline.count() == 0) {
            return null;
        }
        // The value sits in the div that follows the label block.
        Locator value = headline.locator("xpath=ancestor::label[1]/following-sibling::div[1]");
        return value.count() == 0 ? null : value.innerText().replaceAll("\\s+", " ").trim();
    }

    /** Everything the current tab displays, whitespace-normalised. */
    public String getAllText() {
        return root.innerText().replaceAll("\\s+", " ").trim();
    }

    /**
     * True when the current tab shows the given value anywhere.
     *
     * Case-insensitive and substring-based on purpose: a value may be rendered inside a
     * larger string, and an exact match would fail over formatting that does not matter.
     */
    public boolean displays(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return getAllText().toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT));
    }

    @Step("Close the View Vendor Profile modal")
    public void close() {
        Locator button = cancelButton.count() > 0 ? cancelButton : closeIcon;
        Interactions.click(page, button);
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
    }
}
