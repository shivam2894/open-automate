package com.openautomate.observability;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMqRelabelingMatrixTest {

    private static final Pattern RULE_1_WORKER_DISPATCH = Pattern.compile("^openautomate\\.execution\\.worker\\.[a-zA-Z0-9_-]+$");
    private static final Pattern RULE_2_WORKER_CONTROL = Pattern.compile("^openautomate\\.(worker\\.control|control\\.worker)\\.[a-zA-Z0-9_-]+$");
    private static final Pattern RULE_3_EXECUTION_EVENTS = Pattern.compile("^openautomate\\.execution\\.events$");
    private static final Pattern RULE_4_CANCEL_SIGNALS = Pattern.compile("^openautomate\\.execution\\.cancel\\.[a-zA-Z0-9_-]+$");
    private static final Pattern RULE_5_DEAD_LETTER = Pattern.compile("^openautomate\\.(dlq|(execution\\.)?retry\\.[a-zA-Z0-9_-]+)$");

    /**
     * Simulates the exact 7-stage sequential Alloy relabeling pipeline in `prometheus.relabel.rabbitmq_queues`.
     */
    private String applyRelabeling(String queue, String incomingQueueType) {
        // Rule 0: labeldrop regex = "^queue_type$"
        String queueType = "";

        if (queue == null) {
            queue = "";
        }

        // Rule 1: Worker Execution Dispatch
        if (RULE_1_WORKER_DISPATCH.matcher(queue).matches()) {
            queueType = "worker_dispatch";
        }
        // Rule 2: Worker Control
        else if (RULE_2_WORKER_CONTROL.matcher(queue).matches()) {
            queueType = "worker_control";
        }
        // Rule 3: Execution Progress Events
        else if (RULE_3_EXECUTION_EVENTS.matcher(queue).matches()) {
            queueType = "execution_events";
        }
        // Rule 4: Execution Cancellation Broadcast Signals
        else if (RULE_4_CANCEL_SIGNALS.matcher(queue).matches()) {
            queueType = "cancel_signals";
        }
        // Rule 5: Dead-Letter & Retry Queues
        else if (RULE_5_DEAD_LETTER.matcher(queue).matches()) {
            queueType = "dead_letter";
        }

        // Rule 6: Fallback for Unmatched / Rogue Queues
        if (queueType.isEmpty()) {
            queueType = "unknown";
        }

        return queueType;
    }

    @ParameterizedTest(name = "Case {0}: queue={1}, incoming={2} -> final={3}, alert20={4}")
    @CsvSource(delimiter = '|', value = {
            "1  | openautomate.execution.worker.w-01       | ''             | worker_dispatch | false",
            "2  | openautomate.execution.worker.w-01       | legacy_type    | worker_dispatch | false",
            "3  | openautomate.worker.control.w-01         | ''             | worker_control  | false",
            "4  | openautomate.control.worker.w-01         | worker_dispatch| worker_control  | false",
            "5  | openautomate.execution.events            | ''             | execution_events| false",
            "6  | openautomate.execution.cancel.exec-uuid-99| ''            | cancel_signals  | false",
            "7  | openautomate.dlq                         | ''             | dead_letter     | false",
            "8  | openautomate.execution.retry.exec-uuid-99 | ''            | dead_letter     | false",
            "9  | legacy.worker.queue                      | ''             | unknown         | true",
            "10 | legacy.worker.tasks                      | legacy_type    | unknown         | true",
            "11 | unregistered.rogue.queue                 | unknown        | unknown         | true",
            "12 | custom.broker.feed                       | high_priority  | unknown         | true",
            "13 | ''                                       | ''             | unknown         | true",
            "14 | ''                                       | ''             | unknown         | true",
            "15 | openautomate.execution.worker.           | ''             | unknown         | true",
            "16 | openautomate.execution.worker            | ''             | unknown         | true",
            "17 | openautomate.execution.worker.w1.invalid | ''             | unknown         | true",
            "18 | openautomate.worker.control.             | ''             | unknown         | true",
            "19 | openautomate.execution.events.extra      | ''             | unknown         | true",
            "20 | openautomate.execution.retry.            | ''             | unknown         | true",
            "21 | openautomate.dlq.poison                  | ''             | unknown         | true"
    })
    @DisplayName("Verify 21-case RabbitMQ relabeling acceptance and adversarial matrix")
    void testRabbitMqRelabelingMatrix(int caseNum, String queue, String incoming, String expectedType, boolean shouldAlert20) {
        String finalQueueType = applyRelabeling(queue.trim(), incoming.trim());
        assertThat(finalQueueType).isEqualTo(expectedType.trim());

        boolean alert20Fires = "unknown".equals(finalQueueType);
        assertThat(alert20Fires).isEqualTo(shouldAlert20);
    }
}

