package com.examforge.result.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.examforge.analytics.dto.AnalyticsDtos.ExamAnalyticsSummary;
import com.examforge.analytics.dto.AnalyticsDtos.ParticipationStats;
import com.examforge.attempt.GradingStatus;
import com.examforge.common.exception.BadRequestException;
import com.examforge.result.export.ResultExportService.ExportFile;
import com.examforge.result.export.adapter.CommonsCsvWriterAdapter;
import com.examforge.result.export.bridge.CsvReportRenderer;
import com.examforge.result.export.bridge.DetailedResultReport;
import com.examforge.result.export.bridge.ExamExportData;
import com.examforge.result.export.bridge.ExamExportData.ExportCandidateRow;
import com.examforge.result.export.bridge.ExamResultReport;
import com.examforge.result.export.bridge.PdfReportRenderer;
import com.examforge.result.export.bridge.ReportFormatRenderer;
import com.examforge.result.export.bridge.ReportRendererFactory;
import com.examforge.result.export.bridge.SummaryResultReport;
import com.examforge.security.AuthenticatedUser;
import com.examforge.security.SecurityConfig;
import com.examforge.support.TestClockConfig;
import com.examforge.user.Role;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ResultExportController.class)
@Import({SecurityConfig.class, TestClockConfig.class})
class ResultExportBridgeUnitTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ResultExportService resultExportService;

    private final ReportRendererFactory factory = new ReportRendererFactory();

    @Test
    void sanitizeCsvCell_neutralizesAllDangerousFormulaPrefixes() {
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("=SUM(A1:A2)")).isEqualTo("'=SUM(A1:A2)");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("+cmd|' /C calc'!A0"))
                .isEqualTo("'+cmd|' /C calc'!A0");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("-1+1")).isEqualTo("'-1+1");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("@SUM(1+1)")).isEqualTo("'@SUM(1+1)");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("\t=1")).isEqualTo("'\t=1");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("\r=1")).isEqualTo("'\r=1");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell("Alice Top")).isEqualTo("Alice Top");
        assertThat(CommonsCsvWriterAdapter.sanitizeCsvCell(null)).isEmpty();
    }

    @Test
    void bridgeAbstractions_workWithBothCsvAndPdfRenderersAndFactoryRejectsUnknownFormat() throws Exception {
        assertThat(factory.forFormat("CSV")).isInstanceOf(CsvReportRenderer.class);
        assertThat(factory.forFormat("pdf")).isInstanceOf(PdfReportRenderer.class);
        assertThatThrownBy(() -> factory.forFormat("xlsx")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> factory.forFormat(" ")).isInstanceOf(BadRequestException.class);

        ExamExportData data = sampleExportData();
        ReportFormatRenderer csvRenderer = factory.forFormat("csv");
        ReportFormatRenderer pdfRenderer = factory.forFormat("pdf");

        for (ExamResultReport csvReport :
                List.of(new DetailedResultReport(csvRenderer), new SummaryResultReport(csvRenderer))) {
            byte[] bytes = csvReport.generate(data);
            assertThat(bytes).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
            String csvText = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
            assertThat(csvText).contains("Distributed Systems Midterm");
            if (csvReport instanceof DetailedResultReport) {
                List<String> flatCells = CSVFormat.DEFAULT.parse(new StringReader(csvText)).getRecords().stream()
                        .flatMap(CSVRecord::stream)
                        .toList();
                assertThat(flatCells).contains("'=HYPERLINK(\"http://evil\")");
                assertThat(flatCells).contains("Alice Top");
            }
        }

        for (ExamResultReport pdfReport :
                List.of(new DetailedResultReport(pdfRenderer), new SummaryResultReport(pdfRenderer))) {
            byte[] pdfBytes = pdfReport.generate(data);
            assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
            try (PdfReader reader = new PdfReader(pdfBytes)) {
                assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertThat(text).contains("Distributed Systems Midterm");
            }
        }
    }

    @Test
    void exportController_setsAttachmentSecurityHeadersAndEnforcesRole() throws Exception {
        AuthenticatedUser teacher = new AuthenticatedUser(10L, "teacher@examforge.local", Role.TEACHER);
        AuthenticatedUser student = new AuthenticatedUser(20L, "student@examforge.local", Role.STUDENT);

        ExportFile file = new ExportFile(
                "Rank,Name\n1,Alice\n".getBytes(StandardCharsets.UTF_8),
                "text/csv; charset=UTF-8",
                "exam-midterm-results.csv");
        doReturn(file).when(resultExportService).exportExamResults(42L, "csv", "detailed", teacher);

        mvc.perform(get("/api/v1/exams/42/results/export")
                        .param("format", "csv")
                        .with(authentication(new TestingAuthenticationToken(
                                teacher, null, List.of(new SimpleGrantedAuthority("ROLE_TEACHER"))))))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"exam-midterm-results.csv\""))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        mvc.perform(get("/api/v1/exams/42/results/export")
                        .param("format", "csv")
                        .with(authentication(new TestingAuthenticationToken(
                                student, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))))))
                .andExpect(status().isForbidden());
    }

    private static ExamExportData sampleExportData() {
        ExamAnalyticsSummary summary = new ExamAnalyticsSummary(
                42L,
                "Distributed Systems Midterm",
                2L,
                2L,
                new BigDecimal("77.50"),
                new BigDecimal("77.50"),
                new BigDecimal("95.00"),
                new BigDecimal("60.00"),
                new BigDecimal("17.50"),
                new BigDecimal("100.00"),
                new ParticipationStats(10L, 2L, 0L, 0L));

        List<ExportCandidateRow> rows = List.of(
                new ExportCandidateRow(
                        1,
                        101L,
                        "Alice Top",
                        "alice@examforge.local",
                        "STU-01",
                        1,
                        "MANUAL",
                        Instant.parse("2026-12-01T10:00:00Z"),
                        new BigDecimal("55.00"),
                        new BigDecimal("40.00"),
                        new BigDecimal("95.00"),
                        new BigDecimal("100.00"),
                        new BigDecimal("95.00"),
                        GradingStatus.FINALIZED,
                        true),
                new ExportCandidateRow(
                        2,
                        102L,
                        "=HYPERLINK(\"http://evil\")",
                        "bob@examforge.local",
                        "STU-02",
                        1,
                        "AUTO",
                        Instant.parse("2026-12-01T10:05:00Z"),
                        new BigDecimal("40.00"),
                        new BigDecimal("20.00"),
                        new BigDecimal("60.00"),
                        new BigDecimal("100.00"),
                        new BigDecimal("60.00"),
                        GradingStatus.FINALIZED,
                        true));

        return new ExamExportData(
                42L,
                "Distributed Systems Midterm",
                "Computer Science",
                Instant.parse("2026-12-01T12:00:00Z"),
                true,
                summary,
                rows);
    }
}
