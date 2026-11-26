package com.openautomate.service.execution;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.execution.ExecutionSummaryResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.ValidationIssue;
import com.openautomate.model.ValidationSeverity;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.TestCaseValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExecutionServiceTest {

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private TestCaseService testCaseService;

    @Mock
    private TestCaseValidationService validationService;

    @Mock
    private ObjectRepositoryFilesystemService objectFilesystemService;

    @Mock
    private StepExecutor stepExecutor;

    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @org.junit.jupiter.api.io.TempDir
    Path tempDir;

    private ExecutionService executionService;

    private Project testProject;
    private TestCase validTestCase;

    @BeforeEach
    void setUp() {
        executionService = new ExecutionService(
                projectRegistryService,
                testCaseService,
                validationService,
                objectFilesystemService,
                stepExecutor,
                securityService
        );

        testProject = new Project("p1", "TestProject", "Desc", com.openautomate.model.ProjectType.WEB, tempDir.toString(), java.time.Instant.now(), java.time.Instant.now());
        validTestCase = new TestCase(
                "tc-1",
                "Sample Test",
                "Desc",
                List.of("smoke"),
                List.of(new ActionNode("step-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))),
                "2026-10-20T00:00:00Z",
                "2026-10-20T00:00:00Z"
        );
    }

    @Test
    void throwsProjectNotFoundWhenProjectDoesNotExist() {
        when(projectRegistryService.findById("unknown")).thenReturn(Optional.empty());

        assertThrows(ProjectNotFoundException.class, () ->
                executionService.startExecution("unknown", "tc-1", new ExecutionRequest(), false));
    }

    @Test
    void throwsTestCaseValidationExceptionWhenDraftContainsErrors() {
        when(projectRegistryService.findById("p1")).thenReturn(Optional.of(testProject));
        when(testCaseService.getTestCaseEntity("p1", "tc-1")).thenReturn(validTestCase);
        when(objectFilesystemService.getObjectsDirectory(any(Path.class))).thenReturn(Path.of("/tmp/proj1/objects"));
        when(objectFilesystemService.readAllObjects(any(Path.class))).thenReturn(List.of());

        TestCaseValidationResult invalidResult = new TestCaseValidationResult(
                List.of(new ValidationIssue("step-1", 1, "url", "Missing URL parameter", ValidationSeverity.ERROR))
        );
        when(validationService.validate(eq(validTestCase), any(Set.class))).thenReturn(invalidResult);

        assertThrows(TestCaseValidationException.class, () ->
                executionService.startExecution("p1", "tc-1", new ExecutionRequest(), false));
    }

    @Test
    void listsEmptyHistoryForNewProject() {
        when(projectRegistryService.findById("p1")).thenReturn(Optional.of(testProject));

        List<ExecutionSummaryResponse> list = executionService.listExecutions("p1");
        assertNotNull(list);
        assertTrue(list.isEmpty());
    }

    @Test
    void throwsExecutionNotFoundWhenExecutionNotInProject() {
        when(projectRegistryService.findById("p1")).thenReturn(Optional.of(testProject));

        assertThrows(ExecutionNotFoundException.class, () ->
                executionService.getExecution("p1", "non-existent-id"));
    }

    @Test
    void startExecutionRecordsEffectiveSettings() {
        when(projectRegistryService.findById("p1")).thenReturn(Optional.of(testProject));
        when(testCaseService.getTestCaseEntity("p1", "tc-1")).thenReturn(validTestCase);
        when(objectFilesystemService.getObjectsDirectory(any(Path.class))).thenReturn(Path.of("/tmp/proj1/objects"));
        when(objectFilesystemService.readAllObjects(any(Path.class))).thenReturn(List.of());
        when(validationService.validate(eq(validTestCase), any(Set.class)))
                .thenReturn(new TestCaseValidationResult(List.of()));

        ExecutionRequest request = new ExecutionRequest();
        request.setScreenshotOnFailure(true);
        request.setScreenshotBeforeStep(true);
        request.setScreenshotAfterStep(false);
        request.setFullPageScreenshot(true);
        request.setTraceMode(com.openautomate.model.execution.TraceRecordingMode.ALL);

        ExecutionResponse resp = executionService.startExecution("p1", "tc-1", request, false);
        assertNotNull(resp);
        assertEquals(Boolean.TRUE, resp.getScreenshotOnFailure());
        assertEquals(Boolean.TRUE, resp.getScreenshotBeforeStep());
        assertEquals(Boolean.FALSE, resp.getScreenshotAfterStep());
        assertEquals(Boolean.TRUE, resp.getFullPageScreenshot());
        assertEquals(com.openautomate.model.execution.TraceRecordingMode.ALL, resp.getTraceMode());
    }
}
