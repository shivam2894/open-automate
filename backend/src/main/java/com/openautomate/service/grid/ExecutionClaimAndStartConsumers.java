package com.openautomate.service.grid;

import tools.jackson.databind.JsonNode;
import com.openautomate.service.messaging.ControlPlaneInboxConsumer;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Control Plane consumers for execution claim requests, start requests, and terminal callbacks.
 * Conforms strictly to Phase 06 Revision 06M (§4.2, §8.2, DEP-02-P06-01, DEP-02-P06-02).
 */
@Component
public class ExecutionClaimAndStartConsumers {

    private static final Logger log = LoggerFactory.getLogger(ExecutionClaimAndStartConsumers.class);

    private final ControlPlaneInboxConsumer inboxConsumer;
    private final CanonicalExecutionCoordinationService coordinationService;

    public ExecutionClaimAndStartConsumers(
            ControlPlaneInboxConsumer inboxConsumer,
            CanonicalExecutionCoordinationService coordinationService) {
        this.inboxConsumer = inboxConsumer;
        this.coordinationService = coordinationService;
    }

    @PostConstruct
    public void registerHandlers() {
        inboxConsumer.registerHandler("execution.claim.request", this::handleClaimRequest);
        inboxConsumer.registerHandler("com.openautomate.execution.claim.request", this::handleClaimRequest);

        inboxConsumer.registerHandler("execution.started", this::handleStartRequest);
        inboxConsumer.registerHandler("com.openautomate.execution.started", this::handleStartRequest);

        inboxConsumer.registerHandler("execution.completed", this::handleCompleted);
        inboxConsumer.registerHandler("com.openautomate.execution.completed", this::handleCompleted);

        inboxConsumer.registerHandler("execution.failed", this::handleFailed);
        inboxConsumer.registerHandler("com.openautomate.execution.failed", this::handleFailed);

        inboxConsumer.registerHandler("execution.cancelled", this::handleCancelled);
        inboxConsumer.registerHandler("com.openautomate.execution.cancelled", this::handleCancelled);
    }

    private void handleClaimRequest(JsonNode node) {
        JsonNode data = node.has("data") ? node.get("data") : node;
        String correlationId = getField(node, "correlationid", "correlationId");
        if (correlationId == null) {
            correlationId = getField(data, "correlationid", "correlationId");
        }
        String assignmentId = getField(data, "assignment_id", "assignmentId");
        String workerId = getField(data, "worker_id", "workerId");
        String workerIncarnationId = getField(data, "worker_incarnation_id", "workerIncarnationId");
        long claimGeneration = data.has("claim_generation") ? data.get("claim_generation").asLong(1L)
                : (data.has("claimGeneration") ? data.get("claimGeneration").asLong(1L) : 1L);

        log.info("Processing execution claim request: correlationId={}, assignmentId={}, workerId={}",
                correlationId, assignmentId, workerId);

        coordinationService.confirmExecutionClaim(correlationId, assignmentId, workerId, workerIncarnationId, claimGeneration);
    }

    private void handleStartRequest(JsonNode node) {
        JsonNode data = node.has("data") ? node.get("data") : node;
        String correlationId = getField(node, "correlationid", "correlationId");
        if (correlationId == null) {
            correlationId = getField(data, "correlationid", "correlationId");
        }
        String executionId = getField(data, "execution_id", "executionId");
        String assignmentId = getField(data, "assignment_id", "assignmentId");
        String workerId = getField(data, "worker_id", "workerId");
        String workerIncarnationId = getField(data, "worker_incarnation_id", "workerIncarnationId");
        long claimGeneration = data.has("claim_generation") ? data.get("claim_generation").asLong(1L)
                : (data.has("claimGeneration") ? data.get("claimGeneration").asLong(1L) : 1L);

        log.info("Processing execution start request: correlationId={}, executionId={}, assignmentId={}, workerId={}",
                correlationId, executionId, assignmentId, workerId);

        coordinationService.confirmExecutionStart(correlationId, executionId, assignmentId, workerId, workerIncarnationId, claimGeneration);
    }

    private void handleCompleted(JsonNode node) {
        processTerminal(node, "COMPLETED", "PASSED", "COMPLETED_SUCCESSFULLY");
    }

    private void handleFailed(JsonNode node) {
        processTerminal(node, "FAILED", "FAILED", "TEST_CASE_FAILED");
    }

    private void handleCancelled(JsonNode node) {
        processTerminal(node, "CANCELLED", "CANCELLED", "USER_OR_SUITE_ABORT");
    }

    private void processTerminal(JsonNode node, String assignmentStatus, String executionStatus, String releaseReason) {
        JsonNode data = node.has("data") ? node.get("data") : node;
        String executionId = getField(data, "execution_id", "executionId");
        String assignmentId = getField(data, "assignment_id", "assignmentId");
        String workerId = getField(data, "worker_id", "workerId");
        String workerIncarnationId = getField(data, "worker_incarnation_id", "workerIncarnationId");
        String projectId = getField(data, "project_id", "projectId");
        String suiteExecutionId = getField(data, "suite_execution_id", "suiteExecutionId");
        long claimGeneration = data.has("claim_generation") ? data.get("claim_generation").asLong(1L)
                : (data.has("claimGeneration") ? data.get("claimGeneration").asLong(1L) : 1L);

        if (executionId != null && assignmentId != null && workerId != null && workerIncarnationId != null) {
            log.info("Processing terminal execution event [{}] (status: {}, assignment: {})", executionId, executionStatus, assignmentId);
            coordinationService.executeCanonicalExecutionRelease(
                    projectId != null ? projectId : "default",
                    suiteExecutionId,
                    executionId,
                    assignmentId,
                    workerId,
                    workerIncarnationId,
                    claimGeneration,
                    releaseReason,
                    executionStatus,
                    assignmentStatus
            );
        }
    }

    private String getField(JsonNode node, String snakeCase, String camelCase) {
        if (node.has(snakeCase) && !node.get(snakeCase).isNull()) {
            return node.get(snakeCase).asText();
        }
        if (node.has(camelCase) && !node.get(camelCase).isNull()) {
            return node.get(camelCase).asText();
        }
        return null;
    }
}

