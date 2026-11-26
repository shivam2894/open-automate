package com.openautomate.integration.cluster;

import com.openautomate.OpenAutomateApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Reusable test harness for multi-node cluster integration tests.
 *
 * <p>Provides programmatic node provisioning, PostgreSQL connection inspection,
 * advisory lock inspection, session termination, and deterministic state assertion loops.
 */
public class ClusterTestHarness {

    private static final Logger log = LoggerFactory.getLogger(ClusterTestHarness.class);

    public static final String DB_URL = System.getProperty("spring.datasource.url",
            System.getenv("SPRING_DATASOURCE_URL") != null && !System.getenv("SPRING_DATASOURCE_URL").isBlank()
                    ? System.getenv("SPRING_DATASOURCE_URL")
                    : "jdbc:postgresql://localhost:5432/openautomate_test");
    public static final String DB_USER = System.getProperty("spring.datasource.username",
            System.getenv("SPRING_DATASOURCE_USERNAME") != null && !System.getenv("SPRING_DATASOURCE_USERNAME").isBlank()
                    ? System.getenv("SPRING_DATASOURCE_USERNAME")
                    : "postgres");
    public static final String DB_PASS = System.getProperty("spring.datasource.password",
            System.getenv("SPRING_DATASOURCE_PASSWORD") != null && !System.getenv("SPRING_DATASOURCE_PASSWORD").isBlank()
                    ? System.getenv("SPRING_DATASOURCE_PASSWORD")
                    : "postgres");

    private static final List<ClusterTestNode> runningNodes = Collections.synchronizedList(new ArrayList<>());

    /**
     * Starts a new independent cluster node with default test cluster configuration.
     */
    public static ClusterTestNode startNode(String nodeId) throws IOException {
        return startNode(nodeId, Collections.emptyMap());
    }

    /**
     * Starts a new independent cluster node with custom override properties.
     */
    public static ClusterTestNode startNode(String nodeId, Map<String, Object> overrides) throws IOException {
        Path tempDir = Files.createTempDirectory("openautomate-cluster-" + nodeId + "-").toRealPath();
        Path logDir = tempDir.resolve("logs");
        Files.createDirectories(logDir);

        Map<String, Object> props = new HashMap<>();
        props.put("openautomate.cluster.node-id", nodeId);
        props.put("openautomate.logging.node-id", nodeId);
        props.put("openautomate.base-dir", tempDir.toAbsolutePath().toString());
        props.put("openautomate.logging.dir", logDir.toAbsolutePath().toString());
        props.put("spring.main.banner-mode", "off");
        props.put("spring.jmx.enabled", "false");
        props.put("spring.datasource.url", DB_URL);
        props.put("spring.datasource.username", DB_USER);
        props.put("spring.datasource.password", DB_PASS);
        props.put("spring.datasource.hikari.pool-name", "HikariPool-" + nodeId);
        props.put("spring.datasource.hikari.maximum-pool-size", "5");
        props.put("spring.datasource.hikari.minimum-idle", "1");
        props.put("openautomate.cluster.heartbeat-interval-ms", "1000");
        props.put("openautomate.cluster.standby-poll-interval-ms", "500");
        props.put("openautomate.cluster.keepalive-probe-interval-ms", "200");
        props.put("openautomate.cluster.keepalive-validation-timeout-seconds", "1");
        props.put("openautomate.cluster.leader-election-enabled", "false");

        // Apply caller overrides
        if (overrides != null) {
            props.putAll(overrides);
        }

        // Convert properties to command-line arguments so they take precedence over application-test.properties
        List<String> argsList = new ArrayList<>();
        props.forEach((k, v) -> argsList.add("--" + k + "=" + v));
        String[] args = argsList.toArray(new String[0]);

        log.info("Bootstrapping independent cluster node [{}] with overrides...", nodeId);
        ConfigurableApplicationContext context = new SpringApplicationBuilder(OpenAutomateApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("test")
                .run(args);

        ClusterTestNode node = new ClusterTestNode(nodeId, context, tempDir);
        runningNodes.add(node);
        return node;
    }

    /**
     * Safely stops all tracked running nodes.
     */
    public static void stopAllNodes() {
        synchronized (runningNodes) {
            for (ClusterTestNode node : runningNodes) {
                try {
                    node.stopGracefully();
                } catch (Exception e) {
                    log.warn("Error stopping node [{}]: {}", node.getNodeId(), e.getMessage());
                }
            }
            runningNodes.clear();
        }
    }

    /**
     * Unregisters a specific node from tracking after intentional stop.
     */
    public static void unregisterNode(ClusterTestNode node) {
        runningNodes.remove(node);
    }

    /**
     * Opens an unpooled administrative JDBC connection directly to PostgreSQL.
     */
    public static Connection getAdminConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
        conn.setAutoCommit(true);
        return conn;
    }

