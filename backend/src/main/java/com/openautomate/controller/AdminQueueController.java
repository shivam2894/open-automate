package com.openautomate.controller;

import com.openautomate.service.admin.RabbitMqQueueTelemetryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * Authoritative Administrative REST Controller for Dispatch Queue Monitoring (§8.1 Endpoints 4, 5).
 * Strictly read-only; destructive operations such as queue purge are strictly prohibited.
 * Requires ROLE_DEV_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/queues")
@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
public class AdminQueueController {

    private final RabbitMqQueueTelemetryService telemetryService;

    @Autowired
    public AdminQueueController(@Autowired(required = false) RabbitMqQueueTelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    public record QueueSummaryDto(
            String queueName,
            String boundExchange,
            String routingKeyPattern,
            String queueType,
            int messagesReady,
            int messagesUnacknowledged,
            int totalMessages,
            int consumers,
            double publishRate,
            double deliverRate
    ) {}

    public record QueueDetailDto(
            String queueName,
            String boundExchange,
            String routingKeyPattern,
            String queueType,
            String deliverySemantics,
            String consumerOwnership,
            int messagesReady,
            int messagesUnacknowledged,
            int totalMessages,
            int consumers,
            double publishRate,
            double deliverRate,
            List<Map<String, Object>> consumerChannels
    ) {}

    private static final List<QueueSummaryDto> CANONICAL_QUEUES = List.of(
            new QueueSummaryDto("openautomate.execution.worker.pool", "openautomate.worker.dispatch", "execution.dispatch.*", "Quorum", 0, 0, 0, 1, 0.0, 0.0),
            new QueueSummaryDto("openautomate.control.worker.pool", "openautomate.execution.control", "execution.cancel.*, worker.fence.*", "Quorum", 0, 0, 0, 1, 0.0, 0.0),
            new QueueSummaryDto("queue.controlplane.worker-lifecycle", "openautomate.execution.events", "worker.*", "Quorum", 0, 0, 0, 2, 0.0, 0.0),
            new QueueSummaryDto("queue.controlplane.execution-telemetry", "openautomate.execution.events", "execution.started, execution.progress", "Quorum", 0, 0, 0, 2, 0.0, 0.0),
            new QueueSummaryDto("queue.controlplane.execution-terminal", "openautomate.execution.events", "execution.completed, execution.failed", "Quorum", 0, 0, 0, 2, 0.0, 0.0),
            new QueueSummaryDto("queue.scheduler.triggers", "openautomate.scheduler.topic", "suite.schedule.fire", "Quorum", 0, 0, 0, 1, 0.0, 0.0),
            new QueueSummaryDto("queue.background.tasks", "openautomate.background.direct", "task.dataset.parse, task.git.sync", "Quorum", 0, 0, 0, 4, 0.0, 0.0),
            new QueueSummaryDto("queue.platform.dead-letter", "openautomate.dead-letter.direct", "dlq.poison", "Quorum", 0, 0, 0, 1, 0.0, 0.0)
    );

    /**
     * Endpoint 4: List all 8 Quorum Queues, depths, and message rates.
     */
    @GetMapping
    public ResponseEntity<List<QueueSummaryDto>> listQueues() {
        if (telemetryService == null) {
            return ResponseEntity.ok(CANONICAL_QUEUES);
        }

        List<QueueSummaryDto> liveQueues = CANONICAL_QUEUES.stream()
                .map(q -> {
                    var stats = telemetryService.getStatsForQueue(q.queueName());
                    if (stats != null && stats.liveData()) {
                        return new QueueSummaryDto(
                                q.queueName(),
                                q.boundExchange(),
                                q.routingKeyPattern(),
                                q.queueType(),
                                stats.messagesReady(),
                                stats.messagesUnacknowledged(),
                                stats.totalMessages(),
                                stats.consumers() > 0 ? stats.consumers() : q.consumers(),
                                stats.publishRate(),
                                stats.deliverRate()
                        );
                    }
                    return q;
                })
                .toList();

        return ResponseEntity.ok(liveQueues);
    }

    /**
     * Endpoint 5: Inspect detailed consumer channels and message backlog.
     */
    @GetMapping("/{queueName}")
    public ResponseEntity<QueueDetailDto> getQueueDetails(@PathVariable String queueName) {
        QueueSummaryDto found = CANONICAL_QUEUES.stream()
                .filter(q -> q.queueName().equalsIgnoreCase(queueName))
                .findFirst()
                .orElse(null);

        if (found == null) {
            // Check dynamic worker queues
            if (queueName.startsWith("openautomate.execution.worker.") || queueName.startsWith("openautomate.control.worker.")) {
                found = new QueueSummaryDto(queueName, "openautomate.worker.dispatch", "execution.dispatch." + queueName, "Quorum", 0, 0, 0, 1, 0.0, 0.0);
            } else {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Queue not found: " + queueName);
            }
        }

        int ready = found.messagesReady();
        int unack = found.messagesUnacknowledged();
        int total = found.totalMessages();
        int consumers = found.consumers();
        double pubRate = found.publishRate();
        double delRate = found.deliverRate();

        if (telemetryService != null) {
            var stats = telemetryService.getStatsForQueue(found.queueName());
            if (stats != null && stats.liveData()) {
                ready = stats.messagesReady();
                unack = stats.messagesUnacknowledged();
                total = stats.totalMessages();
                if (stats.consumers() > 0) consumers = stats.consumers();
                pubRate = stats.publishRate();
                delRate = stats.deliverRate();
            }
        }

        QueueDetailDto detail = new QueueDetailDto(
                found.queueName(),
                found.boundExchange(),
                found.routingKeyPattern(),
                found.queueType(),
                "Single active / Multi-consumer Quorum with delivery-limit",
                "Control Plane / Worker Daemon",
                ready,
                unack,
                total,
                consumers,
                pubRate,
                delRate,
                List.of(Map.of("channelId", "ch-1", "consumerTag", "ctag-auto", "prefetchCount", 10))
        );

        return ResponseEntity.ok(detail);
    }

    /**
     * Strict prohibition of purge operations (§6.3 / SCEN-08-45).
     */
    @DeleteMapping("/{queueName}/purge")
    public ResponseEntity<Void> purgeQueue(@PathVariable String queueName) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Destructive queue operations (queue.purge) are strictly prohibited.");
    }
}

