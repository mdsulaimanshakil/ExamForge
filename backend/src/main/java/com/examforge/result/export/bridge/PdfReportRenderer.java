package com.examforge.result.export.bridge;

import com.examforge.result.export.adapter.OpenPdfDocumentAdapter;
import com.examforge.result.export.adapter.TabularReportWriter;

/** Concrete GoF Bridge Implementor producing styled OpenPDF A4 landscape documents. */
public class PdfReportRenderer implements ReportFormatRenderer {

    @Override
    public String contentType() {
        return "application/pdf";
    }

    @Override
    public String fileExtension() {
        return "pdf";
    }

    @Override
    public TabularReportWriter newWriter() {
        return new OpenPdfDocumentAdapter();
    }
}

