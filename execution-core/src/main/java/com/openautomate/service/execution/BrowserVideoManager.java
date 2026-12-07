package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Video;
import com.openautomate.model.execution.VideoArtifact;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Execution-scoped manager for Playwright browser video recording lifecycle.
 * Manages deterministic page tracking, 1-based chronological popup sequence assignment,
 * post-context-close video finalization, canonical renaming, and local artifact persistence.
 *
 * Implements Phase 10 Canonical Contract §7 and Stage 10-E requirements:
 * - Primary page -> video.webm
 * - Popups -> video-popup-1.webm, video-popup-2.webm, ...
 * - Deterministic sequence independent of completion order
 * - Omission of popups with no recorded frames without renumbering subsequent popups
 * - Canonical resolution 1280 x 720
 */
public class BrowserVideoManager {

    private static final Logger log = LoggerFactory.getLogger(BrowserVideoManager.class);

    public static final int CANONICAL_WIDTH = 1280;
    public static final int CANONICAL_HEIGHT = 720;
    public static final String PRIMARY_VIDEO_FILENAME = "video.webm";
    public static final String CONTENT_TYPE_WEBM = "video/webm";

    /**
     * Lightweight pointer-events-none cursor + click-ripple overlay injected when recordVideo=true
     * because Playwright's native recordVideo omits the OS mouse cursor.
     */
    static final String VIDEO_CURSOR_OVERLAY_SCRIPT = """
            (() => {
              if (window.__oaVideoCursorInstalled) return;
              window.__oaVideoCursorInstalled = true;
              const ensureCursor = () => {
                const root = document.body || document.documentElement;
                if (!root) return null;
                let el = document.getElementById('__oa_video_cursor__');
                if (!el) {
                  el = document.createElement('div');
                  el.id = '__oa_video_cursor__';
                  el.style.cssText = 'position:fixed;left:-40px;top:-40px;width:24px;height:24px;pointer-events:none;z-index:2147483647;transform:translate(-2px,-2px);transition:left 60ms linear,top 60ms linear;';
                  el.innerHTML = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" xmlns="http://www.w3.org/2000/svg"><path d="M4 2L19 12.5L11.5 14L8.5 21L4 2Z" fill="#0ea5e9" stroke="#ffffff" stroke-width="1.6" stroke-linejoin="round"/></svg>';
                  root.appendChild(el);
                }
                return el;
              };
              const spawnRipple = (x, y) => {
                const root = document.body || document.documentElement;
                if (!root) return;
                const r = document.createElement('div');
                r.style.cssText = 'position:fixed;left:' + x + 'px;top:' + y + 'px;width:14px;height:14px;border-radius:9999px;border:2.5px solid #f59e0b;background:rgba(245,158,11,0.28);pointer-events:none;z-index:2147483646;transform:translate(-50%,-50%) scale(0.6);opacity:1;transition:transform 280ms ease-out,opacity 280ms ease-out;';
                root.appendChild(r);
                requestAnimationFrame(() => {
                  r.style.transform = 'translate(-50%,-50%) scale(2.4)';
                  r.style.opacity = '0';
                });
                setTimeout(() => r.remove(), 320);
              };
              const moveTo = (x, y) => {
                const el = ensureCursor();
                if (el && typeof x === 'number' && typeof y === 'number') {
                  el.style.left = x + 'px';
                  el.style.top = y + 'px';
                }
              };
              document.addEventListener('mousemove', (e) => moveTo(e.clientX, e.clientY), true);
              document.addEventListener('pointermove', (e) => moveTo(e.clientX, e.clientY), true);
              document.addEventListener('mousedown', (e) => { moveTo(e.clientX, e.clientY); spawnRipple(e.clientX, e.clientY); }, true);
              document.addEventListener('click', (e) => { moveTo(e.clientX, e.clientY); }, true);
              document.addEventListener('focusin', (e) => {
                const t = e.target;
                if (t && typeof t.getBoundingClientRect === 'function') {
                  const b = t.getBoundingClientRect();
                  if (b.width > 0 && b.height > 0) {
                    moveTo(Math.round(b.left + b.width / 2), Math.round(b.top + b.height / 2));
                  }
                }
              }, true);
              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', ensureCursor, { once: true });
              } else {
                ensureCursor();
              }
            })();
            """;

