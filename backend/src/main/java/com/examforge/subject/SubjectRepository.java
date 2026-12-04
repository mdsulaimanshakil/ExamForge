package com.examforge.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    Optional<Subject> findByIdAndDeletedAtIsNull(Long id);

    Optional<Subject> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);

    List<Subject> findAllByDeletedAtIsNullOrderByCodeAsc();

    @Query("""
            SELECT s FROM Subject s
            WHERE s.deletedAt IS NULL
              AND (:q IS NULL OR :q = ''
                   OR lower(s.code) LIKE lower(concat('%', :q, '%'))
                   OR lower(s.name) LIKE lower(concat('%', :q, '%')))
            """)
    Page<Subject> searchActive(@Param("q") String q, Pageable pageable);

    @Query("SELECT count(q) FROM Question q WHERE q.subjectId = :subjectId AND q.deletedAt IS NULL")
    long countActiveQuestions(@Param("subjectId") Long subjectId);

    @Query("SELECT count(e) > 0 FROM Exam e WHERE e.subjectId = :subjectId AND e.deletedAt IS NULL")
    boolean existsActiveExamForSubject(@Param("subjectId") Long subjectId);
}
