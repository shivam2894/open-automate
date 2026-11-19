package com.openautomate.service.recorder;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.TestStepDto;
import com.openautomate.dto.recorder.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.WebRecorderException;
import com.openautomate.exception.WebRecorderSessionNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.recorder.RecordedStep;
import com.openautomate.model.recorder.WebRecorderSession;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.git.ProjectChangeService;
import com.openautomate.service.spy.LocatorCandidateGenerator;
import com.openautomate.logging.LoggingContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Service managing Web Recorder session lifecycles, object repository reuse,
 * step persistence, and delegating browser operations to dedicated session
 * workers.
 */
@Service
public class WebRecorderSessionService {

    private static final Logger log = LoggerFactory.getLogger(WebRecorderSessionService.class);
    private static final long SESSION_IDLE_TIMEOUT_MINUTES = 20;
    private static final int MAX_CONCURRENT_SESSIONS = 5;

    private final ProjectRegistryService projectRegistryService;
    private final NetworkSafetyValidator networkSafetyValidator;
    private final LocatorCandidateGenerator candidateGenerator;
    private final ObjectRepositoryService objectRepositoryService;
    private final TestCaseService testCaseService;
    private final ProjectChangeService projectChangeService;
    private final ObjectMapper objectMapper;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    private final Map<String, WebRecorderSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<String, WebRecorderSessionWorker> activeWorkers = new ConcurrentHashMap<>();
    private final String recorderAgentScript;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public WebRecorderSessionService(ProjectRegistryService projectRegistryService,
            NetworkSafetyValidator networkSafetyValidator,
            LocatorCandidateGenerator candidateGenerator,
            ObjectRepositoryService objectRepositoryService,
            TestCaseService testCaseService,
            ObjectMapper objectMapper,
            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService, networkSafetyValidator, candidateGenerator, objectRepositoryService,
                testCaseService, null, objectMapper, securityService);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WebRecorderSessionService(ProjectRegistryService projectRegistryService,
            NetworkSafetyValidator networkSafetyValidator,
            LocatorCandidateGenerator candidateGenerator,
            ObjectRepositoryService objectRepositoryService,
            TestCaseService testCaseService,
            ProjectChangeService projectChangeService,
            ObjectMapper objectMapper,
            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.projectRegistryService = Objects.requireNonNull(projectRegistryService,
                "projectRegistryService must not be null");
        this.networkSafetyValidator = Objects.requireNonNull(networkSafetyValidator,
                "networkSafetyValidator must not be null");
        this.candidateGenerator = Objects.requireNonNull(candidateGenerator, "candidateGenerator must not be null");
        this.objectRepositoryService = Objects.requireNonNull(objectRepositoryService,
                "objectRepositoryService must not be null");
        this.testCaseService = Objects.requireNonNull(testCaseService, "testCaseService must not be null");
        this.projectChangeService = projectChangeService;
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
        this.securityService = Objects.requireNonNull(securityService, "securityService must not be null");
        this.recorderAgentScript = loadRecorderAgentScript();
    }

