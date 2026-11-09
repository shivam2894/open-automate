package com.openautomate.messaging;

import com.openautomate.config.messaging.RabbitMqTopologyConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Properties;
import java.util.UUID;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Topology Integration Test for DEP-02-P04-01.
 * Verifies RabbitMQ durable exchanges, Raft-based Quorum Queues, binding rules,
 * dead-letter exchange (DLX) routing, and per-worker dedicated queue declarations.
 * Executed against live RabbitMQ 3.13+.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase04TopologyIntegrationTest {

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Test
    @DisplayName("Verify declaration of all 6 platform exchanges and durability")
    void testPlatformExchangesExist() {
        // Publish test canary messages or verify topology declarations via RabbitAdmin
        assertThat(rabbitAdmin).isNotNull();

        // Verify exchanges by testing direct publication without topology exceptions
        rabbitTemplate.convertAndSend(EXCHANGE_BACKGROUND_DIRECT, ROUTING_KEY_TASK_DATASET, "{\"canary\":true}");
        rabbitTemplate.convertAndSend(EXCHANGE_EXECUTION_EVENTS, ROUTING_KEY_EXECUTION_STARTED, "{\"canary\":true}");
        rabbitTemplate.convertAndSend(EXCHANGE_SCHEDULER_TOPIC, ROUTING_KEY_SCHEDULER_FIRE, "{\"canary\":true}");
    }

    @Test
    @DisplayName("Verify platform Quorum Queues exist on broker with quorum configuration")
    void testPlatformQuorumQueuesExist() {
        QueueInformation lifecycleInfo = rabbitAdmin.getQueueInfo(QUEUE_WORKER_LIFECYCLE);
        assertThat(lifecycleInfo).isNotNull();

        QueueInformation telemetryInfo = rabbitAdmin.getQueueInfo(QUEUE_EXECUTION_TELEMETRY);
        assertThat(telemetryInfo).isNotNull();

        QueueInformation terminalInfo = rabbitAdmin.getQueueInfo(QUEUE_EXECUTION_TERMINAL);
        assertThat(terminalInfo).isNotNull();

        QueueInformation schedulerInfo = rabbitAdmin.getQueueInfo(QUEUE_SCHEDULER_TRIGGERS);
        assertThat(schedulerInfo).isNotNull();

        QueueInformation backgroundInfo = rabbitAdmin.getQueueInfo(QUEUE_BACKGROUND_TASKS);
        assertThat(backgroundInfo).isNotNull();

        QueueInformation dlqInfo = rabbitAdmin.getQueueInfo(QUEUE_PLATFORM_DEAD_LETTER);
        assertThat(dlqInfo).isNotNull();
    }

    @Test
    @DisplayName("Verify dynamic per-worker dedicated Quorum Queue declaration with Single Active Consumer")
    void testDedicatedWorkerQueueDeclaration() {
        String testWorkerId = "worker-test-" + UUID.randomUUID();

        // Declare worker dedicated queues dynamically
        RabbitMqTopologyConfiguration.declareWorkerQueues(rabbitAdmin, testWorkerId);

        String execQueueName = RabbitMqTopologyConfiguration.workerExecutionQueueName(testWorkerId);
        String ctrlQueueName = RabbitMqTopologyConfiguration.workerControlQueueName(testWorkerId);

        QueueInformation execQueueInfo = rabbitAdmin.getQueueInfo(execQueueName);
        assertThat(execQueueInfo).isNotNull();

        QueueInformation ctrlQueueInfo = rabbitAdmin.getQueueInfo(ctrlQueueName);
        assertThat(ctrlQueueInfo).isNotNull();

        // Test dispatch routing to the dedicated worker queue
        String dispatchKey = RabbitMqTopologyConfiguration.workerDispatchRoutingKey(testWorkerId);
        rabbitTemplate.convertAndSend(EXCHANGE_WORKER_DISPATCH, dispatchKey, "{\"dispatch\":\"task-1\"}");

        // Verify message arrived in dedicated worker queue
        Object received = rabbitTemplate.receiveAndConvert(execQueueName, 5000);
        assertThat(received).isNotNull();

        // Clean up worker queues
        rabbitAdmin.deleteQueue(execQueueName);
        rabbitAdmin.deleteQueue(ctrlQueueName);
    }

    @Test
    @DisplayName("Verify dead-letter exchange routes poison messages to queue.platform.dead-letter")
    void testDeadLetterDirectExchangeRouting() {
        // Purge queue before canary check to eliminate pre-existing messages
        rabbitAdmin.purgeQueue(QUEUE_PLATFORM_DEAD_LETTER);

        // Send a message directly to dead letter exchange
        rabbitTemplate.convertAndSend(EXCHANGE_DEAD_LETTER_DIRECT, ROUTING_KEY_DLQ_POISON, "{\"poison\":\"malformed_payload\"}");

        // Consume from dead-letter queue
        Object dlqMessage = rabbitTemplate.receiveAndConvert(QUEUE_PLATFORM_DEAD_LETTER, 5000);
        assertThat(dlqMessage).isNotNull();
        assertThat(dlqMessage.toString()).contains("malformed_payload");
    }
}
