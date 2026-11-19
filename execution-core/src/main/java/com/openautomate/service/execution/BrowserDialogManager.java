package com.openautomate.service.execution;

import com.microsoft.playwright.Dialog;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Execution-scoped manager for browser native dialogs (alert, confirm, prompt, beforeunload).
 * Implements deterministic atomic and pre-armed expectation state machines, universal dismiss-on-mismatch,
 * default unexpected-dialog policy, and thread-safe Playwright event dispatch coordination.
 */
public class BrowserDialogManager {

    private static final Logger log = LoggerFactory.getLogger(BrowserDialogManager.class);

    private final Object lock = new Object();
    private volatile ArmedDialogExpectation currentExpectation;
    private final List<UnexpectedDialogRecord> unexpectedDialogs = new CopyOnWriteArrayList<>();

    public record UnexpectedDialogRecord(String pageId, String type, String message, Instant timestamp) {}

    public static class DialogHandlingResult {
        private final boolean success;
        private final String errorCategory;
        private final String errorMessage;
        private final String actualType;
        private final String actualMessage;

        private DialogHandlingResult(boolean success, String errorCategory, String errorMessage,
                                     String actualType, String actualMessage) {
            this.success = success;
            this.errorCategory = errorCategory;
            this.errorMessage = errorMessage;
            this.actualType = actualType;
            this.actualMessage = actualMessage;
        }

        public static DialogHandlingResult success(String actualType, String actualMessage) {
            return new DialogHandlingResult(true, null, null, actualType, actualMessage);
        }

        public static DialogHandlingResult failure(String errorCategory, String errorMessage,
                                                    String actualType, String actualMessage) {
            return new DialogHandlingResult(false, errorCategory, errorMessage, actualType, actualMessage);
        }

        public boolean isSuccess() {
            return success;
        }

        public String getErrorCategory() {
            return errorCategory;
        }

        public String getErrorMessage() {
            return errorMessage;
        }

        public String getActualType() {
            return actualType;
        }

        public String getActualMessage() {
            return actualMessage;
        }
    }

    public static class ArmedDialogExpectation {
        private final Integer targetStepIndex; // null for atomic mode, stepIndex for pre-armed
        private final String expectedPageId;
        private final String operation; // "accept" or "dismiss"
        private final String dialogType; // "alert", "confirm", "prompt", "beforeunload" (optional)
        private final String expectedMessage; // (optional)
        private final String messageMatchMode; // "CONTAINS", "EQUALS", "REGEX"
        private final String promptText; // (optional)
        private final boolean sensitive;
        private final int timeoutMs;
        private final CompletableFuture<DialogHandlingResult> future = new CompletableFuture<>();
        private final AtomicBoolean consumed = new AtomicBoolean(false);

        public ArmedDialogExpectation(Integer targetStepIndex, String expectedPageId, String operation,
                                      String dialogType, String expectedMessage, String messageMatchMode,
                                      String promptText, boolean sensitive, int timeoutMs) {
            this.targetStepIndex = targetStepIndex;
            this.expectedPageId = expectedPageId;
            this.operation = operation != null ? operation.trim().toLowerCase() : "accept";
            this.dialogType = dialogType != null ? dialogType.trim().toLowerCase() : null;
            this.expectedMessage = expectedMessage;
            this.messageMatchMode = messageMatchMode != null ? messageMatchMode.trim().toUpperCase() : "CONTAINS";
            this.promptText = promptText;
            this.sensitive = sensitive;
            this.timeoutMs = timeoutMs > 0 ? timeoutMs : 5000;
        }

        public Integer getTargetStepIndex() {
            return targetStepIndex;
        }

        public String getExpectedPageId() {
            return expectedPageId;
        }

        public String getOperation() {
            return operation;
        }

        public String getDialogType() {
            return dialogType;
        }

        public String getExpectedMessage() {
            return expectedMessage;
        }

        public String getMessageMatchMode() {
            return messageMatchMode;
        }

        public String getPromptText() {
            return promptText;
        }

        public boolean isSensitive() {
            return sensitive;
        }

        public int getTimeoutMs() {
            return timeoutMs;
        }

        public CompletableFuture<DialogHandlingResult> getFuture() {
            return future;
        }

        public boolean markConsumed() {
            return consumed.compareAndSet(false, true);
        }

        public boolean isConsumed() {
            return consumed.get();
        }

        public boolean appliesToPage(String pageId) {
            return expectedPageId == null || Objects.equals(expectedPageId, pageId);
        }
    }

