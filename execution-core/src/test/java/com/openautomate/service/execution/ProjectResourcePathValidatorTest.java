package com.openautomate.service.execution;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ProjectResourcePathValidatorTest {

    private ProjectResourcePathValidator validator;

    @TempDir
    Path tempDir;

    private Path resourceRoot;
    private Path outsideDir;

    @BeforeEach
    void setUp() throws IOException {
        validator = new ProjectResourcePathValidator();
        resourceRoot = tempDir.resolve("projects/test-project/resources");
        Files.createDirectories(resourceRoot);

        outsideDir = tempDir.resolve("outside-project");
        Files.createDirectories(outsideDir);
    }

    @Test
    void testValidRelativePathResolution() throws IOException {
        Path subDir = resourceRoot.resolve("documents");
        Files.createDirectories(subDir);
        Path validFile = subDir.resolve("resume.pdf");
        Files.writeString(validFile, "test file content");

        Path resolved = validator.validateAndResolve(resourceRoot, "documents/resume.pdf");
        assertNotNull(resolved);
        assertEquals(validFile.toRealPath(), resolved);
        assertTrue(Files.exists(resolved));
    }

    @Test
    void testRejectsNullOrBlankPath() {
        ResourceSecurityException ex1 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, null));
        assertEquals("BLANK_PATH", ex1.getSecurityReason());

        ResourceSecurityException ex2 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "   "));
        assertEquals("BLANK_PATH", ex2.getSecurityReason());
    }

    @Test
    void testRejectsNullByteInjection() {
        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "resume.pdf\0.png"));
        assertEquals("NULL_BYTE", ex.getSecurityReason());
    }

    @Test
    void testRejectsUnixAbsolutePath() {
        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "/etc/passwd"));
        assertEquals("ABSOLUTE_PATH", ex.getSecurityReason());
    }

    @Test
    void testRejectsWindowsAbsolutePath() {
        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "C:\\Windows\\system32\\calc.exe"));
        assertEquals("ABSOLUTE_PATH", ex.getSecurityReason());

        ResourceSecurityException ex2 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "\\\\server\\share\\file.txt"));
        assertEquals("ABSOLUTE_PATH", ex2.getSecurityReason());
    }

    @Test
    void testRejectsParentDirectoryTraversalTokens() {
        ResourceSecurityException ex1 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "../secret.txt"));
        assertEquals("PATH_TRAVERSAL", ex1.getSecurityReason());

        ResourceSecurityException ex2 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "documents/../../etc/passwd"));
        assertEquals("PATH_TRAVERSAL", ex2.getSecurityReason());

        ResourceSecurityException ex3 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "..\\windows\\system.ini"));
        assertEquals("PATH_TRAVERSAL", ex3.getSecurityReason());

        ResourceSecurityException ex4 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "%2e%2e/etc/passwd"));
        assertEquals("PATH_TRAVERSAL", ex4.getSecurityReason());

        ResourceSecurityException ex5 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "%252e%252e%252fetc/passwd"));
        assertEquals("PATH_TRAVERSAL", ex5.getSecurityReason());
    }

    @Test
    void testRejectsNonExistentFile() {
        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "missing-file.pdf"));
        assertEquals("FILE_NOT_FOUND", ex.getSecurityReason());
    }

    @Test
    void testRejectsDirectoryTarget() throws IOException {
        Path subDir = resourceRoot.resolve("subfolder");
        Files.createDirectories(subDir);

        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "subfolder"));
        assertEquals("DIRECTORY_TARGET", ex.getSecurityReason());
    }

    @Test
    void testRejectsSymlinkPointingOutsideResourceRoot() throws IOException {
        Path outsideFile = outsideDir.resolve("secret.pem");
        Files.writeString(outsideFile, "super-secret-key");

        Path symlink = resourceRoot.resolve("escaped-link.txt");
        try {
            Files.createSymbolicLink(symlink, outsideFile);
        } catch (UnsupportedOperationException | IOException e) {
            // If OS/filesystem does not support symlinks, skip this test
            return;
        }

        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolve(resourceRoot, "escaped-link.txt"));
        assertEquals("SYMLINK_ESCAPE", ex.getSecurityReason());
    }

    @Test
    void testAcceptsInternalSymlinkWithinResourceRoot() throws IOException {
        Path internalFile = resourceRoot.resolve("target.txt");
        Files.writeString(internalFile, "target content");

        Path symlink = resourceRoot.resolve("valid-link.txt");
        try {
            Files.createSymbolicLink(symlink, internalFile);
        } catch (UnsupportedOperationException | IOException e) {
            return;
        }

        Path resolved = validator.validateAndResolve(resourceRoot, "valid-link.txt");
        assertEquals(internalFile.toRealPath(), resolved);
    }

    @Test
    void testValidateAndResolveAllSuccess() throws IOException {
        Path file1 = resourceRoot.resolve("file1.txt");
        Path file2 = resourceRoot.resolve("file2.txt");
        Files.writeString(file1, "content1");
        Files.writeString(file2, "content2");

        List<Path> resolved = validator.validateAndResolveAll(resourceRoot, List.of("file1.txt", "file2.txt"));
        assertEquals(2, resolved.size());
        assertEquals(file1.toRealPath(), resolved.get(0));
        assertEquals(file2.toRealPath(), resolved.get(1));
    }

    @Test
    void testValidateAndResolveAllRejectsDuplicates() throws IOException {
        Path file1 = resourceRoot.resolve("file1.txt");
        Files.writeString(file1, "content1");

        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolveAll(resourceRoot, List.of("file1.txt", "file1.txt")));
        assertEquals("DUPLICATE_FILE_PATH", ex.getSecurityReason());
    }

    @Test
    void testValidateAndResolveAllRejectsEmptyList() {
        ResourceSecurityException ex = assertThrows(ResourceSecurityException.class,
                () -> validator.validateAndResolveAll(resourceRoot, List.of()));
        assertEquals("EMPTY_FILE_LIST", ex.getSecurityReason());
    }

    @Test
    void testValidateRelativeReferenceRejectsUnresolvedVariables() {
        ResourceSecurityException ex1 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("${env.docPath}"));
        assertEquals("UNRESOLVED_VARIABLE", ex1.getSecurityReason());

        ResourceSecurityException ex2 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("{docPath}"));
        assertEquals("UNRESOLVED_VARIABLE", ex2.getSecurityReason());

        ResourceSecurityException ex3 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("documents/${data.fileName}"));
        assertEquals("UNRESOLVED_VARIABLE", ex3.getSecurityReason());
    }

    @Test
    void testValidateRelativeReferenceRejectsTraversalAndAbsolute() {
        ResourceSecurityException ex1 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("../secret.txt"));
        assertEquals("PATH_TRAVERSAL", ex1.getSecurityReason());

        ResourceSecurityException ex2 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("/etc/passwd"));
        assertEquals("ABSOLUTE_PATH", ex2.getSecurityReason());

        ResourceSecurityException ex3 = assertThrows(ResourceSecurityException.class,
                () -> validator.validateRelativeReference("%252e%252e%252fetc/passwd"));
        assertEquals("PATH_TRAVERSAL", ex3.getSecurityReason());
    }

    @Test
    void testValidateRelativeReferenceAcceptsValidRelativePath() {
        String result = validator.validateRelativeReference("documents/invoice.pdf");
        assertEquals("documents/invoice.pdf", result);
    }
}
