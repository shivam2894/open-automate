package com.openautomate.service.messaging;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.dto.messaging.CloudEventsEnvelope;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import com.openautomate.service.persistence.RelayAckResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Non-transactional Outbox Relay Service.
 * Implements the Outbox Publisher Relay Protocol and Shared Durable Archival Contract
 * conforming strictly to Phase 04 Revision 04D (§4.1, DEP-02-P04-02, DEP-03-P04-01).
 * <p>
 * Orchestrates batch claiming, Publisher Confirms (mandatory = true), unroutable return handling,
 * retry exhaustion (5 retries) with DLQ stream encryption, and fenced multi-CTE ACK transitions.
 */
@Service
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);
    private static final int DEFAULT_BATCH_SIZE = 50;
    private static final int DEFAULT_LEASE_SECONDS = 60;
    private static final long DEFAULT_CONFIRM_TIMEOUT_MS = 5000;

    private final OutboxInboxPersistenceService persistenceService;
    private final DlqEvidenceService dlqEvidenceService;
    private final RabbitTemplate rabbitTemplate;
    private final String relayNodeId;

    @Value("${openautomate.messaging.relay-enabled:true}")
    private boolean relayEnabled;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public OutboxRelayService(OutboxInboxPersistenceService persistenceService,
                              DlqEvidenceService dlqEvidenceService,
                              RabbitTemplate rabbitTemplate,
                              @Value("${openautomate.messaging.relay-node-id:control-plane-node-1}") String relayNodeId) {
        this.persistenceService = persistenceService;
        this.dlqEvidenceService = dlqEvidenceService;
        this.rabbitTemplate = rabbitTemplate;
        this.relayNodeId = relayNodeId;

        // Ensure mandatory routing is enabled on RabbitTemplate
        this.rabbitTemplate.setMandatory(true);
    }

    /**
     * Periodic scheduled runner for outbox relay.
     * Controlled by configuration property openautomate.messaging.relay-enabled.
     */
    @Scheduled(fixedDelayString = "${openautomate.messaging.relay-interval-ms:5000}")
    public void scheduledRelay() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        if (!relayEnabled) {
            return;
        }
        relayBatch(DEFAULT_BATCH_SIZE, DEFAULT_LEASE_SECONDS);
    }

    /**
     * Executes one relay pass claiming and dispatching up to batchSize records.
     * Non-transactional orchestrator: database transactions are isolated to individual short steps.
     *
     * @param batchSize    maximum number of events to claim
     * @param leaseSeconds duration of the in-flight lease
     * @return number of events successfully published to RabbitMQ
     */
    public int relayBatch(int batchSize, int leaseSeconds) {
        List<TransactionalOutboxEntity> batch = persistenceService.claimBatchForRelay(relayNodeId, batchSize, leaseSeconds);
        if (batch.isEmpty()) {
            return 0;
        }

        log.debug("Outbox relay claimed {} events for dispatch on node {}", batch.size(), relayNodeId);
        int publishedCount = 0;

        for (TransactionalOutboxEntity entity : batch) {
            boolean success = publishSingleEvent(entity);
            if (success) {
                publishedCount++;
            }
        }

        return publishedCount;
    }

    /**
     * Publishes a single outbox event with Publisher Confirms and mandatory routing.
     */
    public boolean publishSingleEvent(TransactionalOutboxEntity entity) {
        UUID eventId = entity.getId();
        UUID claimToken = entity.getClaimToken();
        String correlationId = CloudEventsEnvelope.sanitizeCorrelationId(eventId.toString());

        Message message = MessageBuilder.withBody(entity.getPayload().getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setContentEncoding("UTF-8")
                .setMessageId(eventId.toString())
                .setTimestamp(entity.getEventTimestamp() != null ? Date.from(entity.getEventTimestamp()) : new Date())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setHeader("correlationid", correlationId)
                .build();

        CorrelationData correlationData = new CorrelationData(eventId.toString());

        try {
            // Stage 1: AMQP Transmission with mandatory = true outside any database transaction
            rabbitTemplate.send(entity.getExchangeName(), entity.getRoutingKey(), message, correlationData);

            // Stage 2: Wait for Broker Confirm ACK / NACK / Return
            CorrelationData.Confirm confirm = correlationData.getFuture().get(DEFAULT_CONFIRM_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            ReturnedMessage returned = correlationData.getReturned();

            // Check for unroutable return (basic.return fired before ACK)
            if (returned != null) {
                String returnReason = "UNROUTABLE_NO_MATCHING_QUEUE: replyCode=" + returned.getReplyCode() +
                        ", replyText=" + returned.getReplyText() +
                        ", exchange=" + returned.getExchange() +
                        ", routingKey=" + returned.getRoutingKey();
                log.warn("Outbox event {} was returned unroutable by broker: {}", eventId, returnReason);
                handleFailure(entity, returnReason);
                return false;
            }

            if (confirm != null && confirm.isAck()) {
                // Confirmed broker receipt: execute fenced database transition to PUBLISHED
                RelayAckResult ackResult = persistenceService.executeFencedAckTransition(
                        eventId, claimToken, relayNodeId, entity.getReplayedFromDlqRecordId()
                );

                if (ackResult == RelayAckResult.SUCCESS) {
                    log.debug("Successfully relayed outbox event {} to exchange {}", eventId, entity.getExchangeName());
                    return true;
                } else {
                    log.warn("Outbox event {} ACK transition was fenced out (lease expired or superseded)", eventId);
                    return false;
                }
            } else {
                String nackReason = confirm != null ? confirm.getReason() : "Broker NACK without specific reason";
                log.warn("Broker NACK for outbox event {}: {}", eventId, nackReason);
                handleFailure(entity, "BROKER_NACK: " + nackReason);
                return false;
            }

        } catch (TimeoutException te) {
            log.warn("Publisher confirm timeout for outbox event {}: {}", eventId, te.getMessage());
            handleFailure(entity, "PUBLISHER_CONFIRM_TIMEOUT: " + te.getMessage());
            return false;
        } catch (Exception ex) {
            log.error("Unexpected error publishing outbox event {}: {}", eventId, ex.getMessage(), ex);
            handleFailure(entity, "PUBLICATION_EXCEPTION: " + ex.getMessage());
            return false;
        }
    }

    /**
     * Handles publication failure: applies exponential backoff for retries &lt; 5,
     * or executes the Shared Durable Archival Contract upon reaching 5 retries.
     */
    private void handleFailure(TransactionalOutboxEntity entity, String failureReason) {
        UUID eventId = entity.getId();
        UUID claimToken = entity.getClaimToken();
        int nextRetryCount = entity.getRetryCount() + 1;

        if (nextRetryCount >= 5) {
            // Stage 3: Terminal Retry Exhaustion -> Shared Durable Archival Contract
            log.warn("Outbox event {} exhausted 5 retries; executing terminal DLQ archival", eventId);
            try {
                // Phase 2: Non-blocking AES-256-GCM stream encryption to artifacts storage
                DlqEvidenceService.EncryptedPayloadResult encResult = dlqEvidenceService.encryptAndStorePayload(
                        eventId.toString(), claimToken, entity.getPayload()
                );

                // Phase 3: Conditional Fenced Archival Transition
                persistenceService.executeFencedArchivalTransition(
                        eventId, claimToken, relayNodeId, failureReason,
                        encResult.storagePath(), encResult.payloadSha256(),
                        entity.getReplayedFromDlqRecordId(), "OutboxRelay"
                );
            } catch (Exception ex) {
                log.error("Failed executing terminal DLQ archival for outbox event {}: {}", eventId, ex.getMessage(), ex);
            }
        } else {
            // Standard backoff retry
            persistenceService.executeFencedFailureTransition(eventId, claimToken, relayNodeId, failureReason);
        }
    }

    public String getRelayNodeId() {
        return relayNodeId;
    }
}
