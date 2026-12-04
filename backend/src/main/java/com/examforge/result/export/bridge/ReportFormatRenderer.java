package com.examforge.result.export.bridge;

import com.examforge.result.export.adapter.TabularReportWriter;

/** GoF Bridge Implementor representing an output format renderer (CSV, PDF, etc.). */
public interface ReportFormatRenderer {

    String contentType();

    String fileExtension();

    TabularReportWriter newWriter();
}

