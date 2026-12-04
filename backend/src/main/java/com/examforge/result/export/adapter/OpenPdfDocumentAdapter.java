package com.examforge.result.export.adapter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.HeaderFooter;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/** GoF Object Adapter wrapping OpenPDF {@link Document}, {@link PdfWriter}, and {@link PdfPTable}. */
public class OpenPdfDocumentAdapter implements TabularReportWriter {

    private static final Color BRAND_INDIGO = new Color(79, 70, 229);
    private static final Color SLATE_DARK = new Color(30, 41, 59);
    private static final Color SLATE_MUTED = new Color(100, 116, 139);
    private static final Color ZEBRA_BG = new Color(248, 250, 252);
    private static final Color KPI_BG = new Color(241, 245, 249);
    private static final Color BORDER_COLOR = new Color(226, 232, 240);

    private static final Font TITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, SLATE_DARK);
    private static final Font SUBTITLE_FONT = FontFactory.getFont(FontFactory.HELVETICA, 9, SLATE_MUTED);
    private static final Font KPI_LABEL_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, SLATE_MUTED);
    private static final Font KPI_VALUE_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, SLATE_DARK);
    private static final Font HEADER_FONT = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7.5f, Color.WHITE);
    private static final Font CELL_FONT = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, SLATE_DARK);
    private static final Font FOOTER_FONT = FontFactory.getFont(FontFactory.HELVETICA, 8, SLATE_MUTED);

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final Document document;
    private boolean closed;

    public OpenPdfDocumentAdapter() {
        this.document = new Document(PageSize.A4.rotate(), 24, 24, 28, 36);
        PdfWriter.getInstance(this.document, this.buffer);
        HeaderFooter footer = new HeaderFooter(new Phrase("ExamForge Result Report · Page ", FOOTER_FONT), true);
        footer.setAlignment(Element.ALIGN_RIGHT);
        footer.setBorderWidth(0);
        this.document.setFooter(footer);
        this.document.open();
    }

    @Override
    public void writeTitle(String title, String subtitle) {
        Paragraph titleParagraph = new Paragraph(safeText(title), TITLE_FONT);
        titleParagraph.setSpacingAfter(4f);
        document.add(titleParagraph);

        if (subtitle != null && !subtitle.isBlank()) {
            Paragraph subParagraph = new Paragraph(subtitle, SUBTITLE_FONT);
            subParagraph.setSpacingAfter(10f);
            document.add(subParagraph);
        }
    }

    @Override
    public void writeKpiSummary(Map<String, String> kpis) {
        if (kpis == null || kpis.isEmpty()) {
            return;
        }
        int columns = Math.min(kpis.size(), 5);
        PdfPTable table = new PdfPTable(columns);
        table.setWidthPercentage(100);
        table.setSpacingAfter(12f);

        int count = 0;
        for (Map.Entry<String, String> entry : kpis.entrySet()) {
            PdfPCell cell = new PdfPCell();
            cell.setBackgroundColor(KPI_BG);
            cell.setBorderColor(BORDER_COLOR);
            cell.setPadding(6f);
            cell.addElement(new Phrase(safeText(entry.getKey()), KPI_LABEL_FONT));
            cell.addElement(new Phrase(safeText(entry.getValue()), KPI_VALUE_FONT));
            table.addCell(cell);
            count++;
        }
        int remainder = count % columns;
        if (remainder != 0) {
            for (int i = remainder; i < columns; i++) {
                PdfPCell empty = new PdfPCell(new Phrase(""));
                empty.setBorderColor(BORDER_COLOR);
                empty.setBackgroundColor(KPI_BG);
                table.addCell(empty);
            }
        }
        document.add(table);
    }

    @Override
    public void writeTable(List<String> headers, List<List<String>> rows) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        PdfPTable table = new PdfPTable(headers.size());
        table.setWidthPercentage(100);
        table.setHeaderRows(1);

        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(safeText(header), HEADER_FONT));
            cell.setBackgroundColor(BRAND_INDIGO);
            cell.setBorderColor(BRAND_INDIGO);
            cell.setPadding(5f);
            table.addCell(cell);
        }

        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                List<String> row = rows.get(i);
                Color bg = (i % 2 == 1) ? ZEBRA_BG : Color.WHITE;
                for (int col = 0; col < headers.size(); col++) {
                    String value = col < row.size() ? safeText(row.get(col)) : "";
                    PdfPCell cell = new PdfPCell(new Phrase(value, CELL_FONT));
                    cell.setBackgroundColor(bg);
                    cell.setBorderColor(BORDER_COLOR);
                    cell.setPadding(4.5f);
                    table.addCell(cell);
                }
            }
        }

        document.add(table);
    }

    @Override
    public byte[] finish() {
        if (!closed) {
            document.close();
            closed = true;
        }
        return buffer.toByteArray();
    }

    private static String safeText(String value) {
        return value != null ? value : "";
    }
}

