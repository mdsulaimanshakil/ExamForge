package com.examforge.exam;

import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.security.AuthenticatedUser;
import com.examforge.user.Role;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DefaultExamAccessPolicy implements ExamAccessPolicy {

    private final ExamRepository examRepository;

    public DefaultExamAccessPolicy(ExamRepository examRepository) {
        this.examRepository = examRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Exam loadManageable(Long examId, AuthenticatedUser user) {
        Exam exam = examRepository
                .findByIdAndDeletedAtIsNull(examId)
                .orElseThrow(() -> NotFoundException.of("Exam", examId));
        if (user.role() != Role.ADMIN && !exam.getCreatedBy().equals(user.id())) {
            throw new ForbiddenException("You do not have permission to manage this exam.");
        }
        return exam;
    }
}
