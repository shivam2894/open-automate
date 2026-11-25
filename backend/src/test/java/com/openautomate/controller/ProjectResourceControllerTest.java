package com.openautomate.controller;

import com.openautomate.dto.ProjectResourceDto;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.ProjectResourceService;
import com.openautomate.service.auth.ProjectSecurityService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProjectResourceController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ProjectResourceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProjectSecurityService projectSecurityService;

    @MockitoBean
    private ProjectResourceService projectResourceService;

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/resources returns 200 with resource list")
    void testListResources() throws Exception {
        ProjectResourceDto res1 = new ProjectResourceDto("sample.pdf", "sample.pdf", 1024L, Instant.now(), "pdf");
        when(projectResourceService.listResources("proj-1")).thenReturn(List.of(res1));

        mockMvc.perform(get("/api/v1/projects/proj-1/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("sample.pdf"))
                .andExpect(jsonPath("$[0].relativePath").value("sample.pdf"))
                .andExpect(jsonPath("$[0].size").value(1024));

        verify(projectSecurityService).requirePermission("proj-1", ProjectPermission.PROJECT_READ);
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/resources returns 201 Created on file upload")
    void testUploadResource() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "dummy.txt", "text/plain", "Hello World".getBytes());
        ProjectResourceDto res = new ProjectResourceDto("dummy.txt", "dummy.txt", 11L, Instant.now(), "txt");
        when(projectResourceService.uploadResource(eq("proj-1"), any(), any())).thenReturn(res);

        mockMvc.perform(multipart("/api/v1/projects/proj-1/resources")
                        .file(file)
                        .param("subpath", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("dummy.txt"))
                .andExpect(jsonPath("$.relativePath").value("dummy.txt"));

        verify(projectSecurityService).requirePermission("proj-1", ProjectPermission.PROJECT_UPDATE);
    }

    @Test
    @DisplayName("DELETE /api/v1/projects/{projectId}/resources deletes resource file")
    void testDeleteResource() throws Exception {
        doNothing().when(projectResourceService).deleteResource("proj-1", "dummy.txt");

        mockMvc.perform(delete("/api/v1/projects/proj-1/resources")
                        .param("path", "dummy.txt"))
                .andExpect(status().isNoContent());

        verify(projectSecurityService).requirePermission("proj-1", ProjectPermission.PROJECT_UPDATE);
        verify(projectResourceService).deleteResource("proj-1", "dummy.txt");
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/resources/download downloads resource file")
    void testDownloadResource() throws Exception {
        ByteArrayResource resource = new ByteArrayResource("Dummy file content".getBytes());
        when(projectResourceService.getResourceFile("proj-1", "dummy.txt")).thenReturn(resource);

        mockMvc.perform(get("/api/v1/projects/proj-1/resources/download")
                        .param("path", "dummy.txt"))
                .andExpect(status().isOk());

        verify(projectSecurityService).requirePermission("proj-1", ProjectPermission.PROJECT_READ);
    }
}
