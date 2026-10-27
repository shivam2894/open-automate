package com.openautomate.dto.log;

import java.time.Instant;

/**
 * Representation of a structured log record parsed from Log4j 2 JSONL logs.
 */
public record LogEntryDto(
        String id,
        Instant timestamp,
        String level,
        String logger,
        String threadName,
        String message,
        String appName,
        String appVersion,
        String nodeId,
        String correlationId,
        String projectId,
        String testCaseId,
        String suiteId,
        String executionId,
        String exception,
        String exceptionMessage,
        String stackTrace,
        String source
) {}
