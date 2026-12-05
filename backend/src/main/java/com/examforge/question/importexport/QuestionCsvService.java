package com.examforge.question.importexport;

import com.examforge.common.event.AuditEvent;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.FieldViolation;
import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.dto.QuestionOptionRequest;
import com.examforge.question.dto.QuestionOptionResponse;
import com.examforge.question.dto.QuestionRequest;
import com.examforge.question.dto.QuestionResponse;
import com.examforge.question.dto.QuestionSummary;
import com.examforge.question.importexport.ImportExportDtos.CsvImportResult;
import com.examforge.question.importexport.ImportExportDtos.CsvRowError;
import com.examforge.question.service.QuestionService;
import com.examforge.question.service.QuestionValidator;
import com.examforge.security.AuthenticatedUser;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.subject.Topic;
import com.examforge.subject.TopicRepository;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Service for CSV template generation, dry-run/atomic bulk import, and round-trip CSV export. */
@Service
@Transactional(readOnly = true)
public class QuestionCsvService extends AbstractCsvProcessor<QuestionRequest> {

    public static final List<String> HEADERS = List.of(
            "subject_code",
            "topic_name",
            "type",
            "difficulty",
            "default_marks",
            "prompt_markdown",
            "option_a",
            "option_b",
            "option_c",
            "option_d",
            "correct_answers",
            "reference_answer",
            "explanation_markdown",
            "tags");

    private final QuestionService questionService;
    private final QuestionValidator questionValidator;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final ApplicationEventPublisher eventPublisher;

    public QuestionCsvService(
            QuestionService questionService,
            QuestionValidator questionValidator,
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            ApplicationEventPublisher eventPublisher) {
        this.questionService = questionService;
        this.questionValidator = questionValidator;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.eventPublisher = eventPublisher;
    }

    public String generateTemplate() {
        StringWriter out = new StringWriter();
        CSVFormat format = CSVFormat.DEFAULT.builder().setHeader(HEADERS.toArray(String[]::new)).build();
        try (CSVPrinter printer = new CSVPrinter(out, format)) {
            printer.printRecord(
                    "CS101",
                    "Algorithms",
                    "MCQ",
                    "EASY",
                    "1.00",
                    "Which structure provides average O(1) lookup?",
                    "Hash table",
                    "Linked list",
                    "Binary tree",
                    "Stack",
                    "A",
                    "",
                    "Hash tables offer O(1) expected lookup.",
                    "hashing,complexity");
            printer.printRecord(
                    "CS101",
                    "Algorithms",
                    "MULTI_SELECT",
                    "MEDIUM",
                    "2.00",
                    "Select stable sorting algorithms:",
                    "Merge sort",
                    "Insertion sort",
                    "Quick sort",
                    "Heap sort",
                    "A;B",
                    "",
                    "Merge and insertion sort preserve relative order.",
                    "sorting");
            printer.printRecord(
                    "CS101",
                    "Algorithms",
                    "NUMERIC",
                    "MEDIUM",
                    "2.00",
                    "How many edges does a tree with 6 vertices have?",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "5",
                    "A tree with n vertices has n - 1 edges.",
                    "graphs");
            printer.printRecord(
                    "CS101",
                    "Algorithms",
                    "SHORT_ANSWER",
                    "HARD",
                    "3.00",
                    "Define amortized analysis briefly.",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "Average cost per operation over a worst-case sequence.",
                    "",
                    "complexity");
            return out.toString();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed generating CSV template", ex);
        }
    }

    @Transactional
    public CsvImportResult importCsv(MultipartFile file, boolean dryRun, AuthenticatedUser currentUser) {
        List<CsvRowError> errors = new ArrayList<>();
        int[] rowCount = new int[1];
        List<QuestionRequest> requests = processUpload(file, HEADERS, errors, rowCount);
        int totalRows = rowCount[0];
        if (!errors.isEmpty()) {
            return new CsvImportResult(dryRun, totalRows, requests.size(), errors.size(), 0, errors);
        }
        if (dryRun) {
            return new CsvImportResult(true, totalRows, requests.size(), 0, 0, List.of());
        }
        for (QuestionRequest req : requests) {
            questionService.create(req, currentUser);
        }
        Map<String, Object> details = Map.of("importedCount", requests.size());
        eventPublisher.publishEvent(new AuditEvent(currentUser.id(), "QUESTIONS_IMPORTED", "QUESTION", null, details));
        return new CsvImportResult(false, totalRows, requests.size(), 0, requests.size(), List.of());
    }

