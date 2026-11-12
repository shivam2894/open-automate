package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.admin.CreateUserRequest;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.audit.AuditPageResponse;
import com.openautomate.dto.token.CreateApiTokenRequest;
import com.openautomate.dto.token.CreateApiTokenResponse;
import com.openautomate.dto.token.CreatePersonalTokenRequest;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ApiTokenJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.ServiceAccountJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.ServiceAccountEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class AdminAuditExplorerIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private UserJpaRepository userRepository;

        @Autowired
        private ProjectJpaRepository projectRepository;

        @Autowired
        private ProjectMembershipJpaRepository membershipRepository;

        @Autowired
        private ServiceAccountJpaRepository serviceAccountRepository;

        @Autowired
        private SecurityAuditEventJpaRepository auditRepository;

        @Autowired
        private ApiTokenJpaRepository tokenRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @Autowired
        private ProjectRegistryService projectRegistryService;

        @Autowired
        private PlatformTransactionManager transactionManager;

        @Autowired(required = false)
        @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
        private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

        private UserEntity adminUser;
        private UserEntity regularUser;

        @BeforeEach
        void setUp() {
                if (redisStateTemplate != null) {
                        var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
                        if (keys != null && !keys.isEmpty()) {
                                redisStateTemplate.delete(keys);
                        }
                }
                tokenRepository.deleteAll();
                serviceAccountRepository.deleteAll();
                projectRepository.deleteAll();
                membershipRepository.deleteAll();
                userRepository.deleteAll();
                projectRegistryService.clear();

                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        // Admin user
                        adminUser = new UserEntity("admin@openautomate.local", passwordEncoder.encode("Password123!"),
                                        "Admin User");
                        adminUser.addRole(PlatformRole.ROLE_ADMIN);
                        adminUser.addRole(PlatformRole.ROLE_USER);
                        adminUser.setStatus(UserStatus.ACTIVE);
                        adminUser = userRepository.save(adminUser);

                        // Regular user
                        regularUser = new UserEntity("user@openautomate.local", passwordEncoder.encode("Password123!"),
                                        "Regular User");
                        regularUser.addRole(PlatformRole.ROLE_USER);
                        regularUser.setStatus(UserStatus.ACTIVE);
                        regularUser = userRepository.save(regularUser);
                });
        }

        private MockHttpSession loginAs(String email, String password) throws Exception {
                LoginRequestDto req = new LoginRequestDto(email, password);
                MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isOk())
                                .andReturn();
                return (MockHttpSession) res.getRequest().getSession();
        }

        @Test
        @DisplayName("Audit: Unauthenticated access returns 401")
        void testUnauthenticatedAccessReturns401() throws Exception {
                mockMvc.perform(get("/api/v1/admin/audit-events"))
                                .andExpect(status().isUnauthorized());

                mockMvc.perform(get("/api/v1/admin/audit-events/export"))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Audit: Non-admin user session access is denied with 403")
        void testNonAdminAccessReturns403() throws Exception {
                MockHttpSession userSession = loginAs("user@openautomate.local", "Password123!");

                mockMvc.perform(get("/api/v1/admin/audit-events").session(userSession))
                                .andExpect(status().isForbidden());

                mockMvc.perform(get("/api/v1/admin/audit-events/export").session(userSession))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Audit: Admin PAT Bearer token is denied access to admin audit endpoints with 403 (Privilege De-escalation)")
        void testAdminPatCannotAccessAuditEndpoints() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                // Admin creates a personal token
                MvcResult tokenRes = mockMvc.perform(post("/api/v1/auth/tokens")
                                .session(adminSession)
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper
                                                .writeValueAsString(new CreatePersonalTokenRequest("Admin PAT", 30))))
                                .andExpect(status().isCreated())
                                .andReturn();

                String rawToken = objectMapper.readTree(tokenRes.getResponse().getContentAsString()).get("rawToken")
                                .asText();

                // Bearer token cannot access /api/v1/admin/audit-events
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .header("Authorization", "Bearer " + rawToken))
                                .andExpect(status().isForbidden());

                mockMvc.perform(get("/api/v1/admin/audit-events/export")
                                .header("Authorization", "Bearer " + rawToken))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Audit: Service Account Bearer token is denied access to admin audit endpoints with 403")
        void testServiceAccountTokenCannotAccessAuditEndpoints() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                // 1. Create a Project
                File dir = Files.createTempDirectory("oa-audit-sa-").toFile();
                dir.deleteOnExit();
                ProjectEntity project = new ProjectEntity(
                                "proj-sa-test",
                                "SA Test Project",
                                "Desc",
                                ProjectType.WEB,
                                dir.getAbsolutePath(),
                                Instant.now(),
                                Instant.now(),
                                adminUser.getId());
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        projectRepository.save(project);
                        membershipRepository.save(new ProjectMembershipEntity(project.getId(), adminUser.getId(),
                                        ProjectRole.OWNER));
                });

                // 2. Create Service Account
                ServiceAccountEntity sa = new ServiceAccountEntity(
                                project.getId(),
                                "CI Service Account",
                                "Automated runner",
                                "MAINTAINER",
                                "ACTIVE",
                                adminUser.getId());
                sa = serviceAccountRepository.saveAndFlush(sa);

                // 3. Issue Service Account Token
                CreateApiTokenRequest tokenReq = new CreateApiTokenRequest("SA Runner Token", 30, null);
                MvcResult tokenRes = mockMvc
                                .perform(post("/api/v1/projects/" + project.getId() + "/service-accounts/" + sa.getId()
                                                + "/tokens")
                                                .session(adminSession)
                                                .with(csrf())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(tokenReq)))
                                .andExpect(status().isCreated())
                                .andReturn();

                CreateApiTokenResponse tokenDto = objectMapper.readValue(tokenRes.getResponse().getContentAsString(),
                                CreateApiTokenResponse.class);
                assertThat(tokenDto.rawToken()).startsWith("oat_s_");

                // 4. Verify Bearer token is denied access to admin audit search and export
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .header("Authorization", "Bearer " + tokenDto.rawToken()))
                                .andExpect(status().isForbidden());

                mockMvc.perform(get("/api/v1/admin/audit-events/export")
                                .header("Authorization", "Bearer " + tokenDto.rawToken()))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Audit: Admin interactive session can query audit events with pagination")
        void testAdminCanSearchAuditEvents() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                Instant baseTime = Instant.parse("2030-01-01T12:00:00Z")
                                .plus(java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 3000), ChronoUnit.DAYS);
                SecurityAuditEventEntity event1 = new SecurityAuditEventEntity("LOGIN_SUCCESS", adminUser.getId(),
                                adminUser.getEmail(), "127.0.0.1", "Mozilla/5.0", null, "{\"msg\":\"ok\"}");
                event1.setCreatedAt(baseTime.minus(2, ChronoUnit.HOURS));
                SecurityAuditEventEntity event2 = new SecurityAuditEventEntity("PROJECT_CREATED", adminUser.getId(),
                                adminUser.getEmail(), "127.0.0.1", "Mozilla/5.0", "proj-alpha", "{\"name\":\"Alpha\"}");
                event2.setCreatedAt(baseTime.minus(1, ChronoUnit.HOURS));

                auditRepository.saveAll(List.of(event1, event2));

                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("from", baseTime.minus(3, ChronoUnit.HOURS).toString())
                                .param("to", baseTime.toString())
                                .param("page", "0")
                                .param("size", "10"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(2)))
                                .andExpect(jsonPath("$.content[0].eventType").value("PROJECT_CREATED"))
                                .andExpect(jsonPath("$.content[1].eventType").value("LOGIN_SUCCESS"))
                                .andExpect(jsonPath("$.totalElements").value(2))
                                .andExpect(jsonPath("$.page").value(0))
                                .andExpect(jsonPath("$.size").value(10))
                                .andExpect(jsonPath("$.last").value(true));
        }

        @Test
        @DisplayName("Audit: Half-open interval date filtering [from, to) works correctly")
        void testDateRangeHalfOpenInterval() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                Instant t0 = Instant.parse("2040-01-01T10:00:00Z")
                                .plus(java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 3000), ChronoUnit.DAYS);
                Instant t1 = t0.plus(1, ChronoUnit.HOURS);
                Instant t2 = t0.plus(2, ChronoUnit.HOURS);

                SecurityAuditEventEntity ev0 = new SecurityAuditEventEntity("EV0", null, null, null, null, null, null);
                ev0.setCreatedAt(t0);
                SecurityAuditEventEntity ev1 = new SecurityAuditEventEntity("EV1", null, null, null, null, null, null);
                ev1.setCreatedAt(t1);
                SecurityAuditEventEntity ev2 = new SecurityAuditEventEntity("EV2", null, null, null, null, null, null);
                ev2.setCreatedAt(t2);

                auditRepository.saveAll(List.of(ev0, ev1, ev2));

                // Range [t0, t2) should include ev0 and ev1, but exclude ev2
                // (half-open)
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("from", t0.toString())
                                .param("to", t2.toString()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(2)))
                                .andExpect(jsonPath("$.content[0].eventType").value("EV1"))
                                .andExpect(jsonPath("$.content[1].eventType").value("EV0"));
        }

        @Test
        @DisplayName("Audit: Invalid date range (from > to) returns 400 Bad Request")
        void testInvalidDateRangeReturns400() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("from", "2026-10-26T15:00:00Z")
                                .param("to", "2026-10-26T10:00:00Z"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.error").value("Bad Request"))
                                .andExpect(jsonPath("$.message").value(containsString("must be before or equal to")));
        }

        @Test
        @DisplayName("Audit: Actor filtering supports exact UUID and case-insensitive prefix search")
        void testActorFiltering() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");
                String suffix = UUID.randomUUID().toString().substring(0, 6);

                SecurityAuditEventEntity evAlice = new SecurityAuditEventEntity("AUTH_ALICE", regularUser.getId(),
                                "alice." + suffix + "@openautomate.local", "127.0.0.1", null, null, null);
                SecurityAuditEventEntity evBob = new SecurityAuditEventEntity("AUTH_BOB", adminUser.getId(),
                                "bob." + suffix + "@openautomate.local", "127.0.0.1", null, null, null);
                auditRepository.saveAll(List.of(evAlice, evBob));

                // 1. UUID exact search
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("actor", regularUser.getId().toString()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(1)))
                                .andExpect(jsonPath("$.content[0].eventType").value("AUTH_ALICE"));

                // 2. Case-insensitive prefix search
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("actor", "BOB." + suffix))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(1)))
                                .andExpect(jsonPath("$.content[0].eventType").value("AUTH_BOB"));

                // 3. Prefix search does not match non-prefix
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("actor", suffix))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(0)));
        }

        @Test
        @DisplayName("Audit: SQL wildcard characters in actor input are escaped")
        void testActorWildcardEscaping() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");
                String suffix = UUID.randomUUID().toString().substring(0, 6);

                SecurityAuditEventEntity evWild = new SecurityAuditEventEntity("WILDCARD_MATCH", null,
                                "user" + suffix + "%test@openautomate.local", "127.0.0.1", null, null, null);
                SecurityAuditEventEntity evOther = new SecurityAuditEventEntity("OTHER_MATCH", null,
                                "user" + suffix + "Xtest@openautomate.local", "127.0.0.1", null, null, null);
                auditRepository.saveAll(List.of(evWild, evOther));

                // Searching literally for "user<suffix>%" should match only evWild, not evOther
                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("actor", "user" + suffix + "%"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(1)))
                                .andExpect(jsonPath("$.content[0].eventType").value("WILDCARD_MATCH"));
        }

        @Test
        @DisplayName("Audit: Event type and project ID filtering work as expected")
        void testEventTypeAndProjectFiltering() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                String suffix = UUID.randomUUID().toString().substring(0, 8);
                String projGamma = "proj-gamma-" + suffix;
                String projDelta = "proj-delta-" + suffix;
                SecurityAuditEventEntity ev1 = new SecurityAuditEventEntity("PROJECT_EXPORTED", null, null, null, null,
                                projGamma, "{}");
                SecurityAuditEventEntity ev2 = new SecurityAuditEventEntity("PROJECT_DELETED", null, null, null, null,
                                projGamma, "{}");
                SecurityAuditEventEntity ev3 = new SecurityAuditEventEntity("PROJECT_EXPORTED", null, null, null, null,
                                projDelta, "{}");
                auditRepository.saveAll(List.of(ev1, ev2, ev3));

                mockMvc.perform(get("/api/v1/admin/audit-events")
                                .session(adminSession)
                                .param("eventType", "PROJECT_EXPORTED")
                                .param("projectId", projGamma))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content", hasSize(1)))
                                .andExpect(jsonPath("$.content[0].eventType").value("PROJECT_EXPORTED"))
                                .andExpect(jsonPath("$.content[0].projectId").value(projGamma));
        }

        @Test
        @DisplayName("Audit: CSV Export streams valid CSV with formula injection defense")
        void testCsvExportWithFormulaInjectionDefense() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                // Malicious values starting with =, +, -, @
                SecurityAuditEventEntity malicious1 = new SecurityAuditEventEntity(
                                "=cmd|' /C calc'!A0",
                                null,
                                "+malicious@openautomate.local",
                                "127.0.0.1",
                                "Mozilla/5.0",
                                "@danger-proj",
                                "{\"danger\":\"-payload\"}");
                SecurityAuditEventEntity benign = new SecurityAuditEventEntity(
                                "USER_LOGIN",
                                adminUser.getId(),
                                "admin@openautomate.local",
                                "10.0.0.1",
                                "curl/7.68.0",
                                "proj-100",
                                "{\"status\":\"success\"}");

                auditRepository.saveAll(List.of(malicious1, benign));

                MvcResult asyncResult = mockMvc.perform(get("/api/v1/admin/audit-events/export")
                                .session(adminSession))
                                .andExpect(request().asyncStarted())
                                .andReturn();

                MvcResult result = mockMvc.perform(asyncDispatch(asyncResult))
                                .andExpect(status().isOk())
                                .andExpect(header().string("Content-Disposition",
                                                startsWith("attachment; filename=\"audit-events-")))
                                .andExpect(header().string("Content-Type", startsWith("text/csv")))
                                .andExpect(header().string("X-Export-Limit", "10000"))
                                .andReturn();

                String csvOutput = result.getResponse().getContentAsString();
                assertThat(csvOutput).startsWith(
                                "id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details\n");

                // Malicious event type '=cmd...' MUST be sanitized with leading apostrophe
                assertThat(csvOutput).contains("\"'=cmd|' /C calc'!A0\"");

                // Malicious actor email '+malicious...' MUST be sanitized with leading
                // apostrophe
                assertThat(csvOutput).contains("\"'+malicious@openautomate.local\"");

                // Malicious project id '@danger-proj' MUST be sanitized with leading apostrophe
                assertThat(csvOutput).contains("\"'@danger-proj\"");

                // Benign record contains ordinary unquoted or properly escaped text
                assertThat(csvOutput).contains("USER_LOGIN");
                assertThat(csvOutput).contains("admin@openautomate.local");
        }

        @Test
        @DisplayName("Audit: Searching and exporting do not modify or delete existing audit events")
        void testAuditHistoryIntegrity() throws Exception {
                MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

                SecurityAuditEventEntity ev = new SecurityAuditEventEntity("PRESERVE_ME", null,
                                "test@openautomate.local", "127.0.0.1", null, null, "{\"immutable\":true}");
                auditRepository.save(ev);
                long initialCount = auditRepository.count();

                // Perform multiple queries and exports
                mockMvc.perform(get("/api/v1/admin/audit-events").session(adminSession)).andExpect(status().isOk());
                MvcResult exportAsync = mockMvc.perform(get("/api/v1/admin/audit-events/export").session(adminSession))
                                .andExpect(request().asyncStarted())
                                .andReturn();
                mockMvc.perform(asyncDispatch(exportAsync)).andExpect(status().isOk());

                // Count must remain exactly the same
                assertThat(auditRepository.count()).isEqualTo(initialCount);
                SecurityAuditEventEntity retrieved = auditRepository.findById(ev.getId()).orElseThrow();
                assertThat(retrieved.getEventType()).isEqualTo("PRESERVE_ME");
                assertThat(retrieved.getUserEmail()).isEqualTo("test@openautomate.local");
        }
}
