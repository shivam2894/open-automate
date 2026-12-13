package com.openautomate.service.spy;

import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.WaitUntilState;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.spy.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.WebSpyException;
import com.openautomate.exception.WebSpySessionNotFoundException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.model.spy.WebSpySession;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.logging.LoggingContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the lifecycle of isolated Web Spy inspection sessions, Chromium browser
 * contexts, in-page element inspection interception, and candidate locator generation.
 */
@Service
public class WebSpySessionService {

    private static final Logger log = LoggerFactory.getLogger(WebSpySessionService.class);
    private static final Duration IDLE_SESSION_TIMEOUT = Duration.ofMinutes(15);

    private final ProjectRegistryService projectRegistryService;
    private final NetworkSafetyValidator networkSafetyValidator;
    private final LocatorCandidateGenerator candidateGenerator;
    private final ObjectRepositoryService objectRepositoryService;
    private final PlaywrightLocatorResolver locatorResolver;
    private final ObjectMapper objectMapper;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    private final Map<String, WebSpySession> activeSessions = new ConcurrentHashMap<>();
    private final String spyAgentScript;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @org.springframework.beans.factory.annotation.Autowired
    public WebSpySessionService(ProjectRegistryService projectRegistryService,
                                NetworkSafetyValidator networkSafetyValidator,
                                LocatorCandidateGenerator candidateGenerator,
                                ObjectRepositoryService objectRepositoryService,
                                PlaywrightLocatorResolver locatorResolver,
                                ObjectMapper objectMapper,
                                com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService, "ProjectRegistryService must not be null");
        this.networkSafetyValidator = java.util.Objects.requireNonNull(networkSafetyValidator, "NetworkSafetyValidator must not be null");
        this.candidateGenerator = java.util.Objects.requireNonNull(candidateGenerator, "LocatorCandidateGenerator must not be null");
        this.objectRepositoryService = java.util.Objects.requireNonNull(objectRepositoryService, "ObjectRepositoryService must not be null");
        this.locatorResolver = java.util.Objects.requireNonNull(locatorResolver, "PlaywrightLocatorResolver must not be null");
        this.objectMapper = java.util.Objects.requireNonNull(objectMapper, "ObjectMapper must not be null");
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.spyAgentScript = loadSpyAgentScript();
    }

    /**
     * Starts a new isolated Web Spy inspection session for the specified project.
     */
    public WebSpySessionResponse startSession(String projectId, StartWebSpySessionRequest request) {
        LoggingContext.setProjectId(projectId);
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        // 1. Verify project exists
        projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        // 2. Validate URL safety (SSRF guard)
        String rawUrl = request.getUrl() != null ? request.getUrl().trim() : "";
        networkSafetyValidator.validateUrl(rawUrl);

        String sessionId = UUID.randomUUID().toString();
        WebSpySession session = new WebSpySession(sessionId, projectId, rawUrl);
        boolean headless = Boolean.TRUE.equals(request.getHeadless());

        try {
            log.info("Launching WebSpy browser session {} for project {} (headless={})", sessionId, projectId, headless);
            Playwright playwright = Playwright.create();
            session.setPlaywright(playwright);

            Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                    .setHeadless(headless)
                    .setArgs(List.of(
                            "--no-sandbox",
                            "--disable-gpu",
                            "--disable-dev-shm-usage",
                            "--window-size=1280,850"
                    ))
            );
            session.setBrowser(browser);

            BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                    .setIgnoreHTTPSErrors(true)
                    .setViewportSize(1280, 800)
            );
            session.setContext(context);

            Page page = context.newPage();
            session.setPage(page);

            // Expose Java function for in-browser element selection events
            page.exposeFunction("__openautomate_on_element_selected", (Object... args) -> {
                if (args != null && args.length > 0 && args[0] != null) {
                    handleElementSelectedEvent(session, args[0].toString());
                }
                return null;
            });

            // Inject the Spy Agent script into all navigations
            page.addInitScript(spyAgentScript);

            // Navigate to initial URL
            page.navigate(rawUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(25000));

            session.setCurrentUrl(page.url());
            session.setPageTitle(page.title());
            session.setStatus(WebSpySessionStatus.ACTIVE);
            activeSessions.put(sessionId, session);

            log.info("WebSpy session {} active at '{}' ({})", sessionId, session.getCurrentUrl(), session.getPageTitle());
            return toResponse(session);

        } catch (Exception ex) {
            log.error("Failed to start WebSpy session {}: {}", sessionId, ex.getMessage(), ex);
            session.close();
            throw new WebSpyException("Failed to launch browser inspection session: " + ex.getMessage(), ex);
        }
    }

    /**
     * Retrieves the current state of a Web Spy session.
     */
    public WebSpySessionResponse getSession(String projectId, String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = getSessionOrThrow(projectId, sessionId);
        updateLivePageState(session);
        return toResponse(session);
    }

    /**
     * Navigates the inspection session's page to a new URL.
     */
    public WebSpySessionResponse navigate(String projectId, String sessionId, NavigateSessionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = getSessionOrThrow(projectId, sessionId);
        String targetUrl = request.getUrl() != null ? request.getUrl().trim() : "";
        networkSafetyValidator.validateUrl(targetUrl);

        try {
            Page page = session.getPage();
            if (page == null) {
                throw new WebSpyException("Browser page is no longer active in session " + sessionId);
            }

            page.navigate(targetUrl, new Page.NavigateOptions()
                    .setWaitUntil(WaitUntilState.DOMCONTENTLOADED)
                    .setTimeout(25000));

            updateLivePageState(session);
            session.updateActivity();
            return toResponse(session);

        } catch (Exception ex) {
            log.error("Navigation failed in WebSpy session {}: {}", sessionId, ex.getMessage());
            session.setErrorMessage("Navigation failed: " + ex.getMessage());
            throw new WebSpyException("Failed to navigate page: " + ex.getMessage(), ex);
        }
    }

    /**
     * Toggles element hover/click inspection mode in the live browser.
     */
    public WebSpySessionResponse toggleInspectMode(String projectId, String sessionId, ToggleInspectModeRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = getSessionOrThrow(projectId, sessionId);
        session.setInspectModeActive(request.isEnabled());

        try {
            Page page = session.getPage();
            if (page != null) {
                page.evaluate("window.__openautomate_spy && window.__openautomate_spy.setInspectMode(" + request.isEnabled() + ");");
            }
        } catch (Exception e) {
            log.debug("Error updating in-page inspect mode: {}", e.getMessage());
        }

        session.updateActivity();
        return toResponse(session);
    }

    /**
     * Programmatically selects an element by CSS/XPath selector or viewport coordinates.
     */
    public WebSpySessionResponse selectElement(String projectId, String sessionId, SelectElementRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = getSessionOrThrow(projectId, sessionId);
        Page page = session.getPage();
        if (page == null) {
            throw new WebSpyException("Browser page is not available for session " + sessionId);
        }

        try {
            if (request.getSelector() != null && !request.getSelector().trim().isEmpty()) {
                String safeSelector = request.getSelector().trim().replace("'", "\\'");
                Object res = page.evaluate("window.__openautomate_spy && window.__openautomate_spy.selectBySelector('" + safeSelector + "');");
                if (Boolean.FALSE.equals(res)) {
                    throw new WebSpyException("No element found matching selector: " + request.getSelector());
                }
            } else if (request.getX() != null && request.getY() != null) {
                Object res = page.evaluate("window.__openautomate_spy && window.__openautomate_spy.selectByCoordinates("
                        + request.getX() + ", " + request.getY() + ");");
                if (Boolean.FALSE.equals(res)) {
                    throw new WebSpyException("No element found at coordinates (" + request.getX() + ", " + request.getY() + ")");
                }
            } else {
                throw new WebSpyException("Either selector or x/y coordinates must be provided to select an element");
            }

            session.updateActivity();
            return toResponse(session);

        } catch (WebSpyException wse) {
            throw wse;
        } catch (Exception ex) {
            log.error("Failed to select element in session {}: {}", sessionId, ex.getMessage());
            throw new WebSpyException("Error inspecting element: " + ex.getMessage(), ex);
        }
    }

    /**
     * Live-validates a candidate or custom locator against the active page in the session.
     */
    public ValidateLocatorResponse validateCustomLocator(String projectId, String sessionId, ValidateLocatorRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = getSessionOrThrow(projectId, sessionId);
        Page page = session.getPage();
        if (page == null) {
            throw new WebSpyException("Browser page is not available for validation");
        }

        try {
            TestObjectLocator loc = new TestObjectLocator(
                    null,
                    request.getStrategy(),
                    request.getValue(),
                    1,
                    true,
                    request.getExact()
            );

            var playwrightLocator = locatorResolver.createLocator(page, loc);
            if (playwrightLocator == null) {
                return new ValidateLocatorResponse(request.getStrategy(), request.getValue(), 0, false, false, "Invalid locator strategy");
            }

            int count = playwrightLocator.count();
            return new ValidateLocatorResponse(
                    request.getStrategy(),
                    request.getValue(),
                    count,
                    count == 1,
                    count > 0,
                    null
            );

        } catch (Exception ex) {
            return new ValidateLocatorResponse(
                    request.getStrategy(),
                    request.getValue(),
                    0,
                    false,
                    false,
                    ex.getMessage()
            );
        }
    }

    /**
     * Saves the currently selected element as a persistent TestObject in the active project's Object Repository.
     */
    public TestObjectResponse saveInspectedObject(String projectId, String sessionId, SaveInspectedObjectRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        getSessionOrThrow(projectId, sessionId);

        // Delegate persistence and validation directly to existing ObjectRepositoryService
        TestObjectResponse savedObject = objectRepositoryService.createObject(projectId, request.toCreateTestObjectRequest());
        log.info("Saved inspected element as TestObject '{}' ({}) in project {}", savedObject.getName(), savedObject.getId(), projectId);
        return savedObject;
    }

    /**
     * Closes an active Web Spy inspection session and releases all browser processes.
     */
    public void closeSession(String projectId, String sessionId) {
        LoggingContext.setProjectId(projectId);
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        WebSpySession session = activeSessions.get(sessionId);
        if (session != null) {
            securityService.verifyResourceBelongsToProject(session.getProjectId(), projectId, "WebSpySession", sessionId);
            activeSessions.remove(sessionId);
            session.close();
            log.info("Closed WebSpy session {} for project {}", sessionId, projectId);
        }
    }

    /**
     * Callback invoked when an element is clicked or selected within the live browser.
     */
    private void handleElementSelectedEvent(WebSpySession session, String jsonPayload) {
        LoggingContext.setProjectId(session.getProjectId());
        try {
            InspectedElementMetadata metadata = objectMapper.readValue(jsonPayload, InspectedElementMetadata.class);
            Page page = session.getPage();

            // Generate candidates and compute live match metrics
            List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(page, metadata);

            session.setSelectedElement(metadata, candidates);
            log.info("Inspected element '{}' in session {} -> {} candidate locators generated",
                    metadata.getTagName(), session.getSessionId(), candidates.size());

        } catch (Exception ex) {
            log.error("Failed to parse inspected element payload in session {}: {}", session.getSessionId(), ex.getMessage(), ex);
        } finally {
            LoggingContext.clear();
        }
    }

    private void updateLivePageState(WebSpySession session) {
        try {
            Page page = session.getPage();
            if (page != null) {
                session.setCurrentUrl(page.url());
                session.setPageTitle(page.title());
            }
        } catch (Exception ignored) {
        }
    }

    private WebSpySession getSessionOrThrow(String projectId, String sessionId) {
        WebSpySession session = activeSessions.get(sessionId);
        if (session == null) {
            throw new WebSpySessionNotFoundException(projectId, sessionId);
        }
        securityService.verifyResourceBelongsToProject(session.getProjectId(), projectId, "WebSpySession", sessionId);
        if (session.getStatus() == WebSpySessionStatus.CLOSED) {
            throw new WebSpySessionNotFoundException(projectId, sessionId);
        }
        return session;
    }

    private WebSpySessionResponse toResponse(WebSpySession session) {
        return new WebSpySessionResponse(
                session.getSessionId(),
                session.getProjectId(),
                session.getStatus(),
                session.getCurrentUrl(),
                session.getPageTitle(),
                session.isInspectModeActive(),
                session.getSelectedElement(),
                session.getLocatorCandidates(),
                session.getErrorMessage(),
                session.getCreatedAt().toString(),
                session.getLastActivityAt().toString()
        );
    }

    private String loadSpyAgentScript() {
        try {
            ClassPathResource resource = new ClassPathResource("spy/openautomate-spy-agent.js");
            try (InputStream is = resource.getInputStream()) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load in-page Web Spy agent script from classpath", e);
        }
    }

    /**
     * Bounded idle session cleanup running periodically every minute.
     */
    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedRate = 60000, initialDelay = 30000)
    public void cleanupAbandonedSessions() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        Instant threshold = Instant.now().minus(IDLE_SESSION_TIMEOUT);
        List<String> abandonedIds = new ArrayList<>();

        for (Map.Entry<String, WebSpySession> entry : activeSessions.entrySet()) {
            if (entry.getValue().getLastActivityAt().isBefore(threshold)) {
                abandonedIds.add(entry.getKey());
            }
        }

        for (String id : abandonedIds) {
            WebSpySession session = activeSessions.remove(id);
            if (session != null) {
                log.info("Closing abandoned WebSpy session {} (project {}) due to 15m inactivity", id, session.getProjectId());
                session.close();
            }
        }
    }

    /**
     * Guaranteed shutdown hook to release all browser processes on application termination.
     */
    @PreDestroy
    public void destroyAllSessions() {
        log.info("Shutting down WebSpySessionService: cleaning up {} active session(s)...", activeSessions.size());
        for (WebSpySession session : activeSessions.values()) {
            try {
                session.close();
            } catch (Exception e) {
                log.debug("Error closing session on shutdown: {}", e.getMessage());
            }
        }
        activeSessions.clear();
    }
}
