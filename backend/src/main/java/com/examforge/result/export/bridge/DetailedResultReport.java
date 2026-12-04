package com.examforge.result.export.bridge;

import com.examforge.result.export.adapter.TabularReportWriter;
import com.examforge.result.export.bridge.ExamExportData.ExportCandidateRow;
import java.util.List;

/** Refined GoF Bridge Abstraction rendering full ranked per-candidate scores and audit columns. */
public class DetailedResultReport extends ExamResultReport {

    private static final List<String> HEADERS = List.of(
            "Rank",
            "Student Name",
            "Email",
            "Student Code",
            "Attempt #",
            "Submission Type",
            "Submitted At UTC",
            "Auto Score",
            "Manual Score",
            "Total Score",
            "Max Marks",
            "Percentage",
            "Status",
            "Passed");

    public DetailedResultReport(ReportFormatRenderer renderer) {
        super(renderer);
    }

    @Override
    public byte[] generate(ExamExportData data) {
        TabularReportWriter writer = renderer.newWriter();
        writer.writeTitle(data.examTitle(), buildSubtitle(data));
        writer.writeKpiSummary(buildKpis(data));

        List<List<String>> rows =
                data.rows().stream().map(DetailedResultReport::toRow).toList();
        writer.writeTable(HEADERS, rows);
        return writer.finish();
    }

    private static List<String> toRow(ExportCandidateRow r) {
        String passedText = r.passed() == null ? "—" : (r.passed() ? "PASS" : "FAIL");
        return List.of(
                String.valueOf(r.rank()),
                r.studentName() != null ? r.studentName() : "—",
                r.email() != null ? r.email() : "—",
                r.studentCode() != null ? r.studentCode() : "—",
                String.valueOf(r.attemptNumber()),
                r.submissionType() != null ? r.submissionType() : "MANUAL",
                formatUtc(r.submittedAt()),
                fmtDecimal(r.autoScore()),
                fmtDecimal(r.manualScore()),
                fmtDecimal(r.totalScore()),
                fmtDecimal(r.maxMarks()),
                fmtDecimal(r.percentage()) + "%",
                r.gradingStatus() != null ? r.gradingStatus().name() : "—",
                passedText);
    }
}
