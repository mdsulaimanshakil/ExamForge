package com.examforge.result.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.attempt.AnswerPayload;
import com.examforge.attempt.AttemptAnswer;
import com.examforge.attempt.AttemptAnswerRepository;
import com.examforge.attempt.AttemptStatus;
import com.examforge.attempt.ExamAttempt;
import com.examforge.attempt.ExamAttemptRepository;
import com.examforge.common.event.AuditEvent;
import com.examforge.exam.Exam;
import com.examforge.exam.ExamQuestion;
import com.examforge.exam.ExamQuestionRepository;
import com.examforge.exam.ExamRepository;
import com.examforge.exam.ExamStatus;
import com.examforge.exam.MultiSelectScoring;
import com.examforge.exam.ResultVisibility;
import com.examforge.grading.GradingService;
import com.examforge.grading.OptionSnapshot;
import com.examforge.grading.QuestionSnapshot;
import com.examforge.question.Difficulty;
import com.examforge.question.Question;
import com.examforge.question.QuestionRepository;
import com.examforge.question.QuestionType;
import com.examforge.result.dto.ResultDtos.ManualGradeItem;
import com.examforge.result.dto.ResultDtos.ManualGradesRequest;
import com.examforge.result.service.ManualGradingService;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CookieOrHeaderBearerTokenResolver;
import com.examforge.subject.Subject;
import com.examforge.subject.SubjectRepository;
import com.examforge.support.AbstractIntegrationTest;
import com.examforge.user.Role;
import com.examforge.user.User;
import com.examforge.user.UserRepository;
import com.examforge.user.UserStatus;
import jakarta.servlet.http.Cookie;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

@RecordApplicationEvents
class ResultExportIT extends AbstractIntegrationTest {

    @Autowired
    UserRepository userRepository;

    @Autowired
    SubjectRepository subjectRepository;

    @Autowired
    QuestionRepository questionRepository;

    @Autowired
    ExamRepository examRepository;

    @Autowired
    ExamQuestionRepository examQuestionRepository;

    @Autowired
    ExamAttemptRepository examAttemptRepository;

    @Autowired
    AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    GradingService gradingService;

    @Autowired
    ManualGradingService manualGradingService;

    @Autowired
    ApplicationEvents applicationEvents;

