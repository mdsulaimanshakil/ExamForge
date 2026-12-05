package com.examforge.question.importexport;

import com.examforge.common.exception.ApiException;
import com.examforge.common.exception.BadRequestException;
import com.examforge.common.exception.CommonErrorCodes;
import com.examforge.question.importexport.ImportExportDtos.CsvRowError;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

/**
 * GoF Template Method base class enforcing CSV upload size/row limits, header verification, and
 * spreadsheet formula neutralization across bulk CSV processors.
 */
public abstract class AbstractCsvProcessor<T> {

    public static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    public static final int MAX_ROWS = 500;
    private static final Set<Character> FORMULA_PREFIXES = Set.of('=', '+', '-', '@', '\t', '\r');

    protected final List<T> processUpload(
            MultipartFile file, List<String> requiredHeaders, List<CsvRowError> errors, int[] rowCountOut) {
        validateUploadFile(file);
        List<CSVRecord> records = parseCsvRows(file, requiredHeaders);
        rowCountOut[0] = records.size();
        List<T> validItems = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            T parsed = validateAndProcessRow(records.get(i), i + 1, errors);
            if (parsed != null) {
                validItems.add(parsed);
            }
        }
        return validItems;
    }

    protected abstract T validateAndProcessRow(CSVRecord record, int rowNumber, List<CsvRowError> errors);

    protected void validateUploadFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BadRequestException.validation("file", "CSV file must not be empty.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    CommonErrorCodes.PAYLOAD_TOO_LARGE,
                    "CSV file exceeds 2 MB limit.");
        }
    }

    protected List<CSVRecord> parseCsvRows(MultipartFile file, List<String> requiredHeaders) {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setTrim(true)
                .build();
        try (BufferedReader reader = createUtf8Reader(file);
                CSVParser parser = CSVParser.parse(reader, format)) {
            Map<String, Integer> headerMap = parser.getHeaderMap();
            for (String required : requiredHeaders) {
                if (headerMap == null || !headerMap.containsKey(required)) {
                    throw BadRequestException.validation("file", "Missing required CSV header: " + required);
                }
            }
            List<CSVRecord> records = parser.getRecords();
            if (records.size() > MAX_ROWS) {
                throw BadRequestException.validation("file", "CSV file exceeds maximum of " + MAX_ROWS + " rows.");
            }
            return records;
        } catch (IOException ex) {
            throw BadRequestException.validation("file", "Unable to read CSV file.");
        }
    }

    private static BufferedReader createUtf8Reader(MultipartFile file) throws IOException {
        InputStream in = file.getInputStream();
        InputStreamReader isr = new InputStreamReader(in, StandardCharsets.UTF_8);
        BufferedReader reader = new BufferedReader(isr);
        reader.mark(1);
        int ch = reader.read();
        if (ch != 0xFEFF && ch != -1) {
            reader.reset();
        }
        return reader;
    }

    public static String sanitizeFormulaCell(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (FORMULA_PREFIXES.contains(raw.charAt(0))) {
            return "'" + raw;
        }
        return raw;
    }
}
