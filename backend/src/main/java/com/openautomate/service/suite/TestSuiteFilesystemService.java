package com.openautomate.service.suite;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.suite.TestSuite;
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
 * Low-level filesystem service handling atomic YAML persistence and reading of test suites
 * inside a project's suites/ directory.
 */
@Service
public class TestSuiteFilesystemService {

    private static final Logger log = LoggerFactory.getLogger(TestSuiteFilesystemService.class);
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private final YAMLMapper yamlMapper;

    public TestSuiteFilesystemService() {
        this.yamlMapper = YAMLMapper.builder(
                        YAMLFactory.builder()
                                .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
                                .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES)
                                .build())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .build();
    }

    /**
     * Resolves the canonical suites/ directory for a given project path.
     */
    public Path getSuitesDirectory(Path projectPath) {
        Path suitesDir = projectPath.resolve("suites").normalize();
        if (!suitesDir.startsWith(projectPath.normalize())) {
            throw new TestSuiteValidationException("Path traversal attempt detected in project directory: " + projectPath);
        }
        return suitesDir;
    }

    /**
     * Resolves a test suite file path and verifies that it is strictly contained within suites/.
     */
    public Path resolveTestSuitePath(Path projectPath, String suiteId) {
        if (suiteId == null || !SAFE_ID_PATTERN.matcher(suiteId).matches()) {
            throw new TestSuiteValidationException("Invalid test suite ID format: " + suiteId);
        }

        Path suitesDir = getSuitesDirectory(projectPath);
        Path targetFile = suitesDir.resolve(suiteId + ".yaml").normalize();

        if (!targetFile.startsWith(suitesDir)) {
            throw new TestSuiteValidationException("Path traversal attempt detected: " + suiteId);
        }

        return targetFile;
    }

    /**
     * Atomically writes a test suite definition to disk using a temporary file and atomic replace.
     */
    public void saveTestSuite(Path projectPath, TestSuite suite) {
        Path suitesDir = getSuitesDirectory(projectPath);
        try {
            if (!Files.exists(suitesDir)) {
                Files.createDirectories(suitesDir);
            }
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to create suites directory: " + suitesDir, e);
        }

        Path targetFile = resolveTestSuitePath(projectPath, suite.getId());
        Path tempFile = suitesDir.resolve(suite.getId() + ".yaml.tmp." + System.currentTimeMillis());

        try {
            yamlMapper.writeValue(tempFile.toFile(), suite);
            try {
                Files.move(tempFile, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                log.warn("Atomic move not supported on filesystem. Falling back to standard replace: {}", ex.getMessage());
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Saved test suite '{}' ({}) to {}", suite.getName(), suite.getId(), targetFile);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException ignored) {
            }
            throw new FilesystemOperationException("Failed to write test suite to: " + targetFile, e);
        }
    }

    /**
     * Reads a test suite definition from disk if it exists.
     */
    public Optional<TestSuite> readTestSuite(Path projectPath, String suiteId) {
        Path targetFile = resolveTestSuitePath(projectPath, suiteId);
        if (!Files.exists(targetFile)) {
            return Optional.empty();
        }

        try {
            TestSuite suite = yamlMapper.readValue(targetFile.toFile(), TestSuite.class);
            return Optional.ofNullable(suite);
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to read test suite from: " + targetFile, e);
        }
    }

    /**
     * Lists and deserializes all test suites in the project's suites/ directory.
     */
    public List<TestSuite> listAllTestSuites(Path projectPath) {
        Path suitesDir = getSuitesDirectory(projectPath);
        if (!Files.exists(suitesDir)) {
            return List.of();
        }

        List<TestSuite> suites = new ArrayList<>();
        try (Stream<Path> stream = Files.list(suitesDir)) {
            stream.filter(p -> p.toString().endsWith(".yaml"))
                    .filter(Files::isRegularFile)
                    .forEach(yamlPath -> {
                        try {
                            TestSuite suite = yamlMapper.readValue(yamlPath.toFile(), TestSuite.class);
                            if (suite != null) {
                                suites.add(suite);
                            }
                        } catch (Exception e) {
                            log.error("Failed to parse test suite at '{}': {}", yamlPath, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to list test suites in: " + suitesDir, e);
        }

        return suites;
    }

    /**
     * Deletes a test suite file from disk.
     */
    public boolean deleteTestSuite(Path projectPath, String suiteId) {
        Path targetFile = resolveTestSuitePath(projectPath, suiteId);
        try {
            return Files.deleteIfExists(targetFile);
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to delete test suite: " + targetFile, e);
        }
    }
}
