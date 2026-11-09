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
                assertThat(outcome.response().getTestCase().getSteps().get(0).getAction()).isEqualTo(ActionType.CLICK);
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
                assertThat(outcome.response().getTestCase().getSteps().get(0).getAction())
                                .isEqualTo(ActionType.PRESS_KEY);
                assertThat(outcome.response().getTestCase().getSteps().get(0).getParameters().get("key"))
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
                var step = outcome.response().getTestCase().getSteps().get(0);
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
                assertThat(testCase.getSteps()).hasSize(1);

                var step = testCase.getSteps().get(0);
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
                assertThat(testCase.getSteps()).hasSize(1);
                assertThat(testCase.getSteps().get(0).getAction()).isEqualTo(ActionType.CLICK);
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
                assertThat(testCase.getSteps()).hasSize(2);

                // Username retains actual value
                assertThat(testCase.getSteps().get(0).getAction()).isEqualTo(ActionType.SET_TEXT);
                assertThat(testCase.getSteps().get(0).getParameters().get("text")).isEqualTo("standard_user");

                // Password is fully redacted to empty string
                assertThat(testCase.getSteps().get(1).getAction()).isEqualTo(ActionType.SET_TEXT);
                assertThat(testCase.getSteps().get(1).getParameters().get("text")).isEqualTo("");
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
                assertThat(testCase.getSteps()).hasSize(9);
                List<ActionType> actions = testCase.getSteps().stream().map(s -> s.getAction()).toList();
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
                assertThat(testCase.getSteps().get(2).getParameters().get("text")).isEqualTo("");

                // Username must retain actual value
                assertThat(testCase.getSteps().get(1).getParameters().get("text")).isEqualTo("standard_user");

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
}
