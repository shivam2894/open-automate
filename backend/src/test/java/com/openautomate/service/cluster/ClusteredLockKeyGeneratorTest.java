package com.openautomate.service.cluster;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClusteredLockKeyGeneratorTest {

    @TempDir
    Path tempFolder;

    private Path canonicalWorkspaceRoot;

    @BeforeEach
    void setUp() throws IOException {
        canonicalWorkspaceRoot = tempFolder.resolve("workspace").toAbsolutePath().normalize();
        Files.createDirectories(canonicalWorkspaceRoot);
        canonicalWorkspaceRoot = canonicalWorkspaceRoot.toRealPath();
    }

    @Test
    @DisplayName("Test 1: Valid path under configured root produces deterministic 64-bit key")
    void test1_validPathUnderRootProducesDeterministic64BitKey() {
        Path validPath = canonicalWorkspaceRoot.resolve("project-alpha");
        long key1 = ClusteredLockKeyGenerator.pathKey(validPath, canonicalWorkspaceRoot);
        long key2 = ClusteredLockKeyGenerator.pathKey(validPath, canonicalWorkspaceRoot);

        assertThat(key1).isEqualTo(key2);
        // Verify high 8 bits correspond to NS_PATH_PROVISIONING (0x02)
        byte namespace = (byte) ((key1 >> 56) & 0xFFL);
        assertThat(namespace).isEqualTo(ClusteredLockKeyGenerator.NS_PATH_PROVISIONING);
    }

    @Test
    @DisplayName("Test 2: Lexical '..' traversal attempt is rejected with IllegalArgumentException")
    void test2_lexicalParentTraversalAttemptRejected() {
        Path escapingPath = canonicalWorkspaceRoot.resolve("../outside-project");

        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(escapingPath, canonicalWorkspaceRoot))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("escapes permitted workspace root");
    }

    @Test
    @DisplayName("Test 3: Absolute-path input is validated and rejected if escaping canonical root")
    void test3_absolutePathEscapingRootRejected() {
        Path absoluteOutside = Paths.get("/etc/shadow");

        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(absoluteOutside, canonicalWorkspaceRoot))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("escapes permitted workspace root");
    }

    @Test
    @DisplayName("Test 4: Existing intermediate symbolic link pointing outside root throws SecurityException")
    void test4_intermediateSymlinkPointingOutsideRootThrowsSecurityException() throws IOException {
        Path externalDir = tempFolder.resolve("external-dir");
        Files.createDirectories(externalDir);

        Path symlinkInWorkspace = canonicalWorkspaceRoot.resolve("linked-dir");
        try {
            Files.createSymbolicLink(symlinkInWorkspace, externalDir);
        } catch (UnsupportedOperationException | SecurityException e) {
            // Skip if OS/filesystem forbids symlink creation in test environment
            return;
        }

        Path targetBeneathSymlink = symlinkInWorkspace.resolve("sub-project");

        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(targetBeneathSymlink, canonicalWorkspaceRoot))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Symbolic links are strictly prohibited");
    }

    @Test
    @DisplayName("Test 5: Dangling symbolic link is detected and throws SecurityException")
    void test5_danglingSymlinkDetectedAndThrowsSecurityException() throws IOException {
        Path nonExistentExternal = tempFolder.resolve("non-existent-target");
        Path danglingSymlink = canonicalWorkspaceRoot.resolve("dangling-link");
        try {
            Files.createSymbolicLink(danglingSymlink, nonExistentExternal);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(danglingSymlink, canonicalWorkspaceRoot))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Symbolic links are strictly prohibited");
    }

    @Test
    @DisplayName("Test 6: Symbolic link at configured root is resolved to physical canonical destination")
    void test6_symlinkAtRootResolvedToCanonicalDestination() throws IOException {
        Path physicalRoot = tempFolder.resolve("real-workspace");
        Files.createDirectories(physicalRoot);

        Path symlinkRoot = tempFolder.resolve("symlink-workspace");
        try {
            Files.createSymbolicLink(symlinkRoot, physicalRoot);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        Path resolvedRoot = symlinkRoot.toRealPath();
        assertThat(resolvedRoot).isEqualTo(physicalRoot.toRealPath());

        Path target = resolvedRoot.resolve("project-1");
        long key = ClusteredLockKeyGenerator.pathKey(target, resolvedRoot);
        byte ns = (byte) ((key >> 56) & 0xFFL);
        assertThat(ns).isEqualTo(ClusteredLockKeyGenerator.NS_PATH_PROVISIONING);
    }

    @Test
    @DisplayName("Test 7: Nonexistent target beneath valid existing ancestor is accepted with leaf segment regex check")
    void test7_nonexistentTargetBeneathValidAncestorAcceptedWithRegex() {
        Path deepNonExistent = canonicalWorkspaceRoot.resolve("group-1").resolve("project-new_01");

        long key = ClusteredLockKeyGenerator.pathKey(deepNonExistent, canonicalWorkspaceRoot);
        assertThat(key).isNotZero();

        // Invalid leaf segment containing special characters
        Path invalidSegment = canonicalWorkspaceRoot.resolve("group-1").resolve("invalid*project?name");
        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(invalidSegment, canonicalWorkspaceRoot))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid path segment name");
    }

    @Test
    @DisplayName("Test 8: Nonexistent target whose ancestor resolves outside root throws SecurityException")
    void test8_nonexistentTargetWhoseAncestorResolvesOutsideRootThrowsSecurityException() throws IOException {
        Path outsideDir = tempFolder.resolve("outside-ancestor");
        Files.createDirectories(outsideDir);

        Path symlinkDir = canonicalWorkspaceRoot.resolve("symlink-ancestor");
        try {
            Files.createSymbolicLink(symlinkDir, outsideDir);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        Path nonexistentChild = symlinkDir.resolve("non-existent-child");
        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(nonexistentChild, canonicalWorkspaceRoot))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Symbolic links are strictly prohibited");
    }

    @Test
    @DisplayName("Test 9: Path-component replacement race (TOCTOU simulation) evaluates mitigation boundaries")
    void test9_toctouComponentReplacementMitigationBoundary() throws IOException {
        Path projectDir = canonicalWorkspaceRoot.resolve("toctou-project");
        Files.createDirectories(projectDir);

        // Verification before modification succeeds
        long keyInitial = ClusteredLockKeyGenerator.pathKey(projectDir, canonicalWorkspaceRoot);
        assertThat(keyInitial).isNotZero();

        // Simulate external actor replacing directory with symlink after check
        Path externalTarget = tempFolder.resolve("external-compromise");
        Files.createDirectories(externalTarget);

        Files.delete(projectDir);
        try {
            Files.createSymbolicLink(projectDir, externalTarget);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        // Subsequent check discovers symlink replacement and fails closed
        assertThatThrownBy(() -> ClusteredLockKeyGenerator.pathKey(projectDir, canonicalWorkspaceRoot))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Symbolic links are strictly prohibited");
    }

    @Test
    @DisplayName("Test 10: Safe cleanup traversal: directory deletion does not follow symbolic links outside workspace")
    void test10_safeCleanupTraversalDoesNotFollowExternalSymlinks() throws IOException {
        Path externalCanaryDir = tempFolder.resolve("external-canary");
        Files.createDirectories(externalCanaryDir);
        Path externalCanaryFile = externalCanaryDir.resolve("precious-file.txt");
        Files.writeString(externalCanaryFile, "CRITICAL DATA MUST NOT BE DELETED");

        Path projectDir = canonicalWorkspaceRoot.resolve("cleanup-project");
        Files.createDirectories(projectDir);

        Path symlinkInsideProject = projectDir.resolve("link-to-canary");
        try {
            Files.createSymbolicLink(symlinkInsideProject, externalCanaryDir);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        // Perform recursive deletion using application standard FileSystemUtils.deleteRecursively
        boolean deleted = FileSystemUtils.deleteRecursively(projectDir);
        assertThat(deleted).isTrue();
        assertThat(Files.exists(projectDir)).isFalse();

        // External canary directory and file must remain untouched
        assertThat(Files.exists(externalCanaryDir)).isTrue();
        assertThat(Files.exists(externalCanaryFile)).isTrue();
        assertThat(Files.readString(externalCanaryFile)).isEqualTo("CRITICAL DATA MUST NOT BE DELETED");
    }

    @Test
    @DisplayName("Test 11: Case-preservation test: verifies path casing is preserved as-is")
    void test11_casePreservationPreservesCasing() {
        Path mixedCase1 = canonicalWorkspaceRoot.resolve("ProjectAlpha");
        Path mixedCase2 = canonicalWorkspaceRoot.resolve("projectalpha");

        long key1 = ClusteredLockKeyGenerator.pathKey(mixedCase1, canonicalWorkspaceRoot);
        long key2 = ClusteredLockKeyGenerator.pathKey(mixedCase2, canonicalWorkspaceRoot);

        // On case-sensitive systems, distinct casing yields distinct path hashes
        assertThat(key1).isNotEqualTo(key2);
    }

    @Test
    @DisplayName("Project Key and Singleton Key tests")
    void testProjectAndSingletonKeys() {
        String projectId = "550e8400-e29b-41d4-a716-446655440000";
        long projKey1 = ClusteredLockKeyGenerator.projectKey(projectId);
        long projKey2 = ClusteredLockKeyGenerator.projectKey("  " + projectId.toUpperCase() + "  ");

        // Project key is case-insensitive and trimmed
        assertThat(projKey1).isEqualTo(projKey2);
        byte projNs = (byte) ((projKey1 >> 56) & 0xFFL);
        assertThat(projNs).isEqualTo(ClusteredLockKeyGenerator.NS_PROJECT_MUTATION);

        long leaderKey = ClusteredLockKeyGenerator.schedulerLeaderKey();
        byte leaderNs = (byte) ((leaderKey >> 56) & 0xFFL);
        assertThat(leaderNs).isEqualTo(ClusteredLockKeyGenerator.NS_SCHEDULER_LEADER);

        long misfireKey = ClusteredLockKeyGenerator.schedulerMisfireKey();
        byte misfireNs = (byte) ((misfireKey >> 56) & 0xFFL);
        assertThat(misfireNs).isEqualTo(ClusteredLockKeyGenerator.NS_SCHEDULER_MISFIRE);

        long quarantineKey = ClusteredLockKeyGenerator.workspaceQuarantineKey();
        byte quarantineNs = (byte) ((quarantineKey >> 56) & 0xFFL);
        assertThat(quarantineNs).isEqualTo(ClusteredLockKeyGenerator.NS_WORKSPACE_QUARANTINE);
    }
}