    /**
     * Attaches the dialog listener to a Playwright page.
     */
    public void attachToPage(Page page, String pageId) {
        if (page == null || page.isClosed()) {
            return;
        }
        page.onDialog(dialog -> handleDialogEvent(dialog, pageId));
        log.debug("Attached BrowserDialogManager listener to page '{}'", pageId);
    }

    private void handleDialogEvent(Dialog dialog, String pageId) {
        String type = dialog.type();
        String message = dialog.message();
        log.info("Dialog event received on page '{}': type={}, message='{}'", pageId, type, message);

        ArmedDialogExpectation exp;
        synchronized (lock) {
            exp = this.currentExpectation;
        }

        if (exp != null && !exp.isConsumed() && exp.getExpectedPageId() != null && !Objects.equals(exp.getExpectedPageId(), pageId)) {
            log.warn("Dialog appeared on page '{}' but expectation was bound to page '{}'. Dismissing immediately and failing expectation.",
                    pageId, exp.getExpectedPageId());
            try {
                dialog.dismiss();
            } catch (Exception ignored) {}
            if (exp.markConsumed()) {
                exp.getFuture().complete(DialogHandlingResult.failure(
                        "EXPECTATION_PAGE_MISMATCH",
                        "Dialog appeared on page '" + pageId + "' but expectation was bound to page '" + exp.getExpectedPageId() + "'",
                        type, message));
            }
            return;
        }

        if (exp != null && exp.appliesToPage(pageId) && exp.markConsumed()) {
            try {
                // 1. Verify dialog type if specified
                if (exp.getDialogType() != null && !exp.getDialogType().isBlank()) {
                    if (!exp.getDialogType().equalsIgnoreCase(type)) {
                        log.warn("Dialog type mismatch on page '{}': expected '{}', got '{}'. Dismissing immediately.",
                                pageId, exp.getDialogType(), type);
                        dialog.dismiss();
                        exp.getFuture().complete(DialogHandlingResult.failure(
                                "DIALOG_TYPE_MISMATCH",
                                "Dialog type mismatch: expected '" + exp.getDialogType() + "', but encountered '" + type + "'",
                                type, message));
                        return;
                    }
                }

                // 2. Verify expected message if specified
                if (exp.getExpectedMessage() != null) {
                    boolean matches = matchMessage(message, exp.getExpectedMessage(), exp.getMessageMatchMode());
                    if (!matches) {
                        log.warn("Dialog message mismatch on page '{}': expected '{}' with mode {}, got '{}'. Dismissing immediately.",
                                pageId, exp.getExpectedMessage(), exp.getMessageMatchMode(), message);
                        dialog.dismiss();
                        exp.getFuture().complete(DialogHandlingResult.failure(
                                "DIALOG_MESSAGE_MISMATCH",
                                "Dialog message mismatch: expected '" + exp.getExpectedMessage() + "' with mode " +
                                        exp.getMessageMatchMode() + ", but encountered '" + message + "'",
                                type, message));
                        return;
                    }
                }

                // 3. Match succeeded: execute operation
                if ("accept".equalsIgnoreCase(exp.getOperation())) {
                    if (exp.getPromptText() != null) {
                        dialog.accept(exp.getPromptText());
                    } else {
                        dialog.accept();
                    }
                    log.info("Dialog accepted on page '{}' (promptText={})", pageId,
                            exp.isSensitive() ? "[MASKED]" : exp.getPromptText());
                } else {
                    dialog.dismiss();
                    log.info("Dialog dismissed on page '{}'", pageId);
                }

                exp.getFuture().complete(DialogHandlingResult.success(type, message));
            } catch (Exception ex) {
                log.error("Error executing dialog operation on page '{}': {}", pageId, ex.getMessage(), ex);
                try {
                    dialog.dismiss();
                } catch (Exception ignored) {
                }
                exp.getFuture().completeExceptionally(ex);
            }
            return;
        }

        // Default unexpected dialog policy
        handleUnexpectedDialog(dialog, pageId);
    }

    private void handleUnexpectedDialog(Dialog dialog, String pageId) {
        String type = dialog.type();
        String message = dialog.message();
        try {
            if ("alert".equalsIgnoreCase(type)) {
                dialog.accept();
                log.warn("Unexpected alert auto-accepted on page '{}': message='{}'", pageId, message);
            } else {
                dialog.dismiss();
                log.warn("Unexpected {} auto-dismissed on page '{}': message='{}'", type, pageId, message);
            }
        } catch (Exception ex) {
            log.error("Failed to dismiss/accept unexpected dialog on page '{}': {}", pageId, ex.getMessage());
        }
        unexpectedDialogs.add(new UnexpectedDialogRecord(pageId, type, message, Instant.now()));
    }

