package com.examforge.subject;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TagRepository extends JpaRepository<Tag, Long> {

    Optional<Tag> findByNameIgnoreCase(String name);

    List<Tag> findTop20ByOrderByNameAsc();

    List<Tag> findTop20ByNameContainingIgnoreCaseOrderByNameAsc(String q);
}
