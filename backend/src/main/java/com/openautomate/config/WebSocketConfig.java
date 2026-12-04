package com.openautomate.config;

import com.openautomate.service.websocket.AuthoritativeStompSessionRevalidationTask;
import com.openautomate.service.websocket.StompSecurityChannelInterceptor;
import com.openautomate.service.websocket.StompSubscriptionChannelInterceptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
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

    private final ObjectProvider<StompSubscriptionChannelInterceptor> subscriptionInterceptorProvider;
    private final ObjectProvider<StompSecurityChannelInterceptor> securityInterceptorProvider;
    private final ObjectProvider<AuthoritativeStompSessionRevalidationTask> revalidationTaskProvider;
    private final String[] allowedOrigins;

    public WebSocketConfig(
            ObjectProvider<StompSubscriptionChannelInterceptor> subscriptionInterceptorProvider,
            ObjectProvider<StompSecurityChannelInterceptor> securityInterceptorProvider,
            ObjectProvider<AuthoritativeStompSessionRevalidationTask> revalidationTaskProvider,
            Environment environment,
            @Value("${openautomate.websocket.allowed-origins:${openautomate.cors.allowed-origins:}}") String configuredOrigins) {
        this.subscriptionInterceptorProvider = subscriptionInterceptorProvider;
        this.securityInterceptorProvider = securityInterceptorProvider;
        this.revalidationTaskProvider = revalidationTaskProvider;
        boolean isProd = environment != null && environment.acceptsProfiles(Profiles.of("prod"));
        this.allowedOrigins = WebSocketOriginPolicy.resolveAllowedOrigins(configuredOrigins, isProd)
                .toArray(String[]::new);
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
                .setAllowedOrigins(allowedOrigins)
                .withSockJS();
        registry.addEndpoint("/ws/executions")
                .setAllowedOrigins(allowedOrigins);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        AuthoritativeStompSessionRevalidationTask revalidationTask = revalidationTaskProvider.getIfAvailable();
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
        StompSecurityChannelInterceptor securityInterceptor = securityInterceptorProvider.getIfAvailable();
        if (securityInterceptor != null) {
            registration.interceptors(securityInterceptor);
        }
        StompSubscriptionChannelInterceptor subscriptionInterceptor = subscriptionInterceptorProvider.getIfAvailable();
        if (subscriptionInterceptor != null) {
            registration.interceptors(subscriptionInterceptor);
        }
    }
}