    private boolean matchMessage(String actualMessage, String expectedMessage, String mode) {
        if (actualMessage == null) {
            actualMessage = "";
        }
        if (expectedMessage == null) {
            return true;
        }
        String m = mode != null ? mode.toUpperCase().trim() : "CONTAINS";
        switch (m) {
            case "EQUALS":
                return actualMessage.equals(expectedMessage);
            case "REGEX":
                try {
                    return Pattern.compile(expectedMessage).matcher(actualMessage).find();
                } catch (PatternSyntaxException pse) {
                    throw new IllegalArgumentException("Invalid regex pattern in expectedMessage: " + pse.getMessage(), pse);
                }
            case "CONTAINS":
            default:
                return actualMessage.contains(expectedMessage);
        }
    }

    public ArmedDialogExpectation armAtomicExpectation(String pageId, String operation, String dialogType,
                                                        String expectedMessage, String messageMatchMode,
                                                        String promptText, boolean sensitive, int timeoutMs) {
        synchronized (lock) {
            disarmExpectation();
            ArmedDialogExpectation exp = new ArmedDialogExpectation(null, pageId, operation, dialogType,
                    expectedMessage, messageMatchMode, promptText, sensitive, timeoutMs);
            this.currentExpectation = exp;
            log.debug("Armed atomic dialog expectation on page '{}'", pageId);
            return exp;
        }
    }

    public ArmedDialogExpectation armPreArmedExpectation(int targetStepIndex, String pageId, String operation,
                                                          String dialogType, String expectedMessage,
                                                          String messageMatchMode, String promptText,
                                                          boolean sensitive, int timeoutMs) {
        synchronized (lock) {
            disarmExpectation();
            ArmedDialogExpectation exp = new ArmedDialogExpectation(targetStepIndex, pageId, operation,
                    dialogType, expectedMessage, messageMatchMode, promptText, sensitive, timeoutMs);
            this.currentExpectation = exp;
            log.info("Armed pre-armed dialog expectation for step {} on page '{}'", targetStepIndex, pageId);
            return exp;
        }
    }

    public boolean hasArmedExpectation() {
        return currentExpectation != null;
    }

    public ArmedDialogExpectation getArmedExpectation() {
        return currentExpectation;
    }

    public DialogHandlingResult awaitExpectation(ArmedDialogExpectation exp, int timeoutMs) {
        if (exp == null) {
            throw new IllegalArgumentException("ArmedDialogExpectation cannot be null");
        }
        try {
            int waitMs = timeoutMs > 0 ? timeoutMs : exp.getTimeoutMs();
            DialogHandlingResult res = exp.getFuture().get(waitMs, TimeUnit.MILLISECONDS);
            if (res != null && !res.isSuccess()) {
                throw new DialogExecutionException(res.getErrorCategory(), res.getErrorMessage());
            }
            return res;
        } catch (TimeoutException te) {
            throw new DialogExecutionException("EXPECTED_DIALOG_NOT_FOUND",
                    "Expected dialog was not encountered within " + timeoutMs + "ms");
        } catch (ExecutionException ee) {
            Throwable cause = ee.getCause();
            if (cause instanceof DialogExecutionException dee) {
                throw dee;
            }
            throw new DialogExecutionException("EXECUTION_ERROR",
                    "Error during dialog handling: " + (cause != null ? cause.getMessage() : ee.getMessage()), cause);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new DialogExecutionException("EXECUTION_CANCELLED", "Interrupted waiting for dialog");
        }
    }

    public void disarmExpectation() {
        synchronized (lock) {
            if (currentExpectation != null) {
                if (!currentExpectation.getFuture().isDone()) {
                    currentExpectation.getFuture().cancel(true);
                }
                currentExpectation = null;
                log.debug("Disarmed dialog expectation");
            }
        }
    }

    public void onPageClosed(String closedPageId) {
        if (closedPageId == null) {
            return;
        }
        ArmedDialogExpectation exp;
        synchronized (lock) {
            exp = this.currentExpectation;
        }
        if (exp != null && !exp.isConsumed() && Objects.equals(exp.getExpectedPageId(), closedPageId)) {
            if (exp.markConsumed()) {
                log.warn("Page '{}' closed while dialog expectation was armed. Failing expectation.", closedPageId);
                exp.getFuture().complete(DialogHandlingResult.failure(
                        "PAGE_CLOSED",
                        "Target page '" + closedPageId + "' closed while waiting for dialog",
                        null, null));
            }
        }
    }

    public List<UnexpectedDialogRecord> getUnexpectedDialogs() {
        return Collections.unmodifiableList(unexpectedDialogs);
    }

    public void clearUnexpectedDialogs() {
        unexpectedDialogs.clear();
    }
}
