package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.ClusterNodeJpaRepository;
import com.openautomate.repository.entity.ClusterNodeEntity;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.apache.logging.log4j.ThreadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Service managing persistent cluster node registry, runtime incarnation lifecycle,
 * scheduled heartbeats (10s), graceful drain on termination, and 7-day retention purging.
 */
@Service
public class ClusterNodeRegistryService {

    private static final Logger log = LoggerFactory.getLogger(ClusterNodeRegistryService.class);

    private final ClusterNodeJpaRepository clusterNodeRepository;
    private final OpenAutomateProperties properties;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Lazy
    @Autowired(required = false)
    private ClusterNodeRegistryService self;

    @Value("${server.port:8080}")
    private int serverPort;

    private String nodeId;
    private final String incarnationId = UUID.randomUUID().toString();
    private String hostname = "localhost";
    private String ipAddress = "127.0.0.1";
    private volatile boolean initialized = false;
    private volatile boolean terminating = false;
    private final ReentrantLock lifecycleLock = new ReentrantLock();

    public ClusterNodeRegistryService(ClusterNodeJpaRepository clusterNodeRepository,
                                      OpenAutomateProperties properties) {
        this.clusterNodeRepository = clusterNodeRepository;
        this.properties = properties;
    }

    @PostConstruct
    public void init() {
        resolveNodeIdentity();
        registerNode();
    }

    /**
     * Resolves the persistent node identifier and local network coordinates.
     */
    void resolveNodeIdentity() {
        if (properties.getCluster() != null && properties.getCluster().getNodeId() != null
                && !properties.getCluster().getNodeId().trim().isEmpty()) {
            this.nodeId = properties.getCluster().getNodeId().trim();
        } else if (System.getenv("OPENAUTOMATE_NODE_ID") != null
                && !System.getenv("OPENAUTOMATE_NODE_ID").trim().isEmpty()) {
            this.nodeId = System.getenv("OPENAUTOMATE_NODE_ID").trim();
        } else if (properties.getLogging() != null && properties.getLogging().getNodeId() != null
                && !properties.getLogging().getNodeId().trim().isEmpty()) {
            this.nodeId = properties.getLogging().getNodeId().trim();
        } else {
            try {
                this.nodeId = InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
                this.nodeId = "node-1";
            }
        }

        try {
            InetAddress localHost = InetAddress.getLocalHost();
            this.hostname = localHost.getHostName();
            this.ipAddress = localHost.getHostAddress();
        } catch (Exception e) {
            log.debug("Unable to resolve local host network coordinates: {}", e.getMessage());
            this.hostname = "localhost";
            this.ipAddress = "127.0.0.1";
        }

        // Populate Log4j 2 ThreadContext for structured JSON logging across categories
        ThreadContext.put("nodeId", this.nodeId);
        ThreadContext.put("incarnationId", this.incarnationId);
    }

    /**
     * Registers this node instance into PostgreSQL cluster_nodes table.
     */
    @Transactional
    public void registerNode() {
        log.info("Registering cluster node: nodeId={}, incarnationId={}, host={}:{}",
                nodeId, incarnationId, hostname, serverPort);

        ClusterNodeEntity entity = new ClusterNodeEntity(nodeId, incarnationId, hostname, ipAddress, serverPort);
        entity.setStatus(ClusterNodeStatus.ACTIVE);
        entity.setStartupTime(Instant.now());
        entity.setLastHeartbeatAt(Instant.now());

        try {
            clusterNodeRepository.save(entity);
            this.initialized = true;
            log.info("Successfully registered cluster node: nodeId={}, incarnationId={}", nodeId, incarnationId);
        } catch (Exception e) {
            log.error("Failed to register cluster node on startup: {}", e.getMessage(), e);
            throw new IllegalStateException("Failed to register cluster node: " + e.getMessage(), e);
        }
    }

