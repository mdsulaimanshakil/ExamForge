package com.examforge.result.export.bridge;

import com.examforge.result.export.adapter.TabularReportWriter;
import java.util.List;

/** Refined GoF Bridge Abstraction rendering executive KPI statistics and pass/fail totals. */
public class SummaryResultReport extends ExamResultReport {

    public SummaryResultReport(ReportFormatRenderer renderer) {
        super(renderer);
    }

    @Override
    public byte[] generate(ExamExportData data) {
        TabularReportWriter writer = renderer.newWriter();
        writer.writeTitle(data.examTitle() + " — Executive Summary", buildSubtitle(data));
        writer.writeKpiSummary(buildKpis(data));

        long passedCount = data.rows().stream()
                .filter(r -> Boolean.TRUE.equals(r.passed()))
                .count();
        long failedCount = data.rows().stream()
                .filter(r -> Boolean.FALSE.equals(r.passed()))
                .count();
        var s = data.summary();

        List<List<String>> rows = List.of(
                List.of("Total Non-Voided Attempts", s != null ? String.valueOf(s.attempts()) : "0"),
                List.of("Finalized Attempts", s != null ? String.valueOf(s.finalized()) : "0"),
                List.of("Ranked Candidates", String.valueOf(data.rows().size())),
                List.of("Passed Candidates", String.valueOf(passedCount)),
                List.of("Failed Candidates", String.valueOf(failedCount)),
                List.of("Mean Score", s != null ? fmtDecimal(s.average()) : "0.00"),
                List.of("Median Score", s != null ? fmtDecimal(s.median()) : "0.00"),
                List.of("Standard Deviation", s != null ? fmtDecimal(s.stdDev()) : "0.00"),
                List.of("Highest Score", s != null ? fmtDecimal(s.highest()) : "0.00"),
                List.of("Lowest Score", s != null ? fmtDecimal(s.lowest()) : "0.00"),
                List.of("Pass Rate", s != null ? fmtDecimal(s.passRate()) + "%" : "0.00%"));

        writer.writeTable(List.of("Metric", "Value"), rows);
        return writer.finish();
    }
}
