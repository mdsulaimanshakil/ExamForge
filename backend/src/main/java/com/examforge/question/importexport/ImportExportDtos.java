package com.examforge.question.importexport;

import java.util.List;

/** Co-located DTO records for bulk CSV question import validation and results. */
public final class ImportExportDtos {

    private ImportExportDtos() {}

    public record CsvRowError(int rowNumber, String column, String message) {}

    public record CsvImportResult(
            boolean dryRun,
            int totalRows,
            int validCount,
            int errorCount,
            int importedCount,
            List<CsvRowError> errors) {}
}

