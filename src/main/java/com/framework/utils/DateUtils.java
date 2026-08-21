package com.framework.utils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Dates in the format TPTrac uses on screen: {@code dd/MM/yyyy}.
 *
 * Everything here derives from {@link LocalDate#now()} at call time, so nothing is ever
 * hardcoded and a run in six months' time schedules against that day, not against a date baked
 * into the tests.
 */
public final class DateUtils {

    /** The application's display and input format, seen on every date field and grid cell. */
    public static final DateTimeFormatter UI_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private DateUtils() {
    }

    /** Today, as the application would show it. */
    public static String today() {
        return format(LocalDate.now());
    }

    /** Today plus a number of days — the assessment end date is today + 30. */
    public static String todayPlusDays(int days) {
        return format(LocalDate.now().plusDays(days));
    }

    public static String format(LocalDate date) {
        return date.format(UI_FORMAT);
    }

    /**
     * Parses a {@code dd/MM/yyyy} string.
     *
     * @return the date, or null when the text is not in that format — callers compare dates
     *         scraped from the grid, and a cell that is blank or differently formatted should
     *         produce a clear mismatch rather than an exception
     */
    public static LocalDate parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim(), UI_FORMAT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * Compares two rendered dates by VALUE rather than by string.
     *
     * The grid and the form both use dd/MM/yyyy, but comparing as text would fail on a stray
     * space or a single-digit day, so both sides are parsed first.
     */
    public static boolean isSameDate(String a, String b) {
        LocalDate left = parse(a);
        LocalDate right = parse(b);
        return left != null && left.equals(right);
    }

    /** The number of days between two rendered dates, or -1 when either cannot be parsed. */
    public static long daysBetween(String from, String to) {
        LocalDate start = parse(from);
        LocalDate end = parse(to);
        return start == null || end == null
                ? -1
                : java.time.temporal.ChronoUnit.DAYS.between(start, end);
    }
}
