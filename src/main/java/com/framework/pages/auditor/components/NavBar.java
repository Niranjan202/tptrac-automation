package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

/**
 * The Auditor top navigation bar (nav.navbar), present on every page after login.
 *
 * Locators are taken from the live DOM. Tabs are {@code a.nav-link}; the ones that route
 * carry a real href, which is the most stable handle available:
 *
 *   Vendor -> /Member      Frameworks -> /Framework   Upload -> /FrameworkUpload
 *   Users  -> /User        Audit Trail -> /audit-trail
 *
 * Dashboard, Assessment, Questionnaire and Reports are dropdown parents with href="#",
 * so those are matched by text instead.
 *
 * Navigation is always performed by CLICKING. A direct page.navigate() to a route would
 * reload the Angular app and discard the in-memory session, which the server then rejects
 * with "Invalid session, please re-login."
 */
public class NavBar {

    private final Page page;
    private final Locator navRoot;
    private final Locator accountMenu;
    private final Locator logoutLink;

    public NavBar(Page page) {
        this.page = page;
        this.navRoot = page.locator("nav.navbar");
        // The account control renders its label truncated as "TPTRAC....", and the nav holds
        // THREE of them — responsive variants, of which only one is on screen at a time.
        // The ":visible" filter is what makes this work: taking .first() without it picks a
        // hidden variant, and the click then retries for the full timeout against an element
        // that will never become visible.
        this.accountMenu = navRoot.locator("a.nav-link:visible").filter(
                new Locator.FilterOptions().setHasText("TPTRAC")).first();
        // Quoted text= is an EXACT match. It has to be: the logout confirmation reads
        // "Are you sure you want to Logout?", which a substring match would also hit —
        // clicking that heading does nothing and the flow stalls.
        this.logoutLink = page.locator("text='Logout' >> visible=true");
    }

    /** A routed tab, located by its href — the most stable handle these links have. */
    public Locator tabByHref(String href) {
        return navRoot.locator("a.nav-link[href='" + href + "']");
    }

    /** A tab located by its visible label. Needed for the dropdown parents, which have no href. */
    public Locator tab(String label) {
        return navRoot.locator("a.nav-link").filter(
                new Locator.FilterOptions().setHasText(label)).first();
    }

