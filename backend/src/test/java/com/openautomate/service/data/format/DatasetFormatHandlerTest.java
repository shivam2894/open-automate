package com.openautomate.service.data.format;

import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatasetFormatHandlerTest {

    private DatasetFormatRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new DatasetFormatRegistry();
    }

    @Test
    @DisplayName("Parses CSV and TSV formats with headers and trimmed fields")
    void testCsvAndTsvParsing() throws IOException {
        String csv = "username,role,active\nadmin,ADMIN,true\njohn,USER,false\n";
        DatasetFormatHandler csvHandler = registry.resolveHandler("CSV");
        TabularDataset ds = csvHandler.parse(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), "users.csv");
        assertThat(ds.getColumns()).containsExactly("username", "role", "active");
        assertThat(ds.getRows()).hasSize(2);
        assertThat(ds.getRows().get(0)).containsEntry("username", "admin").containsEntry("role", "ADMIN");

        String tsv = "id\tname\tscore\n1\tAlice\t98.5\n2\tBob\t85.0\n";
        DatasetFormatHandler tsvHandler = registry.resolveHandler("TSV");
        TabularDataset tsvDs = tsvHandler.parse(new ByteArrayInputStream(tsv.getBytes(StandardCharsets.UTF_8)), "scores.tsv");
        assertThat(tsvDs.getColumns()).containsExactly("id", "name", "score");
        assertThat(tsvDs.getRows()).hasSize(2);
        assertThat(tsvDs.getRows().get(1)).containsEntry("name", "Bob");
    }

    @Test
    @DisplayName("Parses JSON array and nested wrapper envelope")
    void testJsonParsing() throws IOException {
        String jsonArray = "[{\"name\":\"Alpha\",\"val\":\"10\"},{\"name\":\"Beta\",\"val\":\"20\"}]";
        DatasetFormatHandler jsonHandler = registry.resolveHandler("JSON");
        TabularDataset ds = jsonHandler.parse(new ByteArrayInputStream(jsonArray.getBytes(StandardCharsets.UTF_8)), "data.json");
        assertThat(ds.getColumns()).contains("name", "val");
        assertThat(ds.getRows()).hasSize(2);

        String jsonEnvelope = "{\"data\":[{\"id\":\"101\",\"status\":\"OK\"},{\"id\":\"102\",\"status\":\"FAIL\"}]}";
        TabularDataset dsEnv = jsonHandler.parse(new ByteArrayInputStream(jsonEnvelope.getBytes(StandardCharsets.UTF_8)), "envelope.json");
        assertThat(dsEnv.getColumns()).contains("id", "status");
        assertThat(dsEnv.getRows()).hasSize(2);
    }

    @Test
    @DisplayName("Parses XML documents with repeating records")
    void testXmlParsing() throws IOException {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <records>
                    <record>
                        <user>alice</user>
                        <email>alice@example.com</email>
                    </record>
                    <record>
                        <user>bob</user>
                        <email>bob@example.com</email>
                    </record>
                </records>
                """;
        DatasetFormatHandler xmlHandler = registry.resolveHandler("XML");
        TabularDataset ds = xmlHandler.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "records.xml");
        assertThat(ds.getColumns()).contains("user", "email");
        assertThat(ds.getRows()).hasSize(2);
        assertThat(ds.getRows().get(0)).containsEntry("user", "alice");
    }

    @Test
    @DisplayName("Defends against XML XXE attacks")
    void testXmlXxeDefense() {
        String evilXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE foo [
                    <!ELEMENT foo ANY >
                    <!ENTITY xxe SYSTEM "file:///etc/passwd" >]>
                <records>
                    <record>
                        <user>&xxe;</user>
                    </record>
                </records>
                """;
        DatasetFormatHandler xmlHandler = registry.resolveHandler("XML");
        assertThatThrownBy(() -> xmlHandler.parse(new ByteArrayInputStream(evilXml.getBytes(StandardCharsets.UTF_8)), "evil.xml"))
                .isInstanceOf(DatasetValidationException.class);
    }

    @Test
    @DisplayName("Parses YAML documents with records")
    void testYamlParsing() throws IOException {
        String yaml = """
                - id: "1"
                  color: "red"
                - id: "2"
                  color: "blue"
                """;
        DatasetFormatHandler yamlHandler = registry.resolveHandler("YAML");
        TabularDataset ds = yamlHandler.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "colors.yaml");
        assertThat(ds.getColumns()).contains("id", "color");
        assertThat(ds.getRows()).hasSize(2);
    }

    @Test
    @DisplayName("Rejects YAML documents with custom type tags")
    void testYamlCustomTypeTagsRejected() {
        String dangerousYaml = "!!com.example.Exploit [1, 2, 3]";
        DatasetFormatHandler yamlHandler = registry.resolveHandler("YAML");
        assertThatThrownBy(() -> yamlHandler.parse(new ByteArrayInputStream(dangerousYaml.getBytes(StandardCharsets.UTF_8)), "exploit.yaml"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("custom type tags");
    }

    @Test
    @DisplayName("Parses Excel XLSX extracting cached formula values and literal cells")
    void testExcelParsingWithFormulas() throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("TestData");

        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue("product");
        header.createCell(1).setCellValue("price");
        header.createCell(2).setCellValue("tax");
        header.createCell(3).setCellValue("total");

        Row row1 = sheet.createRow(1);
        row1.createCell(0).setCellValue("Widget");
        row1.createCell(1).setCellValue(100.0);
        row1.createCell(2).setCellValue(10.0);
        Cell formulaCell = row1.createCell(3);
        formulaCell.setCellFormula("B2+C2");
        // Pre-cache formula evaluation result per specification contract
        formulaCell.setCellValue(110.0);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        DatasetFormatHandler excelHandler = registry.resolveHandler("XLSX");
        TabularDataset ds = excelHandler.parse(new ByteArrayInputStream(out.toByteArray()), "orders.xlsx");

        assertThat(ds.getColumns()).containsExactly("product", "price", "tax", "total");
        assertThat(ds.getRows()).hasSize(1);
        assertThat(ds.getRows().get(0)).containsEntry("product", "Widget");
        assertThat(ds.getRows().get(0).get("total")).contains("110");
    }

    @Test
    @DisplayName("Rejects Excel formula with error like #VALUE! or #REF!")
    void testExcelFormulaErrorRejected() throws IOException {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("TestData");

        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue("name");
        header.createCell(1).setCellValue("calc");

        Row row1 = sheet.createRow(1);
        row1.createCell(0).setCellValue("BadCalc");
        Cell formulaCell = row1.createCell(1);
        formulaCell.setCellFormula("1/0");
        formulaCell.setCellErrorValue(FormulaError.DIV0.getCode());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        DatasetFormatHandler excelHandler = registry.resolveHandler("XLSX");
        assertThatThrownBy(() -> excelHandler.parse(new ByteArrayInputStream(out.toByteArray()), "err.xlsx"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("Formula evaluated to spreadsheet error");
    }

    @Test
    @DisplayName("Enforces row and column limits")
    void testDatasetBounds() {
        StringBuilder csv = new StringBuilder();
        // 101 columns (exceeds MAX_DATASET_COLUMNS = 100)
        for (int i = 0; i < 101; i++) {
            csv.append("col").append(i).append(i == 100 ? "\n" : ",");
        }
        for (int i = 0; i < 101; i++) {
            csv.append("val").append(i).append(i == 100 ? "\n" : ",");
        }

        DatasetFormatHandler csvHandler = registry.resolveHandler("CSV");
        assertThatThrownBy(() -> csvHandler.parse(new ByteArrayInputStream(csv.toString().getBytes(StandardCharsets.UTF_8)), "wide.csv"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("exceeds maximum allowed columns");
    }

    @Test
    @DisplayName("Rejects dataset exceeding maximum allowed rows (500 rows)")
    void testMaxRowsLimitExceeded() {
        StringBuilder csv = new StringBuilder("id,name\n");
        for (int i = 1; i <= 501; i++) {
            csv.append(i).append(",user").append(i).append("\n");
        }
        DatasetFormatHandler csvHandler = registry.resolveHandler("CSV");
        assertThatThrownBy(() -> csvHandler.parse(new ByteArrayInputStream(csv.toString().getBytes(StandardCharsets.UTF_8)), "too_many_rows.csv"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("exceeds maximum allowed rows of 500");
    }

    @Test
    @DisplayName("Rejects dataset exceeding maximum cell content length (32,768 characters)")
    void testMaxCellLengthExceeded() {
        String longString = "A".repeat(32_769);
        String csv = "id,data\n1," + longString + "\n";
        DatasetFormatHandler csvHandler = registry.resolveHandler("CSV");
        assertThatThrownBy(() -> csvHandler.parse(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), "long_cell.csv"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("exceeds maximum cell length of 32768 characters");
    }

    @Test
    @DisplayName("Rejects dataset exceeding maximum allowed file size of 5 MB")
    void testMaxFileSizeExceeded() {
        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        DatasetFormatHandler csvHandler = registry.resolveHandler("CSV");
        assertThatThrownBy(() -> csvHandler.parse(new ByteArrayInputStream(oversized), "huge.csv"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("exceeds maximum allowed size of 5 MB");
    }

    @Test
    @DisplayName("Rejects macro-enabled Excel spreadsheets (.xlsm)")
    void testXlsmSpreadsheetRejected() {
        DatasetFormatHandler excelHandler = registry.resolveHandler("XLSX");
        byte[] dummy = "dummy content".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> excelHandler.parse(new ByteArrayInputStream(dummy), "macro.xlsm"))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("Macro-enabled spreadsheet (.xlsm) is not supported");
    }

    @Test
    @DisplayName("Rejects Excel formula with missing cached result")
    void testExcelFormulaMissingCachedResultRejected() {
        ExcelDatasetFormatHandler excelHandler = new ExcelDatasetFormatHandler();
        Cell mockCell = org.mockito.Mockito.mock(Cell.class);
        org.mockito.Mockito.when(mockCell.getCellType()).thenReturn(CellType.FORMULA);
        org.mockito.Mockito.when(mockCell.getCachedFormulaResultType())
                .thenThrow(new IllegalStateException("Cannot get a cached formula result from an empty formula cell"));

        assertThatThrownBy(() -> excelHandler.extractCellValue(mockCell, 2, 1))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("Formula cell has no cached evaluation result");

        Cell mockBlankFormulaCell = org.mockito.Mockito.mock(Cell.class);
        org.mockito.Mockito.when(mockBlankFormulaCell.getCellType()).thenReturn(CellType.FORMULA);
        org.mockito.Mockito.when(mockBlankFormulaCell.getCachedFormulaResultType()).thenReturn(CellType.BLANK);

        assertThatThrownBy(() -> excelHandler.extractCellValue(mockBlankFormulaCell, 2, 1))
                .isInstanceOf(DatasetValidationException.class)
                .hasMessageContaining("Formula cell has no cached evaluation result");
    }

    @Test
    @DisplayName("Supports YML extension as alias for YAML format")
    void testYmlExtensionSupport() throws IOException {
        String yaml = """
                - id: "10"
                  city: "Tokyo"
                """;
        DatasetFormatHandler ymlHandler = registry.resolveHandler("test.yml");
        TabularDataset ds = ymlHandler.parse(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "test.yml");
        assertThat(ds.getColumns()).contains("id", "city");
        assertThat(ds.getRows()).hasSize(1);
        assertThat(ds.getRows().get(0)).containsEntry("city", "Tokyo");
    }
}
