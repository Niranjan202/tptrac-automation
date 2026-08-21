package com.framework.pages.auditor;

/**
 * The tabs on the Upload screen.
 *
 * Each tab is its own Angular route with the same layout: a file input, a primary submit
 * button, Cancel, a Download Template File link and a grid of previous uploads. Only the
 * label, the route and the submit button's wording differ — and the wording is never used
 * for locating, because every tab's submit button carries {@code .btn-primary}.
 *
 * Routes are recorded where they have been confirmed against the live application. Where
 * one is unknown the tab is still usable: {@link UploadPage} selects tabs by their visible
 * label, and only skips the URL assertion.
 */
public enum UploadTab {

    /** Has an extra mandatory "Framework Name" dropdown that the other tabs lack. */
    FRAMEWORK("Framework", "/FrameworkUpload"),

    FRAMEWORK_QUESTIONS("Framework-Questions", null),

    VENDOR("Vendor", null),

    ASSESSMENT_QUESTIONNAIRE("Assessment Questionnaire", null),

    /** The simplest tab: the file is its only mandatory field. */
    RISK_TEMPLATE_QUESTIONNAIRE("Risk Template Questionnaire", "/riskRatingUpload");

    private final String label;
    private final String route;

    UploadTab(String label, String route) {
        this.label = label;
        this.route = route;
    }

    /** The tab's visible text, which is how it is located. */
    public String label() {
        return label;
    }

    /** The tab's route, or null when it has not been confirmed yet. */
    public String route() {
        return route;
    }

    public boolean hasKnownRoute() {
        return route != null && !route.isBlank();
    }
}
