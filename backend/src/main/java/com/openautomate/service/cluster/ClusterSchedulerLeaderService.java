package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.service.auth.SecurityAuditService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Clustered Scheduler Leader Election Service.
 *
 * <p>Coordinates singleton execution of cluster-wide scheduled tasks across multiple OpenAutomate nodes
 * using PostgreSQL session-level advisory locks pinned to an unpooled dedicated physical JDBC connection.
 *
 * <p>Enforces strict state transitions:
 * <ul>
 *   <li>{@link LeaderState#FOLLOWER}: Standby node periodically polling for leadership.</li>
 *   <li>{@link LeaderState#ACQUIRING}: Attempting non-blocking lock acquisition.</li>
 *   <li>{@link LeaderState#LEADER}: Holding PostgreSQL advisory lock and actively probing connection health.</li>
 *   <li>{@link LeaderState#STOPPING}: Clean lifecycle teardown releasing server locks.</li>
 * </ul>
 */
@Service
public class ClusterSchedulerLeaderService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ClusterSchedulerLeaderService.class);

    public enum LeaderState {
        FOLLOWER,
        ACQUIRING,
        LEADER,
        STOPPING
    }

    /**
     * Listener interface notified when cluster scheduler leadership is acquired or surrendered.
     */
    public interface LeadershipListener {
        void onLeadershipAcquired();
        void onLeadershipLost();
    }

    private final DataSource dataSource;
    private final OpenAutomateProperties properties;
    private final ClusterNodeRegistryService clusterNodeRegistryService;
    private final SecurityAuditService securityAuditService;
    private final long lockKey;

    private final AtomicBoolean isLeader = new AtomicBoolean(false);
    private final AtomicReference<LeaderState> state = new AtomicReference<>(LeaderState.FOLLOWER);
    private final CopyOnWriteArrayList<LeadershipListener> listeners = new CopyOnWriteArrayList<>();

    private volatile Connection dedicatedConnection;
    private ScheduledExecutorService electionExecutor;

    @Autowired
    public ClusterSchedulerLeaderService(@Autowired(required = false) DataSource dataSource,
                                         @Autowired(required = false) OpenAutomateProperties properties,
                                         @Autowired(required = false) ClusterNodeRegistryService clusterNodeRegistryService,
                                         @Autowired(required = false) SecurityAuditService securityAuditService) {
        this.dataSource = dataSource;
        this.properties = properties;
        this.clusterNodeRegistryService = clusterNodeRegistryService;
        this.securityAuditService = securityAuditService;
        this.lockKey = ClusteredLockKeyGenerator.schedulerLeaderKey();
    }

    @PostConstruct
    public synchronized void init() {
        if (properties != null && properties.getCluster() != null && !properties.getCluster().isLeaderElectionEnabled()) {
            this.isLeader.set(true);
            this.state.set(LeaderState.LEADER);
            log.info("Clustered scheduler leader election disabled via configuration. Node [{}] assumes standalone leadership.", getNodeId());
            return;
        }

        if (dataSource == null) {
            this.isLeader.set(true);
            this.state.set(LeaderState.LEADER);
            log.info("No DataSource configured; node [{}] assumes standalone scheduler leadership.", getNodeId());
            return;
        }

        this.electionExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "cluster-leader-election-" + getNodeId());
            t.setDaemon(true);
            return t;
        });

        // Attempt initial acquisition immediately and schedule cyclic loop
        this.electionExecutor.schedule(this::runElectionCycle, 100, TimeUnit.MILLISECONDS);
    }

    /**
     * Executes a single leader election or keepalive probe cycle.
     */
    public void runElectionCycle() {
        if (state.get() == LeaderState.STOPPING || Thread.currentThread().isInterrupted()) {
            return;
        }

        try {
            if (state.get() == LeaderState.LEADER) {
                probeKeepalive();
            } else if (state.get() == LeaderState.FOLLOWER) {
                tryAcquireLeadership();
            }
        } catch (Throwable t) {
            log.warn("Unexpected error during leader election cycle for node [{}]: {}", getNodeId(), t.getMessage(), t);
        } finally {
            scheduleNextCycle();
        }
    }

    private void scheduleNextCycle() {
        if (state.get() == LeaderState.STOPPING || electionExecutor == null || electionExecutor.isShutdown()) {
            return;
        }

        long delayMs = (state.get() == LeaderState.LEADER)
                ? getKeepaliveProbeIntervalMs()
                : getStandbyPollIntervalMs();

        try {
            electionExecutor.schedule(this::runElectionCycle, delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
            // Context shutting down
        }
    }

    /**
     * Attempts to acquire the cluster-wide scheduler leader advisory lock.
     *
     * @return {@code true} if leadership was acquired; {@code false} otherwise
     */
    public synchronized boolean tryAcquireLeadership() {
        if (state.get() == LeaderState.STOPPING) {
            return false;
        }
        if (state.get() == LeaderState.LEADER && isLeader.get()) {
            return true;
        }
        if (dataSource == null) {
            state.set(LeaderState.LEADER);
            isLeader.set(true);
            notifyLeadershipAcquired();
            return true;
        }

        if (!state.compareAndSet(LeaderState.FOLLOWER, LeaderState.ACQUIRING)) {
            return false;
        }

        Connection conn = null;
        try {
            conn = dataSource.getConnection();
            conn.setAutoCommit(true);
            try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                stmt.setLong(1, lockKey);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next() && rs.getBoolean(1)) {
                        this.dedicatedConnection = conn;
                        this.state.set(LeaderState.LEADER);
                        this.isLeader.set(true);
                        log.info("Node [{}] acquired clustered scheduler leadership with lock key 0x{}",
                                getNodeId(), Long.toHexString(lockKey));
                        recordAudit("CLUSTER_SCHEDULER_LEADER_ACQUIRED", "Leadership acquired via advisory lock");
                        notifyLeadershipAcquired();
                        return true;
                    }
                }
            }

            safeCloseConnection(conn);
            this.state.set(LeaderState.FOLLOWER);
            return false;
        } catch (Throwable t) {
            safeCloseConnection(conn);
            this.state.set(LeaderState.FOLLOWER);
            log.debug("Node [{}] failed to acquire scheduler leader lock: {}", getNodeId(), t.getMessage());
            return false;
        }
    }

    /**
     * Periodically probes the dedicated JDBC connection via {@link Connection#isValid(int)}.
     * If validation fails or times out, immediately triggers fail-closed demotion.
     *
     * @return {@code true} if connection is valid; {@code false} if validation failed and demotion occurred
     */
    public synchronized boolean probeKeepalive() {
        if (state.get() != LeaderState.LEADER) {
            return false;
        }

        Connection conn = this.dedicatedConnection;
        if (conn == null) {
            log.warn("Node [{}] is in LEADER state but dedicated connection is null. Failing closed.", getNodeId());
            failClosed("Dedicated connection is null");
            return false;
        }

        int timeoutSec = getKeepaliveValidationTimeoutSeconds();
        try {
            if (!conn.isValid(timeoutSec)) {
                log.warn("Node [{}] keepalive probe failed: connection.isValid({}) returned false. Failing closed.",
                        getNodeId(), timeoutSec);
                failClosed("Connection validation returned false");
                return false;
            }
            return true;
        } catch (Throwable t) {
            log.warn("Node [{}] keepalive probe threw exception ({}). Failing closed.", getNodeId(), t.getMessage());
            failClosed("Connection validation threw exception: " + t.getMessage());
            return false;
        }
    }

    /**
     * Immediately demotes node from LEADER to FOLLOWER, closes local socket quietly,
     * and suspends all recurring scheduled operations.
     *
     * <p>Note: Discarding the local connection reference does NOT assume immediate server-side
     * lock release across a partitioned network. PostgreSQL retains the session advisory lock
     * until server-side TCP keepalive or session termination occurs.
     */
    public synchronized void failClosed(String reason) {
        LeaderState prev = state.getAndSet(LeaderState.FOLLOWER);
        boolean wasLeader = isLeader.getAndSet(false);

        Connection conn = this.dedicatedConnection;
        this.dedicatedConnection = null;

        if (conn != null) {
            if (dataSource instanceof com.zaxxer.hikari.HikariDataSource hikari) {
                try {
                    hikari.evictConnection(conn);
                } catch (Throwable ignored) {}
            }
            safeCloseConnection(conn);
        }

        if (wasLeader) {
            log.warn("Node [{}] lost clustered scheduler leadership (reason: {}). Fail-closed triggered.",
                    getNodeId(), reason);
            recordAudit("CLUSTER_SCHEDULER_LEADER_LOST", reason);
            notifyLeadershipLost();
        }
    }

    /**
     * Gracefully surrenders scheduler leadership, executing explicit {@code pg_advisory_unlock}
     * and closing the dedicated connection cleanly.
     */
    public synchronized void relinquishLeadership() {
        if (state.get() != LeaderState.LEADER && !isLeader.get()) {
            return;
        }

        log.info("Relinquishing clustered scheduler leadership for node [{}]...", getNodeId());
        this.state.set(LeaderState.FOLLOWER);
        this.isLeader.set(false);

        Connection conn = this.dedicatedConnection;
        this.dedicatedConnection = null;

        if (conn != null) {
            try {
                if (!conn.isClosed()) {
                    try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_advisory_unlock(?);")) {
                        stmt.setLong(1, lockKey);
                        stmt.execute();
                    }
                }
            } catch (SQLException e) {
                log.warn("Error releasing advisory unlock during leadership surrender: {}", e.getMessage());
            } finally {
                safeCloseConnection(conn);
            }
        }

        recordAudit("CLUSTER_SCHEDULER_LEADER_RELINQUISHED", "Graceful leadership surrender");
        notifyLeadershipLost();
        log.info("Node [{}] successfully relinquished leadership and unlocked key 0x{}",
                getNodeId(), Long.toHexString(lockKey));
    }

    @Override
    @PreDestroy
    public synchronized void destroy() {
        LeaderState prev = state.getAndSet(LeaderState.STOPPING);
        boolean wasLeader = isLeader.getAndSet(false);

        if (electionExecutor != null) {
            electionExecutor.shutdownNow();
        }

        Connection conn = this.dedicatedConnection;
        this.dedicatedConnection = null;

        if (conn != null) {
            try {
                if (!conn.isClosed()) {
                    try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_advisory_unlock(?);")) {
                        stmt.setLong(1, lockKey);
                        stmt.execute();
                    }
                }
            } catch (SQLException e) {
                log.debug("Error releasing advisory lock during shutdown: {}", e.getMessage());
            } finally {
                safeCloseConnection(conn);
            }
        }

        if (wasLeader) {
            notifyLeadershipLost();
        }
    }

    public boolean isLeader() {
        return isLeader.get();
    }

    public LeaderState getState() {
        return state.get();
    }

    public long getLockKey() {
        return lockKey;
    }

    public Connection getDedicatedConnection() {
        return dedicatedConnection;
    }

    public void setDedicatedConnectionForTesting(Connection conn) {
        this.dedicatedConnection = conn;
    }

    public void addLeadershipListener(LeadershipListener listener) {
        if (listener != null) {
            listeners.add(listener);
            if (isLeader.get()) {
                try {
                    listener.onLeadershipAcquired();
                } catch (Throwable t) {
                    log.error("Error invoking onLeadershipAcquired on listener registration: {}", t.getMessage(), t);
                }
            }
        }
    }

    public void removeLeadershipListener(LeadershipListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private void notifyLeadershipAcquired() {
        for (LeadershipListener listener : listeners) {
            try {
                listener.onLeadershipAcquired();
            } catch (Throwable t) {
                log.error("Error invoking onLeadershipAcquired listener: {}", t.getMessage(), t);
            }
        }
    }

    private void notifyLeadershipLost() {
        for (LeadershipListener listener : listeners) {
            try {
                listener.onLeadershipLost();
            } catch (Throwable t) {
                log.error("Error invoking onLeadershipLost listener: {}", t.getMessage(), t);
            }
        }
    }

    private void safeCloseConnection(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (!conn.isClosed()) {
                try (java.sql.Statement stmt = conn.createStatement()) {
                    stmt.execute("SELECT pg_advisory_unlock_all();");
                } catch (Throwable ignored) {}
                conn.close();
            }
        } catch (Throwable ignored) {}
    }

    private String getNodeId() {
        if (clusterNodeRegistryService != null && clusterNodeRegistryService.getNodeId() != null) {
            return clusterNodeRegistryService.getNodeId();
        }
        if (properties != null && properties.getCluster() != null && properties.getCluster().getNodeId() != null) {
            return properties.getCluster().getNodeId();
        }
        return "node-unknown";
    }

    private long getStandbyPollIntervalMs() {
        if (properties != null && properties.getCluster() != null) {
            return properties.getCluster().getStandbyPollIntervalMs();
        }
        return 5000L;
    }

    private long getKeepaliveProbeIntervalMs() {
        if (properties != null && properties.getCluster() != null) {
            return properties.getCluster().getKeepaliveProbeIntervalMs();
        }
        return 2000L;
    }

    private int getKeepaliveValidationTimeoutSeconds() {
        if (properties != null && properties.getCluster() != null) {
            int timeout = properties.getCluster().getKeepaliveValidationTimeoutSeconds();
            return timeout > 0 ? timeout : 2;
        }
        return 2;
    }

    private void recordAudit(String eventType, String detail) {
        if (securityAuditService != null) {
            try {
                securityAuditService.recordAuditEvent(
                        eventType,
                        null,
                        "system:scheduler",
                        null,
                        "cluster-scheduler",
                        Map.of(
                                "nodeId", getNodeId(),
                                "detail", detail,
                                "lockKey", "0x" + Long.toHexString(lockKey)
                        )
                );
            } catch (Throwable t) {
                log.debug("Audit logging failed for {}: {}", eventType, t.getMessage());
            }
        }
    }
}
