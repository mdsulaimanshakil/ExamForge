package com.examforge.analytics.query;

import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.GradingStatus;
import com.examforge.audit.AuditLog;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamStatus;
import com.examforge.notification.Notification;
import com.examforge.subject.Subject;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/** Read-only query repository backing {@link com.examforge.analytics.service.AnalyticsService}. */
@Repository
public class AnalyticsQueryRepository {

    private static final List<AttemptStatus> SUBMITTED_STATUSES =
            List.of(AttemptStatus.SUBMITTED, AttemptStatus.AUTO_SUBMITTED);

    private static final String DENSE_RANK_SQL = """
            SELECT student_id, DENSE_RANK() OVER (ORDER BY best_score DESC) AS dense_rank
            FROM (
                SELECT student_id, MAX(score) AS best_score
                FROM exam_attempts
                WHERE exam_id = :examId
                  AND grading_status = 'FINALIZED'
                  AND status IN ('SUBMITTED', 'AUTO_SUBMITTED')
                  AND score IS NOT NULL
                GROUP BY student_id
            ) ranked
            """;

    private final EntityManager entityManager;

    public AnalyticsQueryRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public List<ExamAttempt> findFinalizedAttemptsForExam(Long examId) {
        return entityManager
                .createQuery("""
                        SELECT a FROM ExamAttempt a
                        WHERE a.examId = :examId
                          AND a.gradingStatus = :gradingStatus
                          AND a.status IN :statuses
                        ORDER BY a.score DESC, a.submittedAt ASC
                        """, ExamAttempt.class)
                .setParameter("examId", examId)
                .setParameter("gradingStatus", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getResultList();
    }

    public long countAllNonVoidedAttemptsForExam(Long examId) {
        return entityManager
                .createQuery("""
                        SELECT COUNT(a) FROM ExamAttempt a
                        WHERE a.examId = :examId
                          AND a.status <> :voided
                        """, Long.class)
                .setParameter("examId", examId)
                .setParameter("voided", AttemptStatus.VOIDED)
                .getSingleResult();
    }

    public ParticipationStats getParticipationStats(Long examId) {
        long eligible = entityManager
                .createQuery("""
                        SELECT COUNT(u) FROM User u
                        WHERE u.role = :role AND u.status = :status
                        """, Long.class)
                .setParameter("role", Role.STUDENT)
                .setParameter("status", UserStatus.ACTIVE)
                .getSingleResult();

        List<Object[]> grouped = entityManager
                .createQuery("""
                        SELECT a.status, COUNT(a) FROM ExamAttempt a
                        WHERE a.examId = :examId
                        GROUP BY a.status
                        """, Object[].class)
                .setParameter("examId", examId)
                .getResultList();

        long submitted = 0;
        long autoSubmitted = 0;
        long inProgress = 0;
        for (Object[] row : grouped) {
            AttemptStatus status = (AttemptStatus) row[0];
            long count = ((Number) row[1]).longValue();
            if (status == AttemptStatus.SUBMITTED) {
                submitted = count;
            } else if (status == AttemptStatus.AUTO_SUBMITTED) {
                autoSubmitted = count;
            } else if (status == AttemptStatus.IN_PROGRESS) {
                inProgress = count;
            }
        }
        return new ParticipationStats(eligible, submitted, autoSubmitted, inProgress);
    }

    public List<ExamQuestion> findExamQuestions(Long examId) {
        return entityManager
                .createQuery("""
                        SELECT eq FROM ExamQuestion eq
                        WHERE eq.exam.id = :examId
                        ORDER BY eq.position ASC
                        """, ExamQuestion.class)
                .setParameter("examId", examId)
                .getResultList();
    }

    public List<AttemptAnswer> findAnswersForFinalizedAttempts(Long examId) {
        return entityManager
                .createQuery("""
                        SELECT ans FROM AttemptAnswer ans
                        JOIN ans.attempt att
                        WHERE att.examId = :examId
                          AND att.gradingStatus = :gradingStatus
                          AND att.status IN :statuses
                        """, AttemptAnswer.class)
                .setParameter("examId", examId)
                .setParameter("gradingStatus", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getResultList();
    }

    public Optional<User> findUserById(Long userId) {
        return Optional.ofNullable(entityManager.find(User.class, userId));
    }

    public Map<Long, User> findUsersByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery("SELECT u FROM User u WHERE u.id IN :ids", User.class)
                .setParameter("ids", ids)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    public Map<Long, Subject> findSubjectsByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery("SELECT s FROM Subject s WHERE s.id IN :ids", Subject.class)
                .setParameter("ids", ids)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(Subject::getId, Function.identity()));
    }

