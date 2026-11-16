package com.openautomate.config.messaging;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

/**
 * RabbitMQ 3.13+ AMQP 0-9-1 Topology Configuration.
 * Declares durable exchanges, Raft-based Quorum Queues, binding rules,
 * dead-letter exchange (DLX) routing, and per-worker dedicated queue declarations.
 * Conforms strictly to Phase 04 Revision 04D (§2, §2.1).
 */
@Configuration
@ConditionalOnProperty(name = "openautomate.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class RabbitMqTopologyConfiguration {

    // --------------------------------------------------------------------------
    // Exchanges (Durable)
    // --------------------------------------------------------------------------
    public static final String EXCHANGE_WORKER_REGISTRATION = "openautomate.worker.registration";
    public static final String EXCHANGE_WORKER_DISPATCH = "openautomate.worker.dispatch";
    public static final String EXCHANGE_EXECUTION_CONTROL = "openautomate.execution.control";
    public static final String EXCHANGE_EXECUTION_EVENTS = "openautomate.execution.events";
    public static final String EXCHANGE_SCHEDULER_TOPIC = "openautomate.scheduler.topic";
    public static final String EXCHANGE_BACKGROUND_DIRECT = "openautomate.background.direct";
    public static final String EXCHANGE_DEAD_LETTER_DIRECT = "openautomate.dead-letter.direct";

    // --------------------------------------------------------------------------
    // Control Plane & Platform Quorum Queues
    // --------------------------------------------------------------------------
    public static final String QUEUE_WORKER_REGISTRATION = "queue.controlplane.worker-registration";
    public static final String QUEUE_WORKER_LIFECYCLE = "queue.controlplane.worker-lifecycle";
    public static final String QUEUE_EXECUTION_TELEMETRY = "queue.controlplane.execution-telemetry";
    public static final String QUEUE_EXECUTION_TERMINAL = "queue.controlplane.execution-terminal";
    public static final String QUEUE_SCHEDULER_TRIGGERS = "queue.scheduler.triggers";
    public static final String QUEUE_BACKGROUND_TASKS = "queue.background.tasks";
    public static final String QUEUE_PLATFORM_DEAD_LETTER = "queue.platform.dead-letter";

    // --------------------------------------------------------------------------
    // Canonical Routing Keys
    // --------------------------------------------------------------------------
    public static final String ROUTING_KEY_DLQ_POISON = "dlq.poison";
    public static final String ROUTING_KEY_WORKER_REGISTER = "worker.register";
    public static final String ROUTING_KEY_WORKER_EVENTS = "worker.*";
    public static final String ROUTING_KEY_EXECUTION_CLAIM_REQUEST = "execution.claim.request";
    public static final String ROUTING_KEY_EXECUTION_STARTED = "execution.started";
    public static final String ROUTING_KEY_EXECUTION_START_ABORTED = "execution.start_aborted";
    public static final String ROUTING_KEY_EXECUTION_PROGRESS = "execution.progress";
    public static final String ROUTING_KEY_EXECUTION_LOCATOR_ATTEMPT = "execution.locator_attempt";
    public static final String ROUTING_KEY_EXECUTION_COMPLETED = "execution.completed";
    public static final String ROUTING_KEY_EXECUTION_FAILED = "execution.failed";
    public static final String ROUTING_KEY_EXECUTION_CANCELLED = "execution.cancelled";
    public static final String ROUTING_KEY_EXECUTION_REJECTED = "execution.rejected";
    public static final String ROUTING_KEY_SCHEDULER_FIRE = "suite.schedule.fire";
    public static final String ROUTING_KEY_TASK_DATASET = "task.dataset.parse";
    public static final String ROUTING_KEY_TASK_EXPORT = "task.project.export";
    public static final String ROUTING_KEY_TASK_GIT = "task.git.sync";

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        RabbitAdmin admin = new RabbitAdmin(connectionFactory);
        admin.setAutoStartup(true);
        return admin;
    }

    // --------------------------------------------------------------------------
    // Exchange Beans
    // --------------------------------------------------------------------------
    @Bean
    public DirectExchange workerRegistrationExchange() {
        return new DirectExchange(EXCHANGE_WORKER_REGISTRATION, true, false);
    }

    @Bean
    public DirectExchange workerDispatchExchange() {
        return new DirectExchange(EXCHANGE_WORKER_DISPATCH, true, false);
    }

    @Bean
    public TopicExchange executionControlExchange() {
        return new TopicExchange(EXCHANGE_EXECUTION_CONTROL, true, false);
    }

    @Bean
    public TopicExchange executionEventsExchange() {
        return new TopicExchange(EXCHANGE_EXECUTION_EVENTS, true, false);
    }

    @Bean
    public TopicExchange schedulerTopicExchange() {
        return new TopicExchange(EXCHANGE_SCHEDULER_TOPIC, true, false);
    }

    @Bean
    public DirectExchange backgroundDirectExchange() {
        return new DirectExchange(EXCHANGE_BACKGROUND_DIRECT, true, false);
    }

    @Bean
    public DirectExchange deadLetterDirectExchange() {
        return new DirectExchange(EXCHANGE_DEAD_LETTER_DIRECT, true, false);
    }

    // --------------------------------------------------------------------------
    // Quorum Queue Beans
    // --------------------------------------------------------------------------
    @Bean
    public Queue workerRegistrationQueue() {
        Map<String, Object> args = baseQuorumArgs(5);
        args.put("x-single-active-consumer", true);
        return new Queue(QUEUE_WORKER_REGISTRATION, true, false, false, args);
    }

    @Bean
    public Binding bindingWorkerRegistration(Queue workerRegistrationQueue, DirectExchange workerRegistrationExchange) {
        return BindingBuilder.bind(workerRegistrationQueue).to(workerRegistrationExchange).with(ROUTING_KEY_WORKER_REGISTER);
    }

    @Bean
    public Queue workerLifecycleQueue() {
        Map<String, Object> args = baseQuorumArgs(5);
        return new Queue(QUEUE_WORKER_LIFECYCLE, true, false, false, args);
    }

    @Bean
    public Binding bindingWorkerLifecycle(Queue workerLifecycleQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(workerLifecycleQueue).to(executionEventsExchange).with(ROUTING_KEY_WORKER_EVENTS);
    }

    @Bean
    public Queue executionTelemetryQueue() {
        Map<String, Object> args = baseQuorumArgs(5);
        return new Queue(QUEUE_EXECUTION_TELEMETRY, true, false, false, args);
    }

    @Bean
    public Binding bindingExecutionTelemetryStarted(Queue executionTelemetryQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTelemetryQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_STARTED);
    }

    @Bean
    public Binding bindingExecutionTelemetryProgress(Queue executionTelemetryQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTelemetryQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_PROGRESS);
    }

    @Bean
    public Queue executionTerminalQueue() {
        Map<String, Object> args = baseQuorumArgs(5);
        return new Queue(QUEUE_EXECUTION_TERMINAL, true, false, false, args);
    }

    @Bean
    public Binding bindingExecutionTerminalCompleted(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_COMPLETED);
    }

    @Bean
    public Binding bindingExecutionTerminalFailed(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_FAILED);
    }

    @Bean
    public Binding bindingExecutionTerminalClaimRequest(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_CLAIM_REQUEST);
    }

    @Bean
    public Binding bindingExecutionTerminalStarted(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_STARTED);
    }

    @Bean
    public Binding bindingExecutionTerminalStartAborted(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_START_ABORTED);
    }

    @Bean
    public Binding bindingExecutionTerminalCancelled(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_CANCELLED);
    }

    @Bean
    public Binding bindingExecutionTerminalRejected(Queue executionTerminalQueue, TopicExchange executionEventsExchange) {
        return BindingBuilder.bind(executionTerminalQueue).to(executionEventsExchange).with(ROUTING_KEY_EXECUTION_REJECTED);
    }

    @Bean
    public Queue schedulerTriggersQueue() {
        Map<String, Object> args = baseQuorumArgs(3);
        return new Queue(QUEUE_SCHEDULER_TRIGGERS, true, false, false, args);
    }

    @Bean
    public Binding bindingSchedulerTriggers(Queue schedulerTriggersQueue, TopicExchange schedulerTopicExchange) {
        return BindingBuilder.bind(schedulerTriggersQueue).to(schedulerTopicExchange).with(ROUTING_KEY_SCHEDULER_FIRE);
    }

    @Bean
    public Queue backgroundTasksQueue() {
        Map<String, Object> args = baseQuorumArgs(3);
        return new Queue(QUEUE_BACKGROUND_TASKS, true, false, false, args);
    }

    @Bean
    public Binding bindingBackgroundDataset(Queue backgroundTasksQueue, DirectExchange backgroundDirectExchange) {
        return BindingBuilder.bind(backgroundTasksQueue).to(backgroundDirectExchange).with(ROUTING_KEY_TASK_DATASET);
    }

    @Bean
    public Binding bindingBackgroundExport(Queue backgroundTasksQueue, DirectExchange backgroundDirectExchange) {
        return BindingBuilder.bind(backgroundTasksQueue).to(backgroundDirectExchange).with(ROUTING_KEY_TASK_EXPORT);
    }

    @Bean
    public Binding bindingBackgroundGit(Queue backgroundTasksQueue, DirectExchange backgroundDirectExchange) {
        return BindingBuilder.bind(backgroundTasksQueue).to(backgroundDirectExchange).with(ROUTING_KEY_TASK_GIT);
    }

    @Bean
    public Queue platformDeadLetterQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-queue-type", "quorum");
        args.put("x-overflow", "reject-publish");
        return new Queue(QUEUE_PLATFORM_DEAD_LETTER, true, false, false, args);
    }

    @Bean
    public Binding bindingPlatformDeadLetter(Queue platformDeadLetterQueue, DirectExchange deadLetterDirectExchange) {
        return BindingBuilder.bind(platformDeadLetterQueue).to(deadLetterDirectExchange).with(ROUTING_KEY_DLQ_POISON);
    }

    // --------------------------------------------------------------------------
    // Dedicated Per-Worker Topology Helpers
    // --------------------------------------------------------------------------
    public static String workerExecutionQueueName(String workerId) {
        return "openautomate.execution.worker." + workerId;
    }

    public static String workerControlQueueName(String workerId) {
        return "openautomate.control.worker." + workerId;
    }

    public static String workerDispatchRoutingKey(String workerId) {
        return "execution.dispatch." + workerId;
    }

    public static String workerCancelRoutingKey(String workerId) {
        return "execution.cancel." + workerId;
    }

    public static String workerClaimConfirmedRoutingKey(String workerId) {
        return "execution.claim_confirmed." + workerId;
    }

    public static String workerStartConfirmedRoutingKey(String workerId) {
        return "execution.start_confirmed." + workerId;
    }

    public static String workerFenceRoutingKey(String workerId) {
        return "worker.fence." + workerId;
    }

    public static Queue createWorkerExecutionQueue(String workerId) {
        Map<String, Object> args = new HashMap<>();
        args.put("x-queue-type", "quorum");
        args.put("x-single-active-consumer", true);
        args.put("x-delivery-limit", 3);
        args.put("x-dead-letter-strategy", "at-least-once");
        args.put("x-dead-letter-exchange", EXCHANGE_DEAD_LETTER_DIRECT);
        args.put("x-dead-letter-routing-key", ROUTING_KEY_DLQ_POISON);
        args.put("x-overflow", "reject-publish");
        return new Queue(workerExecutionQueueName(workerId), true, false, false, args);
    }

    public static Queue createWorkerControlQueue(String workerId) {
        Map<String, Object> args = new HashMap<>();
        args.put("x-queue-type", "quorum");
        args.put("x-single-active-consumer", true);
        args.put("x-delivery-limit", 3);
        args.put("x-dead-letter-strategy", "at-least-once");
        args.put("x-dead-letter-exchange", EXCHANGE_DEAD_LETTER_DIRECT);
        args.put("x-dead-letter-routing-key", ROUTING_KEY_DLQ_POISON);
        return new Queue(workerControlQueueName(workerId), true, false, false, args);
    }

    public static void declareWorkerQueues(RabbitAdmin admin, String workerId) {
        Queue execQueue = createWorkerExecutionQueue(workerId);
        admin.declareQueue(execQueue);
        admin.declareBinding(BindingBuilder.bind(execQueue)
                .to(new DirectExchange(EXCHANGE_WORKER_DISPATCH))
                .with(workerDispatchRoutingKey(workerId)));

        Queue ctrlQueue = createWorkerControlQueue(workerId);
        admin.declareQueue(ctrlQueue);
        admin.declareBinding(BindingBuilder.bind(ctrlQueue)
                .to(new TopicExchange(EXCHANGE_EXECUTION_CONTROL))
                .with(workerCancelRoutingKey(workerId)));
        admin.declareBinding(BindingBuilder.bind(ctrlQueue)
                .to(new TopicExchange(EXCHANGE_EXECUTION_CONTROL))
                .with(workerClaimConfirmedRoutingKey(workerId)));
        admin.declareBinding(BindingBuilder.bind(ctrlQueue)
                .to(new TopicExchange(EXCHANGE_EXECUTION_CONTROL))
                .with(workerStartConfirmedRoutingKey(workerId)));
        admin.declareBinding(BindingBuilder.bind(ctrlQueue)
                .to(new TopicExchange(EXCHANGE_EXECUTION_CONTROL))
                .with(workerFenceRoutingKey(workerId)));
    }

    private static Map<String, Object> baseQuorumArgs(int deliveryLimit) {
        Map<String, Object> args = new HashMap<>();
        args.put("x-queue-type", "quorum");
        args.put("x-delivery-limit", deliveryLimit);
        args.put("x-dead-letter-strategy", "at-least-once");
        args.put("x-dead-letter-exchange", EXCHANGE_DEAD_LETTER_DIRECT);
        args.put("x-dead-letter-routing-key", ROUTING_KEY_DLQ_POISON);
        args.put("x-overflow", "reject-publish");
        return args;
    }
}

