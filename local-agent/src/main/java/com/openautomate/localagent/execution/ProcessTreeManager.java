package com.openautomate.localagent.execution;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Cross-platform process-tree ownership tracker (macOS, Windows, Linux).
 * Tracks only child processes explicitly spawned for a given assignmentId
 * so unrelated user browser windows are never terminated.
 */
@Component
public class ProcessTreeManager {

    private static final Logger log = LoggerFactory.getLogger(ProcessTreeManager.class);

    private final ConcurrentHashMap<String, Set<Long>> assignmentPids = new ConcurrentHashMap<>();

    public Set<Long> snapshotCurrentChildPids() {
        return ProcessHandle.current().children()
                .map(ProcessHandle::pid)
                .collect(Collectors.toSet());
    }

    public void registerNewChildren(String assignmentId, Set<Long> baselineChildPids) {
        if (assignmentId == null) {
            return;
        }
        Set<Long> owned = assignmentPids.computeIfAbsent(assignmentId, k -> ConcurrentHashMap.newKeySet());
        ProcessHandle.current().children()
                .filter(ph -> baselineChildPids == null || !baselineChildPids.contains(ph.pid()))
                .forEach(ph -> owned.add(ph.pid()));
    }

    public void registerPid(String assignmentId, long pid) {
        if (assignmentId != null && pid > 0) {
            assignmentPids.computeIfAbsent(assignmentId, k -> ConcurrentHashMap.newKeySet()).add(pid);
        }
    }

    public boolean terminateAssignmentProcessTree(String assignmentId) {
        Set<Long> pids = assignmentPids.remove(assignmentId);
        if (pids == null || pids.isEmpty()) {
            return true;
        }
        boolean allTerminated = true;
        for (Long pid : pids) {
            ProcessHandle.of(pid).ifPresent(root -> {
                List<ProcessHandle> descendants = root.descendants().collect(Collectors.toList());
                for (ProcessHandle child : descendants) {
                    safeDestroy(child, false);
                }
                safeDestroy(root, false);

                try {
                    root.onExit().get(1500, TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }

                for (ProcessHandle child : descendants) {
                    if (child.isAlive()) {
                        safeDestroy(child, true);
                    }
                }
                if (root.isAlive()) {
                    safeDestroy(root, true);
                }
            });
            if (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
                allTerminated = false;
                log.warn("Process pid={} for assignment {} remained alive after forcible destroy", pid, assignmentId);
            }
        }
        return allTerminated;
    }

    public void clearAssignment(String assignmentId) {
        if (assignmentId != null) {
            assignmentPids.remove(assignmentId);
        }
    }

    private void safeDestroy(ProcessHandle handle, boolean force) {
        try {
            if (handle.isAlive()) {
                if (force) {
                    handle.destroyForcibly();
                } else {
                    handle.destroy();
                }
            }
        } catch (Exception e) {
            log.debug("Failed to {} process pid={}: {}", force ? "destroyForcibly" : "destroy",
                    handle.pid(), e.getMessage());
        }
    }
}
