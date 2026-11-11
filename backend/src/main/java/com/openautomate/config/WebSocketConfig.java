package com.openautomate.config;

import com.openautomate.service.websocket.AuthoritativeStompSessionRevalidationTask;
import com.openautomate.service.websocket.StompSecurityChannelInterceptor;
import com.openautomate.service.websocket.StompSubscriptionChannelInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

/**
 * STOMP over WebSocket configuration for live test execution streaming (Phase 05 Domain 3)
 * and Administrative Telemetry / Security Interception (Phase 08 §2.2).
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompSubscriptionChannelInterceptor subscriptionInterceptor;
    private final StompSecurityChannelInterceptor securityInterceptor;
    private final AuthoritativeStompSessionRevalidationTask revalidationTask;

    public WebSocketConfig(
            @org.springframework.context.annotation.Lazy @Autowired(required = false) StompSubscriptionChannelInterceptor subscriptionInterceptor,
            @org.springframework.context.annotation.Lazy @Autowired(required = false) StompSecurityChannelInterceptor securityInterceptor,
            @org.springframework.context.annotation.Lazy @Autowired(required = false) AuthoritativeStompSessionRevalidationTask revalidationTask) {
        this.subscriptionInterceptor = subscriptionInterceptor;
        this.securityInterceptor = securityInterceptor;
        this.revalidationTask = revalidationTask;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // In-memory broker prefix for execution progress updates and heartbeats
        config.enableSimpleBroker("/topic");
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/executions")
                .setAllowedOriginPatterns("*")
                .withSockJS();
        registry.addEndpoint("/ws/executions")
                .setAllowedOriginPatterns("*");
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        if (revalidationTask != null) {
            registration.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
                @Override
                public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                    revalidationTask.registerWebSocketSession(session.getId(), session);
                    super.afterConnectionEstablished(session);
                }

                @Override
                public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) throws Exception {
                    revalidationTask.unregisterSession(session.getId());
                    super.afterConnectionClosed(session, closeStatus);
                }
            });
        }
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        if (securityInterceptor != null) {
            registration.interceptors(securityInterceptor);
        }
        if (subscriptionInterceptor != null) {
            registration.interceptors(subscriptionInterceptor);
        }
    }
}