    @Test
    void exp01_exportsSanitizedCsvAndOpenPdfWithOwnershipAndUiButtons() throws Exception {
        Instant t0 = clock.instant();
        User admin = saveUser(Role.ADMIN, "Admin Reviewer", null);
        User teacher = saveUser(Role.TEACHER, "Exam Owner", null);
        User otherTeacher = saveUser(Role.TEACHER, "Other Teacher", null);
        User student1 = saveUser(Role.STUDENT, "Alice Candidate", "EXP-01");
        User student2 = saveUser(Role.STUDENT, "=HYPERLINK(\"http://evil\")", "EXP-02");

        Subject subject = subjectRepository.saveAndFlush(new Subject(
                "EXP" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(),
                "Software Architecture",
                null,
                teacher.getId()));

        Exam exam = createPublishedExam(
                "Architecture Export Exam",
                subject.getId(),
                teacher.getId(),
                t0.minus(2, ChronoUnit.HOURS),
                t0.minus(1, ChronoUnit.HOURS));

        ExamQuestion mcq = addQuestion(
                exam,
                teacher.getId(),
                1,
                new BigDecimal("4.00"),
                new QuestionSnapshot(
                        4001L,
                        QuestionType.MCQ,
                        Difficulty.EASY,
                        "Which pattern decouples abstraction and implementation?",
                        null,
                        List.of(new OptionSnapshot(1L, "Bridge", true), new OptionSnapshot(2L, "Singleton", false)),
                        null,
                        null,
                        null));

        ExamQuestion shortQ = addQuestion(
                exam,
                teacher.getId(),
                2,
                new BigDecimal("6.00"),
                new QuestionSnapshot(
                        4002L,
                        QuestionType.SHORT_ANSWER,
                        Difficulty.MEDIUM,
                        "Explain CSV injection prevention.",
                        null,
                        List.of(),
                        null,
                        null,
                        "Prefix dangerous leading characters"));

        AuthenticatedUser teacherAuth = new AuthenticatedUser(teacher.getId(), teacher.getEmail(), Role.TEACHER);

        ExamAttempt a1 = saveAttempt(exam, student1.getId(), List.of(mcq.getId(), shortQ.getId()), t0);
        saveAnswer(a1, mcq.getId(), new AnswerPayload.McqAnswer(1L));
        saveAnswer(a1, shortQ.getId(), new AnswerPayload.ShortAnswer("Sanitize leading formula chars"));
        gradingService.gradeAttempt(a1);
        manualGradingService.saveManualGrades(
                a1.getId(),
                new ManualGradesRequest(
                        List.of(new ManualGradeItem(shortQ.getId(), new BigDecimal("5.50"), "Clear")), "Well done"),
                teacherAuth);
        manualGradingService.finalizeAttempt(a1.getId(), teacherAuth);

        ExamAttempt a2 = saveAttempt(exam, student2.getId(), List.of(mcq.getId(), shortQ.getId()), t0);
        saveAnswer(a2, mcq.getId(), new AnswerPayload.McqAnswer(2L));
        saveAnswer(a2, shortQ.getId(), new AnswerPayload.ShortAnswer("No answer"));
        gradingService.gradeAttempt(a2);
        manualGradingService.saveManualGrades(
                a2.getId(),
                new ManualGradesRequest(
                        List.of(new ManualGradeItem(shortQ.getId(), new BigDecimal("2.00"), "Partial")), null),
                teacherAuth);
        manualGradingService.finalizeAttempt(a2.getId(), teacherAuth);

        String teacherBearer = tokens.bearerFor(teacher.getId(), teacher.getEmail(), Role.TEACHER);
        String otherBearer = tokens.bearerFor(otherTeacher.getId(), otherTeacher.getEmail(), Role.TEACHER);
        String studentBearer = tokens.bearerFor(student1.getId(), student1.getEmail(), Role.STUDENT);
        String adminBearer = tokens.bearerFor(admin.getId(), admin.getEmail(), Role.ADMIN);

        // 1. Owner downloads CSV (UTF-8 BOM, headers, rows, CSV formula neutralized)
        byte[] csvBytes = mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "csv")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string(
                                "Content-Disposition",
                                containsString("attachment; filename=\"exam-architecture-export-exam-results.csv\"")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertThat(csvBytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        String csvText = new String(csvBytes, 3, csvBytes.length - 3, StandardCharsets.UTF_8);
        List<String> flatCells = CSVFormat.DEFAULT.parse(new StringReader(csvText)).getRecords().stream()
                .flatMap(CSVRecord::stream)
                .toList();
        assertThat(flatCells).contains("Rank", "Student Name", "Auto Score", "Manual Score", "Total Score");
        assertThat(flatCells).contains("Alice Candidate", "4.00", "5.50", "9.50");
        assertThat(flatCells).contains("'=HYPERLINK(\"http://evil\")");

        // 2. Owner downloads PDF (%PDF- header + readable pages via OpenPDF PdfReader)
        byte[] pdfBytes = mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "pdf")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            String pageText = new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+", " ");
            assertThat(pageText).contains("Architecture Export Exam").contains("Alice Candidate");
        }