    @Step("Open the {label} tab")
    public void openTab(String label) {
        Locator target = tab(label);
        target.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, target);
    }

    @Step("Open the Vendor tab")
    public com.framework.pages.auditor.VendorManagementPage openVendor() {
        Locator vendor = tabByHref("/Member");
        vendor.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, vendor);
        return new com.framework.pages.auditor.VendorManagementPage(page).waitUntilLoaded();
    }

    /**
     * Opens Questionnaire → Questionnaire Library.
     *
     * Questionnaire is a dropdown parent with {@code href="#"}, so it cannot be reached by
     * href like the routed tabs: the parent is clicked to reveal the menu, then the entry is
     * chosen from it.
     */
    @Step("Open Questionnaire → Questionnaire Library")
    public com.framework.pages.auditor.QuestionnaireLibraryPage openQuestionnaireLibrary() {
        openQuestionnaireEntry("Questionnaire Library", "**/questionnaire-library**");
        return new com.framework.pages.auditor.QuestionnaireLibraryPage(page).waitUntilLoaded();
    }

    /**
     * Opens Questionnaire → Download Questions.
     *
     * The only supported way onto that screen: loading /questionnaire-download directly gives a
     * shell with an alert, no rows and no Export control.
     */
    @Step("Open Questionnaire → Download Questions")
    public com.framework.pages.auditor.DownloadQuestionsPage openDownloadQuestions() {
        openQuestionnaireEntry("Download Questions", "**/questionnaire-download**");
        return new com.framework.pages.auditor.DownloadQuestionsPage(page).waitUntilLoaded();
    }

    /**
     * Opens Assessment → Assessment Calendar.
     *
     * The route is spelled "Calender" by the application; waiting on the correct spelling times
     * out, so the glob below is deliberately the app's spelling.
     */
    @Step("Open Assessment → Assessment Calendar")
    public com.framework.pages.auditor.AssessmentCalendarPage openAssessmentCalendar() {
        openMenuEntry("Assessment", "Assessment Calendar", "**/ViewAssessmentCalen**");
        return new com.framework.pages.auditor.AssessmentCalendarPage(page).waitUntilLoaded();
    }

    /**
     * Opens Assessment → Assessment Review.
     *
     * The listing of assessments waiting on an auditor. Reuses the same two-step menu helper as
     * the Assessment Calendar, so the retry that makes dropdown navigation reliable exists once.
     */
    @Step("Open Assessment → Assessment Review")
    public com.framework.pages.auditor.AssessmentReviewPage openAssessmentReview() {
        openMenuEntry("Assessment", "Assessment Review", "**/Assessmentlist**");
        return new com.framework.pages.auditor.AssessmentReviewPage(page).waitUntilLoaded();
    }

    /**
     * Opens one entry of the Questionnaire dropdown and waits for its route.
     *
     * Shared by every Questionnaire destination so the retry below exists once.
     *
     * Retried because this is a TWO-STEP navigation and the first step can be swallowed: the
     * parent must be clicked to reveal the menu before the entry exists. If that click does not
     * register, the entry never appears — or appears and is clicked while the menu is still
     * animating — and the route simply never changes. Without a retry that surfaces 30 seconds
     * later as an unexplained navigation timeout.
     */
    private void openQuestionnaireEntry(String entryLabel, String urlGlob) {
        openMenuEntry("Questionnaire", entryLabel, urlGlob);
    }

    /** Generic two-step menu navigation, shared by every dropdown parent tab. */
    private void openMenuEntry(String parentTab, String entryLabel, String urlGlob) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                openTab(parentTab);

                // Scoped to the NAV BAR, not the page. Several screens carry a heading with the
                // same words as their menu entry — the Create Assessment Calendar page is
                // headed "Assessment Calendar" — and an unscoped .last() clicks that heading
                // instead of the menu item. The click then does nothing, the route never
                // changes, and every following test fails stranded on the wrong page.
                Locator inNav = navRoot.getByText(entryLabel,
                        new Locator.GetByTextOptions().setExact(true));
                Locator entry = inNav.count() > 0
                        ? inNav.last()
                        : page.getByText(entryLabel,
                                new Page.GetByTextOptions().setExact(true)).last();

                entry.waitFor(new Locator.WaitForOptions()
                        .setState(WaitForSelectorState.VISIBLE)
                        .setTimeout(8000));
                Interactions.click(page, entry);

                page.waitForURL(urlGlob, new Page.WaitForURLOptions().setTimeout(15000));
                return;

            } catch (com.microsoft.playwright.TimeoutError e) {
                if (attempt == 3) {
                    throw new IllegalStateException(
                            "Could not open " + parentTab + " → " + entryLabel + " after 3 "
                                    + "attempts. The application is still at: " + page.url(), e);
                }
            }
        }
    }

    @Step("Open the Users tab")
    public com.framework.pages.auditor.UserManagementPage openUsers() {
        Locator users = tabByHref("/User");
        users.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, users);
        return new com.framework.pages.auditor.UserManagementPage(page).waitUntilLoaded();
    }

    public boolean isDisplayed() {
        return navRoot.count() > 0 && tabByHref("/User").count() > 0;
    }

    /**
     * Opens the account menu and logs out, confirming the "Are you sure you want to Logout?"
     * prompt that follows.
     *
     * Note: the written test steps call this the "top left TPTrac icon", but in the live DOM
     * and in the supplied screenshots it is the "TPTRAC...." control at the top RIGHT of the
     * nav bar. This follows the application.
     */
    /**
     * Logs out: account menu -> Logout -> "Yes" on the Warning confirmation.
     *
     * The confirmation step is not optional and must be WAITED for. Checking whether the
     * Yes button exists immediately after clicking Logout always sees zero — the modal has
     * not rendered yet — so the confirmation gets skipped, the user is never logged out, and
     * the failure surfaces much later as "login page never appeared".
     */
    @Step("Log out")
    public void logout() {
        Interactions.click(page, accountMenu);

        logoutLink.first().waitFor(new Locator.WaitForOptions()
                .setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, logoutLink.first());

        confirmLogout();
    }

    /** Confirms the "Are you sure you want to Logout?" Warning modal by clicking Yes. */
    @Step("Confirm the logout warning")
    private void confirmLogout() {
        Locator yes = page.locator(".alrt-btn:visible")
                .filter(new Locator.FilterOptions().setHasText("Yes"));
        try {
            yes.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The logout confirmation ('Are you sure you want to Logout?') never appeared "
                            + "after clicking Logout, so the session was not ended.", e);
        }
        Interactions.click(page, yes.first());
    }
}
