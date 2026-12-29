package com.openautomate.service.suite;

import com.openautomate.dto.suite.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestSuiteConflictException;
import com.openautomate.exception.TestSuiteNotFoundException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.TestObject;
import com.openautomate.model.ValidationIssue;
import com.openautomate.model.ValidationSeverity;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteNotificationConfig;
import com.openautomate.model.suite.SuiteValidationResult;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.model.suite.TestSuiteTestCaseLink;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * High-level service handling CRUD, validation, duplication, and ordering
 * of Test Suites within OpenAutomate projects.
 */
@Service
public class TestSuiteService {

    private static final Logger log = LoggerFactory.getLogger(TestSuiteService.class);

    private final ProjectRegistryService registryService;
    private final TestSuiteFilesystemService filesystemService;
    private final TestCaseFilesystemService testCaseFilesystemService;
    private final ObjectRepositoryFilesystemService objectFilesystemService;
    private final TestCaseValidationService testCaseValidationService;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private com.openautomate.repository.DatasetJpaRepository datasetRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDatasetRepository(com.openautomate.repository.DatasetJpaRepository datasetRepository) {
        this.datasetRepository = datasetRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TestSuiteService(ProjectRegistryService registryService,
                            TestSuiteFilesystemService filesystemService,
                            TestCaseFilesystemService testCaseFilesystemService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            TestCaseValidationService testCaseValidationService,
                            com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.registryService = java.util.Objects.requireNonNull(registryService, "ProjectRegistryService must not be null");
        this.filesystemService = java.util.Objects.requireNonNull(filesystemService, "TestSuiteFilesystemService must not be null");
        this.testCaseFilesystemService = java.util.Objects.requireNonNull(testCaseFilesystemService, "TestCaseFilesystemService must not be null");
        this.objectFilesystemService = java.util.Objects.requireNonNull(objectFilesystemService, "ObjectRepositoryFilesystemService must not be null");
        this.testCaseValidationService = java.util.Objects.requireNonNull(testCaseValidationService, "TestCaseValidationService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    public TestSuiteService(ProjectRegistryService registryService,
                            TestSuiteFilesystemService filesystemService,
                            TestCaseFilesystemService testCaseFilesystemService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            TestCaseValidationService testCaseValidationService,
                            com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                            com.openautomate.service.auth.ProjectSecurityService securityService,
                            com.openautomate.repository.DatasetJpaRepository datasetRepository) {
        this(registryService, filesystemService, testCaseFilesystemService, objectFilesystemService, testCaseValidationService, gitRepositoryService, securityService);
        this.datasetRepository = datasetRepository;
    }

    public TestSuiteService(ProjectRegistryService registryService,
                            TestSuiteFilesystemService filesystemService,
                            TestCaseFilesystemService testCaseFilesystemService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            TestCaseValidationService testCaseValidationService,
                            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(registryService, filesystemService, testCaseFilesystemService, objectFilesystemService, testCaseValidationService, null, securityService);
    }

    private Path resolveProjectPath(String projectId) {
        Project project = registryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        return Path.of(project.getPath());
    }

    /**
     * Creates a new test suite inside a project.
     */
    public TestSuiteResponse createTestSuite(String projectId, CreateTestSuiteRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        String trimmedName = request.getName() != null ? request.getName().trim() : "";
        if (trimmedName.isEmpty()) {
            throw new TestSuiteValidationException("Test suite name cannot be empty");
        }

        // Check for duplicate name within project (case-insensitive)
        List<TestSuite> existing = filesystemService.listAllTestSuites(projectPath);
        boolean duplicate = existing.stream()
                .anyMatch(s -> s.getName().equalsIgnoreCase(trimmedName));
        if (duplicate) {
            throw new TestSuiteConflictException(projectId, trimmedName, true);
        }

        // Validate any initial testCaseIds if supplied
        List<TestSuiteTestCaseLink> links = new ArrayList<>();
        if (request.getTestCaseIds() != null && !request.getTestCaseIds().isEmpty()) {
            Set<String> seenIds = new HashSet<>();
            int order = 1;
            for (String tcId : request.getTestCaseIds()) {
                if (tcId == null || tcId.isBlank()) continue;
                String trimmedTcId = tcId.trim();
                if (!seenIds.add(trimmedTcId)) {
                    throw new TestSuiteValidationException("Duplicate test case reference in suite: " + trimmedTcId);
                }
                // Verify test case exists in project
                if (testCaseFilesystemService.readTestCase(projectPath, trimmedTcId).isEmpty()) {
                    throw new TestCaseNotFoundException(projectId, trimmedTcId);
                }
                links.add(new TestSuiteTestCaseLink(UUID.randomUUID().toString(), trimmedTcId, order++));
            }
        }

        String suiteId = "suite-" + UUID.randomUUID().toString().substring(0, 12);
        String now = Instant.now().toString();

        int workers = (request.getParallelWorkers() != null) ? request.getParallelWorkers() : 1;
        if (workers < 1 || workers > 8) {
            throw new TestSuiteValidationException("parallelWorkers must be between 1 and 8 (received " + workers + ")");
        }
        SuiteBrowserMode mode = request.getBrowserMode() != null ? request.getBrowserMode() : SuiteBrowserMode.ISOLATED;
        if (workers > 1 && mode == SuiteBrowserMode.SHARED_SESSION) {
            throw new TestSuiteValidationException("Parallel execution (parallelWorkers=" + workers + ") requires ISOLATED browser mode and is incompatible with SHARED_SESSION.");
        }

        TestSuite suite = new TestSuite();
        suite.setSchemaVersion("1.0");
        suite.setId(suiteId);
        suite.setName(trimmedName);
        suite.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        suite.setTags(cleanTags(request.getTags()));
        suite.setFailurePolicy(request.getFailurePolicy() != null ? request.getFailurePolicy() : FailurePolicy.CONTINUE_ON_FAILURE);
        suite.setBrowserMode(mode);
        suite.setBrowser(request.getBrowser() != null ? request.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        suite.setParallelWorkers(workers);
        suite.setNotifications(normalizeAndValidateNotifications(request.getNotifications()));
        suite.setTestCases(links);
        suite.setCreatedAt(now);
        suite.setUpdatedAt(now);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "suites/" + suiteId + ".yaml",
                    "Create test suite: " + suite.getName(),
                    null,
                    () -> {
                        filesystemService.saveTestSuite(projectPath, suite);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestSuite(projectPath, suite);
        }
        return resolveResponse(projectPath, suite);
    }

    /**
     * Retrieves a test suite entity by ID.
     */
    public TestSuite getTestSuiteEntity(String projectId, String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_READ);
        Path projectPath = resolveProjectPath(projectId);
        return filesystemService.readTestSuite(projectPath, suiteId)
                .orElseThrow(() -> new TestSuiteNotFoundException(projectId, suiteId));
    }

    /**
     * Retrieves a test suite response by ID, enriched with resolved test case names.
     */
    public TestSuiteResponse getTestSuite(String projectId, String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_READ);
        Path projectPath = resolveProjectPath(projectId);
        TestSuite suite = getTestSuiteEntity(projectId, suiteId);
        return resolveResponse(projectPath, suite);
    }

    /**
     * Lists all test suites belonging to a project.
     */
    public List<TestSuiteResponse> listTestSuites(String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_READ);
        Path projectPath = resolveProjectPath(projectId);
        List<TestSuite> suites = filesystemService.listAllTestSuites(projectPath);
        return suites.stream()
                .sorted(Comparator.comparing(TestSuite::getName, String.CASE_INSENSITIVE_ORDER))
                .map(suite -> resolveResponse(projectPath, suite))
                .collect(Collectors.toList());
    }

