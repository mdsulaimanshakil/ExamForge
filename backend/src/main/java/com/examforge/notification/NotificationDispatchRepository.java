package com.examforge.notification;

import com.examforge.exam.Exam;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationDispatchRepository extends JpaRepository<NotificationDispatch, Long> {

    boolean existsByExamIdAndKind(Long examId, String kind);

    @Query("""
            SELECT e FROM Exam e
            WHERE e.status = com.examforge.exam.ExamStatus.PUBLISHED
              AND e.deletedAt IS NULL
              AND e.windowStart IS NOT NULL
              AND e.windowStart > :now
              AND e.windowStart <= :cutoff
            """)
    List<Exam> findUpcomingPublishedExams(@Param("now") Instant now, @Param("cutoff") Instant cutoff);
}
