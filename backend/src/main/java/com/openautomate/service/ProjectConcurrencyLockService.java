package com.openautomate.service;

import com.openautomate.service.cluster.DistributedProjectLockService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Clustered project-path concurrency coordinator facade.
 * Coordinates mutations using dual-tier distributed locking (local ReentrantLock
 * and PostgreSQL session advisory locks) via {@link DistributedProjectLockService}.
 */
@Service
public class ProjectConcurrencyLockService {

    private final DistributedProjectLockService distributedLockService;
    private final ConcurrentHashMap<String, ReentrantLock> fallbackLocks = new ConcurrentHashMap<>();

    public ProjectConcurrencyLockService() {
        this(null);
    }

    @Autowired
    public ProjectConcurrencyLockService(@Autowired(required = false) DistributedProjectLockService distributedLockService) {
        this.distributedLockService = distributedLockService;
    }

    public ReentrantLock getProjectLock(Path projectPath) {
        if (distributedLockService != null) {
            return distributedLockService.getProjectLock(projectPath);
        }
        String key = projectPath.toAbsolutePath().normalize().toString();
        return fallbackLocks.computeIfAbsent(key, k -> new ReentrantLock());
    }

    public ReentrantLock getProjectLock(String pathString) {
        if (distributedLockService != null) {
            return distributedLockService.getProjectLock(pathString);
        }
        return getProjectLock(Path.of(pathString));
    }
}
