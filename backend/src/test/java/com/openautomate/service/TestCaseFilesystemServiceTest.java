package com.openautomate.service;

import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestCase;
import com.openautomate.model.flow.ActionNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestCaseFilesystemServiceTest {

    private TestCaseFilesystemService filesystemService;

    @BeforeEach
    void setUp() {
        filesystemService = new TestCaseFilesystemService();
    }

    @Test
    void shouldSaveAndReadTestCaseAtomically(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");
        TestCase testCase = new TestCase(
                "tc-101",
                "Login Test",
                "Basic smoke login test",
                List.of("smoke", "auth"),
                List.of(
                        new ActionNode("step-1", "Open URL", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("step-2", "Click button", ActionType.CLICK, "btn-submit-id", Map.of())
                ),
                Instant.now().toString(),
                Instant.now().toString()
        );

        filesystemService.saveTestCase(projectPath, testCase);

        Path expectedFile = projectPath.resolve("tests").resolve("tc-101.yaml");
        assertThat(Files.exists(expectedFile)).isTrue();

        Optional<TestCase> loaded = filesystemService.readTestCase(projectPath, "tc-101");
        assertThat(loaded).isPresent();
        assertThat(loaded.get().getName()).isEqualTo("Login Test");
        assertThat(loaded.get().getTags()).containsExactly("smoke", "auth");
        assertThat(loaded.get().getNodes()).hasSize(2);
        assertThat(((ActionNode) loaded.get().getNodes().get(0)).getAction()).isEqualTo(ActionType.OPEN_URL);
    }

    @Test
    void shouldRejectPathTraversalInTestCaseId(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");

        assertThatThrownBy(() -> filesystemService.resolveTestCasePath(projectPath, "../secret"))
                .isInstanceOf(TestCaseValidationException.class)
                .hasMessageContaining("Invalid test case ID format");

        assertThatThrownBy(() -> filesystemService.resolveTestCasePath(projectPath, "sub/dir"))
                .isInstanceOf(TestCaseValidationException.class);
    }

    @Test
    void shouldGracefullyHandleCorruptYamlWhenListing(@TempDir Path tempDir) throws IOException {
        Path projectPath = tempDir.resolve("MyProject");
        Path testsDir = projectPath.resolve("tests");
        Files.createDirectories(testsDir);

        // Valid test case
        TestCase valid = new TestCase(
                "tc-valid",
                "Valid Test",
                "Works fine",
                List.of(),
                List.of(),
                Instant.now().toString(),
                Instant.now().toString()
        );
        filesystemService.saveTestCase(projectPath, valid);

        // Corrupt YAML file
        Path corruptFile = testsDir.resolve("corrupt.yaml");
        Files.writeString(corruptFile, ": !@#$% not valid yaml :::");

        List<TestCase> cases = filesystemService.listAllTestCases(projectPath);
        assertThat(cases).hasSize(1);
        assertThat(cases.get(0).getId()).isEqualTo("tc-valid");
    }

    @Test
    void shouldDeleteTestCaseCleanly(@TempDir Path tempDir) {
        Path projectPath = tempDir.resolve("MyProject");
        TestCase tc = new TestCase("tc-to-del", "To Delete", null, null, null, Instant.now().toString(), Instant.now().toString());
        filesystemService.saveTestCase(projectPath, tc);

        assertThat(filesystemService.readTestCase(projectPath, "tc-to-del")).isPresent();

        boolean deleted = filesystemService.deleteTestCase(projectPath, "tc-to-del");
        assertThat(deleted).isTrue();
        assertThat(filesystemService.readTestCase(projectPath, "tc-to-del")).isEmpty();
    }
}
