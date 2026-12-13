package com.openautomate.controller;

import com.openautomate.config.SecurityConfig;
import com.openautomate.dto.localagent.LocalAgentRegisterRequest;
import com.openautomate.dto.localagent.LocalAgentRegisterResponse;
import com.openautomate.dto.localagent.LocalAgentSessionRequest;
import com.openautomate.dto.localagent.LocalAgentSessionResponse;
import com.openautomate.dto.localagent.PairingTokenResponse;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.*;
import com.openautomate.service.localagent.LocalAgentAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = LocalAgentController.class)
@Import({SecurityConfig.class, LocalAgentAuthenticationFilter.class})
class LocalAgentControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LocalAgentAuthService localAgentAuthService;

    private SecurityUser mockUser() {
        UserEntity u = new UserEntity();
        u.setId(UUID.randomUUID());
        u.setEmail("user@example.com");
        u.setFullName("Test User");
        u.setPasswordHash("hash");
        u.setStatus(UserStatus.ACTIVE);
        u.setPlatformRoles(Set.of());
        return new SecurityUser(u);
    }

    @Test
    void pairingToken_requiresSecurityUserAndCsrf_rejectsServiceAccountAndAgent() throws Exception {
        mockMvc.perform(post("/api/v1/local-agents/pairing-tokens").with(csrf()))
                .andExpect(status().isUnauthorized());

        ServiceAccountPrincipal sa = new ServiceAccountPrincipal(UUID.randomUUID(), "sa", "proj-1", ProjectRole.MAINTAINER, Set.of());
        var saAuth = new UsernamePasswordAuthenticationToken(sa, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        mockMvc.perform(post("/api/v1/local-agents/pairing-tokens").with(authentication(saAuth)).with(csrf()))
                .andExpect(status().isForbidden());

        SecurityUser user = mockUser();
        var userAuth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        when(localAgentAuthService.generatePairingToken(eq(user.getId()), eq(user.getEmail()), any()))
                .thenReturn(new PairingTokenResponse("oap_test", "2026-12-13T00:00:00Z", 300));

        mockMvc.perform(post("/api/v1/local-agents/pairing-tokens").with(authentication(userAuth)).with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pairingCode").value("oap_test"));
    }

    @Test
    void register_permitsUnauthenticatedPairingCodeRequest() throws Exception {
        LocalAgentRegisterResponse resp = new LocalAgentRegisterResponse();
        resp.setWorkerId("pc-1");
        resp.setAgentCredential("oat_pa_123");
        when(localAgentAuthService.registerAgent(any(LocalAgentRegisterRequest.class))).thenReturn(resp);

        mockMvc.perform(post("/api/v1/local-agents/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"pairingCode":"oap_123","workerId":"pc-1","workerIncarnationId":"inc-1",
                                 "agentVersion":"1.0.0","protocolVersion":"1","os":"macOS","arch":"x64"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workerId").value("pc-1"));
    }

    @Test
    void sessionAndRuntimeRoutes_enforceRolePersonalAgentIsolation() throws Exception {
        // Missing bearer -> 401
        mockMvc.perform(post("/api/v1/local-agents/auth/session")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"pc-1\",\"workerIncarnationId\":\"inc-1\",\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"1\",\"os\":\"macOS\",\"arch\":\"x64\"}"))
                .andExpect(status().isUnauthorized());

        // Grid worker role on /auth/session -> 403
        GridWorkerPrincipal grid = new GridWorkerPrincipal("gw-1", "inc-1", "SESSION");
        mockMvc.perform(post("/api/v1/local-agents/auth/session")
                        .with(authentication(new GridWorkerAuthenticationToken(grid)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"pc-1\",\"workerIncarnationId\":\"inc-1\",\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"1\",\"os\":\"macOS\",\"arch\":\"x64\"}"))
                .andExpect(status().isForbidden());

        // Valid oat_pa_ credential -> 200
        LocalAgentPrincipal pa = new LocalAgentPrincipal("pc-1", null, UUID.randomUUID(), "AGENT_CREDENTIAL");
        when(localAgentAuthService.authenticateLongLivedCredential(eq("oat_pa_good"), any()))
                .thenReturn(new LocalAgentAuthenticationToken(pa));
        LocalAgentSessionResponse sessResp = new LocalAgentSessionResponse();
        sessResp.setSessionToken("owk_sess_new");
        when(localAgentAuthService.establishSession(eq(pa), any(LocalAgentSessionRequest.class)))
                .thenReturn(sessResp);

        mockMvc.perform(post("/api/v1/local-agents/auth/session")
                        .header("Authorization", "Bearer oat_pa_good")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workerId\":\"pc-1\",\"workerIncarnationId\":\"inc-1\",\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"1\",\"os\":\"macOS\",\"arch\":\"x64\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionToken").value("owk_sess_new"));

        // Invalid session on runtime route -> 401
        when(localAgentAuthService.authenticateSessionToken(eq("owk_sess_bad"), any(), any()))
                .thenThrow(new BadCredentialsException("Invalid session"));
        mockMvc.perform(post("/api/v1/local-agents/runtime/pc-1/heartbeat")
                        .header("Authorization", "Bearer owk_sess_bad"))
                .andExpect(status().isUnauthorized());

        // Personal agent credential on Grid route -> 403
        mockMvc.perform(post("/api/v1/grid/workers/register")
                        .header("Authorization", "Bearer oat_pa_good"))
                .andExpect(status().isForbidden());
    }
}