        // 3. Summary view + admin access succeed; invalid format -> 400; non-owner / student -> 403
        mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "pdf")
                        .param("view", "summary")
                        .header(HttpHeaders.AUTHORIZATION, adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"));

        mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "xlsx")
                        .header(HttpHeaders.AUTHORIZATION, teacherBearer))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "csv")
                        .header(HttpHeaders.AUTHORIZATION, otherBearer))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/exams/{examId}/results/export", exam.getId())
                        .param("format", "csv")
                        .header(HttpHeaders.AUTHORIZATION, studentBearer))
                .andExpect(status().isForbidden());

        // 4. Teacher results page wires Export CSV and Export PDF buttons
        Cookie teacherCookie = new Cookie(
                CookieOrHeaderBearerTokenResolver.ACCESS_COOKIE_NAME,
                tokens.rawFor(teacher.getId(), teacher.getEmail(), teacher.getFullName(), teacher.getRole()));
        mvc.perform(get("/teacher/exams/{examId}/results", exam.getId()).cookie(teacherCookie))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string(containsString("/api/v1/exams/" + exam.getId() + "/results/export?format=csv")))
                .andExpect(content()
                        .string(containsString("/api/v1/exams/" + exam.getId() + "/results/export?format=pdf")))
                .andExpect(content().string(containsString("Export CSV")))
                .andExpect(content().string(containsString("Export PDF")));

        // 5. AuditEvent published on export
        assertThat(applicationEvents.stream(AuditEvent.class)
                        .filter(e -> "RESULTS_EXPORTED".equals(e.action())
                                && String.valueOf(exam.getId()).equals(e.entityId())))
                .hasSizeGreaterThanOrEqualTo(2);
    }

    private User saveUser(Role role, String name, String code) {
        String email = role.name().toLowerCase() + "-" + UUID.randomUUID() + "@examforge.local";
        User user = new User(
                email,
                "$2a$10$dummyhashforresultexportintegrationtest0000000",
                name,
                role,
                UserStatus.ACTIVE,
                code,
                "CS");
        user.touchCreated(clock.instant());
        return userRepository.saveAndFlush(user);
    }

    private Exam createPublishedExam(
            String title, Long subjectId, Long teacherId, Instant windowStart, Instant windowEnd) {
        Exam exam = new Exam(title, "Desc", "Instr", subjectId, teacherId);
        exam.setStatus(ExamStatus.PUBLISHED);
        exam.setWindowStart(windowStart);
        exam.setWindowEnd(windowEnd);
        exam.setDurationMinutes(60);
        exam.setTotalMarks(new BigDecimal("10.00"));
        exam.setPassingMarks(new BigDecimal("5.00"));
        exam.setNegativeMarkingEnabled(false);
        exam.setNegativeMarkRatio(BigDecimal.ZERO);
        exam.setMultiSelectScoring(MultiSelectScoring.ALL_OR_NOTHING);
        exam.setMaxAttempts(2);
        exam.setResultVisibility(ResultVisibility.FULL_BREAKDOWN);
        exam.setPublishedAt(windowStart.minus(1, ChronoUnit.HOURS));
        exam.setResultsPublishedAt(windowEnd.plus(5, ChronoUnit.MINUTES));
        return examRepository.saveAndFlush(exam);
    }

    private ExamQuestion addQuestion(
            Exam exam, Long teacherId, int position, BigDecimal marks, QuestionSnapshot snapshot) {
        Question q = questionRepository.saveAndFlush(new Question(
                exam.getSubjectId(),
                null,
                snapshot.type(),
                snapshot.difficulty(),
                snapshot.stem(),
                snapshot.explanation(),
                marks,
                snapshot.numericAnswer(),
                snapshot.numericTolerance(),
                snapshot.referenceAnswer(),
                teacherId));
        return examQuestionRepository.saveAndFlush(new ExamQuestion(exam, q.getId(), position, marks, snapshot));
    }

    private ExamAttempt saveAttempt(Exam exam, Long studentId, List<Long> eqIds, Instant now) {
        ExamAttempt attempt = new ExamAttempt(
                exam.getId(),
                studentId,
                1,
                now.minus(20, ChronoUnit.MINUTES),
                now.plus(40, ChronoUnit.MINUTES),
                77L,
                eqIds,
                "127.0.0.1",
                "JUnit");
        attempt.setStatus(AttemptStatus.SUBMITTED);
        attempt.setSubmittedAt(now);
        return examAttemptRepository.saveAndFlush(attempt);
    }

    private void saveAnswer(ExamAttempt attempt, Long eqId, AnswerPayload payload) {
        AttemptAnswer answer = new AttemptAnswer(attempt, eqId);
        answer.setAnswer(payload);
        answer.setClientSeq(1);
        attemptAnswerRepository.saveAndFlush(answer);
    }
}
