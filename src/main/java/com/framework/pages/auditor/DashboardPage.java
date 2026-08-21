package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

/**
 * TPTrac Auditor dashboard ("Management Interactive") — the landing screen
 * after a successful login, served at /ManagementInteractive.
 *
 * Anchored on the vendor-count tile, which is present on every dashboard load.
 * Chart element ids (highcharts-*) are randomly generated per render and must
 * never be used as locators.
 */
public class DashboardPage extends BasePage {

    private static final String PATH = "/ManagementInteractive";

    private final Locator totalVendorCount;
    private final Locator assessmentScore;

    public DashboardPage(Page page) {
        super(page);
        this.totalVendorCount = page.locator("#TotalVendorCount");
        this.assessmentScore = page.locator("#assessmentScore");
    }

    /** Waits for the dashboard route and for its first tile to render. */
    @Step("Wait for the dashboard to load")
    public DashboardPage waitUntilLoaded() {
        page.waitForURL("**" + PATH + "**");
        waitForVisible(totalVendorCount);
        return this;
    }

    /** True only when the dashboard route is active AND its content rendered. */
    public boolean isLoaded() {
        return page.url().contains(PATH) && isVisible(totalVendorCount);
    }

    public String getTotalVendorCount() {
        return getText(totalVendorCount).trim();
    }

    public String getAssessmentScore() {
        return getText(assessmentScore).trim();
    }

    public String getCurrentUrl() {
        return page.url();
    }
}
