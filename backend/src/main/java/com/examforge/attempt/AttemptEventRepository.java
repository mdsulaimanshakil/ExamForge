package com.examforge.attempt;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttemptEventRepository extends JpaRepository<AttemptEvent, Long> {

    List<AttemptEvent> findByAttemptIdOrderByOccurredAtAsc(Long attemptId);
}
