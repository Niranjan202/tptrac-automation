package com.framework.base;

/**
 * Carries the identity of the vendor created by the first test to the Edit and View tests
 * that must act on THAT vendor and no other.
 *
 * WHY THIS EXISTS: a test that "finds a vendor to edit" by taking the first grid row will
 * happily edit a real vendor when its own creation failed — the suite then reports green
 * while proving nothing, and worse, modifies production-like data. Recording the created
 * identity here makes the dependency explicit: if nothing was recorded, the dependent tests
 * fail with a clear message instead of silently substituting someone else's record.
 *
 * Deliberately static: the Create, Edit and View tests are separate methods in one class,
 * sharing one browser, and the value must survive between them. It is reset at the start of
 * each creation so a re-run cannot inherit a stale identity from a previous run.
 */
public final class CreatedVendor {

    private static String name;
    private static String code;
    private static String deploymentModel;

    private CreatedVendor() {
    }

    /** Records the vendor just created. Call only after creation has been verified. */
    public static void record(String vendorName, String vendorCode, String model) {
        name = vendorName;
        code = vendorCode;
        deploymentModel = model;
    }

    /** Clears any previously recorded identity, so a stale value cannot be mistaken for fresh. */
    public static void reset() {
        name = null;
        code = null;
        deploymentModel = null;
    }

    public static boolean isRecorded() {
        return name != null && !name.isBlank();
    }

    /**
     * The created vendor's name.
     *
     * @throws IllegalStateException when no vendor was recorded — the caller must not fall
     *         back to an arbitrary existing vendor
     */
    public static String name() {
        if (!isRecorded()) {
            throw new IllegalStateException(
                    "No vendor identity was recorded. The creation test must run first and "
                            + "succeed; this test must NOT fall back to an existing vendor.");
        }
        return name;
    }

    public static String code() {
        return code;
    }

    public static String deploymentModel() {
        return deploymentModel;
    }

    /** Records the code separately, once an edit has set it. */
    public static void recordCode(String vendorCode) {
        code = vendorCode;
    }
}
