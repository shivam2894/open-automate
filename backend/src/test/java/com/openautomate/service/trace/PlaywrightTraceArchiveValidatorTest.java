package com.openautomate.service.trace;

import com.openautomate.dto.trace.TraceValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class PlaywrightTraceArchiveValidatorTest {

    private PlaywrightTraceArchiveValidator validator;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        validator = new PlaywrightTraceArchiveValidator();
    }

    @Test
    @DisplayName("Valid Playwright trace archive with trace.trace passes validation and extracts metadata")
    void testValidTraceArchiveWithMetadata() throws IOException {
        Path zipFile = tempDir.resolve("valid-trace.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile.toFile()))) {
            // trace.trace entry with sample line-delimited events
            zos.putNextEntry(new ZipEntry("trace.trace"));
            String traceContent = "{\"type\":\"context-options\",\"browserName\":\"chromium\",\"channel\":\"chrome\",\"wallTime\":1698240000000}\n"
                    + "{\"type\":\"action\",\"apiName\":\"page.goto\",\"startTime\":1698240000100,\"endTime\":1698240001200}\n"
                    + "{\"type\":\"action\",\"apiName\":\"locator.click\",\"startTime\":1698240001300,\"endTime\":1698240002500}\n";
            zos.write(traceContent.getBytes());
            zos.closeEntry();

            // trace.network entry
            zos.putNextEntry(new ZipEntry("trace.network"));
            zos.write("{\"type\":\"resource-snapshot\"}\n".getBytes());
            zos.closeEntry();
        }

        TraceValidationResult result = validator.validateArchive(zipFile);

        assertThat(result.isValid()).isTrue();
        assertThat(result.getBrowserName()).isEqualTo("chromium");
        assertThat(result.getBrowserVersion()).isEqualTo("chrome");
        assertThat(result.getDurationMs()).isGreaterThan(0L);
        assertThat(result.getDetails()).containsKey("actionCount");
        assertThat(result.getDetails().get("actionCount")).isEqualTo(2);
    }

    @Test
    @DisplayName("Archive without Playwright trace entries fails validation")
    void testArchiveWithoutTraceFiles() throws IOException {
        Path zipFile = tempDir.resolve("not-a-trace.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile.toFile()))) {
            zos.putNextEntry(new ZipEntry("readme.txt"));
            zos.write("Hello world".getBytes());
            zos.closeEntry();
        }

        TraceValidationResult result = validator.validateArchive(zipFile);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorMessage()).containsIgnoringCase("missing essential .trace or .network event entries");
    }

    @Test
    @DisplayName("Archive containing path traversal entries is rejected")
    void testPathTraversalRejection() throws IOException {
        Path zipFile = tempDir.resolve("path-traversal.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile.toFile()))) {
            zos.putNextEntry(new ZipEntry("../../etc/passwd"));
            zos.write("root:x:0:0".getBytes());
            zos.closeEntry();
        }

        TraceValidationResult result = validator.validateArchive(zipFile);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorMessage()).containsIgnoringCase("path traversal");
    }

    @Test
    @DisplayName("Empty zip archive is rejected")
    void testEmptyZipRejection() throws IOException {
        Path zipFile = tempDir.resolve("empty.zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile.toFile()))) {
            // No entries
        }

        TraceValidationResult result = validator.validateArchive(zipFile);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorMessage()).containsIgnoringCase("missing essential .trace or .network event entries");
    }

    @Test
    @DisplayName("Corrupt file is rejected with clear error")
    void testCorruptFileRejection() throws IOException {
        Path corruptFile = tempDir.resolve("corrupt.zip");
        Files.writeString(corruptFile, "Not a zip header at all");

        TraceValidationResult result = validator.validateArchive(corruptFile);

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorMessage()).containsIgnoringCase("corrupt");
    }
}
