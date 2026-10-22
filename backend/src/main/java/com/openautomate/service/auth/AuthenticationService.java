package com.openautomate.service.auth;

import com.openautomate.dto.auth.ChangePasswordRequestDto;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.UserResponseDto;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.LoginAttemptService;
import com.openautomate.security.SecurityUser;
import com.openautomate.security.SessionLifetimeFilter;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

@Service
public class AuthenticationService {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationService.class);
    // Cost-12 dummy hash for timing-attack mitigation when user is not found
    private static final String DUMMY_BCRYPT_HASH = "$2a$12$e8pA8l6bA7V7qD2oW5R5meJcE4e8C7bA7V7qD2oW5R5meJcE4e8C7";

    private final UserJpaRepository userRepository;
    private final SecurityAuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttemptService;
    private final SecurityContextRepository securityContextRepository = new HttpSessionSecurityContextRepository();

    public AuthenticationService(UserJpaRepository userRepository,
                                 SecurityAuditService auditService,
                                 PasswordEncoder passwordEncoder,
                                 LoginAttemptService loginAttemptService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
        this.loginAttemptService = loginAttemptService;
    }

    @Transactional
    public UserResponseDto login(LoginRequestDto request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String clientIp = getClientIp(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");
        String normalizedEmail = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";

        // 1. IP-level rate limiting check
        if (loginAttemptService.isIpBlocked(clientIp)) {
            auditService.recordLoginFailure(null, normalizedEmail, clientIp, userAgent, "IP address temporarily blocked due to rate limiting");
            throw new LockedException("Too many failed login attempts from this location. Please try again later.");
        }

        // 2. Lookup user
        Optional<UserEntity> userOpt = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (userOpt.isEmpty()) {
            // Mitigate timing attack
            passwordEncoder.matches(request.getPassword(), DUMMY_BCRYPT_HASH);
            loginAttemptService.recordFailure(clientIp);
            auditService.recordLoginFailure(null, normalizedEmail, clientIp, userAgent, "User not found");
            throw new BadCredentialsException("Invalid email or password");
        }

        UserEntity user = userOpt.get();

        // 3. Check account status & lockout
        if (user.getStatus() == UserStatus.SUSPENDED) {
            auditService.recordLoginFailure(user.getId(), normalizedEmail, clientIp, userAgent, "Account suspended");
            throw new LockedException("Your account has been suspended. Please contact an administrator.");
        }
        if (user.getStatus() == UserStatus.DEACTIVATED) {
            auditService.recordLoginFailure(user.getId(), normalizedEmail, clientIp, userAgent, "Account deactivated");
            throw new DisabledException("Your account has been deactivated.");
        }
        if (user.getLockedUntil() != null) {
            if (Instant.now().isBefore(user.getLockedUntil())) {
                auditService.recordLoginFailure(user.getId(), normalizedEmail, clientIp, userAgent, "Account locked until " + user.getLockedUntil());
                throw new LockedException("Account is temporarily locked due to too many failed attempts. Please try again later.");
            } else {
                // Lockout expired
                user.setLockedUntil(null);
                user.setFailedLoginAttempts(0);
            }
        }

        // 4. Verify password
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            loginAttemptService.recordFailure(clientIp);
            auditService.recordLoginFailure(user.getId(), normalizedEmail, clientIp, userAgent, "Invalid password");
            throw new BadCredentialsException("Invalid email or password");
        }

        // 5. Successful login: reset failed counters and update login timestamp
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        UserEntity savedUser = userRepository.save(user);
        loginAttemptService.recordSuccess(clientIp);

        // 6. Security Context & Session Fixation Protection
        SecurityUser securityUser = new SecurityUser(savedUser);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(securityUser, null, securityUser.getAuthorities());

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        // Rotate session ID to protect against session fixation and set creation timestamp
        HttpSession session = httpRequest.getSession(true);
        httpRequest.changeSessionId();
        session.setAttribute(SessionLifetimeFilter.SESSION_CREATED_AT_ATTR, Instant.now().toEpochMilli());

        auditService.recordAuditEvent("LOGIN_SUCCESS", savedUser.getId(), normalizedEmail, clientIp, userAgent,
                Map.of("mustChangePassword", savedUser.isMustChangePassword()));

        log.info("User '{}' successfully authenticated from IP {}", normalizedEmail, clientIp);
        return UserResponseDto.fromEntity(savedUser);
    }

    public void logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        String clientIp = getClientIp(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SecurityUser securityUser) {
            auditService.recordAuditEvent("LOGOUT", securityUser.getId(), securityUser.getEmail(), clientIp, userAgent, Map.of());
            log.info("User '{}' logged out", securityUser.getEmail());
        }

        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();

        // Expire session cookie
        Cookie cookie = new Cookie("JSESSIONID", null);
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setMaxAge(0);
        httpResponse.addCookie(cookie);
    }

    @Transactional(readOnly = true)
    public UserResponseDto getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof SecurityUser securityUser)) {
            throw new BadCredentialsException("User is not authenticated");
        }

        UserEntity user = userRepository.findById(securityUser.getId())
                .orElseThrow(() -> new BadCredentialsException("Authenticated user no longer exists"));

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new DisabledException("Account is not active");
        }

        return UserResponseDto.fromEntity(user);
    }

    @Transactional
    public UserResponseDto changePassword(ChangePasswordRequestDto request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof SecurityUser securityUser)) {
            throw new BadCredentialsException("User is not authenticated");
        }

        if (request.getNewPassword() == null || request.getNewPassword().length() < 8) {
            throw new IllegalArgumentException("New password must be at least 8 characters long");
        }
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("New password and confirmation do not match");
        }

        UserEntity user = userRepository.findById(securityUser.getId())
                .orElseThrow(() -> new BadCredentialsException("User not found"));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Current password is incorrect");
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setMustChangePassword(false);
        user.setUpdatedAt(Instant.now());
        UserEntity savedUser = userRepository.save(user);

        // Update principal in active security context
        SecurityUser updatedSecurityUser = new SecurityUser(savedUser);
        UsernamePasswordAuthenticationToken updatedAuth =
                new UsernamePasswordAuthenticationToken(updatedSecurityUser, null, updatedSecurityUser.getAuthorities());
        SecurityContext context = SecurityContextHolder.getContext();
        context.setAuthentication(updatedAuth);
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        String clientIp = getClientIp(httpRequest);
        String userAgent = httpRequest.getHeader("User-Agent");
        auditService.recordAuditEvent("PASSWORD_CHANGED", savedUser.getId(), savedUser.getEmail(), clientIp, userAgent, Map.of());

        log.info("User '{}' successfully updated password", savedUser.getEmail());
        return UserResponseDto.fromEntity(savedUser);
    }

    private String getClientIp(HttpServletRequest request) {
        String xf = request.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) {
            return xf.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
