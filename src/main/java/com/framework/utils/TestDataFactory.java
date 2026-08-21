package com.framework.utils;

import java.util.Locale;

/**
 * Single source of truth for the names automation gives to records it creates.
 *
 * Every value produced here starts with the automation prefix (default {@code AUTO_}).
 * That prefix is the contract the cleanup layer relies on: cleanup deletes rows whose
 * name/email/code starts with it, and nothing else. Two rules follow from that:
 *
 *   1. Never create a record with a name that does not come from this class, or
 *      cleanup will leave it behind and the next run will hit a duplicate.
 *   2. Never give a real/manual record a name starting with the prefix.
 *
 * Names are deterministic, not random — {@code vendorName("CreateValid")} returns the
 * same string on every run. Combined with pre-run cleanup that means the same test data
 * is reusable indefinitely without manually creating new data each execution.
 */
public final class TestDataFactory {

    private TestDataFactory() {
    }

    /** e.g. {@code AUTO_} — configurable via {@code -Dautomation.prefix} or AUTOMATION_PREFIX. */
    public static String prefix() {
        return ConfigReader.getAutomationPrefix();
    }

    /**
     * Builds a deterministic, prefix-scoped name.
     *
     * @param entity   the record type, e.g. "Vendor", "User", "Department"
     * @param scenario what the record is for, e.g. "CreateValid", "DuplicateCheck"
     * @return e.g. {@code AUTO_Vendor_CreateValid}
     */
    public static String name(String entity, String scenario) {
        requireText(entity, "entity");
        requireText(scenario, "scenario");
        return prefix() + entity.trim() + "_" + scenario.trim();
    }

    /** Convenience overload for entities that only need one record, e.g. {@code AUTO_Vendor}. */
    public static String name(String entity) {
        requireText(entity, "entity");
        return prefix() + entity.trim();
    }

    /**
     * A prefix-scoped email on a domain that cannot receive real mail, so a stray
     * record can never trigger a notification to an actual person.
     *
     * @return e.g. {@code auto_user_createvalid@automation.invalid}
     */
    public static String email(String entity, String scenario) {
        return (name(entity, scenario) + "@" + ConfigReader.getAutomationEmailDomain())
                .toLowerCase(Locale.ROOT);
    }

    /**
     * True if the value looks like something automation created. Use this before any
     * destructive action driven from data read out of the application or database.
     */
    public static boolean isAutomationData(String value) {
        return value != null && value.trim().startsWith(prefix());
    }

    /**
     * Guard for delete flows. Throws rather than deleting a record automation did not create.
     */
    public static void assertAutomationData(String value) {
        if (!isAutomationData(value)) {
            throw new IllegalArgumentException(
                    "Refusing to delete '" + value + "': it does not start with the automation prefix '"
                            + prefix() + "'. Only automation-created data may be deleted.");
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
