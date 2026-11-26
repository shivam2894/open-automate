package com.openautomate.service.execution;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.ProjectDetailsResponse;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
class PlaywrightBrowserExecutionIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final java.util.List<String> createdProjectIds = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private com.openautomate.repository.entity.UserEntity executionUser;

    @org.junit.jupiter.api.BeforeEach
    void setUpSecurityContext() {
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

    @org.junit.jupiter.api.AfterEach
    void cleanUpTestProjects() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?::uuid", id);
                jdbcTemplate.update("DELETE FROM projects WHERE id = ?::uuid", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServer.createContext("/test", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>OpenAutomate Test Sandbox</title></head>
                        <body>
                          <h1 id="title">Automation Playground</h1>
                          <label for="username">Username</label>
                          <input type="text" id="username" data-testid="username-input" placeholder="Type username..." />
                          <button id="btn-submit" data-testid="submit-btn" onclick="submitForm()">Submit</button>
                          <select id="country" data-testid="country-select" onchange="document.getElementById('status').innerText='Selected:'+this.value;">
                            <option value="us">United States</option>
                            <option value="ca">Canada</option>
                            <option value="mx">Mexico</option>
                          </select>
                          <input type="text" id="search-box" data-testid="search-box" onkeydown="if(event.key==='Enter') document.getElementById('status').innerText='Key:Enter:'+this.value;" />
                          <div id="status">Ready</div>
                          <script>
                            function submitForm() {
                              const v = document.getElementById('username').value;
                              document.getElementById('status').innerText = 'Submitted: ' + v;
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
        localServer.createContext("/saucedemo-fixture", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>SauceDemo Fixture</title></head>
                    <body>
                      <h1>Products</h1>
                      <div class="inventory_list">
                        <div class="inventory_item">
                          <a id="item_4_title_link" data-test="item-4-title-link" role="button" aria-label="View details for Sauce Labs Backpack" onclick="document.getElementById('clicked-product').innerText='backpack';">
                            <div class="inventory_item_name" data-test="inventory-item-name">Sauce Labs Backpack</div>
                          </a>
                        </div>
                        <div class="inventory_item">
                          <a id="item_0_title_link" data-test="item-0-title-link" role="button" aria-label="View details for Sauce Labs Bike Light" onclick="document.getElementById('clicked-product').innerText='bikelight';">
                            <div class="inventory_item_name" data-test="inventory-item-name">Sauce Labs Bike Light</div>
                          </a>
                        </div>
                      </div>
                      <div id="clicked-product">none</div>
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

    @Test
    void executesCompleteTestCaseAgainstLiveBrowser() {
        // 1. Create project in default workspace
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "PlaywrightLiveProject_" + System.currentTimeMillis(),
                "Testing real Chromium execution",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        // 2. Register Test Objects in Object Repository
        var inputObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "username_input",
                "Username text field",
                "INPUT",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "username-input", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "input#username", 2, true, false)
                )
        ));

        var buttonObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "submit_button",
                "Submit form button",
                "BUTTON",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "submit-btn", 1, true, false)
                )
        ));

        var statusObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "status_message",
                "Status notification area",
                "LABEL",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status", 1, true, false)
                )
        ));

        // 3. Create Test Case with all 7 supported action types
        String targetUrl = "http://127.0.0.1:" + localServerPort + "/test";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Full_Playwright_Verification",
                "Verifies open, fill, clear, click, and text assertions",
                List.of("integration", "playwright"),
                List.of(
                        new ActionNode("s-1", "Navigate to sandbox", ActionType.OPEN_URL, null, Map.of("url", targetUrl)),
                        new ActionNode("s-2", "Verify input is visible", ActionType.VERIFY_ELEMENT_VISIBLE, inputObj.getId(), Map.of()),
                        new ActionNode("s-3", "Enter draft text", ActionType.SET_TEXT, inputObj.getId(), Map.of("text", "To be cleared")),
                        new ActionNode("s-4", "Clear input field", ActionType.CLEAR_TEXT, inputObj.getId(), Map.of()),
                        new ActionNode("s-5", "Enter final username", ActionType.SET_TEXT, inputObj.getId(), Map.of("text", "OpenAutomate_Tester")),
                        new ActionNode("s-6", "Click submit button", ActionType.CLICK, buttonObj.getId(), Map.of()),
                        new ActionNode("s-7", "Verify status text contains", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "Submitted")),
                        new ActionNode("s-8", "Verify status exact match", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "Submitted: OpenAutomate_Tester", "comparisonMode", "EQUALS"))
                )
        ));

        // 4. Execute test case synchronously
        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        // 5. Verify results
        assertNotNull(response);
        assertEquals(ExecutionStatus.PASSED, response.getStatus(), "Execution should pass completely: " + response.getErrorMessage());
        assertEquals(8, response.getStepResults().size());

        // Verify each step succeeded
        for (var stepRes : response.getStepResults()) {
            assertEquals(StepExecutionStatus.PASSED, stepRes.getStatus(),
                    "Step " + stepRes.getStepIndex() + " (" + stepRes.getStepName() + ") should pass: " + stepRes.getErrorMessage());
            assertTrue(stepRes.getDurationMs() >= 0);
        }

        // Verify matched locator details recorded on interaction steps
        assertEquals(LocatorStrategy.TEST_ID, response.getStepResults().get(1).getMatchedLocatorStrategy());
        assertEquals("username-input", response.getStepResults().get(1).getMatchedLocatorValue());
        assertEquals(LocatorStrategy.TEST_ID, response.getStepResults().get(5).getMatchedLocatorStrategy());
        assertEquals("submit-btn", response.getStepResults().get(5).getMatchedLocatorValue());
        assertEquals(LocatorStrategy.CSS, response.getStepResults().get(6).getMatchedLocatorStrategy());
        assertEquals("#status", response.getStepResults().get(6).getMatchedLocatorValue());
    }

    @Test
    void recordsFailedStatusWhenAssertionFails() {
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "FailingProject_" + System.currentTimeMillis(),
                "Testing assertion failure handling",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var statusObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "status_box",
                "Status message",
                "LABEL",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status", 1, true, false))
        ));

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/test";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Failing_Assertion_Test",
                "Fails at step 2",
                List.of("negative"),
                List.of(
                        new ActionNode("s-1", "Navigate to page", ActionType.OPEN_URL, null, Map.of("url", targetUrl)),
                        new ActionNode("s-2", "Assert non-matching text", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "NonExistentValue", "comparisonMode", "EQUALS")),
                        new ActionNode("s-3", "Follow-up step should be skipped", ActionType.OPEN_URL, null, Map.of("url", targetUrl))
                )
        ));

        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        assertEquals(ExecutionStatus.FAILED, response.getStatus());
        assertEquals(Integer.valueOf(2), response.getFailedStepIndex());
        assertNotNull(response.getErrorMessage());
        assertTrue(response.getErrorMessage().contains("NonExistentValue"));

        assertEquals(3, response.getStepResults().size());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(0).getStatus());
        assertEquals(StepExecutionStatus.FAILED, response.getStepResults().get(1).getStatus());
        assertEquals(StepExecutionStatus.SKIPPED, response.getStepResults().get(2).getStatus());
    }

    @Test
    void dataTestAttributeResolvesWithTestIdStrategyAndSurvivesExecution() {
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "DataTestProject_" + System.currentTimeMillis(),
                "Testing data-test resolution via TEST_ID",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var backpackObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "link_item_4_title_link_1",
                "Backpack title link",
                "Recorded",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "item-4-title-link", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.TEXT, "Sauce Labs Backpack", 2, true, true),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#item_4_title_link", 3, true, false)
                )
        ));

        var clickedObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "clicked_product_div",
                "Product clicked indicator",
                "Status",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#clicked-product", 1, true, false))
        ));

        String fixtureUrl = "http://127.0.0.1:" + localServerPort + "/saucedemo-fixture";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Data_Test_Resolution_Test",
                "Clicks backpack with data-test and verifies indicator",
                List.of("regression"),
                List.of(
                        new ActionNode("s-1", "Navigate to fixture", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new ActionNode("s-2", "Click backpack link", ActionType.CLICK, backpackObj.getId(), Map.of()),
                        new ActionNode("s-3", "Verify clicked product indicator", ActionType.VERIFY_TEXT, clickedObj.getId(), Map.of("expectedText", "backpack", "comparisonMode", "EQUALS"))
                )
        ));

        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        assertEquals(ExecutionStatus.PASSED, response.getStatus());
        assertEquals(3, response.getStepResults().size());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(0).getStatus());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(1).getStatus());
        assertEquals(LocatorStrategy.TEST_ID, response.getStepResults().get(1).getMatchedLocatorStrategy());
        assertEquals("item-4-title-link", response.getStepResults().get(1).getMatchedLocatorValue());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(2).getStatus());
    }

    @Test
    void fallbackLocatorResolvesWhenPrimaryLocatorFails() {
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "FallbackProject_" + System.currentTimeMillis(),
                "Testing locator priority fallback",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var fallbackBackpackObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "link_item_4_title_link_fallback",
                "Backpack title link with failing primary locator",
                "Recorded",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#non-existent-broken-selector", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "item-4-title-link", 2, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.TEXT, "Sauce Labs Backpack", 3, true, true)
                )
        ));

        String fixtureUrl = "http://127.0.0.1:" + localServerPort + "/saucedemo-fixture";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Fallback_Locator_Test",
                "Falls back from broken selector to valid TEST_ID",
                List.of("regression"),
                List.of(
                        new ActionNode("s-1", "Navigate to fixture", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new ActionNode("s-2", "Click backpack link via fallback", ActionType.CLICK, fallbackBackpackObj.getId(), Map.of())
                )
        ));

        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        assertEquals(ExecutionStatus.PASSED, response.getStatus());
        assertEquals(2, response.getStepResults().size());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(1).getStatus());
        assertEquals(LocatorStrategy.TEST_ID, response.getStepResults().get(1).getMatchedLocatorStrategy());
    }

    @Test
    void distinctProductLinksResolveIndependently() {
        com.openautomate.dto.ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "DistinctProductsProject_" + System.currentTimeMillis(),
                "Testing independent product link resolution",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var bikeLightObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "link_item_0_title_link_1",
                "Bike Light title link",
                "Recorded",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "item-0-title-link", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.TEXT, "Sauce Labs Bike Light", 2, true, true)
                )
        ));

        var clickedObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "clicked_product_indicator",
                "Clicked product indicator",
                "Status",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#clicked-product", 1, true, false))
        ));

        String fixtureUrl = "http://127.0.0.1:" + localServerPort + "/saucedemo-fixture";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Distinct_Products_Test",
                "Clicks bike light and asserts bikelight was clicked",
                List.of("regression"),
                List.of(
                        new ActionNode("s-1", "Navigate to fixture", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new ActionNode("s-2", "Click bike light", ActionType.CLICK, bikeLightObj.getId(), Map.of()),
                        new ActionNode("s-3", "Verify bikelight clicked", ActionType.VERIFY_TEXT, clickedObj.getId(), Map.of("expectedText", "bikelight", "comparisonMode", "EQUALS"))
                )
        ));

        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        assertEquals(ExecutionStatus.PASSED, response.getStatus());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(1).getStatus());
        assertEquals(LocatorStrategy.TEST_ID, response.getStepResults().get(1).getMatchedLocatorStrategy());
        assertEquals("item-0-title-link", response.getStepResults().get(1).getMatchedLocatorValue());
        assertEquals(StepExecutionStatus.PASSED, response.getStepResults().get(2).getStatus());
    }

    @Test
    void executesSelectOptionAndPressKey() {
        var project = projectService.createProject(new CreateProjectRequest(
                "Exec_E5B_Project_" + System.currentTimeMillis(),
                "Testing SELECT_OPTION and PRESS_KEY",
                com.openautomate.model.ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var countryObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "select_country",
                "Country dropdown",
                "SELECT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "country-select", 1, true, false))
        ));

        var searchObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "input_search",
                "Search input box",
                "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "search-box", 1, true, false))
        ));

        var statusObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "status_box",
                "Status message",
                "LABEL",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status", 1, true, false))
        ));

        String targetUrl = "http://127.0.0.1:" + localServerPort + "/test";
        TestCaseResponse testCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "E5B_Execution_Verification",
                "Verifies select option by value, by label, and press key enter",
                List.of("e5b"),
                List.of(
                        new ActionNode("s-1", "Navigate to sandbox", ActionType.OPEN_URL, null, Map.of("url", targetUrl)),
                        new ActionNode("s-2", "Select Canada by Value", ActionType.SELECT_OPTION, countryObj.getId(), Map.of("optionValue", "ca")),
                        new ActionNode("s-3", "Verify status Selected:ca", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "Selected:ca", "comparisonMode", "EQUALS")),
                        new ActionNode("s-4", "Select Mexico by Label", ActionType.SELECT_OPTION, countryObj.getId(), Map.of("optionLabel", "Mexico")),
                        new ActionNode("s-5", "Verify status Selected:mx", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "Selected:mx", "comparisonMode", "EQUALS")),
                        new ActionNode("s-6", "Type in search box", ActionType.SET_TEXT, searchObj.getId(), Map.of("text", "MyQuery")),
                        new ActionNode("s-7", "Press Enter key", ActionType.PRESS_KEY, searchObj.getId(), Map.of("key", "Enter")),
                        new ActionNode("s-8", "Verify status Key:Enter:MyQuery", ActionType.VERIFY_TEXT, statusObj.getId(), Map.of("expectedText", "Key:Enter:MyQuery", "comparisonMode", "EQUALS"))
                )
        ));

        ExecutionResponse response = executionService.startExecution(
                projectId,
                testCase.getId(),
                new ExecutionRequest(true, 10000, 0),
                true
        );

        assertNotNull(response);
        assertEquals(ExecutionStatus.PASSED, response.getStatus(), "Execution should pass completely: " + response.getErrorMessage());
        assertEquals(8, response.getStepResults().size());
        for (var stepRes : response.getStepResults()) {
            assertEquals(StepExecutionStatus.PASSED, stepRes.getStatus(),
                    "Step " + stepRes.getStepIndex() + " (" + stepRes.getStepName() + ") failed: " + stepRes.getErrorMessage());
        }
    }
}
