package com.examforge.attempt.activity;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Repository for append-only attempt activity signal events. */
public interface AttemptActivityEventRepository extends JpaRepository<AttemptActivityEvent, Long> {

    long countByAttemptId(Long attemptId);

    List<AttemptActivityEvent> findByAttemptIdOrderByServerReceivedAtAscIdAsc(Long attemptId);

    @Query("SELECT e.attemptId, COUNT(e) FROM AttemptActivityEvent e "
            + "WHERE e.attemptId IN :attemptIds AND e.eventType = :eventType GROUP BY e.attemptId")
    List<Object[]> countByAttemptIdsAndEventType(
            @Param("attemptIds") Collection<Long> attemptIds, @Param("eventType") AttemptActivityEventType eventType);
}

