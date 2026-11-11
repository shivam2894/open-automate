package com.openautomate.service.grid;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.messaging.RabbitMqTopologyConfiguration;
import com.openautomate.dto.grid.WorkerCapabilityDto;
import com.openautomate.dto.grid.WorkerRegistrationRequestDto;
import com.openautomate.service.messaging.ControlPlaneInboxConsumer;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Consumer for worker registration events on openautomate.worker.registration.
 * Conforms strictly to Phase 06 Revision 06M (§3.1, DEP-02-P06-01).
 * <p>
 * Enforces:
 * 1. Single Active Consumer coordination.
 * 2. Atomic worker registration and superseded incarnation fencing.
 * 3. Dynamic declaration of dedicated worker execution and control queues.
 */
@Component
public class WorkerRegistrationConsumer {

    private static final Logger log = LoggerFactory.getLogger(WorkerRegistrationConsumer.class);

    private final ControlPlaneInboxConsumer inboxConsumer;
    private final WorkerRegistryService workerRegistryService;
    private final RabbitAdmin rabbitAdmin;
    private final ObjectMapper objectMapper;

    @Autowired
    public WorkerRegistrationConsumer(ControlPlaneInboxConsumer inboxConsumer,
                                    WorkerRegistryService workerRegistryService,
                                    @Autowired(required = false) RabbitAdmin rabbitAdmin,
                                    ObjectMapper objectMapper) {
        this.inboxConsumer = inboxConsumer;
        this.workerRegistryService = workerRegistryService;
        this.rabbitAdmin = rabbitAdmin;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void registerHandler() {
        inboxConsumer.registerHandler("com.openautomate.worker.registered", this::handleRegistration);
        inboxConsumer.registerHandler("worker.register", this::handleRegistration);
        inboxConsumer.registerHandler("com.openautomate.worker.drain_completed", this::handleDrainCompleted);
        inboxConsumer.registerHandler("worker.drain_completed", this::handleDrainCompleted);
    }

    public void handleDrainCompleted(JsonNode node) {
        try {
            JsonNode data = node.has("data") ? node.get("data") : node;
            String workerId = getField(data, "worker_id", "workerId");
            String incarnationId = getField(data, "worker_incarnation_id", "workerIncarnationId");
            if (workerId != null && incarnationId != null) {
                workerRegistryService.completeDrain(workerId, incarnationId);
            } else {
                log.warn("Missing workerId or incarnationId in drain completion event: {}", node);
            }
        } catch (Exception ex) {
            log.error("Failed to process worker.drain_completed event: {}", ex.getMessage(), ex);
        }
    }

    public void handleRegistration(JsonNode node) {
        try {
            JsonNode data = node.has("data") ? node.get("data") : node;
            WorkerRegistrationRequestDto dto = new WorkerRegistrationRequestDto();

            String workerId = getField(data, "worker_id", "workerId");
            String incarnationId = getField(data, "worker_incarnation_id", "workerIncarnationId");
            String hostname = getField(data, "hostname", "hostname");
            String ipAddress = getField(data, "ip_address", "ipAddress");
            String os = getField(data, "os", "os");
            String osVersion = getField(data, "os_version", "osVersion");
            String arch = getField(data, "architecture", "architecture");

            dto.setWorkerId(workerId);
            dto.setWorkerIncarnationId(incarnationId);
            dto.setHostname(hostname != null ? hostname : "unknown-host");
            dto.setIpAddress(ipAddress != null ? ipAddress : "127.0.0.1");
            dto.setOs(os != null ? os : "LINUX");
            dto.setOsVersion(osVersion);
            dto.setArchitecture(arch != null ? arch : "X86_64");

            if (data.has("cpu_cores")) {
                dto.setCpuCores(data.get("cpu_cores").asInt(1));
            } else if (data.has("cpuCores")) {
                dto.setCpuCores(data.get("cpuCores").asInt(1));
            }

            if (data.has("memory_mb")) {
                dto.setMemoryMb(data.get("memory_mb").asInt(1024));
            } else if (data.has("memoryMb")) {
                dto.setMemoryMb(data.get("memoryMb").asInt(1024));
            }

            if (data.has("max_concurrency")) {
                dto.setMaxConcurrency(data.get("max_concurrency").asInt(2));
            } else if (data.has("maxConcurrency")) {
                dto.setMaxConcurrency(data.get("maxConcurrency").asInt(2));
            }

            if (data.has("labels") && data.get("labels").isArray()) {
                List<String> labels = objectMapper.convertValue(data.get("labels"), new TypeReference<List<String>>() {});
                dto.setLabels(labels);
            }

            if (data.has("capabilities") && data.get("capabilities").isArray()) {
                List<WorkerCapabilityDto> caps = new ArrayList<>();
                for (JsonNode capNode : data.get("capabilities")) {
                    String playwrightRev = getField(capNode, "playwright_revision", "playwrightRevision");
                    WorkerCapabilityDto capDto = new WorkerCapabilityDto(
                            getField(capNode, "browser_engine", "browserEngine"),
                            getField(capNode, "browser_channel", "browserChannel"),
                            getField(capNode, "browser_version", "browserVersion"),
                            playwrightRev != null && !playwrightRev.isBlank() ? playwrightRev : "1.48.0",
                            capNode.has("supports_headless") ? capNode.get("supports_headless").asBoolean(true) : true,
                            capNode.has("supports_headed") ? capNode.get("supports_headed").asBoolean(false) : false,
                            getField(capNode, "executable_path", "executablePath")
                    );
                    caps.add(capDto);
                }
                dto.setCapabilities(caps);
            }

            log.info("Processing AMQP worker registration for [{}] (incarnation [{}])", workerId, incarnationId);
            workerRegistryService.registerWorker(dto, dto.getIpAddress());

            if (rabbitAdmin != null) {
                RabbitMqTopologyConfiguration.declareWorkerQueues(rabbitAdmin, workerId);
                log.info("Declared dedicated worker queues on RabbitMQ for [{}]", workerId);
            }
        } catch (Exception ex) {
            log.error("Failed to process AMQP worker registration: {}", ex.getMessage(), ex);
            throw new RuntimeException("Worker registration failed: " + ex.getMessage(), ex);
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
