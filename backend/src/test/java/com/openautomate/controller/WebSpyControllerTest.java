package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.spy.*;
import com.openautomate.exception.WebSpyException;
import com.openautomate.exception.WebSpySessionNotFoundException;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.service.spy.WebSpySessionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(WebSpyController.class)
@AutoConfigureMockMvc(addFilters = false)
class WebSpyControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private WebSpySessionService spySessionService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @Test
    void startSession_validUrl_returnsCreated() throws Exception {
        StartWebSpySessionRequest request = new StartWebSpySessionRequest("https://example.com", true);
        WebSpySessionResponse mockResponse = new WebSpySessionResponse(
                "sess-123", "proj-1", WebSpySessionStatus.ACTIVE,
                "https://example.com", "Example Domain", true,
                null, List.of(), null, "2026-10-20T00:00:00Z", "2026-10-20T00:00:00Z"
        );

        when(spySessionService.startSession(eq("proj-1"), any())).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/projects/proj-1/spy/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sessionId").value("sess-123"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currentUrl").value("https://example.com"));
    }

    @Test
    void startSession_blankUrl_returnsBadRequest() throws Exception {
        StartWebSpySessionRequest request = new StartWebSpySessionRequest("", true);

        mockMvc.perform(post("/api/v1/projects/proj-1/spy/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getSession_existingSession_returnsOk() throws Exception {
        WebSpySessionResponse mockResponse = new WebSpySessionResponse(
                "sess-123", "proj-1", WebSpySessionStatus.ACTIVE,
                "https://example.com", "Example Domain", true,
                null, List.of(), null, "2026-10-20T00:00:00Z", "2026-10-20T00:00:00Z"
        );

        when(spySessionService.getSession("proj-1", "sess-123")).thenReturn(mockResponse);

        mockMvc.perform(get("/api/v1/projects/proj-1/spy/sessions/sess-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value("sess-123"));
    }

    @Test
    void getSession_notFound_returns404() throws Exception {
        when(spySessionService.getSession("proj-1", "non-existent"))
                .thenThrow(new WebSpySessionNotFoundException("proj-1", "non-existent"));

        mockMvc.perform(get("/api/v1/projects/proj-1/spy/sessions/non-existent"))
                .andExpect(status().isNotFound());
    }

    @Test
    void toggleInspectMode_validRequest_returnsOk() throws Exception {
        ToggleInspectModeRequest request = new ToggleInspectModeRequest(false);
        WebSpySessionResponse mockResponse = new WebSpySessionResponse(
                "sess-123", "proj-1", WebSpySessionStatus.ACTIVE,
                "https://example.com", "Example Domain", false,
                null, List.of(), null, "2026-10-20T00:00:00Z", "2026-10-20T00:00:00Z"
        );

        when(spySessionService.toggleInspectMode(eq("proj-1"), eq("sess-123"), any())).thenReturn(mockResponse);

        mockMvc.perform(post("/api/v1/projects/proj-1/spy/sessions/sess-123/inspect-mode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspectModeActive").value(false));
    }

    @Test
    void validateLocator_returnsMatchCountAndUniqueness() throws Exception {
        ValidateLocatorRequest request = new ValidateLocatorRequest(LocatorStrategy.CSS, "button#submit", false);
        ValidateLocatorResponse response = new ValidateLocatorResponse(LocatorStrategy.CSS, "button#submit", 1, true, true, null);

        when(spySessionService.validateCustomLocator(eq("proj-1"), eq("sess-123"), any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/proj-1/spy/sessions/sess-123/validate-locator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchCount").value(1))
                .andExpect(jsonPath("$.unique").value(true));
    }

    @Test
    void saveObject_validPayload_returnsCreated() throws Exception {
        SaveInspectedObjectRequest request = new SaveInspectedObjectRequest(
                "Submit_Button",
                "Captured from spy",
                "Checkout",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "submit-btn", 1, true, false))
        );

        TestObjectResponse mockObj = new TestObjectResponse(
                "2.0", "obj-999", "Submit_Button", "Captured from spy", "Checkout",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT, false, List.of(),
                List.of(new TestObjectLocatorDto("loc-1", LocatorStrategy.TEST_ID, "submit-btn", 1, true, false)),
                "2026-10-20T00:00:00Z", "2026-10-20T00:00:00Z"
        );

        when(spySessionService.saveInspectedObject(eq("proj-1"), eq("sess-123"), any())).thenReturn(mockObj);

        mockMvc.perform(post("/api/v1/projects/proj-1/spy/sessions/sess-123/save-object")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Submit_Button"))
                .andExpect(jsonPath("$.id").value("obj-999"));
    }

    @Test
    void closeSession_callsServiceAndReturnsNoContent() throws Exception {
        doNothing().when(spySessionService).closeSession("proj-1", "sess-123");

        mockMvc.perform(delete("/api/v1/projects/proj-1/spy/sessions/sess-123"))
                .andExpect(status().isNoContent());

        verify(spySessionService, times(1)).closeSession("proj-1", "sess-123");
    }
}
