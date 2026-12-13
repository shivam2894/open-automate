package com.openautomate.localagent.config;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * Enforces a single active Local Agent daemon per state directory using an OS file lock.
 * Prevents duplicate background services or accidental double-launches from racing on the
 * same paired agent identity and session token.
 */
@Component
public class AgentInstanceLock {

    private static final Logger log = LoggerFactory.getLogger(AgentInstanceLock.class);
    private static final String LOCK_FILENAME = "agent.lock";

    private final LocalAgentProperties properties;
    private FileChannel channel;
    private FileLock lock;
    private Path lockPath;

    public AgentInstanceLock(LocalAgentProperties properties) {
        this.properties = properties;
    }

    public synchronized void acquire() {
        if (lock != null && lock.isValid()) {
            return;
        }
        Path stateDir = properties.resolveStateDirectory();
        try {
            Files.createDirectories(stateDir);
            this.lockPath = stateDir.resolve(LOCK_FILENAME);
            this.channel = FileChannel.open(
                    lockPath,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE
            );
            this.lock = channel.tryLock();
            if (this.lock == null) {
                closeQuietly();
                throw new IllegalStateException(
                        "Another OpenAutomate Local Agent instance is already running for state directory: "
                                + stateDir + ". Stop the existing agent before starting a new instance.");
            }
            channel.truncate(0);
            String metadata = "pid=" + ProcessHandle.current().pid()
                    + "\nstartedAt=" + Instant.now() + "\n";
            channel.write(ByteBuffer.wrap(metadata.getBytes(StandardCharsets.UTF_8)));
            channel.force(true);
            log.debug("Acquired single-instance lock at {}", lockPath);
        } catch (OverlappingFileLockException e) {
            closeQuietly();
            throw new IllegalStateException(
                    "Another OpenAutomate Local Agent instance is already running for state directory: "
                            + stateDir + ". Stop the existing agent before starting a new instance.", e);
        } catch (IOException e) {
            closeQuietly();
            throw new IllegalStateException(
                    "Unable to acquire Local Agent instance lock in " + stateDir + ": " + e.getMessage(), e);
        }
    }

    public synchronized boolean isHeldByAnotherProcess() {
        if (lock != null && lock.isValid()) {
            return false;
        }
        Path target = properties.resolveStateDirectory().resolve(LOCK_FILENAME);
        if (!Files.exists(target)) {
            return false;
        }
        try (FileChannel ch = FileChannel.open(target, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock probe = ch.tryLock()) {
            return probe == null;
        } catch (OverlappingFileLockException | IOException e) {
            return true;
        }
    }

    /**
     * Releases the OS-level FileLock and closes the FileChannel.
     * Intentionally keeps agent.lock on disk to avoid the POSIX/Windows lock-file
     * unlink race where two processes could lock different inodes for the same path.
     */
    @PreDestroy
    public synchronized void release() {
        closeQuietly();
        lockPath = null;
    }

    private void closeQuietly() {
        if (lock != null) {
            try {
                lock.release();
            } catch (IOException ignored) {
            }
            lock = null;
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
            }
            channel = null;
        }
    }
}