    /**
     * Updates an existing test suite.
     */
    public TestSuiteResponse updateTestSuite(String projectId, String suiteId, UpdateTestSuiteRequest request) {
        return updateTestSuite(projectId, suiteId, request, null);
    }

    /**
     * Updates an existing test suite with optimistic concurrency (If-Match header).
     */
    public TestSuiteResponse updateTestSuite(String projectId, String suiteId, UpdateTestSuiteRequest request, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestSuite suite = getTestSuiteEntity(projectId, suiteId);

        String trimmedName = request.getName() != null ? request.getName().trim() : "";
        if (trimmedName.isEmpty()) {
            throw new TestSuiteValidationException("Test suite name cannot be empty");
        }

        // Check for duplicate name if changed
        if (!suite.getName().equalsIgnoreCase(trimmedName)) {
            boolean duplicate = filesystemService.listAllTestSuites(projectPath).stream()
                    .filter(s -> !s.getId().equals(suiteId))
                    .anyMatch(s -> s.getName().equalsIgnoreCase(trimmedName));
            if (duplicate) {
                throw new TestSuiteConflictException(projectId, trimmedName, true);
            }
        }

        // Validate test case links
        List<TestSuiteTestCaseLink> links = new ArrayList<>();
        if (request.getTestCases() != null) {
            Set<String> seenTcIds = new HashSet<>();
            int order = 1;
            for (TestSuiteTestCaseLinkDto dto : request.getTestCases()) {
                if (dto == null || dto.getTestCaseId() == null || dto.getTestCaseId().isBlank()) {
                    continue;
                }
                String tcId = dto.getTestCaseId().trim();
                if (!seenTcIds.add(tcId)) {
                    throw new TestSuiteValidationException("Duplicate test case reference in suite: " + tcId);
                }
                if (testCaseFilesystemService.readTestCase(projectPath, tcId).isEmpty()) {
                    throw new TestCaseNotFoundException(projectId, tcId);
                }
                String linkId = (dto.getId() != null && !dto.getId().isBlank()) ? dto.getId() : UUID.randomUUID().toString();
                TestSuiteTestCaseLink link = new TestSuiteTestCaseLink(linkId, tcId, order++);
                link.setDataProvider(dto.getDataProvider());
                links.add(link);
            }
        }

        suite.setName(trimmedName);
        suite.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        suite.setTags(cleanTags(request.getTags()));
        if (request.getFailurePolicy() != null) {
            suite.setFailurePolicy(request.getFailurePolicy());
        }
        if (request.getBrowserMode() != null) {
            suite.setBrowserMode(request.getBrowserMode());
        }
        if (request.getBrowser() != null) {
            suite.setBrowser(request.getBrowser());
        }
        if (request.getParallelWorkers() != null) {
            int workers = request.getParallelWorkers();
            if (workers < 1 || workers > 8) {
                throw new TestSuiteValidationException("parallelWorkers must be between 1 and 8 (received " + workers + ")");
            }
            suite.setParallelWorkers(workers);
        }
        if (suite.getParallelWorkers() > 1 && suite.getBrowserMode() == SuiteBrowserMode.SHARED_SESSION) {
            throw new TestSuiteValidationException("Parallel execution (parallelWorkers=" + suite.getParallelWorkers() + ") requires ISOLATED browser mode and is incompatible with SHARED_SESSION.");
        }
        if (request.getNotifications() != null) {
            suite.setNotifications(normalizeAndValidateNotifications(request.getNotifications()));
        }
        suite.setTestCases(links);
        suite.setUpdatedAt(Instant.now().toString());

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "suites/" + suiteId + ".yaml",
                    "Update test suite: " + suite.getName(),
                    ifMatch,
                    () -> {
                        filesystemService.saveTestSuite(projectPath, suite);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestSuite(projectPath, suite);
        }
        return resolveResponse(projectPath, suite);
    }

