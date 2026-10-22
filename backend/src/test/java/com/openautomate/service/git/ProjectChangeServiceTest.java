package com.openautomate.service.git;

import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.exception.OptimisticLockingConflictException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevWalk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectChangeServiceTest {

    private GitRepositoryService gitRepositoryService;
    private ProjectChangeService projectChangeService;

    @BeforeEach
    void setUp() {
        gitRepositoryService = new GitRepositoryService();
        projectChangeService = new ProjectChangeService(gitRepositoryService);
        gitRepositoryService.setProjectChangeService(projectChangeService);
    }

    @Test
    @DisplayName("Single logical operation modifying multiple files creates exactly one commit")
    void testMultipleFilesOneCommit(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-multi");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "MultiFileTest");

        int initialCommitCount = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        projectChangeService.executeChange(projectPath, "Batch create 3 objects", () -> {
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "unused", null, () -> {
                writeFile(projectPath.resolve("objects/obj1.yaml"), "name: obj1");
                return null;
            });
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj2.yaml", "unused", null, () -> {
                writeFile(projectPath.resolve("objects/obj2.yaml"), "name: obj2");
                return null;
            });
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj3.yaml", "unused", null, () -> {
                writeFile(projectPath.resolve("objects/obj3.yaml"), "name: obj3");
                return null;
            });
            return null;
        });

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(history).hasSize(initialCommitCount + 1);
        assertThat(history.get(0).getShortMessage()).isEqualTo("Batch create 3 objects");

        // Verify all 3 files exist on disk
        assertThat(Files.exists(projectPath.resolve("objects/obj1.yaml"))).isTrue();
        assertThat(Files.exists(projectPath.resolve("objects/obj2.yaml"))).isTrue();
        assertThat(Files.exists(projectPath.resolve("objects/obj3.yaml"))).isTrue();
    }

    @Test
    @DisplayName("Nested operations do not create duplicate commits")
    void testNestedOperationsDoNotDuplicateCommits(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-nested");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "NestedTest");

        int initialCommitCount = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        projectChangeService.executeChange(projectPath, "Outer operation", () -> {
            writeFile(projectPath.resolve("objects/outer.yaml"), "name: outer");
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/outer.yaml", "Inner msg 1", null, () -> null);

            // Nested logical change boundary
            projectChangeService.executeChange(projectPath, "Inner operation", () -> {
                writeFile(projectPath.resolve("tests/test1.yaml"), "name: test1");
                gitRepositoryService.executeGuardedMutation(projectPath, "tests/test1.yaml", "Inner msg 2", null, () -> null);
                return null;
            });

            return null;
        });

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        // Only one new commit for the whole batch
        assertThat(history).hasSize(initialCommitCount + 1);
        assertThat(history.get(0).getShortMessage()).isEqualTo("Outer operation");
    }

    @Test
    @DisplayName("Separate independent user operations produce separate commits")
    void testSeparateOperationsProduceSeparateCommits(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-sep");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "SeparateTest");

        int initialCommitCount = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        gitRepositoryService.executeGuardedMutation(projectPath, "objects/objA.yaml", "Create object A", null, () -> {
            writeFile(projectPath.resolve("objects/objA.yaml"), "name: objA");
            return null;
        });

        gitRepositoryService.executeGuardedMutation(projectPath, "objects/objB.yaml", "Create object B", null, () -> {
            writeFile(projectPath.resolve("objects/objB.yaml"), "name: objB");
            return null;
        });

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(history).hasSize(initialCommitCount + 2);
        assertThat(history.get(0).getShortMessage()).isEqualTo("Create object B");
        assertThat(history.get(1).getShortMessage()).isEqualTo("Create object A");
    }

    @Test
    @DisplayName("No-op operations do not create empty commits")
    void testNoOpDoesNotCreateCommit(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-noop");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "NoopTest");

        // Initial write
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Create obj1", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "name: unchanged");
            return null;
        });

        int commitCountBefore = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        // Second write with identical content
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/obj1.yaml", "Update obj1 (no-op)", null, () -> {
            writeFile(projectPath.resolve("objects/obj1.yaml"), "name: unchanged");
            return null;
        });

        int commitCountAfter = gitRepositoryService.getCommitHistory(projectPath, 50).size();
        assertThat(commitCountAfter).isEqualTo(commitCountBefore);
    }

    @Test
    @DisplayName("Unrelated dirty files in working tree are excluded from operation commits")
    void testUnrelatedDirtyFilesAreExcluded(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-unrelated");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "UnrelatedTest");

        // Create an unrelated dirty file in the working tree
        Path unrelatedFile = projectPath.resolve("objects/unrelated.yaml");
        Files.createDirectories(unrelatedFile.getParent());
        Files.writeString(unrelatedFile, "unrelated: dirty data\n", StandardCharsets.UTF_8);

        // Perform an operation that only touches target.yaml
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/target.yaml", "Create target", null, () -> {
            writeFile(projectPath.resolve("objects/target.yaml"), "name: target");
            return null;
        });

        // The unrelated dirty file must still exist uncommitted in the working tree!
        assertThat(Files.exists(unrelatedFile)).isTrue();

        // Inspect the latest commit tree: target.yaml must be in it, unrelated.yaml must NOT be in it
        try (Git git = Git.open(projectPath.toFile())) {
            ObjectId headId = git.getRepository().resolve(Constants.HEAD);
            try (RevWalk rw = new RevWalk(git.getRepository())) {
                RevCommit commit = rw.parseCommit(headId);
                org.eclipse.jgit.treewalk.TreeWalk tw = org.eclipse.jgit.treewalk.TreeWalk.forPath(
                        git.getRepository(), "objects/target.yaml", commit.getTree());
                assertThat(tw).isNotNull();

                org.eclipse.jgit.treewalk.TreeWalk twUnrelated = org.eclipse.jgit.treewalk.TreeWalk.forPath(
                        git.getRepository(), "objects/unrelated.yaml", commit.getTree());
                assertThat(twUnrelated).isNull();
            }
        }
    }

    @Test
    @DisplayName("Added, modified, and deleted definition files are handled correctly in one batch")
    void testAddModifyDeleteInOneBatch(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-lifecycle");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "LifecycleTest");

        // Baseline files
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/toModify.yaml", "Initial", null, () -> {
            writeFile(projectPath.resolve("objects/toModify.yaml"), "content: v1");
            return null;
        });
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/toDelete.yaml", "Initial", null, () -> {
            writeFile(projectPath.resolve("objects/toDelete.yaml"), "content: delete-me");
            return null;
        });

        int commitCountBefore = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        // Batch: 1 add, 1 modify, 1 delete
        projectChangeService.executeChange(projectPath, "Batch add/modify/delete", () -> {
            // Add
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/newObj.yaml", "add", null, () -> {
                writeFile(projectPath.resolve("objects/newObj.yaml"), "content: new");
                return null;
            });
            // Modify
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/toModify.yaml", "modify", null, () -> {
                writeFile(projectPath.resolve("objects/toModify.yaml"), "content: v2");
                return null;
            });
            // Delete
            gitRepositoryService.executeGuardedDeletion(projectPath, "objects/toDelete.yaml", "delete", null, () -> {
                try {
                    Files.deleteIfExists(projectPath.resolve("objects/toDelete.yaml"));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                return null;
            });
            return null;
        });

        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(history).hasSize(commitCountBefore + 1);
        assertThat(history.get(0).getShortMessage()).isEqualTo("Batch add/modify/delete");

        assertThat(Files.exists(projectPath.resolve("objects/newObj.yaml"))).isTrue();
        assertThat(Files.readString(projectPath.resolve("objects/toModify.yaml"))).contains("content: v2");
        assertThat(Files.exists(projectPath.resolve("objects/toDelete.yaml"))).isFalse();
    }

    @Test
    @DisplayName("Validation or operational failure rolls back partial changes and avoids partial commits")
    void testFailureTriggersRollback(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-rollback");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "RollbackTest");

        // Baseline
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/existing.yaml", "Initial", null, () -> {
            writeFile(projectPath.resolve("objects/existing.yaml"), "original: true");
            return null;
        });

        int commitCountBefore = gitRepositoryService.getCommitHistory(projectPath, 50).size();

        assertThatThrownBy(() -> {
            projectChangeService.executeChange(projectPath, "Failing operation", () -> {
                // 1. Modify existing
                gitRepositoryService.executeGuardedMutation(projectPath, "objects/existing.yaml", "mut", null, () -> {
                    writeFile(projectPath.resolve("objects/existing.yaml"), "original: false - mutated");
                    return null;
                });
                // 2. Create new file
                gitRepositoryService.executeGuardedMutation(projectPath, "objects/created.yaml", "new", null, () -> {
                    writeFile(projectPath.resolve("objects/created.yaml"), "temp: true");
                    return null;
                });
                // 3. Simulating error/validation failure
                throw new IllegalStateException("Validation failed halfway through!");
            });
        }).isInstanceOf(IllegalStateException.class).hasMessageContaining("Validation failed");

        // Verify commit was NOT made
        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, 50);
        assertThat(history).hasSize(commitCountBefore);

        // Verify filesystem rollback:
        // 1. existing.yaml restored to original bytes
        assertThat(Files.readString(projectPath.resolve("objects/existing.yaml"))).contains("original: true");
        // 2. created.yaml deleted
        assertThat(Files.exists(projectPath.resolve("objects/created.yaml"))).isFalse();
    }

    @Test
    @DisplayName("ETag / If-Match optimistic concurrency prevents commits on stale revisions")
    void testOptimisticConcurrencyProtection(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("proj-etag");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "EtagTest");

        String headSha = gitRepositoryService.getCurrentHeadSha(projectPath);

        // Advancing head with another commit
        gitRepositoryService.executeGuardedMutation(projectPath, "objects/first.yaml", "First change", null, () -> {
            writeFile(projectPath.resolve("objects/first.yaml"), "name: first");
            return null;
        });

        // Attempting to mutate with stale ifMatch (the previous headSha)
        assertThatThrownBy(() -> {
            gitRepositoryService.executeGuardedMutation(projectPath, "objects/second.yaml", "Stale change", headSha, () -> {
                writeFile(projectPath.resolve("objects/second.yaml"), "name: second");
                return null;
            });
        }).isInstanceOf(OptimisticLockingConflictException.class);
    }

    @Test
    @DisplayName("Concurrent operations serialize safely via project-scoped lock")
    void testConcurrentOperationsRespectLock(@TempDir Path tempDir) throws Exception {
        Path projectPath = tempDir.resolve("proj-concurrency");
        Files.createDirectories(projectPath);
        gitRepositoryService.initRepository(projectPath, "ConcurrentTest");

        int threadCount = 4;
        int operationsPerThread = 3;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCounter = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int t = 0; t < threadCount; t++) {
            final int threadId = t;
            futures.add(executor.submit(() -> {
                try {
                    startLatch.await();
                    for (int op = 0; op < operationsPerThread; op++) {
                        String file = "objects/t" + threadId + "_op" + op + ".yaml";
                        gitRepositoryService.executeGuardedMutation(projectPath, file, "Commit " + file, null, () -> {
                            writeFile(projectPath.resolve(file), "thread: " + threadId);
                            return null;
                        });
                        successCounter.incrementAndGet();
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        executor.shutdown();

        assertThat(successCounter.get()).isEqualTo(threadCount * operationsPerThread);
        int totalExpectedCommits = 1 + (threadCount * operationsPerThread); // 1 initial + 12 mutations
        assertThat(gitRepositoryService.getCommitHistory(projectPath, 50)).hasSize(totalExpectedCommits);
    }

    private void writeFile(Path path, String content) {
        try {
            if (path.getParent() != null && !Files.exists(path.getParent())) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
