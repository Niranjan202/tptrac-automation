package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.List;

/**
 * The "Add User" modal on the User Management page.
 *
 * Locators come from the live DOM. The modal has a stable id, {@code #adAuthentication},
 * which matters: the page holds several hidden modals, so an unscoped ".modal" would pick
 * the wrong one.
 *
 * Inputs are addressed by Angular's {@code formcontrolname} — {@code UserName}, {@code emailID},
 * {@code contactNo}, {@code uRole} — which is far more stable than position or placeholder.
 *
 * User Role is NOT a &lt;select&gt;. It is an {@code ng-multiselect-dropdown}: a button showing
 * the current value ("Role" when empty) that expands a checkbox list. Playwright's
 * selectOption() does not work on it; a role is chosen by opening the list and clicking the
 * matching item.
 */
public class AddUserDialog {

    /** Field labels, exactly as rendered (the required asterisk is a separate <sup>). */
    public static final String LABEL_USER_ID = "User ID";
    public static final String LABEL_EMAIL_ID = "Email ID";
    public static final String LABEL_CONTACT_NUMBER = "Contact Number";
    public static final String LABEL_USER_ROLE = "User Role";
    public static final String TITLE = "Add User";

    /** Placeholder shown by the role dropdown before anything is chosen. */
    private static final String ROLE_PLACEHOLDER = "Role";

    private final Page page;
    private final Locator root;
    private final Locator title;
    private final Locator userIdInput;
    private final Locator emailInput;
    private final Locator contactInput;
    private final Locator roleDropdown;
    private final Locator roleDropdownButton;
    private final Locator roleOptionList;
    private final Locator addButton;
    private final Locator cancelButton;
    private final Locator closeIcon;

