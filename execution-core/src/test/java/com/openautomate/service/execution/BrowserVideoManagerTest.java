package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Video;
import com.openautomate.model.execution.VideoArtifact;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link BrowserVideoManager}.
 * Verifies Phase 10 Stage 10-E deterministic video tracking, 1-based chronological popup naming,
 * 0-frame omission without index shifting, post-closure finalization, and artifact persistence.
 */
class BrowserVideoManagerTest {

    @TempDir
    Path tempDir;

    private BrowserContext mockContext;

    @BeforeEach
    void setUp() {
        mockContext = mock(BrowserContext.class);
    }

    @Test
    @DisplayName("V1: Primary page registration maps canonically to video.webm")
    void testPrimaryPageRegistration() throws IOException {
        Path artifactDir = tempDir.resolve("artifacts");
        BrowserVideoManager manager = new BrowserVideoManager(mockContext, artifactDir, true);

        Page mockPage = mock(Page.class);
        Video mockVideo = mock(Video.class);
        when(mockPage.video()).thenReturn(mockVideo);

        manager.registerInitialPage(mockPage);

        List<BrowserVideoManager.TrackedVideoPage> tracked = manager.getTrackedPages();
        assertThat(tracked).hasSize(1);
        assertThat(tracked.get(0).getPageId()).isEqualTo("main");
        assertThat(tracked.get(0).getPopupIndex()).isNull();
        assertThat(tracked.get(0).getCanonicalFilename()).isEqualTo(BrowserVideoManager.PRIMARY_VIDEO_FILENAME);

        // Idempotent registration of primary page
        manager.registerInitialPage(mockPage);
        assertThat(manager.getTrackedPages()).hasSize(1);
    }

    @Test
    @DisplayName("V2: Popup pages assigned 1-based chronological filenames independent of completion")
    void testPopupChronologicalSequence() {
        Path artifactDir = tempDir.resolve("artifacts");
        BrowserVideoManager manager = new BrowserVideoManager(mockContext, artifactDir, true);

        Page mockPage1 = mock(Page.class);
        Page mockPage2 = mock(Page.class);
        Page mockPage3 = mock(Page.class);

        manager.registerPopupPage(mockPage1, "tab-alpha");
        manager.registerPopupPage(mockPage2, "tab-beta");
        manager.registerPopupPage(mockPage3, "tab-gamma");

        List<BrowserVideoManager.TrackedVideoPage> tracked = manager.getTrackedPages();
        assertThat(tracked).hasSize(3);

        assertThat(tracked.get(0).getPageId()).isEqualTo("tab-alpha");
        assertThat(tracked.get(0).getPopupIndex()).isEqualTo(1);
        assertThat(tracked.get(0).getCanonicalFilename()).isEqualTo("video-popup-1.webm");

        assertThat(tracked.get(1).getPageId()).isEqualTo("tab-beta");
        assertThat(tracked.get(1).getPopupIndex()).isEqualTo(2);
        assertThat(tracked.get(1).getCanonicalFilename()).isEqualTo("video-popup-2.webm");

        assertThat(tracked.get(2).getPageId()).isEqualTo("tab-gamma");
        assertThat(tracked.get(2).getPopupIndex()).isEqualTo(3);
        assertThat(tracked.get(2).getCanonicalFilename()).isEqualTo("video-popup-3.webm");
    }

    @Test
    @DisplayName("V3: Zero-frame popup omission preserves subsequent popup numbering without shifting")
    void testOmissionOfZeroBytePopupsWithoutShifting() throws IOException {
        Path stagingDir = tempDir.resolve("staging");
        Files.createDirectories(stagingDir);
        Path targetDir = tempDir.resolve("final_videos");

        Path sourceMain = stagingDir.resolve("raw-main.webm");
        Files.write(sourceMain, new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0x02});