    public String exportCsv(QuestionFilter filter, AuthenticatedUser currentUser) {
        List<QuestionSummary> summaries =
                questionService.search(filter, PageRequest.of(0, MAX_ROWS), currentUser).content();
        Map<Long, String> subjectCodes = subjectRepository.findAll().stream()
                .collect(Collectors.toMap(Subject::getId, Subject::getCode, (a, b) -> a));
        Map<Long, String> topicNames = topicRepository.findAll().stream()
                .collect(Collectors.toMap(Topic::getId, Topic::getName, (a, b) -> a));

        StringWriter out = new StringWriter();
        CSVFormat format = CSVFormat.DEFAULT.builder().setHeader(HEADERS.toArray(String[]::new)).build();
        try (CSVPrinter printer = new CSVPrinter(out, format)) {
            for (QuestionSummary summary : summaries) {
                QuestionResponse q = questionService.getById(summary.id(), currentUser);
                String subjectCode = subjectCodes.getOrDefault(q.subjectId(), "");
                String topicName = q.topicId() != null ? topicNames.getOrDefault(q.topicId(), "") : "";
                List<String> optTexts = optionColumns(q.options());
                String correctLetters = correctOptionLetters(q.options());
                String refAnswer = formatReference(q);
                String tags = q.tags() == null ? "" : String.join(",", q.tags());
                printer.printRecord(
                        sanitizeFormulaCell(subjectCode),
                        sanitizeFormulaCell(topicName),
                        q.type().name(),
                        q.difficulty().name(),
                        q.defaultMarks().toPlainString(),
                        sanitizeFormulaCell(q.stem()),
                        sanitizeFormulaCell(optTexts.get(0)),
                        sanitizeFormulaCell(optTexts.get(1)),
                        sanitizeFormulaCell(optTexts.get(2)),
                        sanitizeFormulaCell(optTexts.get(3)),
                        correctLetters,
                        sanitizeFormulaCell(refAnswer),
                        sanitizeFormulaCell(q.explanation()),
                        sanitizeFormulaCell(tags));
            }
            return out.toString();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed exporting CSV", ex);
        }
    }

    @Override
    protected QuestionRequest validateAndProcessRow(CSVRecord record, int rowNumber, List<CsvRowError> errors) {
        int before = errors.size();
        Long subjectId = resolveSubjectId(cell(record, "subject_code"), rowNumber, errors);
        Long topicId = resolveTopicId(subjectId, cell(record, "topic_name"), rowNumber, errors);
        QuestionType type = parseEnum(QuestionType.class, cell(record, "type"), "type", rowNumber, errors);
        Difficulty difficulty =
                parseEnum(Difficulty.class, cell(record, "difficulty"), "difficulty", rowNumber, errors);
        BigDecimal marks = parseDecimal(cell(record, "default_marks"), "default_marks", rowNumber, errors);
        String stem = cell(record, "prompt_markdown");
        if (stem.isBlank()) {
            errors.add(new CsvRowError(rowNumber, "prompt_markdown", "prompt_markdown is required"));
        }
        if (errors.size() > before) {
            return null;
        }
        QuestionRequest request =
                buildTypedRequest(record, rowNumber, subjectId, topicId, type, difficulty, marks, stem, errors);
        if (request == null || errors.size() > before) {
            return null;
        }
        return validateWithServiceValidator(request, rowNumber, errors);
    }

    private QuestionRequest validateWithServiceValidator(
            QuestionRequest request, int rowNumber, List<CsvRowError> errors) {
        try {
            questionValidator.validate(request);
            return request;
        } catch (BadRequestException ex) {
            for (FieldViolation v : ex.getViolations()) {
                errors.add(new CsvRowError(rowNumber, v.field(), v.message()));
            }
            if (ex.getViolations().isEmpty()) {
                errors.add(new CsvRowError(rowNumber, "row", ex.getMessage()));
            }
            return null;
        }
    }

    private QuestionRequest buildTypedRequest(
            CSVRecord record,
            int rowNumber,
            Long subjectId,
            Long topicId,
            QuestionType type,
            Difficulty difficulty,
            BigDecimal marks,
            String stem,
            List<CsvRowError> errors) {
        List<String> tags = parseTags(cell(record, "tags"));
        String explanation = emptyToNull(cell(record, "explanation_markdown"));
        String refRaw = cell(record, "reference_answer");

        if (type == QuestionType.MCQ || type == QuestionType.MULTI_SELECT) {
            List<QuestionOptionRequest> opts = parseOptions(record, rowNumber, errors);
            return new QuestionRequest(
                    type,
                    subjectId,
                    topicId,
                    difficulty,
                    stem,
                    explanation,
                    marks,
                    tags,
                    opts,
                    null,
                    null,
                    null,
                    null);
        }
        if (type == QuestionType.NUMERIC) {
            BigDecimal numAns = parseDecimal(refRaw, "reference_answer", rowNumber, errors);
            return new QuestionRequest(
                    type,
                    subjectId,
                    topicId,
                    difficulty,
                    stem,
                    explanation,
                    marks,
                    tags,
                    List.of(),
                    numAns,
                    null,
                    null,
                    null);
        }
        return new QuestionRequest(
                type,
                subjectId,
                topicId,
                difficulty,
                stem,
                explanation,
                marks,
                tags,
                List.of(),
                null,
                null,
                emptyToNull(refRaw),
                null);
    }

