package com.openautomate.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("OpenAutomateProperties Unit Tests")
class OpenAutomatePropertiesTest {

    private String originalPlaywrightBrowsersPath;

    @BeforeEach
    void setUp() {
        originalPlaywrightBrowsersPath = System.getProperty("playwright.browsers.path");
    }

    @AfterEach
    void tearDown() {
        if (originalPlaywrightBrowsersPath != null) {
            System.setProperty("playwright.browsers.path", originalPlaywrightBrowsersPath);
        } else {
            System.clearProperty("playwright.browsers.path");
        }
    }

    @Test
    @DisplayName("Should return user-home baseDir defaults when baseDir and granular overrides are unset")
    void testDefaultsWhenUnset() {
        OpenAutomateProperties props = new OpenAutomateProperties();

        String userHome = System.getProperty("user.home");
        String defaultBase = Paths.get(userHome, ".openautomate").toString();
        assertThat(props.getBaseDir()).isEqualTo(defaultBase);
        assertThat(props.getBaseDirPath()).isEqualTo(Paths.get(defaultBase).toAbsolutePath().normalize());

        // Derived subdirectories
        assertThat(props.getDataDir()).isEqualTo(Paths.get(defaultBase, "data").toString());
        assertThat(props.getDataDirPath()).isEqualTo(Paths.get(defaultBase, "data").toAbsolutePath().normalize());
        assertThat(props.getDefaultWorkspace()).isEqualTo(Paths.get(defaultBase, "workspaces").toString());
        assertThat(props.getDefaultWorkspacePath()).isEqualTo(Paths.get(defaultBase, "workspaces").toAbsolutePath().normalize());

        List<String> allowed = props.getAllowedWorkspaces();
        assertThat(allowed).containsExactly(Paths.get(defaultBase, "workspaces").toAbsolutePath().normalize().toString());

        // Storage defaults: centralized under baseDir/artifacts
        assertThat(props.getStorage().getArtifactsDir()).isEqualTo(Paths.get(defaultBase, "artifacts").toString());
        assertThat(props.getStorage().isCentralizedMode()).isTrue();
        assertThat(props.getStorage().getArtifactsDirPath()).isEqualTo(Paths.get(defaultBase, "artifacts").toAbsolutePath().normalize());

        // Logging defaults
        assertThat(props.getLogging().getDir()).isEqualTo(Paths.get(defaultBase, "logs").toString());
        assertThat(props.getLogging().getLogDirPath(props.getDataDir()))
                .isEqualTo(Paths.get(defaultBase, "logs").toAbsolutePath().normalize());
    }

    @Test
    @DisplayName("Should derive data, workspace, artifacts, and logs from baseDir when baseDir is set")
    void testBaseDirDerivation() {
        System.clearProperty("playwright.browsers.path");
        OpenAutomateProperties props = new OpenAutomateProperties();
        props.setBaseDir("/mnt/openautomate");

        assertThat(props.getBaseDir()).isEqualTo("/mnt/openautomate");
        assertThat(props.getBaseDirPath()).isEqualTo(Paths.get("/mnt/openautomate").toAbsolutePath().normalize());

        // Automatically derived subdirectories
        assertThat(props.getDataDir()).isEqualTo(Paths.get("/mnt/openautomate", "data").toString());
        assertThat(props.getDataDirPath()).isEqualTo(Paths.get("/mnt/openautomate", "data").toAbsolutePath().normalize());
        assertThat(props.getDefaultWorkspace()).isEqualTo(Paths.get("/mnt/openautomate", "workspaces").toString());
        assertThat(props.getDefaultWorkspacePath()).isEqualTo(Paths.get("/mnt/openautomate", "workspaces").toAbsolutePath().normalize());

        // Allowed workspaces automatically includes derived default workspace
        List<String> allowed = props.getAllowedWorkspaces();
        assertThat(allowed).containsExactly(Paths.get("/mnt/openautomate", "workspaces").toAbsolutePath().normalize().toString());

        // Storage automatically activates CENTRALIZED mode
        assertThat(props.getStorage().getArtifactsDir()).isEqualTo(Paths.get("/mnt/openautomate", "artifacts").toString());
        assertThat(props.getStorage().isCentralizedMode()).isTrue();
        assertThat(props.getStorage().getArtifactsDirPath()).isEqualTo(Paths.get("/mnt/openautomate", "artifacts").toAbsolutePath().normalize());

        // Logging automatically points to baseDir/logs
        assertThat(props.getLogging().getDir()).isEqualTo(Paths.get("/mnt/openautomate", "logs").toString());
        assertThat(props.getLogging().getLogDirPath(props.getDataDir()))
                .isEqualTo(Paths.get("/mnt/openautomate", "logs").toAbsolutePath().normalize());

        // Playwright browsers path automatically set
        assertThat(System.getProperty("playwright.browsers.path"))
                .isEqualTo(Paths.get("/mnt/openautomate", "playwright-browsers").toAbsolutePath().normalize().toString());
    }

