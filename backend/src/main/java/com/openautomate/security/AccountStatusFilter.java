package com.openautomate.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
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
 * Enforces immediate session revocation for suspended, deactivated, or locked accounts.
 *
 * Revalidates the authenticated user's current account status against the database on each request.
 * If the account is no longer ACTIVE, the session is invalidated immediately, the security context
 * is cleared, and an HTTP 403 Forbidden is returned.
 */
@Component
public class AccountStatusFilter extends OncePerRequestFilter {

    private final UserJpaRepository userRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AccountStatusFilter(@org.springframework.beans.factory.annotation.Autowired(required = false) UserJpaRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof SecurityUser securityUser) {
            if (userRepository != null) {
                Optional<UserEntity> userOpt = userRepository.findById(securityUser.getId());
                boolean isLocked = userOpt.isPresent() && userOpt.get().getLockedUntil() != null &&
                        userOpt.get().getLockedUntil().isAfter(Instant.now());
                boolean isInactive = userOpt.isEmpty() || userOpt.get().getStatus() != UserStatus.ACTIVE || isLocked;

                if (isInactive) {
                    HttpSession session = request.getSession(false);
                    if (session != null) {
                        session.invalidate();
                    }
                    SecurityContextHolder.clearContext();

                    UserStatus status = userOpt.map(UserEntity::getStatus).orElse(null);
                    String errorCode = status == UserStatus.SUSPENDED ? "ACCOUNT_SUSPENDED" :
                            (status == UserStatus.DEACTIVATED ? "ACCOUNT_DEACTIVATED" :
                                    (isLocked ? "ACCOUNT_LOCKED" : "ACCOUNT_NOT_FOUND"));
                    String message = status == UserStatus.SUSPENDED
                            ? "Your account has been suspended. Session has been revoked."
                            : (status == UserStatus.DEACTIVATED
                            ? "Your account has been deactivated. Session has been revoked."
                            : (isLocked
                            ? "Your account is temporarily locked. Session has been revoked."
                            : "Account is no longer active. Session has been revoked."));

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
                    return;
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}
