package com.openautomate.service.execution;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.localagent.PersonalAgentEligibilityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Single source of truth for resolving the execution target across all execution-creation paths.
 * Preserves legacy {@code distributed} routing semantics while enforcing Revision 2.6 conflict rules.
 */
@Component
public class ExecutionTargetResolver {

    private final PersonalAgentEligibilityService personalAgentEligibilityService;

    public ExecutionTargetResolver() {
        this.personalAgentEligibilityService = null;
    }

    @Autowired
    public ExecutionTargetResolver(
            @Autowired(required = false) PersonalAgentEligibilityService personalAgentEligibilityService) {
        this.personalAgentEligibilityService = personalAgentEligibilityService;
    }

    public record ResolvedTarget(ExecutionTarget executionTarget, String targetWorkerId) {
        public boolean isDistributed() {
            return executionTarget == ExecutionTarget.DISTRIBUTED_GRID
                    || executionTarget == ExecutionTarget.PERSONAL_AGENT;
        }
    }

    /**
     * Resolves an {@link ExecutionRequest} into a non-null {@link ResolvedTarget}.
     */
    public ResolvedTarget resolve(ExecutionRequest request, ExecutionDispatchService dispatchService) {
        ExecutionTarget explicitTarget = request != null ? request.getExecutionTarget() : null;
        Boolean distributed = request != null ? request.getDistributed() : null;
        String targetWorkerId = request != null ? normalizeWorkerId(request.getTargetWorkerId()) : null;
        UUID ownerUserId = (request != null && request.getTargetOwnerUserId() != null)
                ? request.getTargetOwnerUserId()
                : extractCurrentUserId();
        return resolve(explicitTarget, distributed, targetWorkerId, dispatchService, ownerUserId);
    }

    /**
     * Resolves a {@link StartSuiteExecutionRequest} into a non-null {@link ResolvedTarget}.
     */
    public ResolvedTarget resolveForSuite(
            StartSuiteExecutionRequest request,
            boolean gridEnabled,
            ExecutionDispatchService dispatchService) {
        return resolveForSuite(request, gridEnabled, dispatchService, extractCurrentUserId());
    }

    public ResolvedTarget resolveForSuite(
            StartSuiteExecutionRequest request,
            boolean gridEnabled,
            ExecutionDispatchService dispatchService,
            UUID ownerUserId) {
        ExecutionTarget explicitTarget = request != null ? request.getExecutionTarget() : null;
        String targetWorkerId = request != null ? normalizeWorkerId(request.getTargetWorkerId()) : null;
        if (explicitTarget == null) {
            // Preserve existing SuiteExecutionService behavior where gridEnabled selects DISTRIBUTED_GRID vs LOCAL_ENGINE
            return resolve(null, gridEnabled, targetWorkerId, dispatchService, ownerUserId);
        }
        return resolve(explicitTarget, null, targetWorkerId, dispatchService, ownerUserId);
    }

    /**
     * Shared-session executions are strictly restricted to LOCAL_ENGINE.
     */
    public ResolvedTarget resolveForSharedSession(ExecutionRequest request) {
        if (request != null) {
            if (request.getExecutionTarget() == ExecutionTarget.PERSONAL_AGENT
                    || request.getExecutionTarget() == ExecutionTarget.DISTRIBUTED_GRID) {
                throw new IllegalArgumentException(
                        "SHARED_SESSION execution is only supported on LOCAL_ENGINE");
            }
            if (normalizeWorkerId(request.getTargetWorkerId()) != null) {
                throw new IllegalArgumentException(
                        "targetWorkerId is only supported when executionTarget is PERSONAL_AGENT");
            }
        }
        return new ResolvedTarget(ExecutionTarget.LOCAL_ENGINE, null);
    }

    /**
     * Core precedence and conflict resolution matching Revision 2.6 Section 3.2.
     */
    public ResolvedTarget resolve(
            ExecutionTarget explicitTarget,
            Boolean distributed,
            String targetWorkerId,
            ExecutionDispatchService dispatchService) {
        return resolve(explicitTarget, distributed, targetWorkerId, dispatchService, extractCurrentUserId());
    }

    public ResolvedTarget resolve(
            ExecutionTarget explicitTarget,
            Boolean distributed,
            String targetWorkerId,
            ExecutionDispatchService dispatchService,
            UUID ownerUserId) {

        String normalizedWorkerId = normalizeWorkerId(targetWorkerId);

        if (explicitTarget == null) {
            if (normalizedWorkerId != null) {
                throw new IllegalArgumentException(
                        "targetWorkerId is only valid when executionTarget is PERSONAL_AGENT");
            }
            boolean isDistributed = Boolean.TRUE.equals(distributed)
                    || (!Boolean.FALSE.equals(distributed) && dispatchService != null
                            && dispatchService.hasActiveWorkers());
            return new ResolvedTarget(
                    isDistributed ? ExecutionTarget.DISTRIBUTED_GRID : ExecutionTarget.LOCAL_ENGINE,
                    null);
        }

        switch (explicitTarget) {
            case LOCAL_ENGINE -> {
                if (Boolean.TRUE.equals(distributed)) {
                    throw new IllegalArgumentException(
                            "Conflicting execution settings: executionTarget=LOCAL_ENGINE cannot be combined with distributed=true");
                }
                if (normalizedWorkerId != null) {
                    throw new IllegalArgumentException(
                            "targetWorkerId is only valid when executionTarget is PERSONAL_AGENT");
                }
                return new ResolvedTarget(ExecutionTarget.LOCAL_ENGINE, null);
            }
            case DISTRIBUTED_GRID -> {
                if (Boolean.FALSE.equals(distributed)) {
                    throw new IllegalArgumentException(
                            "Conflicting execution settings: executionTarget=DISTRIBUTED_GRID cannot be combined with distributed=false");
                }
                if (normalizedWorkerId != null) {
                    throw new IllegalArgumentException(
                            "targetWorkerId is only valid when executionTarget is PERSONAL_AGENT");
                }
                return new ResolvedTarget(ExecutionTarget.DISTRIBUTED_GRID, null);
            }
            case PERSONAL_AGENT -> {
                if (Boolean.FALSE.equals(distributed)) {
                    throw new IllegalArgumentException(
                            "Conflicting execution settings: executionTarget=PERSONAL_AGENT cannot be combined with distributed=false");
                }
                if (personalAgentEligibilityService == null) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "No online Local Agent available: Personal Agent eligibility service is not configured");
                }
                String resolvedWorkerId = personalAgentEligibilityService.resolveEligibleWorkerId(
                        ownerUserId, normalizedWorkerId);
                return new ResolvedTarget(ExecutionTarget.PERSONAL_AGENT, resolvedWorkerId);
            }
            default -> throw new IllegalArgumentException("Unsupported executionTarget: " + explicitTarget);
        }
    }

    public UUID extractCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SecurityUser user) {
            return user.getId();
        }
        return null;
    }

    private static String normalizeWorkerId(String targetWorkerId) {
        if (targetWorkerId == null) {
            return null;
        }
        String trimmed = targetWorkerId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