    private final BrowserContext browserContext;
    private final Path artifactBaseDir;
    private final boolean recordVideo;
    private final AtomicInteger popupCounter = new AtomicInteger(0);
    private final List<TrackedVideoPage> trackedPages = new CopyOnWriteArrayList<>();
    private final List<VideoArtifact> finalizedArtifacts = new CopyOnWriteArrayList<>();
    private final AtomicBoolean finalized = new AtomicBoolean(false);

    public static class TrackedVideoPage {
        private final String pageId;
        private final Integer popupIndex;
        private final Page page;
        private final Video video;
        private final String canonicalFilename;
        private final Instant registeredAt;

        public TrackedVideoPage(String pageId, Integer popupIndex, Page page, String canonicalFilename) {
            this.pageId = pageId;
            this.popupIndex = popupIndex;
            this.page = page;
            this.video = (page != null) ? page.video() : null;
            this.canonicalFilename = canonicalFilename;
            this.registeredAt = Instant.now();
        }

        public String getPageId() {
            return pageId;
        }

        public Integer getPopupIndex() {
            return popupIndex;
        }

        public Page getPage() {
            return page;
        }

        public Video getVideo() {
            return video;
        }

        public String getCanonicalFilename() {
            return canonicalFilename;
        }

        public Instant getRegisteredAt() {
            return registeredAt;
        }
    }

    public BrowserVideoManager(BrowserContext browserContext, Path artifactBaseDir, boolean recordVideo) {
        this.browserContext = browserContext;
        this.artifactBaseDir = artifactBaseDir;
        this.recordVideo = recordVideo;
    }

    public BrowserVideoManager(BrowserContext browserContext, Path artifactBaseDir) {
        this(browserContext, artifactBaseDir, true);
    }

    public boolean isRecordVideo() {
        return recordVideo;
    }

    public List<TrackedVideoPage> getTrackedPages() {
        return Collections.unmodifiableList(trackedPages);
    }

    public List<VideoArtifact> getFinalizedArtifacts() {
        return Collections.unmodifiableList(finalizedArtifacts);
    }

    public boolean isFinalized() {
        return finalized.get();
    }

    /**
     * Registers the initial primary page.
     * The primary page video is canonically mapped to "video.webm".
     */
    public synchronized void registerInitialPage(Page page) {
        if (!recordVideo || page == null) {
            return;
        }
        for (TrackedVideoPage entry : trackedPages) {
            if ("main".equals(entry.getPageId()) || entry.getPage() == page) {
                return;
            }
        }
        TrackedVideoPage entry = new TrackedVideoPage("main", null, page, PRIMARY_VIDEO_FILENAME);
        trackedPages.add(entry);
        attachVideoCursorOverlay(page);
        log.info("Registered primary page for video recording: pageId='main', targetFilename='{}', hasVideo={}",
                PRIMARY_VIDEO_FILENAME, entry.getVideo() != null);
    }

    /**
     * Registers a dynamically created popup or child tab page.
     * Popups are assigned 1-based chronological identifiers (video-popup-1.webm, video-popup-2.webm...).
     */
    public synchronized void registerPopupPage(Page page, String pageId) {
        if (!recordVideo || page == null) {
            return;
        }
        for (TrackedVideoPage entry : trackedPages) {
            if (entry.getPage() == page) {
                return;
            }
        }
        int index = popupCounter.incrementAndGet();
        String canonicalFilename = "video-popup-" + index + ".webm";
        String resolvedId = (pageId != null && !pageId.isBlank()) ? pageId : "popup-" + index;
        TrackedVideoPage entry = new TrackedVideoPage(resolvedId, index, page, canonicalFilename);
        trackedPages.add(entry);
        attachVideoCursorOverlay(page);
        log.info("Registered popup page for video recording: pageId='{}', popupIndex={}, targetFilename='{}', hasVideo={}",
                resolvedId, index, canonicalFilename, entry.getVideo() != null);
    }

