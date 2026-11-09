package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.recorder.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.WebRecorderException;
import com.openautomate.exception.WebRecorderSessionNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.service.recorder.WebRecorderSessionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(WebRecorderController.class)
@AutoConfigureMockMvc(addFilters = false)
class WebRecorderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private WebRecorderSessionService recorderSessionService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @Test
    @DisplayName("POST /sessions creates recording session and returns 201 Created")
    void startSession_Success() throws Exception {
        String projectId = "proj-1";
        StartRecorderSessionRequest request = new StartRecorderSessionRequest("https://example.com/login", false);

        WebRecorderSessionResponse response = new WebRecorderSessionResponse();
        response.setSessionId("sess-100");
        response.setProjectId(projectId);
        response.setStatus(WebRecorderSessionStatus.RECORDING);
        response.setTargetUrl("https://example.com/login");
        response.setCurrentUrl("https://example.com/login");
        response.setPageTitle("Login Page");
        response.setCreatedAt(Instant.now());

        when(recorderSessionService.startSession(eq(projectId), any(StartRecorderSessionRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("sess-100"))
                .andExpect(jsonPath("$.status").value("RECORDING"))
                .andExpect(jsonPath("$.currentUrl").value("https://example.com/login"));
    }

    @Test
    @DisplayName("POST /sessions with invalid URL returns 400 Bad Request")
    void startSession_InvalidUrl() throws Exception {
        String projectId = "proj-1";
        StartRecorderSessionRequest request = new StartRecorderSessionRequest("ftp://invalid.com");

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.url").exists());
    }

    @Test
    @DisplayName("GET /sessions/{sessionId} returns session status and 200 OK")
    void getSession_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";

        WebRecorderSessionResponse response = new WebRecorderSessionResponse();
        response.setSessionId(sessionId);
        response.setProjectId(projectId);
        response.setStatus(WebRecorderSessionStatus.RECORDING);
        response.setCurrentUrl("https://example.com/login");

        when(recorderSessionService.getSession(projectId, sessionId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}", projectId, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId))
                .andExpect(jsonPath("$.status").value("RECORDING"));
    }

    @Test
    @DisplayName("GET /sessions/{sessionId} for unknown session returns 404 Not Found")
    void getSession_NotFound() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-missing";

        when(recorderSessionService.getSession(projectId, sessionId))
                .thenThrow(new WebRecorderSessionNotFoundException(sessionId));

        mockMvc.perform(get("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}", projectId, sessionId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Web Recorder session not found or has expired: " + sessionId));
    }

    @Test
    @DisplayName("POST /sessions/{sessionId}/navigate explicitly navigates and returns 200 OK")
    void navigate_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";
        NavigateRecorderSessionRequest request = new NavigateRecorderSessionRequest("https://example.com/checkout");

        WebRecorderSessionResponse navRes = new WebRecorderSessionResponse();
        navRes.setSessionId(sessionId);
        navRes.setStatus(WebRecorderSessionStatus.RECORDING);
        navRes.setCurrentUrl("https://example.com/checkout");

        when(recorderSessionService.navigate(projectId, sessionId, "https://example.com/checkout")).thenReturn(navRes);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/navigate", projectId, sessionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId))
                .andExpect(jsonPath("$.currentUrl").value("https://example.com/checkout"));
    }

    @Test
    @DisplayName("POST /pause and /resume toggle session status successfully")
    void pauseAndResume_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";

        WebRecorderSessionResponse pausedRes = new WebRecorderSessionResponse();
        pausedRes.setSessionId(sessionId);
        pausedRes.setStatus(WebRecorderSessionStatus.PAUSED);

        when(recorderSessionService.pauseRecording(projectId, sessionId)).thenReturn(pausedRes);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/pause", projectId, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"));

        WebRecorderSessionResponse resumedRes = new WebRecorderSessionResponse();
        resumedRes.setSessionId(sessionId);
        resumedRes.setStatus(WebRecorderSessionStatus.RECORDING);

        when(recorderSessionService.resumeRecording(projectId, sessionId)).thenReturn(resumedRes);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/resume", projectId, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECORDING"));
    }

    @Test
    @DisplayName("POST /stop changes session to STOPPED status")
    void stopRecording_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";

        WebRecorderSessionResponse stoppedRes = new WebRecorderSessionResponse();
        stoppedRes.setSessionId(sessionId);
        stoppedRes.setStatus(WebRecorderSessionStatus.STOPPED);

        when(recorderSessionService.stopRecording(projectId, sessionId)).thenReturn(stoppedRes);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/stop", projectId, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("STOPPED"));
    }

    @Test
    @DisplayName("POST /assertions adds assertion step and returns 200 OK")
    void addAssertion_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";
        AddRecorderAssertionRequest request = new AddRecorderAssertionRequest(
                ActionType.VERIFY_ELEMENT_VISIBLE,
                "obj-btn",
                null
        );

        WebRecorderSessionResponse response = new WebRecorderSessionResponse();
        response.setSessionId(sessionId);
        response.setStatus(WebRecorderSessionStatus.RECORDING);

        when(recorderSessionService.addAssertion(eq(projectId), eq(sessionId), any(AddRecorderAssertionRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/assertions", projectId, sessionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId));
    }

    @Test
    @DisplayName("PUT /steps reorders/updates steps and returns 200 OK")
    void updateSteps_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";
        RecordedStepDto step = new RecordedStepDto();
        step.setId("step-1");
        step.setSequence(1);
        step.setActionType(ActionType.OPEN_URL);
        step.setName("Open https://example.com");
        step.setParameters(Map.of("url", "https://example.com"));

        UpdateRecordedStepsRequest request = new UpdateRecordedStepsRequest(List.of(step));

        WebRecorderSessionResponse response = new WebRecorderSessionResponse();
        response.setSessionId(sessionId);
        response.setSteps(List.of(step));

        when(recorderSessionService.updateRecordedSteps(eq(projectId), eq(sessionId), any(UpdateRecordedStepsRequest.class)))
                .thenReturn(response);

        mockMvc.perform(put("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/steps", projectId, sessionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps").isArray())
                .andExpect(jsonPath("$.steps[0].actionType").value("OPEN_URL"));
    }

    @Test
    @DisplayName("POST /save-test-case persists test case and returns 201 Created")
    void saveAsTestCase_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";
        SaveRecordedTestCaseRequest request = new SaveRecordedTestCaseRequest(
                "Recorded Login Test",
                "Automated recording",
                List.of("auth", "smoke")
        );

        TestCaseResponse savedTestCase = new TestCaseResponse(
                "1.0",
                "tc-rec-1",
                "Recorded Login Test",
                "Automated recording",
                List.of("auth", "smoke"),
                Collections.emptyList(),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(recorderSessionService.saveAsTestCase(eq(projectId), eq(sessionId), any(SaveRecordedTestCaseRequest.class)))
                .thenReturn(savedTestCase);

        mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/save-test-case", projectId, sessionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("tc-rec-1"))
                .andExpect(jsonPath("$.name").value("Recorded Login Test"));
    }

    @Test
    @DisplayName("DELETE /sessions/{sessionId} discards session and returns 204 No Content")
    void discardSession_Success() throws Exception {
        String projectId = "proj-1";
        String sessionId = "sess-100";

        doNothing().when(recorderSessionService).discardSession(projectId, sessionId);

        mockMvc.perform(delete("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}", projectId, sessionId))
                .andExpect(status().isNoContent());

        verify(recorderSessionService).discardSession(projectId, sessionId);
    }
}
