package com.examforge.result.export.bridge;

import com.examforge.common.exception.BadRequestException;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** GoF Factory resolving {@link ReportFormatRenderer} implementations for supported export formats. */
@Component
public class ReportRendererFactory {

    public ReportFormatRenderer forFormat(String format) {
        if (format == null || format.isBlank()) {
            throw BadRequestException.validation("format", "Export format is required (csv or pdf).");
        }
        return switch (format.trim().toLowerCase(Locale.ROOT)) {
            case "csv" -> new CsvReportRenderer();
            case "pdf" -> new PdfReportRenderer();
            default ->
                throw BadRequestException.validation(
                        "format", "Unsupported export format '" + format + "'. Supported formats: csv, pdf.");
        };
    }
}
