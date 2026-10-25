package com.openautomate.service.data.format;

import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvParser;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class CsvDatasetFormatHandler implements DatasetFormatHandler {

    private final CsvMapper csvMapper;

    public CsvDatasetFormatHandler() {
        this.csvMapper = new CsvMapper();
        this.csvMapper.enable(CsvParser.Feature.TRIM_SPACES);
        this.csvMapper.enable(CsvParser.Feature.SKIP_EMPTY_LINES);
    }

    @Override
    public boolean supports(String format) {
        if (format == null) return false;
        String normalized = format.trim().toUpperCase(Locale.ROOT);
        return "CSV".equals(normalized) || "TSV".equals(normalized);
    }

    @Override
    public TabularDataset parse(InputStream inputStream, String filename) throws IOException, DatasetValidationException {
        char delimiter = (filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".tsv")) ? '\t' : ',';
        byte[] bytes = inputStream.readAllBytes();
        if (bytes.length > MAX_FILE_SIZE) {
            throw new DatasetValidationException("Dataset file exceeds maximum allowed size of 5 MB (" + bytes.length + " bytes)");
        }

        // Sanitize null bytes
        String content = new String(bytes, StandardCharsets.UTF_8).replace("\0", "");
        if (content.isBlank()) {
            throw new DatasetValidationException("Dataset file is empty");
        }

        CsvSchema schema = CsvSchema.emptySchema()
                .withHeader()
                .withColumnSeparator(delimiter);

        List<Map<String, String>> rows = new ArrayList<>();
        List<String> headers = new ArrayList<>();

        try (MappingIterator<Map<String, String>> it = csvMapper.readerFor(Map.class).with(schema).readValues(content)) {
            CsvSchema actualSchema = it.getParser().getSchema() instanceof CsvSchema ? (CsvSchema) it.getParser().getSchema() : null;
            if (actualSchema != null) {
                for (int i = 0; i < actualSchema.size(); i++) {
                    headers.add(actualSchema.columnName(i).trim());
                }
            }

            int rowIdx = 0;
            while (it.hasNext()) {
                rowIdx++;
                if (rowIdx > MAX_DATASET_ROWS) {
                    throw new DatasetValidationException("Dataset exceeds maximum allowed rows of " + MAX_DATASET_ROWS);
                }
                Map<String, String> rawRow = it.next();
                if (headers.isEmpty() && !rawRow.isEmpty()) {
                    headers.addAll(rawRow.keySet());
                }

                if (headers.size() > MAX_DATASET_COLUMNS) {
                    throw new DatasetValidationException("Dataset exceeds maximum allowed columns of " + MAX_DATASET_COLUMNS);
                }

                Map<String, String> row = new LinkedHashMap<>();
                for (String header : headers) {
                    String val = rawRow.get(header);
                    if (val != null) {
                        if (val.length() > MAX_CELL_LENGTH) {
                            throw new DatasetValidationException("Row " + rowIdx + ", column '" + header + "' exceeds maximum cell length of " + MAX_CELL_LENGTH + " characters");
                        }
                        row.put(header, val);
                    } else {
                        row.put(header, "");
                    }
                }
                rows.add(row);
            }
        } catch (Exception ex) {
            if (ex instanceof DatasetValidationException) throw (DatasetValidationException) ex;
            throw new DatasetValidationException("Failed to parse CSV/TSV dataset: " + ex.getMessage());
        }

        if (headers.isEmpty()) {
            throw new DatasetValidationException("Dataset contains no header columns");
        }
        if (rows.isEmpty()) {
            throw new DatasetValidationException("Dataset contains no data rows");
        }

        long totalCells = (long) rows.size() * headers.size();
        if (totalCells > MAX_DATASET_CELLS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed cells limit of " + MAX_DATASET_CELLS);
        }

        String format = delimiter == '\t' ? "TSV" : "CSV";
        TabularDataset dataset = new TabularDataset(format, null, headers, rows);
        dataset.getFormatMetadata().put("delimiter", String.valueOf(delimiter));
        return dataset;
    }

    @Override
    public byte[] serialize(TabularDataset dataset) throws IOException {
        char delimiter = "TSV".equalsIgnoreCase(dataset.getFormat()) ? '\t' : ',';
        CsvSchema.Builder schemaBuilder = CsvSchema.builder().setUseHeader(true).setColumnSeparator(delimiter);
        for (String col : dataset.getColumns()) {
            schemaBuilder.addColumn(col);
        }
        CsvSchema schema = schemaBuilder.build();

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        csvMapper.writer(schema).writeValue(out, dataset.getRows());
        return out.toByteArray();
    }
}
