package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.ConsoleMessage;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.WebError;
import com.openautomate.dto.browser.ConsoleMessageDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Thread-safe, bounded circular buffer telemetry collector capturing browser console messages
 * and uncaught JavaScript page exceptions.
 *
 * Enforces Phase 10 Canonical Contract §6:
 * - Maximum capacity: 1,000 entries.
 * - Preferential error retention: When at capacity, evicts the oldest non-error message (DEBUG, INFO, WARN).
 *   If the buffer is full of errors, evicts the oldest error for an incoming error, or drops an incoming non-error.
 * - Canonical severity representation: DEBUG, INFO, WARN, ERROR.
 * - Sensitive secret redaction ([MASKED]) on message text and locations.
 * - Execution step correlation: active 1-based stepIndex during steps, canonical null for out-of-step events.
 * - Lifecycle context & page attachment with deduplication and clean listener deregistration.
 * - Deterministic serialization to console-logs.json (CONSOLE_LOG artifact).
 */
public class ConsoleMessageCollector {

    private static final Logger log = LoggerFactory.getLogger(ConsoleMessageCollector.class);

    public static final int DEFAULT_MAX_CAPACITY = 1000;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final int maxCapacity;
    private final LinkedList<ConsoleMessageDto> buffer = new LinkedList<>();
    private final AtomicBoolean truncated = new AtomicBoolean(false);
    private final AtomicReference<Integer> currentStepIndex = new AtomicReference<>(null);
    private final AtomicReference<String> currentInvocationId = new AtomicReference<>(null);
    private final AtomicReference<Integer> currentExecutionSeq = new AtomicReference<>(null);
    private final ReentrantLock lock = new ReentrantLock();

    private final Map<BrowserContext, ContextListeners> attachedContexts = new ConcurrentHashMap<>();
    private final Map<Page, PageListeners> attachedPages = new ConcurrentHashMap<>();

    private static class ContextListeners {
        final Consumer<ConsoleMessage> consoleConsumer;
        final Consumer<WebError> webErrorConsumer;

        ContextListeners(Consumer<ConsoleMessage> consoleConsumer, Consumer<WebError> webErrorConsumer) {
            this.consoleConsumer = consoleConsumer;
            this.webErrorConsumer = webErrorConsumer;
        }
    }

    private static class PageListeners {
        final Consumer<ConsoleMessage> consoleConsumer;
        final Consumer<String> errorConsumer;

        PageListeners(Consumer<ConsoleMessage> consoleConsumer, Consumer<String> errorConsumer) {
            this.consoleConsumer = consoleConsumer;
            this.errorConsumer = errorConsumer;
        }
    }

    public ConsoleMessageCollector() {
        this(DEFAULT_MAX_CAPACITY);
    }

    public ConsoleMessageCollector(int maxCapacity) {
        if (maxCapacity <= 0) {
            throw new IllegalArgumentException("maxCapacity must be strictly positive; got: " + maxCapacity);
        }
        this.maxCapacity = maxCapacity;
    }

    public int getCapacity() {
        return maxCapacity;
    }

    public boolean isTruncated() {
        return truncated.get();
    }

    public void setCurrentStepIndex(Integer stepIndex) {
        this.currentStepIndex.set(stepIndex);
    }

    public Integer getCurrentStepIndex() {
        return this.currentStepIndex.get();
    }

    public void setCurrentInvocationContext(String invocationId, Integer executionSeq) {
        this.currentInvocationId.set(invocationId);
        this.currentExecutionSeq.set(executionSeq);
        this.currentStepIndex.set(executionSeq);
    }

    public void clearCurrentInvocationContext() {
        this.currentInvocationId.set(null);
        this.currentExecutionSeq.set(null);
        this.currentStepIndex.set(null);
    }

    public String getCurrentInvocationId() {
        return this.currentInvocationId.get();
    }

    public Integer getCurrentExecutionSeq() {
        return this.currentExecutionSeq.get();
    }

    /**
     * Attaches console message and web error listeners to a Playwright BrowserContext.
     * Automatically captures telemetry from all current and dynamically created pages/popups
     * without race conditions.
     *
     * @param context the BrowserContext to attach listeners to
     */
    public void attachToContext(BrowserContext context) {
        if (context == null) {
            return;
        }
        if (attachedContexts.containsKey(context)) {
            return;
        }

        Consumer<ConsoleMessage> consoleConsumer = msg -> {
            try {
                recordConsoleMessage(msg);
            } catch (Exception ex) {
                log.warn("Error capturing context console message: {}", ex.getMessage());
            }
        };

        Consumer<WebError> webErrorConsumer = webError -> {
            try {
                if (webError != null && webError.error() != null) {
                    recordPageError(webError.error());
                }
            } catch (Exception ex) {
                log.warn("Error capturing context web error: {}", ex.getMessage());
            }
        };

        try {
            context.onConsoleMessage(consoleConsumer);
            context.onWebError(webErrorConsumer);
            attachedContexts.put(context, new ContextListeners(consoleConsumer, webErrorConsumer));

            context.onClose(ctx -> detachFromContext(ctx));
        } catch (Exception ex) {
            log.warn("Failed to attach console telemetry listeners to BrowserContext: {}", ex.getMessage());
        }
    }

