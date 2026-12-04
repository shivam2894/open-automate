package com.openautomate.service.websocket;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.dto.execution.ExecutionProgressSnapshotDto;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.service.execution.ExecutionSnapshotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Active-Subscriber Sweeper Discovery & Terminal Heartbeat Reconciliation Protocol (Phase 05 Domain 3).
 * Broadcasts heartbeat frames every 3.0 seconds to locally connected STOMP subscribers on '/topic/executions/{id}',
 * eliminating silent final-event loss through subscriber-driven discovery, a 60-second terminal grace period,
 * and authoritative PostgreSQL terminal recovery when a Control Plane publisher crashes.
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class ActiveExecutionHeartbeatSweeper {

    private static final Logger log = LoggerFactory.getLogger(ActiveExecutionHeartbeatSweeper.class);
    private static final String STOMP_PREFIX = "/topic/executions/";
    private static final long TERMINAL_GRACE_PERIOD_MS = 60_000L; // 60 seconds

    private final Map<String, AtomicInteger> activeSubscriptions = new ConcurrentHashMap<>();
    private final Map<String, String> sessionSubscriptionMap = new ConcurrentHashMap<>(); // "sessionId:subId" -> executionId

    private final ExecutionSnapshotService snapshotService;
    private final ExecutionJpaRepository executionJpaRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public ActiveExecutionHeartbeatSweeper(
            @Autowired(required = false) ExecutionSnapshotService snapshotService,
            @Autowired(required = false) ExecutionJpaRepository executionJpaRepository,
            @org.springframework.context.annotation.Lazy @Autowired(required = false) SimpMessagingTemplate messagingTemplate,
            ObjectMapper objectMapper) {
        this.snapshotService = snapshotService;
        this.executionJpaRepository = executionJpaRepository;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
    }

    public void registerSubscription(String executionId) {
        if (executionId == null || executionId.isBlank()) return;
        activeSubscriptions.computeIfAbsent(executionId, k -> new AtomicInteger(0)).incrementAndGet();
        log.debug("STOMP subscription registered for execution '{}', count={}", executionId, activeSubscriptions.get(executionId).get());
    }

    public void unregisterSubscription(String executionId) {
        if (executionId == null || executionId.isBlank()) return;
        activeSubscriptions.computeIfPresent(executionId, (k, count) -> {
            int current = count.decrementAndGet();
            if (current <= 0) {
                count.set(0);
                log.debug("STOMP subscriber count for execution '{}' reached 0, pruned from sweeper", executionId);
                return null;
            }
            return count;
        });
    }

    public int getActiveSubscriptionCount(String executionId) {
        AtomicInteger count = activeSubscriptions.get(executionId);
        return count != null ? Math.max(0, count.get()) : 0;
    }

    public Set<String> getTrackedExecutionIds() {
        return activeSubscriptions.keySet();
    }

    @EventListener
    public void handleSubscribeEvent(SessionSubscribeEvent event) {
        StompHeaderAccessor headers = StompHeaderAccessor.wrap(event.getMessage());
        String destination = headers.getDestination();
        String sessionId = headers.getSessionId();
        String subId = headers.getSubscriptionId();

        if (destination != null && destination.startsWith(STOMP_PREFIX)) {
            String executionId = destination.substring(STOMP_PREFIX.length());
            registerSubscription(executionId);
            if (sessionId != null && subId != null) {
                sessionSubscriptionMap.put(sessionId + ":" + subId, executionId);
            }
        }
    }

    @EventListener
    public void handleUnsubscribeEvent(SessionUnsubscribeEvent event) {
        StompHeaderAccessor headers = StompHeaderAccessor.wrap(event.getMessage());
        String sessionId = headers.getSessionId();
        String subId = headers.getSubscriptionId();
        if (sessionId != null && subId != null) {
            String executionId = sessionSubscriptionMap.remove(sessionId + ":" + subId);
            if (executionId != null) {
                unregisterSubscription(executionId);
            }
        }
    }

    @EventListener
    public void handleDisconnectEvent(SessionDisconnectEvent event) {
        StompHeaderAccessor headers = StompHeaderAccessor.wrap(event.getMessage());
        String sessionId = headers.getSessionId();
        if (sessionId != null) {
            sessionSubscriptionMap.entrySet().removeIf(entry -> {
                if (entry.getKey().startsWith(sessionId + ":")) {
                    unregisterSubscription(entry.getValue());
                    return true;
                }
                return false;
            });
        }
    }

    /**
     * Executes the subscriber-driven discovery sweep every 3.0 seconds.
     * Inspects every execution with active subscribers, independent of database status.
     */
    @Scheduled(fixedRate = 3000, initialDelay = 5000)
    public void scheduledSweepActiveSubscriptions() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        sweepActiveSubscriptions();
    }

    public void sweepActiveSubscriptions() {
        if (snapshotService == null || messagingTemplate == null) {
            return;
        }

        long now = System.currentTimeMillis();

        for (Map.Entry<String, AtomicInteger> entry : activeSubscriptions.entrySet()) {
            String executionId = entry.getKey();
            int subscriberCount = entry.getValue().get();

            if (subscriberCount <= 0) {
                activeSubscriptions.remove(executionId);
                continue;
            }

            try {
                Optional<ExecutionProgressSnapshotDto> snapshotOpt = snapshotService != null
                        ? snapshotService.getSnapshot(executionId)
                        : Optional.empty();

                boolean isTerminal = snapshotOpt.isPresent() && isTerminalStatus(snapshotOpt.get().getStatus());

                // Fallback to PostgreSQL if snapshot is missing or non-terminal but execution terminated in database
                if (!isTerminal && executionJpaRepository != null) {
                    try {
                        Optional<ExecutionEntity> dbExecOpt = executionJpaRepository.findById(executionId);
                        if (dbExecOpt.isPresent()) {
                            ExecutionEntity dbExec = dbExecOpt.get();
                            String dbStatus = dbExec.getStatus() != null ? dbExec.getStatus().name() : null;
                            if (isTerminalStatus(dbStatus)) {
                                long latestSeq = dbExec.getTotalSteps();
                                long updatedAt = dbExec.getEndTime() != null ? dbExec.getEndTime().toEpochMilli() : now;
                                long terminalElapsed = now - updatedAt;
                                if (terminalElapsed > TERMINAL_GRACE_PERIOD_MS) {
                                    log.info("Execution '{}' from DB reached 60s terminal grace period ceiling (elapsed: {}ms), pruning from sweeper",
                                            executionId, terminalElapsed);
                                    activeSubscriptions.remove(executionId);
                                    continue;
                                }

                                Map<String, Object> heartbeat = Map.of(
                                        "type", "HEARTBEAT",
                                        "executionId", executionId,
                                        "latest_seq", latestSeq,
                                        "status", dbStatus,
                                        "updated_at", updatedAt
                                );
                                String payload = objectMapper.writeValueAsString(heartbeat);
                                messagingTemplate.convertAndSend(STOMP_PREFIX + executionId, payload);

                                // Sync terminal state into Redis snapshot so subsequent sweeps use Redis fast-path
                                int nextWatermark = Math.max(
                                        (int) Math.min(Integer.MAX_VALUE, latestSeq),
                                        snapshotOpt.map(ExecutionProgressSnapshotDto::getSequenceWatermark)
                                                .map(v -> (int) Math.min(Integer.MAX_VALUE, v))
                                                .orElse(0)
                                );
                                snapshotService.updateSnapshot(new ExecutionProgressSnapshotDto(
                                        executionId,
                                        dbExec.getProject() != null ? dbExec.getProject().getId() : "",
                                        dbStatus,
                                        (int) Math.min(Integer.MAX_VALUE, latestSeq),
                                        dbExec.getTotalSteps(),
                                        "",
                                        dbStatus,
                                        dbExec.getDurationMs(),
                                        dbExec.getStartTime() != null ? dbExec.getStartTime().toEpochMilli() : updatedAt,
                                        updatedAt,
                                        nextWatermark
                                ));
                                log.debug("Sweeper synchronized terminal status '{}' from PostgreSQL to Redis snapshot for execution '{}'",
                                        dbStatus, executionId);
                                continue;
                            }
                        }
                    } catch (Exception dbEx) {
                        log.debug("PostgreSQL sweeper fallback lookup failed for '{}': {}", executionId, dbEx.getMessage());
                    }
                }

                if (snapshotOpt.isEmpty()) {
                    continue;
                }

                ExecutionProgressSnapshotDto snapshot = snapshotOpt.get();
                isTerminal = isTerminalStatus(snapshot.getStatus());

                // Enforce 60-second terminal grace period ceiling
                if (isTerminal) {
                    long terminalElapsed = now - snapshot.getUpdatedAt();
                    if (terminalElapsed > TERMINAL_GRACE_PERIOD_MS) {
                        log.info("Execution '{}' reached 60s terminal grace period ceiling (elapsed: {}ms), pruning from sweeper",
                                executionId, terminalElapsed);
                        activeSubscriptions.remove(executionId);
                        continue;
                    }
                }

                // Broadcast heartbeat frame
                Map<String, Object> heartbeat = Map.of(
                        "type", "HEARTBEAT",
                        "executionId", executionId,
                        "latest_seq", snapshot.getSequenceWatermark(),
                        "status", snapshot.getStatus(),
                        "updated_at", snapshot.getUpdatedAt()
                );

                String payload = objectMapper.writeValueAsString(heartbeat);
                messagingTemplate.convertAndSend(STOMP_PREFIX + executionId, payload);
                log.trace("Dispatched heartbeat for execution '{}' to {} subscribers", executionId, subscriberCount);

            } catch (Exception ex) {
                log.warn("Failed to dispatch heartbeat for execution '{}': {}", executionId, ex.getMessage());
            }
        }
    }

    private boolean isTerminalStatus(String status) {
        if (status == null) return false;
        return status.equalsIgnoreCase("PASSED")
                || status.equalsIgnoreCase("FAILED")
                || status.equalsIgnoreCase("ERROR")
                || status.equalsIgnoreCase("CANCELLED");
    }
}

