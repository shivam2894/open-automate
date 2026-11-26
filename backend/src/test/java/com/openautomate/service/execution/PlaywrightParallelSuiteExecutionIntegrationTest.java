package com.openautomate.service.execution;

import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.service.*;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
class PlaywrightParallelSuiteExecutionIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private com.openautomate.repository.entity.UserEntity executionUser;

    @org.junit.jupiter.api.BeforeEach
    void setUpSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.setStrategyName(
                org.springframework.security.core.context.SecurityContextHolder.MODE_INHERITABLETHREADLOCAL);
        if (!userRepository.existsByEmailIgnoreCase("execution@integration.test")) {
            executionUser = new com.openautomate.repository.entity.UserEntity("execution@integration.test", "hash", "Execution User");
            executionUser = userRepository.saveAndFlush(executionUser);
        } else {
            executionUser = userRepository.findByEmailIgnoreCase("execution@integration.test").get();
        }

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        executionUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void ensureAuthContext() {
        if (org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() == null && executionUser != null) {
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                    new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                            executionUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
        }
    }

    @org.junit.jupiter.api.AfterEach
    void cleanUpSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @BeforeAll
    static void startHttpServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress(0), 0);
        localServerPort = localServer.getAddress().getPort();

        localServer.createContext("/page1", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = "<!DOCTYPE html><html><body><h1 id='header1'>Page 1 Alpha</h1></body></html>";
                byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        localServer.createContext("/page2", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = "<!DOCTYPE html><html><body><h1 id='header2'>Page 2 Beta</h1></body></html>";
                byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        localServer.start();
    }

    @AfterAll
    static void stopHttpServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    @Test
    void testLivePlaywrightParallelSuiteExecutionWithBrowserIsolation() {
        String projectName = "LiveParallelSuiteProject_" + System.currentTimeMillis();
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(
                new CreateProjectRequest(projectName, "Live parallel suite test", ProjectType.WEB, null)
        );
        String projectId = project.getId();

        try {
            // 1. Create Test Objects
            TestObjectResponse obj1 = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                    "header1",
                    "Page 1 Header",
                    "HEADING",
                    List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#header1", 1, true, false))
            ));

            TestObjectResponse obj2 = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                    "header2",
                    "Page 2 Header",
                    "HEADING",
                    List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#header2", 1, true, false))
            ));

            // 2. Create Test Cases
            String page1Url = "http://localhost:" + localServerPort + "/page1";
            TestCaseResponse tc1 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                    "TC_Page1",
                    "Test Page 1",
                    List.of("parallel"),
                    List.of(
                            new ActionNode("s1", "Open Page 1", ActionType.OPEN_URL, null, Map.of("url", page1Url)),
                            new ActionNode("s2", "Verify Text", ActionType.VERIFY_TEXT, obj1.getId(), Map.of("expectedText", "Page 1 Alpha", "comparisonMode", "EQUALS"))
                    )
            ));

            String page2Url = "http://localhost:" + localServerPort + "/page2";
            TestCaseResponse tc2 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                    "TC_Page2",
                    "Test Page 2",
                    List.of("parallel"),
                    List.of(
                            new ActionNode("s1", "Open Page 2", ActionType.OPEN_URL, null, Map.of("url", page2Url)),
                            new ActionNode("s2", "Verify Text", ActionType.VERIFY_TEXT, obj2.getId(), Map.of("expectedText", "Page 2 Beta", "comparisonMode", "EQUALS"))
                    )
            ));

            // 3. Create Suite with parallelWorkers = 2
            com.openautomate.dto.suite.CreateTestSuiteRequest suiteReq = new com.openautomate.dto.suite.CreateTestSuiteRequest(
                    "Parallel_Smoke_Suite",
                    "Smoke suite running in parallel",
                    List.of("smoke"),
                    FailurePolicy.CONTINUE_ON_FAILURE,
                    SuiteBrowserMode.ISOLATED,
                    2,
                    List.of(tc1.getId(), tc2.getId())
            );
            com.openautomate.dto.suite.TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, suiteReq);
            assertThat(suite.getParallelWorkers()).isEqualTo(2);

            // 4. Start Parallel Execution
            StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
            startReq.setHeadless(true);
            startReq.setParallelWorkers(2);

            SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);
            assertThat(initialResp.getStatus()).isEqualTo(SuiteExecutionStatus.RUNNING);
            assertThat(initialResp.getParallelWorkers()).isEqualTo(2);

            // 5. Await terminal status and verify live browser execution results
            await().atMost(30, TimeUnit.SECONDS).untilAsserted(() -> {
                ensureAuthContext();
                SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
                assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
                assertThat(res.getPassedCount()).isEqualTo(2);
                assertThat(res.getFailedCount()).isEqualTo(0);
                assertThat(res.getNotRunCount()).isEqualTo(0);
                assertThat(res.getTestCaseResults()).hasSize(2);
                assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
                assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            });

        } finally {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
                jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", projectId);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", projectId);
                jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", projectId);
                jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?::uuid", projectId);
                jdbcTemplate.update("DELETE FROM projects WHERE id = ?::uuid", projectId);
                projectService.unregisterProject(projectId);
            } catch (Exception ignored) {}
        }
    }
}
