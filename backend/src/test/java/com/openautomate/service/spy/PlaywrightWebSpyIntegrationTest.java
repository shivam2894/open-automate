package com.openautomate.service.spy;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.spy.*;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
class PlaywrightWebSpyIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();
    private final List<String> activeSessionIds = new CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private WebSpySessionService spySessionService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private com.openautomate.repository.entity.UserEntity spyUser;

    @BeforeEach
    void setUpSecurityContext() {
        if (!userRepository.existsByEmailIgnoreCase("spy@integration.test")) {
            spyUser = new com.openautomate.repository.entity.UserEntity("spy@integration.test", "hash", "Spy User");
            spyUser = userRepository.saveAndFlush(spyUser);
        } else {
            spyUser = userRepository.findByEmailIgnoreCase("spy@integration.test").get();
        }

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        spyUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServer.createContext("/spy-playground", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Web Spy Playground</title></head>
                        <body>
                          <h1 id="main-heading">Automation Inspection Portal</h1>
                          <div>
                            <label for="username-field">Username</label>
                            <input type="text" id="username-field" name="username" data-testid="username-input" placeholder="Type your username..." />
                          </div>
                          <div>
                            <button id="btn-submit" name="submit-action" data-testid="submit-btn" type="submit">Submit Details</button>
                          </div>
                          <div>
                            <img id="avatar-img" src="avatar.png" alt="User Profile Picture" />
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
            try {
                for (String projectId : createdProjectIds) {
                    try {
                        spySessionService.closeSession(projectId, sessionId);
                    } catch (Exception ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
        }
        activeSessionIds.clear();

        for (String projectId : createdProjectIds) {
            try {
                projectService.unregisterProject(projectId);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void launchesSessionInspectsElementGeneratesCandidatesAndSavesToObjectRepository() {
        // 1. Create isolated project
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest(
                "SpyIntegrationProject_" + System.currentTimeMillis(),
                "Testing real Web Spy session",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        // 2. Launch headless Web Spy session against local test server
        String targetUrl = "http://127.0.0.1:" + localServerPort + "/spy-playground";
        WebSpySessionResponse session = spySessionService.startSession(projectId, new StartWebSpySessionRequest(targetUrl, true));
        String sessionId = session.getSessionId();
        activeSessionIds.add(sessionId);

        assertNotNull(session);
        assertEquals(WebSpySessionStatus.ACTIVE, session.getStatus());
        assertEquals("Web Spy Playground", session.getPageTitle());
        assertTrue(session.isInspectModeActive());

        // 3. Programmatically select button element
        WebSpySessionResponse inspectResponse = spySessionService.selectElement(
                projectId,
                sessionId,
                new SelectElementRequest("button#btn-submit")
        );

        assertEquals(WebSpySessionStatus.ELEMENT_SELECTED, inspectResponse.getStatus());
        assertNotNull(inspectResponse.getSelectedElement());

        var el = inspectResponse.getSelectedElement();
        assertEquals("button", el.getTagName());
        assertEquals("btn-submit", el.getId());
        assertEquals("submit-btn", el.getTestId());
        assertEquals("Submit Details", el.getInnerText());
        assertTrue(el.isVisible());
        assertTrue(el.isEnabled());

        // 4. Verify candidate locators generated and validated
        List<com.openautomate.model.spy.LocatorCandidate> candidates = inspectResponse.getLocatorCandidates();
        assertNotNull(candidates);
        assertFalse(candidates.isEmpty());

        // TEST_ID candidate
        var testIdCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.TEST_ID)
                .findFirst()
                .orElse(null);
        assertNotNull(testIdCand);
        assertEquals("submit-btn", testIdCand.getValue());
        assertEquals(1, testIdCand.getMatchCount());
        assertTrue(testIdCand.isUnique());
        assertTrue(testIdCand.isValid());

        // ROLE candidate
        var roleCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.ROLE)
                .findFirst()
                .orElse(null);
        assertNotNull(roleCand);
        assertTrue(roleCand.getValue().contains("button"));
        assertEquals(1, roleCand.getMatchCount());
        assertTrue(roleCand.isUnique());

        // CSS candidate
        var cssCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.CSS)
                .findFirst()
                .orElse(null);
        assertNotNull(cssCand);
        assertTrue(cssCand.getValue().contains("#btn-submit"));
        assertEquals(1, cssCand.getMatchCount());
        assertTrue(cssCand.isUnique());

        // 5. Test live custom locator validation
        ValidateLocatorResponse valRes = spySessionService.validateCustomLocator(
                projectId,
                sessionId,
                new ValidateLocatorRequest(LocatorStrategy.CSS, "button[data-testid='submit-btn']", false)
        );
        assertEquals(1, valRes.getMatchCount());
        assertTrue(valRes.isUnique());
        assertTrue(valRes.isValid());

        // 6. Save inspected element directly to Object Repository
        TestObjectResponse savedObject = spySessionService.saveInspectedObject(
                projectId,
                sessionId,
                new SaveInspectedObjectRequest(
                        "Submit_Button",
                        "Main submission button",
                        "Form",
                        List.of(
                                new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "submit-btn", 1, true, false),
                                new TestObjectLocatorDto(null, LocatorStrategy.CSS, "button#btn-submit", 2, true, false)
                        )
                )
        );

        assertNotNull(savedObject);
        assertEquals("Submit_Button", savedObject.getName());
        assertEquals(2, savedObject.getLocators().size());

        // 7. Verify object is readable from ObjectRepositoryService
        var fetchedObj = objectRepositoryService.getObject(projectId, savedObject.getId());
        assertNotNull(fetchedObj);
        assertEquals("Submit_Button", fetchedObj.getName());
        assertEquals("Form", fetchedObj.getCategory());

        // 8. Close session
        spySessionService.closeSession(projectId, sessionId);
        activeSessionIds.remove(sessionId);
    }
}
