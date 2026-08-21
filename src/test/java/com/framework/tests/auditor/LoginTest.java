package com.framework.tests.auditor;

import com.framework.base.BaseTest;
import com.framework.pages.auditor.DashboardPage;
import com.framework.pages.auditor.LoginPage;
import com.framework.pages.auditor.components.AlertDialog;
import com.framework.utils.ConfigReader;
import io.qameta.allure.Description;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import org.testng.Assert;
import org.testng.annotations.Test;

public class LoginTest extends BaseTest {

    /** Credentials for the negative path — no real account, so no lockout risk. */
    private static final String INVALID_USERNAME = "qa_invalid_user_zzz";
    private static final String INVALID_PASSWORD = "WrongPassword@123";

    @Test(priority = 1, description = "TC01 - Verify that valid Auditor credentials sign the user in and display the dashboard")
    @Severity(SeverityLevel.BLOCKER)
    @Description("Logs in with a valid Auditor account and verifies the dashboard is displayed.")
    public void validLoginShowsDashboard() {
        LoginPage loginPage = new LoginPage(page).open(ConfigReader.getBaseUrl());
        Assert.assertTrue(loginPage.isLoaded(), "Login page did not render");

        // Signs in through the framework's own helper rather than driving the form inline.
        //
        // That helper retries when TPTrac refuses a perfectly valid login with "Failure —
        // Request is not safe", a server-side request check that has nothing to do with the
        // credentials. Building the login by hand here meant this test — and only this test —
        // had no such protection, and a full run failed on exactly that popup while every other
        // class signed in without trouble. The assertion below is unchanged: bad credentials
        // still exhaust the attempts and fail, which is the correct outcome.
        DashboardPage dashboard = loginAsAuditor();

        Assert.assertTrue(dashboard.isLoaded(),
                "Expected the dashboard after a valid login, but the app is still at: " + dashboard.getCurrentUrl());
    }

    @Test(priority = 2, description = "TC02 - Verify that an incorrect password is rejected with an Invalid credentials alert and the user remains on the login page")
    @Severity(SeverityLevel.CRITICAL)
    @Description("Submits an incorrect password and verifies the failure popup is shown and the user "
            + "remains on the login page.")
    public void invalidPasswordShowsErrorAlert() {
        // A deliberately non-existent username is used rather than the real test
        // account: the app returns the same "Invalid credentials" response either
        // way, but this cannot trip an account lockout on repeated CI runs.
        LoginPage loginPage = new LoginPage(page)
                .open(ConfigReader.getBaseUrl())
                .loginExpectingFailure(INVALID_USERNAME, INVALID_PASSWORD);

        AlertDialog alert = loginPage.alert();

        Assert.assertEquals(alert.getTitle(), "Failure", "Unexpected alert title");
        Assert.assertEquals(alert.getMessage(), "Invalid credentials", "Unexpected alert message");

        alert.dismiss();
        Assert.assertTrue(loginPage.waitUntilLoaded().isLoaded(),
                "User should remain on the login page after a failed login");
    }
}
