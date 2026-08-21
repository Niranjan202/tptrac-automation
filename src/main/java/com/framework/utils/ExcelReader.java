package com.framework.utils;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads a downloaded .xlsx into rows keyed by column heading.
 *
 * Written generically rather than for one screen: every "Export to Excel" in TPTrac produces a
 * single sheet with a heading row, so the same reader serves the Download Questions export and
 * any export tab automated later.
 *
 * Values are read through POI's DataFormatter, which returns each cell as the string the user
 * would SEE in Excel. That matters because the comparison is against text scraped from the
 * screen: a numeric cell read raw would come back as "5.0" and never match the "5" on the page.
 */
public final class ExcelReader {

    private final List<String> headers;
    private final List<Map<String, String>> rows;
    private final String sheetName;

    private ExcelReader(String sheetName, List<String> headers, List<Map<String, String>> rows) {
        this.sheetName = sheetName;
        this.headers = headers;
        this.rows = rows;
    }

    /** Reads the first sheet of a workbook. */
    public static ExcelReader read(Path file) {
        return read(file, 0);
    }

    /**
     * Reads one sheet.
     *
     * @param file        the workbook
     * @param sheetIndex  zero-based sheet index
     * @throws IllegalStateException when the file is missing, empty or unreadable — each with a
     *                               message naming the file, because a download that silently
     *                               produced nothing is the failure most worth reporting clearly
     */
    public static ExcelReader read(Path file, int sheetIndex) {
        if (file == null || !Files.exists(file)) {
            throw new IllegalStateException("No exported workbook at: " + file);
        }
        try {
            if (Files.size(file) == 0) {
                throw new IllegalStateException("The exported workbook is empty (0 bytes): " + file);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not size the exported workbook: " + file, e);
        }

        try (InputStream in = Files.newInputStream(file);
             Workbook workbook = WorkbookFactory.create(in)) {

            Sheet sheet = workbook.getSheetAt(sheetIndex);
            DataFormatter formatter = new DataFormatter();

            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new IllegalStateException("The exported workbook has no heading row: " + file);
            }

            List<String> headers = new ArrayList<>();
            for (int c = 0; c < headerRow.getLastCellNum(); c++) {
                headers.add(normalise(formatter.formatCellValue(headerRow.getCell(c))));
            }

            List<Map<String, String>> rows = new ArrayList<>();
            for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlank(row, formatter)) {
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<>();
                for (int c = 0; c < headers.size(); c++) {
                    values.put(headers.get(c),
                            normalise(formatter.formatCellValue(row.getCell(c))));
                }
                rows.add(values);
            }
            return new ExcelReader(sheet.getSheetName(), headers, rows);

        } catch (IOException e) {
            throw new IllegalStateException("Could not read the exported workbook: " + file, e);
        }
    }

    public String getSheetName() {
        return sheetName;
    }

    public List<String> getHeaders() {
        return Collections.unmodifiableList(headers);
    }

    /** Data rows only — the heading row is consumed as the keys. */
    public List<Map<String, String>> getRows() {
        return Collections.unmodifiableList(rows);
    }

    public int getRowCount() {
        return rows.size();
    }

    public boolean hasColumn(String header) {
        return headers.stream().anyMatch(h -> h.equalsIgnoreCase(normalise(header)));
    }

    /** Every value in one column, in row order. */
    public List<String> getColumn(String header) {
        return rows.stream().map(r -> valueOf(r, header)).toList();
    }

    /** The rows whose column equals a value, ignoring case and whitespace differences. */
    public List<Map<String, String>> rowsWhere(String header, String value) {
        String target = normalise(value);
        return rows.stream()
                .filter(r -> valueOf(r, header).equalsIgnoreCase(target))
                .toList();
    }

    public boolean hasRowWhere(String header, String value) {
        return !rowsWhere(header, value).isEmpty();
    }

    /**
     * A row's value for a column, matched case-insensitively.
     *
     * @return the value, or "" when the column is absent — never null, so callers can compare
     *         without guarding
     */
    public static String valueOf(Map<String, String> row, String header) {
        String target = normalise(header);
        for (Map.Entry<String, String> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(target)) {
                return entry.getValue() == null ? "" : entry.getValue();
            }
        }
        return "";
    }

    private static boolean isBlank(Row row, DataFormatter formatter) {
        for (int c = 0; c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            if (cell != null && !formatter.formatCellValue(cell).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Collapses whitespace and normalises the non-breaking spaces this application emits. */
    public static String normalise(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").trim();
    }
}
