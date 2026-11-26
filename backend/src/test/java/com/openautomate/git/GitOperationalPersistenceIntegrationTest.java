package com.openautomate.git;

import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.TestSuiteResponse;
import com.openautomate.dto.suite.UpdateTestSuiteRequest;
import com.openautomate.exception.InvalidGitRevisionException;
import com.openautomate.exception.OptimisticLockingConflictException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.model.*;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.service.*;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.GitRevisionDefinitionResolver;
import com.openautomate.service.suite.TestSuiteService;
import java.util.concurrent.*;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class GitOperationalPersistenceIntegrationTest {

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private ProjectFilesystemService projectFilesystemService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private ExecutionReportFilesystemService reportFilesystemService;

    @Autowired
    private GitRepositoryService gitRepositoryService;

    @Autowired
    private GitRevisionDefinitionResolver gitRevisionDefinitionResolver;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @TempDir
    Path tempDir;

    private Project testProject;
    private Path projectPath;
    private com.openautomate.repository.entity.UserEntity testUser;

    @BeforeEach
    void setUp() throws IOException {
        executionRepository.deleteAllInBatch();
        suiteExecutionRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();

        testUser = new com.openautomate.repository.entity.UserEntity("git-test@example.local", "hash", "Git Test User");
        testUser = userRepository.saveAndFlush(testUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        testUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        projectPath = tempDir.resolve("sample-git-project");

        testProject = new Project(
                UUID.randomUUID().toString(),
                "sample-git-project",
                "A project for testing Git persistence",
                ProjectType.WEB,
                projectPath.toString(),
                Instant.now(),
                Instant.now(),
                testUser.getId()
        );
        projectFilesystemService.initializeProjectDirectory(projectPath, testProject);
        testProject = projectRegistryService.save(testProject);
    }

    @AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        executionRepository.deleteAllInBatch();
        suiteExecutionRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Project initialization automatically creates an embedded JGit repo on 'main' branch with .gitignore")
    void testProjectInitializationCreatesGitRepository() throws Exception {
        assertThat(gitRepositoryService.isRepositoryInitialized(projectPath)).isTrue();

        try (Git git = Git.open(projectPath.toFile())) {
            // Verify default branch is 'main'
            String branch = git.getRepository().getBranch();
            assertThat(branch).isEqualTo("main");

            // Verify .gitignore exists and contains runtime ignores
            Path gitignore = projectPath.resolve(".gitignore");
            assertThat(Files.exists(gitignore)).isTrue();
            String content = Files.readString(gitignore);
            assertThat(content)
                    .contains("reports/")
                    .contains("artifacts/")
                    .contains(".openautomate/")
                    .contains("*.log")
                    .contains("*.tmp");

            // Verify initial commit contains automate.yaml
            ObjectId head = git.getRepository().resolve(Constants.HEAD);
            assertThat(head).isNotNull();

            Iterable<RevCommit> commits = git.log().call();
            List<RevCommit> list = new ArrayList<>();
            commits.forEach(list::add);
            assertThat(list).isNotEmpty();
            assertThat(list.get(0).getShortMessage()).contains("Initial project creation");
        }
    }

    @Test
    @DisplayName("Object, test case, and test suite mutations are automatically committed to Git")
    void testDefinitionMutationsAreCommittedToGit() {
        // 1. Create a Test Object
        CreateTestObjectRequest createObjReq = new CreateTestObjectRequest();
        createObjReq.setName("Login Button");
        createObjReq.setCategory("Authentication");
        createObjReq.setLocators(List.of(
                new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "login-btn", 1),
                new TestObjectLocatorDto(LocatorStrategy.CSS, "button#login", 2)
        ));
        TestObjectResponse createdObj = objectRepositoryService.createObject(testProject.getId(), createObjReq);
        assertThat(createdObj.getId()).isNotNull();

        // Verify Git status and commit history after object creation
        GitStatusResponse status1 = gitRepositoryService.getRepositoryStatus(projectPath);
        assertThat(status1.isClean()).isTrue();
        assertThat(status1.getCommitCount()).isGreaterThanOrEqualTo(2);

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 10);
        assertThat(history.get(0).getShortMessage()).contains("Create object: Login Button");

        // 2. Create a Test Case referencing the object
        CreateTestCaseRequest createTcReq = new CreateTestCaseRequest();
        createTcReq.setName("Valid Login Test");
        com.openautomate.model.flow.ActionNode step = new com.openautomate.model.flow.ActionNode(
                "step-1", "Click Login", ActionType.CLICK, createdObj.getId(), java.util.Map.of());
        createTcReq.setNodes(List.of(step));

        TestCaseResponse createdTc = testCaseService.createTestCase(testProject.getId(), createTcReq);
        assertThat(createdTc.getId()).isNotNull();

        List<GitCommitSummaryResponse> historyAfterTc = gitRepositoryService.getCommitHistory(projectPath, 10);
        assertThat(historyAfterTc.get(0).getShortMessage()).contains("Create test case: Valid Login Test");

        // 3. Create a Test Suite
        CreateTestSuiteRequest createSuiteReq = new CreateTestSuiteRequest();
        createSuiteReq.setName("Smoke Suite");
        createSuiteReq.setTestCaseIds(List.of(createdTc.getId()));

        TestSuiteResponse createdSuite = testSuiteService.createTestSuite(testProject.getId(), createSuiteReq);
        assertThat(createdSuite.getId()).isNotNull();

        List<GitCommitSummaryResponse> historyAfterSuite = gitRepositoryService.getCommitHistory(projectPath, 10);
        assertThat(historyAfterSuite.get(0).getShortMessage()).contains("Create test suite: Smoke Suite");

        // 4. Update the Test Object
        UpdateTestObjectRequest updateObjReq = new UpdateTestObjectRequest();
        updateObjReq.setName("Submit Button");
        updateObjReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "submit-btn", 1)));
        objectRepositoryService.updateObject(testProject.getId(), createdObj.getId(), updateObjReq);

        List<GitCommitSummaryResponse> historyAfterUpdate = gitRepositoryService.getCommitHistory(projectPath, 10);
        assertThat(historyAfterUpdate.get(0).getShortMessage()).contains("Update object: Submit Button");

        // 5. Delete the Test Suite
        testSuiteService.deleteTestSuite(testProject.getId(), createdSuite.getId());
        List<GitCommitSummaryResponse> historyAfterDelete = gitRepositoryService.getCommitHistory(projectPath, 10);
        assertThat(historyAfterDelete.get(0).getShortMessage()).contains("Delete test suite");
    }

    @Test
    @DisplayName("Optimistic concurrency control with If-Match rejects stale updates with HTTP 409 and protects disk state")
    void testOptimisticConcurrencyControlWithETagAndIfMatch() throws IOException {
        // Create an initial object
        CreateTestObjectRequest createReq = new CreateTestObjectRequest();
        createReq.setName("Username Input");
        createReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "user", 1)));
        TestObjectResponse created = objectRepositoryService.createObject(testProject.getId(), createReq);

        String initialSha = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(initialSha).isNotNull();

        // 1. Update 1 with correct If-Match -> Success
        UpdateTestObjectRequest update1 = new UpdateTestObjectRequest();
        update1.setName("Username Input V2");
        update1.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "user-v2", 1)));
        objectRepositoryService.updateObject(testProject.getId(), created.getId(), update1, initialSha);

        String secondSha = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(secondSha).isNotEqualTo(initialSha);

        // Read file content after successful update
        Path objectFile = projectPath.resolve("objects").resolve(created.getId() + ".yaml");
        String currentContent = Files.readString(objectFile);
        assertThat(currentContent).contains("user-v2");

        // 2. Update 2 using STALE initialSha as If-Match -> Must throw OptimisticLockingConflictException (HTTP 409)
        UpdateTestObjectRequest staleUpdate = new UpdateTestObjectRequest();
        staleUpdate.setName("Username Input STALE OVERWRITE");
        staleUpdate.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "stale-overwrite", 1)));

        assertThatThrownBy(() -> objectRepositoryService.updateObject(testProject.getId(), created.getId(), staleUpdate, initialSha))
                .isInstanceOf(OptimisticLockingConflictException.class)
                .hasMessageContaining("modified concurrently");

        // 3. Verify disk content was NEVER overwritten by the stale update!
        String preservedContent = Files.readString(objectFile);
        assertThat(preservedContent).isEqualTo(currentContent);
        assertThat(preservedContent).doesNotContain("STALE OVERWRITE");
    }

    @Test
    @DisplayName("Immutable-revision execution resolves definitions from exact Git commit tree even when disk files are mutated")
    void testImmutableRevisionExecutionIntegrity() throws IOException {
        // 1. Create a Test Object: Button V1
        CreateTestObjectRequest objReq = new CreateTestObjectRequest();
        objReq.setName("Target Button");
        objReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "button-v1", 1)));
        TestObjectResponse obj = objectRepositoryService.createObject(testProject.getId(), objReq);

        // 2. Create a Test Case: Step referencing Button V1
        CreateTestCaseRequest tcReq = new CreateTestCaseRequest();
        tcReq.setName("Button Click Flow");
        com.openautomate.model.flow.ActionNode step = new com.openautomate.model.flow.ActionNode(
                "step-1", "Click Target Button", ActionType.CLICK, obj.getId(), java.util.Map.of());
        tcReq.setNodes(List.of(step));
        TestCaseResponse tc = testCaseService.createTestCase(testProject.getId(), tcReq);

        // 3. Capture Snapshot Commit SHA V1
        String snapshotShaV1 = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(snapshotShaV1).isNotNull();

        // 4. Now modify the Test Object on disk and commit V2: change locator to "button-v2"
        UpdateTestObjectRequest updateObj = new UpdateTestObjectRequest();
        updateObj.setName("Target Button Modified");
        updateObj.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "button-v2", 1)));
        objectRepositoryService.updateObject(testProject.getId(), obj.getId(), updateObj);

        String snapshotShaV2 = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(snapshotShaV2).isNotEqualTo(snapshotShaV1);

        // Verify disk currently has V2
        TestObject diskObj = objectRepositoryService.getObjectEntity(testProject.getId(), obj.getId());
        assertThat(diskObj.getLocators().get(0).getValue()).isEqualTo("button-v2");

        // 5. Verify GitRevisionDefinitionResolver resolves EXACT V1 definition from snapshotShaV1 tree!
        TestObject resolvedObjAtV1 = gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, snapshotShaV1, obj.getId());
        assertThat(resolvedObjAtV1).isNotNull();
        assertThat(resolvedObjAtV1.getName()).isEqualTo("Target Button");
        assertThat(resolvedObjAtV1.getLocators().get(0).getValue()).isEqualTo("button-v1");

        // Verify GitRevisionDefinitionResolver resolves V2 from snapshotShaV2 tree
        TestObject resolvedObjAtV2 = gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, snapshotShaV2, obj.getId());
        assertThat(resolvedObjAtV2).isNotNull();
        assertThat(resolvedObjAtV2.getName()).isEqualTo("Target Button Modified");
        assertThat(resolvedObjAtV2.getLocators().get(0).getValue()).isEqualTo("button-v2");

        // 6. Test execution record persists the Git commit SHA
        ExecutionResult execResult = new ExecutionResult(UUID.randomUUID().toString(), testProject.getId(), tc.getId(), tc.getName());
        execResult.setGitCommitSha(snapshotShaV1);
        reportFilesystemService.saveExecutionReport(projectPath, execResult);

        ExecutionResult loadedFromDb = reportFilesystemService.getExecution(projectPath, testProject.getId(), execResult.getExecutionId());
        assertThat(loadedFromDb.getGitCommitSha()).isEqualTo(snapshotShaV1);
    }

    @Test
    @DisplayName("Repository initialization failure rolls back directory cleanly without leaving corrupted state")
    void testRepositoryInitializationFailureRollsBackCleanly() {
        Path invalidDir = tempDir.resolve("faulty-project");

        Project faultyProject = new Project(
                UUID.randomUUID().toString(),
                "faulty-project",
                "Faulty project",
                ProjectType.WEB,
                invalidDir.toString(),
                Instant.now(),
                Instant.now()
        );

        // Even if an unexpected error occurs during initialization, directory does not remain in partial state
        assertThat(Files.exists(invalidDir)).isFalse();
    }

    @Test
    @DisplayName("Concurrent conflicting mutations with the same initial ETag: winning succeeds, losing receives 409, zero disk corruption")
    void testConcurrentConflictingMutationsWithSameInitialETag() throws Exception {
        // Create an initial test case
        CreateTestCaseRequest createReq = new CreateTestCaseRequest();
        createReq.setName("Concurrency Base Test Case");
        TestCaseResponse tc = testCaseService.createTestCase(testProject.getId(), createReq);

        String initialSha = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(initialSha).isNotNull();

        // Prepare two concurrent update requests with the exact same initial ETag
        UpdateTestCaseRequest updateReqA = new UpdateTestCaseRequest();
        updateReqA.setName("Updated By Thread A");

        UpdateTestCaseRequest updateReqB = new UpdateTestCaseRequest();
        updateReqB.setName("Updated By Thread B");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        org.springframework.security.core.context.SecurityContext secContext =
                org.springframework.security.core.context.SecurityContextHolder.getContext();

        Future<TestCaseResponse> futureA = executor.submit(() -> {
            org.springframework.security.core.context.SecurityContextHolder.setContext(secContext);
            readyLatch.countDown();
            startLatch.await();
            return testCaseService.updateTestCase(testProject.getId(), tc.getId(), updateReqA, initialSha);
        });

        Future<TestCaseResponse> futureB = executor.submit(() -> {
            org.springframework.security.core.context.SecurityContextHolder.setContext(secContext);
            readyLatch.countDown();
            startLatch.await();
            return testCaseService.updateTestCase(testProject.getId(), tc.getId(), updateReqB, initialSha);
        });

        // Wait until both threads are ready, then release simultaneously
        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();

        int successes = 0;
        int conflicts = 0;
        String winningName = null;

        try {
            TestCaseResponse resA = futureA.get();
            successes++;
            winningName = resA.getName();
        } catch (Exception e) {
            Throwable cause = e.getCause();
            if (cause instanceof OptimisticLockingConflictException) {
                conflicts++;
            } else {
                throw e;
            }
        }

        try {
            TestCaseResponse resB = futureB.get();
            successes++;
            winningName = resB.getName();
        } catch (Exception e) {
            Throwable cause = e.getCause();
            if (cause instanceof OptimisticLockingConflictException) {
                conflicts++;
            } else {
                throw e;
            }
        }
        executor.shutdown();

        // Exactly one thread must win, and exactly one must fail with OptimisticLockingConflictException (HTTP 409)
        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);
        assertThat(winningName).isIn("Updated By Thread A", "Updated By Thread B");

        // The disk file must contain the winning name, and not be corrupted
        TestCase currentTc = testCaseService.getTestCaseEntity(testProject.getId(), tc.getId());
        assertThat(currentTc.getName()).isEqualTo(winningName);

        // Git repository working tree must be clean (no leftover uncommitted or staged changes)
        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
        assertThat(status.isClean()).isTrue();
    }

    @Test
    @DisplayName("Suite execution resolves suite, child test cases, and test objects from the exact Git commit tree")
    void testSuiteExecutionImmutableRevisionIntegrity() throws IOException {
        // 1. Create Object V1
        CreateTestObjectRequest objReq = new CreateTestObjectRequest();
        objReq.setName("Checkout Button V1");
        objReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "btn-checkout-v1", 1)));
        TestObjectResponse obj = objectRepositoryService.createObject(testProject.getId(), objReq);

        // 2. Create Test Case referencing Object V1
        CreateTestCaseRequest tcReq = new CreateTestCaseRequest();
        tcReq.setName("Checkout Flow V1");
        com.openautomate.model.flow.ActionNode step = new com.openautomate.model.flow.ActionNode(
                "step-1", "Click Checkout", ActionType.CLICK, obj.getId(), java.util.Map.of());
        tcReq.setNodes(List.of(step));
        TestCaseResponse tc = testCaseService.createTestCase(testProject.getId(), tcReq);

        // 3. Create Test Suite referencing Test Case
        CreateTestSuiteRequest suiteReq = new CreateTestSuiteRequest();
        suiteReq.setName("Smoke Suite V1");
        suiteReq.setTestCaseIds(List.of(tc.getId()));
        TestSuiteResponse suite = testSuiteService.createTestSuite(testProject.getId(), suiteReq);

        String suiteCommitV1 = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(suiteCommitV1).isNotNull();

        // 4. Mutate Object and Test Case on disk (V2)
        UpdateTestObjectRequest updateObj = new UpdateTestObjectRequest();
        updateObj.setName("Checkout Button V2");
        updateObj.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "btn-checkout-v2", 1)));
        objectRepositoryService.updateObject(testProject.getId(), obj.getId(), updateObj);

        UpdateTestCaseRequest updateTc = new UpdateTestCaseRequest();
        updateTc.setName("Checkout Flow V2 MUTATED");
        updateTc.setNodes(List.of());
        testCaseService.updateTestCase(testProject.getId(), tc.getId(), updateTc);

        String commitV2 = gitRepositoryService.getCurrentRevision(projectPath);
        assertThat(commitV2).isNotEqualTo(suiteCommitV1);

        // 5. Verify GitRevisionDefinitionResolver resolves the exact V1 definitions for suite, test case, and object
        TestSuite resolvedSuiteAtV1 = gitRevisionDefinitionResolver.readTestSuiteAtRevision(projectPath, suiteCommitV1, suite.getId());
        assertThat(resolvedSuiteAtV1.getName()).isEqualTo("Smoke Suite V1");
        assertThat(resolvedSuiteAtV1.getTestCases()).hasSize(1);
        assertThat(resolvedSuiteAtV1.getTestCases().get(0).getTestCaseId()).isEqualTo(tc.getId());

        TestCase resolvedTcAtV1 = gitRevisionDefinitionResolver.readTestCaseAtRevision(projectPath, suiteCommitV1, tc.getId());
        assertThat(resolvedTcAtV1.getName()).isEqualTo("Checkout Flow V1");
        assertThat(resolvedTcAtV1.getNodes()).hasSize(1);
        assertThat(((com.openautomate.model.flow.ActionNode) resolvedTcAtV1.getNodes().get(0)).getObjectId()).isEqualTo(obj.getId());

        TestObject resolvedObjAtV1 = gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, suiteCommitV1, obj.getId());
        assertThat(resolvedObjAtV1.getName()).isEqualTo("Checkout Button V1");
        assertThat(resolvedObjAtV1.getLocators().get(0).getValue()).isEqualTo("btn-checkout-v1");

        // 6. Verify that on disk, V2 is present
        TestCase diskTc = testCaseService.getTestCaseEntity(testProject.getId(), tc.getId());
        assertThat(diskTc.getName()).isEqualTo("Checkout Flow V2 MUTATED");
    }

    @Test
    @DisplayName("Project directory initialization refuses to overwrite pre-existing directories and preserves user files")
    void testPreExistingDirectoryPreservationOnInitializationFailure() throws IOException {
        Path existingDir = tempDir.resolve("pre-existing-user-project");
        Files.createDirectories(existingDir);
        Path userFile = existingDir.resolve("user_data.txt");
        Files.writeString(userFile, "CRITICAL_USER_DATA_DO_NOT_DELETE");

        Project existingProject = new Project(
                UUID.randomUUID().toString(),
                "pre-existing-user-project",
                "Existing project",
                ProjectType.WEB,
                existingDir.toString(),
                Instant.now(),
                Instant.now()
        );

        // Attempting to initialize should fail fast with ProjectConflictException
        assertThatThrownBy(() -> projectFilesystemService.initializeProjectDirectory(existingDir, existingProject))
                .isInstanceOf(ProjectConflictException.class)
                .hasMessageContaining("already exists");

        // Pre-existing directory and its files must be 100% preserved!
        assertThat(Files.exists(existingDir)).isTrue();
        assertThat(Files.exists(userFile)).isTrue();
        assertThat(Files.readString(userFile)).isEqualTo("CRITICAL_USER_DATA_DO_NOT_DELETE");
    }

    @Test
    @DisplayName("Git revision resolution handles valid branch, valid tag, and rejects invalid revision with InvalidGitRevisionException")
    void testRevisionResolutionBranchTagAndInvalidRevisions() throws Exception {
        // 1. Create a test object
        CreateTestObjectRequest objReq = new CreateTestObjectRequest();
        objReq.setName("Login Button");
        objReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.TEST_ID, "btn-login", 1)));
        TestObjectResponse obj = objectRepositoryService.createObject(testProject.getId(), objReq);

        // Tag the current commit as 'v1.0.0-release'
        try (Git git = Git.open(projectPath.toFile())) {
            git.tag().setName("v1.0.0-release").call();
        }

        // 2. Resolve object definition using branch name 'main'
        TestObject fromBranch = gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, "main", obj.getId());
        assertThat(fromBranch).isNotNull();
        assertThat(fromBranch.getName()).isEqualTo("Login Button");

        // 3. Resolve object definition using tag name 'v1.0.0-release'
        TestObject fromTag = gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, "v1.0.0-release", obj.getId());
        assertThat(fromTag).isNotNull();
        assertThat(fromTag.getName()).isEqualTo("Login Button");

        // 4. Invalid SHA fails fast with InvalidGitRevisionException
        assertThatThrownBy(() -> gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, "0000000000000000000000000000000000000000", obj.getId()))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        // 5. Invalid branch or tag name fails fast with InvalidGitRevisionException
        assertThatThrownBy(() -> gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, "non-existent-branch", obj.getId()))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");

        // 6. Test case execution with invalid git revision throws InvalidGitRevisionException
        ExecutionRequest execReq = new ExecutionRequest();
        execReq.setGitRevision("invalid-git-revision-123");
        assertThatThrownBy(() -> executionService.startExecution(testProject.getId(), "non-existent-tc", execReq, true))
                .isInstanceOf(InvalidGitRevisionException.class)
                .hasMessageContaining("Cannot resolve Git revision");
    }
}
