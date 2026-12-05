package com.examforge.question.importexport;

import com.examforge.question.Difficulty;
import com.examforge.question.QuestionType;
import com.examforge.question.dto.QuestionFilter;
import com.examforge.question.importexport.ImportExportDtos.CsvImportResult;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** REST API for CSV question template download, dry-run/commit bulk import, and CSV export. */
@RestController
@RequestMapping("/api/v1/questions")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class QuestionImportExportController {

    private static final MediaType TEXT_CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final QuestionCsvService questionCsvService;

    public QuestionImportExportController(QuestionCsvService questionCsvService) {
        this.questionCsvService = questionCsvService;
    }

    @GetMapping("/import/template")
    public ResponseEntity<byte[]> downloadTemplate() {
        byte[] csv = questionCsvService.generateTemplate().getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"questions-template.csv\"")
                .contentType(TEXT_CSV)
                .body(csv);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CsvImportResult> importCsv(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @CurrentUser AuthenticatedUser user) {
        return ResponseEntity.ok(questionCsvService.importCsv(file, dryRun, user));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long subjectId,
            @RequestParam(required = false) Long topicId,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean mine,
            @CurrentUser AuthenticatedUser user) {
        QuestionFilter filter = new QuestionFilter(q, subjectId, topicId, type, difficulty, tag, mine, false);
        byte[] csv = questionCsvService.exportCsv(filter, user).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"questions-export.csv\"")
                .contentType(TEXT_CSV)
                .body(csv);
    }
}

