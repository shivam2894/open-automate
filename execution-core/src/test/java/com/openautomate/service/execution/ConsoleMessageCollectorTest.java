package com.openautomate.service.execution;

import com.microsoft.playwright.ConsoleMessage;
import com.microsoft.playwright.Page;
import com.openautomate.dto.browser.ConsoleMessageDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit test suite for ConsoleMessageCollector & ConsoleLogMasker (Stage 10-D).
 *
 * Verifies:
 * - Buffer bounding at 1,000 max capacity.
 * - Preferential error retention eviction policy.
 * - Secret masking ([MASKED]) for Bearer tokens, query params, JSON keys, and tokens.
 * - Step correlation (active stepIndex vs null out-of-step).
 * - Thread-safety under high concurrency.
 * - Playwright listener attachment deduplication and cleanup.
 * - Deterministic serialization to console-logs.json.
 */
class ConsoleMessageCollectorTest {

    private ConsoleMessageCollector collector;

    @BeforeEach
    void setUp() {
        collector = new ConsoleMessageCollector(1000);
    }

    // =========================================================================
    // 1. Buffer Capacity & Bounding (C3)
    // =========================================================================

    @Test
    @DisplayName("Collector retains messages below capacity without truncation")
    void testCollectorBelowCapacity() {
        for (int i = 1; i <= 50; i++) {
            collector.recordMessage(Instant.now(), "INFO", "Message " + i, null);
        }

        assertThat(collector.size()).isEqualTo(50);
        assertThat(collector.isTruncated()).isFalse();
        assertThat(collector.getMessages()).hasSize(50);
    }

    @Test
    @DisplayName("Collector never exceeds max capacity (1,000 entries)")
    void testCollectorNeverExceedsCapacity() {
        for (int i = 1; i <= 1500; i++) {
            collector.recordMessage(Instant.now(), "INFO", "Log " + i, null);
        }

        assertThat(collector.size()).isEqualTo(1000);
        assertThat(collector.isTruncated()).isTrue();
        assertThat(collector.getMessages()).hasSize(1000);
    }

