package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.session.SessionRevocationCacheService;
import com.openautomate.security.session.SessionRevocationCacheService.SessionValidationOutcome;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Enforces immediate session revocation for suspended, deactivated, locked accounts,
 * or sessions with outdated revocation epochs (Phase 05 Domain 5, DEP-02-P05-02).
 *
 * Utilizes the 30-second read-through Redis State session revocation cache with PostgreSQL
 * authoritative fallback and strict fail-closed 503 behavior when security state is unverifiable.
 */
@Component
public class AccountStatusFilter extends OncePerRequestFilter {

    private final UserJpaRepository userRepository;
    private final SessionRevocationCacheService revocationCacheService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public AccountStatusFilter(
            @Autowired(required = false) UserJpaRepository userRepository,
            @Autowired(required = false) SessionRevocationCacheService revocationCacheService) {
        this.userRepository = userRepository;
        this.revocationCacheService = revocationCacheService;
    }

    public AccountStatusFilter(UserJpaRepository userRepository) {
        this(userRepository, null);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof SecurityUser securityUser) {

            if (revocationCacheService != null) {
                SessionValidationOutcome outcome = revocationCacheService.validateSession(
                        securityUser.getId(), securityUser.getSessionRevocationEpoch());

                if (outcome == SessionValidationOutcome.VALID) {
                    filterChain.doFilter(request, response);
                    return;
                } else if (outcome == SessionValidationOutcome.UNVERIFIABLE) {
                    // Strict fail-closed security: 503 Service Unavailable
                    response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);

                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("timestamp", Instant.now().toString());
                    body.put("status", HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                    body.put("error", "Service Unavailable");
                    body.put("code", "SECURITY_STATE_UNVERIFIABLE");
                    body.put("message", "Security state cannot be authoritatively verified. Please retry shortly.");
                    body.put("path", request.getRequestURI());

                    objectMapper.writeValue(response.getOutputStream(), body);
                    return;
                } else {
                    // REVOKED
                    invalidateAndReject(request, response, securityUser);
                    return;
                }
            }

            // Fallback when revocationCacheService bean is not active
            if (userRepository != null) {
                Optional<UserEntity> userOpt = userRepository.findById(securityUser.getId());
                boolean isLocked = userOpt.isPresent() && userOpt.get().getLockedUntil() != null &&
                        userOpt.get().getLockedUntil().isAfter(Instant.now());
                boolean isEpochMismatch = userOpt.isPresent() && userOpt.get().getSessionRevocationEpoch() != securityUser.getSessionRevocationEpoch();
                boolean isInactive = userOpt.isEmpty() || userOpt.get().getStatus() != UserStatus.ACTIVE || isLocked || isEpochMismatch;

                if (isInactive) {
                    invalidateAndReject(request, response, securityUser);
                    return;
                }
            }
        }

        filterChain.doFilter(request, response);
    }

    private void invalidateAndReject(HttpServletRequest request, HttpServletResponse response, SecurityUser securityUser) throws IOException {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();

        Optional<UserEntity> userOpt = userRepository != null ? userRepository.findById(securityUser.getId()) : Optional.empty();
        boolean isLocked = userOpt.isPresent() && userOpt.get().getLockedUntil() != null &&
                userOpt.get().getLockedUntil().isAfter(Instant.now());
        UserStatus status = userOpt.map(UserEntity::getStatus).orElse(null);

        String errorCode = status == UserStatus.SUSPENDED ? "ACCOUNT_SUSPENDED" :
                (status == UserStatus.DEACTIVATED ? "ACCOUNT_DEACTIVATED" :
                        (isLocked ? "ACCOUNT_LOCKED" : "SESSION_REVOKED"));
        String message = status == UserStatus.SUSPENDED
                ? "Your account has been suspended. Session has been revoked."
                : (status == UserStatus.DEACTIVATED
                ? "Your account has been deactivated. Session has been revoked."
                : (isLocked
                ? "Your account is temporarily locked. Session has been revoked."
                : "Session has been revoked or expired. Please sign in again."));

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpServletResponse.SC_FORBIDDEN);
        body.put("error", "Forbidden");
        body.put("code", errorCode);
        body.put("message", message);
        body.put("path", request.getRequestURI());

        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
