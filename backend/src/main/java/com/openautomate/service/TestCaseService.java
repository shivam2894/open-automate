package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseConflictException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.TestNodeTreeWalker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service managing test cases within OpenAutomate projects.
 */
@Service
public class TestCaseService {

    private static final Logger log = LoggerFactory.getLogger(TestCaseService.class);

    private final ProjectRegistryService registryService;
    private final TestCaseFilesystemService filesystemService;
    private final ObjectRepositoryFilesystemService objectFilesystemService;
    private final TestCaseValidationService validationService;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FlowComponentFilesystemService componentFilesystemService;

    private Map<String, com.openautomate.model.flow.FlowComponent> getComponentsById(Path projectPath) {
        if (componentFilesystemService == null || projectPath == null) {
            return null;
        }
        Map<String, com.openautomate.model.flow.FlowComponent> map = new LinkedHashMap<>();
        for (com.openautomate.model.flow.FlowComponent c : componentFilesystemService.listAllComponents(projectPath)) {
            if (c != null && c.getId() != null) {
                map.put(c.getId(), c);
            }
        }
        return map;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TestCaseService(ProjectRegistryService registryService,
                           TestCaseFilesystemService filesystemService,
                           ObjectRepositoryFilesystemService objectFilesystemService,
                           TestCaseValidationService validationService,
                           com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                           com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.registryService = java.util.Objects.requireNonNull(registryService, "ProjectRegistryService must not be null");
        this.filesystemService = java.util.Objects.requireNonNull(filesystemService, "TestCaseFilesystemService must not be null");
        this.objectFilesystemService = java.util.Objects.requireNonNull(objectFilesystemService, "ObjectRepositoryFilesystemService must not be null");
        this.validationService = java.util.Objects.requireNonNull(validationService, "TestCaseValidationService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    private Path resolveProjectPath(String projectId) {
        Project project = registryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        return Path.of(project.getPath());
    }

    private Set<String> getExistingObjectIds(Path projectPath) {
        Path objectsDir = objectFilesystemService.getObjectsDirectory(projectPath);
        return objectFilesystemService.readAllObjects(objectsDir)
                .stream()
                .map(TestObject::getId)
                .collect(Collectors.toSet());
    }

    /**
     * Creates a new test case inside a project.
     */
    public TestCaseResponse createTestCase(String projectId, CreateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        String trimmedName = request.getName().trim();

        // Check for duplicate name within project (case-insensitive)
        List<TestCase> existing = filesystemService.listAllTestCases(projectPath);
        boolean duplicate = existing.stream()
                .anyMatch(tc -> tc.getName().equalsIgnoreCase(trimmedName));
        if (duplicate) {
            throw new TestCaseConflictException(projectId, trimmedName, true);
        }

        String testCaseId = UUID.randomUUID().toString();
        String now = Instant.now().toString();

        List<TestNode> nodes = sanitizeNodes(request.getNodes());

        TestCase testCase = new TestCase();
        testCase.setSchemaVersion("2.0");
        testCase.setId(testCaseId);
        testCase.setName(trimmedName);
        testCase.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        testCase.setTags(request.getTags() != null ? cleanTags(request.getTags()) : new ArrayList<>());
        testCase.setNodes(nodes);
        testCase.setDataProvider(request.getDataProvider());
        testCase.setCreatedAt(now);
        testCase.setUpdatedAt(now);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "tests/" + testCaseId + ".yaml",
                    "Create test case: " + testCase.getName(),
                    null,
                    () -> {
                        filesystemService.saveTestCase(projectPath, testCase);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestCase(projectPath, testCase);
        }
        log.info("Created test case '{}' ({}) in project {}", testCase.getName(), testCaseId, projectId);

        return toResponse(testCase);
    }

    /**
     * Lists all test cases in a project, optionally filtered by tag or search term.
     */
    public List<TestCaseSummaryResponse> listTestCases(String projectId, String tag, String search) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        Path projectPath = resolveProjectPath(projectId);
        List<TestCase> all = filesystemService.listAllTestCases(projectPath);
        Set<String> objectIds = getExistingObjectIds(projectPath);

        return all.stream()
                .filter(tc -> {
                    if (tag != null && !tag.isBlank()) {
                        return tc.getTags() != null && tc.getTags().stream().anyMatch(t -> t.equalsIgnoreCase(tag.trim()));
                    }
                    return true;
                })
                .filter(tc -> {
                    if (search != null && !search.isBlank()) {
                        String q = search.trim().toLowerCase();
                        boolean nameMatch = tc.getName().toLowerCase().contains(q);
                        boolean descMatch = tc.getDescription() != null && tc.getDescription().toLowerCase().contains(q);
                        boolean tagMatch = tc.getTags() != null && tc.getTags().stream().anyMatch(t -> t.toLowerCase().contains(q));
                        return nameMatch || descMatch || tagMatch;
                    }
                    return true;
                })
                .sorted(Comparator.comparing(TestCase::getUpdatedAt).reversed())
                .map(tc -> toSummaryResponse(tc, objectIds))
                .collect(Collectors.toList());
    }

    /**
     * Retrieves full details for a specific test case.
     */
    public TestCaseResponse getTestCase(String projectId, String testCaseId) {
        return toResponse(getTestCaseEntity(projectId, testCaseId));
    }

    /**
     * Retrieves the TestCase domain entity for a specific test case.
     */
    public TestCase getTestCaseEntity(String projectId, String testCaseId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        Path projectPath = resolveProjectPath(projectId);
        return filesystemService.readTestCase(projectPath, testCaseId)
                .orElseThrow(() -> new TestCaseNotFoundException(projectId, testCaseId));
    }

    /**
     * Updates an existing test case.
     */
    public TestCaseResponse updateTestCase(String projectId, String testCaseId, UpdateTestCaseRequest request) {
        return updateTestCase(projectId, testCaseId, request, null);
    }

    /**
     * Updates an existing test case with optimistic locking (If-Match header).
     */
    public TestCaseResponse updateTestCase(String projectId, String testCaseId, UpdateTestCaseRequest request, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestCase existing = filesystemService.readTestCase(projectPath, testCaseId)
                .orElseThrow(() -> new TestCaseNotFoundException(projectId, testCaseId));

        String trimmedName = request.getName().trim();

        // Check for duplicate name if renamed
        if (!existing.getName().equalsIgnoreCase(trimmedName)) {
            boolean duplicate = filesystemService.listAllTestCases(projectPath).stream()
                    .filter(tc -> !tc.getId().equals(testCaseId))
                    .anyMatch(tc -> tc.getName().equalsIgnoreCase(trimmedName));
            if (duplicate) {
                throw new TestCaseConflictException(projectId, trimmedName, true);
            }
        }

        List<TestNode> updatedNodes = sanitizeNodes(request.getNodes());

        existing.setSchemaVersion("2.0");
        existing.setName(trimmedName);
        existing.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        existing.setTags(request.getTags() != null ? cleanTags(request.getTags()) : new ArrayList<>());
        existing.setNodes(updatedNodes);
        existing.setDataProvider(request.getDataProvider());
        existing.setUpdatedAt(Instant.now().toString());

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "tests/" + testCaseId + ".yaml",
                    "Update test case: " + existing.getName(),
                    ifMatch,
                    () -> {
                        filesystemService.saveTestCase(projectPath, existing);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestCase(projectPath, existing);
        }
        log.info("Updated test case '{}' ({}) in project {}", existing.getName(), testCaseId, projectId);

        return toResponse(existing);
    }

    /**
     * Deletes a test case from a project.
     */
    public void deleteTestCase(String projectId, String testCaseId) {
        deleteTestCase(projectId, testCaseId, null);
    }

    /**
     * Deletes a test case from a project with optimistic locking (If-Match header).
     */
    public void deleteTestCase(String projectId, String testCaseId, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        // Ensure it exists first
        filesystemService.readTestCase(projectPath, testCaseId)
                .orElseThrow(() -> new TestCaseNotFoundException(projectId, testCaseId));

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedDeletion(
                    projectPath,
                    "tests/" + testCaseId + ".yaml",
                    "Delete test case: " + testCaseId,
                    ifMatch,
                    () -> {
                        boolean deleted = filesystemService.deleteTestCase(projectPath, testCaseId);
                        if (!deleted) {
                            throw new TestCaseNotFoundException(projectId, testCaseId);
                        }
                        return null;
                    }
            );
        } else {
            boolean deleted = filesystemService.deleteTestCase(projectPath, testCaseId);
            if (!deleted) {
                throw new TestCaseNotFoundException(projectId, testCaseId);
            }
        }
        log.info("Deleted test case {} from project {}", testCaseId, projectId);
    }

