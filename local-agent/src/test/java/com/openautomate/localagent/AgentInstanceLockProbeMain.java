package com.openautomate.localagent;

import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.LocalAgentProperties;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Helper main class spawned in a separate OS JVM process by AgentInstanceLockProcessTest
 * to verify real OS-level FileLock contention, shutdown release, and lock-file persistence.
 */
public final class AgentInstanceLockProbeMain {

    private AgentInstanceLockProbeMain() {
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: AgentInstanceLockProbeMain <stateDir> <hold|oneshot>");
            System.exit(1);
        }
        String stateDir = args[0];
        String mode = args[1];

        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(stateDir);
        AgentInstanceLock lock = new AgentInstanceLock(props);

        try {
            lock.acquire();
            System.out.println("LOCK_ACQUIRED");
            System.out.flush();
        } catch (RuntimeException e) {
            System.out.println("LOCK_FAILED: " + e.getMessage());
            System.out.flush();
            System.exit(2);
            return;
        }

        if ("hold".equalsIgnoreCase(mode)) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                reader.readLine();
            } catch (Exception ignored) {
            }
        }

        lock.release();
        System.out.println("LOCK_RELEASED");
        System.out.flush();
    }
}
