package com.examforge.exam;

import com.examforge.security.AuthenticatedUser;

/** Enforces ownership/admin access on exam management operations. */
public interface ExamAccessPolicy {

    /**
     * Loads the non-deleted exam and asserts that {@code user} is an admin or the exam's creator.
     *
     * @throws com.examforge.common.exception.NotFoundException if missing or soft-deleted
     * @throws com.examforge.common.exception.ForbiddenException if caller is neither owner nor ADMIN
     */
    Exam loadManageable(Long examId, AuthenticatedUser user);
}
