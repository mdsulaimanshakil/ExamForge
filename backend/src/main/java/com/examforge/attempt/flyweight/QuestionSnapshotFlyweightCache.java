package com.examforge.attempt.flyweight;

import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.grading.QuestionSnapshot;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * GoF Flyweight Factory &amp; bounded cache for immutable {@link PublishedExamPaperFlyweight}
 * instances so concurrent students taking the same published exam share one in-memory snapshot map.
 */
@Component
public class QuestionSnapshotFlyweightCache {

    private static final int MAX_ENTRIES = 256;

    private final ExamQuestionRepository examQuestionRepository;
    private final ConcurrentHashMap<String, PublishedExamPaperFlyweight> cache = new ConcurrentHashMap<>();

    public QuestionSnapshotFlyweightCache(ExamQuestionRepository examQuestionRepository) {
        this.examQuestionRepository = examQuestionRepository;
    }

    public PublishedExamPaperFlyweight getOrLoad(Exam exam) {
        String key = cacheKey(exam.getId(), exam.getPublishedAt());
        PublishedExamPaperFlyweight existing = cache.get(key);
        if (existing != null) {
            return existing;
        }
        if (cache.size() >= MAX_ENTRIES) {
            cache.clear();
        }
        return cache.computeIfAbsent(key, ignored -> loadFromDatabase(exam));
    }

    public void evict(Long examId) {
        if (examId == null) {
            return;
        }
        String prefix = examId + ":";
        cache.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public int size() {
        return cache.size();
    }

    private PublishedExamPaperFlyweight loadFromDatabase(Exam exam) {
        List<ExamQuestion> rows = examQuestionRepository.findByExamIdOrderByPositionAsc(exam.getId());
        Map<Long, QuestionSnapshot> snapshots = new LinkedHashMap<>();
        Map<Long, BigDecimal> marks = new LinkedHashMap<>();
        for (ExamQuestion row : rows) {
            if (row.getSnapshot() != null) {
                snapshots.put(row.getId(), row.getSnapshot());
            }
            marks.put(row.getId(), row.getMarks());
        }
        return new PublishedExamPaperFlyweight(exam.getId(), exam.getPublishedAt(), snapshots, marks);
    }

    private static String cacheKey(Long examId, java.time.Instant publishedAt) {
        return examId + ":" + (publishedAt != null ? publishedAt.toEpochMilli() : 0L);
    }
}