    /**
     * Duplicates an existing test case with a new ID and unique name.
     */
    public TestCaseResponse duplicateTestCase(String projectId, String testCaseId, DuplicateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestCase original = filesystemService.readTestCase(projectPath, testCaseId)
                .orElseThrow(() -> new TestCaseNotFoundException(projectId, testCaseId));

        List<TestCase> allCases = filesystemService.listAllTestCases(projectPath);

        String desiredName;
        if (request != null && request.getName() != null && !request.getName().isBlank()) {
            desiredName = request.getName().trim();
            boolean exists = allCases.stream().anyMatch(tc -> tc.getName().equalsIgnoreCase(desiredName));
            if (exists) {
                throw new TestCaseConflictException(projectId, desiredName, true);
            }
        } else {
            desiredName = generateUniqueCopyName(original.getName(), allCases);
        }

        String newId = UUID.randomUUID().toString();
        String now = Instant.now().toString();

        // Deep copy nodes with new IDs
        List<TestNode> clonedNodes = deepCloneNodes(original.getNodes(), new int[]{1});

        TestCase duplicated = new TestCase();
        duplicated.setSchemaVersion("2.0");
        duplicated.setId(newId);
        duplicated.setName(desiredName);
        duplicated.setDescription(original.getDescription());
        duplicated.setTags(original.getTags() != null ? new ArrayList<>(original.getTags()) : new ArrayList<>());
        duplicated.setNodes(clonedNodes);
        duplicated.setCreatedAt(now);
        duplicated.setUpdatedAt(now);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "tests/" + newId + ".yaml",
                    "Duplicate test case: " + duplicated.getName(),
                    null,
                    () -> {
                        filesystemService.saveTestCase(projectPath, duplicated);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestCase(projectPath, duplicated);
        }
        log.info("Duplicated test case '{}' to '{}' ({}) in project {}",
                original.getName(), duplicated.getName(), newId, projectId);

        return toResponse(duplicated);
    }