    /**
     * Scheduled heartbeat wrapper gated by startup readiness coordinator so no transaction opens before startup completes.
     */
    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelayString = "${openautomate.cluster.heartbeat-interval-ms:10000}", initialDelay = 10000)
    public void scheduledPublishHeartbeat() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        (self != null ? self : this).publishHeartbeat();
    }

    /**
     * Publishes a periodic heartbeat every 10 seconds.
     */
    @Transactional
    public void publishHeartbeat() {
        lifecycleLock.lock();
        try {
            if (!initialized || terminating) {
                return;
            }

            try {
                Optional<ClusterNodeEntity> optNode = clusterNodeRepository.findByNodeIdAndIncarnationId(nodeId, incarnationId);
                ClusterNodeEntity entity;
                if (optNode.isPresent()) {
                    entity = optNode.get();
                    if (entity.getStatus() == ClusterNodeStatus.TERMINATED) {
                        log.debug("Skipping heartbeat for already terminated incarnation: nodeId={}, incarnationId={}",
                                nodeId, incarnationId);
                        return;
                    }
                } else {
                    log.warn("Cluster node entry was absent during heartbeat. Re-registering: nodeId={}, incarnationId={}",
                            nodeId, incarnationId);
                    entity = new ClusterNodeEntity(nodeId, incarnationId, hostname, ipAddress, serverPort);
                    entity.setStartupTime(Instant.now());
                }

                entity.setLastHeartbeatAt(Instant.now());
                if (entity.getStatus() != ClusterNodeStatus.ACTIVE) {
                    entity.setStatus(ClusterNodeStatus.ACTIVE);
                }
                clusterNodeRepository.save(entity);
                log.trace("Heartbeat published: nodeId={}, incarnationId={}", nodeId, incarnationId);
            } catch (Exception e) {
                log.warn("Failed to publish cluster node heartbeat: {}", e.getMessage());
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Graceful termination hook to mark the node as TERMINATED and record drained_at timestamp.
     */
    @PreDestroy
    @Transactional
    public void deregister() {
        terminating = true;
        lifecycleLock.lock();
        try {
            if (!initialized) {
                return;
            }

            log.info("Deregistering cluster node: nodeId={}, incarnationId={}", nodeId, incarnationId);
            try {
                Optional<ClusterNodeEntity> optNode = clusterNodeRepository.findByNodeIdAndIncarnationId(nodeId, incarnationId);
                if (optNode.isPresent()) {
                    ClusterNodeEntity entity = optNode.get();
                    entity.setStatus(ClusterNodeStatus.TERMINATED);
                    entity.setDrainedAt(Instant.now());
                    clusterNodeRepository.save(entity);
                    log.info("Successfully marked cluster node TERMINATED: nodeId={}, incarnationId={}", nodeId, incarnationId);
                }
            } catch (Exception e) {
                log.warn("Error during cluster node deregistration: {}", e.getMessage());
            } finally {
                this.initialized = false;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    /**
     * Scheduled retention purge wrapper gated by startup readiness coordinator.
     */
    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", cron = "${openautomate.cluster.retention-purge-cron:0 0 2 * * ?}")
    public int scheduledPurgeExpiredNodes() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        return (self != null ? self : this).purgeExpiredNodes();
    }

    /**
     * Purges cluster node records whose last heartbeat exceeds the retention cutoff (default: 7 days).
     */
    @Transactional
    public int purgeExpiredNodes() {
        long retentionDays = properties.getCluster() != null ? properties.getCluster().getRetentionDays() : 7L;
        return purgeExpiredNodes(Duration.ofDays(retentionDays));
    }

    /**
     * Purges cluster node records whose last heartbeat exceeds the specified retention duration.
     */
    @Transactional
    public int purgeExpiredNodes(Duration retention) {
        Instant cutoff = Instant.now().minus(retention.toMillis(), ChronoUnit.MILLIS);
        int deleted = clusterNodeRepository.deleteByLastHeartbeatAtBefore(cutoff);
        if (deleted > 0) {
            log.info("Purged {} expired cluster node records older than {}", deleted, cutoff);
        }
        return deleted;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public String getIncarnationId() {
        return incarnationId;
    }

    public String getHostname() {
        return hostname;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public int getServerPort() {
        return serverPort;
    }

    public boolean isInitialized() {
        return initialized;
    }

    public List<ClusterNodeEntity> getAllNodes() {
        return clusterNodeRepository.findAll();
    }

    public Optional<ClusterNodeEntity> findNode(String nodeId, String incarnationId) {
        return clusterNodeRepository.findByNodeIdAndIncarnationId(nodeId, incarnationId);
    }
}

