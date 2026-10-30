package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Dual-tier clustered project locking service.
 *
 * <p><strong>Tier 1 (Local):</strong> JVM-level {@link ReentrantLock} guaranteeing mutual exclusion
 * and reentrancy within a single process.
 * <p><strong>Tier 2 (Distributed):</strong> PostgreSQL 64-bit session advisory locks ({@code pg_advisory_lock})
 * executed on dedicated pinned database connections with {@code autoCommit = true}.
 */
@Service
public class DistributedProjectLockService {

    private static final Logger log = LoggerFactory.getLogger(DistributedProjectLockService.class);

    private final DataSource dataSource;
    private final OpenAutomateProperties properties;
    private final Path canonicalWorkspaceRoot;
    private final ConcurrentHashMap<Long, DualTierProjectLock> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ReentrantLock> externalPathLocks = new ConcurrentHashMap<>();

    @Autowired
    public DistributedProjectLockService(@Autowired(required = false) DataSource dataSource,
                                         @Autowired(required = false) OpenAutomateProperties properties) {
        this.dataSource = dataSource;
        this.properties = properties;
        this.canonicalWorkspaceRoot = resolveCanonicalWorkspaceRoot(properties);
    }

    public Path getCanonicalWorkspaceRoot() {
        return canonicalWorkspaceRoot;
    }

    /**
     * Acquires a dual-tier project mutation lock for a logical project ID.
     */
    public ProjectLockHandle acquireProjectLock(String projectId) {
        long key = ClusteredLockKeyGenerator.projectKey(projectId);
        DualTierProjectLock lock = getOrCreateLock(key);
        lock.lock();
        return lock;
    }

    /**
     * Acquires a dual-tier filesystem provisioning lock for a workspace path.
     * Enforces the multi-stage filesystem security contract.
     */
    public ProjectLockHandle acquirePathLock(Path path) {
        Path realTarget = toRealPathOrNormalized(path);
        Path root = findMatchingRoot(realTarget);
        long key = ClusteredLockKeyGenerator.pathKey(realTarget, root);
        DualTierProjectLock lock = getOrCreateLock(key);
        lock.lock();
        return lock;
    }

