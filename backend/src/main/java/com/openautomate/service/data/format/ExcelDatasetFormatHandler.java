package com.openautomate.service.data.format;

import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Component
public class ExcelDatasetFormatHandler implements DatasetFormatHandler {

    private final DataFormatter dataFormatter;

    public ExcelDatasetFormatHandler() {
        this.dataFormatter = new DataFormatter();
    }

    @Override
    public boolean supports(String format) {
        if (format == null) return false;
        String normalized = format.trim().toUpperCase(Locale.ROOT);
        return "XLS".equals(normalized) || "XLSX".equals(normalized);
    }

    @Override
    public TabularDataset parse(InputStream inputStream, String filename) throws IOException, DatasetValidationException {
        if (filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsm")) {
            throw new DatasetValidationException("Macro-enabled spreadsheet (.xlsm) is not supported for security reasons");
        }

        byte[] bytes = inputStream.readAllBytes();
        if (bytes.length > MAX_FILE_SIZE) {
            throw new DatasetValidationException("Dataset file exceeds maximum allowed size of 5 MB (" + bytes.length + " bytes)");
        }

        // Configure ZIP Bomb defenses
        ZipSecureFile.setMinInflateRatio(0.01);
        ZipSecureFile.setMaxEntrySize(10 * 1024 * 1024);

        Workbook workbook;
        try {
            workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes));
        } catch (EncryptedDocumentException ex) {
            throw new DatasetValidationException("Encrypted or password-protected spreadsheets are not supported");
        } catch (Exception ex) {
            throw new DatasetValidationException("Failed to read Excel workbook: " + ex.getMessage());
        }

        try {
            if (workbook.getNumberOfSheets() == 0) {
                throw new DatasetValidationException("Excel workbook contains no sheets");
            }
            if (workbook.getNumberOfSheets() > 10) {
                throw new DatasetValidationException("Excel workbook exceeds maximum allowed sheets limit of 10");
            }

            // Find first sheet with data
            Sheet sheet = null;
            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                Sheet candidate = workbook.getSheetAt(s);
                if (candidate.getPhysicalNumberOfRows() > 0) {
                    sheet = candidate;
                    break;
                }
            }

            if (sheet == null) {
                throw new DatasetValidationException("Excel workbook contains no data rows in any sheet");
            }

            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null || headerRow.getPhysicalNumberOfCells() == 0) {
                throw new DatasetValidationException("First row of Excel sheet '" + sheet.getSheetName() + "' contains no column headers");
            }

            int lastCellNum = headerRow.getLastCellNum();
            if (lastCellNum > MAX_DATASET_COLUMNS) {
                throw new DatasetValidationException("Dataset exceeds maximum allowed columns of " + MAX_DATASET_COLUMNS);
            }

            List<String> columns = new ArrayList<>();
            for (int c = 0; c < lastCellNum; c++) {
                Cell cell = headerRow.getCell(c);
                String colName = cell != null ? dataFormatter.formatCellValue(cell).trim() : "";
                if (colName.isBlank()) {
                    colName = "Column_" + (c + 1);
                }
                columns.add(colName);
            }

            List<Map<String, String>> rows = new ArrayList<>();
            int firstDataRow = sheet.getFirstRowNum() + 1;
            int lastRowNum = sheet.getLastRowNum();

            int rowCount = 0;
            for (int r = firstDataRow; r <= lastRowNum; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue; // Skip entirely blank rows
                }

                rowCount++;
                if (rowCount > MAX_DATASET_ROWS) {
                    throw new DatasetValidationException("Dataset exceeds maximum allowed rows of " + MAX_DATASET_ROWS);
                }

                Map<String, String> rowData = new LinkedHashMap<>();
                boolean hasAnyData = false;

                for (int c = 0; c < columns.size(); c++) {
                    String colName = columns.get(c);
                    Cell cell = row.getCell(c);
                    String val = extractCellValue(cell, r + 1, c + 1);
                    if (!val.isBlank()) {
                        hasAnyData = true;
                    }
                    if (val.length() > MAX_CELL_LENGTH) {
                        throw new DatasetValidationException("Row " + (r + 1) + ", column '" + colName + "' exceeds maximum cell length of " + MAX_CELL_LENGTH + " characters");
                    }
                    rowData.put(colName, val);
                }

                if (hasAnyData) {
                    rows.add(rowData);
                }
            }

            if (rows.isEmpty()) {
                throw new DatasetValidationException("Excel sheet contains no data rows");
            }

            long totalCells = (long) rows.size() * columns.size();
            if (totalCells > MAX_DATASET_CELLS) {
                throw new DatasetValidationException("Dataset exceeds maximum allowed cells limit of " + MAX_DATASET_CELLS);
            }

            String format = (workbook instanceof HSSFWorkbook) ? "XLS" : "XLSX";
            TabularDataset dataset = new TabularDataset(format, null, columns, rows);
            dataset.getFormatMetadata().put("sheetName", sheet.getSheetName());
            return dataset;

        } finally {
            try {
                workbook.close();
            } catch (Exception ignored) {
            }
        }
    }

    String extractCellValue(Cell cell, int rowNum, int colNum) {
        if (cell == null) {
            return "";
        }

        CellType type = cell.getCellType();
        if (type == CellType.BLANK) {
            return "";
        }

        if (type == CellType.FORMULA) {
            CellType cachedType;
            try {
                cachedType = cell.getCachedFormulaResultType();
            } catch (IllegalStateException ex) {
                // Thrown by POI 5.3.0 when formula cell lacks cached <v> tag in OOXML
                cachedType = null;
            }

            if (cachedType == null || cachedType == CellType.BLANK || cachedType == CellType._NONE) {
                throw new DatasetValidationException("Row " + rowNum + ", Column " + colNum + ": Formula cell has no cached evaluation result. Please calculate and save the workbook in Excel before importing, or supply literal values.");
            }

            if (cachedType == CellType.ERROR) {
                String errorStr = "ERROR";
                try {
                    errorStr = FormulaError.forInt(cell.getErrorCellValue()).getString();
                } catch (Exception ignored) {
                }
                throw new DatasetValidationException("Row " + rowNum + ", Column " + colNum + ": Formula evaluated to spreadsheet error '" + errorStr + "' in workbook. Resolve formula errors before importing.");
            }

            if (cachedType == CellType.NUMERIC) {
                if (DateUtil.isCellDateFormatted(cell)) {
                    Date date = cell.getDateCellValue();
                    return date != null ? date.toInstant().toString() : "";
                }
                return dataFormatter.formatRawCellContents(cell.getNumericCellValue(), cell.getCellStyle().getDataFormat(), cell.getCellStyle().getDataFormatString());
            }

            if (cachedType == CellType.STRING) {
                return cell.getStringCellValue() != null ? cell.getStringCellValue() : "";
            }

            if (cachedType == CellType.BOOLEAN) {
                return String.valueOf(cell.getBooleanCellValue());
            }

            return "";
        }

        if (type == CellType.ERROR) {
            String errorStr = "ERROR";
            try {
                errorStr = FormulaError.forInt(cell.getErrorCellValue()).getString();
            } catch (Exception ignored) {
            }
            throw new DatasetValidationException("Row " + rowNum + ", Column " + colNum + ": Cell contains spreadsheet error '" + errorStr + "'. Resolve errors before importing.");
        }

        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            Date date = cell.getDateCellValue();
            return date != null ? date.toInstant().toString() : "";
        }

        return dataFormatter.formatCellValue(cell);
    }

    @Override
    public byte[] serialize(TabularDataset dataset) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            String sheetName = (String) dataset.getFormatMetadata().getOrDefault("sheetName", "Dataset");
            Sheet sheet = workbook.createSheet(sheetName);

            // Row 0: Headers
            Row headerRow = sheet.createRow(0);
            for (int c = 0; c < dataset.getColumns().size(); c++) {
                Cell cell = headerRow.createCell(c, CellType.STRING);
                cell.setCellValue(dataset.getColumns().get(c));
            }

            // Subsequent rows: Data
            for (int r = 0; r < dataset.getRows().size(); r++) {
                Row row = sheet.createRow(r + 1);
                Map<String, String> rowData = dataset.getRows().get(r);
                for (int c = 0; c < dataset.getColumns().size(); c++) {
                    String col = dataset.getColumns().get(c);
                    String val = rowData.getOrDefault(col, "");
                    Cell cell = row.createCell(c, CellType.STRING);
                    // Always set as literal string, preventing formula injection
                    cell.setCellValue(val);
                }
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
