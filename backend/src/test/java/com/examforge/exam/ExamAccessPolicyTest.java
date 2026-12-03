package com.examforge.exam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.security.AuthenticatedUser;
import com.examforge.user.Role;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ExamAccessPolicyTest {

    private final ExamRepository examRepository = mock(ExamRepository.class);
    private final ExamAccessPolicy policy = new DefaultExamAccessPolicy(examRepository);

    @Test
    void ownerTeacherIsAllowed() {
        Exam exam = new Exam("Midterm", "Desc", "Instr", 1L, 10L);
        when(examRepository.findByIdAndDeletedAtIsNull(55L)).thenReturn(Optional.of(exam));

        Exam loaded = policy.loadManageable(55L, new AuthenticatedUser(10L, "owner@examforge.local", Role.TEACHER));

        assertThat(loaded).isSameAs(exam);
    }

    @Test
    void adminIsAllowedForAnyTeacherExam() {
        Exam exam = new Exam("Midterm", "Desc", "Instr", 1L, 10L);
        when(examRepository.findByIdAndDeletedAtIsNull(55L)).thenReturn(Optional.of(exam));

        Exam loaded = policy.loadManageable(55L, new AuthenticatedUser(1L, "admin@examforge.local", Role.ADMIN));

        assertThat(loaded).isSameAs(exam);
    }

    @Test
    void otherTeacherIsForbidden403() {
        Exam exam = new Exam("Midterm", "Desc", "Instr", 1L, 10L);
        when(examRepository.findByIdAndDeletedAtIsNull(55L)).thenReturn(Optional.of(exam));

        var otherTeacher = new AuthenticatedUser(99L, "other@examforge.local", Role.TEACHER);
        assertThatThrownBy(() -> policy.loadManageable(55L, otherTeacher)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void missingOrDeletedExamThrowsNotFound404() {
        when(examRepository.findByIdAndDeletedAtIsNull(404L)).thenReturn(Optional.empty());

        var admin = new AuthenticatedUser(1L, "admin@examforge.local", Role.ADMIN);
        assertThatThrownBy(() -> policy.loadManageable(404L, admin)).isInstanceOf(NotFoundException.class);
    }
}
