package com.examforge.result.export.bridge;

import com.examforge.result.export.adapter.CommonsCsvWriterAdapter;
import com.examforge.result.export.adapter.TabularReportWriter;

/** Concrete GoF Bridge Implementor producing UTF-8 formula-safe CSV reports. */
public class CsvReportRenderer implements ReportFormatRenderer {

    @Override
    public String contentType() {
        return "text/csv; charset=UTF-8";
    }

    @Override
    public String fileExtension() {
        return "csv";
    }

    @Override
    public TabularReportWriter newWriter() {
        return new CommonsCsvWriterAdapter();
    }
}

