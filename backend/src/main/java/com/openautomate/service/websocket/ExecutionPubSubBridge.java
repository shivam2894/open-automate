package com.openautomate.service.websocket;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * Cross-Node Redis Pub/Sub to STOMP WebSocket Bridge (Phase 05 Domain 3).
 * Receives progress events published to Redis State channel 'openautomate:pubsub:execution:*'
 * and broadcasts them to local STOMP subscribers on '/topic/executions/{executionId}'.
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class ExecutionPubSubBridge implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(ExecutionPubSubBridge.class);
    public static final String PUBSUB_PREFIX = "openautomate:pubsub:execution:";
    public static final String STOMP_DESTINATION_PREFIX = "/topic/executions/";

    private final StringRedisTemplate redisStateTemplate;
    private final RedisMessageListenerContainer redisContainer;
    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    protected ExecutionPubSubBridge() {
        this(null, null, null, null);
    }

    @Autowired
    public ExecutionPubSubBridge(
            @Qualifier("stringRedisStateTemplate") StringRedisTemplate redisStateTemplate,
            @Qualifier("redisMessageListenerContainer") @Autowired(required = false) RedisMessageListenerContainer redisContainer,
            @Autowired(required = false) @Lazy SimpMessagingTemplate messagingTemplate,
            ObjectMapper objectMapper) {
        this.redisStateTemplate = redisStateTemplate;
        this.redisContainer = redisContainer;
        this.messagingTemplate = messagingTemplate;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        if (redisContainer != null) {
            try {
                redisContainer.addMessageListener(this, new PatternTopic(PUBSUB_PREFIX + "*"));
                log.info("ExecutionPubSubBridge registered on Redis pattern: {}*", PUBSUB_PREFIX);
            } catch (Exception ex) {
                log.warn("Failed to register Redis Pub/Sub listener: {}", ex.getMessage());
            }
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
            String body = new String(message.getBody(), StandardCharsets.UTF_8);

            if (channel.startsWith(PUBSUB_PREFIX)) {
                String executionId = channel.substring(PUBSUB_PREFIX.length());
                String destination = STOMP_DESTINATION_PREFIX + executionId;
                if (messagingTemplate != null) {
                    messagingTemplate.convertAndSend(destination, body);
                    log.debug("Bridged Redis Pub/Sub message from '{}' to STOMP '{}'", channel, destination);
                }
            }
        } catch (Exception ex) {
            log.warn("Error forwarding Redis Pub/Sub message to STOMP: {}", ex.getMessage());
        }
    }

    /**
     * Confirms that Redis Pub/Sub subscription for the execution is actively ready.
     * Evaluates container state and connection responsiveness.
     */
    public CompletableFuture<Boolean> ensureSubscriptionReady(String executionId) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        CompletableFuture.runAsync(() -> {
            try {
                if (redisContainer == null) {
                    log.warn("ensureSubscriptionReady: redisContainer is null");
                    future.complete(false);
                    return;
                }
                if (!redisContainer.isRunning()) {
                    log.warn("ensureSubscriptionReady: redisContainer is not running (active={})", redisContainer.isActive());
                    future.complete(false);
                    return;
                }
                if (!redisContainer.isActive()) {
                    log.warn("ensureSubscriptionReady: redisContainer is not active (running={})", redisContainer.isRunning());
                    future.complete(false);
                    return;
                }
                if (redisStateTemplate == null) {
                    log.warn("ensureSubscriptionReady: redisStateTemplate is null");
                    future.complete(false);
                    return;
                }
                String ping = redisStateTemplate.getConnectionFactory().getConnection().ping();
                if ("PONG".equalsIgnoreCase(ping)) {
                    future.complete(true);
                } else {
                    log.warn("ensureSubscriptionReady: ping returned '{}'", ping);
                    future.complete(false);
                }
            } catch (Exception ex) {
                log.warn("Subscription readiness check failed for execution '{}': {}", executionId, ex.getMessage(), ex);
                future.completeExceptionally(ex);
            }
        });
        return future;
    }

    /**
     * Publishes an execution event to the Redis State cluster Pub/Sub channel.
     */
    public void publishEvent(String executionId, Object event) {
        if (executionId == null || executionId.isBlank() || event == null) return;
        try {
            String payload = event instanceof String str ? str : objectMapper.writeValueAsString(event);
            redisStateTemplate.convertAndSend(PUBSUB_PREFIX + executionId, payload);
        } catch (Exception ex) {
            log.warn("Failed to publish execution event for '{}' to Redis Pub/Sub: {}", executionId, ex.getMessage());
            // Degradation fallback: broadcast locally if Redis Pub/Sub fails
            if (messagingTemplate != null) {
                try {
                    String payload = event instanceof String str ? str : objectMapper.writeValueAsString(event);
                    messagingTemplate.convertAndSend(STOMP_DESTINATION_PREFIX + executionId, payload);
                } catch (Exception ignored) {
                }
            }
        }
    }
}
