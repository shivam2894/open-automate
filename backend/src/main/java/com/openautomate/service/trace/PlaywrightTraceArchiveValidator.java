package com.openautomate.service.trace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.trace.TraceValidationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Validates untrusted external Playwright trace ZIP archives against security constraints
 * (zip bombs, entry count, path traversal, excessive size) and validates Playwright structural
 * components (extracting browser engine, version, duration, actions count where available).
 */
@Component
public class PlaywrightTraceArchiveValidator {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightTraceArchiveValidator.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // Security constraints
    public static final long MAX_ZIP_FILE_SIZE = 150L * 1024 * 1024; // 150 MB compressed
    public static final long MAX_UNCOMPRESSED_SIZE = 600L * 1024 * 1024; // 600 MB uncompressed
    public static final int MAX_ENTRY_COUNT = 15000;
    public static final long MAX_SINGLE_ENTRY_SIZE = 100L * 1024 * 1024; // 100 MB per entry

    public TraceValidationResult validateArchive(Path zipFilePath) {
        if (zipFilePath == null || !java.nio.file.Files.exists(zipFilePath)) {
            return TraceValidationResult.failure("Trace archive file does not exist on disk");
        }

        long fileSizeBytes;
        try {
            fileSizeBytes = java.nio.file.Files.size(zipFilePath);
        } catch (Exception ex) {
            return TraceValidationResult.failure("Failed to read archive size: " + ex.getMessage());
        }

        if (fileSizeBytes <= 0) {
            return TraceValidationResult.failure("Trace archive file is empty");
        }

        if (fileSizeBytes > MAX_ZIP_FILE_SIZE) {
            return TraceValidationResult.failure(
                    String.format("Trace archive size (%d bytes) exceeds maximum permitted limit of %d bytes (150 MB)",
                            fileSizeBytes, MAX_ZIP_FILE_SIZE));
        }

        int entryCount = 0;
        long totalUncompressedSize = 0;
        boolean hasTraceEvents = false;
        boolean hasNetworkEvents = false;
        boolean hasResourcesDir = false;

        String extractedBrowserName = null;
        String extractedBrowserVersion = null;
        Long minTimestamp = null;
        Long maxTimestamp = null;
        int actionCount = 0;

        try (ZipFile zipFile = new ZipFile(zipFilePath.toFile())) {
            var entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                entryCount++;

                if (entryCount > MAX_ENTRY_COUNT) {
                    return TraceValidationResult.failure(
                            String.format("Trace archive contains too many entries (exceeds maximum allowed of %d)", MAX_ENTRY_COUNT));
                }

                String name = entry.getName();

                // Path traversal defense
                if (name.contains("../") || name.contains("..\\") || name.startsWith("/") || name.startsWith("\\")) {
                    return TraceValidationResult.failure("Archive contains illegal path traversal entry: " + name);
                }

                long entrySize = entry.getSize();
                if (entrySize > MAX_SINGLE_ENTRY_SIZE) {
                    return TraceValidationResult.failure(
                            String.format("Archive entry '%s' size (%d bytes) exceeds single-entry limit (%d bytes)",
                                    name, entrySize, MAX_SINGLE_ENTRY_SIZE));
                }

                if (entrySize > 0) {
                    totalUncompressedSize += entrySize;
                    if (totalUncompressedSize > MAX_UNCOMPRESSED_SIZE) {
                        return TraceValidationResult.failure(
                                String.format("Archive uncompressed size exceeds maximum permitted limit of %d bytes (600 MB)",
                                        MAX_UNCOMPRESSED_SIZE));
                    }
                }

                // Check Playwright trace signature files
                String lowerName = name.toLowerCase();
                if (lowerName.endsWith(".trace") || lowerName.equals("trace.trace") || lowerName.equals("test.trace")) {
                    hasTraceEvents = true;

                    // Inspect beginning of trace file for context/metadata without reading whole file
                    try (InputStream is = zipFile.getInputStream(entry);
                         BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        String line;
                        int linesRead = 0;
                        while ((line = reader.readLine()) != null && linesRead < 500) {
                            linesRead++;
                            try {
                                JsonNode node = objectMapper.readTree(line);
                                String type = node.path("type").asText("");
                                if ("context-options".equals(type) || "context".equals(type)) {
                                    if (node.has("browserName") && extractedBrowserName == null) {
                                        extractedBrowserName = node.path("browserName").asText(null);
                                    }
                                    if (node.has("channel") && extractedBrowserName == null) {
                                        extractedBrowserName = node.path("channel").asText(null);
                                    }
                                    if (node.has("browserVersion") && extractedBrowserVersion == null) {
                                        extractedBrowserVersion = node.path("browserVersion").asText(null);
                                    } else if (node.has("channel") && extractedBrowserVersion == null) {
                                        extractedBrowserVersion = node.path("channel").asText(null);
                                    }
                                }
                                if ("before".equals(type) || "action".equals(type)) {
                                    actionCount++;
                                }
                                if (node.has("startTime")) {
                                    long st = node.path("startTime").asLong();
                                    if (minTimestamp == null || st < minTimestamp) minTimestamp = st;
                                    if (maxTimestamp == null || st > maxTimestamp) maxTimestamp = st;
                                }
                                if (node.has("endTime")) {
                                    long et = node.path("endTime").asLong();
                                    if (minTimestamp == null || et < minTimestamp) minTimestamp = et;
                                    if (maxTimestamp == null || et > maxTimestamp) maxTimestamp = et;
                                }
                                if (node.has("timestamp")) {
                                    long ts = node.path("timestamp").asLong();
                                    if (minTimestamp == null || ts < minTimestamp) minTimestamp = ts;
                                    if (maxTimestamp == null || ts > maxTimestamp) maxTimestamp = ts;
                                }
                            } catch (Exception ignored) {
                                // Ignore non-json or partial lines
                            }
                        }
                    } catch (Exception ex) {
                        log.debug("Notice reading trace entry {}: {}", name, ex.getMessage());
                    }
                } else if (lowerName.endsWith(".network") || lowerName.contains("network")) {
                    hasNetworkEvents = true;
                } else if (lowerName.startsWith("resources/") || lowerName.contains("/resources/")) {
                    hasResourcesDir = true;
                }
            }

            // A valid Playwright trace must at least contain a .trace file or network trace file
            if (!hasTraceEvents && !hasNetworkEvents) {
                return TraceValidationResult.failure(
                        "The archive is not a valid Playwright trace: missing essential .trace or .network event entries (e.g. trace.trace, trace.network)");
            }

            Long durationMs = null;
            if (minTimestamp != null && maxTimestamp != null && maxTimestamp >= minTimestamp) {
                durationMs = maxTimestamp - minTimestamp;
            }

            Map<String, Object> details = new HashMap<>();
            details.put("entryCount", entryCount);
            details.put("uncompressedSizeBytes", totalUncompressedSize);
            details.put("hasTraceEvents", hasTraceEvents);
            details.put("hasNetworkEvents", hasNetworkEvents);
            details.put("hasResourcesDir", hasResourcesDir);
            details.put("actionCount", actionCount);

            return TraceValidationResult.success(
                    extractedBrowserName != null ? extractedBrowserName : "Unknown",
                    extractedBrowserVersion != null ? extractedBrowserVersion : "Unknown",
                    durationMs,
                    entryCount,
                    totalUncompressedSize,
                    details
            );

        } catch (Exception ex) {
            log.warn("Corrupt or invalid ZIP archive {}: {}", zipFilePath, ex.getMessage());
            return TraceValidationResult.failure("Invalid or corrupt ZIP archive: " + ex.getMessage());
        }
    }
}