        Path sourcePopup1 = stagingDir.resolve("raw-p1.webm");
        Files.write(sourcePopup1, new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x11, 0x22});

        Path sourcePopup2 = stagingDir.resolve("raw-p2.webm");
        Files.write(sourcePopup2, new byte[0]); // 0 bytes -> omitted

        Path sourcePopup3 = stagingDir.resolve("raw-p3.webm");
        Files.write(sourcePopup3, new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x33, 0x44});

        Page pageMain = mock(Page.class);
        Video videoMain = mock(Video.class);
        when(pageMain.video()).thenReturn(videoMain);
        when(videoMain.path()).thenReturn(sourceMain);

        Page pageP1 = mock(Page.class);
        Video videoP1 = mock(Video.class);
        when(pageP1.video()).thenReturn(videoP1);
        when(videoP1.path()).thenReturn(sourcePopup1);

        Page pageP2 = mock(Page.class);
        Video videoP2 = mock(Video.class);
        when(pageP2.video()).thenReturn(videoP2);
        when(videoP2.path()).thenReturn(sourcePopup2);

        Page pageP3 = mock(Page.class);
        Video videoP3 = mock(Video.class);
        when(pageP3.video()).thenReturn(videoP3);
        when(videoP3.path()).thenReturn(sourcePopup3);

        BrowserVideoManager manager = new BrowserVideoManager(mockContext, targetDir, true);
        manager.registerInitialPage(pageMain);
        manager.registerPopupPage(pageP1, "popup-one");
        manager.registerPopupPage(pageP2, "popup-two");
        manager.registerPopupPage(pageP3, "popup-three");

        List<VideoArtifact> artifacts = manager.finalizeVideos(targetDir, "exec-101");

        assertThat(artifacts).hasSize(3);

        // Primary
        assertThat(artifacts.get(0).getFilename()).isEqualTo("video.webm");
        assertThat(artifacts.get(0).getPopupIndex()).isNull();
        assertThat(artifacts.get(0).getFileSizeBytes()).isEqualTo(6);

        // Popup 1
        assertThat(artifacts.get(1).getFilename()).isEqualTo("video-popup-1.webm");
        assertThat(artifacts.get(1).getPopupIndex()).isEqualTo(1);
        assertThat(artifacts.get(1).getFileSizeBytes()).isEqualTo(6);

        // Popup 3 retains index 3 even though Popup 2 was omitted!
        assertThat(artifacts.get(2).getFilename()).isEqualTo("video-popup-3.webm");
        assertThat(artifacts.get(2).getPopupIndex()).isEqualTo(3);
        assertThat(artifacts.get(2).getFileSizeBytes()).isEqualTo(6);

        // Verify target files on disk
        assertThat(Files.exists(targetDir.resolve("video.webm"))).isTrue();
        assertThat(Files.exists(targetDir.resolve("video-popup-1.webm"))).isTrue();
        assertThat(Files.exists(targetDir.resolve("video-popup-2.webm"))).isFalse();
        assertThat(Files.exists(targetDir.resolve("video-popup-3.webm"))).isTrue();

        // Verify temporary files cleaned up
        verify(videoMain, atLeastOnce()).delete();
        verify(videoP1, atLeastOnce()).delete();
        verify(videoP3, atLeastOnce()).delete();
    }

    @Test
    @DisplayName("V4: When recordVideo is false, zero pages are tracked and empty artifact list returned")
    void testRecordVideoDisabled() throws IOException {
        Path artifactDir = tempDir.resolve("artifacts");
        BrowserVideoManager manager = new BrowserVideoManager(mockContext, artifactDir, false);

        Page mockPage = mock(Page.class);
        manager.registerInitialPage(mockPage);
        manager.registerPopupPage(mockPage, "popup-1");

        assertThat(manager.isRecordVideo()).isFalse();
        assertThat(manager.getTrackedPages()).isEmpty();

        List<VideoArtifact> artifacts = manager.finalizeVideos(artifactDir, "exec-disabled");
        assertThat(artifacts).isEmpty();
        assertThat(manager.getFinalizedArtifacts()).isEmpty();
    }

    @Test
    @DisplayName("V5: Re-finalization is idempotent and returns identical finalized artifact list")
    void testFinalizeVideosIdempotency() throws IOException {
        Path stagingDir = tempDir.resolve("staging");
        Files.createDirectories(stagingDir);
        Path targetDir = tempDir.resolve("final_videos");

        Path sourceMain = stagingDir.resolve("raw-main.webm");
        Files.write(sourceMain, new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0x77, (byte) 0x88});

        Page pageMain = mock(Page.class);
        Video videoMain = mock(Video.class);
        when(pageMain.video()).thenReturn(videoMain);
        when(videoMain.path()).thenReturn(sourceMain);

        BrowserVideoManager manager = new BrowserVideoManager(mockContext, targetDir, true);
        manager.registerInitialPage(pageMain);

        List<VideoArtifact> firstCall = manager.finalizeVideos(targetDir, "exec-idempotent");
        assertThat(firstCall).hasSize(1);
        assertThat(manager.isFinalized()).isTrue();

        List<VideoArtifact> secondCall = manager.finalizeVideos(targetDir, "exec-idempotent");
        assertThat(secondCall).isEqualTo(manager.getFinalizedArtifacts());
        assertThat(secondCall).hasSize(1);
        assertThat(secondCall.get(0).getSha256Hash()).isEqualTo(firstCall.get(0).getSha256Hash());
    }

    @Test
    @DisplayName("V6: SHA-256 calculation matches file content digest")
    void testSha256Calculation() throws IOException {
        Path testFile = tempDir.resolve("sha-test.webm");
        Files.write(testFile, new byte[]{1, 2, 3, 4, 5});

        String sha256 = BrowserVideoManager.computeSha256(testFile);
        assertThat(sha256).isEqualTo("74f81fe167d99b4cb41d6d0ccda82278caee9f3e2f25d5e5a3936ff3dcec60d0");
    }

    @Test
    @DisplayName("V7: Synthetic cursor overlay init script is injected only when video recording is enabled")
    void testCursorOverlayInjection() {
        Path targetDir = tempDir.resolve("cursor_videos");

        Page recordedPage = mock(Page.class);
        BrowserVideoManager enabledManager = new BrowserVideoManager(mockContext, targetDir, true);
        enabledManager.registerInitialPage(recordedPage);
        verify(recordedPage, times(1)).addInitScript(contains("__oa_video_cursor__"));

        Page unrecordedPage = mock(Page.class);
        BrowserVideoManager disabledManager = new BrowserVideoManager(mockContext, targetDir, false);
        disabledManager.registerInitialPage(unrecordedPage);
        verify(unrecordedPage, never()).addInitScript(anyString());
    }
}
