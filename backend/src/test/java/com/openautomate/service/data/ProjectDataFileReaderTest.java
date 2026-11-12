package com.openautomate.service.data;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.exception.DataFileNotFoundException;
import com.openautomate.exception.DataFileTooLargeException;
import com.openautomate.exception.DataRowLimitExceededException;
import com.openautomate.exception.DatasetParseException;
import com.openautomate.model.data.DataProviderType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectDataFileReaderTest {

    @TempDir
    Path tempDir;

    private ProjectDataFileReader reader;

    @BeforeEach
    void setUp() {
        reader = new ProjectDataFileReader(null, new ObjectMapper());
    }

    @Test
    @DisplayName("Successfully reads and parses a valid CSV dataset with trimmed whitespace and computes SHA-256")
    void testReadValidCsv() throws IOException {
        Path dataDir = Files.createDirectories(tempDir.resolve("data"));
        Path csvFile = dataDir.resolve("users.csv");
        String content = "username, password, role\n" +
                "alice, secret123, admin\n" +
                "bob, pass456, user\n";
        Files.writeString(csvFile, content);

        DatasetParseResult result = reader.readDataset(tempDir, "data/users.csv", DataProviderType.CSV);

        assertThat(result).isNotNull();
        assertThat(result.getType()).isEqualTo(DataProviderType.CSV);
        assertThat(result.getColumns()).containsExactly("username", "password", "role");
        assertThat(result.getTotalRows()).isEqualTo(2);
        assertThat(result.getSha256()).isNotEmpty().hasSize(64);

        List<Map<String, String>> rows = result.getRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("username", "alice")
                .containsEntry("password", "secret123")
                .containsEntry("role", "admin");
        assertThat(rows.get(1)).containsEntry("username", "bob")
                .containsEntry("password", "pass456")
                .containsEntry("role", "user");
    }

    @Test
    @DisplayName("Successfully reads and parses a valid JSON array dataset")
    void testReadValidJson() throws IOException {
        Path jsonFile = tempDir.resolve("users.json");
        String content = "[\n" +
                "  {\"username\": \"charlie\", \"email\": \"charlie@example.com\"},\n" +
                "  {\"username\": \"diana\", \"email\": \"diana@example.com\"}\n" +
                "]";
        Files.writeString(jsonFile, content);

        DatasetParseResult result = reader.readDataset(tempDir, "users.json", DataProviderType.JSON);

        assertThat(result).isNotNull();
        assertThat(result.getType()).isEqualTo(DataProviderType.JSON);
        assertThat(result.getColumns()).containsExactly("username", "email");
        assertThat(result.getTotalRows()).isEqualTo(2);

        List<Map<String, String>> rows = result.getRows();
        assertThat(rows.get(0)).containsEntry("username", "charlie")
                .containsEntry("email", "charlie@example.com");
        assertThat(rows.get(1)).containsEntry("username", "diana")
                .containsEntry("email", "diana@example.com");
    }

    @Test
    @DisplayName("Infers type from filename extension when type is not explicitly provided")
    void testInferTypeFromExtension() throws IOException {
        Path csvFile = tempDir.resolve("data.csv");
        Files.writeString(csvFile, "col1\nval1\n");

        DatasetParseResult result = reader.readDataset(tempDir, "data.csv", null);
        assertThat(result.getType()).isEqualTo(DataProviderType.CSV);
    }

    @Test
    @DisplayName("Enforces 5 MB file size limit and throws DataFileTooLargeException")
    void testFileSizeLimitEnforced() throws IOException {
        Path largeFile = tempDir.resolve("oversized.csv");
        // Create file larger than 5 MB (5 * 1024 * 1024 + 1 bytes)
        byte[] payload = new byte[5 * 1024 * 1024 + 10];
        Files.write(largeFile, payload);

        assertThatThrownBy(() -> reader.readDataset(tempDir, "oversized.csv", DataProviderType.CSV))
                .isInstanceOf(DataFileTooLargeException.class)
                .hasMessageContaining("exceeds 5 MB limit");
    }

    @Test
    @DisplayName("Enforces 500 maximum rows limit and throws DataRowLimitExceededException")
    void testMaxRowsLimitEnforced() throws IOException {
        Path csvFile = tempDir.resolve("many_rows.csv");
        StringBuilder sb = new StringBuilder("id,name\n");
        for (int i = 1; i <= 501; i++) {
            sb.append(i).append(",User").append(i).append("\n");
        }
        Files.writeString(csvFile, sb.toString());

        assertThatThrownBy(() -> reader.readDataset(tempDir, "many_rows.csv", DataProviderType.CSV))
                .isInstanceOf(DataRowLimitExceededException.class)
                .hasMessageContaining("exceeds 500 row limit");
    }

    @Test
    @DisplayName("Rejects path traversal attempts outside project workspace boundary")
    void testPathTraversalRejected() {
        assertThatThrownBy(() -> reader.readDataset(tempDir, "../../../etc/passwd", DataProviderType.CSV))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Path traversal");
    }

    @Test
    @DisplayName("Throws DataFileNotFoundException when file does not exist")
    void testFileNotFound() {
        assertThatThrownBy(() -> reader.readDataset(tempDir, "non_existent.csv", DataProviderType.CSV))
                .isInstanceOf(DataFileNotFoundException.class)
                .hasMessageContaining("not found");
    }

    @Test
    @DisplayName("Throws DatasetParseException on malformed JSON")
    void testMalformedJson() throws IOException {
        Path jsonFile = tempDir.resolve("malformed.json");
        Files.writeString(jsonFile, "{ this is not valid json }");

        assertThatThrownBy(() -> reader.readDataset(tempDir, "malformed.json", DataProviderType.JSON))
                .isInstanceOf(DatasetParseException.class)
                .hasMessageContaining("Failed to parse JSON dataset");
    }
}
