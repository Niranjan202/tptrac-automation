package com.framework.pages.auditor.components;

import com.framework.utils.Interactions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.WaitForSelectorState;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared handling for TPTrac's {@code ng-multiselect-dropdown} controls.
 *
 * The app uses this component everywhere — vendor deployment model, vendor type, department,
 * user role, framework name on the Upload screen — and it has several behaviours that are
 * easy to get wrong and expensive to debug. Keeping them in one place means each page object
 * gets them right for free rather than re-deriving them:
 *
 *   - Options live in a list that must be OPENED first, and single-select variants close
 *     themselves after a pick — so toggling unconditionally re-opens them, and the next
 *     control's "open" click then closes it instead.
 *   - The toggle click is sometimes swallowed while Angular settles, so opening retries.
 *   - Options must be matched in Java, never with a Playwright regex: hasText patterns are
 *     evaluated as JavaScript regexes, and {@code Pattern.quote} emits {@code \Q...\E},
 *     which JavaScript does not support — the option then looks absent while plainly listed.
 *   - Labels contain non-breaking spaces, which must be normalised before comparing.
 *   - Once several options are selected the control collapses its chips to "First x +2", so
 *     reading the button text cannot tell you what is selected — read the checkboxes.
 */
public final class MultiSelectDropdown {

    private static final String ITEM = "li.multiselect-item-checkbox";
    private static final String TOGGLE = ".dropdown-btn";

    private MultiSelectDropdown() {
    }

    /**
     * Opens the option list, or leaves it alone if already open.
     *
     * @param dropdown  the {@code ng-multiselect-dropdown} element
     * @param fieldName used in the error message when it will not open
     * @return the option items
     */
    public static Locator open(Locator dropdown, String fieldName) {
        Locator items = dropdown.locator(ITEM);
        Locator toggle = dropdown.locator(TOGGLE).first();

        for (int attempt = 1; attempt <= 3; attempt++) {
            if (isOpen(items)) {
                return items;
            }
            toggle.scrollIntoViewIfNeeded();
            // Through Interactions: a raw click fires before the spinner clears and is lost.
            Interactions.click(dropdown.page(), toggle);
            try {
                items.first().waitFor(new Locator.WaitForOptions()
                        .setState(WaitForSelectorState.VISIBLE)
                        .setTimeout(5000));
                return items;
            } catch (TimeoutError e) {
                // Toggle swallowed while Angular settled — try again.
            }
        }
        throw new IllegalStateException(
                "The " + fieldName + " dropdown did not open after 3 attempts — its options "
                        + "stayed hidden. Something is likely covering it, such as a leftover "
                        + "modal backdrop.");
    }

    /** Closes the option list only if it is actually open. */
    public static void close(Locator dropdown) {
        Locator items = dropdown.locator(ITEM);
        if (isOpen(items)) {
            Interactions.click(dropdown.page(), dropdown.locator(TOGGLE).first());
        }
    }

    /** Opens the list, clicks the named option, and closes it again. */
    public static void select(Locator dropdown, String option, String fieldName) {
        if (option == null || option.isBlank()) {
            return;
        }
        Locator items = open(dropdown, fieldName);

        Locator match = findOption(items, option);
        if (match == null) {
            close(dropdown);
            throw new IllegalStateException(
                    "'" + option + "' is not offered by the " + fieldName + " dropdown. "
                            + "Options available: " + items.allTextContents());
        }
        Interactions.click(dropdown.page(), match);
        close(dropdown);
    }

    /** Every option label the dropdown offers. */
    public static List<String> options(Locator dropdown, String fieldName) {
        Locator items = open(dropdown, fieldName);
        List<String> labels = items.allTextContents().stream()
                .map(MultiSelectDropdown::normalise)
                .filter(s -> !s.isEmpty())
                .toList();
        close(dropdown);
        return labels;
    }

    /**
     * The option labels currently ticked.
     *
     * The only reliable way to read a multi-select's state: its button collapses to
     * "First x +2" once more than one option is chosen, hiding the rest.
     */
    public static List<String> selectedOptions(Locator dropdown, String fieldName) {
        Locator items = open(dropdown, fieldName);
        List<String> selected = new ArrayList<>();

        int count = items.count();
        for (int i = 0; i < count; i++) {
            Locator item = items.nth(i);
            Locator checkbox = item.locator("input[type='checkbox']");
            if (checkbox.count() > 0 && checkbox.first().isChecked()) {
                selected.add(normalise(item.innerText()));
            }
        }
        close(dropdown);
        return selected;
    }

    /** The text shown on the control, e.g. {@code "Type A x +2"} or a placeholder. */
    public static String chipText(Locator dropdown) {
        Locator toggle = dropdown.locator(TOGGLE).first();
        return toggle.count() == 0 ? "" : normalise(toggle.innerText());
    }

    /**
     * Finds an option by exact visible text, comparing in Java.
     *
     * @return the matching item, or null when no option carries that text
     */
    public static Locator findOption(Locator items, String wanted) {
        String target = normalise(wanted);
        int count = items.count();
        for (int i = 0; i < count; i++) {
            if (normalise(items.nth(i).innerText()).equalsIgnoreCase(target)) {
                return items.nth(i);
            }
        }
        return null;
    }

    private static boolean isOpen(Locator items) {
        return items.count() > 0 && items.first().isVisible();
    }

    /** Collapses whitespace and converts non-breaking spaces, which these labels contain. */
    private static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }
}
