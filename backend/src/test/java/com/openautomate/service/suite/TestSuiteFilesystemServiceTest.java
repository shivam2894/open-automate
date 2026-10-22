package com.openautomate.service.suite;

import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.model.suite.TestSuiteTestCaseLink;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestSuiteFilesystemServiceTest {

    private TestSuiteFilesystemService filesystemService;

    @BeforeEach
    void setUp() {
        filesystemService = new TestSuiteFilesystemService();
    }

    @Test
    void shouldSaveAndReadTestSuiteAtomically(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");
        TestSuite suite = new TestSuite(
                "suite-101",
                "Smoke Suite",
                "End-to-end smoke tests",
                List.of("smoke", "regression"),
                FailurePolicy.STOP_ON_FAILURE,
                List.of(
                        new TestSuiteTestCaseLink("link-1", "tc-1", 1),
                        new TestSuiteTestCaseLink("link-2", "tc-2", 2)
                ),
                Instant.now().toString(),
                Instant.now().toString()
        );

        filesystemService.saveTestSuite(projectPath, suite);

        Path expectedFile = projectPath.resolve("suites").resolve("suite-101.yaml");
        assertThat(Files.exists(expectedFile)).isTrue();

        Optional<TestSuite> loaded = filesystemService.readTestSuite(projectPath, "suite-101");
        assertThat(loaded).isPresent();
        assertThat(loaded.get().getName()).isEqualTo("Smoke Suite");
        assertThat(loaded.get().getTags()).containsExactly("smoke", "regression");
        assertThat(loaded.get().getFailurePolicy()).isEqualTo(FailurePolicy.STOP_ON_FAILURE);
        assertThat(loaded.get().getTestCases()).hasSize(2);
        assertThat(loaded.get().getTestCases().get(0).getTestCaseId()).isEqualTo("tc-1");
        assertThat(loaded.get().getTestCases().get(0).getOrder()).isEqualTo(1);
    }

    @Test
    void shouldListAllTestSuitesInProject(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");
        TestSuite suiteA = new TestSuite("suite-a", "Suite A", null, null, FailurePolicy.CONTINUE_ON_FAILURE, null, null, null);
        TestSuite suiteB = new TestSuite("suite-b", "Suite B", null, null, FailurePolicy.STOP_ON_FAILURE, null, null, null);

        filesystemService.saveTestSuite(projectPath, suiteA);
        filesystemService.saveTestSuite(projectPath, suiteB);

        List<TestSuite> all = filesystemService.listAllTestSuites(projectPath);
        assertThat(all).hasSize(2);
        assertThat(all).extracting(TestSuite::getId).containsExactlyInAnyOrder("suite-a", "suite-b");
    }

    @Test
    void shouldDeleteTestSuiteSafely(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");
        TestSuite suite = new TestSuite("suite-del", "To Delete", null, null, FailurePolicy.CONTINUE_ON_FAILURE, null, null, null);
        filesystemService.saveTestSuite(projectPath, suite);

        assertThat(filesystemService.readTestSuite(projectPath, "suite-del")).isPresent();

        boolean deleted = filesystemService.deleteTestSuite(projectPath, "suite-del");
        assertThat(deleted).isTrue();
        assertThat(filesystemService.readTestSuite(projectPath, "suite-del")).isEmpty();
    }

    @Test
    void shouldRejectPathTraversal(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");

        assertThatThrownBy(() -> filesystemService.resolveTestSuitePath(projectPath, "../traversal"))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("Invalid test suite ID format");

        assertThatThrownBy(() -> filesystemService.resolveTestSuitePath(projectPath, "invalid/id"))
                .isInstanceOf(TestSuiteValidationException.class);
    }

    @Test
    void shouldHandleMalformedSuiteFileGracefully(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("MyProject");
        Path suitesDir = projectPath.resolve("suites");
        Files.createDirectories(suitesDir);

        Files.writeString(suitesDir.resolve("malformed.yaml"), "invalid: yaml: content: [[[");

        List<TestSuite> suites = filesystemService.listAllTestSuites(projectPath);
        assertThat(suites).isEmpty();
    }
}
