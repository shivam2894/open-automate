package com.openautomate.service.data.format;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class YamlDatasetFormatHandler implements DatasetFormatHandler {

    private final YAMLMapper yamlMapper;

    public YamlDatasetFormatHandler() {
        this.yamlMapper = new YAMLMapper();
    }

    @Override
    public boolean supports(String format) {
        if (format == null) return false;
        String normalized = format.trim().toUpperCase(Locale.ROOT);
        return "YAML".equals(normalized) || "YML".equals(normalized);
    }

    @Override
    public TabularDataset parse(InputStream inputStream, String filename) throws IOException, DatasetValidationException {
        byte[] bytes = inputStream.readAllBytes();
        if (bytes.length > MAX_FILE_SIZE) {
            throw new DatasetValidationException("Dataset file exceeds maximum allowed size of 5 MB (" + bytes.length + " bytes)");
        }

        String content = new String(bytes, StandardCharsets.UTF_8);

        // Security check for dangerous custom tags
        if (content.contains("!!") || content.contains("!<!")) {
            throw new DatasetValidationException("YAML custom type tags (!!, !<) are strictly forbidden for security reasons");
        }

        JsonNode root;
        try {
            root = yamlMapper.readTree(content);
        } catch (Exception ex) {
            throw new DatasetValidationException("Malformed YAML dataset: " + ex.getMessage());
        }

        if (root == null || root.isNull()) {
            throw new DatasetValidationException("YAML dataset is empty");
        }

        JsonNode recordsArray = null;
        if (root.isArray()) {
            recordsArray = root;
        } else if (root.isObject()) {
            for (String candidate : List.of("data", "rows", "records", "items", "dataset")) {
                JsonNode child = root.get(candidate);
                if (child != null && child.isArray()) {
                    recordsArray = child;
                    break;
                }
            }
        }

        if (recordsArray == null || !recordsArray.isArray()) {
            throw new DatasetValidationException("YAML dataset must be a root list of maps or contain a list envelope ('data', 'rows', 'records', 'items')");
        }

        if (recordsArray.size() == 0) {
            throw new DatasetValidationException("YAML dataset contains no data rows");
        }
        if (recordsArray.size() > MAX_DATASET_ROWS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed rows of " + MAX_DATASET_ROWS);
        }

        Set<String> columnSet = new LinkedHashSet<>();
        for (JsonNode item : recordsArray) {
            if (item.isObject()) {
                Iterator<String> fieldNames = item.fieldNames();
                while (fieldNames.hasNext()) {
                    columnSet.add(fieldNames.next().trim());
                }
            }
        }

        if (columnSet.isEmpty()) {
            throw new DatasetValidationException("YAML dataset elements must be maps with key-value properties");
        }
        if (columnSet.size() > MAX_DATASET_COLUMNS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed columns of " + MAX_DATASET_COLUMNS);
        }

        List<String> columns = new ArrayList<>(columnSet);
        List<Map<String, String>> rows = new ArrayList<>();

        int rowIdx = 0;
        for (JsonNode item : recordsArray) {
            rowIdx++;
            if (!item.isObject()) {
                throw new DatasetValidationException("Row " + rowIdx + " in YAML sequence is not a map");
            }
            Map<String, String> row = new LinkedHashMap<>();
            for (String col : columns) {
                JsonNode valNode = item.get(col);
                String valStr;
                if (valNode == null || valNode.isNull()) {
                    valStr = "";
                } else if (valNode.isValueNode()) {
                    valStr = valNode.asText();
                } else {
                    valStr = valNode.toString();
                }
                if (valStr.length() > MAX_CELL_LENGTH) {
                    throw new DatasetValidationException("Row " + rowIdx + ", column '" + col + "' exceeds maximum cell length of " + MAX_CELL_LENGTH + " characters");
                }
                row.put(col, valStr);
            }
            rows.add(row);
        }

        long totalCells = (long) rows.size() * columns.size();
        if (totalCells > MAX_DATASET_CELLS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed cells limit of " + MAX_DATASET_CELLS);
        }

        return new TabularDataset("YAML", null, columns, rows);
    }

    @Override
    public byte[] serialize(TabularDataset dataset) throws IOException {
        return yamlMapper.writeValueAsBytes(dataset.getRows());
    }
}
