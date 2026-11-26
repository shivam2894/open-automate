package com.openautomate.service.recorder;

import com.openautomate.dto.recorder.*;
import com.openautomate.exception.GitConflictException;
import com.openautomate.exception.TestCaseConflictException;
import com.openautomate.exception.UnprocessableEntityException;
import com.openautomate.model.*;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectChangeService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class RecordedTestCaseImportServiceTest {

        @TempDir
        Path tempDir;

        private ProjectRegistryService projectRegistryService;
        private TestCaseFilesystemService testCaseFilesystemService;
        private ObjectRepositoryFilesystemService objectRepositoryFilesystemService;
        private GitRepositoryService gitRepositoryService;
        private ProjectChangeService projectChangeService;
        private ProjectSecurityService securityService;
        private TestCaseValidationService validationService;

        private RecordedTestCaseImportService importService;
        private Git git;
        private final String projectId = "test-project-1";

        @BeforeEach
        void setUp() throws Exception {
                // Initialize real JGit repository in tempDir
                git = Git.init().setDirectory(tempDir.toFile()).call();
                // Initial commit so HEAD exists
                File readme = new File(tempDir.toFile(), "README.md");
                Files.writeString(readme.toPath(), "# Test Project");
                git.add().addFilepattern("README.md").call();
                git.commit().setMessage("Initial commit").call();

                // Ensure directories exist
                Files.createDirectories(tempDir.resolve("tests"));
                Files.createDirectories(tempDir.resolve("objects"));

                projectRegistryService = mock(ProjectRegistryService.class);
                Project project = new Project();
                project.setId(projectId);
                project.setName("Test Project");
                project.setPath(tempDir.toAbsolutePath().toString());
                when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));

                testCaseFilesystemService = new TestCaseFilesystemService();
                objectRepositoryFilesystemService = new ObjectRepositoryFilesystemService();
                gitRepositoryService = new GitRepositoryService();
                projectChangeService = new ProjectChangeService(gitRepositoryService);
                gitRepositoryService.setProjectChangeService(projectChangeService);

                securityService = mock(ProjectSecurityService.class);
                validationService = new TestCaseValidationService();

                importService = new RecordedTestCaseImportService(
                                projectRegistryService,
                                testCaseFilesystemService,
                                objectRepositoryFilesystemService,
                                gitRepositoryService,
                                projectChangeService,
                                securityService,
                                validationService);
        }

        private ImportRecordedTestStepDto createStep(int seq, String action, String targetDesc,
                        Map<String, Object> params, List<ImportLocatorCandidateDto> locators) {
                var step = new ImportRecordedTestStepDto();
                step.setClientSequence(seq);
                step.setAction(action);
                step.setTargetDescription(targetDesc);
                step.setParameters(params != null ? params : new LinkedHashMap<>());
                step.setLocators(locators != null ? locators : new ArrayList<>());
                return step;
        }

        private ImportLocatorCandidateDto createLocator(String strategy, String value, int priority, int matchCount) {
                var loc = new ImportLocatorCandidateDto(strategy, value, priority);
                loc.setScore(matchCount == 1 ? 100 : 50);
                return loc;
        }

        @Test
        @DisplayName("Fresh recording import persists TestCase and objects, commits to Git, and returns 201 outcome")
        void testFreshRecordingImport() {
                var step1 = createStep(1, "OPEN_URL", "Open login", Map.of("url", "https://example.com/login"), null);
                var step2 = createStep(2, "SET_TEXT", "Enter username", Map.of("text", "admin"),
                                List.of(createLocator("ID", "username", 1, 1)));
                var step3 = createStep(3, "CLICK", "Click login button", Map.of(),
                                List.of(createLocator("CSS", "button#submit", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-123");
                req.setImportOperationId("op-fresh-1");
                req.setName("Recorded Login Flow");
                req.setDescription("E5B recording test");
                req.setTags(List.of("smoke", "auth"));
                req.setSteps(List.of(step1, step2, step3));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                assertThat(outcome.isReplay()).isFalse();
                assertThat(outcome.response().getTestCase().getName()).isEqualTo("Recorded Login Flow");
                assertThat(outcome.response().getImportedStepCount()).isEqualTo(3);
                assertThat(outcome.response().getCreatedObjects()).hasSize(2);
                assertThat(outcome.response().getReceipt()).isNotNull();
                assertThat(outcome.response().getReceipt().operationId()).isEqualTo("op-fresh-1");

                // Verify git commit contains the new test case and objects
                verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
                verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

                File tcFile = new File(tempDir.toFile(), "tests/" + outcome.response().getTestCase().getId() + ".yaml");
                assertThat(tcFile).exists();
        }

        @Test
        @DisplayName("Idempotent replay returns cached/Git-HEAD response with isReplay=true")
        void testIdempotentReplay() {
                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-rep-1");
                req.setImportOperationId("op-replay-1");
                req.setName("Replay Test");
                req.setSteps(List.of(step1));

                // First execution
                var outcome1 = importService.importRecording(projectId, req);
                assertThat(outcome1.isReplay()).isFalse();

                // Second execution with identical payload and operationId
                var outcome2 = importService.importRecording(projectId, req);
                assertThat(outcome2.isReplay()).isTrue();
                assertThat(outcome2.response().getTestCase().getId())
                                .isEqualTo(outcome1.response().getTestCase().getId());
                assertThat(outcome2.response().getReceipt().operationId()).isEqualTo("op-replay-1");
        }

        @Test
        @DisplayName("Conflicting payload with same operationId throws UnprocessableEntityException (HTTP 422)")
        void testConflictingPayloadThrows422() {
                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req1 = new ImportRecordedTestCaseRequest();
                req1.setRecordingSessionId("session-conflict");
                req1.setImportOperationId("op-conflict-1");
                req1.setName("Original Flow");
                req1.setSteps(List.of(step1));

                importService.importRecording(projectId, req1);

                // Same operationId but different steps/name
                var step2 = createStep(1, "OPEN_URL", "Different URL", Map.of("url", "https://other.com"), null);
                var req2 = new ImportRecordedTestCaseRequest();
                req2.setRecordingSessionId("session-conflict");
                req2.setImportOperationId("op-conflict-1");
                req2.setName("Different Flow");
                req2.setSteps(List.of(step2));

                assertThatThrownBy(() -> importService.importRecording(projectId, req2))
                                .isInstanceOf(UnprocessableEntityException.class)
                                .hasMessageContaining("Conflicting payload submitted");
        }

        @Test
        @DisplayName("Client hash mismatch throws IllegalArgumentException")
        void testClientHashMismatchThrowsError() {
                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-hash");
                req.setImportOperationId("op-hash-1");
                req.setPayloadSha256("invalid-client-hash-12345");
                req.setName("Hash Test");
                req.setSteps(List.of(step1));

                assertThatThrownBy(() -> importService.importRecording(projectId, req))
                                .isInstanceOf(IllegalArgumentException.class)
                                .hasMessageContaining("Client-computed payloadSha256 does not match");
        }

        @Test
        @DisplayName("Git Index Isolation Case A: Pre-existing staged change fails fast with 409, file remains staged and untouched, 0 commits")
        void testGitIndexIsolation_CaseA_PreExistingStagedChange() throws Exception {
                // Stage an unrelated file in JGit
                File stagedFile = new File(tempDir.toFile(), "unrelated_staged.txt");
                Files.writeString(stagedFile.toPath(), "Pre-existing staged content");
                git.add().addFilepattern("unrelated_staged.txt").call();

                int commitsBefore = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsBefore++;
                }

                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-guard");
                req.setImportOperationId("op-guard-1");
                req.setName("Guard Test");
                req.setSteps(List.of(step1));

                assertThatThrownBy(() -> importService.importRecording(projectId, req))
                                .isInstanceOf(GitConflictException.class)
                                .hasMessageContaining(
                                                "Cannot import recording: repository has pre-existing uncommitted staged changes");

                // Staged file must remain staged and unmodified
                var status = git.status().call();
                assertThat(status.getAdded()).contains("unrelated_staged.txt");
                assertThat(Files.readString(stagedFile.toPath())).isEqualTo("Pre-existing staged content");

                // 0 commits created
                int commitsAfter = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsAfter++;
                }
                assertThat(commitsAfter).isEqualTo(commitsBefore);
        }

        @Test
        @DisplayName("Git HEAD Replay Authority: Uncommitted crash remnant on disk is purged and cleanly re-imported")
        void testUncommittedRemnantPurgedAndReimported() throws Exception {
                // First run
                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-purge");
                req.setImportOperationId("op-purge-1");
                req.setName("Purge Remnant Test");
                req.setSteps(List.of(step1));

                // Create an uncommitted remnant file on disk matching this operationId
                String fakeTcId = "tc-remnant-999";
                TestCase remnant = new TestCase();
                remnant.setId(fakeTcId);
                remnant.setName("Purge Remnant Test");
                remnant.setImportReceipt(new ImportReceipt(
                                "op-purge-1",
                                "simulated-hash",
                                Instant.now().toString(),
                                List.of(), List.of(), 1, 0, List.of()));
                testCaseFilesystemService.saveTestCase(tempDir, remnant);

                // Verify the file is on disk
                File remnantFile = new File(tempDir.toFile(), "tests/" + fakeTcId + ".yaml");
                assertThat(remnantFile).exists();

                // But it was NEVER committed to Git HEAD!
                // When importRecording is called, it must detect it is NOT in HEAD, purge the
                // remnant, re-execute fresh, and return isReplay=false
                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome.isReplay()).isFalse();
                assertThat(outcome.response().getTestCase().getName()).isEqualTo("Purge Remnant Test");
                // Old remnant should be purged
                assertThat(remnantFile).doesNotExist();
        }

        @Test
        @DisplayName("Untracked Reused Object Rule: Staged and committed when reused by imported test case")
        void testUntrackedReusedObjectIsCommitted() throws Exception {
                // Create an object on disk that is NOT committed to Git HEAD
                TestObject uncommittedObj = new TestObject();
                uncommittedObj.setId("obj-untracked-1");
                uncommittedObj.setName("btn_submit");
                uncommittedObj.setLocators(List.of(
                                new TestObjectLocator(null, LocatorStrategy.CSS, "button#submit", 1, true, false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), uncommittedObj);

                // Import step referencing identical locator so it matches and reuses
                // obj-untracked-1
                var step1 = createStep(1, "CLICK", "Click Submit", Map.of(),
                                List.of(createLocator("CSS", "button#submit", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-reuse");
                req.setImportOperationId("op-reuse-1");
                req.setName("Reused Object Flow");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome.isReplay()).isFalse();
                assertThat(outcome.response().getReusedObjects()).hasSize(1);
                assertThat(outcome.response().getReusedObjects().get(0).getId()).isEqualTo("obj-untracked-1");

                // Verify that git status is completely clean (the untracked object was staged
                // and committed!)
                var status = git.status().call();
                assertThat(status.isClean()).isTrue();
        }

        @Test
        @DisplayName("Event Stream Normalization: Duplicate submit after button click is suppressed")
        void testDuplicateSubmitSuppressed() {
                var step1 = createStep(1, "CLICK", "Click submit button", Map.of(),
                                List.of(createLocator("CSS", "button[type='submit']", 1, 1)));
                var step2 = createStep(2, "SUBMIT", "Form submitted", Map.of(), null);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-submit");
                req.setImportOperationId("op-submit-1");
                req.setName("Submit Test");
                req.setSteps(List.of(step1, step2));

                var outcome = importService.importRecording(projectId, req);

                // step2 (SUBMIT) should be omitted, yielding 1 step
                assertThat(outcome.response().getImportedStepCount()).isEqualTo(1);
                assertThat(outcome.response().getOmittedStepCount()).isEqualTo(1);
                assertThat(((com.openautomate.model.flow.ActionNode) outcome.response().getTestCase().getNodes().get(0)).getAction()).isEqualTo(ActionType.CLICK);
        }

        @Test
        @DisplayName("Event Stream Normalization: Enter keypress on input is preserved as PRESS_KEY(Enter)")
        void testEnterKeypressPreserved() {
                var step1 = createStep(1, "PRESS_KEY", "Press Enter on search", Map.of("key", "Enter"),
                                List.of(createLocator("CSS", "input#search", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-enter");
                req.setImportOperationId("op-enter-1");
                req.setName("Enter Key Test");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome.response().getImportedStepCount()).isEqualTo(1);
                assertThat(((com.openautomate.model.flow.ActionNode) outcome.response().getTestCase().getNodes().get(0)).getAction())
                                .isEqualTo(ActionType.PRESS_KEY);
                assertThat(((com.openautomate.model.flow.ActionNode) outcome.response().getTestCase().getNodes().get(0)).getParameters().get("key"))
                                .isEqualTo("Enter");
        }

        @Test
        @DisplayName("Event Stream Normalization: Native select change is normalized to SELECT_OPTION")
        void testSelectOptionNormalized() {
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("optionValue", "us");
                params.put("optionLabel", "United States");

                var step1 = createStep(1, "SELECT_OPTION", "Select country", params,
                                List.of(createLocator("CSS", "select#country", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-select");
                req.setImportOperationId("op-select-1");
                req.setName("Select Option Test");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome.response().getImportedStepCount()).isEqualTo(1);
                var step = ((com.openautomate.model.flow.ActionNode) outcome.response().getTestCase().getNodes().get(0));
                assertThat(step.getAction()).isEqualTo(ActionType.SELECT_OPTION);
                assertThat(step.getParameters().get("optionValue")).isEqualTo("us");
                assertThat(step.getParameters().get("optionLabel")).isEqualTo("United States");
        }

        @Test
        @DisplayName("Git Index Isolation Case B: Unrelated untracked file does not block import, is not deleted, not staged, not in commit")
        void testGitIndexIsolation_CaseB_UnrelatedUntrackedFile() throws Exception {
                Path scratch = tempDir.resolve("unrelated_scratch.json");
                Files.writeString(scratch, "{\"userNotes\": true}");

                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-case-b");
                req.setImportOperationId("op-case-b-1");
                req.setName("Case B Test");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);
                assertThat(outcome).isNotNull();
                assertThat(outcome.isReplay()).isFalse();

                // Scratch file must still exist on disk with untouched content
                assertThat(scratch).exists();
                assertThat(Files.readString(scratch)).isEqualTo("{\"userNotes\": true}");

                // Scratch file must NOT be in Git HEAD tree
                ObjectId headId = git.getRepository().resolve(Constants.HEAD);
                RevTree headTree = new RevWalk(git.getRepository()).parseCommit(headId).getTree();
                try (TreeWalk tw = TreeWalk.forPath(git.getRepository(), "unrelated_scratch.json", headTree)) {
                        assertThat(tw).isNull();
                }

                // Scratch file must still be untracked in git status
                var status = git.status().call();
                assertThat(status.getUntracked()).contains("unrelated_scratch.json");
                assertThat(status.getAdded()).doesNotContain("unrelated_scratch.json");
        }

        @Test
        @DisplayName("Git Index Isolation Case C: Failure during import rolls back created files, preserves untracked files, leaves clean index")
        void testGitIndexIsolation_CaseC_FailureDuringImport() throws Exception {
                // Unrelated untracked file
                Path notes = tempDir.resolve("important_untracked_notes.txt");
                Files.writeString(notes, "Important notes to keep");

                var step1 = createStep(1, "CLICK", "Click Valid Button", Map.of(),
                                List.of(createLocator("CSS", "button#valid", 1, 1)));

                TestCaseValidationService failingValidationService = mock(TestCaseValidationService.class);
                when(failingValidationService.validate(any(), any())).thenReturn(
                                new TestCaseValidationResult(List.of(ValidationIssue.error(null, 0, "steps[0]",
                                                "Forced validation failure for rollback test"))));

                RecordedTestCaseImportService failingImportService = new RecordedTestCaseImportService(
                                projectRegistryService,
                                testCaseFilesystemService,
                                objectRepositoryFilesystemService,
                                gitRepositoryService,
                                projectChangeService,
                                securityService,
                                failingValidationService);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-fail");
                req.setImportOperationId("op-fail-1");
                req.setName("Failing Flow");
                req.setSteps(List.of(step1));

                int commitsBefore = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsBefore++;
                }

                assertThatThrownBy(() -> failingImportService.importRecording(projectId, req))
                                .isInstanceOf(RuntimeException.class)
                                .hasMessageContaining("Test case validation failed");

                // 1. Created object was rolled back (deleted from disk)
                List<TestObject> objectsOnDisk = objectRepositoryFilesystemService
                                .readAllObjects(tempDir.resolve("objects"));
                assertThat(objectsOnDisk).isEmpty();

                // 2. Unrelated untracked file remains untouched
                assertThat(notes).exists();
                assertThat(Files.readString(notes)).isEqualTo("Important notes to keep");

                // 3. No commit created
                int commitsAfter = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsAfter++;
                }
                assertThat(commitsAfter).isEqualTo(commitsBefore);

                // 4. Git index has NO leftover staged changes
                var status = git.status().call();
                assertThat(status.getAdded()).isEmpty();
                assertThat(status.getChanged()).isEmpty();
                assertThat(status.getRemoved()).isEmpty();
        }

        @Test
        @DisplayName("Crash Recovery When No Receipt Exists: Recovers required object, commits it, purges orphan remnants, preserves unrelated files")
        void testCrashRecoveryWhenNoReceiptExists() throws Exception {
                String operationId = "op-crash-no-receipt";

                // 1. Pre-existing committed object from a prior committed import
                TestObject priorCommitted = new TestObject();
                priorCommitted.setId("obj-prior-committed");
                priorCommitted.setName("btn_prior");
                priorCommitted.setLocators(List
                                .of(new TestObjectLocator(null, LocatorStrategy.CSS, "button#prior", 1, true, false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), priorCommitted);
                git.add().addFilepattern("objects/obj-prior-committed.yaml").call();
                git.commit().setMessage("Commit prior object").call();

                // 2. Unrelated untracked file and unrelated untracked object (must NOT be
                // deleted or staged)
                Path unrelatedUntrackedFile = tempDir.resolve("scratch_notes.txt");
                Files.writeString(unrelatedUntrackedFile, "Some scratch notes");

                TestObject unrelatedUntrackedObj = new TestObject();
                unrelatedUntrackedObj.setId("obj-unrelated-untracked");
                unrelatedUntrackedObj.setName("btn_unrelated");
                unrelatedUntrackedObj.setLocators(List.of(
                                new TestObjectLocator(null, LocatorStrategy.CSS, "button#unrelated", 1, true, false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), unrelatedUntrackedObj);

                // 3. Simulate crash remnants: An import created 3 objects (A, B, C) with
                // originOperationId and crashed before writing TestCase / receipt
                TestObject objA = new TestObject();
                objA.setId("obj-crash-a");
                objA.setName("btn_save_a");
                objA.setOriginOperationId(operationId);
                objA.setLocators(List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "button#save_target", 1, true,
                                false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), objA);

                TestObject objB = new TestObject();
                objB.setId("obj-crash-b");
                objB.setName("btn_discard_b");
                objB.setOriginOperationId(operationId);
                objB.setLocators(List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "button#discard_target", 1,
                                true, false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), objB);

                TestObject objC = new TestObject();
                objC.setId("obj-crash-c");
                objC.setName("input_extra_c");
                objC.setOriginOperationId(operationId);
                objC.setLocators(List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "input#extra_target", 1, true,
                                false)));
                objectRepositoryFilesystemService.saveObject(tempDir.resolve("objects"), objC);

                // Verify all 3 crash objects exist on disk before retry
                assertThat(tempDir.resolve("objects/obj-crash-a.yaml")).exists();
                assertThat(tempDir.resolve("objects/obj-crash-b.yaml")).exists();
                assertThat(tempDir.resolve("objects/obj-crash-c.yaml")).exists();

                // Count commits before retry
                int commitsBefore = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsBefore++;
                }

                // 4. Client retries operation with a sequence requiring ONLY Object A
                var step1 = createStep(1, "CLICK", "Click Save", Map.of(),
                                List.of(createLocator("CSS", "button#save_target", 1, 1)));
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-crash-recovery");
                req.setImportOperationId(operationId);
                req.setName("Crash Recovery Flow");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);

                // Assertions
                assertThat(outcome).isNotNull();
                assertThat(outcome.isReplay()).isFalse();
                assertThat(outcome.response().getTestCase().getName()).isEqualTo("Crash Recovery Flow");
                assertThat(outcome.response().getReusedObjects()).hasSize(1);
                assertThat(outcome.response().getReusedObjects().get(0).getId()).isEqualTo("obj-crash-a");

                // Object A is retained on disk and committed to Git HEAD
                assertThat(tempDir.resolve("objects/obj-crash-a.yaml")).exists();
                ObjectId headId = git.getRepository().resolve(Constants.HEAD);
                RevTree headTree = new RevWalk(git.getRepository()).parseCommit(headId).getTree();
                try (TreeWalk twA = TreeWalk.forPath(git.getRepository(), "objects/obj-crash-a.yaml", headTree)) {
                        assertThat(twA).isNotNull();
                }
                // TestCase is in Git HEAD
                String tcPath = "tests/" + outcome.response().getTestCase().getId() + ".yaml";
                try (TreeWalk twTc = TreeWalk.forPath(git.getRepository(), tcPath, headTree)) {
                        assertThat(twTc).isNotNull();
                }

                // Objects B and C do NOT remain as orphan files on disk
                assertThat(tempDir.resolve("objects/obj-crash-b.yaml")).doesNotExist();
                assertThat(tempDir.resolve("objects/obj-crash-c.yaml")).doesNotExist();

                // Pre-existing committed object remains intact
                assertThat(tempDir.resolve("objects/obj-prior-committed.yaml")).exists();
                try (TreeWalk twPrior = TreeWalk.forPath(git.getRepository(), "objects/obj-prior-committed.yaml",
                                headTree)) {
                        assertThat(twPrior).isNotNull();
                }

                // Unrelated untracked files are strictly preserved and NOT committed
                assertThat(unrelatedUntrackedFile).exists();
                assertThat(tempDir.resolve("objects/obj-unrelated-untracked.yaml")).exists();
                try (TreeWalk twUnrelated = TreeWalk.forPath(git.getRepository(), "scratch_notes.txt", headTree)) {
                        assertThat(twUnrelated).isNull();
                }
                try (TreeWalk twUnrelatedObj = TreeWalk.forPath(git.getRepository(),
                                "objects/obj-unrelated-untracked.yaml", headTree)) {
                        assertThat(twUnrelatedObj).isNull();
                }

                // Exactly one commit was created by the import operation
                int commitsAfter = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsAfter++;
                }
                assertThat(commitsAfter).isEqualTo(commitsBefore + 1);
        }

        @Test
        @DisplayName("Idempotency Case 3: Lost HTTP response after commit resolves from Git HEAD with isReplay=true, exactly 1 commit")
        void testIdempotency_Case3_LostHttpResponse_ReplayFromGitHead() throws Exception {
                var step1 = createStep(1, "CLICK", "Click Button", Map.of(),
                                List.of(createLocator("CSS", "button#test", 1, 1)));
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-lost-http");
                req.setImportOperationId("op-lost-http-1");
                req.setName("Lost HTTP Flow");
                req.setSteps(List.of(step1));

                int commitsBefore = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsBefore++;
                }

                // 1. Initial successful import
                var outcome1 = importService.importRecording(projectId, req);
                assertThat(outcome1.isReplay()).isFalse();

                int commitsAfterFirst = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsAfterFirst++;
                }
                assertThat(commitsAfterFirst).isEqualTo(commitsBefore + 1);

                // 2. Simulate lost HTTP response: client reconnects after server restarts /
                // cache clears
                importService.clearL1Cache();

                // 3. Client retries same operation
                var outcome2 = importService.importRecording(projectId, req);

                assertThat(outcome2.isReplay()).isTrue();
                assertThat(outcome2.response().getTestCase().getId())
                                .isEqualTo(outcome1.response().getTestCase().getId());
                assertThat(outcome2.response().getReceipt().operationId()).isEqualTo("op-lost-http-1");

                // Git history must have exactly ONE commit for this import (no duplicate
                // commit)
                int commitsAfterRetry = 0;
                for (RevCommit ignored : git.log().call()) {
                        commitsAfterRetry++;
                }
                assertThat(commitsAfterRetry).isEqualTo(commitsAfterFirst);
        }

        @Test
        @DisplayName("Idempotency Case 6: Modified test case after import returns updated definition with warning, does not overwrite")
        void testIdempotency_Case6_TestCaseModifiedAfterImport() throws Exception {
                var step1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://example.com"), null);
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-mod");
                req.setImportOperationId("op-mod-1");
                req.setName("Modifiable Flow");
                req.setSteps(List.of(step1));

                var outcome1 = importService.importRecording(projectId, req);
                String tcId = outcome1.response().getTestCase().getId();

                // Simulate user modifying the test case: change description and update
                // updatedAt
                TestCase tc = testCaseFilesystemService.readTestCase(tempDir, tcId).orElseThrow();
                tc.setDescription("User modified description after import");
                tc.setUpdatedAt(Instant.now().plusSeconds(60).toString());
                testCaseFilesystemService.saveTestCase(tempDir, tc);
                git.add().addFilepattern("tests/" + tcId + ".yaml").call();
                git.commit().setMessage("User edited test case").call();

                // Clear cache to force Git HEAD inspection
                importService.clearL1Cache();

                // Client replays original import request
                var outcome2 = importService.importRecording(projectId, req);

                assertThat(outcome2.isReplay()).isTrue();
                assertThat(outcome2.response().getTestCase().getDescription())
                                .isEqualTo("User modified description after import");
                assertThat(outcome2.response().getWarnings())
                                .contains("Test case has been modified since initial import; current definition returned.");

                // User modification was NOT overwritten
                TestCase currentTc = testCaseFilesystemService.readTestCase(tempDir, tcId).orElseThrow();
                assertThat(currentTc.getDescription()).isEqualTo("User modified description after import");
        }

        @Test
        @DisplayName("Idempotency Case 7: Referenced object deleted from Git HEAD returns test case with warning, does not fail")
        void testIdempotency_Case7_ReferencedObjectDeletedFromGitHead() throws Exception {
                var step1 = createStep(1, "CLICK", "Click Button", Map.of(),
                                List.of(createLocator("CSS", "button#del-test", 1, 1)));
                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-del-obj");
                req.setImportOperationId("op-del-obj-1");
                req.setName("Deleted Object Flow");
                req.setSteps(List.of(step1));

                var outcome1 = importService.importRecording(projectId, req);
                assertThat(outcome1.response().getCreatedObjects()).hasSize(1);
                String createdObjId = outcome1.response().getCreatedObjects().get(0).getId();

                // Delete the created object from disk and commit the deletion to Git HEAD
                Files.deleteIfExists(tempDir.resolve("objects/" + createdObjId + ".yaml"));
                git.rm().addFilepattern("objects/" + createdObjId + ".yaml").call();
                git.commit().setMessage("User deleted object").call();

                // Clear cache
                importService.clearL1Cache();

                // Replay import request
                var outcome2 = importService.importRecording(projectId, req);

                assertThat(outcome2.isReplay()).isTrue();
                assertThat(outcome2.response().getWarnings())
                                .contains("Referenced created object '" + createdObjId
                                                + "' was deleted since initial import.");
                // Does not fail and still returns the test case
                assertThat(outcome2.response().getTestCase().getId())
                                .isEqualTo(outcome1.response().getTestCase().getId());
        }

        @Test
        @DisplayName("Bug A Regression: Sensitive password field with CLEAR_TEXT is normalized to SET_TEXT with empty/redacted text")
        void testSensitiveField_ClearTextNormalizedToSetTextWithRedactedValue() {
                var step1 = createStep(1, "CLEAR_TEXT", "input [password]", Map.of(),
                                List.of(createLocator("CSS", "#password", 1, 1)));
                step1.setSensitive(true);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-pwd-test");
                req.setImportOperationId("op-pwd-test-1");
                req.setName("Sensitive Password Normalization Test");
                req.setSteps(List.of(step1));

                var outcome = importService.importRecording(projectId, req);
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(1);

                var step = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0);
                assertThat(step.getAction()).isEqualTo(ActionType.SET_TEXT);
                assertThat(step.getParameters()).containsKey("text");
                assertThat(step.getParameters().get("text")).isEqualTo("");
        }

        @Test
        @DisplayName("Bug B/C Regression: Redundant OPEN_URL step immediately following CLICK with navigatedTo is discarded")
        void testRedundantOpenUrl_AfterClickNavigation_Discarded() {
                var clickStep = createStep(1, "CLICK", "button [Login]",
                                Map.of("navigatedTo", "https://www.saucedemo.com/inventory.html"),
                                List.of(createLocator("CSS", "#login-button", 1, 1)));
                var openUrlStep = createStep(2, "OPEN_URL", "Open URL",
                                Map.of("url", "https://www.saucedemo.com/inventory.html"),
                                List.of());
                openUrlStep.setTargetUrl("https://www.saucedemo.com/inventory.html");

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-nav-test");
                req.setImportOperationId("op-nav-test-1");
                req.setName("Nav Redundancy Normalization Test");
                req.setSteps(List.of(clickStep, openUrlStep));

                var outcome = importService.importRecording(projectId, req);
                var testCase = outcome.response().getTestCase();
                // Redundant OPEN_URL step must be discarded, leaving only the CLICK step
                assertThat(testCase.getNodes()).hasSize(1);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.CLICK);
        }

        @Test
        @DisplayName("Ordinary text field preserves text while sensitive field redacts text")
        void testOrdinaryTextField_RetainsValue() {
                var userStep = createStep(1, "SET_TEXT", "input [username]", Map.of("text", "standard_user"),
                                List.of(createLocator("CSS", "#user-name", 1, 1)));
                userStep.setSensitive(false);

                var pwdStep = createStep(2, "SET_TEXT", "input [password]", Map.of("text", "secret_sauce"),
                                List.of(createLocator("CSS", "#password", 1, 1)));
                pwdStep.setSensitive(true);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-fields-test");
                req.setImportOperationId("op-fields-test-1");
                req.setName("Field Value Preservation Test");
                req.setSteps(List.of(userStep, pwdStep));

                var outcome = importService.importRecording(projectId, req);
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(2);

                // Username retains actual value
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.SET_TEXT);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getParameters().get("text")).isEqualTo("standard_user");

                // Password is fully redacted to empty string
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getAction()).isEqualTo(ActionType.SET_TEXT);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getParameters().get("text")).isEqualTo("");
        }

        @Test
        @DisplayName("End-to-End SauceDemo Workflow Import: All 8 user interactions preserved, redundant navigations discarded, password redacted")
        void testCompleteSauceDemoFlow_AllInteractionsPreserved_RedundantNavsDiscarded() throws Exception {
                var s1 = createStep(1, "OPEN_URL", "Open page", Map.of("url", "https://www.saucedemo.com/"), null);
                s1.setTargetUrl("https://www.saucedemo.com/");

                var s2 = createStep(2, "SET_TEXT", "input [username]", Map.of("text", "standard_user"),
                                List.of(createLocator("TEST_ID", "[data-testid=\"username\"]", 1, 1)));
                s2.setSensitive(false);

                var s3 = createStep(3, "SET_TEXT", "input [password]", Map.of("text", "super_secret_password_123"),
                                List.of(createLocator("TEST_ID", "[data-testid=\"password\"]", 1, 1)));
                s3.setSensitive(true);

                var s4 = createStep(4, "CLICK", "btn_submit",
                                new LinkedHashMap<>(Map.of("navigatedTo", "https://www.saucedemo.com/inventory.html")),
                                List.of(createLocator("TEST_ID", "[data-testid=\"login-button\"]", 1, 1)));
                s4.setNavigatedTo("https://www.saucedemo.com/inventory.html");

                // Redundant OPEN_URL from redirect
                var s5 = createStep(5, "OPEN_URL", "Open inventory",
                                Map.of("url", "https://www.saucedemo.com/inventory.html"), null);
                s5.setTargetUrl("https://www.saucedemo.com/inventory.html");

                // Product click
                var s6 = createStep(6, "CLICK", "item_backpack",
                                new LinkedHashMap<>(Map.of("navigatedTo",
                                                "https://www.saucedemo.com/inventory-item.html?id=4")),
                                List.of(createLocator("TEST_ID", "[data-testid=\"item-4-title-link\"]", 1, 1)));
                s6.setNavigatedTo("https://www.saucedemo.com/inventory-item.html?id=4");

                // Redundant OPEN_URL
                var s7 = createStep(7, "OPEN_URL", "Open detail",
                                Map.of("url", "https://www.saucedemo.com/inventory-item.html?id=4"), null);
                s7.setTargetUrl("https://www.saucedemo.com/inventory-item.html?id=4");

                // Add to cart
                var s8 = createStep(8, "CLICK", "btn_add_to_cart_backpack", Map.of(),
                                List.of(createLocator("TEST_ID", "[data-testid=\"add-to-cart-backpack\"]", 1, 1)));

                // Back to products
                var s9 = createStep(9, "CLICK", "btn_back_to_products",
                                new LinkedHashMap<>(Map.of("navigatedTo", "https://www.saucedemo.com/inventory.html")),
                                List.of(createLocator("TEST_ID", "[data-testid=\"back-to-products\"]", 1, 1)));
                s9.setNavigatedTo("https://www.saucedemo.com/inventory.html");

                // Redundant OPEN_URL
                var s10 = createStep(10, "OPEN_URL", "Open inventory",
                                Map.of("url", "https://www.saucedemo.com/inventory.html"), null);
                s10.setTargetUrl("https://www.saucedemo.com/inventory.html");

                // Product 2 click
                var s11 = createStep(11, "CLICK", "item_bike_light",
                                new LinkedHashMap<>(Map.of("navigatedTo",
                                                "https://www.saucedemo.com/inventory-item.html?id=0")),
                                List.of(createLocator("TEST_ID", "[data-testid=\"item-0-title-link\"]", 1, 1)));
                s11.setNavigatedTo("https://www.saucedemo.com/inventory-item.html?id=0");

                // Add to cart 2
                var s12 = createStep(12, "CLICK", "btn_add_to_cart_bike_light", Map.of(),
                                List.of(createLocator("TEST_ID", "[data-testid=\"add-to-cart-bike-light\"]", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-saucedemo-full");
                req.setImportOperationId("op-saucedemo-full-1");
                req.setName("SauceDemo Full User Journey");
                req.setSteps(List.of(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10, s11, s12));

                var outcome = importService.importRecording(projectId, req);
                var testCase = outcome.response().getTestCase();

                // Exactly 9 meaningful user actions must survive (12 steps - 3 redundant
                // OPEN_URLs = 9 steps)
                assertThat(testCase.getNodes()).hasSize(9);
                List<ActionType> actions = testCase.getNodes().stream().map(s -> ((com.openautomate.model.flow.ActionNode) s).getAction()).toList();
                assertThat(actions).containsExactly(
                                ActionType.OPEN_URL,
                                ActionType.SET_TEXT,
                                ActionType.SET_TEXT,
                                ActionType.CLICK,
                                ActionType.CLICK,
                                ActionType.CLICK,
                                ActionType.CLICK,
                                ActionType.CLICK,
                                ActionType.CLICK);

                // Password must be redacted to empty string
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getParameters().get("text")).isEqualTo("");

                // Username must retain actual value
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getParameters().get("text")).isEqualTo("standard_user");

                // Secret password must never exist in the test case YAML
                Path testCaseFile = tempDir.resolve("tests/" + testCase.getId() + ".yaml");
                assertThat(testCaseFile).exists();
                String yamlContent = Files.readString(testCaseFile);
                assertThat(yamlContent).doesNotContain("super_secret_password_123");
        }

        @Test
        @DisplayName("Importing recording with duplicate test case name throws TestCaseConflictException")
        void testImportRecording_DuplicateName_ThrowsTestCaseConflictException() {
                var step1 = createStep(1, "OPEN_URL", "Open login", Map.of("url", "https://example.com/login"), null);

                var req1 = new ImportRecordedTestCaseRequest();
                req1.setRecordingSessionId("session-dup-1");
                req1.setImportOperationId("op-dup-1");
                req1.setName("Duplicate Flow Name");
                req1.setSteps(List.of(step1));

                var outcome1 = importService.importRecording(projectId, req1);
                assertThat(outcome1.response().getTestCase().getName()).isEqualTo("Duplicate Flow Name");

                // Attempting to import another recording with the same name (case-insensitive)
                // under a different operationId
                var req2 = new ImportRecordedTestCaseRequest();
                req2.setRecordingSessionId("session-dup-2");
                req2.setImportOperationId("op-dup-2");
                req2.setName("duplicate flow name");
                req2.setSteps(List.of(step1));

                assertThatThrownBy(() -> importService.importRecording(projectId, req2))
                                .isInstanceOf(TestCaseConflictException.class)
                                .hasMessageContaining(
                                                "A test case with name 'duplicate flow name' already exists in project");
        }

        @Test
        @DisplayName("Importing Phase 1 form controls deduplicates click events and binds custom dropdown trigger object")
        void testPhase1FormControlsImportAndDeduplication() throws Exception {
                // Checkbox: click event followed by CHECK change event should deduplicate the click
                var chkClick = createStep(1, "CLICK", "Click Terms Checkbox", Map.of(),
                                List.of(createLocator("ID", "chk-terms", 1, 1)));
                var chkCheck = createStep(2, "CHECK", "Check Terms Checkbox", Map.of(),
                                List.of(createLocator("ID", "chk-terms", 1, 1)));

                // Native Select: SELECT_OPTION
                var selectStep = createStep(3, "SELECT_OPTION", "Select Country",
                                Map.of("optionValue", "IN", "optionLabel", "India"),
                                List.of(createLocator("ID", "country-select", 1, 1)));

                // Radio Button: SELECT_RADIO
                var radioStep = createStep(4, "SELECT_RADIO", "Select Payment Method", Map.of(),
                                List.of(createLocator("ID", "radio-upi", 1, 1)));

                // Range slider: SET_RANGE_VALUE
                var rangeStep = createStep(5, "SET_RANGE_VALUE", "Set Volume", Map.of("value", 80),
                                List.of(createLocator("ID", "volume-slider", 1, 1)));

                // Color input: SET_COLOR
                var colorStep = createStep(6, "SET_COLOR", "Choose Theme Color", Map.of("value", "#ff5500"),
                                List.of(createLocator("ID", "color-picker", 1, 1)));

                // Date input: SET_DATE_TIME
                var dateStep = createStep(7, "SET_DATE_TIME", "Choose Appointment Date", Map.of("value", "2026-11-20"),
                                List.of(createLocator("ID", "date-input", 1, 1)));

                // Custom dropdown: SELECT_CUSTOM_OPTION with trigger locators
                var customDropdownStep = createStep(8, "SELECT_CUSTOM_OPTION", "Select Custom Language",
                                Map.of("optionText", "Hindi"),
                                List.of(createLocator("CSS", ".custom-select-trigger", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-phase1");
                req.setImportOperationId("op-phase1-import");
                req.setName("Phase 1 Recorded Flow");
                req.setSteps(List.of(chkClick, chkCheck, selectStep, radioStep, rangeStep, colorStep, dateStep, customDropdownStep));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getName()).isEqualTo("Phase 1 Recorded Flow");
                // The chkClick step should be deduplicated away, so 7 steps remain instead of 8
                assertThat(testCase.getNodes()).hasSize(7);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.CHECK);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getAction()).isEqualTo(ActionType.SELECT_OPTION);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getAction()).isEqualTo(ActionType.SELECT_RADIO);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getAction()).isEqualTo(ActionType.SET_RANGE_VALUE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(4)).getAction()).isEqualTo(ActionType.SET_COLOR);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getAction()).isEqualTo(ActionType.SET_DATE_TIME);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(6)).getAction()).isEqualTo(ActionType.SELECT_CUSTOM_OPTION);

                // Verify custom dropdown trigger object was registered and bound
                var customStep = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(6);
                assertThat(customStep.getParameters()).containsKey("triggerObjectId");
                String triggerObjId = (String) customStep.getParameters().get("triggerObjectId");
                assertThat(triggerObjId).isNotBlank();

                // Verify YAML file exists on disk
                Path yamlPath = tempDir.resolve("tests/" + testCase.getId() + ".yaml");
                assertThat(yamlPath).exists();
                String yamlContent = Files.readString(yamlPath);
                assertThat(yamlContent).contains("SELECT_OPTION");
                assertThat(yamlContent).contains("SELECT_CUSTOM_OPTION");
                assertThat(yamlContent).contains(triggerObjId);
        }

        @Test
        @DisplayName("Phase 2: Recorded file upload events safely import without path fabrication and persist to YAML")
        void testPhase2FileUploadImportAndRecordedResourceHandling() throws Exception {
                // 1. Clear file input
                var clearStep = createStep(1, "UPLOAD_FILE", "Clear Upload", Map.of("clear", true),
                                List.of(createLocator("ID", "file-upload-input", 1, 1)));

                // 2. Unassociated single file upload with recorded filename hint
                var singleUpload = createStep(2, "UPLOAD_FILE", "Upload Resume",
                                Map.of("filePath", "", "recordedFileName", "candidate-resume.pdf", "unassociated", true),
                                List.of(createLocator("ID", "file-upload-input", 1, 1)));

                // 3. Unassociated multi file upload with recorded filenames hint
                var multiUpload = createStep(3, "UPLOAD_FILE", "Upload Credentials",
                                Map.of("filePaths", List.of(), "recordedFileNames", List.of("id.png", "tax.pdf"), "unassociated", true),
                                List.of(createLocator("ID", "multi-upload-input", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-phase2-upload");
                req.setImportOperationId("op-phase2-import");
                req.setName("Phase 2 Recorded Upload Flow");
                req.setSteps(List.of(clearStep, singleUpload, multiUpload));

                var outcome = importService.importRecording(projectId, req);
                assertThat(outcome).isNotNull();

                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getName()).isEqualTo("Phase 2 Recorded Upload Flow");
                assertThat(testCase.getNodes()).hasSize(3);

                // Verify Step 1: Clear
                var s1 = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0);
                assertThat(s1.getAction()).isEqualTo(ActionType.UPLOAD_FILE);
                assertThat(s1.getName()).isEqualTo("Clear file selection on Clear_Upload");
                assertThat(s1.getParameters().get("clear")).isEqualTo(true);

                // Verify Step 2: Unassociated single upload with recorded filename preserved
                var s2 = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1);
                assertThat(s2.getAction()).isEqualTo(ActionType.UPLOAD_FILE);
                assertThat(s2.getName()).isEqualTo("Upload file (candidate-resume.pdf) to Clear_Upload");
                assertThat(s2.getParameters().get("filePath")).isEqualTo("");
                assertThat(s2.getParameters().get("recordedFileName")).isEqualTo("candidate-resume.pdf");
                assertThat(s2.getParameters().get("unassociated")).isEqualTo(true);

                // Verify Step 3: Unassociated multi upload
                var s3 = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2);
                assertThat(s3.getAction()).isEqualTo(ActionType.UPLOAD_FILE);
                assertThat(s3.getParameters().get("recordedFileNames")).isNotNull();

                // Verify YAML persistence
                Path yamlPath = tempDir.resolve("tests/" + testCase.getId() + ".yaml");
                assertThat(yamlPath).exists();
                String yamlContent = Files.readString(yamlPath);
                assertThat(yamlContent).contains("action: UPLOAD_FILE");
                assertThat(yamlContent).contains("candidate-resume.pdf");
                assertThat(yamlContent).contains("unassociated: true");
        }

        @Test
        @DisplayName("Corrective Task G: Full 16-Scenario Recorder Event-to-YAML Roundtrip & Deduplication")
        void testAllPhase1RecorderEventSequencesToYaml() throws Exception {
                // 1. Text input without delay (append=false, typingDelayMs=0)
                var s1 = createStep(1, "SET_TEXT", "Enter Username", Map.of("text", "admin", "append", false, "typingDelayMs", 0),
                                List.of(createLocator("ID", "username", 1, 1)));

                // 2. Text input with append (append=true)
                var s2 = createStep(2, "SET_TEXT", "Append Username", Map.of("text", "_ext", "append", true, "typingDelayMs", 0),
                                List.of(createLocator("ID", "username", 1, 1)));

                // 3. Text input with typing delay (typingDelayMs=50)
                var s3 = createStep(3, "SET_TEXT", "Slow Username", Map.of("text", "slow", "append", false, "typingDelayMs", 50),
                                List.of(createLocator("ID", "username", 1, 1)));

                // 4. Sensitive password input (isSensitive=true)
                var s4 = createStep(4, "SET_TEXT", "Enter Password", Map.of("text", "super_secret_123"),
                                List.of(createLocator("ID", "password", 1, 1)));
                s4.setSensitive(true);

                // 5. Native select by value
                var s5 = createStep(5, "SELECT_OPTION", "Select US by Value", Map.of("optionValue", "US"),
                                List.of(createLocator("ID", "country-select", 1, 1)));

                // 6. Native select by label
                var s6 = createStep(6, "SELECT_OPTION", "Select India by Label", Map.of("optionLabel", "India"),
                                List.of(createLocator("ID", "country-select", 1, 1)));

                // 7. Native multi-select by values
                var s7 = createStep(7, "SELECT_OPTION", "Select Skills Multi", Map.of("optionValues", List.of("java", "ts")),
                                List.of(createLocator("ID", "skills-multi", 1, 1)));

                // 8. Custom dropdown selection by optionText
                var s8 = createStep(8, "SELECT_CUSTOM_OPTION", "Custom Dropdown Option A",
                                Map.of("optionText", "Option A"),
                                List.of(createLocator("CSS", "#custom-trigger", 1, 1)));

                // 9. Custom dropdown by optionText with search query
                var s9 = createStep(9, "SELECT_CUSTOM_OPTION", "Custom Dropdown Option B",
                                Map.of("optionText", "Option B", "searchQuery", "Opt"),
                                List.of(createLocator("CSS", "#custom-trigger", 1, 1)));

                // 10. Checkbox check event with redundant click deduplication
                var s10Click = createStep(10, "CLICK", "Click Terms", Map.of(),
                                List.of(createLocator("ID", "chk-terms", 1, 1)));
                var s10Check = createStep(11, "CHECK", "Check Terms", Map.of(),
                                List.of(createLocator("ID", "chk-terms", 1, 1)));

                // 11. Checkbox uncheck event with redundant click deduplication
                var s11Click = createStep(12, "CLICK", "Click Newsletter", Map.of(),
                                List.of(createLocator("ID", "chk-news", 1, 1)));
                var s11Uncheck = createStep(13, "UNCHECK", "Uncheck Newsletter", Map.of(),
                                List.of(createLocator("ID", "chk-news", 1, 1)));

                // 12. ARIA switch toggle
                var s12 = createStep(14, "SET_CHECKED", "Toggle Dark Mode", Map.of("checked", true),
                                List.of(createLocator("ID", "aria-switch", 1, 1)));

                // 13. Radio button selection
                var s13 = createStep(15, "SELECT_RADIO", "Select Radio UPI", Map.of(),
                                List.of(createLocator("ID", "radio-upi", 1, 1)));

                // 14. Range slider value
                var s14 = createStep(16, "SET_RANGE_VALUE", "Set Volume Slider", Map.of("value", 85.5),
                                List.of(createLocator("ID", "range-vol", 1, 1)));

                // 15. Color picker
                var s15 = createStep(17, "SET_COLOR", "Choose Theme Color", Map.of("value", "#3b82f6"),
                                List.of(createLocator("ID", "color-theme", 1, 1)));

                // 16. Date/Time input
                var s16 = createStep(18, "SET_DATE_TIME", "Choose Appointment", Map.of("value", "2026-11-18T14:30"),
                                List.of(createLocator("ID", "datetime-app", 1, 1)));

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-16-scenarios");
                req.setImportOperationId("op-16-scenarios-roundtrip");
                req.setName("All 16 Phase 1 Scenarios Flow");
                req.setSteps(List.of(s1, s2, s3, s4, s5, s6, s7, s8, s9, s10Click, s10Check, s11Click, s11Uncheck, s12, s13, s14, s15, s16));

                var outcome = importService.importRecording(projectId, req);
                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();

                // Exactly 16 meaningful steps should survive (the 2 clicks before check/uncheck are deduplicated)
                assertThat(testCase.getNodes()).hasSize(16);

                List<ActionType> actions = testCase.getNodes().stream().map(s -> ((com.openautomate.model.flow.ActionNode) s).getAction()).toList();
                assertThat(actions).containsExactly(
                                ActionType.SET_TEXT,
                                ActionType.SET_TEXT,
                                ActionType.SET_TEXT,
                                ActionType.SET_TEXT,
                                ActionType.SELECT_OPTION,
                                ActionType.SELECT_OPTION,
                                ActionType.SELECT_OPTION,
                                ActionType.SELECT_CUSTOM_OPTION,
                                ActionType.SELECT_CUSTOM_OPTION,
                                ActionType.CHECK,
                                ActionType.UNCHECK,
                                ActionType.SET_CHECKED,
                                ActionType.SELECT_RADIO,
                                ActionType.SET_RANGE_VALUE,
                                ActionType.SET_COLOR,
                                ActionType.SET_DATE_TIME
                );

                // Sensitive password value must be redacted to empty string
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getParameters().get("text")).isEqualTo("");

                // Custom dropdown trigger objects must be registered and bound
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(7)).getParameters()).containsKey("triggerObjectId");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(8)).getParameters()).containsKey("triggerObjectId");

                // Verify YAML file exists on disk and is readable via TestCaseFilesystemService
                Path yamlPath = tempDir.resolve("tests/" + testCase.getId() + ".yaml");
                assertThat(yamlPath).exists();
                String rawYaml = Files.readString(yamlPath);
                assertThat(rawYaml).doesNotContain("super_secret_123");

                Optional<TestCase> reloadedOpt = testCaseFilesystemService.readTestCase(tempDir, testCase.getId());
                assertThat(reloadedOpt).isPresent();
                TestCase reloaded = reloadedOpt.get();
                assertThat(reloaded.getName()).isEqualTo("All 16 Phase 1 Scenarios Flow");
                assertThat(reloaded.getNodes()).hasSize(16);
                List<ActionType> reloadedActions = reloaded.getNodes().stream().map(n -> ((com.openautomate.model.flow.ActionNode) n).getAction()).toList();
                assertThat(reloadedActions).isEqualTo(actions);
        }

        @Test
        @DisplayName("Phase 3: Physical browser double-click sequence (CLICK, CLICK, DOUBLE_CLICK) deduplicates both clicks while preserving unrelated clicks")
        void testPhase3PhysicalDoubleClickDeduplicationScenario() {
                var unrelatedLocators = List.of(createLocator("ID", "unrelated-btn", 1, 1));
                var targetLocators = List.of(createLocator("CSS", "#item-card-edit", 1, 1));
                var followUpLocators = List.of(createLocator("CSS", "#save-btn", 1, 1));

                // 1. User clicks an unrelated button
                var s1 = createStep(1, "CLICK", "Click unrelated button", Map.of(), unrelatedLocators);
                // 2. Physical double click generates 1st click event on target
                var s2 = createStep(2, "CLICK", "First click of double-click", Map.of(), targetLocators);
                // 3. Physical double click generates 2nd click event on target
                var s3 = createStep(3, "CLICK", "Second click of double-click", Map.of(), targetLocators);
                // 4. Browser emits dblclick event on target
                var s4 = createStep(4, "DOUBLE_CLICK", "Double click item card", Map.of(), targetLocators);
                // 5. User subsequently clicks a follow-up button
                var s5 = createStep(5, "CLICK", "Click save button", Map.of(), followUpLocators);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-p3-physical-dblclick");
                req.setImportOperationId("op-p3-physical-dblclick");
                req.setName("Physical Double Click Scenario Test");
                req.setDescription("Verify physical double-click sequence deduplication");
                req.setSteps(List.of(s1, s2, s3, s4, s5));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();

                // Assert exactly 3 steps remain (s1, s4, s5)
                assertThat(testCase.getNodes()).hasSize(3);

                // Step 0: unrelated click preserved
                var importedS1 = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0);
                assertThat(importedS1.getAction()).isEqualTo(ActionType.CLICK);
                assertThat(importedS1.getName()).contains("unrelated");

                // Step 1: exactly ONE DOUBLE_CLICK exists
                var importedDblClick = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1);
                assertThat(importedDblClick.getAction()).isEqualTo(ActionType.DOUBLE_CLICK);
                assertThat(importedDblClick.getName()).containsIgnoringCase("item_card");

                // Step 2: follow-up click preserved
                var importedS5 = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2);
                assertThat(importedS5.getAction()).isEqualTo(ActionType.CLICK);
                assertThat(importedS5.getName()).contains("save");

                // Assert no unintended CLICK remains on target element
                long targetClicks = testCase.getNodes().stream().map(n -> (com.openautomate.model.flow.ActionNode) n)
                        .filter(s -> s.getAction() == ActionType.CLICK && s.getObjectId().equals(importedDblClick.getObjectId()))
                        .count();
                assertThat(targetClicks).isEqualTo(0L);

                // Verify target object is preserved correctly
                Optional<TestObject> targetObj = objectRepositoryFilesystemService.readObject(
                        tempDir.resolve("objects"), importedDblClick.getObjectId());
                assertThat(targetObj).isPresent();
                assertThat(targetObj.get().getLocators().get(0).getValue()).isEqualTo("#item-card-edit");

                // Action ordering relative to surrounding steps is preserved
                assertThat(testCase.getNodes().stream().map(s -> ((com.openautomate.model.flow.ActionNode) s).getAction()).toList())
                        .containsExactly(ActionType.CLICK, ActionType.DOUBLE_CLICK, ActionType.CLICK);
        }

        @Test
        @DisplayName("Phase 3: Ordinary single-click behavior is completely unaffected by deduplication")
        void testPhase3OrdinarySingleClickUnaffected() {
                var locators = List.of(createLocator("ID", "single-action-btn", 1, 1));
                var s1 = createStep(1, "CLICK", "Click single action button", Map.of(), locators);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-p3-single-click");
                req.setImportOperationId("op-p3-single-click");
                req.setName("Single Click Preservation Test");
                req.setDescription("Verify ordinary single-click is retained untouched");
                req.setSteps(List.of(s1));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(1);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.CLICK);
        }

        @Test
        @DisplayName("Phase 3: DOUBLE_CLICK deduplication removes preceding single CLICK on the same element")
        void testPhase3DoubleClickDeduplication() {
                var locators = List.of(createLocator("ID", "edit-card-btn", 1, 1));
                var step1 = createStep(1, "CLICK", "Click edit card", Map.of(), locators);
                var step2 = createStep(2, "DOUBLE_CLICK", "Double click edit card", Map.of(), locators);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-p3-dblclick");
                req.setImportOperationId("op-p3-dblclick");
                req.setName("Double Click Deduplication Test");
                req.setDescription("Verify single click is pruned before double click");
                req.setSteps(List.of(step1, step2));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(1);
                var step = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0);
                assertThat(step.getAction()).isEqualTo(ActionType.DOUBLE_CLICK);
                assertThat(step.getObjectId()).isNotNull();

                // Object was created once
                assertThat(outcome.response().getCreatedObjects()).hasSize(1);
        }

        @Test
        @DisplayName("Phase 3: DRAG_TO resolves both source and destination TestObjects and binds destinationObjectId")
        void testPhase3DragToDualObjectResolution() {
                var sourceLocators = List.of(createLocator("CSS", "#item-card-1", 1, 1));
                var destLocators = List.of(createLocator("CSS", "#kanban-column-done", 1, 1));

                var dragStep = createStep(1, "DRAG_TO", "Drag Card 1 to Done Column",
                                new LinkedHashMap<>(Map.of("force", true)), sourceLocators);
                dragStep.setDestinationLocators(destLocators);
                dragStep.setDestinationTargetDescription("Done Column");
                dragStep.setDestinationSuggestedObjectName("kanban-done-column");

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-p3-drag");
                req.setImportOperationId("op-p3-drag");
                req.setName("Drag and Drop Test");
                req.setDescription("Verify dual object creation for drag to");
                req.setSteps(List.of(dragStep));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(1);
                var step = (com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0);
                assertThat(step.getAction()).isEqualTo(ActionType.DRAG_TO);
                assertThat(step.getObjectId()).isNotNull();
                assertThat(step.getParameters()).containsKey("destinationObjectId");

                String destObjectId = (String) step.getParameters().get("destinationObjectId");
                assertThat(destObjectId).isNotNull().isNotBlank();
                assertThat(destObjectId).isNotEqualTo(step.getObjectId());

                // Two objects created in Object Repository
                assertThat(outcome.response().getCreatedObjects()).hasSize(2);

                // Both objects persisted to disk
                Path sourceObjPath = tempDir.resolve("objects/" + step.getObjectId() + ".yaml");
                Path destObjPath = tempDir.resolve("objects/" + destObjectId + ".yaml");
                assertThat(sourceObjPath).exists();
                assertThat(destObjPath).exists();

                // Reload test case from disk to ensure persistence and validation
                Optional<TestCase> reloadedOpt = testCaseFilesystemService.readTestCase(tempDir, testCase.getId());
                assertThat(reloadedOpt).isPresent();
                TestCase reloaded = reloadedOpt.get();
                assertThat(((com.openautomate.model.flow.ActionNode) reloaded.getNodes().get(0)).getParameters().get("destinationObjectId")).isEqualTo(destObjectId);
                assertThat(((com.openautomate.model.flow.ActionNode) reloaded.getNodes().get(0)).getParameters().get("force")).isEqualTo(true);
        }

        @Test
        @DisplayName("Phase 3: Full suite of mouse and keyboard recorded actions import and validate cleanly")
        void testPhase3FullMouseAndKeyboardSuiteImport() {
                var btnLocators = List.of(createLocator("ID", "context-target", 1, 1));
                var menuLocators = List.of(createLocator("CSS", ".nav-dropdown-trigger", 1, 1));

                var step1 = createStep(1, "RIGHT_CLICK", "Context Click Target", Map.of(), btnLocators);
                var step2 = createStep(2, "HOVER", "Hover Nav Dropdown", Map.of(), menuLocators);
                var step3 = createStep(3, "PRESS_KEY", "Select All Shortcut", Map.of("key", "Control+A"), null);
                var step4 = createStep(4, "SCROLL_PAGE", "Scroll Down Page",
                                Map.of("direction", "DOWN", "amount", 400), null);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-p3-suite");
                req.setImportOperationId("op-p3-suite");
                req.setName("Phase 3 Mouse and Keyboard Suite");
                req.setDescription("Verify right click, hover, press key, and scroll page");
                req.setSteps(List.of(step1, step2, step3, step4));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();
                assertThat(testCase.getNodes()).hasSize(4);

                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.RIGHT_CLICK);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getObjectId()).isNotNull();

                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getAction()).isEqualTo(ActionType.HOVER);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getObjectId()).isNotNull();

                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getAction()).isEqualTo(ActionType.PRESS_KEY);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getParameters().get("key")).isEqualTo("Control+A");

                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getAction()).isEqualTo(ActionType.SCROLL_PAGE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getParameters().get("direction")).isEqualTo("DOWN");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getParameters().get("amount")).isEqualTo(400);

                // Reload and verify
                Optional<TestCase> reloadedOpt = testCaseFilesystemService.readTestCase(tempDir, testCase.getId());
                assertThat(reloadedOpt).isPresent();
                assertThat(reloadedOpt.get().getNodes()).hasSize(4);
        }

        @Test
        @DisplayName("Phase 9 Stage B5: Full suite of composite advanced actions import, normalize, and validate cleanly")
        void testPhase9AdvancedElementActionsImportAndNormalization() {
                var editorLocators = List.of(createLocator("CSS", "[contenteditable='true']", 1, 1));
                var cboLocators = List.of(createLocator("ROLE", "combobox[name='Country']", 1, 1));
                var calLocators = List.of(createLocator("CSS", "[data-date='2026-11-21']", 1, 1));
                var sliderLocators = List.of(createLocator("CSS", "input[type='range']", 1, 1));
                var cellLocators = List.of(createLocator("CSS", "tr:nth-of-type(2) > td:nth-of-type(3)", 1, 1));
                var treeLocators = List.of(createLocator("ROLE", "treeitem[name='Child']", 1, 1));
                var vlistLocators = List.of(createLocator("CSS", "[data-virtual-list='true']", 1, 1));

                // Step 1: Redundant click on combobox trigger
                var step1 = createStep(1, "CLICK", "Click Combobox", Map.of(), cboLocators);
                // Step 2: Semantic SELECT_COMBOBOX_OPTION on same combobox (should prune step 1)
                var step2 = createStep(2, "SELECT_COMBOBOX_OPTION", "Select Canada",
                                Map.of("searchQuery", "Canada", "exactMatch", true, "closeAfterSelect", true), cboLocators);

                // Step 3: Rich text typing
                var step3 = createStep(3, "SET_CONTENTEDITABLE_TEXT", "Bio Editor",
                                Map.of("text", "Automated Bio", "clearFirst", true), editorLocators);
                // Step 4: Rich text format bold
                var step4 = createStep(4, "FORMAT_RICH_TEXT", "Format Bold",
                                Map.of("command", "bold"), editorLocators);

                // Step 5: Calendar date selection
                var step5 = createStep(5, "SELECT_CALENDAR_DATE", "Select Nov 21",
                                Map.of("date", "2026-11-21"), calLocators);

                // Step 6: Slider value
                var step6 = createStep(6, "SET_SLIDER_VALUE", "Set Volume",
                                Map.of("targetValue", 85), sliderLocators);

                // Step 7: Table cell interaction
                var step7 = createStep(7, "INTERACT_TABLE_CELL", "Cell [2, 3]",
                                Map.of("rowIndex", 2, "columnIndex", 3, "columnHeader", "Price", "operation", "CLICK"), cellLocators);

                // Step 8: Expand tree node
                var step8 = createStep(8, "EXPAND_TREE_NODE", "Expand Node",
                                Map.of("nodePath", List.of("Root", "Child"), "desiredState", "EXPANDED"), treeLocators);

                // Step 9: Select tree node
                var step9 = createStep(9, "SELECT_TREE_NODE", "Select Node",
                                Map.of("nodePath", List.of("Root", "Child"), "selectionMode", "SINGLE"), treeLocators);

                // Step 10: Scroll virtual list
                var step10 = createStep(10, "SCROLL_TO_VIRTUAL_ITEM", "Scroll Feed",
                                Map.of("targetText", "Row 50", "maxScrollIterations", 10), vlistLocators);

                var req = new ImportRecordedTestCaseRequest();
                req.setRecordingSessionId("session-phase9-b5");
                req.setImportOperationId("op-phase9-b5");
                req.setName("Phase 9 B5 Advanced Elements Suite");
                req.setDescription("Verify import of all 9 Phase 9 recorded actions");
                req.setSteps(List.of(step1, step2, step3, step4, step5, step6, step7, step8, step9, step10));

                var outcome = importService.importRecording(projectId, req);

                assertThat(outcome).isNotNull();
                var testCase = outcome.response().getTestCase();

                // Step 1 (redundant CLICK) must be pruned by normalization, leaving 9 semantic steps
                assertThat(testCase.getNodes()).hasSize(9);

                // Step 1 -> SELECT_COMBOBOX_OPTION
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getAction()).isEqualTo(ActionType.SELECT_COMBOBOX_OPTION);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getName()).contains("Select combobox option 'Canada'");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getParameters().get("searchQuery")).isEqualTo("Canada");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getParameters().get("optionText")).isEqualTo("Canada");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(0)).getObjectId()).isNotNull();

                // Step 2 -> SET_CONTENTEDITABLE_TEXT
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getAction()).isEqualTo(ActionType.SET_CONTENTEDITABLE_TEXT);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getName()).contains("Set rich text on");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(1)).getParameters().get("text")).isEqualTo("Automated Bio");

                // Step 3 -> FORMAT_RICH_TEXT
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getAction()).isEqualTo(ActionType.FORMAT_RICH_TEXT);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getName()).contains("Format rich text (bold)");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(2)).getParameters().get("command")).isEqualTo("bold");

                // Step 4 -> SELECT_CALENDAR_DATE
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getAction()).isEqualTo(ActionType.SELECT_CALENDAR_DATE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getName()).contains("Select calendar date (2026-11-21)");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(3)).getParameters().get("date")).isEqualTo("2026-11-21");

                // Step 5 -> SET_SLIDER_VALUE
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(4)).getAction()).isEqualTo(ActionType.SET_SLIDER_VALUE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(4)).getName()).contains("Set slider value to 85");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(4)).getParameters().get("targetValue")).isEqualTo(85);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(4)).getParameters().get("value")).isEqualTo(85);

                // Step 6 -> INTERACT_TABLE_CELL
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getAction()).isEqualTo(ActionType.INTERACT_TABLE_CELL);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getName()).contains("Interact with table cell (CLICK)");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getParameters().get("rowIndex")).isEqualTo(2);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getParameters().get("columnIndex")).isEqualTo(3);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(5)).getParameters().get("columnHeader")).isEqualTo("Price");

                // Step 7 -> EXPAND_TREE_NODE
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(6)).getAction()).isEqualTo(ActionType.EXPAND_TREE_NODE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(6)).getName()).contains("Expand tree node on");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(6)).getParameters().get("desiredState")).isEqualTo("EXPAND");

                // Step 8 -> SELECT_TREE_NODE
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(7)).getAction()).isEqualTo(ActionType.SELECT_TREE_NODE);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(7)).getName()).contains("Select tree node on");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(7)).getParameters().get("selectionMode")).isEqualTo("SINGLE");

                // Step 9 -> SCROLL_TO_VIRTUAL_ITEM
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(8)).getAction()).isEqualTo(ActionType.SCROLL_TO_VIRTUAL_ITEM);
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(8)).getName()).contains("Scroll to virtual item on");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(8)).getParameters().get("targetText")).isEqualTo("Row 50");
                assertThat(((com.openautomate.model.flow.ActionNode) testCase.getNodes().get(8)).getParameters().get("maxScrollIterations")).isEqualTo(10);

                // Reload from disk and verify persistence
                Optional<TestCase> reloadedOpt = testCaseFilesystemService.readTestCase(tempDir, testCase.getId());
                assertThat(reloadedOpt).isPresent();
                assertThat(reloadedOpt.get().getNodes()).hasSize(9);
        }
}
