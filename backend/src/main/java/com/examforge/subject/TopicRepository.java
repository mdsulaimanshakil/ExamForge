package com.examforge.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TopicRepository extends JpaRepository<Topic, Long> {

    List<Topic> findBySubjectIdOrderByNameAsc(Long subjectId);

    Optional<Topic> findBySubjectIdAndNameIgnoreCase(Long subjectId, String name);
}
