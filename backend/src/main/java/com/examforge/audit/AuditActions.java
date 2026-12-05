package com.examforge.audit;

import java.util.List;

/** Canonical audit action constants used across domain modules and filters. */
public final class AuditActions {

    public static final String USER_LOGIN = "USER_LOGIN";
    public static final String LOGIN_LOCKED = "LOGIN_LOCKED";
    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_ROLE_CHANGED = "USER_ROLE_CHANGED";
    public static final String USER_STATUS_CHANGED = "USER_STATUS_CHANGED";
    public static final String USER_PASSWORD_RESET = "USER_PASSWORD_RESET";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String EXAM_PUBLISHED = "EXAM_PUBLISHED";
    public static final String EXAM_CANCELLED = "EXAM_CANCELLED";
    public static final String EXAM_ARCHIVED = "EXAM_ARCHIVED";
    public static final String EXAM_DUPLICATED = "EXAM_DUPLICATED";
    public static final String EXAM_CLOSED = "EXAM_CLOSED";
    public static final String ATTEMPT_SUBMITTED = "ATTEMPT_SUBMITTED";
    public static final String ATTEMPT_AUTO_SUBMITTED = "ATTEMPT_AUTO_SUBMITTED";
    public static final String RESULTS_PUBLISHED = "RESULTS_PUBLISHED";
    public static final String ANSWER_KEY_CORRECTED = "ANSWER_KEY_CORRECTED";
    public static final String ANSWER_KEY_REGRADED = "ATTEMPTS_REGRADED";
    public static final String RESULTS_EXPORTED = "RESULTS_EXPORTED";
    public static final String QUESTIONS_IMPORTED = "QUESTIONS_IMPORTED";

    public static final List<String> ALL = List.of(
            USER_LOGIN,
            LOGIN_LOCKED,
            USER_CREATED,
            USER_ROLE_CHANGED,
            USER_STATUS_CHANGED,
            USER_PASSWORD_RESET,
            PASSWORD_CHANGED,
            EXAM_PUBLISHED,
            EXAM_CANCELLED,
            EXAM_ARCHIVED,
            EXAM_DUPLICATED,
            EXAM_CLOSED,
            ATTEMPT_SUBMITTED,
            ATTEMPT_AUTO_SUBMITTED,
            RESULTS_PUBLISHED,
            ANSWER_KEY_CORRECTED,
            ANSWER_KEY_REGRADED,
            RESULTS_EXPORTED,
            QUESTIONS_IMPORTED);

    private AuditActions() {}
}

