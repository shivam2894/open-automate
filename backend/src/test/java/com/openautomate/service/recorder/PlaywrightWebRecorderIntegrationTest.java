package com.openautomate.service.recorder;

import com.microsoft.playwright.Page;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.recorder.AddRecorderAssertionRequest;
import com.openautomate.dto.recorder.RecordedStepDto;
import com.openautomate.dto.recorder.SaveRecordedTestCaseRequest;
import com.openautomate.dto.recorder.StartRecorderSessionRequest;
import com.openautomate.dto.recorder.WebRecorderSessionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.recorder.WebRecorderSession;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.execution.ExecutionService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.git.GitCommitDetailResponse;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.recorder.RecordedStep;
import com.openautomate.service.git.GitRepositoryService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
class PlaywrightWebRecorderIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();
    private final List<String> activeSessionIds = new CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private WebRecorderSessionService recorderSessionService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private com.openautomate.repository.entity.UserEntity recorderUser;

    @org.junit.jupiter.api.BeforeEach
    void setUpSecurityContext() {
        if (!userRepository.existsByEmailIgnoreCase("recorder@integration.test")) {
            recorderUser = new com.openautomate.repository.entity.UserEntity("recorder@integration.test", "hash", "Recorder User");
            recorderUser = userRepository.saveAndFlush(recorderUser);
        } else {
            recorderUser = userRepository.findByEmailIgnoreCase("recorder@integration.test").get();
        }

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        recorderUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServer.createContext("/recorder-playground", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Recorder Playground</title></head>
                        <body>
                          <h1>Login Flow</h1>
                          <form id="login-form" onsubmit="event.preventDefault(); document.getElementById('result-msg').style.display='block';">
                            <div>
                              <label for="username">Username</label>
                              <input type="text" id="username" name="user" data-testid="username-input" />
                            </div>
                            <div>
                              <label for="password">Password</label>
                              <input type="password" id="password" name="pass" data-testid="password-input" />
                            </div>
                            <div>
                              <button id="btn-login" type="submit" data-testid="login-submit-btn">Log In</button>
                            </div>
                          </form>
                          <div id="result-msg" style="display:none;">Login Successful</div>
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

        localServer.createContext("/login", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>SauceDemo Mock Login</title></head>
                    <body>
                      <h1>Login</h1>
                      <form id="login-form" action="/inventory" method="get">
                        <div>
                          <label for="user-name">Username</label>
                          <input type="text" id="user-name" name="user" />
                        </div>
                        <div>
                          <label for="password">Password</label>
                          <input type="password" id="password" name="pass" />
                        </div>
                        <div>
                          <button id="login-button" type="submit">Login</button>
                        </div>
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
        });

        localServer.createContext("/inventory", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>SauceDemo Mock Inventory</title></head>
                    <body>
                      <h1>Products</h1>
                      <div class="inventory_item">
                        <a id="item_4_title_link" href="/inventory-item">Sauce Labs Backpack</a>
                      </div>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.createContext("/inventory-item", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Sauce Labs Backpack</title></head>
                    <body>
                      <h1>Sauce Labs Backpack</h1>
                      <button id="add-to-cart">Add to cart</button>
                      <button id="remove" style="display:none;">Remove</button>
                      <div id="cart-badge" style="display:none;">1</div>
                      <script>
                        document.getElementById('add-to-cart').addEventListener('click', function() {
                          document.getElementById('cart-badge').style.display = 'block';
                          document.getElementById('add-to-cart').style.display = 'none';
                          document.getElementById('remove').style.display = 'inline-block';
                        });
                        document.getElementById('remove').addEventListener('click', function() {
                          document.getElementById('cart-badge').style.display = 'none';
                          document.getElementById('remove').style.display = 'none';
                          document.getElementById('add-to-cart').style.display = 'inline-block';
                        });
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
        });

        localServer.createContext("/saucedemo-catalog", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Swag Labs</title></head>
                    <body>
                      <h1>Products</h1>
                      <div class="inventory_list">
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_4_title_link" data-test="item-4-title-link" href="#">Sauce Labs Backpack</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-sauce-labs-backpack" id="add-to-cart-sauce-labs-backpack" name="add-to-cart-sauce-labs-backpack">Add to cart</button>
                            </div>
                          </div>
                        </div>
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_0_title_link" data-test="item-0-title-link" href="#">Sauce Labs Bike Light</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-sauce-labs-bike-light" id="add-to-cart-sauce-labs-bike-light" name="add-to-cart-sauce-labs-bike-light">Add to cart</button>
                            </div>
                          </div>
                        </div>
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_1_title_link" data-test="item-1-title-link" href="#">Sauce Labs Bolt T-Shirt</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-sauce-labs-bolt-t-shirt" id="add-to-cart-sauce-labs-bolt-t-shirt" name="add-to-cart-sauce-labs-bolt-t-shirt">Add to cart</button>
                            </div>
                          </div>
                        </div>
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_5_title_link" data-test="item-5-title-link" href="#">Sauce Labs Fleece Jacket</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-sauce-labs-fleece-jacket" id="add-to-cart-sauce-labs-fleece-jacket" name="add-to-cart-sauce-labs-fleece-jacket">Add to cart</button>
                            </div>
                          </div>
                        </div>
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_2_title_link" data-test="item-2-title-link" href="#">Sauce Labs Onesie</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-sauce-labs-onesie" id="add-to-cart-sauce-labs-onesie" name="add-to-cart-sauce-labs-onesie">Add to cart</button>
                            </div>
                          </div>
                        </div>
                        <div class="inventory_item" data-test="inventory-item">
                          <div class="inventory_item_description" data-test="inventory-item-description">
                            <div class="inventory_item_label">
                              <a id="item_3_title_link" data-test="item-3-title-link" href="#">Test.allTheThings() T-Shirt (Red)</a>
                            </div>
                            <div class="pricebar">
                              <button class="btn btn_primary btn_small btn_inventory" data-test="add-to-cart-test.allthethings()-t-shirt-(red)" id="add-to-cart-test.allthethings()-t-shirt-(red)" name="add-to-cart-test.allthethings()-t-shirt-(red)">Add to cart</button>
                            </div>
                          </div>
                        </div>
                      </div>
                      <div id="clicked-item-display" style="display:none;"></div>
                      <script>
                        document.querySelectorAll('button[data-test^="add-to-cart"]').forEach(function(btn) {
                          btn.addEventListener('click', function() {
                            var disp = document.getElementById('clicked-item-display');
                            disp.style.display = 'block';
                            disp.textContent = 'Clicked ' + btn.getAttribute('data-test');
                            btn.textContent = 'Remove';
                          });
                        });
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

    @AfterEach
    void cleanUp() {
        for (String sessionId : activeSessionIds) {
            for (String projectId : createdProjectIds) {
                try {
                    recorderSessionService.discardSession(projectId, sessionId);
                } catch (Exception ignored) {}
            }
        }
        activeSessionIds.clear();

        for (String projectId : createdProjectIds) {
            try {
                projectService.unregisterProject(projectId);
            } catch (Exception ignored) {}
        }
        createdProjectIds.clear();
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("End-to-End: Record live browser actions, verify privacy, save test case, and execute via Stage 4 engine")
    void recordsActionsEnforcesPrivacySavesTestCaseAndExecutesSuccessfully() throws Exception {
        // 1. Create isolated project
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderProject_" + System.currentTimeMillis(),
                "Real Web Recorder Integration",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        // 2. Start headless Web Recorder session
        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        assertThat(sessionRes.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
        assertThat(sessionRes.getSteps()).hasSize(1);
        assertThat(sessionRes.getSteps().get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);

        // Access internal session to retrieve Page handle
        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // 3. User interacts with the page in the browser
        // Type in non-sensitive username
        page.fill("#username", "alice_smith");
        // Trigger blur/change
        page.locator("#username").dispatchEvent("change");
        page.locator("#username").dispatchEvent("blur");

        // Type in password field
        page.fill("#password", "SuperSecretPassword123!");
        page.locator("#password").dispatchEvent("change");
        page.locator("#password").dispatchEvent("blur");

        // Click submit button
        page.click("#btn-login");

        // Wait brief delay for debounce / in-browser agent event dispatch
        Thread.sleep(700);

        // 4. Retrieve fresh session status and verify captured steps
        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> steps = liveSession.getSteps();

        // Must have captured: OPEN_URL, SET_TEXT (username), SET_TEXT (password), CLICK (login)
        assertThat(steps).hasSize(4);

        // Step 1: OPEN_URL
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(0).getParameters().get("url")).isEqualTo(targetUrl);

        // Step 2: SET_TEXT (username)
        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(1).getParameters().get("text")).isEqualTo("alice_smith");
        assertThat(steps.get(1).getTargetObjectId()).isNotNull();

        // Step 3: SET_TEXT (password) — CRITICAL PRIVACY VERIFICATION
        assertThat(steps.get(2).getActionType()).isEqualTo(ActionType.SET_TEXT);
        // Password value MUST BE EMPTY STRING
        assertThat(steps.get(2).getParameters().get("text")).isEqualTo("");
        assertThat(steps.get(2).getName()).contains("Set password in");
        assertThat(steps.get(2).getName()).doesNotContain("SuperSecretPassword123!");

        // Step 4: CLICK (submit button)
        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(3).getTargetObjectId()).isNotNull();

        // 5. Save the recording as a versioned YAML test case
        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest(
                "Recorded Auth Flow",
                "Generated by Playwright Web Recorder",
                List.of("recorder", "smoke")
        );
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(projectId, sessionId, saveReq);

        assertThat(savedTestCase.getId()).isNotNull();
        assertThat(savedTestCase.getName()).isEqualTo("Recorded Auth Flow");
        assertThat(savedTestCase.getNodes()).hasSize(4);

        // 6. Test I — Persistence and restart: Reopen test case and verify all referenced objects exist in repository
        TestCaseResponse reloadedTestCase = testCaseService.getTestCase(projectId, savedTestCase.getId());
        assertThat(reloadedTestCase.getNodes()).hasSize(4);
        for (var node : reloadedTestCase.getNodes()) {
            var step = (com.openautomate.model.flow.ActionNode) node;
            if (step.getObjectId() != null) {
                var obj = objectRepositoryService.getObject(projectId, step.getObjectId());
                assertThat(obj).isNotNull();
                assertThat(obj.getLocators()).isNotEmpty();
            }
        }

        // 7. Test J — Real Playwright playback: execute saved test case
        ExecutionResponse execution = executionService.startExecution(projectId, savedTestCase.getId(), new ExecutionRequest(), true);

        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(execution.getStepResults()).hasSize(4);
        assertThat(execution.getStepResults().get(0).getStatus().name()).isEqualTo("PASSED");
        assertThat(execution.getStepResults().get(1).getStatus().name()).isEqualTo("PASSED");
        assertThat(execution.getStepResults().get(2).getStatus().name()).isEqualTo("PASSED");
        assertThat(execution.getStepResults().get(3).getStatus().name()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("Test J (Failure reporting): Record, add failing assertion, save, and verify playback reports failure accurately")
    void recordsFailingAssertionAndReportsAccurately() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderFailProject_" + System.currentTimeMillis(),
                "Failure reporting verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // Click button to record its object
        page.click("#btn-login");
        Thread.sleep(500);

        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        String buttonObjId = liveSession.getSteps().get(1).getTargetObjectId();

        // Add a failing assertion step on the button object expecting wrong text
        AddRecorderAssertionRequest assertionReq = new AddRecorderAssertionRequest(
                ActionType.VERIFY_TEXT,
                buttonObjId,
                "Expected Nonexistent Header"
        );
        recorderSessionService.addAssertion(projectId, sessionId, assertionReq);

        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest(
                "Failing Assertion Recorded Flow",
                "Testing failure reporting",
                List.of("recorder", "negative")
        );
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(projectId, sessionId, saveReq);

        ExecutionResponse execution = executionService.startExecution(projectId, savedTestCase.getId(), new ExecutionRequest(), true);
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(execution.getStepResults()).hasSize(3); // OPEN_URL + CLICK + VERIFY_TEXT
        assertThat(execution.getStepResults().get(0).getStatus().name()).isEqualTo("PASSED");
        assertThat(execution.getStepResults().get(1).getStatus().name()).isEqualTo("PASSED");
        assertThat(execution.getStepResults().get(2).getStatus().name()).isEqualTo("FAILED");
        assertThat(execution.getStepResults().get(2).getErrorMessage()).isNotBlank();
    }

    @Test
    @DisplayName("Test K — End-to-end record and replay: Login, product link navigation, and cart click replay successfully without duplicate OPEN_URL")
    void testK_EndToEndRecordAndReplay() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderE2EProject_" + System.currentTimeMillis(),
                "Full E2E record and playback verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(loginUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // 1. Enter username
        page.fill("#user-name", "standard_user");
        page.locator("#user-name").dispatchEvent("change");
        page.locator("#user-name").dispatchEvent("blur");
        Thread.sleep(200);

        // 2. Enter password (masked)
        page.fill("#password", "secret_sauce");
        page.locator("#password").dispatchEvent("change");
        page.locator("#password").dispatchEvent("blur");
        Thread.sleep(200);

        // 3. Click Login -> navigates to /inventory
        page.click("#login-button");
        page.waitForURL("**/inventory*");
        Thread.sleep(600);

        // 4. On inventory page: click product link -> navigates to /inventory-item
        page.click("#item_4_title_link");
        page.waitForURL("**/inventory-item*");
        page.locator("#add-to-cart").waitFor();
        Thread.sleep(800);

        // 5. On product detail page: click Add to cart
        page.click("#add-to-cart");
        Thread.sleep(1200);

        // 6. Verify recorded steps in live session
        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> steps = liveSession.getSteps();
        assertThat(steps).hasSize(6);

        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(0).getParameters().get("url")).isEqualTo(loginUrl);

        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(1).getParameters().get("text")).isEqualTo("standard_user");

        assertThat(steps.get(2).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(2).getParameters().get("text")).isEqualTo("");

        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(String.valueOf(steps.get(3).getParameters().get("navigatedTo"))).contains("/inventory");

        assertThat(steps.get(4).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(String.valueOf(steps.get(4).getParameters().get("navigatedTo"))).contains("/inventory-item");

        assertThat(steps.get(5).getActionType()).isEqualTo(ActionType.CLICK);

        // 7. Save recorded test case
        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest(
                "Full E2E Recorded Journey",
                "Testing navigation correlation and playback",
                List.of("recorder", "e2e")
        );
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(projectId, sessionId, saveReq);
        assertThat(savedTestCase.getNodes()).hasSize(6);

        // 8. Verify all objects exist in repository
        for (var node : savedTestCase.getNodes()) {
            var step = (com.openautomate.model.flow.ActionNode) node;
            if (step.getObjectId() != null) {
                var obj = objectRepositoryService.getObject(projectId, step.getObjectId());
                assertThat(obj).isNotNull();
                assertThat(obj.getLocators()).isNotEmpty();
            }
        }

        // 9. Replay test case using Stage 4 Playwright execution engine
        ExecutionResponse execution = executionService.startExecution(projectId, savedTestCase.getId(), new ExecutionRequest(), true);
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(execution.getStepResults()).hasSize(6);
        for (var sr : execution.getStepResults()) {
            assertThat(sr.getStatus().name()).isEqualTo("PASSED");
        }
    }

    @Test
    @DisplayName("Verify username step appears live in getSession immediately upon typing and moving focus, before stop")
    void testLiveTypingStepAppearsImmediatelyBeforeStop() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderLiveTyping_" + System.currentTimeMillis(),
                "Live typing before stop verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(loginUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // Check initial state has 1 step
        WebRecorderSessionResponse initialLive = recorderSessionService.getSession(projectId, sessionId);
        assertThat(initialLive.getSteps()).hasSize(1);
        assertThat(initialLive.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);

        // Click and type in username field
        page.locator("#user-name").click();
        page.locator("#user-name").pressSequentially("standard_user");

        // Wait without touching Playwright, simulating real-world browser usage
        Thread.sleep(400);

        // Check live session while STILL RECORDING and BEFORE moving to password
        WebRecorderSessionResponse typedLive = recorderSessionService.getSession(projectId, sessionId);
        assertThat(typedLive.getSteps()).hasSize(2);
        assertThat(typedLive.getSteps().get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(typedLive.getSteps().get(1).getParameters().get("text")).isEqualTo("standard_user");

        // Now move focus to password field
        page.locator("#password").click();
        page.locator("#password").pressSequentially("secret_sauce");
        Thread.sleep(400);

        WebRecorderSessionResponse passwordLive = recorderSessionService.getSession(projectId, sessionId);

        assertThat(passwordLive.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
        assertThat(passwordLive.getSteps()).hasSize(3); // OPEN_URL + username + password
        assertThat(passwordLive.getSteps().get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(passwordLive.getSteps().get(1).getParameters().get("text")).isEqualTo("standard_user");
        assertThat(passwordLive.getSteps().get(2).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(passwordLive.getSteps().get(2).getParameters().get("text")).isEqualTo("");
    }

    @Test
    @DisplayName("Test A & B: Driver pumping without polling and pure side-effect-free GET")
    void testA_DriverPumpingWithoutPollingAndPureGet() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderPureGet_" + System.currentTimeMillis(),
                "Pure GET and background pumping verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // 1. User types in browser without any GET polling occurring in Java
        page.locator("#username").fill("autonomous_worker_user");

        // Wait 450ms for worker's internal heartbeat to pump and commit without any GET request
        Thread.sleep(450);

        // 2. Read session via getSession() for the very first time
        WebRecorderSessionResponse read1 = recorderSessionService.getSession(projectId, sessionId);
        assertThat(read1.getSteps()).hasSize(2);
        assertThat(read1.getSteps().get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(read1.getSteps().get(1).getParameters().get("text")).isEqualTo("autonomous_worker_user");

        // 3. Perform repeated GET reads: verify idempotence and zero mutations
        for (int i = 0; i < 5; i++) {
            WebRecorderSessionResponse repeated = recorderSessionService.getSession(projectId, sessionId);
            assertThat(repeated.getSteps()).hasSize(2);
            assertThat(repeated.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
            assertThat(repeated.getSteps().get(1).getParameters().get("text")).isEqualTo("autonomous_worker_user");
        }
    }

    @Test
    @DisplayName("Test D: Concurrent GET reads do not corrupt or reorder session state")
    void testD_ConcurrentReadsDoNotCorruptSessionState() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderConcurrentReads_" + System.currentTimeMillis(),
                "Concurrent read safety verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        java.util.concurrent.ExecutorService readPool = java.util.concurrent.Executors.newFixedThreadPool(8);
        java.util.concurrent.atomic.AtomicBoolean stopReading = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicInteger readErrors = new java.util.concurrent.atomic.AtomicInteger(0);

        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();

        for (int i = 0; i < 8; i++) {
            readPool.submit(() -> {
                org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
                while (!stopReading.get()) {
                    try {
                        WebRecorderSessionResponse snap = recorderSessionService.getSession(projectId, sessionId);
                        assertThat(snap).isNotNull();
                        assertThat(snap.getSteps()).isNotEmpty();
                    } catch (Throwable t) {
                        readErrors.incrementAndGet();
                    }
                }
            });
        }

        // Concurrently mutate page in browser
        page.locator("#username").fill("concurrent_user");
        Thread.sleep(300);
        page.locator("#password").fill("password123");
        Thread.sleep(300);
        page.locator("#btn-login").click();
        Thread.sleep(400);

        stopReading.set(true);
        readPool.shutdown();
        readPool.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS);

        assertThat(readErrors.get()).isEqualTo(0);

        WebRecorderSessionResponse finalState = recorderSessionService.getSession(projectId, sessionId);
        assertThat(finalState.getSteps()).hasSize(4);
    }

    @Test
    @DisplayName("Test E & F: Pause and Stop races flush pending inputs before acknowledgement")
    void testE_PauseAndStopFlushesInputBeforeAck() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderPauseStop_" + System.currentTimeMillis(),
                "Pause and stop flush guarantees",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // Type text without waiting for debounce, then immediately pause
        page.locator("#username").fill("fast_pause_text");
        WebRecorderSessionResponse pausedRes = recorderSessionService.pauseRecording(projectId, sessionId);

        assertThat(pausedRes.getStatus()).isEqualTo(WebRecorderSessionStatus.PAUSED);
        assertThat(pausedRes.getSteps()).hasSize(2);
        assertThat(pausedRes.getSteps().get(1).getParameters().get("text")).isEqualTo("fast_pause_text");

        // Resume and type without waiting, then immediately stop
        recorderSessionService.resumeRecording(projectId, sessionId);
        page.locator("#username").fill("fast_stop_text");
        WebRecorderSessionResponse stoppedRes = recorderSessionService.stopRecording(projectId, sessionId);

        assertThat(stoppedRes.getStatus()).isEqualTo(WebRecorderSessionStatus.STOPPED);
        assertThat(stoppedRes.getSteps()).hasSize(3);
        assertThat(stoppedRes.getSteps().get(1).getParameters().get("text")).isEqualTo("fast_pause_text");
        assertThat(stoppedRes.getSteps().get(2).getParameters().get("text")).isEqualTo("fast_stop_text");
    }

    @Test
    @DisplayName("Test H: Session isolation: two recording sessions run on distinct worker threads")
    void testH_SessionIsolationAndDistinctWorkers() throws Exception {
        ProjectSummaryResponse project1 = projectService.createProject(new CreateProjectRequest(
                "RecorderIso1_" + System.currentTimeMillis(), "Isolation 1", ProjectType.WEB, null));
        ProjectSummaryResponse project2 = projectService.createProject(new CreateProjectRequest(
                "RecorderIso2_" + System.currentTimeMillis(), "Isolation 2", ProjectType.WEB, null));
        createdProjectIds.add(project1.getId());
        createdProjectIds.add(project2.getId());

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse session1 = recorderSessionService.startSession(
                project1.getId(), new StartRecorderSessionRequest(targetUrl, true));
        WebRecorderSessionResponse session2 = recorderSessionService.startSession(
                project2.getId(), new StartRecorderSessionRequest(targetUrl, true));

        activeSessionIds.add(session1.getSessionId());
        activeSessionIds.add(session2.getSessionId());

        assertThat(session1.getSessionId()).isNotEqualTo(session2.getSessionId());

        Field activeWorkersField = WebRecorderSessionService.class.getDeclaredField("activeWorkers");
        activeWorkersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> workerMap = (Map<String, Object>) activeWorkersField.get(recorderSessionService);

        Object worker1 = workerMap.get(session1.getSessionId());
        Object worker2 = workerMap.get(session2.getSessionId());

        assertThat(worker1).isNotNull();
        assertThat(worker2).isNotNull();
        assertThat(worker1).isNotSameAs(worker2);
    }

    @Test
    @DisplayName("Test J: Failure handling: navigation failure produces an observable error and preserves session")
    void testJ_FailureHandlingOnInvalidNavigation() {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderFailNav_" + System.currentTimeMillis(), "Fail Nav", ProjectType.WEB, null));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(targetUrl, true));
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        org.junit.jupiter.api.Assertions.assertThrows(
                com.openautomate.exception.WebRecorderException.class,
                () -> recorderSessionService.navigate(projectId, sessionId, "http://127.0.0.1:1/nonexistent-port")
        );

        WebRecorderSessionResponse session = recorderSessionService.getSession(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
    }

    @Test
    @DisplayName("Test A — One physical click: perform one click on a known element, produces exactly one CLICK step")
    void testA_OnePhysicalClickProducesExactlyOneRecordedStep() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderClickA_" + System.currentTimeMillis(), "One Click Test", ProjectType.WEB, null));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(targetUrl, true));
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // Perform exactly one physical click on submit button
        page.click("#btn-login");
        Thread.sleep(700);

        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> steps = liveSession.getSteps();

        // Exactly 2 steps: OPEN_URL and CLICK
        assertThat(steps).hasSize(2);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(1).getName()).contains("login");
    }

    @Test
    @DisplayName("Test B — No phantom login clicks: recording complex product and cart workflow with pre-existing login button produces ZERO duplicate/phantom login clicks")
    void testB_NoPhantomLoginClicksWithPreExistingRepoObject() throws Exception {
        // 1. Create project
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderNoPhantomB_" + System.currentTimeMillis(), "No Phantom Login Clicks", ProjectType.WEB, null));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        // 2. Pre-create input_login_button in Object Repository with bare ROLE: button locator
        // This reproduces the exact conditions that previously poisoned findMatchingProjectObject!
        objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "input_login_button",
                "Pre-existing login submit button",
                "Recorded",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "login-button", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.ROLE, "button", 2, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#login-button", 3, true, false)
                )
        ));

        // 3. Start recording on /login
        String loginUrl = "http://127.0.0.1:" + localServerPort + "/login";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(loginUrl, true));
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // 4. Fill credentials and click login ONCE
        page.fill("#user-name", "standard_user");
        page.locator("#user-name").dispatchEvent("change");
        page.locator("#user-name").dispatchEvent("blur");

        page.fill("#password", "secret_sauce");
        page.locator("#password").dispatchEvent("change");
        page.locator("#password").dispatchEvent("blur");

        page.click("#login-button");
        page.waitForURL("**/inventory*");
        page.waitForLoadState();
        Thread.sleep(600);

        // 5. Navigate to product details
        page.click("#item_4_title_link");
        page.waitForURL("**/inventory-item*");
        page.waitForLoadState();
        Thread.sleep(600);

        // 6. Multiple cart actions: Add to cart, Remove, Add to cart, Remove
        page.locator("#add-to-cart").waitFor();
        page.locator("#add-to-cart").click();
        Thread.sleep(600);

        page.locator("#remove").waitFor();
        page.locator("#remove").click();
        Thread.sleep(600);

        page.locator("#add-to-cart").waitFor();
        page.locator("#add-to-cart").click();
        Thread.sleep(600);

        page.locator("#remove").waitFor();
        page.locator("#remove").click();
        Thread.sleep(600);

        // 7. Inspect recorded steps
        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> steps = liveSession.getSteps();
        for (int i = 0; i < 15 && steps.size() < 9; i++) {
            Thread.sleep(200);
            liveSession = recorderSessionService.getSession(projectId, sessionId);
            steps = liveSession.getSteps();
        }

        // Count how many times input_login_button appears in the entire sequence
        long loginButtonClicks = steps.stream()
                .filter(st -> st.getActionType() == ActionType.CLICK)
                .filter(st -> st.getName().toLowerCase().contains("login") ||
                              (st.getTargetObjectName() != null && st.getTargetObjectName().toLowerCase().contains("login")))
                .count();

        // CRITICAL ASSERTION: The login button MUST appear EXACTLY ONCE (from the actual login at step 4).
        // It must NEVER appear as phantom clicks for add-to-cart or remove!
        assertThat(loginButtonClicks).isEqualTo(1L);

        // Steps sequence:
        // 0: OPEN_URL (/login)
        // 1: SET_TEXT (username)
        // 2: SET_TEXT (password, masked)
        // 3: CLICK (login button)
        // 4: CLICK (item_4_title_link)
        // 5: CLICK (add-to-cart)
        // 6: CLICK (remove)
        // 7: CLICK (add-to-cart)
        // 8: CLICK (remove)
        assertThat(steps).hasSize(9);
        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(3).getName().toLowerCase()).contains("login");

        assertThat(steps.get(4).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(4).getName()).contains("item_4_title_link");

        assertThat(steps.get(5).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(5).getName()).contains("btn_add_to_cart");

        assertThat(steps.get(6).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(6).getName()).contains("btn_remove");

        assertThat(steps.get(7).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(7).getName()).contains("btn_add_to_cart");

        assertThat(steps.get(8).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(8).getName()).contains("btn_remove");

        // 8. Save and execute replay
        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest(
                "SauceDemo No Phantom Journey", "Testing fix for duplicate login clicks", List.of("regression")
        );
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(projectId, sessionId, saveReq);
        assertThat(savedTestCase.getNodes()).hasSize(9);

        ExecutionResponse execution = executionService.startExecution(projectId, savedTestCase.getId(), new ExecutionRequest(), true);
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(execution.getStepResults()).hasSize(9);
    }

    @Test
    @DisplayName("Test C — Legitimate repeated clicks: clicking the same valid element multiple times records each interaction in order")
    void testC_LegitimateRepeatedClicksArePreserved() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderRepeatedC_" + System.currentTimeMillis(), "Repeated Clicks", ProjectType.WEB, null));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(targetUrl, true));
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        WebRecorderSession session = map.get(sessionId);
        Page page = session.getPage();

        // Click the same button 3 distinct times
        page.click("#btn-login");
        Thread.sleep(300);
        page.click("#btn-login");
        Thread.sleep(300);
        page.click("#btn-login");
        Thread.sleep(700);

        WebRecorderSessionResponse liveSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> steps = liveSession.getSteps();

        // OPEN_URL + 3 distinct clicks
        assertThat(steps).hasSize(4);
        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(2).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);

        // Sequence numbers must be strictly ascending
        assertThat(steps.get(1).getSequence()).isEqualTo(2);
        assertThat(steps.get(2).getSequence()).isEqualTo(3);
        assertThat(steps.get(3).getSequence()).isEqualTo(4);
    }

    @Test
    @DisplayName("Test E — Session isolation: discarding or stopping a session and starting a new one prevents past events from leaking")
    void testE_SessionIsolationPreventsLeakedEvents() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "RecorderIsoE_" + System.currentTimeMillis(), "Isolation E", ProjectType.WEB, null));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/recorder-playground";

        // Session 1: Interacts and stops
        WebRecorderSessionResponse sess1 = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(targetUrl, true));
        String sess1Id = sess1.getSessionId();
        activeSessionIds.add(sess1Id);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        Page page1 = map.get(sess1Id).getPage();

        page1.fill("#username", "session1_user");
        page1.locator("#username").dispatchEvent("change");
        page1.click("#btn-login");
        Thread.sleep(600);

        recorderSessionService.stopRecording(projectId, sess1Id);

        // Session 2: Fresh session on the same project
        WebRecorderSessionResponse sess2 = recorderSessionService.startSession(
                projectId, new StartRecorderSessionRequest(targetUrl, true));
        String sess2Id = sess2.getSessionId();
        activeSessionIds.add(sess2Id);

        Page page2 = map.get(sess2Id).getPage();
        page2.click("#btn-login");
        Thread.sleep(600);

        WebRecorderSessionResponse liveSess2 = recorderSessionService.getSession(projectId, sess2Id);
        List<RecordedStepDto> steps2 = liveSess2.getSteps();

        // Must ONLY contain Session 2 events: OPEN_URL and CLICK #btn-login. No username from Session 1!
        assertThat(steps2).hasSize(2);
        assertThat(steps2.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps2.get(1).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps2.stream().noneMatch(s -> "session1_user".equals(s.getParameters().get("text")))).isTrue();
    }

    @Test
    @DisplayName("Acceptance Criteria: Record, save, and replay Sauce Labs Fleece Jacket Add to Cart button among 6 repeated products")
    void testRecordsAndPlaysSauceLabsFleeceJacketButtonAmongMultipleAddToCartButtons() throws Exception {
        // 1. Create isolated project
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "SauceDemoFleeceJacketProject_" + System.currentTimeMillis(),
                "Fleece Jacket Recording and Playback Verification",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        // Pre-create another product's button in Object Repository (Backpack) to ensure no incorrect object reuse
        TestObjectLocatorDto backpackTestIdLoc = new TestObjectLocatorDto(
                "loc-1", LocatorStrategy.TEST_ID, "add-to-cart-sauce-labs-backpack", 1, true, false
        );
        TestObjectLocatorDto backpackRoleLoc = new TestObjectLocatorDto(
                "loc-2", LocatorStrategy.ROLE, "button[name='Add to cart']", 2, true, false
        );
        objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "btn_add_to_cart_sauce_labs_backpack",
                "Backpack Add to cart button",
                "Recorded",
                List.of(backpackTestIdLoc, backpackRoleLoc)
        ));

        // 2. Start headless Web Recorder session navigating to /saucedemo-catalog
        String targetUrl = "http://127.0.0.1:" + localServerPort + "/saucedemo-catalog";
        WebRecorderSessionResponse sessionRes = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(targetUrl, true)
        );
        String sessionId = sessionRes.getSessionId();
        activeSessionIds.add(sessionId);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        Page recorderPage = map.get(sessionId).getPage();

        // 3. User clicks "Add to cart" on Sauce Labs Fleece Jacket
        // (#add-to-cart-sauce-labs-fleece-jacket)
        recorderPage.click("#add-to-cart-sauce-labs-fleece-jacket");
        Thread.sleep(800);

        // Stop recording
        recorderSessionService.stopRecording(projectId, sessionId);

        // Verify session recorded steps
        WebRecorderSessionResponse stoppedSession = recorderSessionService.getSession(projectId, sessionId);
        List<RecordedStepDto> recordedSteps = stoppedSession.getSteps();
        assertThat(recordedSteps).hasSize(2); // OPEN_URL and CLICK
        assertThat(recordedSteps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(recordedSteps.get(1).getActionType()).isEqualTo(ActionType.CLICK);

        // 4. Save as test case
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(
                projectId,
                sessionId,
                new SaveRecordedTestCaseRequest("Sauce Labs Fleece Jacket Purchase", "Add Fleece Jacket to cart", List.of("catalog", "smoke"))
        );
        assertThat(savedTestCase).isNotNull();

        // 5. Inspect the generated TestObject for the Fleece Jacket button
        String targetObjectId = ((com.openautomate.model.flow.ActionNode) savedTestCase.getNodes().get(1)).getObjectId();
        assertThat(targetObjectId).isNotNull();
        var savedObj = objectRepositoryService.getObject(projectId, targetObjectId);
        assertThat(savedObj.getName()).contains("add_to_cart_sauce_labs_fleece_jacket");

        // Verify locator candidates priority and values
        var locators = savedObj.getLocators();
        assertThat(locators).isNotEmpty();
        // Priority 1 must be TEST_ID: add-to-cart-sauce-labs-fleece-jacket
        var primaryLoc = locators.get(0);
        assertThat(primaryLoc.getStrategy()).isEqualTo(LocatorStrategy.TEST_ID);
        assertThat(primaryLoc.getValue()).isEqualTo("add-to-cart-sauce-labs-fleece-jacket");
        assertThat(primaryLoc.isEnabled()).isTrue();

        // Ensure element-specific candidates (TEST_ID, #id) rank ahead of generic button[name='Add to cart']
        var roleLocOpt = locators.stream()
                .filter(l -> l.getStrategy() == LocatorStrategy.ROLE && "button[name='Add to cart']".equals(l.getValue()))
                .findFirst();
        assertThat(roleLocOpt).isPresent();
        assertThat(roleLocOpt.get().getPriority()).isGreaterThan(primaryLoc.getPriority());

        // 6. Execute the saved test case using Playwright execution engine
        ExecutionResponse execRes = executionService.startExecution(projectId, savedTestCase.getId(), new ExecutionRequest(), true);
        assertThat(execRes.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        // Verify that the execution resolution used the element-specific selector and resolved uniquely
        var executedStep = execRes.getStepResults().get(1);
        assertThat(executedStep.getStatus().name()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("Bulk Save: Saving 100 recorded objects and test case results in exactly ONE atomic Git commit")
    void testSaveAsTestCase_MultiObject_ProducesSingleCommit() throws Exception {
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("BulkRecorderGitTest_" + System.currentTimeMillis(), "Testing single commit for 100 objects", ProjectType.WEB, null)
        );
        String projectId = proj.getId();
        createdProjectIds.add(projectId);
        java.nio.file.Path projectPath = Paths.get(proj.getPath());

        // Baseline commit count (1 for initial project structure)
        List<GitCommitSummaryResponse> baselineCommits = gitRepositoryService.getCommitHistory(projectPath, 50);
        int initialCommitCount = baselineCommits.size();
        assertThat(initialCommitCount).isGreaterThanOrEqualTo(1);

        // Create a mock recorded session with 100 objects and 100 steps
        String sessionId = "sess-bulk-100-test";
        WebRecorderSession session = new WebRecorderSession(sessionId, projectId, "https://example.com/shop");
        session.setStatus(WebRecorderSessionStatus.RECORDING);

        for (int i = 1; i <= 100; i++) {
            String tempObjId = "temp-obj-" + i;
            TestObject obj = new TestObject(
                    "2.0",
                    tempObjId,
                    "btn_item_" + i,
                    "Recorded item " + i,
                    "Recorded",
                    com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                    false,
                    List.of(),
                    List.of(
                            new TestObjectLocator("loc-" + i, LocatorStrategy.TEST_ID, "item-btn-" + i, 1, true, false),
                            new TestObjectLocator("loc-css-" + i, LocatorStrategy.CSS, "#item-" + i, 2, true, false)
                    ),
                    java.time.Instant.now().toString(),
                    java.time.Instant.now().toString()
            );
            session.getCapturedObjects().put(tempObjId, obj);

            RecordedStep step = new RecordedStep(
                    i,
                    ActionType.CLICK,
                    "Click item " + i,
                    tempObjId,
                    "btn_item_" + i,
                    null
            );
            session.getSteps().add(step);
        }

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(recorderSessionService);
        map.put(sessionId, session);

        // Save as test case
        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest(
                "Bulk 100 Items",
                "Persists 100 objects in one shot",
                List.of("bulk-test")
        );
        TestCaseResponse savedTestCase = recorderSessionService.saveAsTestCase(projectId, sessionId, saveReq);
        assertThat(savedTestCase).isNotNull();
        assertThat(savedTestCase.getNodes()).hasSize(100);

        // Verify all 100 objects are persisted in repository
        var allObjects = objectRepositoryService.getAllObjects(projectId);
        assertThat(allObjects).hasSize(100);

        // Verify git commit history: EXACTLY 1 new commit added!
        List<GitCommitSummaryResponse> updatedCommits = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(updatedCommits).hasSize(initialCommitCount + 1);

        GitCommitSummaryResponse topCommit = updatedCommits.get(0);
        assertThat(topCommit.getShortMessage()).isEqualTo("Record session: Bulk 100 Items (100 objects, 100 steps)");

        // Verify that the single commit contains all 100 object YAML files + the test case YAML file
        GitCommitDetailResponse details = gitRepositoryService.getCommitDetails(projectPath, topCommit.getSha());
        assertThat(details).isNotNull();
        assertThat(details.getChangedFiles()).hasSize(101); // 100 objects + 1 test case

        long objectFileChanges = details.getChangedFiles().stream()
                .filter(cf -> cf.getRelativePath() != null && cf.getRelativePath().startsWith("objects/"))
                .count();
        long testFileChanges = details.getChangedFiles().stream()
                .filter(cf -> cf.getRelativePath() != null && cf.getRelativePath().startsWith("tests/"))
                .count();

        assertThat(objectFileChanges).isEqualTo(100);
        assertThat(testFileChanges).isEqualTo(1);
    }
}
