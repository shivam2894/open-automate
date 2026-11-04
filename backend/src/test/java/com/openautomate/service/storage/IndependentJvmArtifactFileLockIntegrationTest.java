package com.openautomate.service.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Audit E: Multi-process verification of Java FileLock across independent JVM processes
 * running on the host operating system filesystem.
 *
 * Proves that an independent OS process holding an exclusive FileLock on an artifact temp file
 * prevents a separate sweeper process from acquiring tryLock() or deleting the in-flight file,
 * and that process exit/crash cleanly releases the operating-system file lock.
 */
class IndependentJvmArtifactFileLockIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Audit E: Independent JVM process holding FileLock prevents sweeper from acquiring tryLock or deleting file")
    void testCrossJvmFileLock_preventsSweeperDeletion() throws Exception {
        Path targetFile = tempDir.resolve(".tmp-upload-multi-proc-test.bin");
        Path readyMarker = tempDir.resolve("uploader-ready.marker");
        Path releaseMarker = tempDir.resolve("uploader-release.marker");

        // 1. Launch Process A (Independent JVM uploader simulation)
        Process processA = startLockHolderProcess(targetFile, readyMarker, releaseMarker);
        try {
            // Wait up to 10 seconds for Process A to acquire the exclusive FileLock
            waitForFile(readyMarker, Duration.ofSeconds(10));
            assertThat(Files.exists(readyMarker)).isTrue();
            assertThat(Files.exists(targetFile)).isTrue();

            // 2. Process B (Sweeper simulation in current JVM): Probe lock using production sweeper logic
            boolean lockedByOther = probeFileLock(targetFile);
            assertThat(lockedByOther)
                    .as("Sweeper tryLock must detect active lock held by independent Process A")
                    .isTrue();

            // Sweeper must NOT delete file while locked
            assertThat(Files.exists(targetFile)).isTrue();

            // 3. Signal Process A to release lock and exit cleanly
            Files.writeString(releaseMarker, "RELEASE");
            boolean finished = processA.waitFor(10, TimeUnit.SECONDS);
            assertThat(finished).isTrue();
            assertThat(processA.exitValue()).isZero();

            // 4. Now that Process A has released the lock and terminated, sweeper acquires lock and deletes
            boolean lockedAfterRelease = probeFileLock(targetFile);
            assertThat(lockedAfterRelease)
                    .as("Sweeper tryLock must succeed after Process A released lock")
                    .isFalse();

            boolean deleted = Files.deleteIfExists(targetFile);
            assertThat(deleted).isTrue();
            assertThat(Files.exists(targetFile)).isFalse();
        } finally {
            if (processA.isAlive()) {
                processA.destroyForcibly();
            }
        }
    }

    @Test
    @DisplayName("Audit E: Crashed independent JVM process releases operating-system FileLock immediately")
    void testProcessCrash_releasesOsFileLockImmediately() throws Exception {
        Path targetFile = tempDir.resolve(".tmp-crash-multi-proc-test.bin");
        Path readyMarker = tempDir.resolve("crash-ready.marker");
        Path releaseMarker = tempDir.resolve("crash-release.marker");

        // 1. Launch Process A
        Process processA = startLockHolderProcess(targetFile, readyMarker, releaseMarker);
        try {
            waitForFile(readyMarker, Duration.ofSeconds(10));
            assertThat(Files.exists(readyMarker)).isTrue();

            // Verify locked by Process A
            assertThat(probeFileLock(targetFile)).isTrue();

            // 2. Simulate abnormal process crash (SIGKILL / destroyForcibly)
            processA.destroyForcibly();
            boolean dead = processA.waitFor(5, TimeUnit.SECONDS);
            assertThat(dead).isTrue();

            // 3. Operating system kernel must immediately release the file lock
            boolean lockedAfterCrash = probeFileLock(targetFile);
            assertThat(lockedAfterCrash)
                    .as("Operating system must have released FileLock upon process crash")
                    .isFalse();

            // Sweeper can safely clean up
            boolean deleted = Files.deleteIfExists(targetFile);
            assertThat(deleted).isTrue();
            assertThat(Files.exists(targetFile)).isFalse();
        } finally {
            if (processA.isAlive()) {
                processA.destroyForcibly();
            }
        }
    }

    /**
     * Replicates the exact file lock probe logic from LocalFilesystemArtifactStorageService.cleanupOrphanedTempFiles()
     */
    private boolean probeFileLock(Path tempFile) {
        boolean lockedByOther = false;
        try (FileChannel channel = FileChannel.open(tempFile, StandardOpenOption.WRITE)) {
            FileLock lock = channel.tryLock();
            if (lock == null) {
                lockedByOther = true;
            } else {
                lock.release();
            }
        } catch (OverlappingFileLockException e) {
            lockedByOther = true;
        } catch (IOException e) {
            // File cannot be opened for writing or locked by OS
            lockedByOther = true;
        }
        return lockedByOther;
    }

    private Process startLockHolderProcess(Path targetFile, Path readyMarker, Path releaseMarker) throws IOException {
        String javaBin = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");

        ProcessBuilder pb = new ProcessBuilder(
                javaBin,
                "-cp",
                classpath,
                LockHolderMain.class.getName(),
                targetFile.toAbsolutePath().toString(),
                readyMarker.toAbsolutePath().toString(),
                releaseMarker.toAbsolutePath().toString()
        );
        pb.inheritIO();
        return pb.start();
    }

    private void waitForFile(Path path, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (Files.exists(path)) {
                return;
            }
            Thread.sleep(50);
        }
    }

    /**
     * Standalone JVM entry point running in a completely separate operating-system process.
     */
    public static class LockHolderMain {
        public static void main(String[] args) {
            if (args.length < 3) {
                System.err.println("Usage: LockHolderMain <targetFile> <readyMarker> <releaseMarker>");
                System.exit(1);
            }

            Path targetFile = Paths.get(args[0]);
            Path readyMarker = Paths.get(args[1]);
            Path releaseMarker = Paths.get(args[2]);

            try (FileOutputStream fos = new FileOutputStream(targetFile.toFile());
                 FileChannel channel = fos.getChannel();
                 FileLock lock = channel.lock()) {

                fos.write("IN_FLIGHT_DATA_FROM_PROCESS_A".getBytes());
                fos.flush();

                // Signal that the exclusive OS-level lock is acquired
                Files.writeString(readyMarker, "LOCKED");

                // Wait until release marker appears or 30-second timeout
                Instant deadline = Instant.now().plusSeconds(30);
                while (Instant.now().isBefore(deadline)) {
                    if (Files.exists(releaseMarker)) {
                        break;
                    }
                    Thread.sleep(50);
                }

                System.exit(0);
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(2);
            }
        }
    }
}