    /**
     * Validates an existing saved test case against current object repository state.
     */
    public TestCaseValidationResult validateTestCase(String projectId, String testCaseId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestCase testCase = filesystemService.readTestCase(projectPath, testCaseId)
                .orElseThrow(() -> new TestCaseNotFoundException(projectId, testCaseId));

        Set<String> objectIds = getExistingObjectIds(projectPath);
        return validationService.validate(testCase, objectIds, getComponentsById(projectPath));
    }

    /**
     * Validates an unsaved draft test case definition in-flight.
     */
    public TestCaseValidationResult validateDraft(String projectId, UpdateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);

        TestCase draft = new TestCase();
        draft.setSchemaVersion("2.0");
        draft.setName(request.getName());
        draft.setDescription(request.getDescription());
        draft.setTags(request.getTags());
        draft.setNodes(sanitizeNodes(request.getNodes()));

        Set<String> objectIds = getExistingObjectIds(projectPath);
        return validationService.validate(draft, objectIds, getComponentsById(projectPath));
    }

    // --- Helpers ---

    private List<TestNode> sanitizeNodes(List<TestNode> rawNodes) {
        if (rawNodes == null) {
            return new ArrayList<>();
        }
        int[] seq = {1};
        return deepCloneNodes(rawNodes, seq);
    }

    private List<TestNode> deepCloneNodes(List<TestNode> sourceNodes, int[] seqCounter) {
        if (sourceNodes == null) {
            return new ArrayList<>();
        }
        List<TestNode> result = new ArrayList<>();
        for (TestNode node : sourceNodes) {
            if (node == null) continue;
            if (node instanceof ActionNode src) {
                int idx = seqCounter[0]++;
                String nodeId = (src.getId() != null && !src.getId().isBlank()) ? src.getId().trim() : ("node-" + idx);
                ActionNode copy = new ActionNode(
                        nodeId,
                        src.getName() != null ? src.getName().trim() : null,
                        src.getAction(),
                        src.getObjectId() != null ? src.getObjectId().trim() : null,
                        src.getParameters()
                );
                copy.setDescription(src.getDescription());
                copy.setDisabled(src.isDisabled());
                copy.setSensitiveParameterKeys(src.getSensitiveParameterKeys());
                copy.setNonSensitiveParameterKeys(src.getNonSensitiveParameterKeys());
                result.add(copy);
            } else {
                result.add(node);
            }
        }
        return result;
    }

    private List<String> cleanTags(List<String> raw) {
        return raw.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
    }

    private String generateUniqueCopyName(String baseName, List<TestCase> allCases) {
        String candidate = "Copy of " + baseName;
        boolean exists = allCases.stream().anyMatch(tc -> tc.getName().equalsIgnoreCase(candidate));
        if (!exists) {
            return candidate;
        }

        int counter = 1;
        while (true) {
            String suffixed = candidate + " (" + counter + ")";
            boolean match = allCases.stream().anyMatch(tc -> tc.getName().equalsIgnoreCase(suffixed));
            if (!match) {
                return suffixed;
            }
            counter++;
        }
    }

    private TestCaseSummaryResponse toSummaryResponse(TestCase tc, Set<String> objectIds) {
        boolean isValid = false;
        try {
            boolean hasUnassociatedUpload = false;
            for (ActionNode step : TestNodeTreeWalker.collectActionNodes(tc.getNodes())) {
                if (step.getAction() == com.openautomate.model.ActionType.UPLOAD_FILE) {
                    Map<String, Object> p = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
                    boolean isClear = Boolean.parseBoolean(String.valueOf(p.get("clear")));
                    Object upFp = p.get("filePath");
                    Object upFps = p.get("filePaths");
                    boolean hasUpFp = upFp != null && !String.valueOf(upFp).isBlank();
                    boolean hasUpFps = upFps instanceof List<?> upList && !upList.isEmpty();
                    if (!isClear && (!hasUpFp && !hasUpFps)) {
                        hasUnassociatedUpload = true;
                        break;
                    }
                }
            }
            isValid = validationService.validate(tc, objectIds).isValid() && !hasUnassociatedUpload;
        } catch (Exception e) {
            log.warn("Failed to validate test case {} for summary view: {}", tc.getId(), e.getMessage());
        }
        int actionCount = TestNodeTreeWalker.countActionNodes(tc.getNodes());
        int totalNodes = TestNodeTreeWalker.countTotalNodes(tc.getNodes());
        return new TestCaseSummaryResponse(
                tc.getId(),
                tc.getName(),
                tc.getDescription(),
                tc.getTags(),
                actionCount,
                totalNodes,
                tc.getCreatedAt(),
                tc.getUpdatedAt(),
                isValid
        );
    }

    private TestCaseResponse toResponse(TestCase tc) {
        TestCaseResponse res = new TestCaseResponse(
                tc.getSchemaVersion() != null ? tc.getSchemaVersion() : "2.0",
                tc.getId(),
                tc.getName(),
                tc.getDescription(),
                tc.getTags(),
                tc.getNodes(),
                tc.getCreatedAt(),
                tc.getUpdatedAt()
        );
        res.setImportReceipt(tc.getImportReceipt());
        res.setDataProvider(tc.getDataProvider());
        return res;
    }
}
