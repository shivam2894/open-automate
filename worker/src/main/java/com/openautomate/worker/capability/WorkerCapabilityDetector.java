package com.openautomate.worker.capability;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Auto-detects local host system properties (OS, CPU, RAM) and installed Playwright
 * browser engines for advertisement during Control Plane registration.
 */
@Component
public class WorkerCapabilityDetector {

    private static final Logger log = LoggerFactory.getLogger(WorkerCapabilityDetector.class);

    // Default Playwright version assumptions matching OpenAutomate 1.48.0 baseline
    private static final String DEFAULT_PLAYWRIGHT_CHROMIUM_REV = "1140";
    private static final String DEFAULT_CHROMIUM_VERSION = "130.0.6723.58";
    private static final String DEFAULT_PLAYWRIGHT_FIREFOX_REV = "1465";
    private static final String DEFAULT_FIREFOX_VERSION = "131.0";
    private static final String DEFAULT_PLAYWRIGHT_WEBKIT_REV = "2083";
    private static final String DEFAULT_WEBKIT_VERSION = "18.0";

    /**
     * Auto-detects hardware and operating system metrics for this worker node.
     */
    public DetectedSystemInfo detectSystemInfo() {
        String hostname = "localhost";
        String ipAddress = "127.0.0.1";

        try {
            InetAddress localHost = InetAddress.getLocalHost();
            if (localHost != null) {
                hostname = localHost.getHostName();
                ipAddress = localHost.getHostAddress();
            }
        } catch (UnknownHostException e) {
            log.warn("Unable to resolve local host network identity, using defaults: {}", e.getMessage());
        }

        String rawOs = System.getProperty("os.name", "LINUX");
        String normalizedOs = normalizeOs(rawOs);
        String osVersion = System.getProperty("os.version", "unknown");
        String architecture = System.getProperty("os.arch", "x86_64");
        int cpuCores = Math.max(1, Runtime.getRuntime().availableProcessors());
        int memoryMb = detectTotalMemoryMb();

        DetectedSystemInfo info = new DetectedSystemInfo(
                hostname, ipAddress, normalizedOs, osVersion, architecture, cpuCores, memoryMb
        );
        log.info("Detected Worker Host System: {}", info);
        return info;
    }

    /**
     * Auto-detects installed Playwright browser binaries on this worker node.
     */
    public List<DetectedCapability> detectBrowserCapabilities() {
        List<DetectedCapability> capabilities = new ArrayList<>();
        boolean headedSupported = isHeadedSupported();

        Path cacheDir = resolvePlaywrightBrowsersPath();
        log.info("Scanning for Playwright browser binaries in: {}", cacheDir);

        if (cacheDir != null && Files.isDirectory(cacheDir)) {
            File[] files = cacheDir.toFile().listFiles();
            if (files != null) {
                for (File file : files) {
                    if (!file.isDirectory()) {
                        continue;
                    }
                    String name = file.getName().toLowerCase(Locale.ROOT);
                    if (name.startsWith("chromium-")) {
                        String rev = name.substring("chromium-".length());
                        capabilities.add(new DetectedCapability(
                                "CHROMIUM", "chromium", DEFAULT_CHROMIUM_VERSION, rev,
                                true, headedSupported, file.getAbsolutePath()
                        ));
                    } else if (name.startsWith("firefox-")) {
                        String rev = name.substring("firefox-".length());
                        capabilities.add(new DetectedCapability(
                                "FIREFOX", "firefox", DEFAULT_FIREFOX_VERSION, rev,
                                true, headedSupported, file.getAbsolutePath()
                        ));
                    } else if (name.startsWith("webkit-")) {
                        String rev = name.substring("webkit-".length());
                        capabilities.add(new DetectedCapability(
                                "WEBKIT", "webkit", DEFAULT_WEBKIT_VERSION, rev,
                                true, headedSupported, file.getAbsolutePath()
                        ));
                    }
                }
            }
        }

        // Verify detected capabilities: only advertise engines that are genuinely executable
        List<DetectedCapability> verifiedCapabilities = new ArrayList<>();
        for (DetectedCapability cap : capabilities) {
            if (isBrowserExecutable(cap.getBrowserEngine())) {
                verifiedCapabilities.add(cap);
            } else {
                log.warn("Browser engine '{}' was detected on disk at '{}' but failed execution launch test. Skipping advertisement.",
                        cap.getBrowserEngine(), cap.getExecutablePath());
            }
        }

        // If no browser directories found on disk or none verified, probe baseline supported engines
        if (verifiedCapabilities.isEmpty()) {
            log.info("No verified Playwright browser caches found on disk; probing runtime environment for executable engines...");
            for (String engineName : List.of("CHROMIUM", "FIREFOX", "WEBKIT")) {
                if (isBrowserExecutable(engineName)) {
                    String rev = switch (engineName) {
                        case "CHROMIUM" -> DEFAULT_PLAYWRIGHT_CHROMIUM_REV;
                        case "FIREFOX" -> DEFAULT_PLAYWRIGHT_FIREFOX_REV;
                        case "WEBKIT" -> DEFAULT_PLAYWRIGHT_WEBKIT_REV;
                        default -> "unknown";
                    };
                    String ver = switch (engineName) {
                        case "CHROMIUM" -> DEFAULT_CHROMIUM_VERSION;
                        case "FIREFOX" -> DEFAULT_FIREFOX_VERSION;
                        case "WEBKIT" -> DEFAULT_WEBKIT_VERSION;
                        default -> "unknown";
                    };
                    verifiedCapabilities.add(new DetectedCapability(
                            engineName, engineName.toLowerCase(Locale.ROOT), ver, rev,
                            true, headedSupported, null
                    ));
                }
            }
        }

        String browserFilter = System.getenv("FILTER_BROWSER");
        if (browserFilter == null || browserFilter.isBlank()) {
            browserFilter = System.getProperty("filter.browser", "all");
        }
        String normalizedFilter = browserFilter.trim().toUpperCase(Locale.ROOT);
        if (!normalizedFilter.equals("ALL")) {
            List<DetectedCapability> filtered = new ArrayList<>();
            for (DetectedCapability c : verifiedCapabilities) {
                if (c.getBrowserEngine().equalsIgnoreCase(normalizedFilter)) {
                    filtered.add(c);
                }
            }
            verifiedCapabilities = filtered;
            log.info("Applied FILTER_BROWSER='{}': retaining {} browser capability(s)", normalizedFilter, verifiedCapabilities.size());
        }

        if (verifiedCapabilities.isEmpty()) {
            log.error("CRITICAL: No executable Playwright browser engines available on this worker host! Check Playwright installation.");
        }

        log.info("Worker advertised capabilities: {} browser engine(s) verified", verifiedCapabilities.size());
        for (DetectedCapability cap : verifiedCapabilities) {
            log.debug("  - {}", cap);
        }

        return Collections.unmodifiableList(verifiedCapabilities);
    }

