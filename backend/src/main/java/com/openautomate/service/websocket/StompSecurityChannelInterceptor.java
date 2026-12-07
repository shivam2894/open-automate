package com.openautomate.service.websocket;

import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.security.SecurityUser;
import com.openautomate.security.ServiceAccountPrincipal;
import com.openautomate.security.session.SessionRevocationCacheService;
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
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP security interceptor enforcing parity with HTTP authorization (Stage 7B / F7-03):
 * 1. CONNECT requires an authenticated, non-anonymous, active, non-revoked session.
 * 2. /topic/admin/** and /app/admin/** require ROLE_DEV_ADMIN (never ServiceAccountPrincipal).
 * 3. /topic/project/{projectId}/** delegates to ProjectSecurityService.hasPermission(projectId, PROJECT_READ)
 *    with NO platform-admin bypass.
 * 4. /topic/executions/{executionId} resolves the owning projectId via ExecutionJpaRepository and
 *    enforces ProjectSecurityService.hasPermission(projectId, EXECUTION_READ).
 * 5. Unknown destinations fail closed.
 */
@Component
public class StompSecurityChannelInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(StompSecurityChannelInterceptor.class);

    private final ProjectSecurityService projectSecurityService;
    private final ExecutionJpaRepository executionRepository;
    private final SessionRevocationCacheService sessionRevocationCacheService;
    private final AuthoritativeStompSessionRevalidationTask revalidationTask;

    @Autowired
    public StompSecurityChannelInterceptor(
            @Autowired(required = false) ProjectSecurityService projectSecurityService,
            @Autowired(required = false) ExecutionJpaRepository executionRepository,
            @Autowired(required = false) SessionRevocationCacheService sessionRevocationCacheService,
            @Autowired(required = false) @org.springframework.context.annotation.Lazy AuthoritativeStompSessionRevalidationTask revalidationTask) {
        this.projectSecurityService = projectSecurityService;
        this.executionRepository = executionRepository;
        this.sessionRevocationCacheService = sessionRevocationCacheService;
        this.revalidationTask = revalidationTask;
    }

    // Backwards-compatible 2-arg constructor for existing unit tests
    public StompSecurityChannelInterceptor(
            ProjectSecurityService projectSecurityService,
            AuthoritativeStompSessionRevalidationTask revalidationTask) {
        this(projectSecurityService, null, null, revalidationTask);
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == StompCommand.CONNECT) {
            validateConnect(accessor);
        } else if (command == StompCommand.SUBSCRIBE) {
            validateSubscription(accessor);
        } else if (command == StompCommand.SEND) {
            validateSend(accessor);
        }

        return message;
    }

    private void validateConnect(StompHeaderAccessor accessor) {
        Authentication auth = requireAuthenticated(accessor, "STOMP CONNECT requires authentication");
        assertSessionNotRevoked(auth);
    }

    private void validateSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            throw new AccessDeniedException("Access Denied: Missing STOMP subscription destination");
        }

        Authentication auth = requireAuthenticated(accessor, "Access Denied: Authentication required for STOMP subscription");
        assertSessionNotRevoked(auth);

        if (destination.startsWith("/topic/admin/") || destination.equals("/topic/admin")) {
            if (auth.getPrincipal() instanceof ServiceAccountPrincipal || !hasAuthority(auth, "ROLE_DEV_ADMIN")) {
                log.warn("Unauthorized STOMP subscribe attempt to administrative destination {} by {}",
                        destination, auth.getName());
                throw new AccessDeniedException("Access Denied: Administrative telemetry requires ROLE_DEV_ADMIN");
            }
            if (revalidationTask != null && accessor.getSessionId() != null) {
                UUID userId = extractUserId(auth);
                if (userId != null) {
                    revalidationTask.registerSession(accessor.getSessionId(), userId, auth.getName());
                }
            }
            return;
        }

        if (destination.startsWith("/topic/project/")) {
            String projectId = extractSinglePathSegment(destination, "/topic/project/");
            if (projectId == null) {
                throw new AccessDeniedException("Access Denied: Malformed project subscription destination");
            }
            if (!hasProjectPermission(auth, projectId, ProjectPermission.PROJECT_READ)) {
                log.warn("Unauthorized STOMP subscribe attempt to project {} by {}", projectId, auth.getName());
                throw new AccessDeniedException("Access Denied: Insufficient project read permissions");
            }
            return;
        }

        if (destination.startsWith("/topic/executions/")) {
            String executionId = extractSinglePathSegment(destination, "/topic/executions/");
            if (executionId == null) {
                throw new AccessDeniedException("Access Denied: Malformed execution subscription destination");
            }
            if (executionRepository == null) {
                throw new AccessDeniedException("Access Denied: Execution ownership repository unavailable");
            }
            String owningProjectId = executionRepository.findProjectIdById(executionId).orElse(null);
            if (owningProjectId == null || !hasProjectPermission(auth, owningProjectId, ProjectPermission.EXECUTION_READ)) {
                log.warn("Unauthorized STOMP subscribe attempt to execution {} by {}", executionId, auth.getName());
                throw new AccessDeniedException("Access Denied: Insufficient permission to subscribe to execution");
            }
            return;
        }

        if (destination.startsWith("/user/queue/")) {
            return;
        }

        log.warn("Rejected STOMP subscribe attempt to unrecognized destination {} by {}", destination, auth.getName());
        throw new AccessDeniedException("Access Denied: Unsupported STOMP subscription destination");
    }

    private void validateSend(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || destination.isBlank()) {
            throw new AccessDeniedException("Access Denied: Missing STOMP SEND destination");
        }

        Authentication auth = requireAuthenticated(accessor, "Access Denied: Authentication required for STOMP SEND");
        assertSessionNotRevoked(auth);

        if (destination.startsWith("/app/admin/") || destination.equals("/app/admin")) {
            if (auth.getPrincipal() instanceof ServiceAccountPrincipal || !hasAuthority(auth, "ROLE_DEV_ADMIN")) {
                log.warn("Unauthorized STOMP send attempt to administrative command destination {} by {}",
                        destination, auth.getName());
                throw new AccessDeniedException("Access Denied: Administrative command execution requires ROLE_DEV_ADMIN");
            }
        }
    }

    private Authentication requireAuthenticated(StompHeaderAccessor accessor, String message) {
        Principal principal = accessor.getUser();
        if (!(principal instanceof Authentication auth)
                || !auth.isAuthenticated()
                || auth instanceof AnonymousAuthenticationToken) {
            log.warn("STOMP {} rejected (unauthenticated): principal={}", accessor.getCommand(), principal != null ? principal.getName() : "null");
            throw new AccessDeniedException(message);
        }
        return auth;
    }

    private void assertSessionNotRevoked(Authentication auth) {
        if (auth.getPrincipal() instanceof SecurityUser securityUser) {
            if (!securityUser.isEnabled() || !securityUser.isAccountNonLocked()) {
                throw new AccessDeniedException("Access Denied: Account is disabled or locked");
            }
            if (sessionRevocationCacheService != null) {
                SessionRevocationCacheService.SessionValidationOutcome outcome =
                        sessionRevocationCacheService.validateSession(
                                securityUser.getId(), securityUser.getSessionRevocationEpoch());
                if (outcome != SessionRevocationCacheService.SessionValidationOutcome.VALID) {
                    throw new AccessDeniedException("Access Denied: Session revoked or unverifiable (" + outcome + ")");
                }
            }
        }
    }

    private boolean hasProjectPermission(Authentication auth, String projectId, ProjectPermission permission) {
        if (projectSecurityService == null) {
            return false;
        }
        SecurityContext previous = SecurityContextHolder.getContext();
        try {
            SecurityContext temp = SecurityContextHolder.createEmptyContext();
            temp.setAuthentication(auth);
            SecurityContextHolder.setContext(temp);
            return projectSecurityService.hasPermission(projectId, permission);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    static String extractSinglePathSegment(String destination, String prefix) {
        if (destination == null || !destination.startsWith(prefix)) {
            return null;
        }
        String remainder = destination.substring(prefix.length());
        if (remainder.isEmpty()) {
            return null;
        }
        int slashIdx = remainder.indexOf('/');
        String segment = slashIdx >= 0 ? remainder.substring(0, slashIdx) : remainder;
        if (segment.isBlank() || ".".equals(segment) || "..".equals(segment) || segment.contains("*")) {
            return null;
        }
        return segment;
    }

    private boolean hasAuthority(Authentication auth, String authority) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> authority.equals(a.getAuthority()));
    }

    private UUID extractUserId(Authentication auth) {
        Object principal = auth.getPrincipal();
        if (principal instanceof SecurityUser securityUser) {
            return securityUser.getId();
        }
        return null;
    }
}