    public AddUserDialog(Page page) {
        this.page = page;
        this.root = page.locator("#adAuthentication");
        this.title = root.locator(".modal-title");

        this.userIdInput = root.locator("input[formcontrolname='UserName']");
        this.emailInput = root.locator("input[formcontrolname='emailID']");
        this.contactInput = root.locator("input[formcontrolname='contactNo']");

        this.roleDropdown = root.locator("ng-multiselect-dropdown[formcontrolname='uRole']");
        this.roleDropdownButton = roleDropdown.locator(".dropdown-btn");
        this.roleOptionList = roleDropdown.locator("li.multiselect-item-checkbox");

        this.addButton = root.locator("button.modalbutton");
        // The modal holds TWO .modalbuttoncancel buttons: the visible "Cancel" and a hidden
        // #dataDismiss "OK". Matching on the label picks the right one; class alone is a
        // strict-mode violation.
        this.cancelButton = root.locator("button.modalbuttoncancel")
                .filter(new Locator.FilterOptions().setHasText("Cancel"));
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the Add User dialog")
    public AddUserDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        userIdInput.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    /** The modal heading — used to confirm the right window opened. */
    public String getTitle() {
        return title.textContent().trim();
    }

    /** True when a field label is rendered in the dialog. */
    public boolean hasLabel(String label) {
        return root.locator("label.dashboardformlabel").filter(
                new Locator.FilterOptions().setHasText(label)).count() > 0;
    }

    /** Every field label in the dialog, asterisks stripped. */
    public List<String> getFieldLabels() {
        return root.locator("label.dashboardformlabel").allTextContents().stream()
                .map(s -> s.replace("*", "").trim())
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /**
     * True when User Role is a dropdown control.
     *
     * It is an ng-multiselect-dropdown rather than a native &lt;select&gt;, so this checks for
     * the component and its expandable list rather than for a select tag.
     */
    public boolean isUserRoleADropdown() {
        return roleDropdown.count() > 0 && roleDropdownButton.count() > 0;
    }

    /** The value currently shown on the role control ("Role" when nothing is selected). */
    public String getSelectedRole() {
        return roleDropdownButton.textContent().trim();
    }

    /** Visible role names offered by the dropdown. Opens the list if it is closed. */
    public List<String> getUserRoleOptions() {
        openRoleDropdown();
        List<String> options = roleOptionList.allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        closeRoleDropdown();
        return options;
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Enter User ID: {userId}")
    public AddUserDialog enterUserId(String userId) {
        Interactions.fill(page, userIdInput, userId);
        return this;
    }

    @Step("Enter Email ID: {email}")
    public AddUserDialog enterEmail(String email) {
        Interactions.fill(page, emailInput, email);
        return this;
    }

    @Step("Enter Contact Number: {contact}")
    public AddUserDialog enterContactNumber(String contact) {
        Interactions.fill(page, contactInput, contact);
        return this;
    }

    @Step("Select User Role: {role}")
    public AddUserDialog selectUserRole(String role) {
        openRoleDropdown();
        Locator option = roleOptionList.filter(new Locator.FilterOptions().setHasText(role)).first();
        option.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        Interactions.click(page, option);
        // Single-select behaviour: the list stays open after a click, so close it explicitly
        // or it covers the Add button beneath.
        closeRoleDropdown();
        return this;
    }

    private void openRoleDropdown() {
        if (roleOptionList.count() == 0 || !roleOptionList.first().isVisible()) {
            Interactions.click(page, roleDropdownButton);
            roleOptionList.first().waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.VISIBLE));
        }
    }

    private void closeRoleDropdown() {
        if (roleOptionList.count() > 0 && roleOptionList.first().isVisible()) {
            Interactions.click(page, roleDropdownButton);
        }
    }

    /** Fills every field without submitting, so a negative test can inspect the form first. */
    @Step("Fill the Add User form")
    public AddUserDialog fill(String userId, String email, String contact, String role) {
        enterUserId(userId);
        enterEmail(email);
        enterContactNumber(contact);
        selectUserRole(role);
        return this;
    }

    @Step("Click Add")
    public void submit() {
        Interactions.click(page, addButton);
    }

    /**
     * Clicks the commit button once the application will actually accept it.
     *
     * The application disables this button while it validates the form, and a click in
     * that window does nothing at all - no error, no popup, no record. Only the happy
     * path waits: submit() above stays a plain click because the negative tests submit
     * invalid forms through it and assert the refusal.
     */
    @Step("Click Add and expect it to be accepted")
    public void submitExpectingSuccess() {
        Interactions.clickWhenEnabled(page, addButton, "Add (new user)");
    }

    /** Fills and submits in one call — the happy path. */
    @Step("Add user {userId}")
    public void addUser(String userId, String email, String contact, String role) {
        fill(userId, email, contact, role);
        submitExpectingSuccess();
    }

    @Step("Cancel the Add User dialog")
    public void cancel() {
        Interactions.click(page, cancelButton);
        waitUntilClosed();
    }

    @Step("Close the Add User dialog with the X icon")
    public void close() {
        Interactions.click(page, closeIcon);
        waitUntilClosed();
    }

    @Step("Wait for the Add User dialog to close")
    public AddUserDialog waitUntilClosed() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.HIDDEN));
        return this;
    }

    /** The shared success/failure popup the app raises on submit. */
    public AlertDialog alert() {
        return new AlertDialog(page).waitUntilVisible();
    }

    /** True when an alert popup is currently on screen, without waiting for one. */
    public boolean isAlertShowing() {
        Locator alert = page.locator(".error-container");
        return alert.count() > 0 && alert.first().isVisible();
    }

    /**
     * Inline per-field validation messages, if the app renders any. Angular marks invalid
     * controls with .ng-invalid once touched, which is the signal used here alongside any
     * visible message text.
     */
    public List<String> getInlineValidationMessages() {
        return root.locator(".invalid-feedback, .error-msg, .text-danger, .validation-error")
                .allTextContents().stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** True when any required control in the form is in Angular's invalid state. */
    public boolean hasInvalidFields() {
        return root.locator("input.ng-invalid, ng-multiselect-dropdown.ng-invalid").count() > 0;
    }
}
