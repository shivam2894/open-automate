package com.openautomate.worker.capability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerCapabilityDetectorTest {

    @Test
    @DisplayName("Should detect system info including OS, CPU cores and memory")
    void testDetectSystemInfo() {
        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        DetectedSystemInfo info = detector.detectSystemInfo();

        assertThat(info).isNotNull();
        assertThat(info.getHostname()).isNotBlank();
        assertThat(info.getOs()).isIn("LINUX", "DARWIN", "WINDOWS");
        assertThat(info.getCpuCores()).isGreaterThanOrEqualTo(1);
        assertThat(info.getMemoryMb()).isGreaterThanOrEqualTo(128);
        assertThat(info.getArchitecture()).isNotBlank();
    }

    @Test
    @DisplayName("Should detect at least baseline browser capabilities (Chromium, Firefox, WebKit)")
    void testDetectBrowserCapabilities() {
        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        List<DetectedCapability> capabilities = detector.detectBrowserCapabilities();

        assertThat(capabilities).isNotEmpty();
        assertThat(capabilities).anyMatch(c -> "CHROMIUM".equalsIgnoreCase(c.getBrowserEngine()));
        assertThat(capabilities).allMatch(c -> c.getPlaywrightRevision() != null && !c.getPlaywrightRevision().isBlank());
        assertThat(capabilities).allMatch(c -> c.getBrowserVersion() != null && !c.getBrowserVersion().isBlank());
    }
}

