package com.framework.utils;

/**
 * Thrown when TPTrac shows "Invalid session, please re-login." during a test.
 *
 * This is deliberately a distinct type rather than a plain assertion failure: it means the
 * environment dropped the session, not that the application misbehaved. {@code RetryAnalyzer}
 * keys off it to re-run the affected test from a fresh login, so an expired session costs a
 * retry instead of a false failure — while a real assertion failure is never retried.
 */
public class SessionExpiredException extends RuntimeException {

    public SessionExpiredException(String message) {
        super(message);
    }
}
