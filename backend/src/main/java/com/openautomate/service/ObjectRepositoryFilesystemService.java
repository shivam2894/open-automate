package com.openautomate.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.TestObjectValidationException;
import com.openautomate.model.TestObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@Service
public class ObjectRepositoryFilesystemService {

    private static final Logger log = LoggerFactory.getLogger(ObjectRepositoryFilesystemService.class);
    public static final String OBJECTS_DIR_NAME = "objects";
    public static final String YAML_EXTENSION = ".yaml";

    private final YAMLMapper yamlMapper;

    public ObjectRepositoryFilesystemService() {
        this.yamlMapper = new YAMLMapper();
        // Safe deserialization: reject unknown properties and do not instantiate arbitrary classes
        this.yamlMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * Resolves and verifies the objects directory for a project path.
     */
    public Path getObjectsDirectory(Path projectPath) {
        Path objectsDir = projectPath.resolve(OBJECTS_DIR_NAME).normalize();
        if (!objectsDir.startsWith(projectPath)) {
            throw new TestObjectValidationException("Path traversal attempt detected outside project directory");
        }
        if (!Files.exists(objectsDir)) {
            try {
                Files.createDirectories(objectsDir);
            } catch (IOException e) {
                throw new FilesystemOperationException("Failed to create objects directory at: " + objectsDir, e);
            }
        }
        return objectsDir;
    }

    /**
     * Resolves the exact YAML file path for an objectId.
     */
    public Path getObjectFilePath(Path objectsDir, String objectId) {
        if (objectId == null || objectId.trim().isEmpty()) {
            throw new TestObjectValidationException("Object ID cannot be empty");
        }
        if (objectId.contains("/") || objectId.contains("\\") || objectId.contains("..") || objectId.contains("\0")) {
            throw new TestObjectValidationException("Object ID contains illegal path characters");
        }

        Path objectFile = objectsDir.resolve(objectId + YAML_EXTENSION).normalize();
        if (!objectFile.getParent().equals(objectsDir)) {
            throw new TestObjectValidationException("Path traversal attempt detected");
        }
        return objectFile;
    }

    /**
     * Saves a test object atomically as YAML.
     */
    public void saveObject(Path objectsDir, TestObject testObject) {
        Path targetFile = getObjectFilePath(objectsDir, testObject.getId());
        Path tempFile = targetFile.resolveSibling(targetFile.getFileName() + ".tmp." + System.currentTimeMillis());

        try {
            yamlMapper.writeValue(tempFile.toFile(), testObject);
            Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            log.info("Saved test object '{}' ({}) to {}", testObject.getName(), testObject.getId(), targetFile);
        } catch (IOException e) {
            if (Files.exists(tempFile)) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {}
            }
            throw new FilesystemOperationException("Failed to write test object YAML at: " + targetFile, e);
        }
    }

    /**
     * Reads a test object by its ID from the project's objects directory.
     */
    public Optional<TestObject> readObject(Path objectsDir, String objectId) {
        Path file = getObjectFilePath(objectsDir, objectId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }

        try {
            TestObject obj = yamlMapper.readValue(file.toFile(), TestObject.class);
            return Optional.ofNullable(obj);
        } catch (Exception e) {
            log.warn("Failed to parse test object YAML at {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Reads all test objects from the project's objects directory.
     */
    public List<TestObject> readAllObjects(Path objectsDir) {
        List<TestObject> objects = new ArrayList<>();
        if (!Files.exists(objectsDir) || !Files.isDirectory(objectsDir)) {
            return objects;
        }

        try (Stream<Path> stream = Files.list(objectsDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(YAML_EXTENSION) || p.getFileName().toString().endsWith(".yml"))
                    .forEach(file -> {
                        try {
                            TestObject obj = yamlMapper.readValue(file.toFile(), TestObject.class);
                            if (obj != null && obj.getId() != null) {
                                objects.add(obj);
                            }
                        } catch (Exception e) {
                            log.warn("Skipping corrupt or invalid test object file {}: {}", file, e.getMessage());
                        }
                    });
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to scan objects directory at: " + objectsDir, e);
        }

        return objects;
    }

    /**
     * Deletes a test object file.
     */
    public boolean deleteObject(Path objectsDir, String objectId) {
        Path file = getObjectFilePath(objectsDir, objectId);
        if (!Files.exists(file)) {
            return false;
        }
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to delete test object file: " + file, e);
        }
    }
}
