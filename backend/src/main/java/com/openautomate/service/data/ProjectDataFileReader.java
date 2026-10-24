package com.openautomate.service.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvParser;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;
import com.openautomate.exception.DataFileNotFoundException;
import com.openautomate.exception.DataFileTooLargeException;
import com.openautomate.exception.DataRowLimitExceededException;
import com.openautomate.exception.DatasetParseException;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.data.DataProviderType;
import com.openautomate.service.git.GitRepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Standardized reader for CSV and JSON datasets stored within project workspaces.
 * Enforces strict project workspace boundary checks via .toRealPath(),
 * bounded file buffering (5 MB limit), complete-file SHA-256 calculation,
 * and max row enforcement (500 rows limit).
 */
@Component
public class ProjectDataFileReader {

    private static final Logger log = LoggerFactory.getLogger(ProjectDataFileReader.class);

    public static final int MAX_DATASET_SIZE_BYTES = 5 * 1024 * 1024; // 5 MB hard limit
    public static final int MAX_DATASET_ROWS = 500; // 500 rows hard limit

    private final GitRepositoryService gitRepositoryService;
    private final ObjectMapper objectMapper;
    private final CsvMapper csvMapper;

    @Autowired
    public ProjectDataFileReader(GitRepositoryService gitRepositoryService, ObjectMapper objectMapper) {
        this.gitRepositoryService = gitRepositoryService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.csvMapper = CsvMapper.builder()
                .enable(CsvParser.Feature.TRIM_SPACES)
                .build();
    }

    public ProjectDataFileReader() {
        this(null, new ObjectMapper());
    }

    /**
     * Reads, verifies, and parses a dataset referenced by a DataProviderConfig.
     */
    public DatasetParseResult readDataset(Path projectPath, DataProviderConfig config) {
        if (config == null || config.getFile() == null || config.getFile().trim().isEmpty()) {
            throw new IllegalArgumentException("DataProviderConfig and dataset file path must not be null or blank");
        }

        String rawFilePath = config.getFile().trim();
        DataProviderType declaredType = config.getType();

        return readDataset(projectPath, rawFilePath, declaredType);
    }

    /**
     * Reads, verifies, and parses a dataset by relative file path and optional format hint.
     */
    public DatasetParseResult readDataset(Path projectPath, String relativeFilePath, DataProviderType formatHint) {
        if (projectPath == null) {
            throw new IllegalArgumentException("ProjectPath must not be null");
        }
        if (relativeFilePath == null || relativeFilePath.trim().isEmpty()) {
            throw new IllegalArgumentException("Dataset file path must not be null or blank");
        }

        String sanitizedRelativePath = relativeFilePath.trim();

        // 1. Acquire project lock
        ReentrantLock lock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
        if (lock != null) {
            lock.lock();
        }

        try {
            // 2. Canonical Real Path & Path Traversal / Symlink Escape Defense
            Path projectReal;
            Path fileReal;
            try {
                if (!Files.exists(projectPath)) {
                    throw new DataFileNotFoundException("Project directory does not exist: " + projectPath);
                }
                projectReal = projectPath.toRealPath();

                Path resolvedPath = projectPath.resolve(sanitizedRelativePath).normalize();
                if (!Files.exists(resolvedPath)) {
                    throw new DataFileNotFoundException("Dataset file not found: " + sanitizedRelativePath);
                }
                if (Files.isDirectory(resolvedPath)) {
                    throw new IllegalArgumentException("Dataset path points to a directory, not a file: " + sanitizedRelativePath);
                }
                fileReal = resolvedPath.toRealPath();
            } catch (IOException ioe) {
                throw new DataFileNotFoundException("Failed to resolve dataset file: " + sanitizedRelativePath + " (" + ioe.getMessage() + ")");
            }

            if (!fileReal.startsWith(projectReal)) {
                throw new SecurityException("Path traversal / symlink escape attempt: " + sanitizedRelativePath);
            }

            // 3. Stage 1: Bounded Complete File Buffering & SHA-256 Calculation
            byte[] completeFileBytes;
            String completeSha256;
            try (InputStream in = Files.newInputStream(fileReal)) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int totalBytes = 0;
                int read;
                while ((read = in.read(chunk)) != -1) {
                    totalBytes += read;
                    if (totalBytes > MAX_DATASET_SIZE_BYTES) {
                        throw new DataFileTooLargeException(
                                String.format("Dataset file '%s' exceeds 5 MB limit (%d bytes)", sanitizedRelativePath, totalBytes)
                        );
                    }
                    buffer.write(chunk, 0, read);
                }
                completeFileBytes = buffer.toByteArray();

                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] digest = md.digest(completeFileBytes);
                completeSha256 = HexFormat.of().formatHex(digest);
            } catch (NoSuchAlgorithmException nsae) {
                throw new IllegalStateException("SHA-256 algorithm not available", nsae);
            } catch (IOException ioe) {
                throw new DatasetParseException("Failed to read dataset file: " + sanitizedRelativePath, ioe);
            }

            // 4. Determine format (from hint or file extension)
            DataProviderType effectiveType = formatHint;
            if (effectiveType == null) {
                String lower = sanitizedRelativePath.toLowerCase();
                if (lower.endsWith(".csv")) {
                    effectiveType = DataProviderType.CSV;
                } else if (lower.endsWith(".json")) {
                    effectiveType = DataProviderType.JSON;
                } else {
                    effectiveType = DataProviderType.CSV; // Default fallback
                }
            }

