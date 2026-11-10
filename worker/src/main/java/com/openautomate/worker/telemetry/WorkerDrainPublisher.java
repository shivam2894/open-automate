package com.openautomate.worker.telemetry;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Worker-side publisher for worker.drain_completed with publisher confirms,
 * unroutable mandatory return handling, timeout tracking, and race-free completion (§5.2.1 / P1-03 Reconciliation).
 */
public class WorkerDrainPublisher {

    private static final Logger log = LoggerFactory.getLogger(WorkerDrainPublisher.class);

    public enum PublishOutcome {
        SUCCESS,
        ROUTING_FAILED,
        BROKER_NACK,
        TIMEOUT,
        PUBLISH_FAILED,
        CHANNEL_CLOSED
    }

    public static final class PendingPublication {
        final long sequenceNumber;
        final String messageId;
        final CompletableFuture<PublishOutcome> future;
        final AtomicBoolean returned = new AtomicBoolean(false);
        final AtomicBoolean terminalStateEntered = new AtomicBoolean(false);
        volatile ScheduledFuture<?> timeoutTask;

        PendingPublication(long sequenceNumber, String messageId, CompletableFuture<PublishOutcome> future) {
            this.sequenceNumber = sequenceNumber;
            this.messageId = messageId;
            this.future = future;
        }

        public boolean isReturned() {
            return returned.get();
        }

        public void markReturned() {
            this.returned.set(true);
        }
    }

    // Dual correlation maps: ordered by seqNo for confirm batching; indexed by messageId for basic.return
    private final ConcurrentSkipListMap<Long, PendingPublication> pendingBySeq = new ConcurrentSkipListMap<>();
    private final ConcurrentHashMap<String, PendingPublication> pendingById = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timeoutScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "amqp-confirm-timeout-scheduler");
        t.setDaemon(true);
        return t;
    });

    public void init(Channel channel) {
        // 1. ReturnListener handles unroutable mandatory messages (replyCode 312: NO_ROUTE)
        channel.addReturnListener(returnMessage -> {
            String messageId = returnMessage.getProperties().getMessageId();
            if (messageId != null) {
                PendingPublication pub = pendingById.get(messageId);
                if (pub != null) {
                    pub.markReturned();
                    // Immediate terminal transition to ROUTING_FAILED with dual-map eviction
                    completePublication(pub, PublishOutcome.ROUTING_FAILED, null);
                }
            }
        });

        // 2. ConfirmListener handles broker acknowledgements
        channel.addConfirmListener(
                this::handleAck,
                this::handleNack
        );

        // 3. Channel shutdown handler clears pending publications failsafe
        channel.addShutdownListener(cause -> {
            shutdownPendingPublications(PublishOutcome.CHANNEL_CLOSED);
        });
    }

    public CompletableFuture<PublishOutcome> publishDrainCompleted(Channel channel, byte[] payload) throws IOException {
        String messageId = UUID.randomUUID().toString();
        CompletableFuture<PublishOutcome> future = new CompletableFuture<>();

        PendingPublication pub;
        synchronized (channel) {
            long seqNo = channel.getNextPublishSeqNo();
            pub = new PendingPublication(seqNo, messageId, future);
            pendingBySeq.put(seqNo, pub);
            pendingById.put(messageId, pub);

            // Schedule bounded confirmation timeout (10 seconds)
            pub.timeoutTask = timeoutScheduler.schedule(() -> {
                PublishOutcome outcome = pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.TIMEOUT;
                completePublication(pub, outcome, null);
            }, 10, TimeUnit.SECONDS);

            AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                    .messageId(messageId)
                    .deliveryMode(2) // Persistent delivery mode
                    .contentType("application/cloudevents+json")
                    .timestamp(new Date())
                    .build();

            try {
                // mandatory=true forces basic.return if unroutable
                channel.basicPublish("openautomate.execution.events", "worker.drain_completed", true, props, payload);
            } catch (IOException | RuntimeException ex) {
                // Catch publish exception and immediately clean up maps and timeout task
                completePublication(pub, PublishOutcome.PUBLISH_FAILED, ex);
                throw ex;
            }
        }
        return future;
    }

    /**
     * Centralized, race-safe terminal outcome completion method (P1-03 Reconciliation).
     */
    private void completePublication(PendingPublication pub, PublishOutcome outcome, Throwable ex) {
        if (pub == null) return;

        if (pub.terminalStateEntered.compareAndSet(false, true)) {
            if (pub.timeoutTask != null) {
                pub.timeoutTask.cancel(false);
            }

            pendingBySeq.remove(pub.sequenceNumber);
            pendingById.remove(pub.messageId);

            PublishOutcome finalOutcome = (pub.isReturned() && outcome == PublishOutcome.SUCCESS)
                    ? PublishOutcome.ROUTING_FAILED
                    : outcome;

            if (ex != null) {
                pub.future.completeExceptionally(ex);
            } else {
                pub.future.complete(finalOutcome);
            }
        }
    }

    private void handleAck(long deliveryTag, boolean multiple) {
        if (multiple) {
            NavigableMap<Long, PendingPublication> head = pendingBySeq.headMap(deliveryTag, true);
            List<PendingPublication> toComplete = new ArrayList<>(head.values());
            for (PendingPublication pub : toComplete) {
                completePublication(pub, pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.SUCCESS, null);
            }
        } else {
            PendingPublication pub = pendingBySeq.get(deliveryTag);
            if (pub != null) {
                completePublication(pub, pub.isReturned() ? PublishOutcome.ROUTING_FAILED : PublishOutcome.SUCCESS, null);
            }
        }
    }

    private void handleNack(long deliveryTag, boolean multiple) {
        if (multiple) {
            NavigableMap<Long, PendingPublication> head = pendingBySeq.headMap(deliveryTag, true);
            List<PendingPublication> toComplete = new ArrayList<>(head.values());
            for (PendingPublication pub : toComplete) {
                completePublication(pub, PublishOutcome.BROKER_NACK, null);
            }
        } else {
            PendingPublication pub = pendingBySeq.get(deliveryTag);
            if (pub != null) {
                completePublication(pub, PublishOutcome.BROKER_NACK, null);
            }
        }
    }

    public void shutdown() {
        timeoutScheduler.shutdown();
        try {
            if (!timeoutScheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                timeoutScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            timeoutScheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        shutdownPendingPublications(PublishOutcome.CHANNEL_CLOSED);
    }

    private void shutdownPendingPublications(PublishOutcome outcome) {
        List<PendingPublication> remaining = new ArrayList<>(pendingById.values());
        for (PendingPublication pub : remaining) {
            completePublication(pub, outcome, null);
        }
        pendingBySeq.clear();
        pendingById.clear();
    }
}

