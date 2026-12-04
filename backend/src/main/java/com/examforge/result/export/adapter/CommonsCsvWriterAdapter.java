package com.examforge.result.export.adapter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * GoF Object Adapter wrapping Apache Commons CSV {@link CSVPrinter} with UTF-8 BOM and CWE-1236
 * spreadsheet formula-injection neutralization.
 */
public class CommonsCsvWriterAdapter implements TabularReportWriter {

    private static final byte[] UTF8_BOM = new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final CSVPrinter printer;
    private boolean finished;

    public CommonsCsvWriterAdapter() {
        try {
            buffer.write(UTF8_BOM);
            this.printer = new CSVPrinter(new OutputStreamWriter(buffer, StandardCharsets.UTF_8), CSVFormat.DEFAULT);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to initialize CSV printer.", ex);
        }
    }

    /** Neutralizes spreadsheet formula prefixes ({@code = + - @ \t \r}) to prevent CSV injection. */
    public static String sanitizeCsvCell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    @Override
    public void writeTitle(String title, String subtitle) {
        try {
            printer.printRecord(sanitizeCsvCell(title), sanitizeCsvCell(subtitle));
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write CSV title.", ex);
        }
    }

    @Override
    public void writeKpiSummary(Map<String, String> kpis) {
        if (kpis == null || kpis.isEmpty()) {
            return;
        }
        try {
            for (Map.Entry<String, String> entry : kpis.entrySet()) {
                printer.printRecord(sanitizeCsvCell(entry.getKey()), sanitizeCsvCell(entry.getValue()));
            }
            printer.println();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write CSV KPI summary.", ex);
        }
    }

    @Override
    public void writeTable(List<String> headers, List<List<String>> rows) {
        try {
            if (headers != null && !headers.isEmpty()) {
                printer.printRecord(headers.stream()
                        .map(CommonsCsvWriterAdapter::sanitizeCsvCell)
                        .toList());
            }
            if (rows != null) {
                for (List<String> row : rows) {
                    List<String> safeRow = row.stream()
                            .map(CommonsCsvWriterAdapter::sanitizeCsvCell)
                            .toList();
                    printer.printRecord(safeRow);
                }
            }
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write CSV table.", ex);
        }
    }

    @Override
    public byte[] finish() {
        if (!finished) {
            try {
                printer.flush();
                printer.close();
                finished = true;
            } catch (IOException ex) {
                throw new UncheckedIOException("Failed to finalize CSV output.", ex);
            }
        }
        return buffer.toByteArray();
    }
}
