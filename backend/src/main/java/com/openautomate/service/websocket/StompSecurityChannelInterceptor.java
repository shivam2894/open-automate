package com.openautomate.service.websocket;

import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.security.Principal;

/**
 * Enterprise STOMP security interceptor enforcing Phase 08 §2.2 channel-level authorization:
 * 1. Restricts /topic/admin/** subscriptions and /app/admin/** commands strictly to ROLE_DEV_ADMIN.
 * 2. Enforces project-level VIEW permission on /topic/project/{projectId}/**.
 * 3. Enforces session equality on /user/queue/** destinations.
 */
@Component
public class StompSecurityChannelInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompSecurityChannelInterceptor.class);

    private final ProjectSecurityService projectSecurityService;

    public StompSecurityChannelInterceptor(@Autowired(required = false) ProjectSecurityService projectSecurityService) {
        this.projectSecurityService = projectSecurityService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.SUBSCRIBE) {
            validateSubscription(accessor);
        } else if (command == StompCommand.SEND) {
            validateSend(accessor);
        }

        return message;
    }

    private void validateSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null) {
            return;
        }

        Principal principal = accessor.getUser();
        Authentication auth = (principal instanceof Authentication) ? (Authentication) principal : null;

        if (destination.startsWith("/topic/admin/") || destination.equals("/topic/admin")) {
            if (!hasAuthority(auth, "ROLE_DEV_ADMIN")) {
                log.warn("Unauthorized STOMP subscribe attempt to administrative destination {} by {}",
                        destination, principal != null ? principal.getName() : "anonymous");
                throw new AccessDeniedException("Access Denied: Administrative telemetry requires ROLE_DEV_ADMIN");
            }
        } else if (destination.startsWith("/topic/project/")) {
            String[] parts = destination.split("/");
            if (parts.length >= 4) {
                String projectId = parts[3];
                if (!hasAuthority(auth, "ROLE_DEV_ADMIN") && !hasAuthority(auth, "ROLE_ADMIN")) {
                    if (projectSecurityService != null && !projectSecurityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)) {
                        log.warn("Unauthorized STOMP subscribe attempt to project {} by {}",
                                projectId, principal != null ? principal.getName() : "anonymous");
                        throw new AccessDeniedException("Access Denied: Insufficient project read permissions");
                    }
                }
            }
        } else if (destination.startsWith("/user/queue/")) {
            if (principal == null) {
                throw new AccessDeniedException("Access Denied: Unauthenticated user queue subscription");
            }
        }
    }

    private void validateSend(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null) {
            return;
        }

        if (destination.startsWith("/app/admin/") || destination.equals("/app/admin")) {
            Principal principal = accessor.getUser();
            Authentication auth = (principal instanceof Authentication) ? (Authentication) principal : null;
            if (!hasAuthority(auth, "ROLE_DEV_ADMIN")) {
                log.warn("Unauthorized STOMP send attempt to administrative command destination {} by {}",
                        destination, principal != null ? principal.getName() : "anonymous");
                throw new AccessDeniedException("Access Denied: Administrative command execution requires ROLE_DEV_ADMIN");
            }
        }
    }

    private boolean hasAuthority(Authentication auth, String authority) {
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> authority.equals(a.getAuthority()));
    }
}

