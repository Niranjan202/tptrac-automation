package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.vendor.components.NavBar;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

/**
 * The vendor landing screen, served at /Dashboard.
 *
 * Anchored on the navigation rather than on a tile: the dashboard's panels are counts, and
 * every one of them is legitimately empty for a vendor with no assessments yet — so waiting
 * for a tile to appear would make "this vendor has nothing scheduled" indistinguishable from
 * "the page never loaded".
 */
public class DashboardPage extends BasePage {

    private static final String PATH = "/Dashboard";

    private final NavBar navBar;
    private final Locator assessmentTab;

    public DashboardPage(Page page) {
        super(page);
        this.navBar = new NavBar(page);
        this.assessmentTab = page.locator("a[href='" + NavBar.ASSESSMENT_ROUTE + "']");
    }

    @Step("Wait for the vendor dashboard")
    public DashboardPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForLoadingToFinish();
        assessmentTab.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isLoaded() {
        return page.url().contains(PATH) && navBar.isDisplayed();
    }

    public NavBar navBar() {
        return navBar;
    }

    public String getCurrentUrl() {
        return page.url();
    }
}
