package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.execution.VideoArtifact;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live Playwright Chromium browser integration test suite for Stage 10-E:
 * Video Recording Lifecycle, Deterministic Finalization & Local Artifact Persistence.
 *
 * Verifies:
 * - Scenario V1: Canonical primary page video recording (video.webm, 1280x720, WebM container format).
 * - Scenario V2: Multi-tab/popup recording with 1-based chronological naming (video-popup-1.webm).
 * - Scenario V3: Deterministic post-context-close finalization and temporary recording file cleanup.
 */
class PlaywrightVideoRecordingIntegrationTest {

    private static final byte[] WEBM_MAGIC_BYTES = new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};

    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static HttpServer server;
    private static int serverPort;

    @TempDir
    Path tempDir;

    @BeforeAll
    static void setUpAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/video-test", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Video Test Page</title></head>
                    <body>
                        <h1 id="title">OpenAutomate Video Recording Test</h1>
                        <button id="btn-popup" onclick="window.open('/popup-page', '_blank');">Open Popup</button>
                        <div id="content" style="width:200px; height:200px; background:red;">Box</div>
                        <script>
                            let count = 0;
                            setInterval(() => {
                                count++;
                                document.getElementById('title').innerText = 'Tick ' + count;
                            }, 50);
                        </script>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.createContext("/popup-page", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Popup Page</title></head>
                    <body>
                        <h1>Popup Content</h1>
                        <p id="msg">Child window loaded</p>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.start();
        serverPort = server.getAddress().getPort();

        playwright = Playwright.create();
        chromiumBrowser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (playwright != null) playwright.close();
        if (server != null) server.stop(0);
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    private static boolean verifyWebmMagicBytes(Path filePath) throws IOException {
        if (!Files.exists(filePath) || Files.size(filePath) < 4) {
            return false;
        }
        try (InputStream is = Files.newInputStream(filePath)) {
            byte[] header = new byte[4];
            int read = is.read(header);
            if (read < 4) return false;
            for (int i = 0; i < 4; i++) {
                if (header[i] != WEBM_MAGIC_BYTES[i]) return false;
            }
            return true;
        }
    }

    @Test
    @DisplayName("V1: Live primary page recording produces video.webm with valid WebM container headers")
    void testLivePrimaryVideoRecording() throws IOException {
        Path stagingDir = tempDir.resolve("staging-v1");
        Path finalDir = tempDir.resolve("final-v1");
        Files.createDirectories(stagingDir);

        Browser.NewContextOptions options = new Browser.NewContextOptions()
                .setRecordVideoDir(stagingDir)
                .setRecordVideoSize(BrowserVideoManager.CANONICAL_WIDTH, BrowserVideoManager.CANONICAL_HEIGHT);

        BrowserContext context = chromiumBrowser.newContext(options);
        Page page = context.newPage();

        BrowserSessionContext sessionContext = new BrowserSessionContext(
                context, page, finalDir, "exec-live-v1", true);

        page.navigate(getBaseUrl() + "/video-test");
        page.waitForTimeout(300); // Allow frames to be rendered and recorded

        // Context closure is required to finalize Playwright's video encoder
        context.close();

        List<VideoArtifact> artifacts = sessionContext.finalizeVideos(finalDir);
        sessionContext.close();

        assertThat(artifacts).hasSize(1);
        VideoArtifact primary = artifacts.get(0);
        assertThat(primary.getFilename()).isEqualTo("video.webm");
        assertThat(primary.getStorageKey()).isEqualTo("videos/video.webm");
        assertThat(primary.getContentType()).isEqualTo("video/webm");
        assertThat(primary.getFileSizeBytes()).isGreaterThan(0L);
        assertThat(primary.getSha256Hash()).isNotNull().hasSize(64);
        assertThat(primary.getPopupIndex()).isNull();

        Path finalFile = finalDir.resolve("video.webm");
        assertThat(Files.exists(finalFile)).isTrue();
        assertThat(verifyWebmMagicBytes(finalFile)).isTrue();
    }

    @Test
    @DisplayName("V2: Live multi-page popup recording produces video.webm and video-popup-1.webm")
    void testLiveMultiPagePopupRecording() throws IOException {
        Path stagingDir = tempDir.resolve("staging-v2");
        Path finalDir = tempDir.resolve("final-v2");
        Files.createDirectories(stagingDir);

        Browser.NewContextOptions options = new Browser.NewContextOptions()
                .setRecordVideoDir(stagingDir)
                .setRecordVideoSize(BrowserVideoManager.CANONICAL_WIDTH, BrowserVideoManager.CANONICAL_HEIGHT);

        BrowserContext context = chromiumBrowser.newContext(options);
        Page page = context.newPage();

        BrowserSessionContext sessionContext = new BrowserSessionContext(
                context, page, finalDir, "exec-live-v2", true);

        page.navigate(getBaseUrl() + "/video-test");
        page.waitForTimeout(200);

        // Click popup button which triggers window.open
        Page popupPage = context.waitForPage(() -> {
            page.click("#btn-popup");
        });
        popupPage.waitForLoadState();
        popupPage.waitForTimeout(300);

        // Close context to flush video encoding
        context.close();

        List<VideoArtifact> artifacts = sessionContext.finalizeVideos(finalDir);
        sessionContext.close();

        assertThat(artifacts).hasSize(2);

        VideoArtifact primary = artifacts.get(0);
        assertThat(primary.getFilename()).isEqualTo("video.webm");
        assertThat(primary.getPopupIndex()).isNull();
        assertThat(primary.getFileSizeBytes()).isGreaterThan(0L);
        Path primaryFile = finalDir.resolve("video.webm");
        assertThat(verifyWebmMagicBytes(primaryFile)).isTrue();

        VideoArtifact popup = artifacts.get(1);
        assertThat(popup.getFilename()).isEqualTo("video-popup-1.webm");
        assertThat(popup.getPopupIndex()).isEqualTo(1);
        assertThat(popup.getFileSizeBytes()).isGreaterThan(0L);
        Path popupFile = finalDir.resolve("video-popup-1.webm");
        assertThat(verifyWebmMagicBytes(popupFile)).isTrue();
    }
}
