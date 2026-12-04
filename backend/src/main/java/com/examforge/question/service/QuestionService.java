package com.examforge.question.service;

import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.common.exception.ConflictException;
import com.examforge.common.exception.ForbiddenException;
import com.examforge.common.exception.NotFoundException;
import com.examforge.common.web.PageResponse;
import com.examforge.common.web.Pageables;
import com.examforge.question.Question;
import com.examforge.question.QuestionErrorCodes;
import com.examforge.question.QuestionOption;
import com.examforge.question.QuestionRepository;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.question.mapper.QuestionMapper;
import com.examforge.question.spec.QuestionSpecifications;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.SubjectRepository;
import com.examforge.subject.Tag;
import com.examforge.subject.TagRepository;
import com.examforge.subject.Topic;
import com.examforge.subject.TopicRepository;
import com.examforge.user.Role;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuestionService {

    static final Set<String> ALLOWED_SORTS = Set.of("createdAt", "updatedAt", "difficulty", "defaultMarks", "type");
    static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final TagRepository tagRepository;
    private final QuestionValidator validator;
    private final Clock clock;

    public QuestionService(
            QuestionRepository questionRepository,
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            TagRepository tagRepository,
            QuestionValidator validator,
            Clock clock) {
        this.questionRepository = questionRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.tagRepository = tagRepository;
        this.validator = validator;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<QuestionSummary> search(
            QuestionFilter filter, Pageable pageable, AuthenticatedUser currentUser) {
        Pageable sanitized = Pageables.sanitize(pageable, ALLOWED_SORTS, DEFAULT_SORT);
        Page<Question> page =
                questionRepository.findAll(QuestionSpecifications.matches(filter, currentUser), sanitized);
        return PageResponse.from(page, QuestionMapper::toSummary);
    }

    @Transactional(readOnly = true)
    public QuestionResponse getById(Long id, AuthenticatedUser currentUser) {
        Question question = questionRepository.findById(id).orElseThrow(() -> NotFoundException.of("Question", id));
        if (question.getDeletedAt() != null && !canModify(question, currentUser)) {
            throw NotFoundException.of("Question", id);
        }
        return QuestionMapper.toResponse(question);
    }

    @Transactional
    public QuestionResponse create(QuestionRequest request, AuthenticatedUser currentUser) {
        validator.validate(request);
        validateTaxonomy(request.subjectId(), request.topicId());

        Question question = new Question(
                request.subjectId(),
                request.topicId(),
                request.type(),
                request.difficulty(),
                request.stem().trim(),
                trimToNull(request.explanation()),
                scaleMarks(request.defaultMarks()),
                request.numericAnswer(),
                request.numericTolerance(),
                trimToNull(request.referenceAnswer()),
                currentUser.id());
        question.touchCreated(clock.instant());
        applyOptions(question, request.options());
        question.getTags().addAll(resolveTags(request.tags()));

        Question saved = questionRepository.saveAndFlush(question);
        return QuestionMapper.toResponse(saved);
    }

    @Transactional
    public QuestionResponse update(Long id, QuestionRequest request, AuthenticatedUser currentUser) {
        Question question = questionRepository
                .findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> NotFoundException.of("Question", id));
        assertCanModify(question, currentUser);

        if (request.version() == null) {
            throw BadRequestException.validation("version", "version is required for updates");
        }
        if (!request.version().equals(question.getVersion())) {
            throw new ConflictException(
                    CommonErrorCodes.STALE_VERSION,
                    "This question was modified by someone else. Reload and try again.");
        }

        validator.validate(request);
        validateTaxonomy(request.subjectId(), request.topicId());

        question.setSubjectId(request.subjectId());
        question.setTopicId(request.topicId());
        question.setType(request.type());
        question.setDifficulty(request.difficulty());
        question.setStem(request.stem().trim());
        question.setExplanation(trimToNull(request.explanation()));
        question.setDefaultMarks(scaleMarks(request.defaultMarks()));
        question.setNumericAnswer(request.numericAnswer());
        question.setNumericTolerance(request.numericTolerance());
        question.setReferenceAnswer(trimToNull(request.referenceAnswer()));

        replaceOptions(question, request.options());

        question.getTags().clear();
        question.getTags().addAll(resolveTags(request.tags()));
        question.touchUpdated(clock.instant());

        Question saved = questionRepository.saveAndFlush(question);
        return QuestionMapper.toResponse(saved);
    }

    @Transactional
    public void softDelete(Long id, AuthenticatedUser currentUser) {
        Question question = questionRepository
                .findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> NotFoundException.of("Question", id));
        assertCanModify(question, currentUser);
        Instant now = clock.instant();
        question.setDeletedAt(now);
        question.touchUpdated(now);
        questionRepository.save(question);
    }

    @Transactional
    public QuestionResponse restore(Long id, AuthenticatedUser currentUser) {
        Question question = questionRepository.findById(id).orElseThrow(() -> NotFoundException.of("Question", id));
        assertCanModify(question, currentUser);
        if (question.getDeletedAt() == null) {
            throw new ConflictException(QuestionErrorCodes.QUESTION_NOT_DELETED, "Question is not deleted.");
        }
        question.setDeletedAt(null);
        question.touchUpdated(clock.instant());
        return QuestionMapper.toResponse(questionRepository.saveAndFlush(question));
    }

    @Transactional
    public QuestionResponse duplicate(Long id, AuthenticatedUser currentUser) {
        Question source = questionRepository
                .findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> NotFoundException.of("Question", id));

        Question copy = new Question(
                source.getSubjectId(),
                source.getTopicId(),
                source.getType(),
                source.getDifficulty(),
                source.getStem(),
                source.getExplanation(),
                source.getDefaultMarks(),
                source.getNumericAnswer(),
                source.getNumericTolerance(),
                source.getReferenceAnswer(),
                currentUser.id());
        copy.touchCreated(clock.instant());

        List<QuestionOption> ordered = source.getOptions().stream()
                .sorted(Comparator.comparingInt(QuestionOption::getPosition))
                .toList();
        for (QuestionOption opt : ordered) {
            copy.addOption(new QuestionOption(opt.getPosition(), opt.getContent(), opt.isCorrect()));
        }
        copy.getTags().addAll(source.getTags());

        return QuestionMapper.toResponse(questionRepository.saveAndFlush(copy));
    }

    private void validateTaxonomy(Long subjectId, Long topicId) {
        if (subjectRepository.findByIdAndDeletedAtIsNull(subjectId).isEmpty()) {
            throw BadRequestException.validation("subjectId", "Subject does not exist or has been deleted");
        }
        if (topicId != null) {
            Topic topic = topicRepository
                    .findById(topicId)
                    .orElseThrow(() -> BadRequestException.validation("topicId", "Topic does not exist"));
            if (!topic.getSubjectId().equals(subjectId)) {
                throw BadRequestException.validation("topicId", "Topic does not belong to the selected subject");
            }
        }
    }

    private void applyOptions(Question question, List<QuestionOptionRequest> options) {
        if (options == null || options.isEmpty()) {
            return;
        }
        int position = 1;
        for (QuestionOptionRequest opt : options) {
            question.addOption(new QuestionOption(position++, opt.content().trim(), opt.correct()));
        }
    }

    private void replaceOptions(Question question, List<QuestionOptionRequest> incoming) {
        List<QuestionOptionRequest> target = incoming == null ? List.of() : incoming;
        List<QuestionOption> existing = question.getOptions();
        int common = Math.min(existing.size(), target.size());
        for (int i = 0; i < common; i++) {
            QuestionOption opt = existing.get(i);
            QuestionOptionRequest req = target.get(i);
            opt.setPosition(i + 1);
            opt.setContent(req.content().trim());
            opt.setCorrect(req.correct());
        }
        if (existing.size() > target.size()) {
            existing.subList(target.size(), existing.size()).clear();
        }
        for (int i = common; i < target.size(); i++) {
            QuestionOptionRequest req = target.get(i);
            question.addOption(new QuestionOption(i + 1, req.content().trim(), req.correct()));
        }
    }

    private Set<Tag> resolveTags(List<String> rawTags) {
        Set<Tag> resolved = new LinkedHashSet<>();
        if (rawTags == null || rawTags.isEmpty()) {
            return resolved;
        }
        Set<String> normalizedNames = new LinkedHashSet<>();
        for (String raw : rawTags) {
            if (raw != null && !raw.isBlank()) {
                String clean = raw.trim().toLowerCase(Locale.ROOT);
                if (clean.length() <= 50) {
                    normalizedNames.add(clean);
                }
            }
        }
        for (String name : normalizedNames) {
            Tag tag = tagRepository.findByNameIgnoreCase(name).orElseGet(() -> tagRepository.save(new Tag(name)));
            resolved.add(tag);
        }
        return resolved;
    }

    private static void assertCanModify(Question question, AuthenticatedUser user) {
        if (!canModify(question, user)) {
            throw new ForbiddenException("You do not have permission to modify this question.");
        }
    }

    private static boolean canModify(Question question, AuthenticatedUser user) {
        return user.role() == Role.ADMIN || question.getCreatedBy().equals(user.id());
    }

    private static BigDecimal scaleMarks(BigDecimal marks) {
        return marks.setScale(2, RoundingMode.HALF_UP);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
