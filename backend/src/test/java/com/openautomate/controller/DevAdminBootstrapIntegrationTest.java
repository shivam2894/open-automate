package com.openautomate.controller;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.PlatformBootstrapStateJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.base-dir=target/test-devadmin-bootstrap",
        "openautomate.logging.dir=target/test-devadmin-bootstrap/logs",
        "openautomate.redis.enabled=false",
        "openautomate.messaging.enabled=false",
        "openautomate.security.trusted-proxy-ip=127.0.0.1",
        "openautomate.dev-admin.bootstrap.secret=test-bootstrap-secret-at-least-24-chars-long"
})
class DevAdminBootstrapIntegrationTest {

    private static final String BOOTSTRAP_SECRET = "test-bootstrap-secret-at-least-24-chars-long";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PlatformBootstrapStateJpaRepository bootstrapRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private UserPlatformRoleJpaRepository roleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    @BeforeEach
    void resetCleanBootstrapState() {
        tx = new TransactionTemplate(transactionManager);
        tx.execute(status -> {
            jdbcTemplate.update("DELETE FROM dev_admin_transfer_history");
            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            jdbcTemplate.update("""
                    INSERT INTO platform_bootstrap_state (id, is_bootstrapped, dev_admin_user_id, bootstrap_token_hash, token_status, created_at)
                    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, NULL, NULL, 'UNPROVISIONED', clock_timestamp())
                    ON CONFLICT (id) DO UPDATE SET
                        is_bootstrapped = FALSE,
                        dev_admin_user_id = NULL,
                        bootstrap_token_hash = NULL,
                        token_status = 'UNPROVISIONED',
                        token_issued_at = NULL,
                        bootstrapped_at = NULL
                    """);
            return null;
        });
    }

    @Test
    @DisplayName("Secret-gated bootstrap rejects wrong secret, provisions single DEV_ADMIN once, rejects replay, and authenticates /verify-dev-admin")
    void testSecretGatedBootstrapAndGrafanaAuthSubrequest() throws Exception {
        String email = "devadmin-secret@openautomate.test";
        userRepository.findByEmailIgnoreCase(email).ifPresent(userRepository::delete);

        String payload = """
                {
                  "email": "devadmin-secret@openautomate.test",
                  "password": "StrongDevAdminPassword!123",
                  "fullName": "Primary Platform Owner"
                }
                """;

        // 1. Invalid bootstrap secret -> 403 Forbidden
        mockMvc.perform(post("/api/v1/auth/bootstrap-dev-admin")
                        .header("X-OpenAutomate-Bootstrap-Secret", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        // 2. Valid secret -> 201 Created and commits GLOBAL_PLATFORM_STATE
        mockMvc.perform(post("/api/v1/auth/bootstrap-dev-admin")
                        .header("X-OpenAutomate-Bootstrap-Secret", BOOTSTRAP_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email));

        PlatformBootstrapStateEntity state = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID)
                .orElseThrow();
        assertThat(state.isBootstrapped()).isTrue();
        assertThat(state.getTokenStatus()).isEqualTo("CONSUMED");
        UserEntity devAdmin = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(state.getDevAdminUserId()).isEqualTo(devAdmin.getId());
        assertThat(roleRepository.existsByUserIdAndRole(devAdmin.getId(), PlatformRole.ROLE_DEV_ADMIN)).isTrue();

        // 3. Second bootstrap attempt fails closed -> 409 Conflict
        mockMvc.perform(post("/api/v1/auth/bootstrap-dev-admin")
                        .header("X-OpenAutomate-Bootstrap-Secret", BOOTSTRAP_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "second@openautomate.test",
                                  "password": "StrongDevAdminPassword!456"
                                }
                                """))
                .andExpect(status().isConflict());

        // 4. Login via /api/v1/auth/login and verify /api/v1/auth/verify-dev-admin headers
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "devadmin-secret@openautomate.test",
                                  "password": "StrongDevAdminPassword!123"
                                }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/api/v1/auth/verify-dev-admin")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Auth-User", "devadmin-secretopenautomate.test"))
                .andExpect(header().string("X-Auth-Role", "Editor"));
    }

    @AfterEach
    void tearDownBootstrapState() {
        resetCleanBootstrapState();
    }
}

