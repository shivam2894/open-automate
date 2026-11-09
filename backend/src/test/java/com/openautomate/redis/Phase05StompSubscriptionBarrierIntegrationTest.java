package com.openautomate.redis;

import com.openautomate.service.websocket.ActiveExecutionHeartbeatSweeper;
import com.openautomate.service.websocket.ExecutionPubSubBridge;
import com.openautomate.service.websocket.StompSubscriptionBarrierManager;
import com.openautomate.service.websocket.StompSubscriptionChannelInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.SubscribableChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 05 Domain 3: STOMP Subscription-Readiness Barrier Protocol Integration Test.
 * Verifies all 7 lifecycle barrier scenarios:
 * 1. Success before receipt (Redis readiness precedes STOMP receipt)
 * 2. Delayed Redis (barrier awaits Redis readiness asynchronously before receipt)
 * 3. Failed Redis / Error frame (Redis failure emits ERROR frame instead of RECEIPT)
 * 4. Unsubscribe during setup (UNSUBSCRIBE safely cancels pending barrier)
 * 5. Disconnect during setup (DISCONNECT safely aborts session barriers)
 * 6. Duplicate subscription (replaces previous barrier cleanly)
 * 7. Concurrent subscriptions (independent parallel barriers on distinct channels)
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05StompSubscriptionBarrierIntegrationTest {

    @Autowired
    private StompSubscriptionBarrierManager barrierManager;

    @Autowired
    private StompSubscriptionChannelInterceptor channelInterceptor;

    @Autowired
    private ActiveExecutionHeartbeatSweeper sweeper;

    @Autowired
    private ExecutionPubSubBridge pubSubBridge;

    @Autowired
    @Qualifier("clientOutboundChannel")
    private org.springframework.messaging.support.AbstractSubscribableChannel clientOutboundChannel;

    @Autowired
    @Qualifier("clientInboundChannel")
    private MessageChannel clientInboundChannel;

    @Autowired
    private org.springframework.messaging.simp.SimpMessagingTemplate messagingTemplate;

    private final CopyOnWriteArrayList<Message<?>> capturedOutbound = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() {
        capturedOutbound.clear();
        clientOutboundChannel.addInterceptor(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                capturedOutbound.add(message);
                return message;
            }
        });
    }

    @Test
    @DisplayName("Scenario 1: SUBSCRIBE with receipt awaits Redis Pub/Sub readiness before dispatching RECEIPT")
    void testSuccessBeforeReceipt() throws Exception {
        String sessionId = "sess_01";
        String subId = "sub_01";
        String execId = "exec_barrier_01";
        String receiptId = "receipt_ready_01";

        StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        headers.setMessageTypeIfNotSet(org.springframework.messaging.simp.SimpMessageType.SUBSCRIBE);
        headers.setSessionId(sessionId);
        headers.setSubscriptionId(subId);
        headers.setDestination("/topic/executions/" + execId);
        headers.setReceipt(receiptId);
        headers.setLeaveMutable(true);
        Message<byte[]> subscribeMsg = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());

        // Intercept: strips receipt for in-memory broker and triggers barrier
        Message<?> intercepted = channelInterceptor.preSend(subscribeMsg, null);
        StompHeaderAccessor strippedHeaders = StompHeaderAccessor.wrap(intercepted);
        assertThat(strippedHeaders.getReceipt()).isNull();

        // Verify destination registered in sweeper
        assertThat(sweeper.getActiveSubscriptionCount(execId)).isGreaterThanOrEqualTo(1);

        // Await RECEIPT frame on outbound channel
        awaitOutboundCondition(() -> capturedOutbound.stream().anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        }), 5, TimeUnit.SECONDS);

        assertThat(capturedOutbound).anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        });

        // Cleanup
        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 2: Delayed Redis Pub/Sub readiness holds RECEIPT until readiness completes")
    void testDelayedRedisReadiness() throws Exception {
        String sessionId = "sess_02";
        String subId = "sub_02";
        String execId = "exec_delayed_02";
        String receiptId = "receipt_delayed_02";

        // Create mock bridge with 300ms delayed readiness
        ExecutionPubSubBridge delayedBridge = new ExecutionPubSubBridge() {
            @Override
            public CompletableFuture<Boolean> ensureSubscriptionReady(String id) {
                return CompletableFuture.supplyAsync(() -> {
                    try {
                        Thread.sleep(300);
                    } catch (InterruptedException ignored) {}
                    return true;
                });
            }
        };

        StompSubscriptionBarrierManager customManager = new StompSubscriptionBarrierManager(
                sweeper, delayedBridge, clientOutboundChannel);

        long tStart = System.currentTimeMillis();
        CompletableFuture<Boolean> barrierFuture = customManager.initiateBarrier(sessionId, subId, execId, receiptId);

        // Before 300ms: barrier must NOT be completed
        assertThat(barrierFuture.isDone()).isFalse();

        Boolean success = barrierFuture.get(3, TimeUnit.SECONDS);
        long elapsed = System.currentTimeMillis() - tStart;

        assertThat(success).isTrue();
        assertThat(elapsed).isGreaterThanOrEqualTo(250L);

        // RECEIPT frame must be present
        assertThat(capturedOutbound).anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        });

        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 3: Failed Redis Pub/Sub readiness dispatches ERROR frame and aborts RECEIPT")
    void testFailedRedisReadinessDispatchesErrorFrame() throws Exception {
        String sessionId = "sess_03";
        String subId = "sub_03";
        String execId = "exec_fail_03";
        String receiptId = "receipt_fail_03";

        // Create mock bridge failing with exception
        ExecutionPubSubBridge failingBridge = new ExecutionPubSubBridge() {
            @Override
            public CompletableFuture<Boolean> ensureSubscriptionReady(String id) {
                CompletableFuture<Boolean> failed = new CompletableFuture<>();
                failed.completeExceptionally(new RuntimeException("Redis cluster network split"));
                return failed;
            }
        };

        StompSubscriptionBarrierManager customManager = new StompSubscriptionBarrierManager(
                sweeper, failingBridge, clientOutboundChannel);

        CompletableFuture<Boolean> barrierFuture = customManager.initiateBarrier(sessionId, subId, execId, receiptId);
        Boolean success = barrierFuture.get(3, TimeUnit.SECONDS);

        assertThat(success).isFalse();

        // No RECEIPT frame must have been sent
        assertThat(capturedOutbound).noneMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        });

        // ERROR frame must have been sent
        assertThat(capturedOutbound).anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.ERROR.equals(h.getCommand())
                    && h.getMessage() != null
                    && h.getMessage().contains("REDIS_SUBSCRIPTION_FAILED");
        });

        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 4: Client UNSUBSCRIBE during setup safely cancels pending barrier")
    void testUnsubscribeDuringSetup() throws Exception {
        String sessionId = "sess_04";
        String subId = "sub_04";
        String execId = "exec_unsub_04";
        String receiptId = "receipt_unsub_04";

        CompletableFuture<Boolean> delayedSignal = new CompletableFuture<>();
        ExecutionPubSubBridge blockingBridge = new ExecutionPubSubBridge() {
            @Override
            public CompletableFuture<Boolean> ensureSubscriptionReady(String id) {
                return delayedSignal;
            }
        };

        StompSubscriptionBarrierManager customManager = new StompSubscriptionBarrierManager(
                sweeper, blockingBridge, clientOutboundChannel);

        CompletableFuture<Boolean> barrierFuture = customManager.initiateBarrier(sessionId, subId, execId, receiptId);
        assertThat(customManager.hasPendingBarrier(sessionId, subId)).isTrue();

        // Client unsubscribes before readiness completes
        customManager.cancelBarrier(sessionId, subId);
        assertThat(customManager.hasPendingBarrier(sessionId, subId)).isFalse();

        // Release delayed signal
        delayedSignal.complete(true);

        Boolean result = barrierFuture.get(2, TimeUnit.SECONDS);
        assertThat(result).isFalse();

        // No RECEIPT must have been dispatched
        assertThat(capturedOutbound).noneMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        });

        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 5: Session DISCONNECT during setup cancels all pending session barriers")
    void testDisconnectDuringSetup() throws Exception {
        String sessionId = "sess_05";
        String sub1 = "sub_05_1";
        String sub2 = "sub_05_2";
        String execId = "exec_disc_05";

        CompletableFuture<Boolean> delayedSignal = new CompletableFuture<>();
        ExecutionPubSubBridge blockingBridge = new ExecutionPubSubBridge() {
            @Override
            public CompletableFuture<Boolean> ensureSubscriptionReady(String id) {
                return delayedSignal;
            }
        };

        StompSubscriptionBarrierManager customManager = new StompSubscriptionBarrierManager(
                sweeper, blockingBridge, clientOutboundChannel);

        CompletableFuture<Boolean> f1 = customManager.initiateBarrier(sessionId, sub1, execId, "rcpt_1");
        CompletableFuture<Boolean> f2 = customManager.initiateBarrier(sessionId, sub2, execId, "rcpt_2");

        assertThat(customManager.getPendingBarrierCount()).isGreaterThanOrEqualTo(2);

        // Abrupt disconnect
        customManager.cancelSessionBarriers(sessionId);
        assertThat(customManager.hasPendingBarrier(sessionId, sub1)).isFalse();
        assertThat(customManager.hasPendingBarrier(sessionId, sub2)).isFalse();

        delayedSignal.complete(true);

        assertThat(f1.get(2, TimeUnit.SECONDS)).isFalse();
        assertThat(f2.get(2, TimeUnit.SECONDS)).isFalse();

        // Neither receipt should have been sent
        assertThat(capturedOutbound).noneMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand());
        });

        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 6: Duplicate SUBSCRIBE with new receipt replaces pending barrier cleanly")
    void testDuplicateSubscriptionReplacesPendingBarrier() throws Exception {
        String sessionId = "sess_06";
        String subId = "sub_06";
        String execId = "exec_dup_06";

        CompletableFuture<Boolean> f1 = barrierManager.initiateBarrier(sessionId, subId, execId, "rcpt_old");
        CompletableFuture<Boolean> f2 = barrierManager.initiateBarrier(sessionId, subId, execId, "rcpt_new");

        // Both complete or second replaces first
        Boolean r2 = f2.get(5, TimeUnit.SECONDS);
        assertThat(r2).isTrue();

        // At least the new receipt must be sent
        assertThat(capturedOutbound).anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && "rcpt_new".equals(h.getReceiptId());
        });

        sweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Scenario 7: Concurrent subscribers on distinct sessions resolve barriers independently")
    void testConcurrentSubscriptions() throws Exception {
        int subscriberCount = 10;
        ExecutorService pool = Executors.newFixedThreadPool(subscriberCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<CompletableFuture<Boolean>> futures = new CopyOnWriteArrayList<>();

        for (int i = 0; i < subscriberCount; i++) {
            final int idx = i;
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    startLatch.await();
                    String sess = "sess_conc_" + idx;
                    String sub = "sub_conc_" + idx;
                    String exec = "exec_conc_" + (idx % 3);
                    String rcpt = "rcpt_conc_" + idx;
                    return barrierManager.initiateBarrier(sess, sub, exec, rcpt).get(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    return false;
                }
            }, pool));
        }

        // Trigger simultaneous subscription barriers
        startLatch.countDown();

        for (CompletableFuture<Boolean> f : futures) {
            assertThat(f.get(10, TimeUnit.SECONDS)).isTrue();
        }

        // All 10 receipts must have arrived on outbound channel
        long receiptCount = capturedOutbound.stream()
                .filter(m -> {
                    StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
                    return StompCommand.RECEIPT.equals(h.getCommand())
                            && h.getReceiptId() != null
                            && h.getReceiptId().startsWith("rcpt_conc_");
                })
                .count();

        assertThat(receiptCount).isEqualTo(subscriberCount);
        pool.shutdown();
    }

    @Test
    @DisplayName("Ordering: Verify broker registration failure (sent=false) dispatches ERROR frame and aborts RECEIPT")
    void testBrokerFailRedisOkDispatchesErrorFrame() {
        String sessionId = "sess_broker_fail";
        String subId = "sub_broker_fail";
        String execId = "exec_broker_fail";
        String receiptId = "rcpt_broker_fail";

        StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        headers.setMessageTypeIfNotSet(org.springframework.messaging.simp.SimpMessageType.SUBSCRIBE);
        headers.setSessionId(sessionId);
        headers.setSubscriptionId(subId);
        headers.setDestination("/topic/executions/" + execId);
        headers.setReceipt(receiptId);
        headers.setLeaveMutable(true);
        Message<byte[]> subscribeMsg = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());

        // preSend strips receipt and sets internal headers
        Message<?> intercepted = channelInterceptor.preSend(subscribeMsg, clientInboundChannel);

        // postSend receives sent=false (simulating broker message rejection/failure)
        channelInterceptor.postSend(intercepted, clientInboundChannel, false);

        // Verify ERROR frame dispatched and RECEIPT never dispatched
        assertThat(capturedOutbound).anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.ERROR.equals(h.getCommand())
                    && h.getMessage() != null
                    && h.getMessage().contains("BROKER_REGISTRATION_FAILED");
        });
        assertThat(capturedOutbound).noneMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        });
    }

    @Test
    @DisplayName("Ordering: Verify first event sent immediately after receipt is guaranteed delivered to client")
    void testFirstEventImmediatelyAfterReceiptReachesSubscriber() throws Exception {
        String sessionId = "sess_imm_01";
        String subId = "sub_imm_01";
        String execId = "exec_imm_" + UUID.randomUUID().toString().substring(0, 8);
        String receiptId = "rcpt_imm_01";

        // Step 0: Establish session with broker by sending CONNECT frame
        StompHeaderAccessor connectHeaders = StompHeaderAccessor.create(StompCommand.CONNECT);
        connectHeaders.setSessionId(sessionId);
        connectHeaders.setAcceptVersion("1.1,1.2");
        connectHeaders.setHeartbeat(0, 0);
        clientInboundChannel.send(MessageBuilder.createMessage(new byte[0], connectHeaders.getMessageHeaders()));

        // Step 1: Send SUBSCRIBE frame with receipt request
        StompHeaderAccessor headers = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        headers.setMessageTypeIfNotSet(org.springframework.messaging.simp.SimpMessageType.SUBSCRIBE);
        headers.setSessionId(sessionId);
        headers.setSubscriptionId(subId);
        headers.setDestination("/topic/executions/" + execId);
        headers.setReceipt(receiptId);
        headers.setLeaveMutable(true);
        Message<byte[]> subscribeMsg = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());

        // Send through full inbound pipeline (interceptor -> SimpleBrokerMessageHandler -> postSend -> barrier -> receipt)
        boolean inboundSent = clientInboundChannel.send(subscribeMsg);
        assertThat(inboundSent).isTrue();

        // Await RECEIPT on outbound channel
        awaitOutboundCondition(() -> capturedOutbound.stream().anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.RECEIPT.equals(h.getCommand()) && receiptId.equals(h.getReceiptId());
        }), 5, TimeUnit.SECONDS);

        // Immediately after receipt confirmation, broadcast first progress event
        String eventPayload = "{\"step\":1,\"status\":\"RUNNING\"}";
        messagingTemplate.convertAndSend("/topic/executions/" + execId, eventPayload);

        // Await event delivered to subscriber on outbound channel
        awaitOutboundCondition(() -> capturedOutbound.stream().anyMatch(m -> {
            StompHeaderAccessor h = StompHeaderAccessor.wrap(m);
            return StompCommand.MESSAGE.equals(h.getCommand())
                    && ("/topic/executions/" + execId).equals(h.getDestination())
                    && sessionId.equals(h.getSessionId());
        }), 5, TimeUnit.SECONDS);

        // Verify message frame delivered with matching session and subscription ID
        assertThat(capturedOutbound).anyMatch(m -> {
            org.springframework.messaging.simp.SimpMessageHeaderAccessor h =
                    org.springframework.messaging.simp.SimpMessageHeaderAccessor.wrap(m);
            return org.springframework.messaging.simp.SimpMessageType.MESSAGE.equals(h.getMessageType())
                    && ("/topic/executions/" + execId).equals(h.getDestination())
                    && sessionId.equals(h.getSessionId())
                    && subId.equals(h.getSubscriptionId());
        });

        sweeper.unregisterSubscription(execId);
    }

    private void awaitOutboundCondition(Callable<Boolean> condition, long timeout, TimeUnit unit) throws Exception {
        long deadline = System.currentTimeMillis() + unit.toMillis(timeout);
        while (System.currentTimeMillis() < deadline) {
            if (condition.call()) {
                return;
            }
            Thread.sleep(50);
        }
    }
}
