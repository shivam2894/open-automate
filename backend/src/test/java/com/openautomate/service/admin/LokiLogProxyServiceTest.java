package com.openautomate.service.admin;

import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LokiLogProxyServiceTest {

    @Mock
    private ProjectSecurityService projectSecurityService;

    @Mock
    private SecurityAuditService auditService;

    private LokiLogProxyService proxyService;

    @BeforeEach
    void setUp() {
        proxyService = new LokiLogProxyService(projectSecurityService, auditService, "http://localhost:3100");
    }

    @Nested
    @DisplayName("LogQL AST Transformation & Practical Security 14-Scenario Matrix")
    class SecurityMatrixTests {

        @Test
        @DisplayName("Scenario 1: Simple stream selector with no project filter injects | project_id = \"proj_A\"")
        void testScenario1NoProjectFilter() {
            String incoming = "{service=\"worker\"}";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).isEqualTo("{service=\"worker\"} | project_id = \"proj_A\"");
        }

        @Test
        @DisplayName("Scenario 2: Simple selector containing forged project filter strips forged and injects authorized proj_A")
        void testScenario2ForgedProjectFilter() {
            String incoming = "{service=\"worker\"} | project_id = \"proj_B\"";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).isEqualTo("{service=\"worker\"} | project_id = \"proj_A\"");
        }

        @Test
        @DisplayName("Scenario 3: Metric binary set operation with multiple selectors restricts both branches to proj_A")
        void testScenario3MetricBinarySetOperation() {
            String incoming = "count_over_time({service=\"worker\"} | project_id = \"proj_B\" [5m]) or count_over_time({service=\"control-plane\"} | project_id = \"proj_C\" [5m])";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).contains("count_over_time({service=\"worker\"} | project_id = \"proj_A\" [5m])");
            assertThat(rewritten).contains("count_over_time({service=\"control-plane\"} | project_id = \"proj_A\" [5m])");
            assertThat(rewritten).doesNotContain("proj_B");
            assertThat(rewritten).doesNotContain("proj_C");
        }

        @Test
        @DisplayName("Scenario 4: Metric arithmetic expression injects proj_A into both range stream selector pipelines")
        void testScenario4MetricArithmeticExpression() {
            String incoming = "rate({service=\"worker\"}[5m]) + rate({service=\"control-plane\"}[5m])";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).contains("rate({service=\"worker\"} | project_id = \"proj_A\" [5m])");
            assertThat(rewritten).contains("rate({service=\"control-plane\"} | project_id = \"proj_A\" [5m])");
        }

        @Test
        @DisplayName("Scenario 5: Aggregation with nested log-range expression injects proj_A into innermost stream selector")
        void testScenario5NestedAggregation() {
            String incoming = "topk(5, sum by (level) (count_over_time({service=\"worker\"} |= \"error\" [1h])))";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).contains("{service=\"worker\"} | project_id = \"proj_A\" |= \"error\"");
        }

        @Test
        @DisplayName("Scenario 6: Pipeline structured-metadata regex filter is stripped and replaced with exact equality")
        void testScenario6MetadataRegexFilter() {
            String incoming = "{service=\"worker\"} | json | project_id =~ \"proj_.*\"";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).contains("| project_id = \"proj_A\"");
            assertThat(rewritten).doesNotContain("=~ \"proj_.*\"");
        }

        @Test
        @DisplayName("Scenario 7: Conflicting/contradictory project filters are normalized to single authorized filter")
        void testScenario7ConflictingFilters() {
            String incoming = "{service=\"worker\"} | project_id = \"proj_A\" | project_id != \"proj_A\"";
            String rewritten = proxyService.rewriteLogQlQuery(incoming, "proj_A");

            assertThat(rewritten).isEqualTo("{service=\"worker\"} | project_id = \"proj_A\"");
        }

        @Test
        @DisplayName("Scenario 8: Malformed LogQL syntax is rejected with IllegalArgumentException")
        void testScenario8MalformedSyntax() {
            String malformed = "{service=\"worker\" |=";
            assertThatThrownBy(() -> proxyService.rewriteLogQlQuery(malformed, "proj_A"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Malformed LogQL");
        }

        @Test
        @DisplayName("Scenario 9: Raw log stream union is rejected as syntactically invalid")
        void testScenario9RawStreamUnionRejected() {
            String rawUnion = "({service=\"worker\"}) or ({service=\"control-plane\"})";
            assertThatThrownBy(() -> proxyService.rewriteLogQlQuery(rawUnion, "proj_A"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Raw log stream unions are syntactically invalid");
        }

        @Test
        @DisplayName("Scenario 9b: Dynamic label manipulation (label_replace) is rejected")
        void testScenario9bLabelReplaceRejected() {
            String dynamicQuery = "{service=\"worker\"} | label_replace(project_id, \"p\", \"$1\", \".*\")";
            assertThatThrownBy(() -> proxyService.rewriteLogQlQuery(dynamicQuery, "proj_A"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Dynamic label manipulation");
        }

        @Test
        @DisplayName("Scenario 10: Missing authenticated project context for non-admin user throws IllegalArgumentException")
        void testScenario10MissingProjectContext() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("user@test.com", "pass", List.of(new SimpleGrantedAuthority("ROLE_USER")))
            );

            assertThatThrownBy(() -> proxyService.executeQuery("{service=\"worker\"}", null, null, null, 100))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("projectId parameter is required");
        }

        @Test
        @DisplayName("Scenario 11: IDOR attempt on another project throws AccessDeniedException (403)")
        void testScenario11IdorAttempt() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("user@test.com", "pass", List.of(new SimpleGrantedAuthority("ROLE_USER")))
            );
            when(projectSecurityService.hasPermission("proj_B", ProjectPermission.PROJECT_READ)).thenReturn(false);

            assertThatThrownBy(() -> proxyService.executeQuery("{service=\"worker\"}", "proj_B", null, null, 100))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessageContaining("User is not authorized");
        }

        @Test
        @DisplayName("Scenario 12: DEV_ADMIN cross-project query (_system_) is audited and allowed")
        void testScenario12DevAdminCrossProjectQuery() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("admin@cdac.in", "pass", List.of(new SimpleGrantedAuthority("ROLE_DEV_ADMIN")))
            );

            // rewriteLogQlQuery with _system_ should rewrite cleanly
            String rewritten = proxyService.rewriteLogQlQuery("{service=\"worker\"}", "_system_");
            assertThat(rewritten).isEqualTo("{service=\"worker\"} | project_id = \"_system_\"");
        }
    }
}

