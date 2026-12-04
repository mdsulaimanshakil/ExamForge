package com.examforge.result;

/** Module-local RFC 9457 error codes for result grading and publication. */
public final class ResultErrorCodes {

    public static final String RESULTS_NOT_READY = "RESULTS_NOT_READY";
    public static final String PENDING_REVIEWS_EXIST = "PENDING_REVIEWS_EXIST";
    public static final String NOT_SHORT_ANSWER = "NOT_SHORT_ANSWER";
    public static final String INVALID_AWARDED_MARKS = "INVALID_AWARDED_MARKS";

    private ResultErrorCodes() {}
}
