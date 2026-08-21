package com.framework.base;

import com.framework.utils.SessionExpiredException;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/**
 * Re-runs a test that failed because TPTrac dropped the session.
 *
 * Because {@code BaseTest} opens a fresh browser and logs in inside {@code @BeforeMethod},
 * a retry IS a re-login: the retried attempt starts from a clean context with a new session.
 * That is what lets the remaining tests carry on after an "Invalid session, please re-login."
 *
 * Only session failures are retried. An assertion failure means the application did
 * something wrong, and re-running it would merely hide a real defect behind a green run.
 */
public class RetryAnalyzer implements IRetryAnalyzer {

    /** Two extra attempts is enough for a transient session drop without masking a real fault. */
    private static final int MAX_RETRIES = 2;

    private int attempts = 0;

    @Override
    public boolean retry(ITestResult result) {
        if (!isSessionFailure(result.getThrowable())) {
            return false;
        }
        if (attempts >= MAX_RETRIES) {
            return false;
        }
        attempts++;
        System.out.printf("[retry] %s hit an expired session; re-logging in and retrying (%d/%d)%n",
                result.getName(), attempts, MAX_RETRIES);
        return true;
    }

    /** Walks the cause chain — Playwright and TestNG both wrap thrown exceptions. */
    private boolean isSessionFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SessionExpiredException) {
                return true;
            }
            String message = t.getMessage();
            if (message != null && message.contains("Invalid session")) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
