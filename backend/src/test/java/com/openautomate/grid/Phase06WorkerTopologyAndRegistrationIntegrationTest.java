package com.openautomate.grid;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.messaging.RabbitMqTopologyConfiguration;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.service.grid.WorkerRegistrationConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 06 Worker Topology and Registration Integration Test.
 * Verifies RabbitMQ worker registration exchange, single-active-consumer quorum queue,
 * dynamic worker queue declaration, and atomic incarnation registration/fencing.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06WorkerTopologyAndRegistrationIntegrationTest {

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private WorkerRegistrationConsumer registrationConsumer;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("workerRegistrationQueue")
    private org.springframework.amqp.core.Queue workerRegistrationQueue;

    @Test
    @DisplayName("Verify worker registration exchange and single-active-consumer quorum queue")
    void testWorkerRegistrationTopology() {
        assertThat(rabbitAdmin).isNotNull();

        // 1. Verify exchange is reachable
        rabbitTemplate.convertAndSend(EXCHANGE_WORKER_REGISTRATION, "worker.register", "{\"ping\":true}");

        // 2. Verify worker registration quorum queue exists on broker
        QueueInformation queueInfo = rabbitAdmin.getQueueInfo(QUEUE_WORKER_REGISTRATION);
        assertThat(queueInfo).isNotNull();
        assertThat(queueInfo.getName()).isEqualTo(QUEUE_WORKER_REGISTRATION);

        // 3. Verify queue declaration configuration
        assertThat(workerRegistrationQueue).isNotNull();
        assertThat(workerRegistrationQueue.getArguments().get("x-queue-type")).isEqualTo("quorum");
        assertThat(workerRegistrationQueue.getArguments().get("x-single-active-consumer")).isEqualTo(true);
    }

    @Test
    @DisplayName("Verify dynamic per-worker queues declaration and routing keys")
    void testDynamicWorkerQueueDeclaration() {
        String testWorkerId = "worker-topo-test-" + UUID.randomUUID().toString().substring(0, 8);

        // Declare queues
        RabbitMqTopologyConfiguration.declareWorkerQueues(rabbitAdmin, testWorkerId);

        String execQueueName = workerExecutionQueueName(testWorkerId);
        String ctrlQueueName = workerControlQueueName(testWorkerId);

        QueueInformation execInfo = rabbitAdmin.getQueueInfo(execQueueName);
        QueueInformation ctrlInfo = rabbitAdmin.getQueueInfo(ctrlQueueName);

        assertThat(execInfo).isNotNull();
        assertThat(ctrlInfo).isNotNull();
        assertThat(execInfo.getName()).isEqualTo(execQueueName);
        assertThat(ctrlInfo.getName()).isEqualTo(ctrlQueueName);
    }

    @Test
    @DisplayName("Verify worker registration and superseded incarnation fencing")
    void testWorkerRegistrationAndIncarnationFencing() throws Exception {
        String workerId = "worker-fence-" + UUID.randomUUID().toString().substring(0, 8);
        String incarnation1 = UUID.randomUUID().toString();
        String incarnation2 = UUID.randomUUID().toString();

        // Register Incarnation 1
        String regPayload1 = """
        {
            "worker_id": "%s",
            "worker_incarnation_id": "%s",
            "hostname": "test-host-1",
            "ip_address": "192.168.1.100",
            "os": "LINUX",
            "os_version": "6.1.0",
            "architecture": "X86_64",
            "cpu_cores": 8,
            "memory_mb": 16384,
            "max_concurrency": 4,
            "labels": ["linux", "headless"],
            "capabilities": [
                {
                    "browser_engine": "CHROMIUM",
                    "browser_version": "130.0",
                    "playwright_revision": "1.48.0",
                    "supports_headless": true,
                    "supports_headed": false
                }
            ]
        }
        """.formatted(workerId, incarnation1);

        registrationConsumer.handleRegistration(mapper.readTree(regPayload1));

        // Verify incarnation 1 is REGISTERED
        ExecutionWorkerEntity worker1 = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnation1)
                .orElse(null);
        assertThat(worker1).isNotNull();
        assertThat(worker1.getStatus()).isEqualTo(WorkerStatus.REGISTERED);
        assertThat(worker1.isFenced()).isFalse();

        // Register Incarnation 2 (superseding incarnation 1)
        String regPayload2 = """
        {
            "worker_id": "%s",
            "worker_incarnation_id": "%s",
            "hostname": "test-host-1",
            "ip_address": "192.168.1.100",
            "os": "LINUX",
            "os_version": "6.1.0",
            "architecture": "X86_64",
            "cpu_cores": 8,
            "memory_mb": 16384,
            "max_concurrency": 4,
            "labels": ["linux", "headless"],
            "capabilities": [
                {
                    "browser_engine": "CHROMIUM",
                    "browser_version": "130.0",
                    "playwright_revision": "1.48.0",
                    "supports_headless": true,
                    "supports_headed": false
                }
            ]
        }
        """.formatted(workerId, incarnation2);

        registrationConsumer.handleRegistration(mapper.readTree(regPayload2));

        // Verify incarnation 2 is REGISTERED
        ExecutionWorkerEntity worker2 = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnation2)
                .orElse(null);
        assertThat(worker2).isNotNull();
        assertThat(worker2.getStatus()).isEqualTo(WorkerStatus.REGISTERED);
        assertThat(worker2.isFenced()).isFalse();

        // Verify incarnation 1 is fenced / terminated
        ExecutionWorkerEntity refreshedWorker1 = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnation1)
                .orElseThrow();
        assertThat(refreshedWorker1.getStatus()).isEqualTo(WorkerStatus.TERMINATED);
        assertThat(refreshedWorker1.isFenced()).isTrue();
    }
}
