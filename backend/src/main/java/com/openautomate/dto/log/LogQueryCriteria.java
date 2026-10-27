package com.openautomate.dto.log;

import java.time.Instant;
import java.util.Set;

/**
 * Filter criteria for structured historical log queries.
 */
public record LogQueryCriteria(
        String source,
        Set<String> levels,
        Instant from,
        Instant to,
        String search,
        String correlationId,
        String projectId,
        String testCaseId,
        String suiteId,
        String executionId,
        String logger,
        String nodeId,
        int page,
        int size,
        String sortOrder
) {
    public LogQueryCriteria {
        if (source == null || source.isBlank()) {
            source = "all";
        }
        if (page < 0) {
            page = 0;
        }
        if (size <= 0) {
            size = 50;
        } else if (size > 200) {
            size = 200;
        }
        if (sortOrder == null || (!sortOrder.equalsIgnoreCase("ASC") && !sortOrder.equalsIgnoreCase("DESC"))) {
            sortOrder = "DESC";
        } else {
            sortOrder = sortOrder.toUpperCase();
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String source = "all";
        private Set<String> levels;
        private Instant from;
        private Instant to;
        private String search;
        private String correlationId;
        private String projectId;
        private String testCaseId;
        private String suiteId;
        private String executionId;
        private String logger;
        private String nodeId;
        private int page = 0;
        private int size = 50;
        private String sortOrder = "DESC";

        public Builder source(String source) { this.source = source; return this; }
        public Builder levels(Set<String> levels) { this.levels = levels; return this; }
        public Builder from(Instant from) { this.from = from; return this; }
        public Builder to(Instant to) { this.to = to; return this; }
        public Builder search(String search) { this.search = search; return this; }
        public Builder correlationId(String correlationId) { this.correlationId = correlationId; return this; }
        public Builder projectId(String projectId) { this.projectId = projectId; return this; }
        public Builder testCaseId(String testCaseId) { this.testCaseId = testCaseId; return this; }
        public Builder suiteId(String suiteId) { this.suiteId = suiteId; return this; }
        public Builder executionId(String executionId) { this.executionId = executionId; return this; }
        public Builder logger(String logger) { this.logger = logger; return this; }
        public Builder nodeId(String nodeId) { this.nodeId = nodeId; return this; }
        public Builder page(int page) { this.page = page; return this; }
        public Builder size(int size) { this.size = size; return this; }
        public Builder sortOrder(String sortOrder) { this.sortOrder = sortOrder; return this; }

        public LogQueryCriteria build() {
            return new LogQueryCriteria(source, levels, from, to, search, correlationId, projectId,
                    testCaseId, suiteId, executionId, logger, nodeId, page, size, sortOrder);
        }
    }
}