    /**
     * Resets cluster coordination and execution tables between tests.
     */
    public static void cleanDatabaseTables() {
        try (Connection conn = getAdminConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM cluster_nodes");
            stmt.execute("DELETE FROM step_locator_attempts");
            stmt.execute("DELETE FROM step_execution_results");
            stmt.execute("DELETE FROM suite_test_case_executions");
            stmt.execute("DELETE FROM executions");
            stmt.execute("DELETE FROM suite_executions");
            stmt.execute("DELETE FROM suite_schedules");
            // Unlock any leftover advisory locks
            stmt.execute("SELECT pg_advisory_unlock_all()");
        } catch (SQLException e) {
            log.warn("Error during cleanDatabaseTables: {}", e.getMessage());
        }
    }

    /**
     * Checks whether an advisory lock key is currently granted to any PostgreSQL backend session.
     */
    public static boolean isAdvisoryLockHeld(long key) {
        int classId = (int) (key >> 32);
        int objId = (int) (key & 0xFFFFFFFFL);
        String sql = "SELECT COUNT(*) FROM pg_locks WHERE locktype = 'advisory' AND classid = ? AND objid = ? AND granted = true";
        try (Connection conn = getAdminConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, classId);
            ps.setInt(2, objId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            log.error("Error checking advisory lock key {}: {}", key, e.getMessage());
        }
        return false;
    }

    /**
     * Retrieves the backend PID of the session holding the specified 64-bit advisory lock, or -1 if not held.
     */
    public static int getAdvisoryLockHolderPid(long key) {
        int classId = (int) (key >> 32);
        int objId = (int) (key & 0xFFFFFFFFL);
        String sql = "SELECT pid FROM pg_locks WHERE locktype = 'advisory' AND classid = ? AND objid = ? AND granted = true";
        try (Connection conn = getAdminConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, classId);
            ps.setInt(2, objId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            log.error("Error retrieving advisory lock PID for key {}: {}", key, e.getMessage());
        }
        return -1;
    }

    /**
     * Terminates a specific PostgreSQL backend session.
     */
    public static boolean terminateBackendPid(int pid) {
        if (pid <= 0) {
            return false;
        }
        try (Connection conn = getAdminConnection();
             Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("SELECT pg_terminate_backend(" + pid + ")")) {
                if (rs.next()) {
                    return rs.getBoolean(1);
                }
            }
        } catch (SQLException e) {
            log.warn("Error terminating backend PID {}: {}", pid, e.getMessage());
        }
        return false;
    }

    /**
     * Deterministically awaits a condition with a given timeout and polling frequency.
     */
    public static void awaitCondition(Callable<Boolean> condition, Duration timeout, String failureDescription) {
        Instant deadline = Instant.now().plus(timeout);
        Throwable lastError = null;
        while (Instant.now().isBefore(deadline)) {
            try {
                if (Boolean.TRUE.equals(condition.call())) {
                    return;
                }
            } catch (Throwable t) {
                lastError = t;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for condition: " + failureDescription, e);
            }
        }
        String errorMsg = "Condition not met within " + timeout.toMillis() + "ms: " + failureDescription;
        if (lastError != null) {
            throw new AssertionError(errorMsg + " (Last error: " + lastError.getMessage() + ")", lastError);
        }
        throw new AssertionError(errorMsg);
    }
}