    private void attachVideoCursorOverlay(Page page) {
        try {
            page.addInitScript(VIDEO_CURSOR_OVERLAY_SCRIPT);
            page.evaluate(VIDEO_CURSOR_OVERLAY_SCRIPT);
        } catch (Exception ex) {
            log.debug("Video cursor overlay init deferred or skipped for page: {}", ex.getMessage());
        }
    }

    /**
     * Finalizes all recorded video files after BrowserContext has closed.
     * Copies and renames video files to their canonical filenames in the target artifact directory,
     * computes file sizes and SHA-256 hashes, generates canonical VideoArtifact records,
     * and safely cleans up temporary Playwright recording files.
     *
     * @param targetDir directory where finalized videos must be persisted
     * @param executionId current execution identifier
     * @return list of finalized VideoArtifact records
     * @throws IOException if directory creation or file operations fail
     */
    public synchronized List<VideoArtifact> finalizeVideos(Path targetDir, String executionId) throws IOException {
        if (!recordVideo || trackedPages.isEmpty()) {
            return Collections.emptyList();
        }
        if (finalized.get()) {
            return Collections.unmodifiableList(finalizedArtifacts);
        }

        Path destinationDir = targetDir != null ? targetDir : (artifactBaseDir != null ? artifactBaseDir.resolve("videos") : null);
        if (destinationDir == null) {
            destinationDir = Path.of("videos");
        }
        Files.createDirectories(destinationDir);

        List<VideoArtifact> results = new ArrayList<>();

        for (TrackedVideoPage tracked : trackedPages) {
            Video video = tracked.getVideo();
            if (video == null) {
                log.debug("No Video reference for page '{}' (omitted)", tracked.getPageId());
                continue;
            }

            Path sourcePath = null;
            try {
                sourcePath = video.path();
            } catch (Exception ex) {
                log.warn("Could not obtain video path for page '{}': {}", tracked.getPageId(), ex.getMessage());
            }

            if (sourcePath == null || !Files.exists(sourcePath)) {
                log.debug("Video file does not exist on disk for page '{}' (omitted)", tracked.getPageId());
                continue;
            }

            long size = Files.size(sourcePath);
            if (size == 0) {
                log.warn("Video file for page '{}' at {} has 0 bytes (omitted without shifting subsequent indices)",
                        tracked.getPageId(), sourcePath);
                continue;
            }

            Path targetPath = destinationDir.resolve(tracked.getCanonicalFilename());
            Files.copy(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);

            long finalizedSize = Files.size(targetPath);
            String sha256 = computeSha256(targetPath);

            String storageKey = "videos/" + tracked.getCanonicalFilename();
            VideoArtifact artifact = new VideoArtifact(
                    UUID.randomUUID().toString(),
                    executionId,
                    tracked.getPageId(),
                    tracked.getPopupIndex(),
                    tracked.getCanonicalFilename(),
                    storageKey,
                    CONTENT_TYPE_WEBM,
                    finalizedSize,
                    sha256,
                    tracked.getRegisteredAt()
            );

            results.add(artifact);
            log.info("Finalized video artifact for page '{}': file={}, size={} bytes, sha256={}",
                    tracked.getPageId(), targetPath, finalizedSize, sha256);

            // Clean up temporary recording file safely via Playwright API or filesystem delete
            try {
                video.delete();
            } catch (Exception ex) {
                log.debug("Notice on video.delete() for page '{}': {}", tracked.getPageId(), ex.getMessage());
                try {
                    Files.deleteIfExists(sourcePath);
                } catch (Exception ignored) {
                }
            }
        }

        finalizedArtifacts.clear();
        finalizedArtifacts.addAll(results);
        finalized.set(true);
        return Collections.unmodifiableList(finalizedArtifacts);
    }

    /**
     * Computes the SHA-256 hash of a file on disk.
     */
    public static String computeSha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hash = digest.digest();
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 digest algorithm not available", e);
        }
    }
}
