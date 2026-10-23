package com.openautomate.service;

import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Centralized in-memory project-path concurrency coordinator.
 * Shares project-scoped locks across Git operations, project creation,
 * and workspace orphan reconciliation to eliminate check-then-act races.
 *
 * <p><strong>Single-Node Operational Boundary (Finding F-03):</strong>
 * This service coordinates concurrency within a single JVM process using
 * {@link ReentrantLock}. For single-host deployments (Stage 8 baseline),
 * this completely guarantees thread safety for concurrent workspace filesystem operations.
 *
 * <p><strong>Cluster / Multi-Node Scalability Note:</strong>
 * In multi-node deployments where multiple OpenAutomate instances mount a shared filesystem,
 * in-memory locks do not provide cross-node coordination. In such environments,
 * a distributed locking mechanism (e.g., PostgreSQL {@code pg_advisory_lock} or Redis Redlock)
 * must be configured to coordinate mutations across cluster nodes.
 */
@Service
public class ProjectConcurrencyLockService {

    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public ReentrantLock getProjectLock(Path projectPath) {
        String key = projectPath.toAbsolutePath().normalize().toString();
        return locks.computeIfAbsent(key, k -> new ReentrantLock());
    }

    public ReentrantLock getProjectLock(String pathString) {
        return getProjectLock(Path.of(pathString));
    }
}
