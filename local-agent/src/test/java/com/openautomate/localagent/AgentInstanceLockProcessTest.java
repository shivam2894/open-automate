package com.openautomate.localagent;

import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.localagent.execution.LocalExecutionRunner;
import com.openautomate.localagent.execution.ProcessTreeManager;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.localagent.security.KeysetTrustValidator;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class AgentInstanceLockProcessTest {

    @TempDir
    Path tempDir;

    @Test
    void separateProcessesEnforceExclusiveLockAndKeepLockFileAcrossRestarts() throws Exception {
        Path stateDir = tempDir.resolve("agent-state");
        Path lockFile = stateDir.resolve("agent.lock");
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(stateDir.toString());
        AgentInstanceLock parentProbe = new AgentInstanceLock(props);

        // 1. First separate OS process acquires the lock
        Process proc1 = startProbeProcess(stateDir, "hold");
        try {
            BufferedReader out1 = new BufferedReader(
                    new InputStreamReader(proc1.getInputStream(), StandardCharsets.UTF_8));
            String line1 = out1.readLine();
            assertEquals("LOCK_ACQUIRED", line1, "First process must acquire lock");
            assertTrue(Files.exists(lockFile), "agent.lock must exist while lock is held");
            assertTrue(parentProbe.isHeldByAnotherProcess(),
                    "Probe in another process must detect active OS FileLock");

            // 2. Second separate OS process must fail to acquire the same lock
            Process proc2 = startProbeProcess(stateDir, "oneshot");
            boolean exited2 = proc2.waitFor(15, TimeUnit.SECONDS);
            assertTrue(exited2, "Second process should exit promptly on lock failure");
            assertEquals(2, proc2.exitValue(), "Second process must fail with exit code 2");
            String output2 = new String(proc2.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(output2.contains("LOCK_FAILED"), "Expected LOCK_FAILED output, got: " + output2);

            // 3. Shut down first process cleanly
            try (Writer w = new OutputStreamWriter(proc1.getOutputStream(), StandardCharsets.UTF_8)) {
                w.write("release\n");
                w.flush();
            }
            assertTrue(proc1.waitFor(15, TimeUnit.SECONDS), "First process should exit cleanly");
            assertEquals(0, proc1.exitValue());
            String rest1 = out1.readLine();
            assertEquals("LOCK_RELEASED", rest1);

            // 4. Lock file must NOT be deleted on shutdown (prevents inode unlink race)
            assertTrue(Files.exists(lockFile),
                    "agent.lock must remain on disk after shutdown");
            assertFalse(parentProbe.isHeldByAnotherProcess(),
                    "Lock must be released after process shutdown");

            // 5. Subsequent separate OS process must acquire the lock cleanly
            Process proc3 = startProbeProcess(stateDir, "oneshot");
            assertTrue(proc3.waitFor(15, TimeUnit.SECONDS));
            assertEquals(0, proc3.exitValue(), "Third process must acquire lock after shutdown");
            String output3 = new String(proc3.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(output3.contains("LOCK_ACQUIRED"));
            assertTrue(output3.contains("LOCK_RELEASED"));
            assertTrue(Files.exists(lockFile));
        } finally {
            if (proc1.isAlive()) {
                proc1.destroyForcibly();
            }
        }
    }

    @Test
    void repeatedAcquireAndReleaseCyclesPreserveLockFileAndAllowRestart() {
        Path stateDir = tempDir.resolve("repeat-state");
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(stateDir.toString());
        AgentInstanceLock lock = new AgentInstanceLock(props);

        for (int i = 0; i < 5; i++) {
            lock.acquire();
            assertTrue(Files.exists(stateDir.resolve("agent.lock")));
            lock.release();
            assertTrue(Files.exists(stateDir.resolve("agent.lock")));
            assertFalse(lock.isHeldByAnotherProcess());
        }
    }

    @Test
    void failedLockAcquisitionDoesNotStartRuntimeAndFailedStartupReleasesLock() throws Exception {
        Path stateDir = tempDir.resolve("lifecycle-state");
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(stateDir.toString());
        props.setAutoInstallBrowsers(false);

        ObjectMapper mapper = new ObjectMapper();
        AgentIdentityStore identityStore = new AgentIdentityStore(props, mapper);
        LocalAgentControlPlaneClient client = new LocalAgentControlPlaneClient(props, mapper);
        KeysetTrustValidator trustValidator = new KeysetTrustValidator();
        AtomicBoolean establishCalled = new AtomicBoolean(false);
        LocalAgentAuthSessionManager authManager = new LocalAgentAuthSessionManager(
                props, identityStore, client, trustValidator) {
            @Override
            public String establishSession() {
                establishCalled.set(true);
                throw new IllegalStateException("Simulated auth failure during startup");
            }
        };
        BrowserProvisioningService provisioning = new BrowserProvisioningService(props) {
            @Override
            public List<com.openautomate.model.execution.BrowserEngine> ensureDefaultBrowserReady() {
                return List.of(com.openautomate.model.execution.BrowserEngine.CHROMIUM);
            }
        };
        AgentInstanceLock lock = new AgentInstanceLock(props);
        LocalExecutionRunner runner = new LocalExecutionRunner(
                props, client, authManager, new ProcessTreeManager(), null, null, provisioning);
        LocalAgentLifecycleManager manager = new LocalAgentLifecycleManager(
                props, identityStore, authManager, client, runner, new ProcessTreeManager(), provisioning, lock);

        // Case A: Lock held by another OS process -> startRuntimeLoop fails before establishSession
        Process holder = startProbeProcess(stateDir, "hold");
        try {
            BufferedReader out = new BufferedReader(
                    new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8));
            assertEquals("LOCK_ACQUIRED", out.readLine());

            IllegalStateException lockErr = assertThrows(IllegalStateException.class, manager::startRuntimeLoop);
            assertTrue(lockErr.getMessage().contains("already running"));
            assertFalse(establishCalled.get(), "Runtime startup must abort before establishSession when lock fails");

            try (Writer w = new OutputStreamWriter(holder.getOutputStream(), StandardCharsets.UTF_8)) {
                w.write("release\n");
                w.flush();
            }
            assertTrue(holder.waitFor(15, TimeUnit.SECONDS));
            assertEquals(0, holder.exitValue());
        } finally {
            if (holder.isAlive()) {
                holder.destroyForcibly();
            }
        }

        // Case B: Lock succeeds, establishSession fails -> lock must be released cleanly
        IllegalStateException authErr = assertThrows(IllegalStateException.class, manager::startRuntimeLoop);
        assertTrue(authErr.getMessage().contains("Simulated auth failure"));
        assertTrue(establishCalled.get());
        assertFalse(lock.isHeldByAnotherProcess(), "Failed startup must release acquired instance lock");
        assertTrue(Files.exists(stateDir.resolve("agent.lock")));
    }

    private Process startProbeProcess(Path stateDir, String mode) throws Exception {
        String javaBin = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");
        ProcessBuilder pb = new ProcessBuilder(
                javaBin,
                "-cp", classpath,
                AgentInstanceLockProbeMain.class.getName(),
                stateDir.toString(),
                mode
        );
        pb.redirectErrorStream(true);
        return pb.start();
    }
}
