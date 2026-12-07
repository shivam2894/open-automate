package com.openautomate.security;

import com.openautomate.config.WebSocketOriginPolicy;
import com.openautomate.controller.AuthController;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.session.SessionRevocationCacheService;
import com.openautomate.service.auth.AuthenticationService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.websocket.AuthoritativeStompSessionRevalidationTask;
import com.openautomate.service.websocket.StompSecurityChannelInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.DefaultCsrfToken;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class Stage7BWebSocketAndCookieSecurityTest {

    // -------------------------------------------------------------------------
    // 1. WebSocket Origin Policy Tests
    // -------------------------------------------------------------------------
    @Test
    void webSocketOriginPolicyAllowsConfiguredDevAndProdOriginsAndRejectsWildcardsOrMismatches() {
        List<String> devOrigins = WebSocketOriginPolicy.resolveAllowedOrigins("", false);
        assertTrue(WebSocketOriginPolicy.isOriginAllowed("http://localhost:5173", devOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("https://localhost:5173", devOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("http://localhost:9999", devOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("https://evil.example.com", devOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("not-a-valid-origin", devOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("http://localhost:5173/extra-path", devOrigins));

        List<String> prodOrigins = WebSocketOriginPolicy.resolveAllowedOrigins("https://portal.example.org", true);
        assertTrue(WebSocketOriginPolicy.isOriginAllowed("https://portal.example.org", prodOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("http://portal.example.org", prodOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("https://portal.example.org:8443", prodOrigins));
        assertFalse(WebSocketOriginPolicy.isOriginAllowed("http://localhost:5173", prodOrigins));

        assertThrows(IllegalArgumentException.class, () -> WebSocketOriginPolicy.resolveAllowedOrigins("*", false));
        assertThrows(IllegalArgumentException.class, () -> WebSocketOriginPolicy.resolveAllowedOrigins("https://*.example.org", true));
        assertThrows(IllegalStateException.class, () -> WebSocketOriginPolicy.resolveAllowedOrigins("", true));
    }

    // -------------------------------------------------------------------------
    // 2. STOMP Authentication, Project & Execution Authorization Parity Tests
    // -------------------------------------------------------------------------
    private Message<?> buildStompMessage(StompCommand cmd, String destination, String sessionId, org.springframework.security.core.Authentication user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(cmd);
        if (destination != null) accessor.setDestination(destination);
        if (sessionId != null) accessor.setSessionId(sessionId);
        if (user != null) accessor.setUser(user);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private SecurityUser buildSecurityUser(UUID id, UserStatus status, Set<PlatformRole> roles) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setEmail("user-" + id + "@openautomate.local");
        entity.setPasswordHash("hash");
        entity.setStatus(status);
        entity.setSessionRevocationEpoch(1L);
        return new SecurityUser(entity);
    }

    private UsernamePasswordAuthenticationToken buildAuth(SecurityUser user, Set<PlatformRole> roles) {
        List<SimpleGrantedAuthority> authorities = roles.stream()
                .map(r -> new SimpleGrantedAuthority(r.name()))
                .toList();
        return new UsernamePasswordAuthenticationToken(user, null, authorities);
    }

    @Test
    void stompConnectRejectsAnonymousDisabledAndRevokedSessions() {
        SessionRevocationCacheService revocationService = mock(SessionRevocationCacheService.class);
        StompSecurityChannelInterceptor interceptor = new StompSecurityChannelInterceptor(
                null, null, revocationService, null);
        MessageChannel ch = mock(MessageChannel.class);

        // Anonymous rejected
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.CONNECT, null, "s1", null), ch));

        AnonymousAuthenticationToken anon = new AnonymousAuthenticationToken(
                "k", "anon", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.CONNECT, null, "s1", anon), ch));

        // Disabled user rejected
        SecurityUser suspended = buildSecurityUser(UUID.randomUUID(), UserStatus.SUSPENDED, Set.of(PlatformRole.ROLE_USER));
        UsernamePasswordAuthenticationToken suspendedAuth = buildAuth(suspended, Set.of(PlatformRole.ROLE_USER));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.CONNECT, null, "s2", suspendedAuth), ch));

        // Revoked session rejected
        UUID activeId = UUID.randomUUID();
        SecurityUser active = buildSecurityUser(activeId, UserStatus.ACTIVE, Set.of(PlatformRole.ROLE_USER));
        UsernamePasswordAuthenticationToken activeAuth = buildAuth(active, Set.of(PlatformRole.ROLE_USER));
        when(revocationService.validateSession(activeId, 1L))
                .thenReturn(SessionRevocationCacheService.SessionValidationOutcome.REVOKED);
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.CONNECT, null, "s3", activeAuth), ch));

        // Valid session accepted
        when(revocationService.validateSession(activeId, 1L))
                .thenReturn(SessionRevocationCacheService.SessionValidationOutcome.VALID);
        assertNotNull(interceptor.preSend(buildStompMessage(StompCommand.CONNECT, null, "s4", activeAuth), ch));
    }

    @Test
    void stompSubscribeEnforcesAdminProjectExecutionAndServiceAccountParity() {
        ProjectSecurityService projectSecurity = mock(ProjectSecurityService.class);
        ExecutionJpaRepository executionRepo = mock(ExecutionJpaRepository.class);
        AuthoritativeStompSessionRevalidationTask revalidationTask = mock(AuthoritativeStompSessionRevalidationTask.class);

        StompSecurityChannelInterceptor interceptor = new StompSecurityChannelInterceptor(
                projectSecurity, executionRepo, null, revalidationTask);
        MessageChannel ch = mock(MessageChannel.class);

        UUID userId = UUID.randomUUID();
        SecurityUser devAdmin = buildSecurityUser(userId, UserStatus.ACTIVE, Set.of(PlatformRole.ROLE_DEV_ADMIN));
        UsernamePasswordAuthenticationToken devAdminAuth = buildAuth(devAdmin, Set.of(PlatformRole.ROLE_DEV_ADMIN));

        SecurityUser regularUser = buildSecurityUser(UUID.randomUUID(), UserStatus.ACTIVE, Set.of(PlatformRole.ROLE_USER));
        UsernamePasswordAuthenticationToken regularAuth = buildAuth(regularUser, Set.of(PlatformRole.ROLE_USER));

        // Admin topic: allowed for ROLE_DEV_ADMIN + registers session; denied for ROLE_USER
        interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/admin/logs", "adm-sess", devAdminAuth), ch);
        verify(revalidationTask).registerSession("adm-sess", userId, devAdmin.getUsername());
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/admin/logs", "usr-sess", regularAuth), ch));

        // Project topic: delegates to ProjectSecurityService (even for ROLE_DEV_ADMIN — no bypass)
        when(projectSecurity.hasPermission("proj-A", ProjectPermission.PROJECT_READ)).thenReturn(true);
        when(projectSecurity.hasPermission("proj-B", ProjectPermission.PROJECT_READ)).thenReturn(false);

        assertNotNull(interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/project/proj-A/updates", "s1", regularAuth), ch));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/project/proj-B/updates", "s1", devAdminAuth), ch));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/project/../updates", "s1", regularAuth), ch));

        // Execution topic: resolves owning project and checks EXECUTION_READ
        when(executionRepo.findProjectIdById("exec-1")).thenReturn(Optional.of("proj-A"));
        when(executionRepo.findProjectIdById("exec-2")).thenReturn(Optional.of("proj-B"));
        when(executionRepo.findProjectIdById("exec-missing")).thenReturn(Optional.empty());
        when(projectSecurity.hasPermission("proj-A", ProjectPermission.EXECUTION_READ)).thenReturn(true);
        when(projectSecurity.hasPermission("proj-B", ProjectPermission.EXECUTION_READ)).thenReturn(false);

        assertNotNull(interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/executions/exec-1", "s1", regularAuth), ch));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/executions/exec-2", "s1", regularAuth), ch));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/executions/exec-missing", "s1", regularAuth), ch));

        // Service account spoofing ROLE_DEV_ADMIN cannot access /topic/admin/**
        ServiceAccountPrincipal sa = new ServiceAccountPrincipal(
                UUID.randomUUID(), "ci-bot", "proj-A", ProjectRole.VIEWER, Set.of("EXECUTION_READ"));
        UsernamePasswordAuthenticationToken saAuth = new UsernamePasswordAuthenticationToken(
                sa, null, List.of(new SimpleGrantedAuthority("ROLE_DEV_ADMIN")));
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/admin/health", "sa-sess", saAuth), ch));

        // Unknown topic fails closed
        assertThrows(AccessDeniedException.class, () ->
                interceptor.preSend(buildStompMessage(StompCommand.SUBSCRIBE, "/topic/unknown/foo", "s1", devAdminAuth), ch));

        SecurityContextHolder.clearContext();
    }

    // -------------------------------------------------------------------------
    // 3. Session & CSRF Cookie Security Tests
    // -------------------------------------------------------------------------
    @Test
    void cookiePolicyEmitsConsistentDevAndProdAttributesAcrossCreationAndLogout() {
        BrowserCookiePolicy prodPolicy = new BrowserCookiePolicy(true, "lax");
        String csrfSetCookie = prodPolicy.buildCsrfCookie("tok-123").toString();
        assertTrue(csrfSetCookie.contains("XSRF-TOKEN=tok-123"));
        assertTrue(csrfSetCookie.contains("Path=/"));
        assertTrue(csrfSetCookie.contains("Secure"));
        assertTrue(csrfSetCookie.contains("SameSite=Lax"));
        assertFalse(csrfSetCookie.contains("HttpOnly"));

        // AuthController emits Secure & SameSite=Lax on XSRF-TOKEN in prod
        AuthenticationService authService = mock(AuthenticationService.class);
        AuthController controller = new AuthController(authService, null, prodPolicy);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute("_csrf", new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "csrf-abc"));
        MockHttpServletResponse res = new MockHttpServletResponse();

        controller.getCsrfToken(req, res);
        List<String> csrfHeaders = res.getHeaders(HttpHeaders.SET_COOKIE);
        assertEquals(1, csrfHeaders.size());
        assertTrue(csrfHeaders.get(0).contains("XSRF-TOKEN=csrf-abc"));
        assertTrue(csrfHeaders.get(0).contains("Secure"));
        assertTrue(csrfHeaders.get(0).contains("SameSite=Lax"));

        // AuthenticationService.logout expires both JSESSIONID and XSRF-TOKEN with matching flags
        AuthenticationService realAuth = new AuthenticationService(
                mock(UserJpaRepository.class),
                mock(SecurityAuditService.class),
                mock(PasswordEncoder.class),
                mock(LoginAttemptService.class),
                null, null, null, prodPolicy);
        MockHttpServletResponse logoutRes = new MockHttpServletResponse();
        realAuth.logout(new MockHttpServletRequest(), logoutRes);

        List<String> logoutCookies = logoutRes.getHeaders(HttpHeaders.SET_COOKIE);
        assertEquals(2, logoutCookies.size());
        assertTrue(logoutCookies.stream().anyMatch(h -> h.startsWith("JSESSIONID=") && h.contains("Max-Age=0") && h.contains("HttpOnly") && h.contains("Secure") && h.contains("SameSite=Lax")));
        assertTrue(logoutCookies.stream().anyMatch(h -> h.startsWith("XSRF-TOKEN=") && h.contains("Max-Age=0") && h.contains("Secure") && h.contains("SameSite=Lax") && !h.contains("HttpOnly")));

        // Dev policy omits Secure while keeping SameSite=Lax
        BrowserCookiePolicy devPolicy = new BrowserCookiePolicy(false, "lax");
        assertFalse(devPolicy.buildCsrfCookie("dev-tok").toString().contains("Secure"));
        assertTrue(devPolicy.buildCsrfCookie("dev-tok").toString().contains("SameSite=Lax"));
    }

    @Test
    void websocketHandshakeResolvesPrincipalFromHttpSessionWhenRequestPrincipalIsNull() {
        MockHttpServletRequest servletReq = new MockHttpServletRequest();
        org.springframework.security.core.context.SecurityContext secCtx =
                org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                "admin-user", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        secCtx.setAuthentication(auth);
        servletReq.getSession(true).setAttribute(
                org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                secCtx);

        org.springframework.http.server.ServletServerHttpRequest serverReq =
                new org.springframework.http.server.ServletServerHttpRequest(servletReq);

        java.security.Principal resolved = com.openautomate.config.WebSocketConfig.resolveHandshakePrincipal(serverReq);
        assertSame(auth, resolved);

        // Unauthenticated request without session returns null
        org.springframework.http.server.ServletServerHttpRequest anonReq =
                new org.springframework.http.server.ServletServerHttpRequest(new MockHttpServletRequest());
        assertNull(com.openautomate.config.WebSocketConfig.resolveHandshakePrincipal(anonReq));
    }
}
