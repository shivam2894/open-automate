package com.openautomate.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Serves published Local Agent desktop installers and their release manifest
 * from a configured distribution directory, returning an empty manifest when
 * no installers have been published.
 */
@RestController
@RequestMapping("/api/v1/downloads/local-agent")
public class LocalAgentDownloadController {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentDownloadController.class);
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");
    private static final List<String> ALLOWED_EXTENSIONS = List.of(
            ".dmg", ".msi", ".exe", ".deb", ".rpm", ".tar.gz", ".zip", ".jar", ".pdf", ".sha256"
    );

    private final Path distDir;
    private final ObjectMapper objectMapper;

    public LocalAgentDownloadController(
            @Value("${openautomate.local-agent.dist-dir:local-agent/dist}") String distDirPath,
            ObjectMapper objectMapper) {
        this.distDir = Paths.get(distDirPath).toAbsolutePath().normalize();
        this.objectMapper = objectMapper;
    }

    @GetMapping("/manifest")
    public ResponseEntity<Map<String, Object>> getManifest() {
        Path manifestPath = distDir.resolve("manifest.json").normalize();
        if (!manifestPath.startsWith(distDir) || !Files.isRegularFile(manifestPath)) {
            return ResponseEntity.ok(emptyManifest());
        }

        try {
            JsonNode root = objectMapper.readTree(manifestPath.toFile());
            String productName = root.path("productName").asText("OpenAutomate Local Agent");
            String agentVersion = root.path("agentVersion").asText("1.0.0");
            String protocolVersion = root.path("protocolVersion").asText("1.0");
            String releaseChannel = root.path("releaseChannel").asText("DEVELOPMENT");
            String minServerVersion = root.path("minServerVersion").asText("0.1.0");
            String generatedAt = root.path("generatedAt").asText(null);
            boolean releaseNotesAvailable = Files.isRegularFile(distDir.resolve("RELEASE-NOTES.md").normalize());

            List<String> defaultBrowsers = new ArrayList<>();
            if (root.path("supportedBrowsers").isArray()) {
                for (JsonNode b : root.path("supportedBrowsers")) {
                    defaultBrowsers.add(b.asText());
                }
            }
            if (defaultBrowsers.isEmpty()) {
                defaultBrowsers = List.of("CHROMIUM", "FIREFOX", "WEBKIT");
            }

            List<Map<String, Object>> verifiedArtifacts = new ArrayList<>();
            JsonNode artifactsNode = root.path("artifacts");
            if (artifactsNode.isArray()) {
                for (JsonNode item : artifactsNode) {
                    String filename = item.path("filename").asText("");
                    if (!isAllowedArtifactFilename(filename)) {
                        continue;
                    }
                    Path artifactPath = distDir.resolve(filename).normalize();
                    if (!artifactPath.startsWith(distDir) || !Files.isRegularFile(artifactPath)) {
                        continue;
                    }
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("filename", filename);
                    entry.put("os", item.path("os").asText("unknown"));
                    entry.put("arch", item.path("arch").asText("x86_64"));
                    entry.put("packageType", item.path("packageType").asText(""));
                    entry.put("sizeBytes", Files.size(artifactPath));
                    entry.put("sha256", item.path("sha256").asText(""));
                    entry.put("signed", item.path("signed").asBoolean(false));
                    entry.put("signatureVerified", item.path("signatureVerified").asBoolean(false));
                    entry.put("signingStatus", item.path("signingStatus").asText("UNSIGNED_DEV_BUILD"));
                    List<String> artBrowsers = new ArrayList<>();
                    if (item.path("supportedBrowsers").isArray()) {
                        for (JsonNode b : item.path("supportedBrowsers")) {
                            artBrowsers.add(b.asText());
                        }
                    }
                    entry.put("supportedBrowsers", artBrowsers.isEmpty() ? defaultBrowsers : artBrowsers);
                    entry.put("downloadUrl", "/api/v1/downloads/local-agent/artifacts/" + filename);
                    verifiedArtifacts.add(entry);
                }
            }

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("available", !verifiedArtifacts.isEmpty());
            response.put("productName", productName);
            response.put("agentVersion", agentVersion);
            response.put("protocolVersion", protocolVersion);
            response.put("releaseChannel", releaseChannel);
            response.put("minServerVersion", minServerVersion);
            response.put("supportedBrowsers", defaultBrowsers);
            response.put("releaseNotesAvailable", releaseNotesAvailable);
            if (releaseNotesAvailable) {
                response.put("releaseNotesUrl", "/api/v1/downloads/local-agent/release-notes");
            }
            response.put("generatedAt", generatedAt);
            response.put("artifacts", verifiedArtifacts);
            return ResponseEntity.ok(response);
        } catch (IOException e) {
            log.warn("Failed to parse Local Agent release manifest: {}", e.getMessage());
            return ResponseEntity.ok(emptyManifest());
        }
    }

    @GetMapping("/artifacts/{filename:.+}")
    public ResponseEntity<Resource> downloadArtifact(@PathVariable String filename) {
        if (!isAllowedArtifactFilename(filename)) {
            return ResponseEntity.notFound().build();
        }
        Path target = distDir.resolve(filename).normalize();
        if (!target.startsWith(distDir) || !Files.isRegularFile(target)) {
            return ResponseEntity.notFound().build();
        }

        try {
            long size = Files.size(target);
            long lastModified = Files.getLastModifiedTime(target).toMillis();
            String etag = "\"" + lastModified + "-" + size + "\"";

            MediaType mediaType = filename.endsWith(".sha256")
                    ? MediaType.TEXT_PLAIN
                    : filename.endsWith(".pdf")
                            ? MediaType.APPLICATION_PDF
                            : MediaType.APPLICATION_OCTET_STREAM;

            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate")
                    .eTag(etag)
                    .contentLength(size)
                    .body(new FileSystemResource(target));
        } catch (IOException e) {
            log.warn("Failed to serve Local Agent artifact '{}': {}", filename, e.getMessage());
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/release-notes")
    public ResponseEntity<Resource> getReleaseNotes() {
        Path notesPath = distDir.resolve("RELEASE-NOTES.md").normalize();
        if (!notesPath.startsWith(distDir) || !Files.isRegularFile(notesPath)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_MARKDOWN)
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate")
                .body(new FileSystemResource(notesPath));
    }

    private Map<String, Object> emptyManifest() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("available", false);
        response.put("productName", "OpenAutomate Local Agent");
        response.put("agentVersion", "1.0.0");
        response.put("protocolVersion", "1.0");
        response.put("releaseChannel", "DEVELOPMENT");
        response.put("minServerVersion", "0.1.0");
        response.put("supportedBrowsers", List.of("CHROMIUM", "FIREFOX", "WEBKIT"));
        response.put("releaseNotesAvailable", false);
        response.put("generatedAt", null);
        response.put("artifacts", Collections.emptyList());
        return response;
    }

    private boolean isAllowedArtifactFilename(String filename) {
        if (filename == null || filename.isBlank() || filename.contains("..")) {
            return false;
        }
        if (!SAFE_FILENAME_PATTERN.matcher(filename).matches()) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        return ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }
}
