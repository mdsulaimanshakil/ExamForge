package com.examforge.question.spec;

import com.examforge.question.Question;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Tag;
import com.examforge.user.Role;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class QuestionSpecifications {

    private QuestionSpecifications() {}

    public static Specification<Question> matches(QuestionFilter filter, AuthenticatedUser currentUser) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            boolean showDeleted = filter != null && Boolean.TRUE.equals(filter.deleted());
            if (showDeleted) {
                predicates.add(cb.isNotNull(root.get("deletedAt")));
                if (currentUser.role() != Role.ADMIN) {
                    predicates.add(cb.equal(root.get("createdBy"), currentUser.id()));
                }
            } else {
                predicates.add(cb.isNull(root.get("deletedAt")));
            }

            if (filter != null) {
                if (filter.q() != null && !filter.q().isBlank()) {
                    String pattern = "%" + filter.q().trim().toLowerCase(Locale.ROOT) + "%";
                    predicates.add(cb.like(cb.lower(root.get("stem")), pattern));
                }
                if (filter.subjectId() != null) {
                    predicates.add(cb.equal(root.get("subjectId"), filter.subjectId()));
                }
                if (filter.topicId() != null) {
                    predicates.add(cb.equal(root.get("topicId"), filter.topicId()));
                }
                if (filter.type() != null) {
                    predicates.add(cb.equal(root.get("type"), filter.type()));
                }
                if (filter.difficulty() != null) {
                    predicates.add(cb.equal(root.get("difficulty"), filter.difficulty()));
                }
                if (filter.tag() != null && !filter.tag().isBlank()) {
                    Join<Question, Tag> tagJoin = root.join("tags", JoinType.INNER);
                    query.distinct(true);
                    predicates.add(cb.equal(
                            cb.lower(tagJoin.get("name")), filter.tag().trim().toLowerCase(Locale.ROOT)));
                }
                if (Boolean.TRUE.equals(filter.mine())) {
                    predicates.add(cb.equal(root.get("createdBy"), currentUser.id()));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
