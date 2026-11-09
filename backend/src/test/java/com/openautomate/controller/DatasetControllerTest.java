package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.data.*;
import com.openautomate.exception.DatasetConflictException;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.DatasetEditorService;
import com.openautomate.service.data.DatasetMappingService;
import com.openautomate.service.data.ProjectDatasetService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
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

    @MockitoBean
    private ProjectSecurityService projectSecurityService;

    @MockitoBean
    private ProjectDatasetService projectDatasetService;

    @MockitoBean
    private DatasetEditorService datasetEditorService;

    @MockitoBean
    private DatasetMappingService datasetMappingService;

    @Test
    @DisplayName("POST /import returns 201 Created with upload metadata")
    void testImportDatasetSuccess() throws Exception {
        String projectId = "proj-1";
        MockMultipartFile file = new MockMultipartFile("file", "users.csv", "text/csv", "name,role\nadmin,ADMIN".getBytes());

        DatasetUploadResponse response = new DatasetUploadResponse(
                "data/users.csv", "users.csv", "CSV", 20L, 1, List.of("name", "role"),
                "abc123sha", true, null, List.of(Map.of("name", "admin", "role", "ADMIN"))
        );

        when(projectDatasetService.uploadDataset(eq(projectId), any(), eq("CSV"), eq(false)))
                .thenReturn(response);

        mockMvc.perform(multipart("/api/v1/projects/{projectId}/datasets/import", projectId)
                        .file(file)
                        .param("format", "CSV")
                        .param("overwrite", "false"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("users.csv"))
                .andExpect(jsonPath("$.format").value("CSV"))
                .andExpect(jsonPath("$.rowCount").value(1));

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.DATASET_WRITE);
    }

    @Test
    @DisplayName("GET / returns 200 with list of datasets")
    void testListDatasets() throws Exception {
        String projectId = "proj-1";
        DatasetMetadataDto dto = new DatasetMetadataDto();
        dto.setId("ds-1");
        dto.setName("users.csv");
        dto.setFormat("CSV");
        dto.setRowCount(10);

        when(projectDatasetService.listDatasets(projectId)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/projects/{projectId}/datasets", projectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("ds-1"))
                .andExpect(jsonPath("$[0].name").value("users.csv"));

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.DATASET_READ);
    }

    @Test
    @DisplayName("GET /{id}/grid returns 200 with columns and rows")
    void testGetGrid() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";
        DatasetGridResponse grid = new DatasetGridResponse(
                datasetId, "users.csv", "CSV", 1,
                List.of("col1", "col2"),
                List.of(Map.of("col1", "v1", "col2", "v2")),
                1
        );

        when(datasetEditorService.getDatasetGrid(projectId, datasetId)).thenReturn(grid);

        mockMvc.perform(get("/api/v1/projects/{projectId}/datasets/{datasetId}/grid", projectId, datasetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0]").value("col1"))
                .andExpect(jsonPath("$.totalRows").value(1));
    }

    @Test
    @DisplayName("PUT /{id}/save returns 200 on successful versioned update")
    void testSaveGridEdits() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";
        UUID userId = UUID.randomUUID();
        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);

        SaveDatasetEditsRequest request = new SaveDatasetEditsRequest(
                1,
                List.of("col1", "col2"),
                List.of(Map.of("col1", "val1", "col2", "val2"))
        );

        DatasetMetadataDto updated = new DatasetMetadataDto();
        updated.setId(datasetId);
        updated.setVersion(2);
        when(datasetEditorService.saveDatasetEdits(eq(projectId), eq(datasetId), any(), eq(userId)))
                .thenReturn(updated);

        mockMvc.perform(put("/api/v1/projects/{projectId}/datasets/{datasetId}/save", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    @DisplayName("POST /{id}/save also returns 200 for clients sending POST")
    void testSaveGridEditsViaPost() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";
        UUID userId = UUID.randomUUID();
        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);

        SaveDatasetEditsRequest request = new SaveDatasetEditsRequest(
                1,
                List.of("col1", "col2"),
                List.of(Map.of("col1", "val1", "col2", "val2"))
        );

        DatasetMetadataDto updated = new DatasetMetadataDto();
        updated.setId(datasetId);
        updated.setVersion(2);
        when(datasetEditorService.saveDatasetEdits(eq(projectId), eq(datasetId), any(), eq(userId)))
                .thenReturn(updated);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/{datasetId}/save", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    @DisplayName("PUT /{id}/save returns 409 Conflict on version mismatch")
    void testSaveGridConflict() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";
        UUID userId = UUID.randomUUID();
        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);

        SaveDatasetEditsRequest request = new SaveDatasetEditsRequest(1, List.of("c"), List.of(Map.of("c", "v")));

        when(datasetEditorService.saveDatasetEdits(eq(projectId), eq(datasetId), any(), eq(userId)))
                .thenThrow(new DatasetConflictException("Dataset was modified concurrently (expected version 1, current 2)."));

        mockMvc.perform(put("/api/v1/projects/{projectId}/datasets/{datasetId}/save", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("DELETE /{id} returns 204 No Content")
    void testDeleteDataset() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";

        mockMvc.perform(delete("/api/v1/projects/{projectId}/datasets/{datasetId}", projectId, datasetId))
                .andExpect(status().isNoContent());

        verify(projectDatasetService).deleteDataset(projectId, datasetId, false);
    }

    @Test
    @DisplayName("POST /mappings accepts mappings field alias and creates mapping profile")
    void testCreateMappingAcceptsMappingsFieldAlias() throws Exception {
        String projectId = "proj-1";
        String datasetId = "ds-1";
        String jsonPayload = """
                {
                    "name": "test profile2",
                    "mappings": {
                        "username": "Username",
                        "password": "Password"
                    }
                }
                """;

        when(datasetMappingService.createMapping(eq(projectId), eq(datasetId), any(), any()))
                .thenAnswer(inv -> {
                    CreateDatasetMappingRequest req = inv.getArgument(2);
                    DatasetVariableMappingDto dto = new DatasetVariableMappingDto();
                    dto.setId("map-123");
                    dto.setName(req.getName());
                    dto.setMappingRules(req.getMappingRules());
                    return dto;
                });

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/{datasetId}/mappings", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("map-123"))
                .andExpect(jsonPath("$.name").value("test profile2"))
                .andExpect(jsonPath("$.mappings.username").value("Username"))
                .andExpect(jsonPath("$.mappings.password").value("Password"));
    }

    @Test
    @DisplayName("POST /projects/{projectId}/datasets/{datasetId}/mappings/auto-match returns matched columns map")
    void autoMatch_canonicalEndpoint_returnsMatchedColumns() throws Exception {
        String projectId = UUID.randomUUID().toString();
        String datasetId = "dataset-test";
        List<String> variables = List.of("username", "password", "unknownVar");
        Map<String, String> expectedMatches = Map.of(
                "username", "Username",
                "password", "Password"
        );

        when(datasetMappingService.autoMatchColumns(eq(projectId), eq(datasetId), eq(variables)))
                .thenReturn(expectedMatches);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/{datasetId}/mappings/auto-match", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(variables)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Username"))
                .andExpect(jsonPath("$.password").value("Password"));

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.DATASET_READ);
    }

    @Test
    @DisplayName("POST /projects/{projectId}/datasets/{datasetId}/auto-match alias returns matched columns map")
    void autoMatch_aliasEndpoint_returnsMatchedColumns() throws Exception {
        String projectId = UUID.randomUUID().toString();
        String datasetId = "dataset-test";
        List<String> variables = List.of("username", "password");
        Map<String, String> expectedMatches = Map.of(
                "username", "Username",
                "password", "Password"
        );

        when(datasetMappingService.autoMatchColumns(eq(projectId), eq(datasetId), eq(variables)))
                .thenReturn(expectedMatches);

        mockMvc.perform(post("/api/v1/projects/{projectId}/datasets/{datasetId}/auto-match", projectId, datasetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(variables)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Username"))
                .andExpect(jsonPath("$.password").value("Password"));

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.DATASET_READ);
    }
}
