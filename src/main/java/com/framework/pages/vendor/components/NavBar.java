package com.framework.pages.vendor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

/**
 * The vendor application's top navigation.
 *
 * A DIFFERENT bar from the auditor one, which is why this is a separate class rather than a
 * reuse of {@code pages.auditor.components.NavBar}: the vendor app offers four destinations
 * against the auditor's ten, and they are different destinations. Sharing one class would mean
 * a NavBar whose methods are half-invalid depending on which application is open.
 *
 * Tabs are located by their route rather than their label, so a wording change in the UI does
 * not break navigation, and a route change fails loudly here instead of somewhere downstream.
 */
public class NavBar {

    public static final String DASHBOARD_ROUTE = "/Dashboard";
    public static final String ASSESSMENT_ROUTE = "/Assessment";
    public static final String OBSERVATION_TRACKER_ROUTE = "/observationTracker";
    public static final String REPORTS_ROUTE = "/vendorReport";

    private final Page page;

    public NavBar(Page page) {
        this.page = page;
    }

    private Locator tabByRoute(String route) {
        return page.locator("a[href='" + route + "']");
    }

    @Step("Open the vendor Assessment tab")
    public com.framework.pages.vendor.AssessmentPage openAssessment() {
        openTab(ASSESSMENT_ROUTE);
        return new com.framework.pages.vendor.AssessmentPage(page).waitUntilLoaded();
    }

    @Step("Open the vendor Dashboard tab")
    public com.framework.pages.vendor.DashboardPage openDashboard() {
        openTab(DASHBOARD_ROUTE);
        return new com.framework.pages.vendor.DashboardPage(page).waitUntilLoaded();
    }

    /** Clicks a tab by route, waiting for it to be present first. */
    public void openTab(String route) {
        Locator tab = tabByRoute(route).first();
        tab.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, tab);
    }

    /**
     * True when the authenticated shell is on screen.
     *
     * Anchored on the Assessment tab rather than on a container element: the login page also
     * renders a header, so "some nav exists" is not evidence of a session. A route that only
     * exists once signed in is.
     */
    public boolean isDisplayed() {
        return tabByRoute(ASSESSMENT_ROUTE).count() > 0;
    }

    /**
     * Logs out: account menu -> Logout -> "Yes" on the confirmation.
     *
     * The confirmation must be WAITED for, not probed. Checking whether the Yes button exists
     * immediately after clicking Logout always sees zero — the modal has not rendered yet — so
     * the confirmation gets skipped, the user is never signed out, and the failure surfaces
     * later as "the login page never appeared". The auditor NavBar carries the same warning for
     * the same reason.
     */
    @Step("Log out of the vendor application")
    public void logout() {
        Locator accountMenu = page.locator("a, span")
                .filter(new Locator.FilterOptions().setHasText("vendor")).last();
        Interactions.click(page, accountMenu);

        Locator logoutLink = page.getByText("Logout", new Page.GetByTextOptions().setExact(false));
        logoutLink.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, logoutLink.first());

        Locator yes = page.locator(".alrt-btn:visible, button:visible")
                .filter(new Locator.FilterOptions().setHasText("Yes"));
        yes.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, yes.first());
    }

    /** The vendor name the header shows for the signed-in account, e.g. "Citrus V". */
    public String getVendorName() {
        Locator brand = page.locator(".navbar-brand, .vendor-name, header .company").first();
        return brand.count() > 0 ? brand.textContent().trim() : "";
    }
}
