package com.openautomate.integration.cluster;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import com.openautomate.service.cluster.ClusterSchedulerLeaderService;
import com.openautomate.service.cluster.DistributedProjectLockService;
import com.openautomate.service.execution.ExecutionHeartbeatService;
import com.openautomate.service.execution.ExecutionRecoveryService;
import com.openautomate.service.schedule.SuiteScheduleService;
import com.openautomate.service.schedule.SuiteSchedulerManager;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Encapsulates an independently running OpenAutomate backend node instance within a cluster test topology.
 *
 * Each node maintains:
 * <ul>
 *   <li>Its own Spring {@link ConfigurableApplicationContext} and lifecycle.</li>
 *   <li>Its own distinct {@code node_id} and incarnation UUID.</li>
 *   <li>Its own isolated {@link HikariDataSource} connection pool.</li>
 *   <li>Its own isolated workspace and logging filesystem directory.</li>
 *   <li>Its own scheduler leader election and heartbeat instances.</li>
 * </ul>
 */
public class ClusterTestNode implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ClusterTestNode.class);

    private final String nodeId;
    private final String incarnationId;
    private final ConfigurableApplicationContext context;
    private final Path tempDir;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public ClusterTestNode(String nodeId, ConfigurableApplicationContext context, Path tempDir) {
        this.nodeId = nodeId;
        this.context = context;
        this.tempDir = tempDir;
        this.incarnationId = context.getBean(ClusterNodeRegistryService.class).getIncarnationId();
    }

    public String getNodeId() {
        return nodeId;
    }

    public String getIncarnationId() {
        return incarnationId;
    }

    public ConfigurableApplicationContext getContext() {
        return context;
    }

    public <T> T getBean(Class<T> beanClass) {
        return context.getBean(beanClass);
    }

    public ClusterNodeRegistryService getNodeRegistry() {
        return context.getBean(ClusterNodeRegistryService.class);
    }

    public DistributedProjectLockService getProjectLockService() {
        return context.getBean(DistributedProjectLockService.class);
    }

    public ExecutionHeartbeatService getHeartbeatService() {
        return context.getBean(ExecutionHeartbeatService.class);
    }

    public ExecutionRecoveryService getRecoveryService() {
        return context.getBean(ExecutionRecoveryService.class);
    }

    public ClusterSchedulerLeaderService getLeaderService() {
        return context.getBean(ClusterSchedulerLeaderService.class);
    }

    public SuiteSchedulerManager getSchedulerManager() {
        return context.getBean(SuiteSchedulerManager.class);
    }

    public SuiteScheduleService getScheduleService() {
        return context.getBean(SuiteScheduleService.class);
    }

    public DataSource getDataSource() {
        return context.getBean(DataSource.class);
    }

    public JdbcTemplate getJdbcTemplate() {
        return context.getBean(JdbcTemplate.class);
    }

    public TransactionTemplate getTransactionTemplate() {
        return context.getBean(TransactionTemplate.class);
    }

    public OpenAutomateProperties getProperties() {
        return context.getBean(OpenAutomateProperties.class);
    }

    public Path getTempDir() {
        return tempDir;
    }

    /**
     * Gracefully stops the node instance, allowing all Spring {@code @PreDestroy} hooks
     * to execute (deregistering to TERMINATED in cluster_nodes, releasing locks, closing pool).
     */
    public void stopGracefully() {
        if (closed.compareAndSet(false, true)) {
            log.info("Gracefully stopping cluster node [{}]...", nodeId);
            try {
                context.close();
            } catch (Exception e) {
                log.warn("Error during graceful shutdown of node [{}]: {}", nodeId, e.getMessage());
            } finally {
                cleanupTempDir();
            }
        }
    }

    /**
     * Simulates an abrupt node crash (e.g. SIGKILL, fatal power loss).
     * Bypasses the application-level @PreDestroy deregistration logic so that the node remains
     * recorded as ACTIVE in PostgreSQL until detected and swept by cluster recovery mechanisms.
     */
    public void simulateAbruptCrash() {
        if (closed.compareAndSet(false, true)) {
            log.info("Simulating abrupt crash of cluster node [{}]...", nodeId);

            // 1. Bypass ClusterNodeRegistryService deregister() by setting initialized = false
            try {
                ClusterNodeRegistryService reg = getNodeRegistry();
                Field initField = ClusterNodeRegistryService.class.getDeclaredField("initialized");
                initField.setAccessible(true);
                initField.setBoolean(reg, false);
            } catch (Exception e) {
                log.warn("Could not suppress node registry deregistration flag: {}", e.getMessage());
            }

            // 2. Sever dedicated leader election connection at PostgreSQL process level if held
            try {
                ClusterSchedulerLeaderService leaderService = getLeaderService();
                Connection dedicatedConn = leaderService.getDedicatedConnection();
                if (dedicatedConn != null && !dedicatedConn.isClosed()) {
                    int pid = -1;
                    try (Statement stmt = dedicatedConn.createStatement();
                         ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
                        if (rs.next()) {
                            pid = rs.getInt(1);
                        }
                    }
                    if (pid > 0) {
                        try (Connection adminConn = getDataSource().getConnection();
                             Statement killStmt = adminConn.createStatement()) {
                            killStmt.execute("SELECT pg_terminate_backend(" + pid + ")");
                            log.info("Severed dedicated leader backend PID [{}] for node [{}]", pid, nodeId);
                        }
                    }
                }
            } catch (Exception e) {
                log.debug("No dedicated connection to sever or already closed: {}", e.getMessage());
            }

            // 3. Close the context without allowing graceful cleanup
            try {
                context.close();
            } catch (Exception e) {
                log.debug("Suppressed context close exception during simulated crash of [{}]: {}", nodeId, e.getMessage());
            } finally {
                cleanupTempDir();
            }
        }
    }

    @Override
    public void close() {
        stopGracefully();
    }

    private void cleanupTempDir() {
        if (tempDir != null && Files.exists(tempDir)) {
            try {
                Files.walk(tempDir)
                        .sorted(Comparator.reverseOrder())
                        .map(Path::toFile)
                        .forEach(File::delete);
            } catch (IOException ignored) {}
        }
    }
}
