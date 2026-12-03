package com.examforge.notification;

import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDispatchRepository extends JpaRepository<NotificationDispatch, Long> {

    boolean existsByExamIdAndKind(Long examId, String kind);
}
