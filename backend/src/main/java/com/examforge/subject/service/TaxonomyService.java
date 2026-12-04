package com.examforge.subject.service;

import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.subject.Tag;
import com.examforge.subject.TagRepository;
import com.examforge.subject.Topic;
import com.examforge.subject.TopicRepository;
import com.examforge.subject.dto.TaxonomyDtos.SubjectRequest;
import com.examforge.subject.dto.TaxonomyDtos.SubjectResponse;
import com.examforge.subject.dto.TaxonomyDtos.SubjectUpdateRequest;
import com.examforge.subject.dto.TaxonomyDtos.TagRequest;
import com.examforge.subject.dto.TaxonomyDtos.TagResponse;
import com.examforge.subject.dto.TaxonomyDtos.TopicRequest;
import com.examforge.subject.dto.TaxonomyDtos.TopicResponse;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Service managing subjects, topics, and tags for both REST and Thymeleaf controllers. */
@Service
@Transactional(readOnly = true)
public class TaxonomyService {

    private static final Set<String> SUBJECT_SORT_FIELDS = Set.of("id", "code", "name", "createdAt", "updatedAt");
    private static final Sort DEFAULT_SUBJECT_SORT = Sort.by("code").ascending();

    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final TagRepository tagRepository;
    private final Clock clock;

    public TaxonomyService(
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            TagRepository tagRepository,
            Clock clock) {
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.tagRepository = tagRepository;
        this.clock = clock;
    }

    public PageResponse<SubjectResponse> listSubjects(String q, Pageable pageable) {
        Pageable safePageable = Pageables.sanitize(pageable, SUBJECT_SORT_FIELDS, DEFAULT_SUBJECT_SORT);
        String query = q == null ? null : q.trim();
        Page<Subject> page = subjectRepository.searchActive(query, safePageable);
        return PageResponse.from(page, this::toSubjectResponse);
    }

    public List<SubjectResponse> listAllSubjects() {
        return subjectRepository.findAllByDeletedAtIsNullOrderByCodeAsc().stream()
                .map(this::toSubjectResponse)
                .toList();
    }

    public SubjectResponse getSubject(Long id) {
        return toSubjectResponse(requireActiveSubject(id));
    }

    @Transactional
    public SubjectResponse createSubject(SubjectRequest request, Long actorId) {
        String code = normalizeRequired(request.code(), "Subject code");
        String name = normalizeRequired(request.name(), "Subject name");
        if (subjectRepository.findByCodeIgnoreCaseAndDeletedAtIsNull(code).isPresent()) {
            throw new ConflictException(
                    CommonErrorCodes.DUPLICATE_RESOURCE, "A subject with code '" + code + "' already exists.");
        }
        Subject subject = new Subject(code, name, trimToNull(request.description()), actorId);
        subject.touchCreated(clock.instant());
        return toSubjectResponse(subjectRepository.save(subject));
    }

