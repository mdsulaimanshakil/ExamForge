package com.examforge.result.export.bridge;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * GoF Bridge Abstraction holding a reference to a {@link ReportFormatRenderer} implementor so
 * report layouts vary independently of export formats.
 */
public abstract class ExamResultReport {

    protected static final DateTimeFormatter UTC_FMT = DateTimeFormatter.ofPattern(
                    "yyyy-MM-dd HH:mm:ss 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    protected final ReportFormatRenderer renderer;

    protected ExamResultReport(ReportFormatRenderer renderer) {
        this.renderer = renderer;
    }

    public abstract byte[] generate(ExamExportData data);

    protected static String buildSubtitle(ExamExportData data) {
        String subject = data.subjectName() != null ? data.subjectName() + " · " : "";
        String pubState = data.resultsPublished() ? "Results Published" : "Unpublished";
        return subject + pubState + " · Generated " + formatUtc(data.generatedAt());
    }

    protected static Map<String, String> buildKpis(ExamExportData data) {
        Map<String, String> kpis = new LinkedHashMap<>();
        var s = data.summary();
        kpis.put("Finalized Attempts", s != null ? String.valueOf(s.finalized()) : "0");
        kpis.put("Average Score", s != null ? fmtDecimal(s.average()) : "0.00");
        kpis.put("Median Score", s != null ? fmtDecimal(s.median()) : "0.00");
        kpis.put("Pass Rate", s != null ? fmtDecimal(s.passRate()) + "%" : "0.00%");
        kpis.put("High / Low", s != null ? fmtDecimal(s.highest()) + " / " + fmtDecimal(s.lowest()) : "0.00 / 0.00");
        return kpis;
    }

    protected static String fmtDecimal(BigDecimal value) {
        return value != null ? value.setScale(2, RoundingMode.HALF_UP).toPlainString() : "0.00";
    }

    protected static String formatUtc(Instant instant) {
        return instant != null ? UTC_FMT.format(instant) : "—";
    }
}