    /**
     * Verifies that a browser engine can actually be launched in headless mode on this host.
     */
    public boolean isBrowserExecutable(String engineName) {
        try (com.microsoft.playwright.Playwright pw = com.microsoft.playwright.Playwright.create()) {
            com.openautomate.model.execution.BrowserEngine engine = com.openautomate.model.execution.BrowserEngine.fromString(engineName);
            com.microsoft.playwright.BrowserType bt = engine.resolveBrowserType(pw);
            try (com.microsoft.playwright.Browser b = bt.launch(
                    new com.microsoft.playwright.BrowserType.LaunchOptions()
                            .setHeadless(true)
                            .setTimeout(10_000))) {
                return b != null;
            }
        } catch (Throwable t) {
            log.warn("Browser engine '{}' is not executable on this worker host: {}", engineName, t.getMessage());
            return false;
        }
    }

    private Path resolvePlaywrightBrowsersPath() {
        String envPath = System.getenv("PLAYWRIGHT_BROWSERS_PATH");
        if (envPath != null && !envPath.isBlank()) {
            return Paths.get(envPath);
        }

        String userHome = System.getProperty("user.home", "");
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

        if (os.contains("mac") || os.contains("darwin")) {
            return Paths.get(userHome, "Library", "Caches", "ms-playwright");
        } else if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Paths.get(localAppData, "ms-playwright");
            }
            return Paths.get(userHome, "AppData", "Local", "ms-playwright");
        } else {
            return Paths.get(userHome, ".cache", "ms-playwright");
        }
    }

    private boolean isHeadedSupported() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("mac") || os.contains("win")) {
            return true;
        }
        // Linux headed requires DISPLAY or WAYLAND_DISPLAY
        return System.getenv("DISPLAY") != null || System.getenv("WAYLAND_DISPLAY") != null;
    }

    private String normalizeOs(String rawOs) {
        if (rawOs == null) return "LINUX";
        String lower = rawOs.toLowerCase(Locale.ROOT);
        if (lower.contains("linux")) return "LINUX";
        if (lower.contains("mac") || lower.contains("darwin")) return "DARWIN";
        if (lower.contains("win")) return "WINDOWS";
        return "LINUX";
    }

    private int detectTotalMemoryMb() {
        try {
            java.lang.management.OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
            if (osBean instanceof com.sun.management.OperatingSystemMXBean) {
                com.sun.management.OperatingSystemMXBean sunBean = (com.sun.management.OperatingSystemMXBean) osBean;
                long totalBytes = sunBean.getTotalMemorySize();
                if (totalBytes > 0) {
                    return (int) (totalBytes / (1024 * 1024));
                }
            }
        } catch (Throwable ignored) {
            // fallback
        }
        long maxJvmBytes = Runtime.getRuntime().maxMemory();
        return (int) Math.max(1024, maxJvmBytes / (1024 * 1024));
    }
}

