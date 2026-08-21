package com.framework.pages.auditor;

import com.framework.pages.BasePage;
import com.framework.pages.auditor.components.AlertDialog;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import io.qameta.allure.Step;

/**
 * TPTrac Auditor login screen.
 *
 * Locators use the application's hand-written element ids, which are stable
 * across builds (unlike the Angular _ngcontent-* attributes, which are not).
 * Note: "logingSmt" is the app's own spelling of the submit button id.
 */
public class LoginPage extends BasePage {

    private static final String PATH = "/login";

    private final Locator usernameInput;
    private final Locator passwordInput;
    private final Locator loginButton;

    public LoginPage(Page page) {
        super(page);
        this.usernameInput = page.locator("#UserName");
        this.passwordInput = page.locator("#password");
        this.loginButton = page.locator("#logingSmt");
    }

    @Step("Open the Auditor login page")
    public LoginPage open(String baseUrl) {
        navigate(baseUrl + PATH);
        waitForVisible(usernameInput);
        return this;
    }

    @Step("Enter username: {username}")
    public LoginPage enterUsername(String username) {
        focusAndFill(usernameInput, username);
        return this;
    }

    @Step("Enter password")
    public LoginPage enterPassword(String password) {
        // The password input renders with readonly="" and the app clears it on
        // focus, so it must be clicked before it will accept input.
        focusAndFill(passwordInput, password);
        return this;
    }

    /**
     * Submits the form. Uses the overlay-tolerant click because the page footer can cover
     * the button depending on window height.
     */
    @Step("Submit the login form")
    public void submit() {
        clickThroughOverlay(loginButton);
    }

    /** Happy path: fills both fields, submits, and returns the dashboard. */
    @Step("Log in as {username}")
    public DashboardPage loginAs(String username, String password) {
        enterUsername(username);
        enterPassword(password);
        submit();
        return new DashboardPage(page);
    }

    /** Submits credentials expected to be rejected; stays on the login page. */
    @Step("Attempt login as {username} with invalid credentials")
    public LoginPage loginExpectingFailure(String username, String password) {
        enterUsername(username);
        enterPassword(password);
        submit();
        return this;
    }

    /** The failure popup shown when credentials are rejected. */
    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    /**
     * Waits for the login form to be interactive. Needed after dismissing the
     * failure alert: the app re-renders the form, so an immediate visibility
     * check races against the re-render.
     */
    @Step("Wait for the login form")
    public LoginPage waitUntilLoaded() {
        waitForVisible(usernameInput);
        waitForVisible(loginButton);
        return this;
    }

    public boolean isLoaded() {
        return isVisible(usernameInput) && isVisible(loginButton);
    }
}
