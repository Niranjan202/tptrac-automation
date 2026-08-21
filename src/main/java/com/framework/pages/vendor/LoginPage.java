package com.framework.pages.vendor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AlertDialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

/**
 * TPTrac Vendor login screen, served at /Login on the vendor host.
 *
 * The two applications share their login markup — the same hand-written ids (#UserName,
 * #password, #logingSmt) appear on both — but they are different deployments on different
 * hosts with different accounts, so this is a separate page object pointing at
 * {@code vendor.baseUrl}. Sharing the auditor's class would tie the vendor suite to the
 * auditor's URL and hide that they can diverge.
 *
 * Note the route is "/Login" here and "/login" on the auditor host; the casing is the
 * application's, not a typo.
 */
public class LoginPage extends BasePage {

    private static final String PATH = "/Login";

    private final Locator usernameInput;
    private final Locator passwordInput;
    private final Locator loginButton;

    /** The forced password-change dialog TPTrac raises when an account's password is expired. */
    private final Locator oldPasswordInput;

    public LoginPage(Page page) {
        super(page);
        this.usernameInput = page.locator("#UserName");
        this.passwordInput = page.locator("#password");
        this.loginButton = page.locator("#logingSmt");
        this.oldPasswordInput = page.locator("#nav-oldCPassword");
    }

    @Step("Open the Vendor login page")
    public LoginPage open(String baseUrl) {
        navigate(baseUrl + PATH);
        waitForVisible(usernameInput);
        return this;
    }

    @Step("Enter vendor user id: {username}")
    public LoginPage enterUsername(String username) {
        focusAndFill(usernameInput, username);
        return this;
    }

    @Step("Enter vendor password")
    public LoginPage enterPassword(String password) {
        focusAndFill(passwordInput, password);
        return this;
    }

    /** Submits the form, tolerating a footer painted over the button. */
    @Step("Submit the vendor login form")
    public void submit() {
        clickThroughOverlay(loginButton);
    }

    /** Happy path: fills both fields, submits, and returns the dashboard. */
    @Step("Log in to the vendor application as {username}")
    public DashboardPage loginAs(String username, String password) {
        enterUsername(username);
        enterPassword(password);
        submit();
        return new DashboardPage(page);
    }

    /** Submits credentials expected to be rejected; stays on the login page. */
    @Step("Attempt vendor login as {username} with invalid credentials")
    public LoginPage loginExpectingFailure(String username, String password) {
        enterUsername(username);
        enterPassword(password);
        submit();
        return this;
    }

    /**
     * True when the application is demanding a password change before it will sign the user in.
     *
     * Worth checking explicitly rather than letting the run fail on a missing dashboard: an
     * expired password produces a modal that looks nothing like a login failure, and a test
     * that simply timed out would send whoever reads the report hunting for a defect that is
     * not there.
     */
    public boolean isPasswordChangeRequired() {
        return oldPasswordInput.count() > 0 && oldPasswordInput.first().isVisible();
    }

    /** The failure popup shown when credentials are rejected. */
    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    @Step("Wait for the vendor login form")
    public LoginPage waitUntilLoaded() {
        waitForVisible(usernameInput);
        waitForVisible(loginButton);
        return this;
    }

    public boolean isLoaded() {
        return isVisible(usernameInput) && isVisible(loginButton);
    }
}