    public List<ExamAttempt> findStudentFinalizedAttempts(Long studentId) {
        return entityManager
                .createQuery("""
                        SELECT a FROM ExamAttempt a
                        WHERE a.studentId = :studentId
                          AND a.gradingStatus = :gradingStatus
                          AND a.status IN :statuses
                        ORDER BY a.submittedAt ASC
                        """, ExamAttempt.class)
                .setParameter("studentId", studentId)
                .setParameter("gradingStatus", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getResultList();
    }

    public Map<Long, Exam> findNonDeletedExamsByIds(Collection<Long> examIds) {
        if (examIds == null || examIds.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery("SELECT e FROM Exam e WHERE e.id IN :ids AND e.deletedAt IS NULL", Exam.class)
                .setParameter("ids", examIds)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(Exam::getId, Function.identity()));
    }

    @SuppressWarnings("unchecked")
    public RankResult findStudentDenseRank(Long examId, Long studentId) {
        List<Object[]> rows = entityManager
                .createNativeQuery(DENSE_RANK_SQL)
                .setParameter("examId", examId)
                .getResultList();
        int rankOutOf = rows.size();
        Integer rank = null;
        for (Object[] row : rows) {
            long rowStudentId = ((Number) row[0]).longValue();
            if (rowStudentId == studentId) {
                rank = ((Number) row[1]).intValue();
                break;
            }
        }
        return new RankResult(rank, rankOutOf);
    }

    public List<Exam> findNonDeletedExamsForSwitcher(Long teacherIdOrNull) {
        if (teacherIdOrNull == null) {
            return entityManager
                    .createQuery("SELECT e FROM Exam e WHERE e.deletedAt IS NULL ORDER BY e.createdAt DESC", Exam.class)
                    .getResultList();
        }
        return entityManager
                .createQuery("""
                        SELECT e FROM Exam e
                        WHERE e.createdBy = :teacherId AND e.deletedAt IS NULL
                        ORDER BY e.createdAt DESC
                        """, Exam.class)
                .setParameter("teacherId", teacherIdOrNull)
                .getResultList();
    }

    public Map<Role, Long> countUsersByRole() {
        List<Object[]> rows = entityManager
                .createQuery("SELECT u.role, COUNT(u) FROM User u GROUP BY u.role", Object[].class)
                .getResultList();
        Map<Role, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((Role) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    public long countLiveExams(Instant now) {
        return entityManager
                .createQuery("""
                        SELECT COUNT(e) FROM Exam e
                        WHERE e.deletedAt IS NULL
                          AND e.status = :published
                          AND e.windowStart IS NOT NULL
                          AND e.windowEnd IS NOT NULL
                          AND e.windowStart <= :now
                          AND e.windowEnd > :now
                        """, Long.class)
                .setParameter("published", ExamStatus.PUBLISHED)
                .setParameter("now", now)
                .getSingleResult();
    }

    public long countPendingReviewsAll() {
        return entityManager
                .createQuery("""
                        SELECT COUNT(a) FROM ExamAttempt a
                        WHERE a.gradingStatus = :pending
                          AND a.status IN :statuses
                        """, Long.class)
                .setParameter("pending", GradingStatus.PENDING_REVIEW)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getSingleResult();
    }

    public List<Boolean> findAllFinalizedPassedFlags() {
        return entityManager
                .createQuery("""
                        SELECT a.passed FROM ExamAttempt a
                        WHERE a.gradingStatus = :finalized
                          AND a.status IN :statuses
                        """, Boolean.class)
                .setParameter("finalized", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getResultList();
    }

    public List<Instant> findAttemptStartInstantsSince(Instant since) {
        return entityManager
                .createQuery("""
                        SELECT a.startedAt FROM ExamAttempt a
                        WHERE a.startedAt >= :since
                          AND a.status <> :voided
                        """, Instant.class)
                .setParameter("since", since)
                .setParameter("voided", AttemptStatus.VOIDED)
                .getResultList();
    }

    public List<AuditLog> findRecentAuditLogs(int limit) {
        return entityManager
                .createQuery("SELECT l FROM AuditLog l ORDER BY l.createdAt DESC", AuditLog.class)
                .setMaxResults(limit)
                .getResultList();
    }

    public long countQuestionsByCreator(Long teacherId) {
        return entityManager
                .createQuery(
                        "SELECT COUNT(q) FROM Question q WHERE q.createdBy = :teacherId AND q.deletedAt IS NULL",
                        Long.class)
                .setParameter("teacherId", teacherId)
                .getSingleResult();
    }

    public List<Exam> findTeacherExams(Long teacherId) {
        return entityManager
                .createQuery(
                        "SELECT e FROM Exam e WHERE e.createdBy = :teacherId AND e.deletedAt IS NULL ORDER BY e.windowStart ASC",
                        Exam.class)
                .setParameter("teacherId", teacherId)
                .getResultList();
    }

    public Map<Long, Long> countSubmittedByExamIds(Set<Long> examIds) {
        if (examIds == null || examIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = entityManager
                .createQuery("""
                        SELECT a.examId, COUNT(a) FROM ExamAttempt a
                        WHERE a.examId IN :examIds
                          AND a.status IN :statuses
                        GROUP BY a.examId
                        """, Object[].class)
                .setParameter("examIds", examIds)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getResultList();
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : rows) {
            result.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return result;
    }

    public List<ExamAttempt> findTeacherPendingReviewAttempts(Set<Long> teacherExamIds, int limit) {
        if (teacherExamIds == null || teacherExamIds.isEmpty()) {
            return List.of();
        }
        return entityManager
                .createQuery("""
                        SELECT a FROM ExamAttempt a
                        WHERE a.examId IN :examIds
                          AND a.gradingStatus = :pending
                          AND a.status IN :statuses
                        ORDER BY a.submittedAt ASC
                        """, ExamAttempt.class)
                .setParameter("examIds", teacherExamIds)
                .setParameter("pending", GradingStatus.PENDING_REVIEW)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .setMaxResults(limit)
                .getResultList();
    }

    public long countTeacherPendingReviewAttempts(Set<Long> teacherExamIds) {
        if (teacherExamIds == null || teacherExamIds.isEmpty()) {
            return 0L;
        }
        return entityManager
                .createQuery("""
                        SELECT COUNT(a) FROM ExamAttempt a
                        WHERE a.examId IN :examIds
                          AND a.gradingStatus = :pending
                          AND a.status IN :statuses
                        """, Long.class)
                .setParameter("examIds", teacherExamIds)
                .setParameter("pending", GradingStatus.PENDING_REVIEW)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .getSingleResult();
    }

    public List<BigDecimal> findTeacherFinalizedPercentagesSince(Set<Long> teacherExamIds, Instant since) {
        if (teacherExamIds == null || teacherExamIds.isEmpty()) {
            return List.of();
        }
        return entityManager
                .createQuery("""
                        SELECT a.percentage FROM ExamAttempt a
                        WHERE a.examId IN :examIds
                          AND a.gradingStatus = :finalized
                          AND a.status IN :statuses
                          AND a.submittedAt >= :since
                          AND a.percentage IS NOT NULL
                        """, BigDecimal.class)
                .setParameter("examIds", teacherExamIds)
                .setParameter("finalized", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .setParameter("since", since)
                .getResultList();
    }

    public List<ExamAttempt> findTeacherRecentFinalizedAttempts(Set<Long> teacherExamIds, int limit) {
        if (teacherExamIds == null || teacherExamIds.isEmpty()) {
            return List.of();
        }
        return entityManager
                .createQuery("""
                        SELECT a FROM ExamAttempt a
                        WHERE a.examId IN :examIds
                          AND a.gradingStatus = :finalized
                          AND a.status IN :statuses
                        ORDER BY a.submittedAt DESC
                        """, ExamAttempt.class)
                .setParameter("examIds", teacherExamIds)
                .setParameter("finalized", GradingStatus.FINALIZED)
                .setParameter("statuses", SUBMITTED_STATUSES)
                .setMaxResults(limit)
                .getResultList();
    }

    public Optional<ExamAttempt> findStudentInProgressAttempt(Long studentId) {
        List<ExamAttempt> results = entityManager
                .createQuery("""
                        SELECT a FROM ExamAttempt a
                        WHERE a.studentId = :studentId
                          AND a.status = :inProgress
                        ORDER BY a.startedAt DESC
                        """, ExamAttempt.class)
                .setParameter("studentId", studentId)
                .setParameter("inProgress", AttemptStatus.IN_PROGRESS)
                .setMaxResults(1)
                .getResultList();
        return results.stream().findFirst();
    }

    public Optional<Exam> findNextUpcomingPublishedExam(Instant now) {
        List<Exam> results = entityManager
                .createQuery("""
                        SELECT e FROM Exam e
                        WHERE e.deletedAt IS NULL
                          AND e.status = :published
                          AND e.windowStart IS NOT NULL
                          AND e.windowStart > :now
                        ORDER BY e.windowStart ASC
                        """, Exam.class)
                .setParameter("published", ExamStatus.PUBLISHED)
                .setParameter("now", now)
                .setMaxResults(1)
                .getResultList();
        return results.stream().findFirst();
    }

    public long countUnreadNotifications(Long studentId) {
        return entityManager
                .createQuery(
                        "SELECT COUNT(n) FROM Notification n WHERE n.recipientId = :studentId AND n.readAt IS NULL",
                        Long.class)
                .setParameter("studentId", studentId)
                .getSingleResult();
    }

    public List<Notification> findUnreadNotifications(Long studentId, int limit) {
        return entityManager
                .createQuery("""
                        SELECT n FROM Notification n
                        WHERE n.recipientId = :studentId AND n.readAt IS NULL
                        ORDER BY n.createdAt DESC
                        """, Notification.class)
                .setParameter("studentId", studentId)
                .setMaxResults(limit)
                .getResultList();
    }

    public record RankResult(Integer rank, int rankOutOf) {}
}
