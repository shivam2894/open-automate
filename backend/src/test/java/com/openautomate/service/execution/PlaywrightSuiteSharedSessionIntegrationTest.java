package com.openautomate.service.execution;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.dto.suite.TestSuiteResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=false"
})
class PlaywrightSuiteSharedSessionIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private com.openautomate.repository.entity.UserEntity suiteUser;

    @org.junit.jupiter.api.BeforeEach
    void setUpSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.setStrategyName(
                org.springframework.security.core.context.SecurityContextHolder.MODE_INHERITABLETHREADLOCAL);
        if (!userRepository.existsByEmailIgnoreCase("suite@shared.test")) {
            suiteUser = new com.openautomate.repository.entity.UserEntity("suite@shared.test", "hash", "Suite User");
            suiteUser = userRepository.saveAndFlush(suiteUser);
        } else {
            suiteUser = userRepository.findByEmailIgnoreCase("suite@shared.test").get();
        }

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        suiteUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void ensureAuthContext() {
        if (org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() == null && suiteUser != null) {
            org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                    new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                            suiteUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
        }
    }

    @AfterEach
    void cleanUpTestProjects() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        org.springframework.security.core.context.SecurityContextHolder.setStrategyName(
                org.springframework.security.core.context.SecurityContextHolder.MODE_THREADLOCAL);
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        // /login endpoint
        localServer.createContext("/login", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.getResponseHeaders().add("Set-Cookie", "auth_token=super_secret_session_token; Path=/; HttpOnly");
                    exchange.getResponseHeaders().add("Location", "/dashboard");
                    exchange.sendResponseHeaders(303, -1);
                    exchange.close();
                } else {
                    String html = """
                            <!DOCTYPE html>
                            <html>
                            <head><title>Login</title></head>
                            <body>
                              <h1>Please Sign In</h1>
                              <form method="POST" action="/login">
                                <label for="username">Username</label>
                                <input type="text" id="username" name="username" />
                                <label for="password">Password</label>
                                <input type="password" id="password" name="password" />
                                <button type="submit" id="btn-login">Login</button>
                              </form>
                            </body>
                            </html>
                            """;
                    byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                }
            }
        });

        // /dashboard endpoint
        localServer.createContext("/dashboard", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
                boolean authenticated = cookieHeader != null && cookieHeader.contains("auth_token=super_secret_session_token");

                if (!authenticated) {
                    String html = "<html><body><h1 id=\"unauthorized\">Unauthorized</h1></body></html>";
                    byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(401, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                    return;
                }

                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Dashboard</title></head>
                        <body>
                          <h1 id="dashboard-title">Dashboard</h1>
                          <div id="auth-status">Authenticated</div>
                          <button id="add-to-cart-btn" onclick="addItem()">Add Item</button>
                          <div id="cart-count">0</div>
                          <a id="cart-link" href="/cart">Go to Cart</a>
                          <script>
                            let count = 0;
                            function addItem() {
                              count++;
                              document.getElementById('cart-count').innerText = '' + count;
                            }
                          </script>
                        </body>
                        </html>
                        """;
                byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        // /cart endpoint
        localServer.createContext("/cart", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
                boolean authenticated = cookieHeader != null && cookieHeader.contains("auth_token=super_secret_session_token");

                if (!authenticated) {
                    String html = "<html><body><h1 id=\"cart-error\">Access Denied</h1></body></html>";
                    byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(403, bytes.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                    return;
                }

                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Cart</title></head>
                        <body>
                          <h1 id="cart-title">Your Cart</h1>
                          <div id="cart-items">1 item in cart</div>
                        </body>
                        </html>
                        """;
                byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        localServer.start();
        localServerPort = localServer.getAddress().getPort();
    }

    @AfterAll
    static void stopLocalServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    private String createStandardTestProject() {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "SuiteSharedSessionProject_" + System.nanoTime(),
                "Integration test for shared suite browser session",
                ProjectType.WEB,
                null
        ));
        createdProjectIds.add(project.getId());
        return project.getId();
    }

    private Map<String, TestObjectResponse> createCommonTestObjects(String projectId) {
        TestObjectResponse uObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "username_input", "Username Input", "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#username", 1, true, false))
        ));

        TestObjectResponse pObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "password_input", "Password Input", "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#password", 1, true, false))
        ));

        TestObjectResponse lObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "login_btn", "Login Button", "BUTTON",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#btn-login", 1, true, false))
        ));

        TestObjectResponse dtObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "dashboard_title", "Dashboard Title", "HEADING",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#dashboard-title", 1, true, false))
        ));

        TestObjectResponse asObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "auth_status", "Auth Status", "LABEL",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#auth-status", 1, true, false))
        ));

        TestObjectResponse acObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "add_cart_btn", "Add Cart Button", "BUTTON",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#add-to-cart-btn", 1, true, false))
        ));

        TestObjectResponse ccObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "cart_count", "Cart Count", "LABEL",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#cart-count", 1, true, false))
        ));

        TestObjectResponse clObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "cart_link", "Cart Link", "LINK",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#cart-link", 1, true, false))
        ));

        TestObjectResponse ctObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "cart_title", "Cart Title", "HEADING",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#cart-title", 1, true, false))
        ));

        return Map.of(
                "username", uObj,
                "password", pObj,
                "loginBtn", lObj,
                "dashboardTitle", dtObj,
                "authStatus", asObj,
                "addCartBtn", acObj,
                "cartCount", ccObj,
                "cartLink", clObj,
                "cartTitle", ctObj
        );
    }

    @Test
    void testSharedSessionPreservesAuthAndPageStateAcrossTestCases() {
        String projectId = createStandardTestProject();
        Map<String, TestObjectResponse> objs = createCommonTestObjects(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";

        // TC 1: Log in
        TestCaseResponse tc1 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC1_Login",
                "Logs into application and verifies dashboard",
                List.of("auth"),
                List.of(
                        new ActionNode("s-1", "Open login URL", ActionType.OPEN_URL, null, Map.of("url", loginUrl)),
                        new ActionNode("s-2", "Enter username", ActionType.SET_TEXT, objs.get("username").getId(), Map.of("text", "standard_user")),
                        new ActionNode("s-3", "Enter password", ActionType.SET_TEXT, objs.get("password").getId(), Map.of("text", "secret_pass")),
                        new ActionNode("s-4", "Click login button", ActionType.CLICK, objs.get("loginBtn").getId(), Map.of()),
                        new ActionNode("s-5", "Verify dashboard title visible", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("dashboardTitle").getId(), Map.of()),
                        new ActionNode("s-6", "Verify auth status text", ActionType.VERIFY_TEXT, objs.get("authStatus").getId(), Map.of("expectedText", "Authenticated"))
                )
        ));

        // TC 2: Continuation WITHOUT initial OPEN_URL - directly interact on already-open dashboard
        TestCaseResponse tc2 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC2_Cart",
                "Adds item and navigates to cart using shared session",
                List.of("cart"),
                List.of(
                        new ActionNode("s-7", "Click add to cart", ActionType.CLICK, objs.get("addCartBtn").getId(), Map.of()),
                        new ActionNode("s-8", "Verify cart count is 1", ActionType.VERIFY_TEXT, objs.get("cartCount").getId(), Map.of("expectedText", "1")),
                        new ActionNode("s-9", "Click cart link", ActionType.CLICK, objs.get("cartLink").getId(), Map.of()),
                        new ActionNode("s-10", "Verify cart title visible", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("cartTitle").getId(), Map.of())
                )
        ));

        // Create Test Suite in SHARED_SESSION mode
        TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Shared_Auth_Suite",
                "Suite that preserves browser state between login and cart",
                List.of("integration"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(tc1.getId(), tc2.getId())
        ));
        assertThat(suite.getBrowserMode()).isEqualTo(SuiteBrowserMode.SHARED_SESSION);

        // Execute Suite
        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);
        assertThat(initial.getBrowserMode()).isEqualTo(SuiteBrowserMode.SHARED_SESSION);

        // Wait for sequential completion
        await().atMost(25, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(res.getPassedCount()).isEqualTo(2);
            assertThat(res.getFailedCount()).isEqualTo(0);
            assertThat(res.getTestCaseResults()).hasSize(2);
            assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(res.getBrowserMode()).isEqualTo(SuiteBrowserMode.SHARED_SESSION);
        });
    }

    @Test
    void testIsolatedModeDoesNotLeakAuthenticationBetweenTestCases() {
        String projectId = createStandardTestProject();
        Map<String, TestObjectResponse> objs = createCommonTestObjects(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";
        String cartUrl = "http://127.0.0.1:" + localServerPort + "/cart";

        // TC 1: Log in
        TestCaseResponse tc1 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC1_Isolated_Login",
                "Logs into application and finishes",
                List.of("isolated"),
                List.of(
                        new ActionNode("s-1", "Open login URL", ActionType.OPEN_URL, null, Map.of("url", loginUrl)),
                        new ActionNode("s-2", "Enter username", ActionType.SET_TEXT, objs.get("username").getId(), Map.of("text", "standard_user")),
                        new ActionNode("s-3", "Enter password", ActionType.SET_TEXT, objs.get("password").getId(), Map.of("text", "secret_pass")),
                        new ActionNode("s-4", "Click login button", ActionType.CLICK, objs.get("loginBtn").getId(), Map.of()),
                        new ActionNode("s-5", "Verify dashboard title visible", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("dashboardTitle").getId(), Map.of())
                )
        ));

        // TC 2: Attempts to navigate directly to /cart in fresh isolated session without re-logging in
        // Since isolated session has clean cookies, /cart returns 403 Access Denied, so VERIFY_ELEMENT_VISIBLE obj_cart_title fails
        TestCaseResponse tc2 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC2_Isolated_Cart",
                "Attempts to access cart directly without session",
                List.of("isolated"),
                List.of(
                        new ActionNode("s-6", "Navigate to cart", ActionType.OPEN_URL, null, Map.of("url", cartUrl)),
                        new ActionNode("s-7", "Verify cart title (should fail because unauthorized)", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("cartTitle").getId(), Map.of())
                )
        ));

        // Create Test Suite in ISOLATED mode
        TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Isolated_Suite",
                "Suite running test cases with isolated browser contexts",
                List.of("isolated"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                List.of(tc1.getId(), tc2.getId())
        ));
        assertThat(suite.getBrowserMode()).isEqualTo(SuiteBrowserMode.ISOLATED);

        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);

        await().atMost(25, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(res.getPassedCount()).isEqualTo(1);
            assertThat(res.getFailedCount()).isEqualTo(1);
            assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            // TC 2 fails because authentication was NOT leaked to the second isolated test case
            assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.FAILED);
        });
    }

    @Test
    void testSharedSessionStopOnFailureStopsSubsequentTestsAndCleansUp() {
        String projectId = createStandardTestProject();
        Map<String, TestObjectResponse> objs = createCommonTestObjects(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";

        // TC 1: Passes
        TestCaseResponse tc1 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC1_Pass",
                "Passes login page check",
                List.of(),
                List.of(
                        new ActionNode("s-1", "Open login URL", ActionType.OPEN_URL, null, Map.of("url", loginUrl)),
                        new ActionNode("s-2", "Verify login button visible", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("loginBtn").getId(), Map.of())
                )
        ));

        // TC 2: Fails
        TestCaseResponse tc2 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC2_Fail",
                "Fails on bad assertion",
                List.of(),
                List.of(
                        new ActionNode("s-3", "Verify wrong button text", ActionType.VERIFY_TEXT, objs.get("loginBtn").getId(), Map.of("expectedText", "NonExistentButtonLabel"))
                )
        ));

        // TC 3: Should be NOT_RUN
        TestCaseResponse tc3 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC3_NotRun",
                "Should not run",
                List.of(),
                List.of(
                        new ActionNode("s-4", "Click button", ActionType.CLICK, objs.get("loginBtn").getId(), Map.of())
                )
        ));

        TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Shared_Stop_Suite",
                "Stops on failure in shared session mode",
                List.of(),
                FailurePolicy.STOP_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(tc1.getId(), tc2.getId(), tc3.getId())
        ));

        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);

        await().atMost(25, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(res.getPassedCount()).isEqualTo(1);
            assertThat(res.getFailedCount()).isEqualTo(1);
            assertThat(res.getNotRunCount()).isEqualTo(1);
            assertThat(res.getStopReason()).contains("STOP_ON_FAILURE");
            assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.FAILED);
            assertThat(res.getTestCaseResults().get(2).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
        });
    }

    @Test
    void testConcurrentSuitesMaintainIsolatedSharedSessions() {
        String projectId = createStandardTestProject();
        Map<String, TestObjectResponse> objs = createCommonTestObjects(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";

        TestCaseResponse tc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "TC_Concurrent",
                "Quick login verification",
                List.of(),
                List.of(
                        new ActionNode("s-1", "Open login URL", ActionType.OPEN_URL, null, Map.of("url", loginUrl)),
                        new ActionNode("s-2", "Verify button visible", ActionType.VERIFY_ELEMENT_VISIBLE, objs.get("loginBtn").getId(), Map.of())
                )
        ));

        TestSuiteResponse suite1 = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Concurrent_Suite_1",
                "First concurrent suite",
                List.of(),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(tc.getId())
        ));

        TestSuiteResponse suite2 = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Concurrent_Suite_2",
                "Second concurrent suite",
                List.of(),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(tc.getId())
        ));

        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);

        SuiteExecutionResponse exec1 = suiteExecutionService.startSuiteExecution(projectId, suite1.getId(), startReq);
        SuiteExecutionResponse exec2 = suiteExecutionService.startSuiteExecution(projectId, suite2.getId(), startReq);

        await().atMost(35, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse r1 = suiteExecutionService.getExecution(projectId, exec1.getSuiteExecutionId());
            SuiteExecutionResponse r2 = suiteExecutionService.getExecution(projectId, exec2.getSuiteExecutionId());
            assertThat(r1.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(r2.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
        });
    }
}
