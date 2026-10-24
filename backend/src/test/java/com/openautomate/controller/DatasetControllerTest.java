package com.openautomate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.data.DatasetPreviewResponse;
import com.openautomate.dto.data.ValidateDatasetRequest;
import com.openautomate.exception.DataFileNotFoundException;
import com.openautomate.exception.DataFileTooLargeException;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.data.DataProviderType;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.DatasetParseResult;
import com.openautomate.service.data.ProjectDataFileReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DatasetController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class DatasetControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ProjectRegistryService projectRegistryService;

    @MockBean
    private ProjectDataFileReader dataFileReader;

    @MockBean
    private ProjectSecurityService securityService;

    @Test
    @DisplayName("POST /validate returns 200 with dataset preview when valid")
    void testValidateDatasetSuccess() throws Exception {
        String projectId = "proj-1";
        Project project = new Project();
        project.setId(projectId);
        project.setPath("/tmp/test-project");

        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        doNothing().when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        DatasetParseResult parseResult = new DatasetParseResult(
                "CSV",
                "data/users.csv",
                "abc123sha",
                3,
                List.of("username", "role"),
                List.of(
                        Map.of("username", "admin", "role", "ADMIN"),
                        Map.of("username", "user", "role", "USER")
                )
        );
        when(dataFileReader.readDataset(any(Path.class), eq("data/users.csv"), eq(DataProviderType.CSV)))
                .thenReturn(parseResult);

        ValidateDatasetRequest req = new ValidateDatasetRequest("data/users.csv", DataProviderType.CSV);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/validate", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.filePath").value("data/users.csv"))
                .andExpect(jsonPath("$.sha256").value("abc123sha"))
                .andExpect(jsonPath("$.rowCount").value(3))
                .andExpect(jsonPath("$.columns[0]").value("username"))
                .andExpect(jsonPath("$.previewRows[0].username").value("admin"));

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);
    }

    @Test
    @DisplayName("POST /validate returns 403 when user lacks TEST_SUITE_READ permission")
    void testValidateDatasetForbidden() throws Exception {
        String projectId = "proj-1";
        doThrow(new AccessDeniedException("User lacks TEST_SUITE_READ permission"))
                .when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        ValidateDatasetRequest req = new ValidateDatasetRequest("data/users.csv", DataProviderType.CSV);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/validate", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /validate returns 400 when dataset file does not exist")
    void testValidateDatasetFileNotFound() throws Exception {
        String projectId = "proj-1";
        Project project = new Project();
        project.setId(projectId);
        project.setPath("/tmp/test-project");

        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        doNothing().when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        when(dataFileReader.readDataset(any(Path.class), eq("missing.csv"), any()))
                .thenThrow(new DataFileNotFoundException("Data file not found: missing.csv"));

        ValidateDatasetRequest req = new ValidateDatasetRequest("missing.csv", DataProviderType.CSV);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/validate", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errorMessage").value("Data file not found: missing.csv"));
    }

    @Test
    @DisplayName("POST /validate returns 400 when dataset file exceeds 5 MB")
    void testValidateDatasetFileTooLarge() throws Exception {
        String projectId = "proj-1";
        Project project = new Project();
        project.setId(projectId);
        project.setPath("/tmp/test-project");

        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        doNothing().when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        when(dataFileReader.readDataset(any(Path.class), eq("huge.csv"), any()))
                .thenThrow(new DataFileTooLargeException("Dataset file 'huge.csv' exceeds 5 MB limit"));

        ValidateDatasetRequest req = new ValidateDatasetRequest("huge.csv", DataProviderType.CSV);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/validate", projectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errorMessage").value("Dataset file 'huge.csv' exceeds 5 MB limit"));
    }

    @Test
    @DisplayName("GET /preview returns 200 with dataset preview")
    void testPreviewDatasetSuccess() throws Exception {
        String projectId = "proj-1";
        Project project = new Project();
        project.setId(projectId);
        project.setPath("/tmp/test-project");

        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        doNothing().when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        DatasetParseResult parseResult = new DatasetParseResult(
                "JSON",
                "data/test.json",
                "sha-test",
                1,
                List.of("id"),
                List.of(Map.of("id", "101"))
        );
        when(dataFileReader.readDataset(any(Path.class), eq("data/test.json"), eq(DataProviderType.JSON)))
                .thenReturn(parseResult);

        mockMvc.perform(get("/api/v1/projects/{projectId}/datasets/preview", projectId)
                        .param("file", "data/test.json")
                        .param("type", "JSON"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.format").value("JSON"))
                .andExpect(jsonPath("$.rowCount").value(1));
    }
}
