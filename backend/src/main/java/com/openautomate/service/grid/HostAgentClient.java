package com.openautomate.service.grid;

/**
 * Interface representing the host-level agent responsible for process and container supervision.
 * In production, this communicates with the native host daemon (openautomate-host-agent).
 * Conforms strictly to Phase 06 Revision 06M (§8.1, Scenario 9).
 */
public interface HostAgentClient {

    /**
     * Issues an authenticated termination request to kill the runaway worker container/process.
     *
     * @param workerId worker identity
     * @param workerIncarnationId incarnation identity
     * @return true if kill command was accepted and issued
     */
    boolean terminateWorkerProcess(String workerId, String workerIncarnationId);

    /**
     * Verifies whether the worker process or any child process is still alive.
     *
     * @param workerId worker identity
     * @param workerIncarnationId incarnation identity
     * @return true if process or any cgroup PID remains alive; false if confirmed empty
     */
    boolean isProcessAlive(String workerId, String workerIncarnationId);
}