    private List<QuestionOptionRequest> parseOptions(CSVRecord record, int rowNumber, List<CsvRowError> errors) {
        List<String> keys = List.of("option_a", "option_b", "option_c", "option_d");
        List<String> labels = List.of("A", "B", "C", "D");
        Set<String> correct = Arrays.stream(cell(record, "correct_answers").split("[,;]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        List<QuestionOptionRequest> options = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            String val = cell(record, keys.get(i));
            if (!val.isBlank()) {
                options.add(new QuestionOptionRequest(val, correct.contains(labels.get(i))));
            }
        }
        if (options.size() < 2) {
            errors.add(new CsvRowError(rowNumber, "option_a", "At least 2 options are required"));
        }
        return options;
    }

    private Long resolveSubjectId(String code, int rowNumber, List<CsvRowError> errors) {
        if (code.isBlank()) {
            errors.add(new CsvRowError(rowNumber, "subject_code", "subject_code is required"));
            return null;
        }
        Optional<Subject> subject = subjectRepository.findByCodeIgnoreCaseAndDeletedAtIsNull(code);
        if (subject.isEmpty()) {
            errors.add(new CsvRowError(rowNumber, "subject_code", "Unknown subject_code: " + code));
            return null;
        }
        return subject.get().getId();
    }

    private Long resolveTopicId(Long subjectId, String topicName, int rowNumber, List<CsvRowError> errors) {
        if (subjectId == null || topicName.isBlank()) {
            return null;
        }
        Optional<Topic> topic = topicRepository.findBySubjectIdAndNameIgnoreCase(subjectId, topicName);
        if (topic.isEmpty()) {
            errors.add(new CsvRowError(rowNumber, "topic_name", "Unknown topic_name: " + topicName));
            return null;
        }
        return topic.get().getId();
    }

    private static <E extends Enum<E>> E parseEnum(
            Class<E> enumType, String raw, String col, int rowNumber, List<CsvRowError> errors) {
        if (raw.isBlank()) {
            errors.add(new CsvRowError(rowNumber, col, col + " is required"));
            return null;
        }
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            errors.add(new CsvRowError(rowNumber, col, "Invalid " + col + ": " + raw));
            return null;
        }
    }

    private static BigDecimal parseDecimal(String raw, String col, int rowNumber, List<CsvRowError> errors) {
        if (raw.isBlank()) {
            errors.add(new CsvRowError(rowNumber, col, col + " is required"));
            return null;
        }
        String clean = raw.startsWith("'") ? raw.substring(1).trim() : raw.trim();
        try {
            return new BigDecimal(clean);
        } catch (NumberFormatException ex) {
            errors.add(new CsvRowError(rowNumber, col, "Invalid number for " + col + ": " + raw));
            return null;
        }
    }

    private static List<String> parseTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split("[,;]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static List<String> optionColumns(List<QuestionOptionResponse> options) {
        List<String> cols = new ArrayList<>(List.of("", "", "", ""));
        if (options == null) {
            return cols;
        }
        for (int i = 0; i < Math.min(4, options.size()); i++) {
            cols.set(i, options.get(i).content());
        }
        return cols;
    }

    private static String correctOptionLetters(List<QuestionOptionResponse> options) {
        if (options == null || options.isEmpty()) {
            return "";
        }
        List<String> letters = new ArrayList<>();
        for (int i = 0; i < Math.min(4, options.size()); i++) {
            if (options.get(i).correct()) {
                letters.add(String.valueOf((char) ('A' + i)));
            }
        }
        return String.join(";", letters);
    }

    private static String formatReference(QuestionResponse q) {
        if (q.type() == QuestionType.NUMERIC && q.numericAnswer() != null) {
            return q.numericAnswer().toPlainString();
        }
        return q.referenceAnswer() != null ? q.referenceAnswer() : "";
    }

    private static String cell(CSVRecord record, String header) {
        String val = record.isMapped(header) ? record.get(header) : null;
        return val == null ? "" : val.trim();
    }

    private static String emptyToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }
}