    @Test
    @DisplayName("Granular property overrides should take precedence over baseDir derivations")
    void testGranularOverridesPrecedenceOverBaseDir() {
        OpenAutomateProperties props = new OpenAutomateProperties();
        props.setBaseDir("/mnt/openautomate");

        // Explicit granular overrides
        props.setDataDir("/custom/data");
        props.setDefaultWorkspace("/custom/workspaces");
        props.setAllowedWorkspaces(List.of("/custom/workspaces", "/shared/workspaces"));
        props.getStorage().setArtifactsDir("/custom/artifacts");
        props.getStorage().setMode(OpenAutomateProperties.StorageMode.LOCAL);
        props.getLogging().setDir("/custom/logs");
        System.clearProperty("playwright.browsers.path");
        props.setPlaywrightBrowsersPath("/custom/browsers");

        assertThat(props.getDataDir()).isEqualTo("/custom/data");
        assertThat(props.getDefaultWorkspace()).isEqualTo("/custom/workspaces");
        assertThat(props.getAllowedWorkspaces()).containsExactly("/custom/workspaces", "/shared/workspaces");
        assertThat(props.getStorage().getArtifactsDir()).isEqualTo("/custom/artifacts");
        assertThat(props.getStorage().isCentralizedMode()).isFalse(); // Explicit LOCAL override
        assertThat(props.getStorage().getArtifactsDirPath()).isEqualTo(Paths.get("/custom/artifacts").toAbsolutePath().normalize());
        assertThat(props.getLogging().getDir()).isEqualTo("/custom/logs");
        assertThat(props.getLogging().getLogDirPath(props.getDataDir()))
                .isEqualTo(Paths.get("/custom/logs").toAbsolutePath().normalize());
        assertThat(props.getPlaywrightBrowsersPath()).isEqualTo("/custom/browsers");
        assertThat(System.getProperty("playwright.browsers.path"))
                .isEqualTo(Paths.get("/custom/browsers").toAbsolutePath().normalize().toString());
    }

    @Test
    @DisplayName("Blank and empty strings should fall through cleanly without throwing errors")
    void testBlankAndEmptyStringHandling() {
        OpenAutomateProperties props = new OpenAutomateProperties();
        props.setBaseDir("   ");
        props.setDataDir("");
        props.setDefaultWorkspace("   ");
        props.setAllowedWorkspaces(List.of("", "   "));
        props.getStorage().setArtifactsDir("");
        props.getLogging().setDir("  ");

        String userHome = System.getProperty("user.home");
        String defaultBase = Paths.get(userHome, ".openautomate").toString();
        assertThat(props.getBaseDir()).isEqualTo(defaultBase);
        assertThat(props.getDataDir()).isEqualTo(Paths.get(defaultBase, "data").toString());
        assertThat(props.getDefaultWorkspace()).isEqualTo(Paths.get(defaultBase, "workspaces").toString());
        assertThat(props.getAllowedWorkspaces()).containsExactly(Paths.get(defaultBase, "workspaces").toAbsolutePath().normalize().toString());
        assertThat(props.getStorage().isCentralizedMode()).isTrue();
        assertThat(props.getLogging().getDir()).isEqualTo(Paths.get(defaultBase, "logs").toString());
    }
}

