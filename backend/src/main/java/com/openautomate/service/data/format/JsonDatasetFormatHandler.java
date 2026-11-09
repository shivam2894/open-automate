package com.openautomate.service.data.format;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.data.TabularDataset;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Component
public class JsonDatasetFormatHandler implements DatasetFormatHandler {

    private final ObjectMapper objectMapper;

    public JsonDatasetFormatHandler() {
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public boolean supports(String format) {
        return format != null && "JSON".equalsIgnoreCase(format.trim());
    }

    @Override
    public TabularDataset parse(InputStream inputStream, String filename)
            throws IOException, DatasetValidationException {
        byte[] bytes = inputStream.readAllBytes();
        if (bytes.length > MAX_FILE_SIZE) {
            throw new DatasetValidationException(
                    "Dataset file exceeds maximum allowed size of 5 MB (" + bytes.length + " bytes)");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(bytes);
        } catch (Exception ex) {
            throw new DatasetValidationException("Malformed JSON dataset: " + ex.getMessage());
        }

        if (root == null || root.isNull()) {
            throw new DatasetValidationException("JSON dataset is empty");
        }

        ArrayNode recordsArray = null;
        String envelopeKey = null;

        if (root.isArray()) {
            recordsArray = (ArrayNode) root;
        } else if (root.isObject()) {
            for (String candidate : List.of("data", "rows", "records", "items", "dataset")) {
                JsonNode child = root.get(candidate);
                if (child != null && child.isArray()) {
                    recordsArray = (ArrayNode) child;
                    envelopeKey = candidate;
                    break;
                }
            }
        }

        if (recordsArray == null) {
            throw new DatasetValidationException(
                    "JSON dataset must be a root array of objects or contain an array envelope ('data', 'rows', 'records', 'items')");
        }

        if (recordsArray.size() == 0) {
            throw new DatasetValidationException("JSON dataset contains no data rows");
        }
        if (recordsArray.size() > MAX_DATASET_ROWS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed rows of " + MAX_DATASET_ROWS);
        }

        Set<String> columnSet = new LinkedHashSet<>();
        for (JsonNode item : recordsArray) {
            if (item.isObject()) {
                for (String fieldName : item.propertyNames()) {
                    columnSet.add(fieldName.trim());
                }
            }
        }

        if (columnSet.isEmpty()) {
            throw new DatasetValidationException("JSON dataset elements must be objects with key-value properties");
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
                throw new DatasetValidationException("Row " + rowIdx + " in JSON array is not a JSON object");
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
                    // Stringify nested object or array
                    valStr = valNode.toString();
                }
                if (valStr.length() > MAX_CELL_LENGTH) {
                    throw new DatasetValidationException("Row " + rowIdx + ", column '" + col
                            + "' exceeds maximum cell length of " + MAX_CELL_LENGTH + " characters");
                }
                row.put(col, valStr);
            }
            rows.add(row);
        }

        long totalCells = (long) rows.size() * columns.size();
        if (totalCells > MAX_DATASET_CELLS) {
            throw new DatasetValidationException("Dataset exceeds maximum allowed cells limit of " + MAX_DATASET_CELLS);
        }

        TabularDataset dataset = new TabularDataset("JSON", null, columns, rows);
        if (envelopeKey != null) {
            dataset.getFormatMetadata().put("envelopeKey", envelopeKey);
        }
        return dataset;
    }

    @Override
    public byte[] serialize(TabularDataset dataset) throws IOException {
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(dataset.getRows());
    }
}
