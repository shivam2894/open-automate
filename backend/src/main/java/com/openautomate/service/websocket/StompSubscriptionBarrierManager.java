package com.openautomate.service.websocket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Enforces the Phase 05 Domain 3 Subscription-Readiness Barrier Protocol.
 *
 * Guarantees that for STOMP SUBSCRIBE frames with a receipt header targeting
 * '/topic/executions/{executionId}':
 * 1. The Control Plane registers the active destination in ActiveExecutionHeartbeatSweeper.
 * 2. The Control Plane ensures Redis Pub/Sub subscription readiness on 'openautomate:pubsub:execution:{id}'.
 * 3. Redis subscription readiness is confirmed.
 * 4. Only then is the STOMP RECEIPT frame dispatched to the client outbound channel.
 *
 * If Redis subscription fails or times out, an ERROR frame is returned and the receipt is aborted.
 * If the client unsubscribes or disconnects during setup, the pending barrier is safely cancelled.
 */
@Service
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class StompSubscriptionBarrierManager {

    private static final Logger log = LoggerFactory.getLogger(StompSubscriptionBarrierManager.class);
    private static final long DEFAULT_BARRIER_TIMEOUT_MS = 5000L;

    private final ActiveExecutionHeartbeatSweeper sweeper;
    private final ExecutionPubSubBridge pubSubBridge;
    private final MessageChannel clientOutboundChannel;
    private final org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler brokerMessageHandler;

    // sessionSubId ("sessionId:subId") -> PendingBarrier
    private final Map<String, PendingBarrier> pendingBarriers = new ConcurrentHashMap<>();

    public record PendingBarrier(
            String sessionId,
            String subscriptionId,
            String executionId,
            String receiptId,
            AtomicBoolean cancelled,
            CompletableFuture<Boolean> completionFuture
    ) {}

    public StompSubscriptionBarrierManager(
            ActiveExecutionHeartbeatSweeper sweeper,
            ExecutionPubSubBridge pubSubBridge,
            MessageChannel clientOutboundChannel) {
        this(sweeper, pubSubBridge, clientOutboundChannel, null);
    }

    @Autowired
    public StompSubscriptionBarrierManager(
            ActiveExecutionHeartbeatSweeper sweeper,
            @Lazy ExecutionPubSubBridge pubSubBridge,
            @Lazy @Qualifier("clientOutboundChannel") MessageChannel clientOutboundChannel,
            @Autowired(required = false) @Lazy org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler brokerMessageHandler) {
        this.sweeper = java.util.Objects.requireNonNull(sweeper, "ActiveExecutionHeartbeatSweeper is mandatory for Redis subscription barrier");
        this.pubSubBridge = java.util.Objects.requireNonNull(pubSubBridge, "ExecutionPubSubBridge is mandatory for Redis subscription barrier");
        this.clientOutboundChannel = clientOutboundChannel;
        this.brokerMessageHandler = brokerMessageHandler;
    }

    /**
     * Verifies whether Spring SimpleBroker has registered the subscription.
     */
    public boolean isBrokerSubscribed(String sessionId, String subscriptionId, String destination) {
        if (brokerMessageHandler == null || sessionId == null) return true;
        try {
            StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.MESSAGE);
            headers.setDestination(destination);
            Message<byte[]> msg = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
            var subs = brokerMessageHandler.getSubscriptionRegistry().findSubscriptions(msg);
            var subIds = subs.get(sessionId);
            return subIds != null && (subscriptionId == null || subIds.contains(subscriptionId));
        } catch (Exception ex) {
            log.warn("Failed to check broker subscription registry: {}", ex.getMessage());
            return true;
        }
    }

    /**
     * Initiates the subscription barrier for a client subscription request.
     */
    public CompletableFuture<Boolean> initiateBarrier(
            String sessionId,
            String subscriptionId,
            String executionId,
            String receiptId) {

        String barrierKey = sessionId + ":" + (subscriptionId != null ? subscriptionId : receiptId);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        CompletableFuture<Boolean> completionFuture = new CompletableFuture<>();

        PendingBarrier barrier = new PendingBarrier(
                sessionId, subscriptionId, executionId, receiptId, cancelled, completionFuture);
        pendingBarriers.put(barrierKey, barrier);

        // 1. Register destination in ActiveExecutionHeartbeatSweeper (if sweeper active)
        if (sweeper != null) {
            sweeper.registerSubscription(executionId);
        }

        // 2. Ensure Redis Pub/Sub subscription readiness (if bridge active)
        CompletableFuture<Boolean> redisReadiness = pubSubBridge != null
                ? pubSubBridge.ensureSubscriptionReady(executionId)
                : CompletableFuture.completedFuture(true);

        redisReadiness
                .orTimeout(DEFAULT_BARRIER_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .whenComplete((ready, error) -> {
                    try {
                        if (cancelled.get()) {
                            log.debug("Barrier cancelled for session '{}', sub '{}'", sessionId, subscriptionId);
                            completionFuture.complete(false);
                            return;
                        }

                        if (error != null || Boolean.FALSE.equals(ready)) {
                            String errDetail = error != null ? error.getMessage() : "Redis subscription failed";
                            log.warn("Redis subscription readiness failed for execution '{}': {}", executionId, errDetail);
                            sendErrorFrame(sessionId, receiptId, "REDIS_SUBSCRIPTION_FAILED: " + errDetail);
                            completionFuture.complete(false);
                        } else {
                            // 3. Redis subscription readiness confirmed: verify broker registry has finalized registration
                            if (brokerMessageHandler != null) {
                                String destination = "/topic/executions/" + executionId;
                                long startWait = System.currentTimeMillis();
                                while (!isBrokerSubscribed(sessionId, subscriptionId, destination) && (System.currentTimeMillis() - startWait < 500)) {
                                    try {
                                        Thread.sleep(5);
                                    } catch (InterruptedException ie) {
                                        Thread.currentThread().interrupt();
                                        break;
                                    }
                                }
                            }

                            // 4. Send STOMP RECEIPT frame
                            sendReceiptFrame(sessionId, receiptId);
                            log.debug("Dispatched STOMP receipt '{}' to session '{}' for execution '{}'",
                                    receiptId, sessionId, executionId);
                            completionFuture.complete(true);
                        }
                    } finally {
                        pendingBarriers.remove(barrierKey);
                    }
                });

        return completionFuture;
    }

    /**
     * Cancels a pending barrier when the client unsubscribes.
     */
    public void cancelBarrier(String sessionId, String subscriptionId) {
        String barrierKey = sessionId + ":" + subscriptionId;
        PendingBarrier barrier = pendingBarriers.remove(barrierKey);
        if (barrier != null) {
            barrier.cancelled().set(true);
            barrier.completionFuture().complete(false);
            log.debug("Cancelled pending barrier for key '{}'", barrierKey);
        }
    }

    /**
     * Cancels all pending barriers when a client disconnects abruptly.
     */
    public void cancelSessionBarriers(String sessionId) {
        if (sessionId == null) return;
        pendingBarriers.entrySet().removeIf(entry -> {
            if (entry.getKey().startsWith(sessionId + ":")) {
                entry.getValue().cancelled().set(true);
                entry.getValue().completionFuture().complete(false);
                return true;
            }
            return false;
        });
    }

    public boolean hasPendingBarrier(String sessionId, String subscriptionId) {
        return pendingBarriers.containsKey(sessionId + ":" + subscriptionId);
    }

    public int getPendingBarrierCount() {
        return pendingBarriers.size();
    }

    private void sendReceiptFrame(String sessionId, String receiptId) {
        if (clientOutboundChannel == null || receiptId == null || sessionId == null) {
            return;
        }
        try {
            StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.RECEIPT);
            headers.setReceiptId(receiptId);
            headers.setSessionId(sessionId);
            headers.setLeaveMutable(true);
            Message<byte[]> message = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
            clientOutboundChannel.send(message);
        } catch (Exception ex) {
            log.warn("Failed to send STOMP receipt frame to session '{}': {}", sessionId, ex.getMessage());
        }
    }

    public void sendErrorFrame(String sessionId, String receiptId, String errorMessage) {
        if (clientOutboundChannel == null || sessionId == null) {
            return;
        }
        try {
            StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.ERROR);
            headers.setMessage(errorMessage);
            if (receiptId != null) {
                headers.setReceiptId(receiptId);
            }
            headers.setSessionId(sessionId);
            headers.setLeaveMutable(true);
            byte[] payload = (errorMessage != null ? errorMessage : "Subscription failed")
                    .getBytes(StandardCharsets.UTF_8);
            Message<byte[]> message = MessageBuilder.createMessage(payload, headers.getMessageHeaders());
            clientOutboundChannel.send(message);
        } catch (Exception ex) {
            log.warn("Failed to send STOMP error frame to session '{}': {}", sessionId, ex.getMessage());
        }
    }
}

