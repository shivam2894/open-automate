package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.trace.ImportedTraceDto;
import com.openautomate.dto.trace.RenameTraceRequest;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.TraceNotFoundException;
import com.openautomate.service.trace.ImportedTraceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ImportedTraceController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ImportedTraceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ImportedTraceService importedTraceService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService projectSecurityService;

    private final String projectId = "test-project-1";

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/traces/imported imports trace archive")
    void testUploadTrace() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", new byte[]{1, 2, 3});

        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId("trace-abc");
        dto.setProjectId(projectId);
        dto.setName("trace");
        dto.setOriginalFilename("trace.zip");
        dto.setValidationStatus("READY");
        dto.setDownloadUrl("/api/v1/projects/" + projectId + "/traces/imported/trace-abc/content");
        dto.setViewerUrl("/trace-viewer/index.html?trace=" + dto.getDownloadUrl());

        when(importedTraceService.importTrace(eq(projectId), any())).thenReturn(dto);

        mockMvc.perform(multipart("/api/v1/projects/{projectId}/traces/imported", projectId)
                        .file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("trace-abc"))
                .andExpect(jsonPath("$.name").value("trace"))
                .andExpect(jsonPath("$.validationStatus").value("READY"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/traces/imported lists traces")
    void testListTraces() throws Exception {
        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId("trace-abc");
        dto.setName("sample");
        dto.setValidationStatus("READY");

        when(importedTraceService.listTraces(projectId)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/v1/projects/{projectId}/traces/imported", projectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("trace-abc"))
                .andExpect(jsonPath("$[0].name").value("sample"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/traces/imported/{traceId} returns single trace")
    void testGetTrace() throws Exception {
        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId("trace-abc");
        dto.setName("sample");
        dto.setValidationStatus("READY");

        when(importedTraceService.getTrace(projectId, "trace-abc")).thenReturn(dto);

        mockMvc.perform(get("/api/v1/projects/{projectId}/traces/imported/{traceId}", projectId, "trace-abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("trace-abc"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/traces/imported/{traceId} returns 404 when not found")
    void testGetTraceNotFound() throws Exception {
        when(importedTraceService.getTrace(projectId, "missing"))
                .thenThrow(new TraceNotFoundException(projectId, "missing"));

        mockMvc.perform(get("/api/v1/projects/{projectId}/traces/imported/{traceId}", projectId, "missing"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PUT /api/v1/projects/{projectId}/traces/imported/{traceId}/rename updates name")
    void testRenameTrace() throws Exception {
        RenameTraceRequest req = new RenameTraceRequest();
        req.setName("Renamed Trace");

        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId("trace-abc");
        dto.setName("Renamed Trace");

        when(importedTraceService.renameTrace(eq(projectId), eq("trace-abc"), any())).thenReturn(dto);

        mockMvc.perform(put("/api/v1/projects/{projectId}/traces/imported/{traceId}/rename", projectId, "trace-abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed Trace"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/traces/imported/{traceId}/content downloads trace")
    void testDownloadContent() throws Exception {
        byte[] content = "fake-zip-data".getBytes();
        Resource resource = new ByteArrayResource(content);

        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId("trace-abc");
        dto.setOriginalFilename("original_name.zip");

        when(importedTraceService.getTrace(projectId, "trace-abc")).thenReturn(dto);
        when(importedTraceService.loadTraceResource(projectId, "trace-abc")).thenReturn(resource);

        mockMvc.perform(get("/api/v1/projects/{projectId}/traces/imported/{traceId}/content", projectId, "trace-abc"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("original_name.zip")))
                .andExpect(content().bytes(content));

        mockMvc.perform(get("/api/v1/projects/{projectId}/traces/imported/{traceId}/content", projectId, "trace-abc")
                        .param("download", "true"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(content().bytes(content));
    }

    @Test
    @DisplayName("DELETE /api/v1/projects/{projectId}/traces/imported/{traceId} deletes trace")
    void testDeleteTrace() throws Exception {
        doNothing().when(importedTraceService).deleteTrace(projectId, "trace-abc");

        mockMvc.perform(delete("/api/v1/projects/{projectId}/traces/imported/{traceId}", projectId, "trace-abc"))
                .andExpect(status().isNoContent());

        verify(importedTraceService).deleteTrace(projectId, "trace-abc");
    }
}
