package com.framework.base;

import com.framework.cleanup.DataCleanupManager;
import org.testng.ISuite;
import org.testng.ISuiteListener;

/**
 * Runs test-data cleanup once, before any test in the suite starts.
 *
 * Registered in {@code testng.xml}. Runs at suite level rather than per-class so it
 * executes exactly once even with {@code parallel="classes"} — a per-class hook would
 * have parallel threads deleting each other's data mid-run.
 */
public class CleanupListener implements ISuiteListener {

    @Override
    public void onStart(ISuite suite) {
        DataCleanupManager.cleanAll();
    }
}
