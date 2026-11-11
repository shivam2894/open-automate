package com.openautomate.service.admin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.*;

/**
 * Read-only RabbitMQ Management API telemetry service for Dispatch Queue Inspection (§6.4 / F-08-07).
 * Connects over telemetry-net with short bounded timeouts (2000ms), caches telemetry with 5-second TTL,
 * and falls back gracefully to topology defaults if RabbitMQ Management is unreachable.
 */
@Service
public class RabbitMqQueueTelemetryService {

    private static final Logger log = LoggerFactory.getLogger(RabbitMqQueueTelemetryService.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;

    private volatile Map<String, QueueLiveStats> cachedStats = Collections.emptyMap();
    private volatile long lastFetchTimeNanos = 0;
    private static final long CACHE_TTL_NANOS = 5_000_000_000L; // 5 seconds

    public record QueueLiveStats(
            int messagesReady,
            int messagesUnacknowledged,
            int totalMessages,
            int consumers,
            double publishRate,
            double deliverRate,
            boolean liveData
    ) {}

    @Autowired
    public RabbitMqQueueTelemetryService(
            @Value("${openautomate.rabbitmq.management.url:${SPRING_RABBITMQ_MANAGEMENT_URL:http://${spring.rabbitmq.host:localhost}:15672/api/queues}}") String managementUrl,
            @Value("${spring.rabbitmq.username:guest}") String username,
            @Value("${spring.rabbitmq.password:guest}") String password,
            @Value("${openautomate.rabbitmq.management.enabled:true}") boolean enabled,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.enabled = enabled;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(2000));
        requestFactory.setReadTimeout(Duration.ofMillis(2000));

        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(managementUrl)
                .defaultHeaders(headers -> headers.setBasicAuth(username, password))
                .build();
    }

    public QueueLiveStats getStatsForQueue(String queueName) {
        Map<String, QueueLiveStats> stats = getLiveStats();
        return stats.getOrDefault(queueName, new QueueLiveStats(0, 0, 0, 0, 0.0, 0.0, false));
    }

    public Map<String, QueueLiveStats> getLiveStats() {
        if (!enabled) {
            return Collections.emptyMap();
        }

        long now = System.nanoTime();
        if (now - lastFetchTimeNanos < CACHE_TTL_NANOS && !cachedStats.isEmpty()) {
            return cachedStats;
        }

        try {
            String json = restClient.get()
                    .retrieve()
                    .body(String.class);

            if (json != null && !json.isBlank()) {
                JsonNode root = objectMapper.readTree(json);
                if (root.isArray()) {
                    Map<String, QueueLiveStats> freshMap = new HashMap<>();
                    for (JsonNode qNode : root) {
                        String name = qNode.path("name").asText();
                        int ready = qNode.path("messages_ready").asInt(0);
                        int unack = qNode.path("messages_unacknowledged").asInt(0);
                        int total = qNode.path("messages").asInt(ready + unack);
                        int consumers = qNode.path("consumers").asInt(0);

                        double pubRate = 0.0;
                        double delRate = 0.0;
                        JsonNode stats = qNode.path("message_stats");
                        if (!stats.isMissingNode()) {
                            pubRate = stats.path("publish_details").path("rate").asDouble(0.0);
                            delRate = stats.path("deliver_get_details").path("rate").asDouble(0.0);
                        }

                        freshMap.put(name, new QueueLiveStats(ready, unack, total, consumers, pubRate, delRate, true));
                    }
                    this.cachedStats = freshMap;
                    this.lastFetchTimeNanos = now;
                    return freshMap;
                }
            }
        } catch (Exception ex) {
            log.debug("RabbitMQ Management API telemetry polling skipped/unavailable: {}", ex.getMessage());
        }

        return cachedStats;
    }
}

