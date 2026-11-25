package com.openautomate.service.websocket;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * Channel interceptor on clientInboundChannel enforcing the Phase 05 Domain 3
 * subscription-readiness barrier with strict broker-registration ordering:
 * 1. Client SUBSCRIBE received (preSend strips receipt header).
 * 2. Subscription registered with in-memory broker (SimpleBrokerMessageHandler).
 * 3. afterMessageHandled/postSend initiates barrier: active-execution sweeper updated.
 * 4. Redis Pub/Sub subscription readiness confirmed.
 * 5. Client receives SUBSCRIBE receipt frame.
 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class StompSubscriptionChannelInterceptor implements ExecutorChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompSubscriptionChannelInterceptor.class);
    public static final String STOMP_PREFIX = "/topic/executions/";
    public static final String HEADER_BARRIER_RECEIPT = "openautomate-barrier-receipt";
    public static final String HEADER_BARRIER_EXECUTION = "openautomate-barrier-execution";

    private final StompSubscriptionBarrierManager barrierManager;

    public StompSubscriptionChannelInterceptor(@Lazy StompSubscriptionBarrierManager barrierManager) {
        this.barrierManager = barrierManager;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.SUBSCRIBE) {
            String destination = accessor.getDestination();
            String receiptId = accessor.getReceipt();
            String sessionId = accessor.getSessionId();
            String subscriptionId = accessor.getSubscriptionId();

            if (destination != null && destination.startsWith(STOMP_PREFIX) && receiptId != null) {
                String executionId = destination.substring(STOMP_PREFIX.length());

                // Strip receipt header from inbound message passed to SimpleBroker
                // so the in-memory broker does NOT send the receipt before Redis readiness
                StompHeaderAccessor mutableAccessor = StompHeaderAccessor.wrap(message);
                mutableAccessor.setReceipt(null);
                mutableAccessor.setHeader(HEADER_BARRIER_RECEIPT, receiptId);
                mutableAccessor.setHeader(HEADER_BARRIER_EXECUTION, executionId);
                mutableAccessor.setLeaveMutable(true);
                Message<?> modifiedMessage = MessageBuilder.createMessage(
                        (byte[]) message.getPayload(), mutableAccessor.getMessageHeaders());

                // If channel is null (e.g. standalone test invocation without inbound channel),
                // initiate barrier directly as fallback
                if (channel == null) {
                    barrierManager.initiateBarrier(sessionId, subscriptionId, executionId, receiptId);
                }

                return modifiedMessage;
            }
        } else if (command == StompCommand.UNSUBSCRIBE) {
            String sessionId = accessor.getSessionId();
            String subscriptionId = accessor.getSubscriptionId();
            if (sessionId != null && subscriptionId != null) {
                barrierManager.cancelBarrier(sessionId, subscriptionId);
            }
        } else if (command == StompCommand.DISCONNECT) {
            String sessionId = accessor.getSessionId();
            if (sessionId != null) {
                barrierManager.cancelSessionBarriers(sessionId);
            }
        }

        return message;
    }

    @Override
    public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return;
        }

        if (accessor.getCommand() == StompCommand.SUBSCRIBE) {
            String receiptId = (String) accessor.getHeader(HEADER_BARRIER_RECEIPT);
            String executionId = (String) accessor.getHeader(HEADER_BARRIER_EXECUTION);
            String sessionId = accessor.getSessionId();
            String subscriptionId = accessor.getSubscriptionId();

            if (receiptId != null && executionId != null) {
                // If handler is a broker handler (or general handler), handle registration outcome
                if (ex == null) {
                    log.debug("afterMessageHandled: Broker registration complete for session '{}', execution '{}'", sessionId, executionId);
                    barrierManager.initiateBarrier(sessionId, subscriptionId, executionId, receiptId);
                } else {
                    log.warn("afterMessageHandled: Broker registration failed for session '{}', execution '{}': {}",
                            sessionId, executionId, ex.getMessage());
                    barrierManager.sendErrorFrame(sessionId, receiptId, "BROKER_REGISTRATION_FAILED: " + ex.getMessage());
                }
            }
        }
    }

    @Override
    public void postSend(Message<?> message, MessageChannel channel, boolean sent) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return;
        }

        if (accessor.getCommand() == StompCommand.SUBSCRIBE) {
            String receiptId = (String) accessor.getHeader(HEADER_BARRIER_RECEIPT);
            String executionId = (String) accessor.getHeader(HEADER_BARRIER_EXECUTION);
            String sessionId = accessor.getSessionId();
            String subscriptionId = accessor.getSubscriptionId();

            if (receiptId != null && executionId != null) {
                if (!sent) {
                    // Broker dispatch rejected: abort receipt and emit ERROR frame
                    log.warn("Broker dispatch rejected for session '{}', execution '{}'", sessionId, executionId);
                    barrierManager.sendErrorFrame(sessionId, receiptId, "BROKER_REGISTRATION_FAILED");
                } else if (!(channel instanceof org.springframework.messaging.support.ExecutorSubscribableChannel)) {
                    // Synchronous channel fallback where afterMessageHandled is not part of dispatch loop
                    barrierManager.initiateBarrier(sessionId, subscriptionId, executionId, receiptId);
                }
            }
        }
    }
}
