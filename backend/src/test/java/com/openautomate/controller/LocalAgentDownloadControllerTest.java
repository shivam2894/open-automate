package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LocalAgentDownloadControllerTest {

    @TempDir
    Path tempDir;

    @Test
    void returnsEmptyManifestWhenNoInstallersPublished() {
        LocalAgentDownloadController controller =
                new LocalAgentDownloadController(tempDir.resolve("missing").toString(), new ObjectMapper());

        ResponseEntity<Map<String, Object>> resp = controller.getManifest();
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertNotNull(resp.getBody());
        assertEquals(false, resp.getBody().get("available"));
        assertEquals(List.of(), resp.getBody().get("artifacts"));
    }

    @Test
    void servesVerifiedArtifactsAndBlocksPathTraversal() throws Exception {
        Path dist = tempDir.resolve("dist");
        Files.createDirectories(dist);
        Path dmg = dist.resolve("openautomate-local-agent-1.0.0-macos-x86_64.dmg");
        Files.writeString(dmg, "fake-dmg-bytes");
        Files.writeString(dist.resolve("secret.txt"), "should-not-serve");

        String manifestJson = """
                {
                  "agentVersion": "1.0.0",
                  "protocolVersion": "1.0",
                  "generatedAt": "2026-12-13T00:00:00Z",
                  "artifacts": [
                    {
                      "filename": "openautomate-local-agent-1.0.0-macos-x86_64.dmg",
                      "os": "macos",
                      "arch": "x86_64",
                      "packageType": "dmg",
                      "sizeBytes": 14,
                      "sha256": "abc123",
                      "signed": false,
                      "signingStatus": "UNSIGNED_DEV_BUILD"
                    },
                    {
                      "filename": "../etc/passwd",
                      "os": "linux",
                      "arch": "x86_64"
                    },
                    {
                      "filename": "missing.msi",
                      "os": "windows",
                      "arch": "x86_64"
                    }
                  ]
                }
                """;
        Files.writeString(dist.resolve("manifest.json"), manifestJson);

        LocalAgentDownloadController controller =
                new LocalAgentDownloadController(dist.toString(), new ObjectMapper());

        ResponseEntity<Map<String, Object>> manifestResp = controller.getManifest();
        assertEquals(HttpStatus.OK, manifestResp.getStatusCode());
        assertEquals(true, manifestResp.getBody().get("available"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> artifacts = (List<Map<String, Object>>) manifestResp.getBody().get("artifacts");
        assertEquals(1, artifacts.size());
        assertEquals("/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-x86_64.dmg",
                artifacts.get(0).get("downloadUrl"));

        ResponseEntity<Resource> okFile =
                controller.downloadArtifact("openautomate-local-agent-1.0.0-macos-x86_64.dmg");
        assertEquals(HttpStatus.OK, okFile.getStatusCode());

        assertEquals(HttpStatus.NOT_FOUND, controller.downloadArtifact("../etc/passwd").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.downloadArtifact("secret.txt").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.downloadArtifact("missing.dmg").getStatusCode());
    }
}
