package com.openautomate.localagent;

import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.model.execution.BrowserEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class BrowserProvisioningAndLockTests {

    @TempDir
    Path tempDir;

    @Test
    void detectsInstalledBrowsersAndAvoidsDuplicateProvisioning() throws Exception {
        Path fakeBrowsersDir = tempDir.resolve("ms-playwright");
        Files.createDirectories(fakeBrowsersDir.resolve("chromium-1148"));
        Files.writeString(fakeBrowsersDir.resolve("chromium-1148/chrome"), "bin");

        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(tempDir.resolve("state").toString());
        props.setAutoInstallBrowsers(true);

        AtomicInteger driverCalls = new AtomicInteger(0);
        BrowserProvisioningService service = new BrowserProvisioningService(props) {
            @Override
            public Path resolveBrowsersDirectory() {
                return fakeBrowsersDir;
            }

            @Override
            protected int runDriverCommand(List<String> commandArgs) {
                driverCalls.incrementAndGet();
                return 0;
            }
        };

        List<BrowserEngine> ready = service.ensureDefaultBrowserReady();
        assertEquals(List.of(BrowserEngine.CHROMIUM), ready);
        assertEquals(0, driverCalls.get(), "Should not invoke Playwright driver when chromium is already installed");
        assertEquals(List.of("CHROMIUM"), service.resolveAvailableEngineNames());
        assertTrue(Files.exists(tempDir.resolve("state/browser-provisioning.json")));
    }

    @Test
    void missingBrowserThrowsActionableErrorWhenAutoInstallDisabled() {
        Path emptyBrowsersDir = tempDir.resolve("empty-browsers");
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(tempDir.resolve("state").toString());
        props.setAutoInstallBrowsers(false);

        BrowserProvisioningService service = new BrowserProvisioningService(props) {
            @Override
            public Path resolveBrowsersDirectory() {
                return emptyBrowsersDir;
            }
        };

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.ensureEngineReadyForExecution(BrowserEngine.FIREFOX));
        assertTrue(ex.getMessage().contains("FIREFOX"));
        assertTrue(ex.getMessage().contains("install-browsers --browsers=firefox"));
    }

    @Test
    void parseBrowserListHandlesAllAndCommaSeparated() {
        assertEquals(List.of(BrowserEngine.CHROMIUM, BrowserEngine.FIREFOX, BrowserEngine.WEBKIT),
                BrowserProvisioningService.parseBrowserList("all"));
        assertEquals(List.of(BrowserEngine.CHROMIUM, BrowserEngine.WEBKIT),
                BrowserProvisioningService.parseBrowserList("chromium,webkit"));
        assertEquals(List.of(BrowserEngine.CHROMIUM),
                BrowserProvisioningService.parseBrowserList(""));
    }

    @Test
    void instanceLockAcquireAndReleaseLifecycle() {
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(tempDir.resolve("lock-state").toString());

        AgentInstanceLock lock = new AgentInstanceLock(props);
        lock.acquire();
        assertTrue(Files.exists(tempDir.resolve("lock-state/agent.lock")));
        // Re-acquiring on the same instance is idempotent
        assertDoesNotThrow(lock::acquire);

        lock.release();
        assertTrue(Files.exists(tempDir.resolve("lock-state/agent.lock")),
                "Lock file must remain on disk after release to prevent inode unlink races");
        assertFalse(lock.isHeldByAnotherProcess());
    }
}