    /**
     * Attempts to acquire a project lock with a timeout.
     */
    public Optional<ProjectLockHandle> tryAcquireProjectLock(String projectId, Duration timeout) {
        long key = ClusteredLockKeyGenerator.projectKey(projectId);
        DualTierProjectLock lock = getOrCreateLock(key);
        try {
            if (lock.tryLock(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
                return Optional.of(lock);
            }
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Attempts to acquire a path lock with a timeout.
     */
    public Optional<ProjectLockHandle> tryAcquirePathLock(Path path, Duration timeout) {
        Path realTarget = toRealPathOrNormalized(path);
        Path root = findMatchingRoot(realTarget);
        long key = ClusteredLockKeyGenerator.pathKey(realTarget, root);
        DualTierProjectLock lock = getOrCreateLock(key);
        try {
            if (lock.tryLock(timeout.toNanos(), TimeUnit.NANOSECONDS)) {
                return Optional.of(lock);
            }
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Resolves a fine-grained lock for a workspace path, returning a {@link ReentrantLock}
     * for seamless compatibility with single-node interfaces.
     */
    public ReentrantLock getProjectLock(Path projectPath) {
        Objects.requireNonNull(projectPath, "projectPath must not be null");
        Path realTarget = toRealPathOrNormalized(projectPath);
        Path root = findMatchingRoot(realTarget);

        if (realTarget.startsWith(root)) {
            long key = ClusteredLockKeyGenerator.pathKey(realTarget, root);
            return getOrCreateLock(key);
        }

        // For external directories (such as @TempDir in unit/integration tests), maintain local mutual exclusion
        return externalPathLocks.computeIfAbsent(realTarget.toString(), k -> new ReentrantLock());
    }

    /**
     * Resolves a fine-grained lock for an identifier (project ID or path string).
     */
    public ReentrantLock getProjectLock(String identifier) {
        Objects.requireNonNull(identifier, "identifier must not be null");
        if (identifier.contains("/") || identifier.contains("\\")) {
            return getProjectLock(Paths.get(identifier));
        }
        long key = ClusteredLockKeyGenerator.projectKey(identifier);
        return getOrCreateLock(key);
    }

    public DualTierProjectLock getOrCreateLock(long key) {
        return locks.computeIfAbsent(key, k -> new DualTierProjectLock(k, dataSource));
    }

    private Path findMatchingRoot(Path realTarget) {
        if (realTarget.startsWith(canonicalWorkspaceRoot)) {
            return canonicalWorkspaceRoot;
        }

        if (properties != null && properties.getAllowedWorkspaces() != null) {
            for (String allowedStr : properties.getAllowedWorkspaces()) {
                Path allowedPath = Paths.get(allowedStr).toAbsolutePath().normalize();
                if (Files.exists(allowedPath)) {
                    try {
                        allowedPath = allowedPath.toRealPath();
                    } catch (IOException ignored) {}
                }
                if (realTarget.startsWith(allowedPath)) {
                    return allowedPath;
                }
            }
        }

        return canonicalWorkspaceRoot;
    }

    private Path toRealPathOrNormalized(Path path) {
        try {
            if (Files.exists(path)) {
                return path.toRealPath();
            }
            Path existing = path;
            while (existing != null && !Files.exists(existing)) {
                existing = existing.getParent();
            }
            if (existing != null) {
                Path realExisting = existing.toRealPath();
                Path rel = existing.relativize(path);
                return realExisting.resolve(rel).normalize();
            }
        } catch (IOException ignored) {}
        return path.toAbsolutePath().normalize();
    }

    private static Path resolveCanonicalWorkspaceRoot(OpenAutomateProperties properties) {
        Path root;
        if (properties != null && properties.getDefaultWorkspacePath() != null) {
            root = properties.getDefaultWorkspacePath();
        } else {
            root = Paths.get(System.getProperty("user.home"), "openautomate-workspace");
        }
        root = root.toAbsolutePath().normalize();
        if (Files.exists(root)) {
            try {
                return root.toRealPath();
            } catch (IOException ignored) {}
        }
        return root;
    }

    /**
     * Lock handle representing an acquired dual-tier lock.
     */
    public interface ProjectLockHandle extends AutoCloseable {
        long getLockKey();
        void unlock();
        @Override
        default void close() {
            unlock();
        }
    }

    /**
     * Reentrant dual-tier lock implementation combining local {@link ReentrantLock}
     * with PostgreSQL session-level advisory locks.
     */
    public static class DualTierProjectLock extends ReentrantLock implements ProjectLockHandle {

        private final long lockKey;
        private final DataSource dataSource;
        private Connection connection;

        public DualTierProjectLock(long lockKey, DataSource dataSource) {
            this.lockKey = lockKey;
            this.dataSource = dataSource;
        }

        @Override
        public long getLockKey() {
            return lockKey;
        }

        @Override
        public void lock() {
            super.lock();
            if (getHoldCount() == 1) {
                try {
                    acquireDistributedLock();
                } catch (Throwable t) {
                    super.unlock();
                    if (t instanceof RuntimeException re) {
                        throw re;
                    }
                    throw new RuntimeException("Failed to acquire distributed advisory lock for key " + lockKey, t);
                }
            }
        }

        @Override
        public void lockInterruptibly() throws InterruptedException {
            super.lockInterruptibly();
            if (getHoldCount() == 1) {
                try {
                    acquireDistributedLock();
                } catch (Throwable t) {
                    super.unlock();
                    if (t instanceof InterruptedException ie) {
                        throw ie;
                    }
                    if (t instanceof RuntimeException re) {
                        throw re;
                    }
                    throw new RuntimeException("Failed to acquire distributed advisory lock for key " + lockKey, t);
                }
            }
        }

        @Override
        public boolean tryLock() {
            boolean localAcquired = super.tryLock();
            if (!localAcquired) {
                return false;
            }
            if (getHoldCount() == 1) {
                try {
                    boolean distAcquired = tryAcquireDistributedLockNonBlocking();
                    if (!distAcquired) {
                        super.unlock();
                        return false;
                    }
                    return true;
                } catch (Throwable t) {
                    super.unlock();
                    if (t instanceof RuntimeException re) {
                        throw re;
                    }
                    throw new RuntimeException("Error during distributed tryLock for key " + lockKey, t);
                }
            }
            return true;
        }

        @Override
        public boolean tryLock(long timeout, TimeUnit unit) throws InterruptedException {
            long start = System.nanoTime();
            long totalNanos = unit.toNanos(timeout);
            boolean localAcquired = super.tryLock(timeout, unit);
            if (!localAcquired) {
                return false;
            }
            if (getHoldCount() == 1) {
                long elapsedNanos = System.nanoTime() - start;
                long remainingNanos = totalNanos - elapsedNanos;
                if (remainingNanos <= 0) {
                    super.unlock();
                    return false;
                }
                try {
                    boolean distAcquired = tryAcquireDistributedLockPolling(remainingNanos, TimeUnit.NANOSECONDS);
                    if (!distAcquired) {
                        super.unlock();
                        return false;
                    }
                    return true;
                } catch (Throwable t) {
                    super.unlock();
                    if (t instanceof InterruptedException ie) {
                        throw ie;
                    }
                    if (t instanceof RuntimeException re) {
                        throw re;
                    }
                    throw new RuntimeException("Error during distributed tryLock with timeout for key " + lockKey, t);
                }
            }
            return true;
        }

        @Override
        public void unlock() {
            if (!isHeldByCurrentThread()) {
                throw new IllegalMonitorStateException("Current thread does not hold lock for key " + lockKey);
            }
            if (getHoldCount() == 1) {
                try {
                    releaseDistributedLock();
                } finally {
                    super.unlock();
                }
            } else {
                super.unlock();
            }
        }

        @Override
        public void close() {
            unlock();
        }

        private void acquireDistributedLock() throws SQLException {
            if (dataSource == null) {
                return;
            }
            Connection conn = dataSource.getConnection();
            conn.setAutoCommit(true);
            try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_advisory_lock(?);")) {
                stmt.setLong(1, lockKey);
                stmt.execute();
                this.connection = conn;
            } catch (Throwable t) {
                safeCloseConnection(conn);
                throw t;
            }
        }

        private boolean tryAcquireDistributedLockNonBlocking() throws SQLException {
            if (dataSource == null) {
                return true;
            }
            Connection conn = dataSource.getConnection();
            conn.setAutoCommit(true);
            try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                stmt.setLong(1, lockKey);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next() && rs.getBoolean(1)) {
                        this.connection = conn;
                        return true;
                    }
                }
                safeCloseConnection(conn);
                return false;
            } catch (Throwable t) {
                safeCloseConnection(conn);
                throw t;
            }
        }

        private boolean tryAcquireDistributedLockPolling(long timeoutNanos, TimeUnit unit) throws SQLException, InterruptedException {
            if (dataSource == null) {
                return true;
            }
            long start = System.nanoTime();
            long totalNanos = timeoutNanos;
            Connection conn = dataSource.getConnection();
            conn.setAutoCommit(true);
            try {
                while (true) {
                    try (PreparedStatement stmt = conn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                        stmt.setLong(1, lockKey);
                        try (ResultSet rs = stmt.executeQuery()) {
                            if (rs.next() && rs.getBoolean(1)) {
                                this.connection = conn;
                                return true;
                            }
                        }
                    }
                    long elapsed = System.nanoTime() - start;
                    if (elapsed >= totalNanos) {
                        safeCloseConnection(conn);
                        return false;
                    }
                    long sleepMs = Math.min(50, TimeUnit.NANOSECONDS.toMillis(totalNanos - elapsed));
                    if (sleepMs > 0) {
                        Thread.sleep(sleepMs);
                    } else {
                        Thread.yield();
                    }
                }
            } catch (Throwable t) {
                safeCloseConnection(conn);
                throw t;
            }
        }

        private void releaseDistributedLock() {
            if (dataSource == null || this.connection == null) {
                return;
            }
            try {
                if (!this.connection.isClosed()) {
                    try (PreparedStatement stmt = this.connection.prepareStatement("SELECT pg_advisory_unlock(?);")) {
                        stmt.setLong(1, lockKey);
                        stmt.execute();
                    }
                }
            } catch (SQLException e) {
                log.warn("Failed to release advisory lock for key {}: {}", lockKey, e.getMessage());
            } finally {
                safeCloseConnection(this.connection);
                this.connection = null;
            }
        }

        private void safeCloseConnection(Connection conn) {
            if (conn == null) {
                return;
            }
            try {
                if (!conn.isClosed()) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("SELECT pg_advisory_unlock_all();");
                    } catch (SQLException ignored) {}
                    conn.close();
                }
            } catch (SQLException ignored) {}
        }
    }
}

