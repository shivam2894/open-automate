package com.openautomate.service;

import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.UpdateTestObjectRequest;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestObject;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ObjectRepositoryServiceSecurityTest {

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private ObjectRepositoryFilesystemService filesystemService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private ProjectSecurityService securityService;

    private ObjectRepositoryService objectRepositoryService;

    private final String projectId = "proj-or-sec-1";
    private final String objectId = "obj-sec-1";
    private final Path projectPath = Path.of("/workspace/proj-or-sec-1");
    private final Path objectsDir = projectPath.resolve("objects");

    @BeforeEach
    void setUp() {
        objectRepositoryService = new ObjectRepositoryService(
                projectRegistryService,
                filesystemService,
                gitRepositoryService,
                securityService
        );
    }

    private void mockProjectExists() {
        Project project = new Project(projectId, "ORSecurityProject", "Desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @Test
    @DisplayName("createObject: Enforces OBJECT_WRITE and blocks mutation if permission denied")
    void createObject_enforcesPermission() {
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "SubmitBtn", "Button", "buttons",
                List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//button[@id='submit']", 1))
        );

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

        assertThatThrownBy(() -> objectRepositoryService.createObject(projectId, request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }

    @Test
    @DisplayName("createObject: Succeeds and saves object when OBJECT_WRITE granted")
    void createObject_successWhenAuthorized() {
        mockProjectExists();
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "SubmitBtn", "Button", "buttons",
                List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//button[@id='submit']", 1))
        );
        when(filesystemService.getObjectsDirectory(projectPath)).thenReturn(objectsDir);
        when(filesystemService.readAllObjects(objectsDir)).thenReturn(Collections.emptyList());

        TestObjectResponse response = objectRepositoryService.createObject(projectId, request);

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("SubmitBtn");
        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        verify(gitRepositoryService).executeGuardedMutation(eq(projectPath), any(), any(), eq(null), any());
    }

    @Test
    @DisplayName("listObjects: Enforces OBJECT_READ and blocks access if permission denied")
    void listObjects_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_READ);

        assertThatThrownBy(() -> objectRepositoryService.listObjects(projectId, null))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("getObject: Enforces OBJECT_READ and blocks access if permission denied")
    void getObject_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_READ);

        assertThatThrownBy(() -> objectRepositoryService.getObject(projectId, objectId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("getObject: Throws TestObjectNotFoundException when object does not exist in target project (IDOR prevention)")
    void getObject_throwsNotFoundWhenNotInProject() {
        mockProjectExists();
        when(filesystemService.getObjectsDirectory(projectPath)).thenReturn(objectsDir);
        when(filesystemService.readObject(objectsDir, objectId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> objectRepositoryService.getObject(projectId, objectId))
                .isInstanceOf(TestObjectNotFoundException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
    }

    @Test
    @DisplayName("getAllObjects: Enforces OBJECT_READ and blocks access if permission denied")
    void getAllObjects_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_READ);

        assertThatThrownBy(() -> objectRepositoryService.getAllObjects(projectId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_READ);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("updateObject: Enforces OBJECT_WRITE and blocks mutation if permission denied")
    void updateObject_enforcesPermission() {
        UpdateTestObjectRequest request = new UpdateTestObjectRequest(
                "UpdatedName", "Desc", "cat",
                List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//div", 1))
        );

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

        assertThatThrownBy(() -> objectRepositoryService.updateObject(projectId, objectId, request))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }

    @Test
    @DisplayName("deleteObject: Enforces OBJECT_WRITE and blocks deletion if permission denied")
    void deleteObject_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

        assertThatThrownBy(() -> objectRepositoryService.deleteObject(projectId, objectId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }
}
