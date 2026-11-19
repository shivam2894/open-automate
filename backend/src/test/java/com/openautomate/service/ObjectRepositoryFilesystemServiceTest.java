package com.openautomate.service;

import com.openautomate.exception.TestObjectValidationException;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObjectRepositoryFilesystemServiceTest {

    private ObjectRepositoryFilesystemService filesystemService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        filesystemService = new ObjectRepositoryFilesystemService();
    }

    @Test
    void saveAndReadObject_atomicYamlSerialization() {
        Path objectsDir = filesystemService.getObjectsDirectory(tempDir);
        TestObject testObject = new TestObject(
                "2.0",
                "obj-1",
                "SubmitBtn",
                "Form submit button",
                "Auth",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                List.of(),
                List.of(
                        new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "submit-btn", 1, true, null),
                        new TestObjectLocator("loc-2", LocatorStrategy.CSS, "button[type='submit']", 2, true, null)
                ),
                "2026-10-19T10:00:00Z",
                "2026-10-19T10:00:00Z"
        );

        filesystemService.saveObject(objectsDir, testObject);

        Path yamlFile = objectsDir.resolve("obj-1.yaml");
        assertThat(Files.exists(yamlFile)).isTrue();

        Optional<TestObject> readBack = filesystemService.readObject(objectsDir, "obj-1");
        assertThat(readBack).isPresent();
        assertThat(readBack.get().getName()).isEqualTo("SubmitBtn");
        assertThat(readBack.get().getLocators()).hasSize(2);
        assertThat(readBack.get().getLocators().get(0).getStrategy()).isEqualTo(LocatorStrategy.TEST_ID);
        assertThat(readBack.get().getLocators().get(0).getValue()).isEqualTo("submit-btn");
    }

    @Test
    void pathTraversalAttempt_throwsValidationException() {
        Path objectsDir = filesystemService.getObjectsDirectory(tempDir);
        assertThatThrownBy(() -> filesystemService.getObjectFilePath(objectsDir, "../escaped"))
                .isInstanceOf(TestObjectValidationException.class);
    }

    @Test
    void readAllObjects_handlesCorruptFileGracefully() throws IOException {
        Path objectsDir = filesystemService.getObjectsDirectory(tempDir);

        // Valid file
        TestObject valid = new TestObject(
                "2.0", "obj-valid", "ValidObj", "desc", "Cat",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT, false, List.of(),
                List.of(new TestObjectLocator("l1", LocatorStrategy.TEXT, "Click Me", 1, true, true)),
                "2026-10-19T10:00:00Z", "2026-10-19T10:00:00Z"
        );
        filesystemService.saveObject(objectsDir, valid);

        // Corrupt file
        Files.writeString(objectsDir.resolve("corrupt.yaml"), "this is not: { valid: yaml [");

        List<TestObject> all = filesystemService.readAllObjects(objectsDir);
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getId()).isEqualTo("obj-valid");
    }

    @Test
    void deleteObject_deletesFile() {
        Path objectsDir = filesystemService.getObjectsDirectory(tempDir);
        TestObject testObject = new TestObject(
                "2.0", "to-del", "DeleteMe", "desc", "Cat",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT, false, List.of(),
                List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, ".del", 1, true, null)),
                "2026-10-19T10:00:00Z", "2026-10-19T10:00:00Z"
        );
        filesystemService.saveObject(objectsDir, testObject);

        boolean deleted = filesystemService.deleteObject(objectsDir, "to-del");
        assertThat(deleted).isTrue();
        assertThat(filesystemService.readObject(objectsDir, "to-del")).isEmpty();
    }
}
