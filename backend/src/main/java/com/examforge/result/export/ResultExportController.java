package com.examforge.result.export;

import com.examforge.result.export.ResultExportService.ExportFile;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for downloading formula-safe CSV and styled OpenPDF exam result reports. */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
public class ResultExportController {

    private final ResultExportService resultExportService;

    public ResultExportController(ResultExportService resultExportService) {
        this.resultExportService = resultExportService;
    }

    @GetMapping("/exams/{examId}/results/export")
    public ResponseEntity<byte[]> exportResults(
            @PathVariable Long examId,
            @RequestParam(defaultValue = "csv") String format,
            @RequestParam(defaultValue = "detailed") String view,
            @CurrentUser AuthenticatedUser user) {
        ExportFile file = resultExportService.exportExamResults(examId, format, view, user);
        String disposition = ContentDisposition.attachment()
                .filename(file.filename(), StandardCharsets.US_ASCII)
                .build()
                .toString();

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_TYPE,
                        MediaType.parseMediaType(file.contentType()).toString())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }
}