    @Test
    @DisplayName("Constructor rejects non-positive capacity")
    void testConstructorRejectsNonPositiveCapacity() {
        assertThatThrownBy(() -> new ConsoleMessageCollector(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be strictly positive");

        assertThatThrownBy(() -> new ConsoleMessageCollector(-5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // =========================================================================
    // 2. Preferential Error Retention Policy
    // =========================================================================

    @Test
    @DisplayName("Preferential Error Retention: Oldest non-error message is evicted when capacity is reached")
    void testPreferentialRetention_evictsOldestNonError() {
        ConsoleMessageCollector smallCollector = new ConsoleMessageCollector(5);

        // Fill with: [E1, I1, I2, E2, I3]
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 1", null);
        smallCollector.recordMessage(Instant.now(), "INFO", "Info 1", null);
        smallCollector.recordMessage(Instant.now(), "INFO", "Info 2", null);
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 2", null);
        smallCollector.recordMessage(Instant.now(), "INFO", "Info 3", null);

        assertThat(smallCollector.size()).isEqualTo(5);
        assertThat(smallCollector.isTruncated()).isFalse();

        // Add 6th message: E3
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 3", null);

        assertThat(smallCollector.size()).isEqualTo(5);
        assertThat(smallCollector.isTruncated()).isTrue();

        // Oldest non-error ("Info 1") should have been evicted!
        List<ConsoleMessageDto> messages = smallCollector.getMessages();
        List<String> texts = messages.stream().map(ConsoleMessageDto::getText).toList();
        assertThat(texts).containsExactly("Error 1", "Info 2", "Error 2", "Info 3", "Error 3");
    }

    @Test
    @DisplayName("Preferential Error Retention: When buffer is full of errors, incoming error evicts oldest error (FIFO)")
    void testPreferentialRetention_fullErrorsEvictsOldestError() {
        ConsoleMessageCollector smallCollector = new ConsoleMessageCollector(3);

        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 1", null);
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 2", null);
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 3", null);

        assertThat(smallCollector.isTruncated()).isFalse();

        // Add 4th error: should evict Error 1
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 4", null);

        assertThat(smallCollector.size()).isEqualTo(3);
        assertThat(smallCollector.isTruncated()).isTrue();

        List<String> texts = smallCollector.getMessages().stream().map(ConsoleMessageDto::getText).toList();
        assertThat(texts).containsExactly("Error 2", "Error 3", "Error 4");
    }

    @Test
    @DisplayName("Preferential Error Retention: When buffer is full of errors, incoming non-error is dropped")
    void testPreferentialRetention_fullErrorsDropsIncomingNonError() {
        ConsoleMessageCollector smallCollector = new ConsoleMessageCollector(3);

        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 1", null);
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 2", null);
        smallCollector.recordMessage(Instant.now(), "ERROR", "Error 3", null);

        // Add non-error INFO: should be dropped to preserve 100% errors
        smallCollector.recordMessage(Instant.now(), "INFO", "Info 1", null);

        assertThat(smallCollector.size()).isEqualTo(3);
        assertThat(smallCollector.isTruncated()).isTrue();

        List<String> texts = smallCollector.getMessages().stream().map(ConsoleMessageDto::getText).toList();
        assertThat(texts).containsExactly("Error 1", "Error 2", "Error 3");
    }

    // =========================================================================
    // 3. Secret Redaction / Masking (C4)
    // =========================================================================

    @Test
    @DisplayName("Secret Masking: Redacts Bearer tokens in text and location")
    void testSecretMasking_bearerToken() {
        collector.recordMessage(
                Instant.now(),
                "INFO",
                "Request header: Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.e30.t-IDcbyZr-A",
                "https://api.example.com/v1/auth?token=bearerToken"
        );

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getText()).isEqualTo("Request header: Authorization: Bearer [MASKED]");
        assertThat(msg.getLocation()).isEqualTo("https://api.example.com/v1/auth?token=[MASKED]");
        assertThat(msg.getText()).doesNotContain("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9");
    }

    @Test
    @DisplayName("Secret Masking: Redacts sensitive query parameters (password, secret, apiKey, token)")
    void testSecretMasking_queryParams() {
        collector.recordMessage(
                Instant.now(),
                "WARN",
                "Navigating to https://example.com/login?username=admin&password=SuperSecretPassword123!&api_key=ak_987654321",
                null
        );

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getText()).contains("username=admin");
        assertThat(msg.getText()).contains("password=[MASKED]");
        assertThat(msg.getText()).contains("api_key=[MASKED]");
        assertThat(msg.getText()).doesNotContain("SuperSecretPassword123!");
        assertThat(msg.getText()).doesNotContain("ak_987654321");
    }

    @Test
    @DisplayName("Secret Masking: Redacts sensitive JSON keys")
    void testSecretMasking_jsonKeys() {
        String jsonPayload = "Payload received: {\"user\": \"alice\", \"password\": \"mySecretPass\", \"accessToken\": \"tok_abc123\"}";
        collector.recordMessage(Instant.now(), "INFO", jsonPayload, null);

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getText()).contains("\"user\": \"alice\"");
        assertThat(msg.getText()).contains("\"password\": \"[MASKED]\"");
        assertThat(msg.getText()).contains("\"accessToken\": \"[MASKED]\"");
        assertThat(msg.getText()).doesNotContain("mySecretPass");
        assertThat(msg.getText()).doesNotContain("tok_abc123");
    }

    @Test
    @DisplayName("Secret Masking: Redacts worker (owk_) and upload (aut_) tokens")
    void testSecretMasking_workerAndUploadTokens() {
        collector.recordMessage(
                Instant.now(),
                "INFO",
                "Handshake initiated with worker owk_prod-worker-9982 and token aut_upload-sec-7721",
                null
        );

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getText()).isEqualTo("Handshake initiated with worker owk_[MASKED] and token aut_[MASKED]");
        assertThat(msg.getText()).doesNotContain("owk_prod-worker-9982");
        assertThat(msg.getText()).doesNotContain("aut_upload-sec-7721");
    }

    @Test
    @DisplayName("Secret Masking: Truncates excessively long log lines (>4096 chars)")
    void testSecretMasking_lineLengthTruncation() {
        String longText = "X".repeat(5000);
        collector.recordMessage(Instant.now(), "INFO", longText, null);

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getText().length()).isEqualTo(4096 + " ... [TRUNCATED]".length());
        assertThat(msg.getText()).endsWith(" ... [TRUNCATED]");
    }

    // =========================================================================
    // 4. Step Correlation (C5)
    // =========================================================================

    @Test
    @DisplayName("Step Correlation: Out-of-step messages use canonical stepIndex = null")
    void testStepCorrelation_outOfStepIsNull() {
        collector.setCurrentStepIndex(null);
        collector.recordMessage(Instant.now(), "INFO", "Out-of-step message", null);

        ConsoleMessageDto msg = collector.getMessages().get(0);
        assertThat(msg.getStepIndex()).isNull();
    }

    @Test
    @DisplayName("Step Correlation: Messages emitted during active steps receive matching stepIndex")
    void testStepCorrelation_activeStepIndex() {
        collector.setCurrentStepIndex(1);
        collector.recordMessage(Instant.now(), "INFO", "Step 1 action", null);

        collector.setCurrentStepIndex(2);
        collector.recordMessage(Instant.now(), "INFO", "Step 2 action", null);

        collector.setCurrentStepIndex(null);
        collector.recordMessage(Instant.now(), "INFO", "Post-step action", null);

        List<ConsoleMessageDto> messages = collector.getMessages();
        assertThat(messages.get(0).getStepIndex()).isEqualTo(1);
        assertThat(messages.get(1).getStepIndex()).isEqualTo(2);
        assertThat(messages.get(2).getStepIndex()).isNull();
    }

