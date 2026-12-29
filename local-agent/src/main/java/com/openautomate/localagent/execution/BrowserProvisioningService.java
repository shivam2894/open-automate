package com.openautomate.localagent.execution;

import com.microsoft.playwright.impl.driver.Driver;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.model.execution.BrowserEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;

/**
 * Manages Playwright browser cache discovery, missing-browser detection,
 * first-run/explicit provisioning, and accurate capability reporting.
 *
 * Avoids calling com.microsoft.playwright.CLI.main() directly because CLI.main()
 * invokes System.exit(). Instead uses Playwright's Driver process builder directly
 * so provisioning runs safely inside the Local Agent process lifecycle.
 */
@Component
public class BrowserProvisioningService {

    private static final Logger log = LoggerFactory.getLogger(BrowserProvisioningService.class);
    private static final List<BrowserEngine> SUPPORTED_ORDER = List.of(
            BrowserEngine.CHROMIUM,
            BrowserEngine.FIREFOX,
            BrowserEngine.WEBKIT
    );

    private final LocalAgentProperties properties;

    public BrowserProvisioningService(LocalAgentProperties properties) {
        this.properties = properties;
    }

    /**
     * Resolves the Playwright browsers cache directory using Playwright's platform conventions,
     * honoring PLAYWRIGHT_BROWSERS_PATH when set.
     */
    public Path resolveBrowsersDirectory() {
        String envPath = System.getenv("PLAYWRIGHT_BROWSERS_PATH");
        if (envPath != null && !envPath.isBlank() && !"0".equals(envPath.trim())) {
            return Paths.get(envPath.trim()).toAbsolutePath().normalize();
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String userHome = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Paths.get(localAppData, "ms-playwright").toAbsolutePath().normalize();
            }
            return Paths.get(userHome, "AppData", "Local", "ms-playwright").toAbsolutePath().normalize();
        }
        if (os.contains("mac")) {
            return Paths.get(userHome, "Library", "Caches", "ms-playwright").toAbsolutePath().normalize();
        }
        String xdgCache = System.getenv("XDG_CACHE_HOME");
        if (xdgCache != null && !xdgCache.isBlank()) {
            return Paths.get(xdgCache.trim(), "ms-playwright").toAbsolutePath().normalize();
        }
        return Paths.get(userHome, ".cache", "ms-playwright").toAbsolutePath().normalize();
    }

    /**
     * Detects which Playwright browser engines currently exist on disk.
     * If an explicit browserExecutablePath or browserChannel is configured, CHROMIUM is also
     * considered available when that override is valid.
     */
    public List<BrowserEngine> detectInstalledEngines() {
        Path browsersDir = resolveBrowsersDirectory();
        Set<BrowserEngine> detected = EnumSet.noneOf(BrowserEngine.class);

        if (Files.isDirectory(browsersDir)) {
            for (BrowserEngine engine : SUPPORTED_ORDER) {
                if (hasEngineDirectory(browsersDir, engineDirectoryPrefix(engine))) {
                    detected.add(engine);
                }
            }
        }

        if (properties.getBrowserExecutablePath() != null && !properties.getBrowserExecutablePath().isBlank()) {
            Path exe = Paths.get(properties.getBrowserExecutablePath().trim());
            if (Files.exists(exe)) {
                detected.add(BrowserEngine.CHROMIUM);
            }
        } else if (properties.getBrowserChannel() != null && !properties.getBrowserChannel().isBlank()) {
            detected.add(BrowserEngine.CHROMIUM);
        }

        return SUPPORTED_ORDER.stream().filter(detected::contains).toList();
    }

    public boolean isEngineAvailable(BrowserEngine engine) {
        if (engine == null) {
            return false;
        }
        return detectInstalledEngines().contains(engine);
    }

    /**
     * Returns engine names ("CHROMIUM", "FIREFOX", "WEBKIT") for polling and capability reporting.
     * Never advertises engines that are not installed locally, unless no custom executable is set
     * and the default list has not yet been provisioned (in which case CHROMIUM is checked first).
     */
    public List<String> resolveAvailableEngineNames() {
        List<BrowserEngine> installed = detectInstalledEngines();
        if (installed.isEmpty()) {
            return Collections.emptyList();
        }
        return installed.stream().map(Enum::name).toList();
    }

    public List<Map<String, String>> buildCapabilityPayloads() {
        List<BrowserEngine> installed = detectInstalledEngines();
        if (installed.isEmpty()) {
            return List.of(Map.of("browserEngine", "CHROMIUM", "browserVersion", "unprovisioned"));
        }
        return installed.stream()
                .map(engine -> Map.of(
                        "browserEngine", engine.name(),
                        "browserVersion", "playwright"))
                .toList();
    }

    /**
     * Ensures at least Chromium is available when starting the daemon.
     * Avoids re-downloading when already present on disk.
     */
    public List<BrowserEngine> ensureDefaultBrowserReady() {
        List<BrowserEngine> installed = detectInstalledEngines();
        if (!installed.isEmpty()) {
            writeProvisioningMarker(installed);
            log.info("Playwright browsers ready ({}): {}", resolveBrowsersDirectory(),
                    installed.stream().map(Enum::name).toList());
            return installed;
        }
        if (!properties.isAutoInstallBrowsers()) {
            log.warn("No Playwright browsers found in {} and auto-install is disabled. "
                            + "Run 'install-browsers' before executing browser tests.",
                    resolveBrowsersDirectory());
            return Collections.emptyList();
        }
        log.info("No Playwright browsers found in {}. Provisioning default browser (chromium)...",
                resolveBrowsersDirectory());
        installEngines(List.of(BrowserEngine.CHROMIUM));
        return detectInstalledEngines();
    }

    /**
     * Ensures the requested engine is installed before launching a test, installing on-demand if enabled,
     * or throwing an actionable error message.
     */
    public void ensureEngineReadyForExecution(BrowserEngine engine) {
        BrowserEngine target = engine != null ? engine : BrowserEngine.CHROMIUM;
        if (isEngineAvailable(target)) {
            return;
        }
        if (properties.isAutoInstallBrowsers()) {
            log.info("Requested browser engine {} is not installed locally; provisioning now...", target);
            installEngines(List.of(target));
        }
        if (!isEngineAvailable(target)) {
            throw new IllegalStateException(missingBrowserMessage(target));
        }
    }

    public String missingBrowserMessage(BrowserEngine engine) {
        String cliName = engineCliName(engine != null ? engine : BrowserEngine.CHROMIUM);
        return "Playwright browser '" + (engine != null ? engine.name() : "CHROMIUM")
                + "' is not installed locally (checked " + resolveBrowsersDirectory() + "). "
                + "Run 'openautomate-local-agent install-browsers --browsers=" + cliName
                + "' or ensure network access to download Playwright browsers.";
    }

    /**
     * Installs the specified Playwright browser engines via Playwright's Driver CLI subprocess.
     */
    public void installEngines(List<BrowserEngine> engines) {
        List<BrowserEngine> targets = (engines == null || engines.isEmpty())
                ? List.of(BrowserEngine.CHROMIUM)
                : engines;
        List<String> args = new ArrayList<>();
        args.add("install");
        for (BrowserEngine engine : targets) {
            args.add(engineCliName(engine));
        }
        int exitCode = runDriverCommand(args);
        if (exitCode != 0) {
            throw new IllegalStateException(
                    "Playwright browser installation failed (exitCode=" + exitCode + ", args=" + args + "). "
                            + "Check internet connectivity and write permissions to " + resolveBrowsersDirectory());
        }
        List<BrowserEngine> installed = detectInstalledEngines();
        writeProvisioningMarker(installed);
        log.info("Playwright browser provisioning finished. Installed engines: {}", installed);
    }

    protected int runDriverCommand(List<String> commandArgs) {
        try {
            Driver driver = Driver.ensureDriverInstalled(Collections.emptyMap(), false);
            ProcessBuilder pb = driver.createProcessBuilder();
            pb.command().addAll(commandArgs);
            String version = com.microsoft.playwright.Playwright.class.getPackage().getImplementationVersion();
            if (version != null) {
                pb.environment().put("PW_CLI_DISPLAY_VERSION", version);
            }
            pb.inheritIO();
            Process process = pb.start();
            return process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while installing Playwright browsers", e);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to invoke Playwright driver for browser installation: "
                    + e.getMessage(), e);
        }
    }

    public static List<BrowserEngine> parseBrowserList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of(BrowserEngine.CHROMIUM);
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if ("all".equals(trimmed)) {
            return SUPPORTED_ORDER;
        }
        List<BrowserEngine> parsed = new ArrayList<>();
        for (String token : trimmed.split(",")) {
            String t = token.trim().toUpperCase(Locale.ROOT);
            if (t.isEmpty()) {
                continue;
            }
            parsed.add(BrowserEngine.valueOf(t));
        }
        return parsed.isEmpty() ? List.of(BrowserEngine.CHROMIUM) : parsed;
    }

    private void writeProvisioningMarker(List<BrowserEngine> installed) {
        try {
            Path stateDir = properties.resolveStateDirectory();
            Files.createDirectories(stateDir);
            Path marker = stateDir.resolve("browser-provisioning.json");
            String payload = "{\"checkedAt\":\"" + Instant.now() + "\",\"browsersDir\":\""
                    + escapeJson(resolveBrowsersDirectory().toString()) + "\",\"installed\":"
                    + installed.stream().map(e -> "\"" + e.name() + "\"").toList() + "}\n";
            Files.writeString(marker, payload, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.debug("Could not write browser provisioning marker: {}", e.getMessage());
        }
    }

    private static boolean hasEngineDirectory(Path browsersDir, String prefix) {
        try (Stream<Path> entries = Files.list(browsersDir)) {
            return entries.anyMatch(p -> Files.isDirectory(p)
                    && p.getFileName().toString().startsWith(prefix)
                    && !isDirectoryEmpty(p));
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isDirectoryEmpty(Path dir) {
        try (Stream<Path> children = Files.list(dir)) {
            return children.findAny().isEmpty();
        } catch (IOException e) {
            return true;
        }
    }

    private static String engineDirectoryPrefix(BrowserEngine engine) {
        return switch (engine) {
            case CHROMIUM -> "chromium-";
            case FIREFOX -> "firefox-";
            case WEBKIT -> "webkit-";
        };
    }

    private static String engineCliName(BrowserEngine engine) {
        return switch (engine) {
            case CHROMIUM -> "chromium";
            case FIREFOX -> "firefox";
            case WEBKIT -> "webkit";
        };
    }

    private static String escapeJson(String val) {
        return val.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
