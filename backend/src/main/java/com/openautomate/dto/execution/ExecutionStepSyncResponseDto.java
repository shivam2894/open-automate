package com.openautomate.dto.execution;

import com.openautomate.model.execution.StepExecutionResult;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Bounded paginated sync response for revalidating execution progress and backfilling lost steps.
 */
public class ExecutionStepSyncResponseDto {

    @JsonProperty("steps")
    private List<StepExecutionResult> steps;

    @JsonProperty("from_sequence")
    private long fromSequence;

    @JsonProperty("to_sequence")
    private long toSequence;

    @JsonProperty("has_more")
    private boolean hasMore;

    @JsonProperty("latest_committed_sequence")
    private long latestCommittedSequence;

    public ExecutionStepSyncResponseDto() {
    }

    public ExecutionStepSyncResponseDto(List<StepExecutionResult> steps, long fromSequence, long toSequence, boolean hasMore, long latestCommittedSequence) {
        this.steps = steps;
        this.fromSequence = fromSequence;
        this.toSequence = toSequence;
        this.hasMore = hasMore;
        this.latestCommittedSequence = latestCommittedSequence;
    }

    public List<StepExecutionResult> getSteps() {
        return steps;
    }

    public void setSteps(List<StepExecutionResult> steps) {
        this.steps = steps;
    }

    public long getFromSequence() {
        return fromSequence;
    }

    public void setFromSequence(long fromSequence) {
        this.fromSequence = fromSequence;
    }

    public long getToSequence() {
        return toSequence;
    }

    public void setToSequence(long toSequence) {
        this.toSequence = toSequence;
    }

    public boolean isHasMore() {
        return hasMore;
    }

    public void setHasMore(boolean hasMore) {
        this.hasMore = hasMore;
    }

    public long getLatestCommittedSequence() {
        return latestCommittedSequence;
    }

    public void setLatestCommittedSequence(long latestCommittedSequence) {
        this.latestCommittedSequence = latestCommittedSequence;
    }
}