    @Test
    @DisplayName("Step Correlation: getStepErrors filters only ERROR-level messages for targeted step")
    void testStepCorrelation_getStepErrorsFiltering() {
        collector.setCurrentStepIndex(1);
        collector.recordMessage(Instant.now(), "INFO", "Step 1 info", null);
        collector.recordMessage(Instant.now(), "ERROR", "Step 1 error A", null);
        collector.recordMessage(Instant.now(), "ERROR", "Step 1 error B", null);

        collector.setCurrentStepIndex(2);
        collector.recordMessage(Instant.now(), "ERROR", "Step 2 error", null);

        List<ConsoleMessageDto> step1Errors = collector.getStepErrors(1);
        assertThat(step1Errors).hasSize(2);
        assertThat(step1Errors.stream().map(ConsoleMessageDto::getText).toList())
                .containsExactly("Step 1 error A", "Step 1 error B");

        List<String> step1ErrorTexts = collector.getStepErrorTexts(1, 10);
        assertThat(step1ErrorTexts).containsExactly("Step 1 error A", "Step 1 error B");

        // Capped limit
        List<String> cappedErrorTexts = collector.getStepErrorTexts(1, 1);
        assertThat(cappedErrorTexts).hasSize(1).containsExactly("Step 1 error A");
    }

    // =========================================================================
    // 5. Playwright Type Mapping & Page Attachment
    // =========================================================================

    @Test
    @DisplayName("Level Mapping: Canonical levels correctly mapped from Playwright types")
    void testPlaywrightTypeMapping() {
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("error")).isEqualTo("ERROR");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("warning")).isEqualTo("WARN");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("warn")).isEqualTo("WARN");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("info")).isEqualTo("INFO");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("log")).isEqualTo("INFO");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("debug")).isEqualTo("DEBUG");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("trace")).isEqualTo("DEBUG");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel("verbose")).isEqualTo("DEBUG");
        assertThat(ConsoleMessageCollector.mapPlaywrightTypeToCanonicalLevel(null)).isEqualTo("INFO");
    }

    @Test
    @DisplayName("Page Attachment: Deduplicates listener registration when called multiple times on same page")
    void testPageAttachment_deduplication() {
        Page mockPage = mock(Page.class);
        when(mockPage.isClosed()).thenReturn(false);

        collector.attachToPage(mockPage);
        collector.attachToPage(mockPage); // Second call should be a no-op

        verify(mockPage, times(1)).onConsoleMessage(any());
        verify(mockPage, times(1)).onPageError(any());
    }

    @Test
    @DisplayName("Page Detachment: Detaches listeners and cleans up references")
    void testPageDetachment_cleansUpListeners() {
        Page mockPage = mock(Page.class);
        when(mockPage.isClosed()).thenReturn(false);

        collector.attachToPage(mockPage);
        collector.detachFromPage(mockPage);

        verify(mockPage, times(1)).offConsoleMessage(any());
        verify(mockPage, times(1)).offPageError(any());
    }

    // =========================================================================
    // 6. Concurrency Safety
    // =========================================================================

    @Test
    @DisplayName("Concurrency: Safe under multi-threaded writes without exceeding capacity")
    void testConcurrencySafety() throws InterruptedException {
        int threadCount = 10;
        int messagesPerThread = 200;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);

        for (int t = 0; t < threadCount; t++) {
            final int threadId = t;
            executor.submit(() -> {
                try {
                    for (int m = 0; m < messagesPerThread; m++) {
                        String level = (m % 5 == 0) ? "ERROR" : "INFO";
                        collector.recordMessage(Instant.now(), level, "Thread " + threadId + " msg " + m, null);
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        boolean completed = latch.await(10, TimeUnit.SECONDS);
        executor.shutdown();
        assertThat(completed).isTrue();

        assertThat(collector.size()).isEqualTo(1000);
        assertThat(collector.isTruncated()).isTrue();
        assertThat(collector.getMessages()).hasSize(1000);
    }

    // =========================================================================
    // 7. JSON Artifact Serialization (C6)
    // =========================================================================

    @Test
    @DisplayName("Serialization: Produces valid JSON and writes to console-logs.json")
    void testJsonSerializationAndFileWriting(@org.junit.jupiter.api.io.TempDir Path tempDir) throws IOException {
        collector.setCurrentStepIndex(1);
        collector.recordMessage(Instant.now(), "INFO", "Application boot", "https://example.com:1:1");
        collector.recordMessage(Instant.now(), "ERROR", "Network connection failed", null);

        collector.setCurrentStepIndex(null);
        collector.recordMessage(Instant.now(), "DEBUG", "Background sync completed", null);

        String json = collector.serializeToJson();
        assertThat(json).contains("\"level\" : \"INFO\"");
        assertThat(json).contains("\"stepIndex\" : 1");
        assertThat(json).contains("\"level\" : \"ERROR\"");
        assertThat(json).contains("\"level\" : \"DEBUG\"");

        Path artifactPath = tempDir.resolve("console-logs.json");
        collector.writeToFile(artifactPath);

        assertThat(Files.exists(artifactPath)).isTrue();
        String fileContent = Files.readString(artifactPath);
        assertThat(fileContent).isEqualTo(json);

        // Deserialization round-trip
        ObjectMapper mapper = new ObjectMapper();
        List<?> parsed = mapper.readValue(fileContent, List.class);
        assertThat(parsed).hasSize(3);
    }
}
