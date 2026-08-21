package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import io.qameta.allure.Step;

import java.util.ArrayList;
import java.util.List;

/**
 * The template "View" modal on the Questionnaire Templates screen.
 *
 * Locators verified against the live DOM. Root is {@code #viewModal}, heading
 * "Questionnaire Template".
 *
 * The body is an ACCORDION, one card per section: the card header carries the section name and
 * the collapsed card body holds that section's questions, each in a {@code div.wraptext}.
 * Questions of a collapsed section are present in the DOM but hidden, which is why
 * {@link #getQuestionsInSection(String)} expands the card first — reading without expanding
 * would silently return text the user cannot see.
 */
public class ViewTemplateDialog {

    public static final String TITLE = "Questionnaire Template";

    private final Page page;
    private final Locator root;
    private final Locator sectionCards;
    private final Locator searchInput;
    private final Locator sectionFilter;
    private final Locator closeIcon;

    public ViewTemplateDialog(Page page) {
        this.page = page;
        this.root = page.locator("#viewModal");
        this.sectionCards = root.locator("#faq .card");
        this.searchInput = root.locator("input.searchTextView");
        this.sectionFilter =
                root.locator("ng-multiselect-dropdown#viewTemplateSelectedSection");
        this.closeIcon = root.locator("button.close").first();
    }

    // ------------------------------------------------------------------
    // State
    // ------------------------------------------------------------------

    @Step("Wait for the View Template dialog")
    public ViewTemplateDialog waitUntilVisible() {
        root.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
        // Angular fills the accordion after the modal is shown, so waiting on the modal alone
        // returns an empty dialog. Poll for the first card instead.
        for (int i = 0; i < 40 && sectionCards.count() == 0; i++) {
            page.waitForTimeout(250);
        }
        return this;
    }

    public boolean isVisible() {
        return root.count() > 0 && root.first().isVisible();
    }

    public String getTitle() {
        if (!isVisible()) {
            return "";
        }
        Locator header = root.locator(".modal-header").first();
        return header.count() == 0 ? "" : header.innerText().replaceAll("\\s+", " ").trim();
    }

    /** The section names the accordion lists, in display order. */
    public List<String> getSectionNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < sectionCards.count(); i++) {
            names.add(sectionNameOf(i));
        }
        return names;
    }

    /** How many section cards the template holds. */
    public int getSectionCount() {
        return sectionCards.count();
    }

    /**
     * The questions filed under a section, expanding its card first.
     *
     * @return the questions, or an empty list when the section is not in this template
     */
    public List<String> getQuestionsInSection(String sectionName) {
        int index = indexOfSection(sectionName);
        if (index < 0) {
            return List.of();
        }
        expand(index);
        return sectionCards.nth(index).locator(".card-body div.wraptext")
                .allTextContents().stream()
                .map(ViewTemplateDialog::normalise)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** Every question in the template, across all sections. */
    public List<String> getAllQuestions() {
        List<String> all = new ArrayList<>();
        for (String section : getSectionNames()) {
            all.addAll(getQuestionsInSection(section));
        }
        return all;
    }

    public boolean hasQuestionInSection(String sectionName, String question) {
        String target = normalise(question);
        return getQuestionsInSection(sectionName).stream()
                .anyMatch(q -> normalise(q).equalsIgnoreCase(target));
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    @Step("Search inside the View dialog for: {term}")
    public ViewTemplateDialog search(String term) {
        Interactions.fill(page, searchInput, term);
        searchInput.first().press("Enter");
        page.waitForTimeout(1500);
        return this;
    }

    public List<String> getSectionFilterOptions() {
        return MultiSelectDropdown.options(sectionFilter.first(), "Section");
    }

    @Step("Close the View Template dialog")
    public void close() {
        Interactions.clickIfActionable(page, closeIcon, 5000);
        try {
            root.waitFor(new Locator.WaitForOptions()
                    .setState(WaitForSelectorState.HIDDEN)
                    .setTimeout(10000));
        } catch (com.microsoft.playwright.TimeoutError e) {
            throw new IllegalStateException(
                    "The View Template dialog did not close. Its backdrop will block the next "
                            + "action, so this is reported here rather than as a later, "
                            + "unrelated click failure.", e);
        }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    private String sectionNameOf(int index) {
        // The header row is "<n> | <section name> | | | ", so the name is the second cell.
        Locator cells = sectionCards.nth(index).locator(".card-header td");
        return cells.count() < 2 ? "" : normalise(cells.nth(1).textContent());
    }

    private int indexOfSection(String sectionName) {
        String target = normalise(sectionName);
        for (int i = 0; i < sectionCards.count(); i++) {
            if (sectionNameOf(i).equalsIgnoreCase(target)) {
                return i;
            }
        }
        return -1;
    }

    /** Expands a card unless it is already open. Clicking an open card would collapse it. */
    private void expand(int index) {
        Locator body = sectionCards.nth(index).locator(".collapse").first();
        if (body.count() > 0 && body.isVisible()) {
            return;
        }
        Interactions.clickIfActionable(page,
                sectionCards.nth(index).locator(".card-header a").first(), 8000);
        for (int i = 0; i < 20; i++) {
            if (body.count() > 0 && body.isVisible()) {
                return;
            }
            page.waitForTimeout(250);
        }
    }

    private static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }
}
