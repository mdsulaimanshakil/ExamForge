package com.examforge.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TopicRepository extends JpaRepository<Topic, Long> {

    List<Topic> findBySubjectIdOrderByNameAsc(Long subjectId);

    Optional<Topic> findBySubjectIdAndNameIgnoreCase(Long subjectId, String name);

    long countBySubjectId(Long subjectId);

    @Query("SELECT count(q) FROM Question q WHERE q.topicId = :topicId AND q.deletedAt IS NULL")
    long countActiveQuestions(@Param("topicId") Long topicId);
}