    /**
     * Detaches telemetry listeners from a Playwright BrowserContext.
     *
     * @param context the BrowserContext to detach from
     */
    public void detachFromContext(BrowserContext context) {
        if (context == null) {
            return;
        }
        ContextListeners listeners = attachedContexts.remove(context);
        if (listeners != null) {
            try {
                context.offConsoleMessage(listeners.consoleConsumer);
                context.offWebError(listeners.webErrorConsumer);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Attaches console message and page error listeners to an individual Playwright Page.
     * Deduplicates: if the page's parent context is already listening, or if already attached to this Page,
     * no duplicate listeners are registered.
     *
     * @param page the Page to attach listeners to
     */
    public void attachToPage(Page page) {
        if (page == null || page.isClosed()) {
            return;
        }
        if (page.context() != null && attachedContexts.containsKey(page.context())) {
            // Context-level listener is active; avoid double-counting events
            return;
        }
        if (attachedPages.containsKey(page)) {
            return;
        }

        Consumer<ConsoleMessage> consoleConsumer = msg -> {
            try {
                recordConsoleMessage(msg);
            } catch (Exception ex) {
                log.warn("Error capturing console message: {}", ex.getMessage());
            }
        };

        Consumer<String> errorConsumer = err -> {
            try {
                recordPageError(err);
            } catch (Exception ex) {
                log.warn("Error capturing page error: {}", ex.getMessage());
            }
        };

        try {
            page.onConsoleMessage(consoleConsumer);
            page.onPageError(errorConsumer);
            attachedPages.put(page, new PageListeners(consoleConsumer, errorConsumer));

            page.onClose(p -> detachFromPage(p));
        } catch (Exception ex) {
            log.warn("Failed to attach console telemetry listeners to page: {}", ex.getMessage());
        }
    }

    /**
     * Detaches console telemetry listeners from a specified Page.
     *
     * @param page the Page to detach from
     */
    public void detachFromPage(Page page) {
        if (page == null) {
            return;
        }
        PageListeners listeners = attachedPages.remove(page);
        if (listeners != null && !page.isClosed()) {
            try {
                page.offConsoleMessage(listeners.consoleConsumer);
                page.offPageError(listeners.errorConsumer);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Detaches listeners from all currently attached contexts and pages, clearing internal references.
     */
    public void detachAll() {
        for (Map.Entry<BrowserContext, ContextListeners> entry : attachedContexts.entrySet()) {
            BrowserContext ctx = entry.getKey();
            ContextListeners listeners = entry.getValue();
            if (ctx != null) {
                try {
                    ctx.offConsoleMessage(listeners.consoleConsumer);
                    ctx.offWebError(listeners.webErrorConsumer);
                } catch (Exception ignored) {
                }
            }
        }
        attachedContexts.clear();

        for (Map.Entry<Page, PageListeners> entry : attachedPages.entrySet()) {
            Page page = entry.getKey();
            PageListeners listeners = entry.getValue();
            if (page != null && !page.isClosed()) {
                try {
                    page.offConsoleMessage(listeners.consoleConsumer);
                    page.offPageError(listeners.errorConsumer);
                } catch (Exception ignored) {
                }
            }
        }
        attachedPages.clear();
    }

    /**
     * Records a native Playwright ConsoleMessage.
     *
     * @param message the Playwright ConsoleMessage
     */
    public void recordConsoleMessage(ConsoleMessage message) {
        if (message == null) {
            return;
        }
        Instant timestamp = Instant.now();
        String level = mapPlaywrightTypeToCanonicalLevel(message.type());
        String text = message.text();
        String rawLocation = message.location();
        String location = (rawLocation != null && !rawLocation.isBlank()) ? rawLocation.trim() : null;

        recordMessage(timestamp, level, text, location);
    }

    /**
     * Records an uncaught JavaScript page exception.
     *
     * @param error the uncaught error message or stack trace string
     */
    public void recordPageError(String error) {
        if (error == null || error.isBlank()) {
            return;
        }
        Instant timestamp = Instant.now();
        recordMessage(timestamp, "ERROR", error, null);
    }

    /**
     * Records a structured telemetry message with secret masking and preferential error retention.
     *
     * @param timestamp event timestamp (UTC)
     * @param level     severity level (DEBUG, INFO, WARN, ERROR)
     * @param text      message body text
     * @param location  optional source location
     */
    public void recordMessage(Instant timestamp, String level, String text, String location) {
        Instant ts = timestamp != null ? timestamp : Instant.now();
        String lvl = normalizeLevel(level);
        String maskedText = ConsoleLogMasker.mask(text != null ? text : "");
        String maskedLocation = location != null ? ConsoleLogMasker.mask(location) : null;
        Integer stepIdx = this.currentStepIndex.get();
        String invocationId = this.currentInvocationId.get();
        Integer executionSeq = this.currentExecutionSeq.get();

        ConsoleMessageDto dto = new ConsoleMessageDto(
                ts, lvl, maskedText, maskedLocation, stepIdx, invocationId, executionSeq);
        addMessage(dto);
    }

    private void addMessage(ConsoleMessageDto dto) {
        lock.lock();
        try {
            if (buffer.size() < maxCapacity) {
                buffer.add(dto);
            } else {
                // Buffer is at capacity: enforce preferential error retention policy
                boolean isError = "ERROR".equalsIgnoreCase(dto.getLevel());

                // 1. Search for oldest non-error message to evict
                int oldestNonErrorIndex = -1;
                int idx = 0;
                for (ConsoleMessageDto existing : buffer) {
                    if (!"ERROR".equalsIgnoreCase(existing.getLevel())) {
                        oldestNonErrorIndex = idx;
                        break;
                    }
                    idx++;
                }

                if (oldestNonErrorIndex != -1) {
                    // Evict oldest non-error entry (preferential retention of errors)
                    buffer.remove(oldestNonErrorIndex);
                    buffer.add(dto);
                    truncated.set(true);
                } else {
                    // Buffer is completely full of ERROR entries
                    if (isError) {
                        // Incoming message is an ERROR: FIFO eviction among errors
                        buffer.removeFirst();
                        buffer.add(dto);
                        truncated.set(true);
                    } else {
                        // Incoming message is non-error (DEBUG, INFO, WARN):
                        // Cannot evict an existing ERROR for a lower-severity entry; drop incoming message
                        truncated.set(true);
                    }
                }
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns an unmodifiable snapshot of currently retained messages in chronological order.
     */
    public List<ConsoleMessageDto> getMessages() {
        lock.lock();
        try {
            return Collections.unmodifiableList(new ArrayList<>(buffer));
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns the number of currently retained messages.
     */
    public int size() {
        lock.lock();
        try {
            return buffer.size();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Clears all retained messages, resets truncation flag and step index.
     */
    public void clear() {
        lock.lock();
        try {
            buffer.clear();
            truncated.set(false);
            currentStepIndex.set(null);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns all ERROR-level messages attributed to a specific 1-based step index.
     */
    public List<ConsoleMessageDto> getStepErrors(int stepIndex) {
        lock.lock();
        try {
            List<ConsoleMessageDto> errors = new ArrayList<>();
            for (ConsoleMessageDto msg : buffer) {
                if (msg.getStepIndex() != null && msg.getStepIndex() == stepIndex && "ERROR".equalsIgnoreCase(msg.getLevel())) {
                    errors.add(msg);
                }
            }
            return Collections.unmodifiableList(errors);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns the text of up to maxCount ERROR-level messages for a given step.
     */
    public List<String> getStepErrorTexts(int stepIndex, int maxCount) {
        lock.lock();
        try {
            List<String> errorTexts = new ArrayList<>();
            for (ConsoleMessageDto msg : buffer) {
                if (msg.getStepIndex() != null && msg.getStepIndex() == stepIndex && "ERROR".equalsIgnoreCase(msg.getLevel())) {
                    errorTexts.add(msg.getText());
                    if (errorTexts.size() >= maxCount) {
                        break;
                    }
                }
            }
            return Collections.unmodifiableList(errorTexts);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Serializes retained messages to deterministic, valid JSON (console-logs.json).
     */
    public String serializeToJson() throws IOException {
        lock.lock();
        try {
            return OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(new ArrayList<>(buffer));
        } finally {
            lock.unlock();
        }
    }

    /**
     * Writes retained console telemetry to console-logs.json at the target file path.
     *
     * @param targetPath destination file path
     * @throws IOException on I/O failure
     */
    public void writeToFile(Path targetPath) throws IOException {
        Objects.requireNonNull(targetPath, "Target file path must not be null");
        if (targetPath.getParent() != null) {
            Files.createDirectories(targetPath.getParent());
        }
        lock.lock();
        try {
            OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValue(targetPath.toFile(), new ArrayList<>(buffer));
        } finally {
            lock.unlock();
        }
    }

    public static String mapPlaywrightTypeToCanonicalLevel(String type) {
        if (type == null) {
            return "INFO";
        }
        String normalized = type.trim().toLowerCase();
        return switch (normalized) {
            case "error" -> "ERROR";
            case "warning", "warn" -> "WARN";
            case "debug", "trace", "verbose" -> "DEBUG";
            case "info", "log", "dir", "dirxml", "table", "clear", "startgroup",
                 "startgroupcollapsed", "endgroup", "assert", "profile", "profileend",
                 "count", "timeend" -> "INFO";
            default -> "INFO";
        };
    }

    private static String normalizeLevel(String level) {
        if (level == null || level.isBlank()) {
            return "INFO";
        }
        String upper = level.trim().toUpperCase();
        return switch (upper) {
            case "DEBUG" -> "DEBUG";
            case "INFO" -> "INFO";
            case "WARN", "WARNING" -> "WARN";
            case "ERROR" -> "ERROR";
            default -> "INFO";
        };
    }
}