    /**
     * Starts a new Web Recorder session by spinning up a dedicated worker thread
     * that authoritative owns all Playwright objects and lifecycle for this
     * session.
     */
    public WebRecorderSessionResponse startSession(String projectId, StartRecorderSessionRequest request) {
        LoggingContext.setProjectId(projectId);
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        if (activeSessions.size() >= MAX_CONCURRENT_SESSIONS) {
            throw new WebRecorderException("Maximum concurrent recording sessions limit reached (" +
                    MAX_CONCURRENT_SESSIONS + "). Please stop an active session first.");
        }

        String rawUrl = request.getUrl() != null ? request.getUrl().trim() : "";
        networkSafetyValidator.validateUrl(rawUrl);

        String sessionId = UUID.randomUUID().toString();
        WebRecorderSession session = new WebRecorderSession(sessionId, projectId, rawUrl);
        boolean headless = Boolean.TRUE.equals(request.getHeadless());

        WebRecorderSessionWorker worker = new WebRecorderSessionWorker(
                session,
                this,
                candidateGenerator,
                networkSafetyValidator,
                objectMapper,
                recorderAgentScript);

        try {
            log.info("Starting Web Recorder session {} for project {} (headless={})", sessionId, projectId, headless);
            worker.start(rawUrl, headless);
            activeSessions.put(sessionId, session);
            activeWorkers.put(sessionId, worker);
            return WebRecorderSessionResponse.fromModel(session);
        } catch (Exception e) {
            log.error("Failed to start Web Recorder session: {}", e.getMessage(), e);
            worker.discard();
            throw new WebRecorderException("Failed to start Web Recorder browser session: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves status and recorded steps for a session.
     * Pure, side-effect-free, idempotent in-memory snapshot read.
     * Performs ZERO browser calls, driver pumping, or session mutations.
     */
    public WebRecorderSessionResponse getSession(String projectId, String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        session.touch();
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Pauses event recording in an active session by dispatching a serialized
     * command
     * to the session's dedicated worker thread.
     */
    public WebRecorderSessionResponse pauseRecording(String projectId, String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        if (session.getStatus() != WebRecorderSessionStatus.RECORDING) {
            throw new WebRecorderException("Cannot pause session in status: " + session.getStatus());
        }

        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker != null) {
            worker.pause();
        } else {
            synchronized (session.getStateLock()) {
                session.setPendingTextStep(null);
                session.setPendingTextFieldSignature(null);
                session.setStatus(WebRecorderSessionStatus.PAUSED);
            }
        }
        log.info("Paused Web Recorder session {} for project {}", sessionId, projectId);
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Resumes event recording in a paused session by dispatching a serialized
     * command
     * to the session's dedicated worker thread.
     */
    public WebRecorderSessionResponse resumeRecording(String projectId, String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        if (session.getStatus() != WebRecorderSessionStatus.PAUSED) {
            throw new WebRecorderException("Cannot resume session in status: " + session.getStatus());
        }

        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker != null) {
            worker.resume();
        } else {
            synchronized (session.getStateLock()) {
                session.setPendingTextStep(null);
                session.setPendingTextFieldSignature(null);
                session.setLastInteractionStep(null);
                session.setLastRedirectTimestamp(0);
                session.setStatus(WebRecorderSessionStatus.RECORDING);
            }
        }
        log.info("Resumed Web Recorder session {} for project {}", sessionId, projectId);
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Stops event recording and safely closes browser handles while preserving
     * steps.
     * Confined to the session's dedicated worker thread.
     */
    public WebRecorderSessionResponse stopRecording(String projectId, String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        WebRecorderSessionWorker worker = activeWorkers.remove(sessionId);
        if (worker != null) {
            worker.stop();
        } else {
            synchronized (session.getStateLock()) {
                session.setStatus(WebRecorderSessionStatus.STOPPED);
            }
        }
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Explicitly navigates to a new URL within an active recording session.
     * Confined to the session's dedicated worker thread.
     */
    public WebRecorderSessionResponse navigate(String projectId, String sessionId, String rawUrl) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        if (session.getStatus() != WebRecorderSessionStatus.RECORDING) {
            throw new WebRecorderException("Cannot navigate session in status: " + session.getStatus());
        }

        String normalizedUrl = rawUrl != null ? rawUrl.trim() : "";
        if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            normalizedUrl = "https://" + normalizedUrl;
        }
        networkSafetyValidator.validateUrl(normalizedUrl);

        WebRecorderSessionWorker worker = getWorkerOrThrow(sessionId);
        worker.navigate(normalizedUrl);
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Adds an explicit assertion step to the recorded sequence.
     */
    public WebRecorderSessionResponse addAssertion(String projectId, String sessionId,
            AddRecorderAssertionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);

        ActionType action = request.getActionType();
        if (action != ActionType.VERIFY_ELEMENT_VISIBLE &&
                action != ActionType.VERIFY_TEXT &&
                action != ActionType.VERIFY_TEXT_EQUALS &&
                action != ActionType.WAIT_FOR_ELEMENT_VISIBLE &&
                action != ActionType.WAIT_FOR_ELEMENT_HIDDEN &&
                action != ActionType.WAIT_FOR_TEXT) {
            throw new WebRecorderException("Unsupported assertion action type: " + action);
        }

        String targetObjectId = request.getTargetObjectId();
        String targetObjectName = null;
        if (targetObjectId != null && session.getCapturedObjects().containsKey(targetObjectId)) {
            targetObjectName = session.getCapturedObjects().get(targetObjectId).getName();
        }

        Map<String, Object> params = new HashMap<>();
        if (action == ActionType.VERIFY_TEXT || action == ActionType.VERIFY_TEXT_EQUALS || action == ActionType.WAIT_FOR_TEXT) {
            params.put("expectedText", request.getExpectedText() != null ? request.getExpectedText() : "");
        }

        String stepName = request.getName();
        if (stepName == null || stepName.isBlank()) {
            stepName = formatAssertionStepName(action, targetObjectName, request.getExpectedText());
        }

        synchronized (session.getStateLock()) {
            session.setPendingTextStep(null);
            session.setPendingTextFieldSignature(null);
            session.setLastInteractionStep(null);
            session.setLastRedirectTimestamp(0);

            RecordedStep step = new RecordedStep(
                    session.getSteps().size() + 1,
                    action,
                    stepName,
                    targetObjectId,
                    targetObjectName,
                    params);
            step.setClientTimestamp(System.currentTimeMillis());

            session.getSteps().add(step);
            for (int i = 0; i < session.getSteps().size(); i++) {
                session.getSteps().get(i).setSequence(i + 1);
            }
            session.touch();
        }

        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker != null) {
            worker.notifyStepCountChanged();
        }
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Updates or reorders recorded steps in the session under thread-safe state
     * lock.
     */
    public WebRecorderSessionResponse updateRecordedSteps(String projectId, String sessionId,
            UpdateRecordedStepsRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);

        List<RecordedStep> updated = new ArrayList<>();
        int seq = 1;
        for (RecordedStepDto dto : request.getSteps()) {
            RecordedStep model = dto.toModel();
            model.setSequence(seq++);
            updated.add(model);
        }

        synchronized (session.getStateLock()) {
            session.getSteps().clear();
            session.getSteps().addAll(updated);
            session.touch();
        }

        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker != null) {
            worker.notifyStepCountChanged();
        }
        return WebRecorderSessionResponse.fromModel(session);
    }

    /**
     * Persists newly created objects to the project's Object Repository,
     * creates a versioned YAML test case, and closes the session.
     */
    public TestCaseResponse saveAsTestCase(String projectId, String sessionId, SaveRecordedTestCaseRequest request) {
        LoggingContext.setProjectId(projectId);
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        WebRecorderSession session = getSessionOrThrow(projectId, sessionId);
        var project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        // 1. Stop recording and finalize browser inputs on worker
        WebRecorderSessionWorker worker = activeWorkers.remove(sessionId);
        if (worker != null) {
            worker.stop();
        }

        Path projectPath = Paths.get(project.getPath());
        int capturedObjCount = session.getCapturedObjects().size();
        int stepCount = session.getSteps().size();
        String defaultCommitMessage = String.format("Record session: %s (%d objects, %d steps)",
                request.getName().trim(), capturedObjCount, stepCount);

        java.util.function.Supplier<TestCaseResponse> persistAction = () -> {
            // 2. Persist session TestObjects to the Project's Object Repository
            Map<String, String> objectIdMapping = new HashMap<>();
            List<TestObject> existingProjectObjects = Collections.emptyList();
            try {
                existingProjectObjects = objectRepositoryService.getAllObjects(projectId);
            } catch (Exception e) {
                log.warn("Could not retrieve existing project objects for {}: {}", projectId, e.getMessage());
            }

            Set<String> existingIds = existingProjectObjects.stream()
                    .map(TestObject::getId)
                    .collect(Collectors.toSet());
            Set<String> usedNames = existingProjectObjects.stream()
                    .map(obj -> obj.getName().toLowerCase())
                    .collect(Collectors.toSet());

            for (TestObject tempObj : session.getCapturedObjects().values()) {
                if (existingIds.contains(tempObj.getId())) {
                    objectIdMapping.put(tempObj.getId(), tempObj.getId());
                    continue;
                }

                Optional<TestObject> duplicate = existingProjectObjects.stream()
                        .filter(p -> hasMatchingLocators(p, tempObj))
                        .findFirst();
                if (duplicate.isPresent()) {
                    objectIdMapping.put(tempObj.getId(), duplicate.get().getId());
                    continue;
                }

                String uniqueName = tempObj.getName();
                int suffix = 1;
                while (usedNames.contains(uniqueName.toLowerCase())) {
                    uniqueName = tempObj.getName() + "_" + (++suffix);
                }
                usedNames.add(uniqueName.toLowerCase());

                List<TestObjectLocatorDto> locatorDtos = new ArrayList<>();
                if (tempObj.getLocators() != null) {
                    for (TestObjectLocator loc : tempObj.getLocators()) {
                        locatorDtos.add(new TestObjectLocatorDto(
                                loc.getId(),
                                loc.getStrategy(),
                                loc.getValue(),
                                loc.getPriority(),
                                loc.isEnabled(),
                                loc.getExact()));
                    }
                }

                CreateTestObjectRequest createObjReq = new CreateTestObjectRequest(
                        uniqueName,
                        tempObj.getDescription() != null ? tempObj.getDescription() : "Captured by Web Recorder",
                        "Recorded",
                        locatorDtos);

                try {
                    TestObjectResponse savedObj = objectRepositoryService.createObject(projectId, createObjReq);
                    objectIdMapping.put(tempObj.getId(), savedObj.getId());
                    log.info("Persisted session object '{}' ({}) to repository as {}", tempObj.getName(),
                            tempObj.getId(),
                            savedObj.getId());
                } catch (Exception e) {
                    log.error("Failed to persist object {} to repository: {}", tempObj.getName(), e.getMessage());
                    objectIdMapping.put(tempObj.getId(), tempObj.getId());
                }
            }

            // 3. Map session steps to TestStepDto list
            List<TestStepDto> testSteps = new ArrayList<>();
            List<RecordedStep> sessionSteps;
            synchronized (session.getStateLock()) {
                sessionSteps = new ArrayList<>(session.getSteps());
            }

            for (RecordedStep recStep : sessionSteps) {
                String mappedObjectId = null;
                if (recStep.getTargetObjectId() != null) {
                    mappedObjectId = objectIdMapping.getOrDefault(recStep.getTargetObjectId(),
                            recStep.getTargetObjectId());
                }

                Map<String, Object> cleanParams = new HashMap<>();
                if (recStep.getParameters() != null) {
                    for (Map.Entry<String, Object> entry : recStep.getParameters().entrySet()) {
                        if (!"navigatedTo".equals(entry.getKey())) {
                            cleanParams.put(entry.getKey(), entry.getValue());
                        }
                    }
                }

                TestStepDto stepDto = new TestStepDto(
                        String.valueOf(recStep.getSequence()),
                        recStep.getName(),
                        recStep.getActionType(),
                        mappedObjectId,
                        cleanParams);
                testSteps.add(stepDto);
            }

            // 4. Create and persist test case via TestCaseService
            CreateTestCaseRequest createTcReq = new CreateTestCaseRequest(
                    request.getName().trim(),
                    request.getDescription() != null ? request.getDescription().trim() : "Recorded in Web Recorder",
                    request.getTags() != null ? request.getTags() : Collections.emptyList(),
                    testSteps);

            TestCaseResponse created = testCaseService.createTestCase(projectId, createTcReq);
            log.info("Successfully saved recorded test case '{}' ({}) in project {}", created.getName(),
                    created.getId(), projectId);
            return created;
        };

        TestCaseResponse savedTestCase = projectChangeService != null
                ? projectChangeService.executeChange(projectPath, defaultCommitMessage, request.getCommitMessage(),
                        null, persistAction)
                : persistAction.get();

        // 5. Cleanup session resources
        synchronized (session.getStateLock()) {
            session.setStatus(WebRecorderSessionStatus.CLOSED);
        }
        activeSessions.remove(sessionId);

        return savedTestCase;
    }

    /**
     * Closes and discards a Web Recorder session and its browser resources.
     */
    public void discardSession(String projectId, String sessionId) {
        LoggingContext.setProjectId(projectId);
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSession session = activeSessions.get(sessionId);
        if (session != null) {
            securityService.verifyResourceBelongsToProject(session.getProjectId(), projectId, "WebRecorderSession",
                    sessionId);
            activeSessions.remove(sessionId);
        }
        WebRecorderSessionWorker worker = activeWorkers.remove(sessionId);
        if (worker != null) {
            worker.discard();
        } else if (session != null) {
            synchronized (session.getStateLock()) {
                session.setStatus(WebRecorderSessionStatus.CLOSED);
            }
        }
        log.info("Discarded Web Recorder session {} for project {}", sessionId, projectId);
    }

    /**
     * Receives in-browser events dispatched via direct HTTP REST channel from
     * recorder agent
     * and queues them for processing on the session's worker thread.
     */
    public void receiveBrowserEvent(String projectId, String sessionId, String payloadJson) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        getSessionOrThrow(projectId, sessionId);
        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker != null) {
            worker.submitBrowserEvent(payloadJson);
        }
    }

    TestObject findMatchingProjectObject(String projectId, InspectedElementMetadata metadata) {
        if (metadata == null)
            return null;
        try {
            List<TestObject> existingObjects = objectRepositoryService.getAllObjects(projectId);
            if (existingObjects.isEmpty())
                return null;

            boolean hasSpecificTestId = metadata.getTestId() != null && !metadata.getTestId().isBlank();
            boolean hasSpecificId = metadata.getId() != null && !metadata.getId().isBlank();

            // Phase 1: High-confidence exact unique identity match (TEST_ID or ID)
            for (TestObject obj : existingObjects) {
                if (obj.getLocators() == null)
                    continue;
                for (TestObjectLocator loc : obj.getLocators()) {
                    if (!loc.isEnabled() || loc.getValue() == null || loc.getValue().isBlank())
                        continue;
                    String val = loc.getValue().trim();

                    // 1. Exact TEST_ID match
                    if (loc.getStrategy() == LocatorStrategy.TEST_ID && hasSpecificTestId &&
                            val.equalsIgnoreCase(metadata.getTestId().trim())) {
                        return obj;
                    }

                    // 2. Exact ID match via CSS (#id or [id='...'])
                    if (loc.getStrategy() == LocatorStrategy.CSS && hasSpecificId) {
                        String id = metadata.getId().trim();
                        if (val.equalsIgnoreCase("#" + id) ||
                                val.equalsIgnoreCase("[id='" + id + "']") ||
                                val.equalsIgnoreCase("[id=\"" + id + "\"]")) {
                            return obj;
                        }
                    }

                    // 3. Exact ID match via XPath
                    if (loc.getStrategy() == LocatorStrategy.XPATH && hasSpecificId) {
                        String id = metadata.getId().trim();
                        if (val.contains("@id='" + id + "'") || val.contains("@id=\"" + id + "\"")) {
                            return obj;
                        }
                    }
                }
            }

            // Phase 2: High-confidence semantic match (TEXT, LABEL, PLACEHOLDER, ALT_TEXT)
            for (TestObject obj : existingObjects) {
                if (obj.getLocators() == null)
                    continue;
                if (hasConflictingIdentity(obj, metadata)) {
                    continue;
                }

                // If candidate element has a specific testId or ID, only allow semantic match
                // if existing object's
                // name or description matches the specific ID/testId, or if it has matching
                // context
                if (hasSpecificTestId || hasSpecificId) {
                    // Check if existing object's name contains or matches the element's id or
                    // testId
                    String objName = obj.getName() != null ? obj.getName().toLowerCase() : "";
                    String testId = metadata.getTestId() != null ? metadata.getTestId().toLowerCase().replace("-", "_")
                            : "";
                    String id = metadata.getId() != null ? metadata.getId().toLowerCase().replace("-", "_") : "";
                    boolean nameMatches = (!testId.isEmpty() && objName.contains(testId))
                            || (!id.isEmpty() && objName.contains(id));
                    if (!nameMatches) {
                        continue;
                    }
                }

                for (TestObjectLocator loc : obj.getLocators()) {
                    if (!loc.isEnabled() || loc.getValue() == null || loc.getValue().isBlank())
                        continue;
                    String val = loc.getValue().trim();

                    // Exact TEXT match (e.g. unique product title "Sauce Labs Backpack")
                    if (loc.getStrategy() == LocatorStrategy.TEXT &&
                            metadata.getInnerText() != null && !metadata.getInnerText().isBlank() &&
                            val.equalsIgnoreCase(metadata.getInnerText().trim())) {
                        return obj;
                    }

                    // Exact LABEL match
                    if (loc.getStrategy() == LocatorStrategy.LABEL &&
                            metadata.getLabelText() != null && !metadata.getLabelText().isBlank() &&
                            val.equalsIgnoreCase(metadata.getLabelText().trim())) {
                        return obj;
                    }

                    // Exact PLACEHOLDER match
                    if (loc.getStrategy() == LocatorStrategy.PLACEHOLDER &&
                            metadata.getPlaceholder() != null && !metadata.getPlaceholder().isBlank() &&
                            val.equalsIgnoreCase(metadata.getPlaceholder().trim())) {
                        return obj;
                    }

                    // Exact ALT_TEXT match
                    if (loc.getStrategy() == LocatorStrategy.ALT_TEXT &&
                            metadata.getAlt() != null && !metadata.getAlt().isBlank() &&
                            val.equalsIgnoreCase(metadata.getAlt().trim())) {
                        return obj;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Error checking existing project objects: {}", e.getMessage());
        }
        return null;
    }

    boolean hasConflictingIdentity(TestObject obj, InspectedElementMetadata metadata) {
        if (obj == null || obj.getLocators() == null || metadata == null)
            return false;

        boolean metaHasTestId = metadata.getTestId() != null && !metadata.getTestId().isBlank();
        boolean metaHasId = metadata.getId() != null && !metadata.getId().isBlank();

        for (TestObjectLocator loc : obj.getLocators()) {
            if (!loc.isEnabled() || loc.getValue() == null || loc.getValue().isBlank())
                continue;
            String val = loc.getValue().trim();

            if (loc.getStrategy() == LocatorStrategy.TEST_ID) {
                if (!metaHasTestId || !val.equalsIgnoreCase(metadata.getTestId().trim())) {
                    return true;
                }
            }

            if (loc.getStrategy() == LocatorStrategy.CSS && val.startsWith("#")) {
                String objId = val.substring(1);
                if (!metaHasId || !objId.equalsIgnoreCase(metadata.getId().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean hasMatchingLocators(TestObject existing, TestObject candidate) {
        if (existing == null || candidate == null)
            return false;
        if (existing.getLocators() == null || candidate.getLocators() == null)
            return false;

        // Check if either object has a TEST_ID
        String existingTestId = getFirstLocatorValue(existing, LocatorStrategy.TEST_ID);
        String candidateTestId = getFirstLocatorValue(candidate, LocatorStrategy.TEST_ID);

        if (existingTestId != null || candidateTestId != null) {
            if (existingTestId != null && candidateTestId != null) {
                return existingTestId.equalsIgnoreCase(candidateTestId);
            }
            return false; // One has testId, other doesn't: different elements
        }

        // Check if either object has an element ID (#id)
        String existingId = getCssIdValue(existing);
        String candidateId = getCssIdValue(candidate);

        if (existingId != null || candidateId != null) {
            if (existingId != null && candidateId != null) {
                return existingId.equalsIgnoreCase(candidateId);
            }
            return false; // One has ID, other doesn't: different elements
        }

        // Never match solely on generic ROLE or TEXT (e.g. button[name='Add to cart']
        // or text 'Add to cart')
        for (TestObjectLocator l1 : existing.getLocators()) {
            if (!l1.isEnabled() || l1.getValue() == null || l1.getValue().isBlank())
                continue;
            if (l1.getStrategy() == LocatorStrategy.ROLE || l1.getStrategy() == LocatorStrategy.TEXT)
                continue;

            for (TestObjectLocator l2 : candidate.getLocators()) {
                if (!l2.isEnabled() || l2.getValue() == null || l2.getValue().isBlank())
                    continue;
                if (l2.getStrategy() == LocatorStrategy.ROLE || l2.getStrategy() == LocatorStrategy.TEXT)
                    continue;

                if (l1.getStrategy() == l2.getStrategy() &&
                        l1.getValue().trim().equalsIgnoreCase(l2.getValue().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    private String getFirstLocatorValue(TestObject obj, LocatorStrategy strategy) {
        if (obj == null || obj.getLocators() == null)
            return null;
        for (TestObjectLocator loc : obj.getLocators()) {
            if (loc.isEnabled() && loc.getStrategy() == strategy && loc.getValue() != null
                    && !loc.getValue().isBlank()) {
                return loc.getValue().trim();
            }
        }
        return null;
    }

    private String getCssIdValue(TestObject obj) {
        if (obj == null || obj.getLocators() == null)
            return null;
        for (TestObjectLocator loc : obj.getLocators()) {
            if (loc.isEnabled() && loc.getStrategy() == LocatorStrategy.CSS && loc.getValue() != null) {
                String val = loc.getValue().trim();
                if (val.startsWith("#")) {
                    return val.substring(1);
                }
            }
        }
        return null;
    }

    void handleBrowserEvent(WebRecorderSession session, String payloadJson) {
        WebRecorderSessionWorker worker = activeWorkers.get(session.getSessionId());
        if (worker != null) {
            worker.handleBrowserEvent(payloadJson);
        } else {
            WebRecorderSessionWorker mockWorker = new WebRecorderSessionWorker(
                    session, this, candidateGenerator, networkSafetyValidator, objectMapper, recorderAgentScript);
            mockWorker.handleBrowserEvent(payloadJson);
        }
    }

    void handleNavigationEvent(WebRecorderSession session, String newUrl) {
        WebRecorderSessionWorker worker = activeWorkers.get(session.getSessionId());
        if (worker != null) {
            worker.handleNavigationEvent(newUrl);
        } else {
            WebRecorderSessionWorker mockWorker = new WebRecorderSessionWorker(
                    session, this, candidateGenerator, networkSafetyValidator, objectMapper, recorderAgentScript);
            mockWorker.handleNavigationEvent(newUrl);
        }
    }

    TestObject resolveOrCreateTestObject(WebRecorderSession session, InspectedElementMetadata metadata) {
        WebRecorderSessionWorker worker = activeWorkers.get(session.getSessionId());
        if (worker != null) {
            return worker.resolveOrCreateTestObject(metadata);
        } else {
            WebRecorderSessionWorker mockWorker = new WebRecorderSessionWorker(
                    session, this, candidateGenerator, networkSafetyValidator, objectMapper, recorderAgentScript);
            return mockWorker.resolveOrCreateTestObject(metadata);
        }
    }

    String computeElementSignature(InspectedElementMetadata metadata) {
        if (metadata.getTestId() != null && !metadata.getTestId().isBlank()) {
            return "testid:" + metadata.getTestId().trim();
        }
        if (metadata.getId() != null && !metadata.getId().isBlank()) {
            return "id:" + metadata.getId().trim();
        }
        if (metadata.getName() != null && !metadata.getName().isBlank()) {
            return "name:" + metadata.getTagName() + ":" + metadata.getName().trim();
        }
        if (metadata.getCssSelector() != null && !metadata.getCssSelector().isBlank()) {
            return "css:" + metadata.getCssSelector().trim();
        }
        return "xpath:" + (metadata.getXpath() != null ? metadata.getXpath().trim() : UUID.randomUUID().toString());
    }

    String generateObjectName(InspectedElementMetadata metadata, int fallbackIndex) {
        String tag = metadata.getTagName() != null ? metadata.getTagName().toLowerCase() : "element";
        String prefix = tag.equals("button") ? "btn" : tag.equals("input") ? "input" : tag.equals("a") ? "link" : tag;

        String base = "";
        if (metadata.getTestId() != null && !metadata.getTestId().isBlank()) {
            base = prefix + "_" + sanitizeIdentifier(metadata.getTestId());
        } else if (metadata.getId() != null && !metadata.getId().isBlank()) {
            base = prefix + "_" + sanitizeIdentifier(metadata.getId());
        } else if (metadata.getName() != null && !metadata.getName().isBlank()) {
            base = prefix + "_" + sanitizeIdentifier(metadata.getName());
        } else if (metadata.getInnerText() != null && !metadata.getInnerText().isBlank()
                && metadata.getInnerText().length() <= 24) {
            base = prefix + "_" + sanitizeIdentifier(metadata.getInnerText());
        } else {
            base = prefix + "_" + fallbackIndex;
        }

        return base.replaceAll("_+", "_");
    }

    private String sanitizeIdentifier(String input) {
        return input.trim().toLowerCase().replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private String formatAssertionStepName(ActionType action, String objectName, String expectedText) {
        String target = objectName != null ? objectName : "element";
        switch (action) {
            case VERIFY_ELEMENT_VISIBLE:
                return "Verify " + target + " is visible";
            case VERIFY_TEXT:
                return "Verify " + target + " contains text '" + (expectedText != null ? expectedText : "") + "'";
            case VERIFY_TEXT_EQUALS:
                return "Verify " + target + " text equals '" + (expectedText != null ? expectedText : "") + "'";
            case WAIT_FOR_ELEMENT_VISIBLE:
                return "Wait for " + target + " to be visible";
            case WAIT_FOR_ELEMENT_HIDDEN:
                return "Wait for " + target + " to be hidden";
            case WAIT_FOR_TEXT:
                return "Wait for " + target + " text '" + (expectedText != null ? expectedText : "") + "'";
            default:
                return "Verify " + target;
        }
    }

    private WebRecorderSession getSessionOrThrow(String projectId, String sessionId) {
        WebRecorderSession session = activeSessions.get(sessionId);
        if (session == null) {
            throw new WebRecorderSessionNotFoundException(sessionId);
        }
        securityService.verifyResourceBelongsToProject(session.getProjectId(), projectId, "WebRecorderSession",
                sessionId);
        return session;
    }

    private WebRecorderSessionWorker getWorkerOrThrow(String sessionId) {
        WebRecorderSessionWorker worker = activeWorkers.get(sessionId);
        if (worker == null) {
            throw new WebRecorderSessionNotFoundException("No active browser worker found for session: " + sessionId);
        }
        return worker;
    }

    private String loadRecorderAgentScript() {
        try {
            ClassPathResource resource = new ClassPathResource("recorder/openautomate-recorder-agent.js");
            try (InputStream is = resource.getInputStream()) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            log.error("Failed to load recorder agent script from classpath: {}", e.getMessage(), e);
            throw new WebRecorderException("Failed to initialize recorder agent script: " + e.getMessage(), e);
        }
    }

    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedRate = 60000, initialDelay = 30000)
    public void cleanExpiredSessions() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(SESSION_IDLE_TIMEOUT_MINUTES));
        List<String> expiredIds = activeSessions.values().stream()
                .filter(s -> s.getLastActivityAt().isBefore(cutoff))
                .map(WebRecorderSession::getSessionId)
                .collect(Collectors.toList());

        for (String id : expiredIds) {
            log.info("Cleaning up idle Web Recorder session: {}", id);
            discardSession(activeSessions.get(id).getProjectId(), id);
        }
    }

    @PreDestroy
    public void cleanup() {
        log.info("Shutting down all active Web Recorder sessions (count={})", activeWorkers.size());
        for (WebRecorderSessionWorker worker : activeWorkers.values()) {
            try {
                worker.discard();
            } catch (Exception e) {
                log.warn("Error discarding worker on application shutdown: {}", e.getMessage());
            }
        }
        activeWorkers.clear();
        activeSessions.clear();
    }
}
