package com.openautomate.messaging;

import com.openautomate.dto.messaging.CloudEventsEnvelope;
import com.openautomate.repository.InboxConsumedEventJpaRepository;
import com.openautomate.service.messaging.ControlPlaneInboxConsumer;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Consumer Inbox Integration Test for DEP-03-P04-02.
 * Verifies CloudEvents time processing, PostgreSQL authoritative 7-day retention horizon rejection via basicReject,
 * atomic inbox deduplication via PostgreSQL, crash-boundary atomicity, and concurrent delivery protection.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase04InboxConsumerIntegrationTest {

    @Autowired
    private ControlPlaneInboxConsumer inboxConsumer;

    @Autowired
    private OutboxInboxPersistenceService persistenceService;

    @Autowired
    private InboxConsumedEventJpaRepository inboxRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM inbox_consumed_events;");
    }

    private tools.jackson.databind.ObjectMapper jackson3Mapper = new tools.jackson.databind.ObjectMapper();

    @Test
    @DisplayName("Verify fresh CloudEvents message is processed, recorded in inbox, and acknowledged")
    void testFreshCloudEventsMessageProcessedAndAcked() throws Exception {
        String msgId = "msg-inbox-" + UUID.randomUUID();
        String eventType = "com.openautomate.worker.heartbeat";
        Instant now = Instant.now();

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, now, "corr123", "{\"status\":\"READY\"}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(101L);

        Channel channel = mock(Channel.class);
        AtomicInteger handlerInvocations = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> handlerInvocations.incrementAndGet());

        inboxConsumer.processMessage(message, channel, "test-consumer");

        // Verify business logic executed exactly once
        assertThat(handlerInvocations.get()).isEqualTo(1);

        // Verify channel.basicAck was invoked with deliveryTag 101L
        verify(channel, times(1)).basicAck(eq(101L), eq(false));
        verify(channel, never()).basicReject(anyLong(), anyBoolean());

        // Verify recorded in inbox_consumed_events
        boolean present = inboxRepository.findAll().stream()
                .anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(present).isTrue();
    }

    @Test
    @DisplayName("Verify duplicate delivery of consumed event acknowledges without re-executing business logic")
    void testDuplicateDeliveryAcksWithoutReExecution() throws Exception {
        String msgId = "msg-dup-" + UUID.randomUUID();
        String eventType = "com.openautomate.execution.progress";
        Instant now = Instant.now();

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, now, "corr123", "{\"step\":1}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(201L);

        Channel channel = mock(Channel.class);
        AtomicInteger handlerInvocations = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> handlerInvocations.incrementAndGet());

        // First delivery: fresh
        inboxConsumer.processMessage(message, channel, "test-consumer");
        assertThat(handlerInvocations.get()).isEqualTo(1);
        verify(channel, times(1)).basicAck(eq(201L), eq(false));

        // Second delivery (duplicate delivery, redelivered by broker)
        message.getMessageProperties().setDeliveryTag(202L);
        inboxConsumer.processMessage(message, channel, "test-consumer");

        // Handler must NOT have executed a second time
        assertThat(handlerInvocations.get()).isEqualTo(1);
        // Duplicate delivery must be acknowledged immediately to prevent queue buildup
        verify(channel, times(1)).basicAck(eq(202L), eq(false));
    }

    @Test
    @DisplayName("Verify CloudEvents older than 7-day retention horizon are rejected to DLX without business mutations")
    void testSevenDayExpiredMessageRejectedToDlx() throws Exception {
        String msgId = "msg-expired-" + UUID.randomUUID();
        String eventType = "com.openautomate.execution.telemetry";
        Instant nineDaysAgo = Instant.now().minus(9, ChronoUnit.DAYS);

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, nineDaysAgo, "corr123", "{\"step\":99}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(301L);

        Channel channel = mock(Channel.class);
        AtomicInteger handlerInvocations = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> handlerInvocations.incrementAndGet());

        inboxConsumer.processMessage(message, channel, "test-consumer");

        // Business logic must NOT execute for expired messages
        assertThat(handlerInvocations.get()).isEqualTo(0);

        // Must reject to Dead-Letter Exchange without requeue (requeue = false)
        verify(channel, times(1)).basicReject(eq(301L), eq(false));
        verify(channel, never()).basicAck(anyLong(), anyBoolean());

        // Must NOT be stored in inbox_consumed_events
        boolean present = inboxRepository.findAll().stream()
                .anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(present).isFalse();
    }

    @Test
    @DisplayName("Verify malformed JSON payload is rejected to DLX without throwing fatal uncaught exception")
    void testMalformedJsonPayloadRejectedToDlx() throws Exception {
        Message message = MessageBuilder.withBody("{not_valid_json: true".getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .build();
        message.getMessageProperties().setDeliveryTag(401L);

        Channel channel = mock(Channel.class);
        inboxConsumer.processMessage(message, channel, "test-consumer");

        // Must reject malformed frame to DLX
        verify(channel, times(1)).basicReject(eq(401L), eq(false));
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    @DisplayName("Verify concurrent consumers deduplicate accurately on same message ID")
    void testConcurrentConsumerDeduplication() throws Exception {
        String msgId = "msg-concurrent-" + UUID.randomUUID();
        String eventType = "com.openautomate.execution.terminal";
        Instant now = Instant.now();

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, now, "corr123", "{\"final_status\":\"PASSED\"}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        AtomicInteger executionCounter = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> executionCounter.incrementAndGet());

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        for (int i = 0; i < threadCount; i++) {
            final long tag = 500L + i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    Message msg = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                            .setContentType("application/json")
                            .setMessageId(msgId)
                            .build();
                    msg.getMessageProperties().setDeliveryTag(tag);
                    Channel ch = mock(Channel.class);
                    inboxConsumer.processMessage(msg, ch, "concurrent-consumer");
                } catch (Exception e) {
                    // ignore
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        doneLatch.await();
        executor.shutdown();

        // Exactly one concurrent consumer executes business logic
        assertThat(executionCounter.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Verify CloudEvents message just inside 7-day boundary is accepted and processed")
    void testEventJustInsideSevenDayBoundary() throws Exception {
        String msgId = "msg-inside-" + UUID.randomUUID();
        String eventType = "com.openautomate.worker.telemetry";
        Instant dbNow = persistenceService.getDatabaseClockTimestamp();
        Instant insideBoundary = dbNow.minus(6, ChronoUnit.DAYS).minus(23, ChronoUnit.HOURS).minus(50, ChronoUnit.MINUTES);

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, insideBoundary, "corr123", "{\"step\":10}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(601L);

        Channel channel = mock(Channel.class);
        AtomicInteger handlerInvocations = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> handlerInvocations.incrementAndGet());

        inboxConsumer.processMessage(message, channel, "boundary-consumer");

        assertThat(handlerInvocations.get()).isEqualTo(1);
        verify(channel, times(1)).basicAck(eq(601L), eq(false));
        verify(channel, never()).basicReject(anyLong(), anyBoolean());

        boolean present = inboxRepository.findAll().stream().anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(present).isTrue();
    }

    @Test
    @DisplayName("Verify CloudEvents message just outside 7-day boundary is rejected to DLX without mutations")
    void testEventJustOutsideSevenDayBoundary() throws Exception {
        String msgId = "msg-outside-" + UUID.randomUUID();
        String eventType = "com.openautomate.worker.telemetry";
        Instant dbNow = persistenceService.getDatabaseClockTimestamp();
        Instant outsideBoundary = dbNow.minus(7, ChronoUnit.DAYS).minus(5, ChronoUnit.MINUTES);

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, outsideBoundary, "corr123", "{\"step\":11}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(602L);

        Channel channel = mock(Channel.class);
        AtomicInteger handlerInvocations = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> handlerInvocations.incrementAndGet());

        inboxConsumer.processMessage(message, channel, "boundary-consumer");

        // Zero business side effects
        assertThat(handlerInvocations.get()).isEqualTo(0);
        verify(channel, times(1)).basicReject(eq(602L), eq(false));
        verify(channel, never()).basicAck(anyLong(), anyBoolean());

        boolean present = inboxRepository.findAll().stream().anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(present).isFalse();
    }

    @Test
    @DisplayName("Verify PostgreSQL database clock is authoritative and immune to JVM clock skew")
    void testJvmClockDriftDoesNotAffectDatabaseDecision() {
        Instant dbNow = persistenceService.getDatabaseClockTimestamp();

        // 1. Timestamp just within retention horizon relative to PostgreSQL clock
        Instant insideDb = dbNow.minus(6, ChronoUnit.DAYS).minus(23, ChronoUnit.HOURS);
        assertThat(persistenceService.isMessageBeyondRetentionHorizon(insideDb)).isFalse();

        // 2. Timestamp just outside retention horizon relative to PostgreSQL clock
        Instant outsideDb = dbNow.minus(7, ChronoUnit.DAYS).minus(2, ChronoUnit.HOURS);
        assertThat(persistenceService.isMessageBeyondRetentionHorizon(outsideDb)).isTrue();
    }

    @Test
    @DisplayName("Verify crash before database commit rolls back inbox and allows safe redelivery")
    void testCrashBeforeDatabaseCommitRollsBackInboxAndAllowsRedelivery() throws Exception {
        String msgId = "msg-crash-precommit-" + UUID.randomUUID();
        String eventType = "com.openautomate.execution.fragile";
        Instant now = Instant.now();

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, now, "corr123", "{\"data\":\"fragile\"}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(701L);

        Channel channel = mock(Channel.class);
        AtomicInteger attemptCount = new AtomicInteger(0);

        // Handler throws exception on first attempt (simulating crash before commit)
        inboxConsumer.registerHandler(eventType, data -> {
            if (attemptCount.incrementAndGet() == 1) {
                throw new RuntimeException("Simulated database failure before commit");
            }
        });

        // First attempt: business logic fails
        inboxConsumer.processMessage(message, channel, "fragile-consumer");

        // Must NACK with requeue=true so broker can redeliver
        verify(channel, times(1)).basicNack(eq(701L), eq(false), eq(true));
        verify(channel, never()).basicAck(anyLong(), anyBoolean());

        // Inbox entry must have rolled back completely!
        boolean presentAfterCrash = inboxRepository.findAll().stream().anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(presentAfterCrash).isFalse();

        // Second attempt (redelivery after recovery): business logic succeeds
        message.getMessageProperties().setDeliveryTag(702L);
        inboxConsumer.processMessage(message, channel, "fragile-consumer");

        // Must succeed, execute handler 2nd time, and commit to inbox
        assertThat(attemptCount.get()).isEqualTo(2);
        verify(channel, times(1)).basicAck(eq(702L), eq(false));

        boolean presentAfterSuccess = inboxRepository.findAll().stream().anyMatch(e -> msgId.equals(e.getMessageId()));
        assertThat(presentAfterSuccess).isTrue();
    }

    @Test
    @DisplayName("Verify duplicate delivery after database commit acknowledges safely without re-executing business logic")
    void testDuplicateDeliveryAfterCommitPreventsDuplicateMutation() throws Exception {
        String msgId = "msg-crash-postcommit-" + UUID.randomUUID();
        String eventType = "com.openautomate.execution.mutation";
        Instant now = Instant.now();

        CloudEventsEnvelope<String> envelope = CloudEventsEnvelope.of(
                msgId, "worker-1", eventType, now, "corr123", "{\"mutation\":true}"
        );

        String json = jackson3Mapper.writeValueAsString(envelope);
        Message message = MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setMessageId(msgId)
                .build();
        message.getMessageProperties().setDeliveryTag(801L);

        Channel channel = mock(Channel.class);
        AtomicInteger mutationExecutions = new AtomicInteger(0);
        inboxConsumer.registerHandler(eventType, data -> mutationExecutions.incrementAndGet());

        // First delivery: successfully claims, executes mutation, and commits
        inboxConsumer.processMessage(message, channel, "mutation-consumer");
        assertThat(mutationExecutions.get()).isEqualTo(1);
        verify(channel, times(1)).basicAck(eq(801L), eq(false));

        // Simulate redelivery (e.g. consumer crashed after commit before ACK reached broker)
        message.getMessageProperties().setDeliveryTag(802L);
        inboxConsumer.processMessage(message, channel, "mutation-consumer");

        // Business mutation MUST NOT have executed a second time!
        assertThat(mutationExecutions.get()).isEqualTo(1);
        // Duplicate delivery must be safely ACKed
        verify(channel, times(1)).basicAck(eq(802L), eq(false));
    }
}
