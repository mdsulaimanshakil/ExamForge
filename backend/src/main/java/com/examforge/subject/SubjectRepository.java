package com.examforge.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    Optional<Subject> findByIdAndDeletedAtIsNull(Long id);

    Optional<Subject> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);

    List<Subject> findAllByDeletedAtIsNullOrderByCodeAsc();
}
