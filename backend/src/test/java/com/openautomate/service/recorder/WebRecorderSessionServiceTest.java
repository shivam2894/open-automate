package com.openautomate.service.recorder;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.recorder.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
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
import com.openautomate.service.spy.LocatorCandidateGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class WebRecorderSessionServiceTest {

    private ProjectRegistryService projectRegistryService;
    private NetworkSafetyValidator networkSafetyValidator;
    private LocatorCandidateGenerator candidateGenerator;
    private ObjectRepositoryService objectRepositoryService;
    private TestCaseService testCaseService;
    private ObjectMapper objectMapper;
    private com.openautomate.service.auth.ProjectSecurityService securityService;
    private WebRecorderSessionService sessionService;

    private final String projectId = "proj-test";
    private final String sessionId = "sess-rec-test";

    @BeforeEach
    void setUp() {
        projectRegistryService = mock(ProjectRegistryService.class);
        networkSafetyValidator = mock(NetworkSafetyValidator.class);
        candidateGenerator = new LocatorCandidateGenerator(null);
        objectRepositoryService = mock(ObjectRepositoryService.class);
        testCaseService = mock(TestCaseService.class);
        objectMapper = new ObjectMapper();
        securityService = mock(com.openautomate.service.auth.ProjectSecurityService.class);

        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(
                new Project(projectId, "Test Project", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/ws/TestProject", Instant.now(), Instant.now())
        ));

        sessionService = new WebRecorderSessionService(
                projectRegistryService,
                networkSafetyValidator,
                candidateGenerator,
                objectRepositoryService,
                testCaseService,
                objectMapper,
                securityService
        );
    }

    private WebRecorderSession createAndRegisterMockSession() throws Exception {
        WebRecorderSession session = new WebRecorderSession(sessionId, projectId, "https://example.com");
        session.setStatus(WebRecorderSessionStatus.RECORDING);

        Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
        activeSessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField.get(sessionService);
        map.put(sessionId, session);

        return session;
    }

    @Test
    @DisplayName("addAssertion appends assertion steps correctly")
    void addAssertion_Success() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        AddRecorderAssertionRequest req1 = new AddRecorderAssertionRequest(
                ActionType.VERIFY_ELEMENT_VISIBLE,
                "obj-login-btn",
                null
        );
        WebRecorderSessionResponse res1 = sessionService.addAssertion(projectId, sessionId, req1);
        assertThat(res1.getSteps()).hasSize(1);
        assertThat(res1.getSteps().get(0).getActionType()).isEqualTo(ActionType.VERIFY_ELEMENT_VISIBLE);

        AddRecorderAssertionRequest req2 = new AddRecorderAssertionRequest(
                ActionType.VERIFY_TEXT,
                "obj-header",
                "Welcome Back"
        );
        WebRecorderSessionResponse res2 = sessionService.addAssertion(projectId, sessionId, req2);
        assertThat(res2.getSteps()).hasSize(2);
        assertThat(res2.getSteps().get(1).getActionType()).isEqualTo(ActionType.VERIFY_TEXT);
        assertThat(res2.getSteps().get(1).getParameters().get("expectedText")).isEqualTo("Welcome Back");
    }

    @Test
    @DisplayName("updateRecordedSteps reorders and re-sequences steps")
    void updateRecordedSteps_Success() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        RecordedStepDto s1 = new RecordedStepDto();
        s1.setActionType(ActionType.OPEN_URL);
        s1.setName("Step 1");

        RecordedStepDto s2 = new RecordedStepDto();
        s2.setActionType(ActionType.CLICK);
        s2.setName("Step 2");

        UpdateRecordedStepsRequest request = new UpdateRecordedStepsRequest(List.of(s2, s1));
        WebRecorderSessionResponse response = sessionService.updateRecordedSteps(projectId, sessionId, request);

        assertThat(response.getSteps()).hasSize(2);
        assertThat(response.getSteps().get(0).getName()).isEqualTo("Step 2");
        assertThat(response.getSteps().get(0).getSequence()).isEqualTo(1);
        assertThat(response.getSteps().get(1).getName()).isEqualTo("Step 1");
        assertThat(response.getSteps().get(1).getSequence()).isEqualTo(2);
    }

    @Test
    @DisplayName("Test A — Username coalescing: Typing uninterrupted into username produces exactly one SET_TEXT step with final value")
    void testA_UsernameCoalescing() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("input");
        meta.setId("user-name");
        meta.setType("text");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // Keystroke 1: partial "standard_"
        String json1 = objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_",
                "isSensitive", false,
                "metadata", meta
        ));
        handleBrowserEvent.invoke(sessionService, session, json1);

        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().get(0).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("standard_");

        // Keystroke 2: uninterrupted final "standard_user"
        String json2 = objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_user",
                "isSensitive", false,
                "metadata", meta
        ));
        handleBrowserEvent.invoke(sessionService, session, json2);

        // Exactly one committed SET_TEXT step for that entry
        assertThat(session.getSteps()).hasSize(1);
        RecordedStep finalStep = session.getSteps().get(0);
        assertThat(finalStep.getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(finalStep.getParameters().get("text")).isEqualTo("standard_user");
        assertThat(finalStep.getName()).contains("'standard_user'");
    }

    @Test
    @DisplayName("Test B — Password privacy and coalescing: Password value is strictly empty and sentinel never leaks")
    void testB_PasswordPrivacyAndCoalescing() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("input");
        meta.setId("password");
        meta.setType("password");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        final String SECRET_SENTINEL = "SuperSecret_P@ssword_Sentinel_12345!";

        // Keystroke 1: partial password
        String json1 = objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", SECRET_SENTINEL,
                "isSensitive", true,
                "metadata", meta
        ));
        handleBrowserEvent.invoke(sessionService, session, json1);

        // Keystroke 2: more password typing
        String json2 = objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", SECRET_SENTINEL + "_extended",
                "isSensitive", true,
                "metadata", meta
        ));
        handleBrowserEvent.invoke(sessionService, session, json2);

        // Exactly one SET_TEXT step
        assertThat(session.getSteps()).hasSize(1);
        RecordedStep passwordStep = session.getSteps().get(0);
        assertThat(passwordStep.getActionType()).isEqualTo(ActionType.SET_TEXT);

        // Password value must be empty string
        assertThat(passwordStep.getParameters().get("text")).isEqualTo("");

        // Step name must not reveal secret
        assertThat(passwordStep.getName()).contains("Set password in");
        assertThat(passwordStep.getName()).doesNotContain(SECRET_SENTINEL);

        // Ensure sentinel NEVER appears anywhere in steps, parameters, or names
        for (RecordedStep step : session.getSteps()) {
            assertThat(step.getName()).doesNotContain(SECRET_SENTINEL);
            if (step.getParameters() != null) {
                assertThat(step.getParameters().values().toString()).doesNotContain(SECRET_SENTINEL);
            }
        }
    }

    @Test
    @DisplayName("Test C — Immediate click after typing: Text is committed and precedes click in correct order")
    void testC_ImmediateClickAfterTyping() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata userMeta = new InspectedElementMetadata();
        userMeta.setTagName("input");
        userMeta.setId("user-name");
        userMeta.setType("text");

        InspectedElementMetadata buttonMeta = new InspectedElementMetadata();
        buttonMeta.setTagName("button");
        buttonMeta.setId("login-button");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // 1. User types username
        String textJson = objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_user",
                "isSensitive", false,
                "metadata", userMeta
        ));
        handleBrowserEvent.invoke(sessionService, session, textJson);

        // 2. User immediately clicks login button
        String clickJson = objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", buttonMeta
        ));
        handleBrowserEvent.invoke(sessionService, session, clickJson);

        // Sequence must have exactly 2 steps: SET_TEXT followed by CLICK
        assertThat(session.getSteps()).hasSize(2);
        assertThat(session.getSteps().get(0).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("standard_user");

        assertThat(session.getSteps().get(1).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(session.getSteps().get(1).getName()).contains("login_button");

        // Subsequent typing on the same field creates a new step because pending step was finalized by click
        handleBrowserEvent.invoke(sessionService, session, textJson);
        assertThat(session.getSteps()).hasSize(3);
    }

    @Test
    @DisplayName("Test D — Object creation: New elements are assigned unique names and persisted without dangling references")
    void testD_ObjectCreationAndPersistence() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setId("submit-btn");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // User clicks element
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", meta
        )));

        assertThat(session.getCapturedObjects()).hasSize(1);
        String tempObjId = session.getSteps().get(0).getTargetObjectId();

        // Mock repository persistence
        TestObjectResponse persistedObj = new TestObjectResponse(
                "2.0",
                "persisted-real-id-99",
                "btn_submit_btn",
                "Recorded web element",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                Collections.emptyList(),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.createObject(eq(projectId), any(CreateTestObjectRequest.class)))
                .thenReturn(persistedObj);

        TestCaseResponse createdTc = new TestCaseResponse(
                "1.0",
                "tc-101",
                "Recorded Flow",
                "Desc",
                Collections.emptyList(),
                Collections.emptyList(),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(testCaseService.createTestCase(eq(projectId), any(CreateTestCaseRequest.class)))
                .thenReturn(createdTc);

        SaveRecordedTestCaseRequest saveReq = new SaveRecordedTestCaseRequest("Recorded Flow", "Desc", List.of());
        TestCaseResponse saved = sessionService.saveAsTestCase(projectId, sessionId, saveReq);

        assertThat(saved.getId()).isEqualTo("tc-101");

        // Verify test case was persisted with the real persisted object ID, not the temporary session ID
        ArgumentCaptor<CreateTestCaseRequest> captor = ArgumentCaptor.forClass(CreateTestCaseRequest.class);
        verify(testCaseService).createTestCase(eq(projectId), captor.capture());
        assertThat(((com.openautomate.model.flow.ActionNode) captor.getValue().getNodes().get(0)).getObjectId()).isEqualTo("persisted-real-id-99");
        assertThat(((com.openautomate.model.flow.ActionNode) captor.getValue().getNodes().get(0)).getObjectId()).isNotEqualTo(tempObjId);
    }

    @Test
    @DisplayName("Test E — Existing-object reuse: Elements matching existing project repository objects reuse the existing object")
    void testE_ExistingObjectReuse() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        // Existing repository object
        TestObject repoObject = new TestObject(
                "2.0",
                "repo-existing-btn-id",
                "btn_login",
                "Login button in repository",
                "Auth",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                List.of(new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "login-submit-btn", 1, true, false)),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.getAllObjects(projectId)).thenReturn(List.of(repoObject));

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setTestId("login-submit-btn");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // Click 1
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", meta
        )));

        // Click 2
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", meta
        )));

        assertThat(session.getSteps()).hasSize(2);
        // Both clicks reuse the pre-existing repository object ID!
        assertThat(session.getSteps().get(0).getTargetObjectId()).isEqualTo("repo-existing-btn-id");
        assertThat(session.getSteps().get(1).getTargetObjectId()).isEqualTo("repo-existing-btn-id");
    }

    @Test
    @DisplayName("Test F — Clear and retype: Entering text, clearing, and typing new value produces exactly one final step")
    void testF_ClearAndRetype() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("input");
        meta.setId("search-query");
        meta.setType("text");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // 1. Initial typing
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "initial_search",
                "isSensitive", false,
                "metadata", meta
        )));
        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("initial_search");

        // 2. Clear field
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "",
                "isSensitive", false,
                "metadata", meta
        )));
        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("");

        // 3. Retype new value
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "shoes size 10",
                "isSensitive", false,
                "metadata", meta
        )));
        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("shoes size 10");
    }

    @Test
    @DisplayName("Test A — Login navigation: Click-triggered navigation to inventory does not create redundant OPEN_URL step")
    void testA_LoginNavigation() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        // 1. Initial explicit open
        handleNavigationEvent.invoke(sessionService, session, "https://www.saucedemo.com/");

        // 2. Username
        InspectedElementMetadata userMeta = new InspectedElementMetadata();
        userMeta.setTagName("input");
        userMeta.setId("user-name");
        userMeta.setType("text");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_user",
                "isSensitive", false,
                "metadata", userMeta
        )));

        // 3. Password
        InspectedElementMetadata passMeta = new InspectedElementMetadata();
        passMeta.setTagName("input");
        passMeta.setId("password");
        passMeta.setType("password");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "secret_sauce",
                "isSensitive", true,
                "metadata", passMeta
        )));

        // 4. Click login
        InspectedElementMetadata btnMeta = new InspectedElementMetadata();
        btnMeta.setTagName("button");
        btnMeta.setId("login-button");
        btnMeta.setName("Login");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", btnMeta
        )));

        // 5. Automatic browser navigation to inventory.html
        handleNavigationEvent.invoke(sessionService, session, "https://www.saucedemo.com/inventory.html");

        List<RecordedStep> steps = session.getSteps();
        // MUST BE EXACTLY 4 steps: OPEN_URL, SET_TEXT (username), SET_TEXT (password), CLICK (Login)
        // NO redundant OPEN_URL step for inventory.html!
        assertThat(steps).hasSize(4);

        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(0).getParameters().get("url")).isEqualTo("https://www.saucedemo.com/");

        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(1).getParameters().get("text")).isEqualTo("standard_user");

        assertThat(steps.get(2).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(2).getParameters().get("text")).isEqualTo("");

        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(3).getParameters().get("navigatedTo")).isEqualTo("https://www.saucedemo.com/inventory.html");
        assertThat(session.getCurrentUrl()).isEqualTo("https://www.saucedemo.com/inventory.html");
    }

    @Test
    @DisplayName("Test B — Product navigation: Click product link navigates without extra OPEN_URL and records subsequent actions normally")
    void testB_ProductNavigation() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        // 1. Click product link
        InspectedElementMetadata linkMeta = new InspectedElementMetadata();
        linkMeta.setTagName("a");
        linkMeta.setId("item_4_title_link");
        linkMeta.setInnerText("Sauce Labs Backpack");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", linkMeta
        )));

        // 2. Navigation to product detail page
        handleNavigationEvent.invoke(sessionService, session, "https://www.saucedemo.com/inventory-item.html?id=4");

        // 3. Click Add to cart on product detail page
        InspectedElementMetadata addBtnMeta = new InspectedElementMetadata();
        addBtnMeta.setTagName("button");
        addBtnMeta.setId("add-to-cart");
        addBtnMeta.setInnerText("Add to cart");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", addBtnMeta
        )));

        List<RecordedStep> steps = session.getSteps();
        // EXACTLY 2 steps: CLICK product link and CLICK add to cart
        assertThat(steps).hasSize(2);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(0).getParameters().get("navigatedTo")).isEqualTo("https://www.saucedemo.com/inventory-item.html?id=4");

        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.CLICK);
    }

    @Test
    @DisplayName("Test C — Navigation redirects: Redirect chain preserves originating user action and updates final URL without duplicate steps")
    void testC_NavigationRedirects() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        // Click submit
        InspectedElementMetadata submitMeta = new InspectedElementMetadata();
        submitMeta.setTagName("button");
        submitMeta.setId("submit-btn");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", submitMeta
        )));

        // Redirect 1
        handleNavigationEvent.invoke(sessionService, session, "https://example.com/oauth/authorize");
        // Redirect 2
        handleNavigationEvent.invoke(sessionService, session, "https://example.com/oauth/callback");
        // Redirect 3 (final destination)
        handleNavigationEvent.invoke(sessionService, session, "https://example.com/dashboard");

        List<RecordedStep> steps = session.getSteps();
        // Exactly 1 CLICK step retained
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(0).getParameters().get("navigatedTo")).isEqualTo("https://example.com/dashboard");
        assertThat(session.getCurrentUrl()).isEqualTo("https://example.com/dashboard");
    }

    @Test
    @DisplayName("Test D — Genuine explicit navigation: Supported explicit navigation creates OPEN_URL step")
    void testD_GenuineExplicitNavigation() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        // Explicit navigation flag set
        session.setExplicitNavigationInProgress(true);
        handleNavigationEvent.invoke(sessionService, session, "https://example.com/pricing");

        List<RecordedStep> steps = session.getSteps();
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(0).getParameters().get("url")).isEqualTo("https://example.com/pricing");
        assertThat(session.isExplicitNavigationInProgress()).isFalse();
    }

    @Test
    @DisplayName("Test E — Pause flushes previous events: Pre-pause pending events are committed before session becomes PAUSED")
    void testE_PauseFlushesPreviousEvents() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        InspectedElementMetadata clickMeta = new InspectedElementMetadata();
        clickMeta.setTagName("button");
        clickMeta.setId("first-btn");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", clickMeta
        )));

        InspectedElementMetadata inputMeta = new InspectedElementMetadata();
        inputMeta.setTagName("input");
        inputMeta.setId("query");
        inputMeta.setType("text");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "search terms",
                "isSensitive", false,
                "metadata", inputMeta
        )));

        // Immediately pause
        WebRecorderSessionResponse pausedRes = sessionService.pauseRecording(projectId, sessionId);

        assertThat(pausedRes.getStatus()).isEqualTo(WebRecorderSessionStatus.PAUSED);
        assertThat(pausedRes.getSteps()).hasSize(2);
        assertThat(pausedRes.getSteps().get(0).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(pausedRes.getSteps().get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(pausedRes.getSteps().get(1).getParameters().get("text")).isEqualTo("search terms");
    }

    @Test
    @DisplayName("Test F — No events during pause: Events while paused are rejected, events after resume are captured")
    void testF_NoEventsDuringPause() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setId("test-btn");

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        String clickJson = objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", meta
        ));

        // 1. Initial click captured
        handleBrowserEvent.invoke(sessionService, session, clickJson);
        assertThat(session.getSteps()).hasSize(1);

        // 2. Pause
        sessionService.pauseRecording(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.PAUSED);

        // 3. User interactions while paused MUST BE REJECTED
        handleBrowserEvent.invoke(sessionService, session, clickJson);
        assertThat(session.getSteps()).hasSize(1);

        // 4. Resume
        sessionService.resumeRecording(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);

        // 5. Interactions after resume captured
        handleBrowserEvent.invoke(sessionService, session, clickJson);
        assertThat(session.getSteps()).hasSize(2);
    }

    @Test
    @DisplayName("Test G — Live timeline updates: Completed entries and clicks appear immediately without requiring Stop")
    void testG_LiveTimelineUpdates() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        // 1. Enter username: visible immediately while recording continues
        InspectedElementMetadata userMeta = new InspectedElementMetadata();
        userMeta.setTagName("input");
        userMeta.setId("user-name");
        userMeta.setType("text");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_user",
                "isSensitive", false,
                "metadata", userMeta
        )));

        WebRecorderSessionResponse live1 = sessionService.getSession(projectId, sessionId);
        assertThat(live1.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
        assertThat(live1.getSteps()).hasSize(1);
        assertThat(live1.getSteps().get(0).getParameters().get("text")).isEqualTo("standard_user");

        // 2. Enter password: both visible
        InspectedElementMetadata passMeta = new InspectedElementMetadata();
        passMeta.setTagName("input");
        passMeta.setId("password");
        passMeta.setType("password");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "secret_sauce",
                "isSensitive", true,
                "metadata", passMeta
        )));

        WebRecorderSessionResponse live2 = sessionService.getSession(projectId, sessionId);
        assertThat(live2.getSteps()).hasSize(2);

        // 3. Click Login: all 3 visible in live session
        InspectedElementMetadata btnMeta = new InspectedElementMetadata();
        btnMeta.setTagName("button");
        btnMeta.setId("login-btn");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", btnMeta
        )));

        WebRecorderSessionResponse live3 = sessionService.getSession(projectId, sessionId);
        assertThat(live3.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
        assertThat(live3.getSteps()).hasSize(3);
    }

    @Test
    @DisplayName("Test H — Pending text and immediate click: Text is committed before subsequent click in correct order")
    void testH_PendingTextAndImmediateClick() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        InspectedElementMetadata textMeta = new InspectedElementMetadata();
        textMeta.setTagName("input");
        textMeta.setId("search-box");
        textMeta.setType("text");

        InspectedElementMetadata clickMeta = new InspectedElementMetadata();
        clickMeta.setTagName("button");
        clickMeta.setId("search-btn");

        // User types then immediately clicks button
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "electronics",
                "isSensitive", false,
                "metadata", textMeta
        )));

        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "metadata", clickMeta
        )));

        List<RecordedStep> steps = session.getSteps();
        assertThat(steps).hasSize(2);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(0).getParameters().get("text")).isEqualTo("electronics");
        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.CLICK);
    }

    @Test
    @DisplayName("Test I — Pause/Stop race conditions: Rapid pause, resume, and stop maintain consistent state")
    void testI_PauseStopRaceConditions() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("input");
        meta.setId("field1");
        meta.setType("text");

        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "value1",
                "isSensitive", false,
                "metadata", meta
        )));

        sessionService.pauseRecording(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.PAUSED);

        sessionService.resumeRecording(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);

        sessionService.stopRecording(projectId, sessionId);
        assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.STOPPED);

        assertThat(session.getSteps()).hasSize(1);
        assertThat(session.getSteps().get(0).getParameters().get("text")).isEqualTo("value1");
    }

    @Test
    @DisplayName("Regression Defect 1 — SauceDemo order: Backpack click is ordered before Add to cart and Back to products even if delayed")
    void testSauceDemoActionOrder_BackpackBeforeAddToCartAndBackToProducts() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);
        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        // 1. Initial OPEN_URL
        session.getSteps().add(new RecordedStep(
                1,
                ActionType.OPEN_URL,
                "Open URL: https://www.saucedemo.com/",
                null,
                null,
                Map.of("url", "https://www.saucedemo.com/")
        ));

        // 2. SET_TEXT username (seq 1, ts 1000)
        InspectedElementMetadata userMeta = new InspectedElementMetadata();
        userMeta.setTagName("input");
        userMeta.setId("user-name");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "standard_user",
                "sequence", 1L,
                "timestamp", 1000L,
                "metadata", userMeta
        )));

        // 3. SET_TEXT password (seq 2, ts 2000)
        InspectedElementMetadata passMeta = new InspectedElementMetadata();
        passMeta.setTagName("input");
        passMeta.setId("password");
        passMeta.setType("password");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "TEXT_INPUT",
                "text", "secret_sauce",
                "sequence", 2L,
                "timestamp", 2000L,
                "isSensitive", true,
                "metadata", passMeta
        )));

        // 4. CLICK Login (seq 3, ts 3000)
        InspectedElementMetadata loginMeta = new InspectedElementMetadata();
        loginMeta.setTagName("input");
        loginMeta.setId("login-button");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "sequence", 3L,
                "timestamp", 3000L,
                "metadata", loginMeta
        )));

        // Navigation to inventory page
        handleNavigationEvent.invoke(sessionService, session, "https://www.saucedemo.com/inventory.html");

        // Now simulate out-of-order arrival: Add to cart (seq 5, ts 5000) and Back to products (seq 6, ts 6000)
        // arrive BEFORE the delayed Backpack link click (seq 4, ts 4000)
        InspectedElementMetadata addMeta = new InspectedElementMetadata();
        addMeta.setTagName("button");
        addMeta.setId("add-to-cart-sauce-labs-backpack");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "sequence", 5L,
                "timestamp", 5000L,
                "metadata", addMeta
        )));

        InspectedElementMetadata backMeta = new InspectedElementMetadata();
        backMeta.setTagName("button");
        backMeta.setId("back-to-products");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "sequence", 6L,
                "timestamp", 6000L,
                "metadata", backMeta
        )));

        // Backpack product link click arrives delayed! (seq 4, ts 4000)
        InspectedElementMetadata backpackMeta = new InspectedElementMetadata();
        backpackMeta.setTagName("a");
        backpackMeta.setId("item_4_title_link");
        backpackMeta.setInnerText("Sauce Labs Backpack");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "sequence", 4L,
                "timestamp", 4000L,
                "metadata", backpackMeta
        )));

        List<RecordedStep> steps = session.getSteps();
        assertThat(steps).hasSize(7);

        // Verify correct chronological sequence
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(0).getSequence()).isEqualTo(1);

        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(1).getParameters().get("text")).isEqualTo("standard_user");
        assertThat(steps.get(1).getSequence()).isEqualTo(2);

        assertThat(steps.get(2).getActionType()).isEqualTo(ActionType.SET_TEXT);
        assertThat(steps.get(2).getParameters().get("text")).isEqualTo("");
        assertThat(steps.get(2).getSequence()).isEqualTo(3);

        assertThat(steps.get(3).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(3).getName()).contains("login_button");
        assertThat(steps.get(3).getParameters().get("navigatedTo")).isEqualTo("https://www.saucedemo.com/inventory.html");
        assertThat(steps.get(3).getSequence()).isEqualTo(4);

        // Backpack link MUST appear immediately after Login (step 5) and BEFORE Add to cart (step 6)
        assertThat(steps.get(4).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(4).getClientSequence()).isEqualTo(4L);
        assertThat(steps.get(4).getName()).contains("item_4_title_link");
        assertThat(steps.get(4).getSequence()).isEqualTo(5);

        assertThat(steps.get(5).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(5).getClientSequence()).isEqualTo(5L);
        assertThat(steps.get(5).getName()).contains("add_to_cart");
        assertThat(steps.get(5).getSequence()).isEqualTo(6);

        assertThat(steps.get(6).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(6).getClientSequence()).isEqualTo(6L);
        assertThat(steps.get(6).getName()).contains("back_to_products");
        assertThat(steps.get(6).getSequence()).isEqualTo(7);
    }

    @Test
    @DisplayName("Regression Defect 1 — Navigation race arriving before originating click: Correlates without duplicate OPEN_URL")
    void testNavigationRaceArrivingBeforeClick() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        Method handleBrowserEvent = WebRecorderSessionService.class.getDeclaredMethod("handleBrowserEvent", WebRecorderSession.class, String.class);
        handleBrowserEvent.setAccessible(true);
        Method handleNavigationEvent = WebRecorderSessionService.class.getDeclaredMethod("handleNavigationEvent", WebRecorderSession.class, String.class);
        handleNavigationEvent.setAccessible(true);

        session.getSteps().add(new RecordedStep(
                1,
                ActionType.OPEN_URL,
                "Open URL: https://example.com/login",
                null,
                null,
                Map.of("url", "https://example.com/login")
        ));

        // CDP frameNavigated arrives BEFORE click event
        handleNavigationEvent.invoke(sessionService, session, "https://example.com/dashboard");

        // Click event arrives a moment later
        InspectedElementMetadata submitMeta = new InspectedElementMetadata();
        submitMeta.setTagName("button");
        submitMeta.setId("btn-submit");
        handleBrowserEvent.invoke(sessionService, session, objectMapper.writeValueAsString(Map.of(
                "type", "CLICK",
                "sequence", 1L,
                "timestamp", System.currentTimeMillis(),
                "metadata", submitMeta
        )));

        List<RecordedStep> steps = session.getSteps();
        assertThat(steps).hasSize(2);
        assertThat(steps.get(0).getActionType()).isEqualTo(ActionType.OPEN_URL);
        assertThat(steps.get(1).getActionType()).isEqualTo(ActionType.CLICK);
        assertThat(steps.get(1).getParameters().get("navigatedTo")).isEqualTo("https://example.com/dashboard");
    }

    @Test
    @DisplayName("Regression Defect 1 — Object Repository Reuse: Reuses existing object with TEXT locator strategy")
    void testObjectReuseForTextLocator() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        // Existing object with TEXT locator in Object Repository
        TestObject existingBackpack = new TestObject(
                "2.0",
                "obj-backpack-123",
                "link_item_4_title_link",
                "Existing backpack object",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                List.of(new TestObjectLocator("loc-1", LocatorStrategy.TEXT, "Sauce Labs Backpack", 1, true, true)),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.getAllObjects(projectId)).thenReturn(List.of(existingBackpack));

        Method resolveOrCreateTestObject = WebRecorderSessionService.class.getDeclaredMethod("resolveOrCreateTestObject", WebRecorderSession.class, InspectedElementMetadata.class);
        resolveOrCreateTestObject.setAccessible(true);

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("a");
        meta.setId("item_4_title_link");
        meta.setTestId("item-4-title-link");
        meta.setInnerText("Sauce Labs Backpack");

        TestObject resolved = (TestObject) resolveOrCreateTestObject.invoke(sessionService, session, meta);
        assertThat(resolved).isNotNull();
        assertThat(resolved.getId()).isEqualTo("obj-backpack-123");
        assertThat(resolved.getName()).isEqualTo("link_item_4_title_link");
    }

    @Test
    @DisplayName("Regression: Rejects object reuse when stable TEST_ID differs (e.g. Fleece Jacket vs Backpack)")
    void testRejectsReuseWhenTestIdDiffers() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        // Existing object: btn_add_to_cart for Backpack
        TestObject existingBackpackBtn = new TestObject(
                "2.0",
                "obj-btn-backpack",
                "btn_add_to_cart",
                "Add to cart for backpack",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                List.of(
                        new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "add-to-cart-sauce-labs-backpack", 1, true, false),
                        new TestObjectLocator("loc-2", LocatorStrategy.ROLE, "button[name='Add to cart']", 2, true, false),
                        new TestObjectLocator("loc-3", LocatorStrategy.TEXT, "Add to cart", 3, true, true)
                ),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.getAllObjects(projectId)).thenReturn(List.of(existingBackpackBtn));

        Method resolveOrCreateTestObject = WebRecorderSessionService.class.getDeclaredMethod("resolveOrCreateTestObject", WebRecorderSession.class, InspectedElementMetadata.class);
        resolveOrCreateTestObject.setAccessible(true);

        // Captured element: Fleece Jacket Add to cart button
        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setId("add-to-cart-sauce-labs-fleece-jacket");
        meta.setName("add-to-cart-sauce-labs-fleece-jacket");
        meta.setTestId("add-to-cart-sauce-labs-fleece-jacket");
        meta.setRole("button");
        meta.setInnerText("Add to cart");

        TestObject resolved = (TestObject) resolveOrCreateTestObject.invoke(sessionService, session, meta);
        assertThat(resolved).isNotNull();
        // MUST NOT reuse obj-btn-backpack
        assertThat(resolved.getId()).isNotEqualTo("obj-btn-backpack");
        assertThat(resolved.getName()).contains("add_to_cart_sauce_labs_fleece_jacket");
    }

    @Test
    @DisplayName("Regression: Rejects object reuse when two buttons share generic text/role but have different element IDs")
    void testRejectsReuseWhenElementIdDiffers() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        // Existing object with CSS #btn-1
        TestObject existingObj1 = new TestObject(
                "2.0",
                "obj-btn-1",
                "btn_submit_1",
                "Submit 1",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                List.of(
                        new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#btn-1", 1, true, false),
                        new TestObjectLocator("loc-2", LocatorStrategy.ROLE, "button[name='Submit']", 2, true, false)
                ),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.getAllObjects(projectId)).thenReturn(List.of(existingObj1));

        Method resolveOrCreateTestObject = WebRecorderSessionService.class.getDeclaredMethod("resolveOrCreateTestObject", WebRecorderSession.class, InspectedElementMetadata.class);
        resolveOrCreateTestObject.setAccessible(true);

        // New element with CSS #btn-2 sharing same role name
        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setId("btn-2");
        meta.setRole("button");
        meta.setInnerText("Submit");

        TestObject resolved = (TestObject) resolveOrCreateTestObject.invoke(sessionService, session, meta);
        assertThat(resolved).isNotNull();
        assertThat(resolved.getId()).isNotEqualTo("obj-btn-1");
    }

    @Test
    @DisplayName("Regression: Correctly reuses object when stable TEST_ID matches exactly")
    void testReusesObjectWhenTestIdMatchesExactly() throws Exception {
        WebRecorderSession session = createAndRegisterMockSession();

        TestObject existingFleeceJacket = new TestObject(
                "2.0",
                "obj-fleece-jacket-btn",
                "btn_add_to_cart_sauce_labs_fleece_jacket",
                "Fleece jacket add to cart",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                Collections.emptyList(),
                List.of(
                        new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "add-to-cart-sauce-labs-fleece-jacket", 1, true, false),
                        new TestObjectLocator("loc-2", LocatorStrategy.CSS, "#add-to-cart-sauce-labs-fleece-jacket", 2, true, false)
                ),
                Instant.now().toString(),
                Instant.now().toString()
        );
        when(objectRepositoryService.getAllObjects(projectId)).thenReturn(List.of(existingFleeceJacket));

        Method resolveOrCreateTestObject = WebRecorderSessionService.class.getDeclaredMethod("resolveOrCreateTestObject", WebRecorderSession.class, InspectedElementMetadata.class);
        resolveOrCreateTestObject.setAccessible(true);

        InspectedElementMetadata meta = new InspectedElementMetadata();
        meta.setTagName("button");
        meta.setId("add-to-cart-sauce-labs-fleece-jacket");
        meta.setTestId("add-to-cart-sauce-labs-fleece-jacket");
        meta.setRole("button");
        meta.setInnerText("Add to cart");

        TestObject resolved = (TestObject) resolveOrCreateTestObject.invoke(sessionService, session, meta);
        assertThat(resolved).isNotNull();
        assertThat(resolved.getId()).isEqualTo("obj-fleece-jacket-btn");
        assertThat(resolved.getName()).isEqualTo("btn_add_to_cart_sauce_labs_fleece_jacket");
    }

    @Test
    void testAddWaitActionStepsToRecording() throws Exception {
        createAndRegisterMockSession();

        // Add WAIT_FOR_ELEMENT_VISIBLE
        AddRecorderAssertionRequest waitReq1 = new AddRecorderAssertionRequest(
                ActionType.WAIT_FOR_ELEMENT_VISIBLE, "obj-login-btn", null
        );
        WebRecorderSessionResponse resp1 = sessionService.addAssertion(projectId, sessionId, waitReq1);
        assertThat(resp1.getSteps()).hasSize(1);
        assertThat(resp1.getSteps().get(0).getActionType()).isEqualTo(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
        assertThat(resp1.getSteps().get(0).getName()).contains("Wait for");

        // Add WAIT_FOR_TEXT
        AddRecorderAssertionRequest waitReq2 = new AddRecorderAssertionRequest(
                ActionType.WAIT_FOR_TEXT, "obj-greeting", "Welcome"
        );
        WebRecorderSessionResponse resp2 = sessionService.addAssertion(projectId, sessionId, waitReq2);
        assertThat(resp2.getSteps()).hasSize(2);
        assertThat(resp2.getSteps().get(1).getActionType()).isEqualTo(ActionType.WAIT_FOR_TEXT);
        assertThat(resp2.getSteps().get(1).getParameters().get("expectedText")).isEqualTo("Welcome");
    }
}