    @Transactional
    public SubjectResponse updateSubject(Long id, SubjectUpdateRequest request) {
        Subject subject = requireActiveSubject(id);
        if (request.version() != subject.getVersion()) {
            throw new ConflictException(
                    CommonErrorCodes.STALE_VERSION, "Subject was modified by another request. Reload and retry.");
        }
        String code = normalizeRequired(request.code(), "Subject code");
        String name = normalizeRequired(request.name(), "Subject name");
        subjectRepository
                .findByCodeIgnoreCaseAndDeletedAtIsNull(code)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            CommonErrorCodes.DUPLICATE_RESOURCE, "A subject with code '" + code + "' already exists.");
                });
        subject.setCode(code);
        subject.setName(name);
        subject.setDescription(trimToNull(request.description()));
        subject.touchUpdated(clock.instant());
        return toSubjectResponse(subjectRepository.saveAndFlush(subject));
    }

    @Transactional
    public void deleteSubject(Long id) {
        Subject subject = requireActiveSubject(id);
        if (subjectRepository.countActiveQuestions(id) > 0 || subjectRepository.existsActiveExamForSubject(id)) {
            throw new ConflictException(
                    CommonErrorCodes.INVALID_STATE,
                    "Cannot delete subject because it is referenced by active questions or exams.");
        }
        subject.setDeletedAt(clock.instant());
        subject.touchUpdated(clock.instant());
        subjectRepository.save(subject);
    }

    public List<TopicResponse> listTopics(Long subjectId) {
        requireActiveSubject(subjectId);
        return topicRepository.findBySubjectIdOrderByNameAsc(subjectId).stream()
                .map(this::toTopicResponse)
                .toList();
    }

    @Transactional
    public TopicResponse createTopic(Long subjectId, TopicRequest request) {
        requireActiveSubject(subjectId);
        String name = normalizeRequired(request.name(), "Topic name");
        if (topicRepository.findBySubjectIdAndNameIgnoreCase(subjectId, name).isPresent()) {
            throw new ConflictException(
                    CommonErrorCodes.DUPLICATE_RESOURCE,
                    "Topic '" + name + "' already exists for this subject.");
        }
        Topic saved = topicRepository.save(new Topic(subjectId, name, clock.instant()));
        return toTopicResponse(saved);
    }

    @Transactional
    public TopicResponse updateTopic(Long topicId, TopicRequest request) {
        Topic topic = requireTopic(topicId);
        requireActiveSubject(topic.getSubjectId());
        String name = normalizeRequired(request.name(), "Topic name");
        topicRepository
                .findBySubjectIdAndNameIgnoreCase(topic.getSubjectId(), name)
                .filter(existing -> !existing.getId().equals(topicId))
                .ifPresent(existing -> {
                    throw new ConflictException(
                            CommonErrorCodes.DUPLICATE_RESOURCE,
                            "Topic '" + name + "' already exists for this subject.");
                });
        topic.setName(name);
        return toTopicResponse(topicRepository.save(topic));
    }

    @Transactional
    public void deleteTopic(Long topicId) {
        Topic topic = requireTopic(topicId);
        requireActiveSubject(topic.getSubjectId());
        if (topicRepository.countActiveQuestions(topicId) > 0) {
            throw new ConflictException(
                    CommonErrorCodes.INVALID_STATE,
                    "Cannot delete topic because it is referenced by active questions.");
        }
        topicRepository.delete(topic);
    }

    public List<TagResponse> searchTags(String q) {
        List<Tag> tags = (q == null || q.isBlank())
                ? tagRepository.findTop20ByOrderByNameAsc()
                : tagRepository.findTop20ByNameContainingIgnoreCaseOrderByNameAsc(
                        q.trim().toLowerCase(Locale.ROOT));
        return tags.stream().map(t -> new TagResponse(t.getId(), t.getName())).toList();
    }

    @Transactional
    public TagResponse upsertTag(TagRequest request) {
        String normalized = normalizeRequired(request.name(), "Tag name").toLowerCase(Locale.ROOT);
        Tag tag = tagRepository
                .findByNameIgnoreCase(normalized)
                .orElseGet(() -> tagRepository.save(new Tag(normalized)));
        return new TagResponse(tag.getId(), tag.getName());
    }

    private Subject requireActiveSubject(Long id) {
        return subjectRepository
                .findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Subject " + id + " was not found."));
    }

    private Topic requireTopic(Long id) {
        return topicRepository
                .findById(id)
                .orElseThrow(() -> new NotFoundException("Topic " + id + " was not found."));
    }

    private SubjectResponse toSubjectResponse(Subject s) {
        long topics = topicRepository.countBySubjectId(s.getId());
        long questions = subjectRepository.countActiveQuestions(s.getId());
        return new SubjectResponse(
                s.getId(), s.getCode(), s.getName(), s.getDescription(), topics, questions, s.getVersion());
    }

    private TopicResponse toTopicResponse(Topic t) {
        long questions = topicRepository.countActiveQuestions(t.getId());
        return new TopicResponse(t.getId(), t.getSubjectId(), t.getName(), questions);
    }

    private static String normalizeRequired(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(CommonErrorCodes.VALIDATION_FAILED, label + " must not be blank.");
        }
        return value.trim();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

