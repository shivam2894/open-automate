package com.openautomate.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.TestCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Low-level filesystem service handling atomic YAML persistence and reading of test cases
 * inside a project's tests/ directory.
 */
@Service
public class TestCaseFilesystemService {

    private static final Logger log = LoggerFactory.getLogger(TestCaseFilesystemService.class);
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private final YAMLMapper yamlMapper;

    public TestCaseFilesystemService() {
        this.yamlMapper = YAMLMapper.builder(
                        YAMLFactory.builder()
                                .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
                                .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
                                .build())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .build();
    }

    /**
     * Resolves the canonical tests/ directory for a given project path.
     */
    public Path getTestsDirectory(Path projectPath) {
        Path testsDir = projectPath.resolve("tests").normalize();
        if (!testsDir.startsWith(projectPath.normalize())) {
            throw new TestCaseValidationException("Path traversal attempt detected in project directory: " + projectPath);
        }
        return testsDir;
    }

    /**
     * Resolves a test case file path and verifies that it is strictly contained within tests/.
     */
    public Path resolveTestCasePath(Path projectPath, String testCaseId) {
        if (testCaseId == null || !SAFE_ID_PATTERN.matcher(testCaseId).matches()) {
            throw new TestCaseValidationException("Invalid test case ID format: " + testCaseId);
        }

        Path testsDir = getTestsDirectory(projectPath);
        Path targetFile = testsDir.resolve(testCaseId + ".yaml").normalize();

        if (!targetFile.startsWith(testsDir)) {
            throw new TestCaseValidationException("Path traversal attempt detected: " + testCaseId);
        }

        return targetFile;
    }

    /**
     * Atomically writes a test case definition to disk using a temporary file and atomic replace.
     */
    public void saveTestCase(Path projectPath, TestCase testCase) {
        Path testsDir = getTestsDirectory(projectPath);
        try {
            if (!Files.exists(testsDir)) {
                Files.createDirectories(testsDir);
            }
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to create tests directory: " + testsDir, e);
        }

        Path targetFile = resolveTestCasePath(projectPath, testCase.getId());
        Path tempFile = testsDir.resolve(testCase.getId() + ".yaml.tmp." + System.currentTimeMillis());

        try {
            yamlMapper.writeValue(tempFile.toFile(), testCase);
            try {
                Files.move(tempFile, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                log.warn("Atomic move not supported on filesystem. Falling back to standard replace: {}", ex.getMessage());
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Saved test case '{}' ({}) to {}", testCase.getName(), testCase.getId(), targetFile);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException ignored) {
            }
            throw new FilesystemOperationException("Failed to persist test case YAML: " + targetFile, e);
        }
    }

    /**
     * Reads a test case YAML file from disk.
     */
    public Optional<TestCase> readTestCase(Path projectPath, String testCaseId) {
        Path targetFile = resolveTestCasePath(projectPath, testCaseId);
        if (!Files.exists(targetFile) || !Files.isRegularFile(targetFile)) {
            return Optional.empty();
        }

        try {
            TestCase testCase = yamlMapper.readValue(targetFile.toFile(), TestCase.class);
            return Optional.ofNullable(testCase);
        } catch (Exception e) {
            log.error("Failed to parse test case YAML file at {}: {}", targetFile, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Lists all readable test case YAML files in the project's tests/ directory.
     */
    public List<TestCase> listAllTestCases(Path projectPath) {
        Path testsDir = getTestsDirectory(projectPath);
        List<TestCase> result = new ArrayList<>();

        if (!Files.exists(testsDir) || !Files.isDirectory(testsDir)) {
            return result;
        }

        try (Stream<Path> stream = Files.list(testsDir)) {
            stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".yaml"))
                    .forEach(yamlFile -> {
                        try {
                            TestCase tc = yamlMapper.readValue(yamlFile.toFile(), TestCase.class);
                            if (tc != null && tc.getId() != null) {
                                result.add(tc);
                            }
                        } catch (Exception e) {
                            log.warn("Skipping corrupt or unparseable test case file at {}: {}", yamlFile, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to list test case files in: " + testsDir, e);
        }

        return result;
    }

    /**
     * Deletes a test case YAML file from disk.
     */
    public boolean deleteTestCase(Path projectPath, String testCaseId) {
        Path targetFile = resolveTestCasePath(projectPath, testCaseId);
        try {
            return Files.deleteIfExists(targetFile);
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to delete test case file: " + targetFile, e);
        }
    }
}
