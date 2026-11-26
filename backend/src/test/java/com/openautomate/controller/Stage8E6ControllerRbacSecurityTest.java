package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.*;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.*;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.recorder.RecordedTestCaseImportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {ProjectController.class, TestCaseController.class, ObjectRepositoryController.class})
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class Stage8E6ControllerRbacSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProjectService projectService;

    @MockitoBean
    private ProjectImportService projectImportService;

    @MockitoBean
    private TestCaseService testCaseService;

    @MockitoBean
    private RecordedTestCaseImportService recordedTestCaseImportService;

    @MockitoBean
    private ObjectRepositoryService objectRepositoryService;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private GitRepositoryService gitRepositoryService;

    @MockitoBean
    private ProjectSecurityService securityService;

    private final String projectId = "proj-rbac-1";
    private final String testCaseId = "tc-rbac-1";
    private final String objectId = "obj-rbac-1";

    @Nested
    @DisplayName("1. Project Management RBAC & Security")
    class ProjectControllerRbacTests {

        @Test
        @DisplayName("GET /api/v1/projects/{id}: Returns 403 when caller lacks PROJECT_READ")
        void getProject_forbiddenWhenLacksProjectRead() throws Exception {
            doThrow(new AccessDeniedException("Not a member of project"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.PROJECT_READ);

            mockMvc.perform(get("/api/v1/projects/{id}", projectId))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Not a member of project"));

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_READ);
            verifyNoInteractions(projectService);
        }

        @Test
        @DisplayName("GET /api/v1/projects/{id}: Returns 404 when project does not exist")
        void getProject_notFoundWhenProjectMissing() throws Exception {
            doThrow(new ProjectNotFoundException(projectId))
                    .when(securityService).requirePermission(projectId, ProjectPermission.PROJECT_READ);

            mockMvc.perform(get("/api/v1/projects/{id}", projectId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Project not found with ID: " + projectId));

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_READ);
        }

        @Test
        @DisplayName("GET /api/v1/projects/{id}: Returns 200 when caller has PROJECT_READ")
        void getProject_successWhenAuthorized() throws Exception {
            ProjectDetailsResponse details = new ProjectDetailsResponse(
                    projectId, "MyProject", "Desc", null, "/path", null, null, null, null, true
            );
            when(projectService.getProjectDetails(projectId)).thenReturn(details);

            mockMvc.perform(get("/api/v1/projects/{id}", projectId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(projectId));

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_READ);
        }

        @Test
        @DisplayName("GET /api/v1/projects/{id}/deletion-check: Returns 403 when caller lacks PROJECT_DELETE (MAINTAINER / VIEWER)")
        void checkDeletion_forbiddenWhenNotOwner() throws Exception {
            doThrow(new AccessDeniedException("Role MAINTAINER lacks permission PROJECT_DELETE"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);

            mockMvc.perform(get("/api/v1/projects/{id}/deletion-check", projectId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);
            verifyNoInteractions(projectService);
        }

        @Test
        @DisplayName("DELETE /api/v1/projects/{id}: Returns 403 when caller lacks PROJECT_DELETE")
        void deleteProject_forbiddenWhenNotOwner() throws Exception {
            doThrow(new AccessDeniedException("Role VIEWER lacks permission PROJECT_DELETE"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);

            mockMvc.perform(delete("/api/v1/projects/{id}", projectId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);
            verify(projectService, never()).deleteProject(any(), any());
        }

        @Test
        @DisplayName("DELETE /api/v1/projects/{id}: Returns 204 when caller has PROJECT_DELETE (OWNER)")
        void deleteProject_successWhenOwner() throws Exception {
            doNothing().when(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);

            mockMvc.perform(delete("/api/v1/projects/{id}", projectId))
                    .andExpect(status().isNoContent());

            verify(securityService).requirePermission(projectId, ProjectPermission.PROJECT_DELETE);
            verify(projectService).deleteProject(eq(projectId), any());
        }
    }

    @Nested
    @DisplayName("2. Test Case Authoring RBAC & Security")
    class TestCaseControllerRbacTests {

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/test-cases: Returns 403 when caller lacks TEST_CASE_READ")
        void listTestCases_forbiddenWhenLacksRead() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/test-cases", projectId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/test-cases/{id}: Returns 404 when test case missing in project (IDOR guard)")
        void getTestCase_notFoundWhenMissing() throws Exception {
            doNothing().when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
            when(testCaseService.getTestCase(projectId, testCaseId))
                    .thenThrow(new TestCaseNotFoundException(projectId, testCaseId));

            mockMvc.perform(get("/api/v1/projects/{projectId}/test-cases/{id}", projectId, testCaseId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Test case '" + testCaseId + "' was not found in project '" + projectId + "'"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/test-cases: Returns 403 when caller is VIEWER (lacks TEST_CASE_WRITE)")
        void createTestCase_forbiddenForViewer() throws Exception {
            CreateTestCaseRequest request = new CreateTestCaseRequest(
                    "NewCase", "Desc", List.of(),
                    List.of(new com.openautomate.model.flow.ActionNode("s-1", "Step", ActionType.OPEN_URL, null, Map.of("url", "https://test.com")))
            );

            doThrow(new AccessDeniedException("Role VIEWER lacks permission TEST_CASE_WRITE"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/test-cases: Returns 201 when caller has TEST_CASE_WRITE")
        void createTestCase_successWhenAuthorized() throws Exception {
            CreateTestCaseRequest request = new CreateTestCaseRequest(
                    "NewCase", "Desc", List.of(),
                    List.of(new com.openautomate.model.flow.ActionNode("s-1", "Step", ActionType.OPEN_URL, null, Map.of("url", "https://test.com")))
            );
            TestCaseResponse response = new TestCaseResponse(
                    "2.0", testCaseId, "NewCase", "Desc", List.of(), List.of(), "now", "now"
            );
            when(testCaseService.createTestCase(eq(projectId), any())).thenReturn(response);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(testCaseId));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        }

        @Test
        @DisplayName("PUT /api/v1/projects/{projectId}/test-cases/{id}: Returns 403 when caller lacks TEST_CASE_WRITE")
        void updateTestCase_forbiddenWhenUnauthorized() throws Exception {
            UpdateTestCaseRequest request = new UpdateTestCaseRequest(
                    "UpdatedCase", "Desc", List.of(),
                    List.of(new com.openautomate.model.flow.ActionNode("s-1", "Step", ActionType.OPEN_URL, null, Map.of("url", "https://test.com")))
            );

            doThrow(new AccessDeniedException("Role VIEWER lacks permission TEST_CASE_WRITE"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(put("/api/v1/projects/{projectId}/test-cases/{id}", projectId, testCaseId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("DELETE /api/v1/projects/{projectId}/test-cases/{id}: Returns 403 when caller lacks TEST_CASE_WRITE")
        void deleteTestCase_forbiddenWhenUnauthorized() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(delete("/api/v1/projects/{projectId}/test-cases/{id}", projectId, testCaseId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/test-cases/{id}/duplicate: Returns 403 when caller lacks TEST_CASE_WRITE")
        void duplicateTestCase_forbiddenWhenUnauthorized() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases/{id}/duplicate", projectId, testCaseId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/test-cases/{id}/validate: Returns 403 when caller lacks TEST_CASE_WRITE")
        void validateTestCase_forbiddenWhenUnauthorized() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases/{id}/validate", projectId, testCaseId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/test-cases/validate-draft: Returns 403 when caller lacks TEST_CASE_WRITE")
        void validateDraft_forbiddenWhenUnauthorized() throws Exception {
            UpdateTestCaseRequest request = new UpdateTestCaseRequest(
                    "DraftCase", "Desc", List.of(), List.of()
            );

            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases/validate-draft", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(testCaseService);
        }
    }

    @Nested
    @DisplayName("3. Object Repository RBAC & Security")
    class ObjectRepositoryControllerRbacTests {

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/objects: Returns 403 when caller lacks OBJECT_READ")
        void listObjects_forbiddenWhenUnauthorized() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/objects", projectId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
            verifyNoInteractions(objectRepositoryService);
        }

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/objects/{objectId}: Returns 404 when object missing in project (IDOR guard)")
        void getObject_notFoundWhenMissing() throws Exception {
            doNothing().when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
            when(objectRepositoryService.getObject(projectId, objectId))
                    .thenThrow(new TestObjectNotFoundException(objectId));

            mockMvc.perform(get("/api/v1/projects/{projectId}/objects/{objectId}", projectId, objectId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Test object not found with ID: " + objectId));

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/objects: Returns 403 when caller is VIEWER (lacks OBJECT_WRITE)")
        void createObject_forbiddenForViewer() throws Exception {
            CreateTestObjectRequest request = new CreateTestObjectRequest(
                    "LoginBtn", "Button", "auth",
                    List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//button", 1))
            );

            doThrow(new AccessDeniedException("Role VIEWER lacks permission OBJECT_WRITE"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/objects", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
            verifyNoInteractions(objectRepositoryService);
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/objects: Returns 201 when caller has OBJECT_WRITE")
        void createObject_successWhenAuthorized() throws Exception {
            CreateTestObjectRequest request = new CreateTestObjectRequest(
                    "LoginBtn", "Button", "auth",
                    List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//button", 1))
            );
            TestObjectResponse response = new TestObjectResponse(
                    "2.0", objectId, "LoginBtn", "Button", "auth",
                    com.openautomate.model.TargetScope.ROOT_DOCUMENT, false, Collections.emptyList(),
                    Collections.emptyList(), "now", "now"
            );
            when(objectRepositoryService.createObject(eq(projectId), any())).thenReturn(response);

            mockMvc.perform(post("/api/v1/projects/{projectId}/objects", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(objectId));

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        }

        @Test
        @DisplayName("PUT /api/v1/projects/{projectId}/objects/{objectId}: Returns 403 when caller lacks OBJECT_WRITE")
        void updateObject_forbiddenWhenUnauthorized() throws Exception {
            UpdateTestObjectRequest request = new UpdateTestObjectRequest(
                    "UpdatedBtn", "Button", "auth",
                    List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//button", 1))
            );

            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

            mockMvc.perform(put("/api/v1/projects/{projectId}/objects/{objectId}", projectId, objectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
            verifyNoInteractions(objectRepositoryService);
        }

        @Test
        @DisplayName("DELETE /api/v1/projects/{projectId}/objects/{objectId}: Returns 403 when caller lacks OBJECT_WRITE")
        void deleteObject_forbiddenWhenUnauthorized() throws Exception {
            doThrow(new AccessDeniedException("Access denied"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

            mockMvc.perform(delete("/api/v1/projects/{projectId}/objects/{objectId}", projectId, objectId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
            verifyNoInteractions(objectRepositoryService);
        }
    }
}