            // 5. Stage 2: Parse the identical verified byte array
            if (effectiveType == DataProviderType.CSV) {
                return parseCsv(sanitizedRelativePath, completeFileBytes, completeSha256);
            } else {
                return parseJson(sanitizedRelativePath, completeFileBytes, completeSha256);
            }

        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }
    }

    private DatasetParseResult parseCsv(String filePath, byte[] bytes, String sha256) {
        if (bytes.length == 0) {
            return new DatasetParseResult("CSV", filePath, sha256, 0, Collections.emptyList(), Collections.emptyList());
        }

        try (InputStream in = new ByteArrayInputStream(bytes)) {
            CsvSchema schema = CsvSchema.emptySchema().withHeader();
            com.fasterxml.jackson.databind.MappingIterator<Map<String, String>> iterator =
                    csvMapper.readerFor(Map.class).with(schema).readValues(in);

            List<String> columns = new ArrayList<>();
            List<Map<String, String>> rows = new ArrayList<>();

            // Extract column names from header schema
            CsvSchema actualSchema = iterator.getParser().getSchema() instanceof CsvSchema
                    ? (CsvSchema) iterator.getParser().getSchema()
                    : schema;
            for (int c = 0; c < actualSchema.size(); c++) {
                columns.add(actualSchema.columnName(c));
            }

            int rowCount = 0;
            while (iterator.hasNext()) {
                rowCount++;
                if (rowCount > MAX_DATASET_ROWS) {
                    throw new DataRowLimitExceededException(
                            String.format("Dataset '%s' exceeds 500 row limit (stopped at row %d)", filePath, rowCount)
                    );
                }

                Map<String, String> row = iterator.next();
                Map<String, String> cleanRow = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : row.entrySet()) {
                    String key = entry.getKey() != null ? entry.getKey().trim() : "";
                    String val = entry.getValue() != null ? entry.getValue() : "";
                    if (!key.isEmpty()) {
                        cleanRow.put(key, val);
                        if (!columns.contains(key)) {
                            columns.add(key);
                        }
                    }
                }
                rows.add(cleanRow);
            }

            return new DatasetParseResult("CSV", filePath, sha256, rows.size(), columns, rows);

        } catch (DataRowLimitExceededException dre) {
            throw dre;
        } catch (Exception ex) {
            throw new DatasetParseException("Failed to parse CSV dataset: " + ex.getMessage(), ex);
        }
    }

    private DatasetParseResult parseJson(String filePath, byte[] bytes, String sha256) {
        if (bytes.length == 0) {
            return new DatasetParseResult("JSON", filePath, sha256, 0, Collections.emptyList(), Collections.emptyList());
        }

        try (InputStream in = new ByteArrayInputStream(bytes)) {
            JsonNode root = objectMapper.readTree(in);
            if (root == null || root.isNull()) {
                return new DatasetParseResult("JSON", filePath, sha256, 0, Collections.emptyList(), Collections.emptyList());
            }

            JsonNode arrayNode = null;
            if (root.isArray()) {
                arrayNode = root;
            } else if (root.isObject()) {
                // If it's an object, look for array fields like "data", "rows", "items", "records"
                for (String candidate : List.of("data", "rows", "items", "records", "testCases", "users")) {
                    if (root.has(candidate) && root.get(candidate).isArray()) {
                        arrayNode = root.get(candidate);
                        break;
                    }
                }
                if (arrayNode == null) {
                    // Check if object is a single record
                    arrayNode = objectMapper.createArrayNode().add(root);
                }
            } else {
                throw new DatasetParseException("JSON dataset must be an array of objects or an object containing an array");
            }

            List<String> columns = new ArrayList<>();
            List<Map<String, String>> rows = new ArrayList<>();

            int rowCount = 0;
            for (JsonNode element : arrayNode) {
                rowCount++;
                if (rowCount > MAX_DATASET_ROWS) {
                    throw new DataRowLimitExceededException(
                            String.format("Dataset '%s' exceeds 500 row limit (stopped at row %d)", filePath, rowCount)
                    );
                }

                if (!element.isObject()) {
                    throw new DatasetParseException("Row " + rowCount + " in JSON dataset is not an object");
                }

                Map<String, String> row = new LinkedHashMap<>();
                Iterator<Map.Entry<String, JsonNode>> fields = element.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> field = fields.next();
                    String key = field.getKey();
                    JsonNode valueNode = field.getValue();
                    String val = valueNode.isNull() ? "" : (valueNode.isValueNode() ? valueNode.asText() : valueNode.toString());
                    row.put(key, val);
                    if (!columns.contains(key)) {
                        columns.add(key);
                    }
                }
                rows.add(row);
            }

            return new DatasetParseResult("JSON", filePath, sha256, rows.size(), columns, rows);

        } catch (DataRowLimitExceededException dre) {
            throw dre;
        } catch (DatasetParseException dpe) {
            throw dpe;
        } catch (Exception ex) {
            throw new DatasetParseException("Failed to parse JSON dataset: " + ex.getMessage(), ex);
        }
    }
}