    /**
     * Deletes a test suite safely without deleting test cases or objects.
     */
    public void deleteTestSuite(String projectId, String suiteId) {
        deleteTestSuite(projectId, suiteId, null);
    }

    /**
     * Deletes a test suite safely with optimistic concurrency (If-Match header).
     */
    public void deleteTestSuite(String projectId, String suiteId, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        // Verify existence
        getTestSuiteEntity(projectId, suiteId);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedDeletion(
                    projectPath,
                    "suites/" + suiteId + ".yaml",
                    "Delete test suite: " + suiteId,
                    ifMatch,
                    () -> {
                        boolean deleted = filesystemService.deleteTestSuite(projectPath, suiteId);
                        if (!deleted) {
                            throw new TestSuiteNotFoundException(projectId, suiteId);
                        }
                        return null;
                    }
            );
        } else {
            boolean deleted = filesystemService.deleteTestSuite(projectPath, suiteId);
            if (!deleted) {
                throw new TestSuiteNotFoundException(projectId, suiteId);
            }
        }
        log.info("Deleted test suite '{}' from project '{}'", suiteId, projectId);
    }

    /**
     * Duplicates an existing test suite with a new unique ID and duplicate name.
     */
    public TestSuiteResponse duplicateTestSuite(String projectId, String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestSuite original = getTestSuiteEntity(projectId, suiteId);

        List<TestSuite> allSuites = filesystemService.listAllTestSuites(projectPath);
        String newName = generateDuplicateName(original.getName(), allSuites);
        String newId = "suite-" + UUID.randomUUID().toString().substring(0, 12);
        String now = Instant.now().toString();

        List<TestSuiteTestCaseLink> clonedLinks = new ArrayList<>();
        if (original.getTestCases() != null) {
            for (TestSuiteTestCaseLink link : original.getTestCases()) {
                clonedLinks.add(new TestSuiteTestCaseLink(UUID.randomUUID().toString(), link.getTestCaseId(), link.getOrder()));
            }
        }

        TestSuite duplicate = new TestSuite();
        duplicate.setSchemaVersion(original.getSchemaVersion());
        duplicate.setId(newId);
        duplicate.setName(newName);
        duplicate.setDescription(original.getDescription());
        duplicate.setTags(new ArrayList<>(original.getTags()));
        duplicate.setFailurePolicy(original.getFailurePolicy());
        duplicate.setBrowserMode(original.getBrowserMode() != null ? original.getBrowserMode() : SuiteBrowserMode.ISOLATED);
        duplicate.setParallelWorkers(original.getParallelWorkers());
        if (original.getNotifications() != null) {
            duplicate.setNotifications(original.getNotifications().copy());
        }
        duplicate.setTestCases(clonedLinks);
        duplicate.setCreatedAt(now);
        duplicate.setUpdatedAt(now);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "suites/" + newId + ".yaml",
                    "Duplicate test suite: " + duplicate.getName(),
                    null,
                    () -> {
                        filesystemService.saveTestSuite(projectPath, duplicate);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestSuite(projectPath, duplicate);
        }
        return resolveResponse(projectPath, duplicate);
    }

    /**
     * Reorders test cases within a suite preserving explicitly ordered link IDs.
     */
    public TestSuiteResponse reorderTestCases(String projectId, String suiteId, ReorderTestCasesRequest request) {
        return reorderTestCases(projectId, suiteId, request, null);
    }

    /**
     * Reorders test cases within a suite with optimistic concurrency (If-Match header).
     */
    public TestSuiteResponse reorderTestCases(String projectId, String suiteId, ReorderTestCasesRequest request, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestSuite suite = getTestSuiteEntity(projectId, suiteId);

        if (request.getOrderedLinkIds() == null || request.getOrderedLinkIds().isEmpty()) {
            throw new TestSuiteValidationException("Ordered link IDs cannot be empty");
        }

        Map<String, TestSuiteTestCaseLink> linkMap = suite.getTestCases().stream()
                .collect(Collectors.toMap(TestSuiteTestCaseLink::getId, l -> l, (a, b) -> a));

        List<TestSuiteTestCaseLink> reordered = new ArrayList<>();
        int order = 1;
        for (String linkId : request.getOrderedLinkIds()) {
            TestSuiteTestCaseLink link = linkMap.get(linkId);
            if (link == null) {
                throw new TestSuiteValidationException("Link ID '" + linkId + "' is not present in test suite '" + suiteId + "'");
            }
            link.setOrder(order++);
            reordered.add(link);
        }

        if (reordered.size() != suite.getTestCases().size()) {
            throw new TestSuiteValidationException("Reorder request count does not match existing test case links count");
        }

        suite.setTestCases(reordered);
        suite.setUpdatedAt(Instant.now().toString());

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "suites/" + suiteId + ".yaml",
                    "Reorder test cases in suite: " + suite.getName(),
                    ifMatch,
                    () -> {
                        filesystemService.saveTestSuite(projectPath, suite);
                        return null;
                    }
            );
        } else {
            filesystemService.saveTestSuite(projectPath, suite);
        }
        return resolveResponse(projectPath, suite);
    }

    /**
     * Validates a suite structurally, ensuring all referenced test cases and objects exist
     * and that test steps are valid.
     */
    public SuiteValidationResult validateSuite(String projectId, String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        TestSuite suite = getTestSuiteEntity(projectId, suiteId);
        return validateSuiteDefinition(projectPath, suite);
    }

    public SuiteValidationResult validateSuiteDefinition(Path projectPath, TestSuite suite) {
        List<ValidationIssue> issues = new ArrayList<>();

        if (suite.getName() == null || suite.getName().trim().isEmpty()) {
            issues.add(new ValidationIssue("name", "Suite name cannot be empty", ValidationSeverity.ERROR));
        }

        if (suite.getSchemaVersion() == null || !suite.getSchemaVersion().equals("1.0")) {
            issues.add(new ValidationIssue("schemaVersion", "Unsupported suite schema version: " + suite.getSchemaVersion(), ValidationSeverity.ERROR));
        }

        if (suite.getFailurePolicy() == null) {
            issues.add(new ValidationIssue("failurePolicy", "Failure policy must be defined", ValidationSeverity.ERROR));
        }

        int workers = suite.getParallelWorkers();
        if (workers < 1 || workers > 8) {
            issues.add(new ValidationIssue("parallelWorkers", "Parallel workers must be between 1 and 8 (found: " + workers + ")", ValidationSeverity.ERROR));
        }
        if (workers > 1 && suite.getBrowserMode() == SuiteBrowserMode.SHARED_SESSION) {
            issues.add(new ValidationIssue("browserMode", "Parallel execution (parallelWorkers=" + workers + ") requires ISOLATED browser mode and is incompatible with SHARED_SESSION", ValidationSeverity.ERROR));
        }

        List<TestSuiteTestCaseLink> links = suite.getTestCases();
        if (links == null || links.isEmpty()) {
            issues.add(new ValidationIssue("testCases", "Suite must contain at least one test case", ValidationSeverity.ERROR));
            return new SuiteValidationResult(issues);
        }

        // Get existing object IDs for step validation
        Path objectsDir = objectFilesystemService.getObjectsDirectory(projectPath);
        Set<String> objectIds = objectFilesystemService.readAllObjects(objectsDir).stream()
                .map(TestObject::getId)
                .collect(Collectors.toSet());

        Set<String> seenIds = new HashSet<>();
        for (int i = 0; i < links.size(); i++) {
            TestSuiteTestCaseLink link = links.get(i);
            String tcId = link.getTestCaseId();
            if (tcId == null || tcId.isBlank()) {
                issues.add(new ValidationIssue("testCases[" + i + "].testCaseId", "Test case reference cannot be empty", ValidationSeverity.ERROR));
                continue;
            }

            if (!seenIds.add(tcId)) {
                issues.add(new ValidationIssue("testCases[" + i + "].testCaseId", "Duplicate test case reference: " + tcId, ValidationSeverity.ERROR));
            }

            Optional<TestCase> tcOpt = testCaseFilesystemService.readTestCase(projectPath, tcId);
            if (tcOpt.isEmpty()) {
                issues.add(new ValidationIssue("testCases[" + i + "].testCaseId", "Referenced test case '" + tcId + "' does not exist", ValidationSeverity.ERROR));
            } else {
                TestCase tc = tcOpt.get();
                TestCaseValidationResult tcVal = testCaseValidationService.validate(tc, objectIds);
                if (!tcVal.isValid()) {
                    for (ValidationIssue tcIssue : tcVal.getIssues()) {
                        issues.add(new ValidationIssue("testCases[" + i + "]." + tcIssue.getField(),
                                "Test case '" + tc.getName() + "': " + tcIssue.getMessage(),
                                tcIssue.getSeverity()));
                    }
                }
            }

            if (link.getDataProvider() != null) {
                com.openautomate.model.data.DataProviderConfig dp = link.getDataProvider();
                if (dp.getDatasetId() == null || dp.getDatasetId().isBlank()) {
                    issues.add(new ValidationIssue("testCases[" + i + "].dataProvider.datasetId", "Data provider dataset ID cannot be empty", ValidationSeverity.ERROR));
                } else if (datasetRepository != null) {
                    if (datasetRepository.findById(dp.getDatasetId().trim()).isEmpty()) {
                        issues.add(new ValidationIssue("testCases[" + i + "].dataProvider.datasetId", "Dataset not found: " + dp.getDatasetId(), ValidationSeverity.ERROR));
                    }
                }
            }
        }

        return new SuiteValidationResult(issues);
    }

    private TestSuiteResponse resolveResponse(Path projectPath, TestSuite suite) {
        List<TestSuiteTestCaseLinkResponse> resolvedLinks = new ArrayList<>();
        if (suite.getTestCases() != null) {
            for (TestSuiteTestCaseLink link : suite.getTestCases()) {
                Optional<TestCase> tcOpt = testCaseFilesystemService.readTestCase(projectPath, link.getTestCaseId());
                String tcName = tcOpt.map(TestCase::getName).orElse("Missing Test Case (" + link.getTestCaseId() + ")");
                boolean exists = tcOpt.isPresent();
                resolvedLinks.add(new TestSuiteTestCaseLinkResponse(
                        link.getId(),
                        link.getTestCaseId(),
                        tcName,
                        link.getOrder(),
                        exists,
                        link.getDataProvider()
                ));
            }
        }
        return TestSuiteResponse.fromDomain(suite, resolvedLinks);
    }

    private String generateDuplicateName(String baseName, List<TestSuite> existing) {
        Set<String> names = existing.stream()
                .map(s -> s.getName().toLowerCase())
                .collect(Collectors.toSet());

        String candidate = baseName + " (Copy)";
        if (!names.contains(candidate.toLowerCase())) {
            return candidate;
        }

        int index = 2;
        while (names.contains((baseName + " (Copy " + index + ")").toLowerCase())) {
            index++;
        }
        return baseName + " (Copy " + index + ")";
    }

    private static final java.util.regex.Pattern EMAIL_PATTERN =
            java.util.regex.Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private SuiteNotificationConfig normalizeAndValidateNotifications(SuiteNotificationConfig raw) {
        if (raw == null) {
            return null;
        }
        List<String> cleanedEmails = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (raw.getRecipientEmails() != null) {
            for (String email : raw.getRecipientEmails()) {
                if (email == null) continue;
                String normalized = email.trim().toLowerCase(Locale.ROOT);
                if (normalized.isEmpty()) continue;
                if (!EMAIL_PATTERN.matcher(normalized).matches()) {
                    throw new TestSuiteValidationException("Invalid notification email address: " + email.trim());
                }
                if (seen.add(normalized)) {
                    cleanedEmails.add(normalized);
                }
            }
        }
        if (cleanedEmails.size() > 20) {
            throw new TestSuiteValidationException("Maximum of 20 notification email recipients is allowed.");
        }
        if (raw.isEmailEnabled() && cleanedEmails.isEmpty()) {
            throw new TestSuiteValidationException("At least one recipient email is required when email notifications are enabled.");
        }
        return new SuiteNotificationConfig(raw.isEmailEnabled(), cleanedEmails, raw.getNotifyOn());
    }

    private List<String> cleanTags(List<String> rawTags) {
        if (rawTags == null) return new ArrayList<>();
        return rawTags.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(t -> !t.isEmpty())
                .distinct()
                .collect(Collectors.toList());
    }
}
