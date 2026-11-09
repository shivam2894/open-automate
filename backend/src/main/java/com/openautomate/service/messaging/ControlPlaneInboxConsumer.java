package com.openautomate.service.messaging;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.messaging.CloudEventsEnvelope;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;

/**
 * Control Plane Inbox Consumer Service.
 * Implements the Control Plane Consumer Protocol conforming strictly to Phase 04 Revision 04D (§4.2, DEP-03-P04-02).
 * <p>
 * Enforces:
 * 1. Manual ACKs (AcknowledgeMode.MANUAL).
 * 2. Canonical CloudEvents time parsing and 7-day retention horizon rejection via DLX.
 * 3. Atomic inbox deduplication via PostgreSQL inbox_consumed_events (ON CONFLICT DO NOTHING).
 * 4. Safe acknowledgement of duplicate deliveries without duplicate business mutations.
 * 5. Fatal malformed payload rejection to Dead-Letter Queue.
 */
@Service
public class ControlPlaneInboxConsumer {

    private static final Logger log = LoggerFactory.getLogger(ControlPlaneInboxConsumer.class);

    private final OutboxInboxPersistenceService persistenceService;
    private final ObjectMapper objectMapper;
    private final String consumerNodeId;
    private final Map<String, Consumer<JsonNode>> eventHandlers = new ConcurrentHashMap<>();

    public ControlPlaneInboxConsumer(OutboxInboxPersistenceService persistenceService,
                                     ObjectMapper objectMapper,
                                     @Value("${openautomate.messaging.consumer-node-id:${openautomate.logging.node-id:control-plane-node-1}}") String consumerNodeId) {
        this.persistenceService = persistenceService;
        this.objectMapper = objectMapper;
        this.consumerNodeId = consumerNodeId;
    }

    /**
     * Registers a custom handler for a specific CloudEvents event type.
     */
    public void registerHandler(String eventType, Consumer<JsonNode> handler) {
        eventHandlers.put(eventType, handler);
    }

    @RabbitListener(queues = QUEUE_WORKER_REGISTRATION, ackMode = "MANUAL")
    public void consumeWorkerRegistration(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "worker-registration-consumer");
    }

    @RabbitListener(queues = QUEUE_WORKER_LIFECYCLE, ackMode = "MANUAL")
    public void consumeWorkerLifecycle(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "worker-lifecycle-consumer");
    }

    @RabbitListener(queues = QUEUE_EXECUTION_TELEMETRY, ackMode = "MANUAL")
    public void consumeExecutionTelemetry(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "execution-telemetry-consumer");
    }

    @RabbitListener(queues = QUEUE_EXECUTION_TERMINAL, ackMode = "MANUAL")
    public void consumeExecutionTerminal(Message message, Channel channel) throws IOException {
        processMessage(message, channel, "execution-terminal-consumer");
    }

    /**
     * Core message ingestion pipeline enforcing retention, deduplication, and manual ACK.
     */
    public void processMessage(Message message, Channel channel, String consumerName) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        byte[] body = message.getBody();

        JsonNode rootNode;
        try {
            rootNode = objectMapper.readTree(body);
        } catch (Exception ex) {
            log.error("Fatal deserialization error on consumer {}; rejecting to DLX without requeue: {}",
                    consumerName, ex.getMessage());
            channel.basicReject(deliveryTag, false);
            return;
        }

        // Validate basic CloudEvents structure
        JsonNode idNode = rootNode.get("id");
        JsonNode typeNode = rootNode.get("type");
        JsonNode timeNode = rootNode.get("time");

        if (idNode == null || idNode.asText().isBlank() || typeNode == null) {
            log.error("Malformed CloudEvents frame missing 'id' or 'type'; rejecting to DLX: {}", new String(body, StandardCharsets.UTF_8));
            channel.basicReject(deliveryTag, false);
            return;
        }

        String messageId = idNode.asText();
        String eventType = typeNode.asText();

        // Stage 1: Parse canonical CloudEvents 'time' and evaluate 7-day retention horizon against PostgreSQL clock
        Instant eventTimestamp;
        if (timeNode != null && !timeNode.asText().isBlank()) {
            try {
                eventTimestamp = Instant.parse(timeNode.asText());
            } catch (DateTimeParseException dtpe) {
                log.warn("Unparseable CloudEvents timestamp '{}'; rejecting to DLX", timeNode.asText());
                channel.basicReject(deliveryTag, false);
                return;
            }
        } else {
            eventTimestamp = persistenceService.getDatabaseClockTimestamp();
        }

        if (persistenceService.isMessageBeyondRetentionHorizon(eventTimestamp)) {
            log.warn("Message {} (type: {}) rejected: event time {} exceeds 7-day retention horizon",
                    messageId, eventType, eventTimestamp);
            // Divert to Dead-Letter Exchange as expired without business mutations
            channel.basicReject(deliveryTag, false);
            return;
        }

        // Stage 2 & 3: Atomic Inbox Claim, Business Processing, and Durable Database Commit
        String payloadHash = computePayloadHash(body);
        Consumer<JsonNode> handler = eventHandlers.get(eventType);
        JsonNode payloadData = rootNode.get("data") != null ? rootNode.get("data") : rootNode;

        OutboxInboxPersistenceService.InboxConsumptionResult result;
        try {
            result = persistenceService.processInboxEventTransactionally(
                    messageId, consumerName, eventType, payloadHash, eventTimestamp, handler, payloadData
            );
        } catch (Exception ex) {
            log.error("Error executing inbox transaction for message {} on consumer {}: {}",
                    messageId, consumerName, ex.getMessage(), ex);
            // Business mutation or DB error caused complete transaction rollback (both inbox row and mutation).
            // Requeue so the message will be retried safely.
            channel.basicNack(deliveryTag, false, true);
            return;
        }

        if (result == OutboxInboxPersistenceService.InboxConsumptionResult.EXPIRED_BEYOND_RETENTION) {
            log.warn("Message {} rejected: expired beyond 7-day retention horizon during transaction", messageId);
            channel.basicReject(deliveryTag, false);
            return;
        }

        if (result == OutboxInboxPersistenceService.InboxConsumptionResult.DUPLICATE_ALREADY_COMMITTED) {
            // Message was already consumed and durably committed; acknowledge duplicate delivery immediately
            log.debug("Duplicate delivery of message {} on consumer {}; acknowledging without re-execution", messageId, consumerName);
            channel.basicAck(deliveryTag, false);
            return;
        }

        // Stage 4: AMQP manual acknowledgement only AFTER durable database commit
        channel.basicAck(deliveryTag, false);
    }

    private String computePayloadHash(byte[] payload) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(payload);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            return "hash-unavailable";
        }
    }

    public String getConsumerNodeId() {
        return consumerNodeId;
    }
}
