package com.openautomate.service.execution;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.BrowserFrameManager.FrameScopeEntry;
import com.openautomate.service.execution.LocatorResolutionException.Category;
import com.openautomate.service.execution.wait.ScopedLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Resolves declarative TestObjects into concrete Playwright Locators with
 * support for:
 * - Root document targeting (ROOT_DOCUMENT)
 * - Declarative immutable FrameLocator chains (EXPLICIT_FRAME_ANCESTRY)
 * - Procedural active frame context (ACTIVE_FRAME_SCOPE)
 * - Dynamic frame index derivation with deterministic DOM identity verification
 * (resolveByFrameIndex)
 * - Unified bounded content frame readiness polling (pollForContentFrame)
 */
@Component
public class PlaywrightLocatorResolver {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightLocatorResolver.class);

    private static final Pattern ROLE_PATTERN = Pattern.compile("^([a-zA-Z0-9_-]+)(?:\\[name=['\"](.*)['\"]\\])?$");
    public static final int MAX_FRAME_ANCESTRY_DEPTH = 10;

    private final SelfHealingLocatorEngine selfHealingEngine = new SelfHealingLocatorEngine();
    private volatile boolean selfHealingEnabled = true;

    public boolean isSelfHealingEnabled() {
        return selfHealingEnabled;
    }

    public void setSelfHealingEnabled(boolean selfHealingEnabled) {
        this.selfHealingEnabled = selfHealingEnabled;
    }

    /**
     * Standard resolve method delegating to the context-aware resolution pipeline.
     */
    public ResolvedLocator resolve(Page page, TestObject testObject, boolean requireUnique, int overallTimeoutMs) {
        return resolve(page, null, testObject, requireUnique, overallTimeoutMs, 0L);
    }

    /**
     * Context-aware locator resolution respecting TargetScope (ROOT_DOCUMENT,
     * EXPLICIT_FRAME_ANCESTRY, ACTIVE_FRAME_SCOPE).
     */
    public ResolvedLocator resolve(Page page, BrowserSessionContext sessionContext, TestObject testObject,
            boolean requireUnique, int overallTimeoutMs, long stepResultId) {
        if (testObject == null) {
            throw new IllegalArgumentException("TestObject cannot be null.");
        }
        if (page == null || page.isClosed()) {
            throw new LocatorResolutionException(
                    "Target page is null or closed",
                    Category.PAGE_CLOSED,
                    stepResultId, 0, "root", "[PAGE_CLOSED]");
        }

        TargetScope scope = testObject.getTargetScope() != null ? testObject.getTargetScope()
                : TargetScope.ROOT_DOCUMENT;

        if (scope == TargetScope.EXPLICIT_FRAME_ANCESTRY) {
            return resolveWithExplicitAncestry(page, testObject, requireUnique, overallTimeoutMs, stepResultId);
        } else if (scope == TargetScope.ACTIVE_FRAME_SCOPE) {
            return resolveWithActiveFrameScope(page, sessionContext, testObject, requireUnique, overallTimeoutMs,
                    stepResultId);
        } else {
            return resolveInDocumentRoot(page, testObject, requireUnique, overallTimeoutMs, stepResultId);
        }
    }

    /**
     * Builds a ScopedLocator carrying the frame scope and candidate Playwright
     * locators
     * without forcing DOM presence checks at construction time. Used by Phase 6
     * wait actions.
     */
    public ScopedLocator buildScopedLocator(Page page, BrowserSessionContext sessionContext, TestObject testObject,
            long stepResultId) {
        if (testObject == null) {
            throw new IllegalArgumentException("TestObject cannot be null.");
        }
        if (page == null || page.isClosed()) {
            throw new LocatorResolutionException(
                    "Target page is null or closed",
                    Category.PAGE_CLOSED,
                    stepResultId, 0, "root", "[PAGE_CLOSED]");
        }

        TargetScope scope = testObject.getTargetScope() != null ? testObject.getTargetScope()
                : TargetScope.ROOT_DOCUMENT;
        List<TestObjectLocator> enabledLocators = getSortedEnabledLocators(testObject);

        if (scope == TargetScope.EXPLICIT_FRAME_ANCESTRY) {
            List<FrameAncestryEntry> ancestry = testObject.getFrameAncestry();
            if (ancestry == null || ancestry.isEmpty()) {
                throw new LocatorResolutionException(
                        "TestObject '" + testObject.getName()
                                + "' has TargetScope EXPLICIT_FRAME_ANCESTRY but empty frameAncestry",
                        Category.INVALID_FRAME_ANCESTRY,
                        stepResultId, 0, "root", "[EMPTY_FRAME_ANCESTRY]");
            }
            FrameLocator currentFrameLocator = null;
            StringBuilder framePathBuilder = new StringBuilder("root");
            for (FrameAncestryEntry entry : ancestry) {
                String frameName = entry.getFrameName() != null ? entry.getFrameName() : "frame-" + entry.getLevel();
                framePathBuilder.append(" > ").append(frameName);
                List<TestObjectLocator> candidates = entry.getLocators() != null
                        ? entry.getLocators().stream()
                                .filter(TestObjectLocator::isEnabled)
                                .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                                .toList()
                        : Collections.emptyList();
                if (candidates.isEmpty()) {
                    throw new LocatorResolutionException(
                            "Frame ancestry level " + entry.getLevel() + " has no enabled locators configured",
                            Category.INVALID_FRAME_ANCESTRY,
                            stepResultId, entry.getLevel(), framePathBuilder.toString(), "[MISSING_FRAME_LOCATOR]");
                }
                TestObjectLocator primaryCand = candidates.get(0);
                String selector = toSelectorString(primaryCand);
                if (currentFrameLocator == null) {
                    currentFrameLocator = page.frameLocator(selector);
                } else {
                    currentFrameLocator = currentFrameLocator.frameLocator(selector);
                }
            }
            final FrameLocator finalFl = currentFrameLocator;
            return new ScopedLocator(testObject, enabledLocators, finalFl, ancestry.size(), framePathBuilder.toString(),
                    loc -> createFrameLocator(finalFl, loc));
        } else if (scope == TargetScope.ACTIVE_FRAME_SCOPE && sessionContext != null
                && sessionContext.getFrameManager() != null) {
            String pageId = sessionContext.getActivePageId();
            long generation = sessionContext.getTabManager() != null
                    ? sessionContext.getTabManager().getPageGeneration(pageId)
                    : 1L;
            List<FrameScopeEntry> stackSnapshot = sessionContext.getFrameManager().getFrameStackSnapshot(pageId,
                    generation);
            if (stackSnapshot != null && !stackSnapshot.isEmpty()) {
                FrameLocator currentFrameLocator = null;
                StringBuilder framePathBuilder = new StringBuilder("root");
                for (FrameScopeEntry entry : stackSnapshot) {
                    framePathBuilder.append(" > ").append(entry.getFrameName());
                    String selector = entry.getSelector();
                    if (selector == null || selector.isBlank()) {
                        TestObjectLocator loc = getPrimaryLocator(entry.getLocators());
                        selector = loc != null ? toSelectorString(loc) : "iframe";
                    }
                    if (currentFrameLocator == null) {
                        currentFrameLocator = page.frameLocator(selector);
                    } else {
                        currentFrameLocator = currentFrameLocator.frameLocator(selector);
                    }
                }
                final FrameLocator finalFl = currentFrameLocator;
                return new ScopedLocator(testObject, enabledLocators, finalFl, stackSnapshot.size(),
                        framePathBuilder.toString(),
                        loc -> createFrameLocator(finalFl, loc));
            }
        }

        return new ScopedLocator(testObject, enabledLocators, null, 0, "root", loc -> createLocator(page, loc));
    }

    /**
     * Resolves an element within the root document of the given page.
     */
    private ResolvedLocator resolveInDocumentRoot(Page page, TestObject testObject, boolean requireUnique,
            int overallTimeoutMs, long stepResultId) {
        List<TestObjectLocator> enabledLocators = getSortedEnabledLocators(testObject);
        if (enabledLocators.isEmpty()) {
            throw new LocatorResolutionException(
                    testObject.getId(),
                    testObject.getName(),
                    "Object '" + testObject.getName() + "' has no enabled locators configured.",
                    List.of(), List.of(), Category.LOCATOR_RESOLUTION_FAILED, stepResultId, 0, "root",
                    "[NO_ENABLED_LOCATORS]");
        }

        int perLocatorTimeoutMs = Math.max(1000, Math.min(4000, overallTimeoutMs / enabledLocators.size()));
        List<String> diagnostics = new ArrayList<>();
        List<com.openautomate.model.execution.LocatorAttempt> locatorAttempts = new ArrayList<>();

        for (TestObjectLocator loc : enabledLocators) {
            String strategyLabel = String.format("[Priority %d] %s: \"%s\"", loc.getPriority(), loc.getStrategy(),
                    loc.getValue());
            try {
                Locator playwrightLocator = createLocator(page, loc);
                if (playwrightLocator == null) {
                    diagnostics.add(strategyLabel + " -> Strategy returned null locator");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "ERROR", "Strategy returned null locator", 0, "root"));
                    continue;
                }

                playwrightLocator.first().waitFor(new Locator.WaitForOptions()
                        .setTimeout(perLocatorTimeoutMs)
                        .setState(WaitForSelectorState.ATTACHED));

                int count = playwrightLocator.count();
                if (count == 0) {
                    diagnostics.add(strategyLabel + " -> 0 elements found on page");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "NOT_FOUND", "0 elements found on page", 0, "root"));
                    continue;
                }

                if (requireUnique && count > 1) {
                    diagnostics
                            .add(strategyLabel + " -> Ambiguous (" + count + " elements matched, uniqueness required)");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "AMBIGUOUS", count + " elements matched on page (uniqueness required)", 0,
                            "root"));
                    continue;
                }

                log.debug("Successfully resolved object '{}' ({}) via {}", testObject.getName(), testObject.getId(),
                        strategyLabel);
                return new ResolvedLocator(playwrightLocator, loc, testObject, 0, "root");

            } catch (TimeoutError te) {
                String timeoutMsg = "Timed out after " + perLocatorTimeoutMs + "ms (element not found in DOM)";
                diagnostics.add(strategyLabel + " -> " + timeoutMsg);
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "TIMEOUT", timeoutMsg, 0, "root"));
            } catch (Exception ex) {
                diagnostics.add(strategyLabel + " -> Error: " + ex.getMessage());
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "ERROR", ex.getMessage(), 0, "root"));
            }
        }

        if (selfHealingEnabled) {
            Optional<SelfHealingLocatorEngine.HealingResult> healed = selfHealingEngine.attemptHealInRoot(page,
                    testObject, requireUnique);
            if (healed.isPresent()) {
                SelfHealingLocatorEngine.HealingResult hr = healed.get();
                return new ResolvedLocator(
                        hr.playwrightLocator(),
                        hr.healedLocator(),
                        testObject,
                        0,
                        "root",
                        true,
                        hr.confidence(),
                        hr.originalBrokenLocator(),
                        hr.reason());
            }
        }

        String diagnosticSummary = String.join("; ", diagnostics);
        throw new LocatorResolutionException(
                testObject.getId(), testObject.getName(),
                "Failed to resolve object '" + testObject.getName() + "' in root document: " + diagnosticSummary,
                diagnostics, locatorAttempts, Category.LOCATOR_TIMEOUT, stepResultId, 0, "root",
                "[ROOT_LOCATOR_TIMEOUT]");
    }

    /**
     * Resolves an element through an explicit, immutable chain of FrameLocators
     * from page root.
     */
    private ResolvedLocator resolveWithExplicitAncestry(Page page, TestObject testObject, boolean requireUnique,
            int overallTimeoutMs, long stepResultId) {
        List<FrameAncestryEntry> ancestry = testObject.getFrameAncestry();
        if (ancestry == null || ancestry.isEmpty()) {
            throw new LocatorResolutionException(
                    "TestObject '" + testObject.getName()
                            + "' has TargetScope EXPLICIT_FRAME_ANCESTRY but empty frameAncestry",
                    Category.INVALID_FRAME_ANCESTRY,
                    stepResultId, 0, "root", "[EMPTY_FRAME_ANCESTRY]");
        }

        if (ancestry.size() > MAX_FRAME_ANCESTRY_DEPTH) {
            throw new LocatorResolutionException(
                    "Frame ancestry depth " + ancestry.size() + " exceeds maximum allowed depth ("
                            + MAX_FRAME_ANCESTRY_DEPTH + ")",
                    Category.INVALID_FRAME_ANCESTRY,
                    stepResultId, ancestry.size(), "depth=" + ancestry.size(), "[ANCESTRY_DEPTH_EXCEEDED]");
        }

        // Validate sequential levels: 1, 2, ... N
        for (int i = 0; i < ancestry.size(); i++) {
            if (ancestry.get(i).getLevel() != (i + 1)) {
                throw new LocatorResolutionException(
                        "Frame ancestry levels must be strictly sequential starting at 1. Found level "
                                + ancestry.get(i).getLevel() + " at index " + i,
                        Category.INVALID_FRAME_ANCESTRY,
                        stepResultId, ancestry.get(i).getLevel(), "level=" + ancestry.get(i).getLevel(),
                        "[NON_SEQUENTIAL_ANCESTRY_LEVEL]");
            }
        }

        // Build chained FrameLocator
        FrameLocator currentFrameLocator = null;
        StringBuilder framePathBuilder = new StringBuilder("root");

        for (FrameAncestryEntry entry : ancestry) {
            String frameName = entry.getFrameName() != null ? entry.getFrameName() : "frame-" + entry.getLevel();
            framePathBuilder.append(" > ").append(frameName);

            List<TestObjectLocator> candidates = entry.getLocators() != null
                    ? entry.getLocators().stream()
                            .filter(TestObjectLocator::isEnabled)
                            .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                            .toList()
                    : Collections.emptyList();

            if (candidates.isEmpty()) {
                throw new LocatorResolutionException(
                        "Frame ancestry level " + entry.getLevel() + " has no enabled locators configured",
                        Category.INVALID_FRAME_ANCESTRY,
                        stepResultId, entry.getLevel(), framePathBuilder.toString(), "[MISSING_FRAME_LOCATOR]");
            }

            String chosenSelector = null;
            boolean hasAmbiguity = false;

            for (TestObjectLocator cand : candidates) {
                String candSelector = toSelectorString(cand);
                try {
                    int count;
                    if (currentFrameLocator == null) {
                        count = page.locator(candSelector).count();
                    } else {
                        count = currentFrameLocator.locator(candSelector).count();
                    }

                    if (count == 1) {
                        chosenSelector = candSelector;
                        break;
                    } else if (count > 1) {
                        hasAmbiguity = true;
                        log.debug("Ancestry level {} candidate '{}' matched {} elements (ambiguous, trying next)",
                                entry.getLevel(), candSelector, count);
                    }
                } catch (Exception ex) {
                    log.debug("Ancestry level {} candidate '{}' resolution failed: {}",
                            entry.getLevel(), candSelector, ex.getMessage());
                }
            }

            if (chosenSelector == null) {
                if (hasAmbiguity) {
                    throw new LocatorResolutionException(
                            "Frame ancestry level " + entry.getLevel()
                                    + " is ambiguous (candidate locators matched multiple elements, uniqueness required)",
                            Category.FRAME_LOCATOR_NOT_REPRODUCIBLE,
                            stepResultId, entry.getLevel(), framePathBuilder.toString(), "[FRAME_ANCESTRY_AMBIGUOUS]");
                } else {
                    throw new LocatorResolutionException(
                            "Frame ancestry level " + entry.getLevel() + " could not be resolved in DOM",
                            Category.FRAME_DETACHED,
                            stepResultId, entry.getLevel(), framePathBuilder.toString(), "[FRAME_ELEMENT_NOT_FOUND]");
                }
            }

            if (currentFrameLocator == null) {
                currentFrameLocator = page.frameLocator(chosenSelector);
            } else {
                currentFrameLocator = currentFrameLocator.frameLocator(chosenSelector);
            }
        }

        String framePath = framePathBuilder.toString();
        int frameLevel = ancestry.size();

        // Resolve target element within the final FrameLocator
        return resolveWithinFrameLocator(currentFrameLocator, testObject, requireUnique, overallTimeoutMs, stepResultId,
                frameLevel, framePath);
    }

    /**
     * Resolves an element within the currently active frame scope of the session.
     */
    private ResolvedLocator resolveWithActiveFrameScope(Page page, BrowserSessionContext sessionContext,
            TestObject testObject,
            boolean requireUnique, int overallTimeoutMs, long stepResultId) {
        if (sessionContext == null || sessionContext.getFrameManager() == null) {
            // If no session context available, default to root document
            return resolveInDocumentRoot(page, testObject, requireUnique, overallTimeoutMs, stepResultId);
        }

        String pageId = sessionContext.getActivePageId();
        long generation = sessionContext.getTabManager() != null
                ? sessionContext.getTabManager().getPageGeneration(pageId)
                : 1L;
        List<FrameScopeEntry> stackSnapshot = sessionContext.getFrameManager().getFrameStackSnapshot(pageId,
                generation);

        if (stackSnapshot == null || stackSnapshot.isEmpty()) {
            return resolveInDocumentRoot(page, testObject, requireUnique, overallTimeoutMs, stepResultId);
        }

        // Build FrameLocator chain from active stack
        FrameLocator currentFrameLocator = null;
        StringBuilder framePathBuilder = new StringBuilder("root");

        for (FrameScopeEntry entry : stackSnapshot) {
            framePathBuilder.append(" > ").append(entry.getFrameName());
            String selector = entry.getSelector();
            if (selector == null || selector.isBlank()) {
                TestObjectLocator loc = getPrimaryLocator(entry.getLocators());
                selector = loc != null ? toSelectorString(loc) : "iframe";
            }

            if (currentFrameLocator == null) {
                currentFrameLocator = page.frameLocator(selector);
            } else {
                currentFrameLocator = currentFrameLocator.frameLocator(selector);
            }
        }

        String framePath = framePathBuilder.toString();
        int frameLevel = stackSnapshot.size();

        return resolveWithinFrameLocator(currentFrameLocator, testObject, requireUnique, overallTimeoutMs, stepResultId,
                frameLevel, framePath);
    }

    /**
     * Resolves the target element's locators in priority order within a resolved
     * FrameLocator.
     */
    private ResolvedLocator resolveWithinFrameLocator(FrameLocator frameLocator, TestObject testObject,
            boolean requireUnique,
            int overallTimeoutMs, long stepResultId, int frameLevel, String framePath) {
        List<TestObjectLocator> enabledLocators = getSortedEnabledLocators(testObject);
        if (enabledLocators.isEmpty()) {
            throw new LocatorResolutionException(
                    testObject.getId(),
                    testObject.getName(),
                    "Object '" + testObject.getName() + "' has no enabled locators configured.",
                    List.of(), List.of(), Category.LOCATOR_RESOLUTION_FAILED, stepResultId, frameLevel, framePath,
                    "[NO_ENABLED_LOCATORS]");
        }

        int perLocatorTimeoutMs = Math.max(1000, Math.min(4000, overallTimeoutMs / enabledLocators.size()));
        List<String> diagnostics = new ArrayList<>();
        List<com.openautomate.model.execution.LocatorAttempt> locatorAttempts = new ArrayList<>();

        for (TestObjectLocator loc : enabledLocators) {
            String strategyLabel = String.format("[Priority %d] %s: \"%s\"", loc.getPriority(), loc.getStrategy(),
                    loc.getValue());
            try {
                Locator playwrightLocator = createFrameLocator(frameLocator, loc);
                if (playwrightLocator == null) {
                    diagnostics.add(strategyLabel + " -> Strategy returned null locator");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "ERROR", "Strategy returned null locator", frameLevel, framePath));
                    continue;
                }

                playwrightLocator.first().waitFor(new Locator.WaitForOptions()
                        .setTimeout(perLocatorTimeoutMs)
                        .setState(WaitForSelectorState.ATTACHED));

                int count = playwrightLocator.count();
                if (count == 0) {
                    diagnostics.add(strategyLabel + " -> 0 elements found in frame");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "NOT_FOUND", "0 elements found in frame", frameLevel, framePath));
                    continue;
                }

                if (requireUnique && count > 1) {
                    diagnostics.add(strategyLabel + " -> Ambiguous (" + count
                            + " elements matched in frame, uniqueness required)");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "AMBIGUOUS", count + " elements matched in frame (uniqueness required)",
                            frameLevel, framePath));
                    continue;
                }

                log.debug("Successfully resolved object '{}' ({}) in frame [{}] via {}", testObject.getName(),
                        testObject.getId(), framePath, strategyLabel);
                return new ResolvedLocator(playwrightLocator, loc, testObject, frameLevel, framePath);

            } catch (TimeoutError te) {
                String timeoutMsg = "Timed out after " + perLocatorTimeoutMs + "ms (element not found in frame DOM)";
                diagnostics.add(strategyLabel + " -> " + timeoutMsg);
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "TIMEOUT", timeoutMsg, frameLevel, framePath));
            } catch (Exception ex) {
                diagnostics.add(strategyLabel + " -> Error: " + ex.getMessage());
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "ERROR", ex.getMessage(), frameLevel, framePath));
            }
        }

        if (selfHealingEnabled) {
            Optional<SelfHealingLocatorEngine.HealingResult> healed = selfHealingEngine.attemptHealInFrame(frameLocator,
                    testObject, requireUnique);
            if (healed.isPresent()) {
                SelfHealingLocatorEngine.HealingResult hr = healed.get();
                return new ResolvedLocator(
                        hr.playwrightLocator(),
                        hr.healedLocator(),
                        testObject,
                        frameLevel,
                        framePath,
                        true,
                        hr.confidence(),
                        hr.originalBrokenLocator(),
                        hr.reason());
            }
        }

        String diagnosticSummary = String.join("; ", diagnostics);
        throw new LocatorResolutionException(
                testObject.getId(), testObject.getName(),
                "Failed to resolve object '" + testObject.getName() + "' in frame [" + framePath + "]: "
                        + diagnosticSummary,
                diagnostics, locatorAttempts, Category.LOCATOR_TIMEOUT, stepResultId, frameLevel, framePath,
                "[FRAME_LOCATOR_TIMEOUT]");
    }

    /**
     * Bounded polling wait to establish content frame readiness on an attached
     * owner element handle.
     * Strictly distinguishes initialization delay (FRAME_NAVIGATION_TIMEOUT) from
     * physical DOM removal (FRAME_DETACHED).
     */
    public Frame pollForContentFrame(ElementHandle ownerHandle, long deadlineNano) {
        if (ownerHandle == null) {
            throw new LocatorResolutionException(
                    "Owner element handle is null",
                    Category.FRAME_NOT_FOUND, 0L, 0, "[null]", "[OWNER_HANDLE_NULL]");
        }

        while (true) {
            Boolean isConnected = (Boolean) ownerHandle.evaluate("el => el.isConnected");
            if (!Boolean.TRUE.equals(isConnected)) {
                throw new LocatorResolutionException(
                        "Frame owner element physically detached from parent DOM during resolution",
                        Category.FRAME_DETACHED, 0L, 0, "[detached]", "[FRAME_OWNER_DETACHED]");
            }

            Frame frame = ownerHandle.contentFrame();
            if (frame != null && !frame.isDetached()) {
                return frame;
            }

            long remainingNano = deadlineNano - System.nanoTime();
            if (remainingNano <= 0) {
                throw new LocatorResolutionException(
                        "Step deadline exhausted while awaiting content frame initialization on attached owner element",
                        Category.FRAME_NAVIGATION_TIMEOUT, 0L, 0, "[timeout]", "[CONTENT_FRAME_INIT_TIMEOUT]");
            }

            try {
                long sleepMs = Math.min(25, remainingNano / 1_000_000L);
                if (sleepMs > 0) {
                    Thread.sleep(sleepMs);
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while polling for content frame initialization", ie);
            }
        }
    }

    /**
     * Resolves an iframe or frame by 0-based document position (frameIndex),
     * dynamically extracting unique durable candidate locators with deterministic
     * DOM identity verification.
     */
    public TestObject resolveByFrameIndex(Page page, BrowserSessionContext sessionContext, int frameIndex,
            int timeoutMs, long stepResultId) {
        if (page == null || page.isClosed()) {
            throw new LocatorResolutionException("Page is closed", Category.PAGE_CLOSED, stepResultId, 0, "root",
                    "[PAGE_CLOSED]");
        }

        List<ElementHandle> frameElements = page.querySelectorAll("iframe, frame");
        try {
            if (frameIndex < 0 || frameIndex >= frameElements.size()) {
                throw new LocatorResolutionException(
                        "Frame index " + frameIndex + " out of bounds. Open document contains " + frameElements.size()
                                + " frame elements.",
                        Category.FRAME_NOT_FOUND, stepResultId, 1, "[frameIndex=" + frameIndex + "]",
                        "[FRAME_INDEX_OUT_OF_BOUNDS]");
            }

            ElementHandle selectedHandle = frameElements.get(frameIndex);

            // 1. Connectivity revalidation before extraction
            Boolean isConnected = (Boolean) selectedHandle.evaluate("el => el.isConnected");
            if (!Boolean.TRUE.equals(isConnected)) {
                throw new LocatorResolutionException(
                        "Selected frame element at index " + frameIndex
                                + " detached from DOM before attribute extraction",
                        Category.FRAME_DETACHED, stepResultId, 1, "[frameIndex=" + frameIndex + "]",
                        "[DETACHED_PRE_EXTRACTION]");
            }

            // 2. Dynamic tag detection: must be iframe or frame
            String rawTag = (String) selectedHandle.evaluate("el => el.tagName.toLowerCase()");
            String tagName = rawTag != null ? rawTag.trim() : "";
            if (!"iframe".equals(tagName) && !"frame".equals(tagName)) {
                throw new LocatorResolutionException(
                        "Element at index " + frameIndex + " is neither <iframe> nor <frame>: <" + tagName + ">",
                        Category.FRAME_LOCATOR_NOT_REPRODUCIBLE, stepResultId, 1, "[frameIndex=" + frameIndex + "]",
                        "[INVALID_FRAME_TAG:" + tagName + "]");
            }

            // 3. Extract attributes
            String id = (String) selectedHandle.evaluate("el => el.id");
            String name = (String) selectedHandle.evaluate("el => el.name");
            String title = (String) selectedHandle.evaluate("el => el.title");
            String src = (String) selectedHandle.evaluate("el => el.getAttribute('src')");

            List<TestObjectLocator> derivedLocators = new ArrayList<>();
            int priority = 1;

            // Candidate 1: ID
            if (id != null && !id.isBlank()) {
                String cssSelector = "#" + SelectorEscapeUtils.escapeCssIdentifier(id.trim());
                if (isUniqueMatch(page, cssSelector, selectedHandle)) {
                    derivedLocators.add(
                            new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, priority++, true, false));
                }
            }

            // Candidate 2: Name
            if (name != null && !name.isBlank()) {
                String cssSelector = tagName + "[name=\"" + SelectorEscapeUtils.escapeCssString(name.trim()) + "\"]";
                if (isUniqueMatch(page, cssSelector, selectedHandle)) {
                    derivedLocators.add(
                            new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, priority++, true, false));
                }

                if (SelectorEscapeUtils.isSafeXPathString(name.trim())) {
                    String xpathSelector = "//" + tagName + "[@name="
                            + SelectorEscapeUtils.escapeXPathLiteral(name.trim()) + "]";
                    if (isUniqueMatch(page, xpathSelector, selectedHandle)) {
                        derivedLocators.add(new TestObjectLocator(null, LocatorStrategy.XPATH, xpathSelector,
                                priority++, true, false));
                    }
                }
            }

            // Candidate 3: Title
            if (title != null && !title.isBlank()) {
                String cssSelector = tagName + "[title=\"" + SelectorEscapeUtils.escapeCssString(title.trim()) + "\"]";
                if (isUniqueMatch(page, cssSelector, selectedHandle)) {
                    derivedLocators.add(
                            new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, priority++, true, false));
                }
            }

            // Candidate 4: Static relative or path src
            if (src != null && !src.isBlank() && !src.startsWith("blob:") && !src.startsWith("data:")
                    && !src.startsWith("javascript:")) {
                String cssSelector = tagName + "[src=\"" + SelectorEscapeUtils.escapeCssString(src.trim()) + "\"]";
                if (isUniqueMatch(page, cssSelector, selectedHandle)) {
                    derivedLocators.add(
                            new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, priority++, true, false));
                }
            }

            // 4. Attach transient live DOM identity token to detect subsequent element
            // replacement in-flight
            String frameToken = "oa-frame-" + UUID.randomUUID().toString();
            try {
                selectedHandle.evaluate("(el, token) => { el.__oa_frame_token = token; }", frameToken);
            } catch (Exception ignored) {
            }

            // Revalidate connectivity post-derivation to ensure node wasn't replaced or
            // detached during extraction
            Boolean stillConnected = (Boolean) selectedHandle.evaluate("el => el.isConnected");
            if (!Boolean.TRUE.equals(stillConnected)) {
                throw new LocatorResolutionException(
                        "Frame element at index " + frameIndex + " was replaced or detached during locator derivation",
                        Category.FRAME_DETACHED, stepResultId, 1, "[frameIndex=" + frameIndex + "]",
                        "[DETACHED_POST_EXTRACTION]");
            }

            // 5. Fail deterministically if no candidate is unique and reproducible
            if (derivedLocators.isEmpty()) {
                throw new LocatorResolutionException(
                        "Frame at index " + frameIndex + " has no unique, durable attributes for reproducible location",
                        Category.FRAME_LOCATOR_NOT_REPRODUCIBLE, stepResultId, 1, "[frameIndex=" + frameIndex + "]",
                        "[NO_UNIQUE_ATTRIBUTES]");
            }

            // Construct canonical Schema 2.0 container TestObject
            // description is human-readable and persisted; transientDomToken is in-flight
            // execution identity only.
            TestObject containerObj = new TestObject();
            containerObj.setSchemaVersion("2.0");
            containerObj.setId("derived-frame-" + frameIndex + "-" + UUID.randomUUID().toString().substring(0, 8));
            containerObj.setName(name != null && !name.isBlank() ? name.trim()
                    : (id != null && !id.isBlank() ? id.trim() : "frame_" + frameIndex));
            containerObj.setDescription("Derived container for frame " + frameIndex);
            containerObj.setTransientDomToken(frameToken);
            containerObj.setTargetScope(TargetScope.ROOT_DOCUMENT);
            containerObj.setIframeContainer(true);
            containerObj.setLocators(derivedLocators);
            return containerObj;

        } finally {
            // Guarantee ElementHandle disposal across all paths
            for (ElementHandle handle : frameElements) {
                if (handle != null) {
                    try {
                        handle.dispose();
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    /**
     * Checks if a selector matches exactly one element in the page and verifies
     * that
     * the matched browser DOM node is strictly identical (node === other) to
     * targetHandle.
     */
    private boolean isUniqueMatch(Page page, String selector, ElementHandle targetHandle) {
        Locator loc = page.locator(selector);
        try {
            if (loc.count() != 1) {
                return false;
            }
            ElementHandle candidate = loc.elementHandle();
            if (candidate == null) {
                return false;
            }
            try {
                Boolean isSame = (Boolean) targetHandle.evaluate("(node, other) => node === other", candidate);
                return Boolean.TRUE.equals(isSame);
            } finally {
                try {
                    candidate.dispose();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Verifies that the element matched by selector is connected, is an
     * iframe/frame,
     * matches strictly 1 element in DOM (count == 1), and matches the expected
     * durable DOM identity token
     * (to detect element replacement).
     */
    public static void verifyFrameElementIdentity(Page page, String selector, String expectedToken) {
        if (page == null || selector == null)
            return;
        Locator loc = page.locator(selector);
        int count = loc.count();
        if (count == 0) {
            throw new LocatorResolutionException(
                    "Target frame element '" + selector + "' not found in DOM",
                    Category.FRAME_DETACHED, 0L, 1, selector, "[FRAME_ELEMENT_NOT_FOUND]");
        }
        if (count > 1) {
            throw new LocatorResolutionException(
                    "Target frame element '" + selector + "' is ambiguous (" + count
                            + " elements matched in DOM, uniqueness required)",
                    Category.FRAME_LOCATOR_NOT_REPRODUCIBLE, 0L, 1, selector, "[FRAME_ELEMENT_AMBIGUOUS]");
        }
        ElementHandle handle = loc.elementHandle();
        if (handle == null) {
            throw new LocatorResolutionException(
                    "Target frame element '" + selector + "' not found in DOM",
                    Category.FRAME_DETACHED, 0L, 1, selector, "[FRAME_ELEMENT_NOT_FOUND]");
        }
        try {
            Boolean connected = (Boolean) handle.evaluate("el => el.isConnected");
            if (!Boolean.TRUE.equals(connected)) {
                throw new LocatorResolutionException(
                        "Target frame element '" + selector + "' is disconnected from DOM",
                        Category.FRAME_DETACHED, 0L, 1, selector, "[FRAME_ELEMENT_DISCONNECTED]");
            }
            String rawTag = (String) handle.evaluate("el => el.tagName.toLowerCase()");
            if (!"iframe".equals(rawTag) && !"frame".equals(rawTag)) {
                throw new LocatorResolutionException(
                        "Target element '" + selector + "' is not a frame: <" + rawTag + ">",
                        Category.FRAME_LOCATOR_NOT_REPRODUCIBLE, 0L, 1, selector, "[INVALID_FRAME_TAG:" + rawTag + "]");
            }
            if (expectedToken != null && !expectedToken.isBlank()) {
                Boolean matchesToken = (Boolean) handle.evaluate("(el, token) => el.__oa_frame_token === token",
                        expectedToken);
                if (!Boolean.TRUE.equals(matchesToken)) {
                    throw new LocatorResolutionException(
                            "Frame element '" + selector + "' was replaced in DOM after locator derivation",
                            Category.FRAME_DETACHED, 0L, 1, selector, "[FRAME_ELEMENT_REPLACED]");
                }
            }
        } finally {
            try {
                handle.dispose();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Evaluates the candidate locators of a container TestObject in priority order
     * for a unique,
     * connected iframe/frame element match in the DOM.
     * Rejects ambiguous locators (count > 1) and advances to subsequent candidate
     * locators.
     * Throws [FRAME_LOCATOR_AMBIGUOUS] if all candidates are ambiguous, or
     * [FRAME_ELEMENT_NOT_FOUND]
     * if no candidate matches any element.
     */
    public TestObjectLocator resolveUniqueFrameContainerLocator(Page page, TestObject containerObject,
            int timeoutMs, long stepResultId) {
        if (page == null || page.isClosed()) {
            throw new LocatorResolutionException("Page is closed", Category.PAGE_CLOSED, stepResultId, 0, "root",
                    "[PAGE_CLOSED]");
        }
        if (containerObject == null) {
            throw new IllegalArgumentException("Container TestObject cannot be null");
        }

        List<TestObjectLocator> candidates = containerObject.getLocators() != null
                ? containerObject.getLocators().stream()
                        .filter(TestObjectLocator::isEnabled)
                        .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                        .toList()
                : Collections.emptyList();

        if (candidates.isEmpty()) {
            throw new LocatorResolutionException(
                    containerObject.getId(), containerObject.getName(),
                    "Frame container TestObject '" + containerObject.getName() + "' has no enabled locators configured",
                    Category.INVALID_CONTAINER_OBJECT,
                    stepResultId, 1, containerObject.getName(), "[MISSING_FRAME_LOCATOR]");
        }

        boolean hasAmbiguity = false;
        TestObjectLocator selectedLocator = null;

        for (TestObjectLocator cand : candidates) {
            String selector = toSelectorString(cand);
            try {
                Locator loc = page.locator(selector);
                int count = loc.count();
                if (count == 1) {
                    ElementHandle handle = loc.elementHandle();
                    if (handle != null) {
                        try {
                            Boolean connected = (Boolean) handle.evaluate("el => el.isConnected");
                            if (!Boolean.TRUE.equals(connected)) {
                                continue;
                            }
                            String rawTag = (String) handle.evaluate("el => el.tagName.toLowerCase()");
                            if (!"iframe".equals(rawTag) && !"frame".equals(rawTag)) {
                                continue;
                            }
                            if (containerObject.getTransientDomToken() != null
                                    && !containerObject.getTransientDomToken().isBlank()) {
                                Boolean matchesToken = (Boolean) handle.evaluate(
                                        "(el, token) => el.__oa_frame_token === token",
                                        containerObject.getTransientDomToken());
                                if (!Boolean.TRUE.equals(matchesToken)) {
                                    continue;
                                }
                            }
                            selectedLocator = cand;
                            break;
                        } finally {
                            try {
                                handle.dispose();
                            } catch (Exception ignored) {
                            }
                        }
                    }
                } else if (count > 1) {
                    hasAmbiguity = true;
                    log.debug("Container candidate locator '{}' matched {} elements (ambiguous, trying next candidate)",
                            selector, count);
                }
            } catch (Exception ex) {
                log.debug("Container candidate locator '{}' evaluation error: {}", selector, ex.getMessage());
            }
        }

        if (selectedLocator != null) {
            return selectedLocator;
        }

        if (hasAmbiguity) {
            throw new LocatorResolutionException(
                    containerObject.getId(), containerObject.getName(),
                    "Frame container TestObject '" + containerObject.getName()
                            + "' candidate locators are ambiguous (multiple elements matched in DOM, uniqueness required)",
                    Category.FRAME_LOCATOR_NOT_REPRODUCIBLE,
                    stepResultId, 1, containerObject.getName(), "[FRAME_LOCATOR_AMBIGUOUS]");
        } else {
            throw new LocatorResolutionException(
                    containerObject.getId(), containerObject.getName(),
                    "Frame container TestObject '" + containerObject.getName()
                            + "' target frame element not found in DOM",
                    Category.FRAME_DETACHED,
                    stepResultId, 1, containerObject.getName(), "[FRAME_ELEMENT_NOT_FOUND]");
        }
    }

    public static String toSelectorString(TestObjectLocator loc) {
        if (loc == null || loc.getValue() == null) {
            return "iframe";
        }
        String val = loc.getValue().trim();
        LocatorStrategy strat = loc.getStrategy() != null ? loc.getStrategy() : LocatorStrategy.CSS;

        return switch (strat) {
            case CSS -> val;
            case XPATH -> val.startsWith("xpath=") ? val : "xpath=" + val;
            case TEST_ID -> {
                String esc = SelectorEscapeUtils.escapeCssString(val);
                yield String.format("[data-testid='%s'], [data-test='%s'], [data-test-id='%s']", esc, esc, esc);
            }
            case ROLE -> "[role='" + SelectorEscapeUtils.escapeCssString(val) + "']";
            case TEXT -> "text=" + val;
            case LABEL -> "label=" + val;
            case PLACEHOLDER -> "placeholder=" + val;
            case ALT_TEXT -> "alt=" + val;
        };
    }

    public static TestObjectLocator getPrimaryLocator(List<TestObjectLocator> locators) {
        if (locators == null || locators.isEmpty()) {
            return null;
        }
        return locators.stream()
                .filter(TestObjectLocator::isEnabled)
                .min(Comparator.comparingInt(TestObjectLocator::getPriority))
                .orElse(locators.get(0));
    }

    private List<TestObjectLocator> getSortedEnabledLocators(TestObject testObject) {
        return testObject.getLocators() != null
                ? testObject.getLocators().stream()
                        .filter(TestObjectLocator::isEnabled)
                        .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                        .collect(Collectors.toList())
                : List.of();
    }

    /**
     * Constructs the Playwright Locator corresponding to the given
     * TestObjectLocator on a Page.
     */
    public Locator createLocator(Page page, TestObjectLocator locatorDef) {
        if (locatorDef == null || locatorDef.getStrategy() == null || locatorDef.getValue() == null) {
            return null;
        }

        String value = locatorDef.getValue().trim();
        boolean exact = Boolean.TRUE.equals(locatorDef.getExact());
        LocatorStrategy strategy = locatorDef.getStrategy();

        return switch (strategy) {
            case TEST_ID -> {
                String escapedVal = escapeCssValue(value);
                yield page.locator(String.format(
                        "[data-testid='%s'], [data-test='%s'], [data-test-id='%s'], [data-automation-id='%s'], [data-qa='%s'], [data-cy='%s']",
                        escapedVal, escapedVal, escapedVal, escapedVal, escapedVal, escapedVal));
            }
            case ROLE -> createRoleLocator(page, value, exact);
            case LABEL -> page.getByLabel(value, new Page.GetByLabelOptions().setExact(exact));
            case PLACEHOLDER -> page.getByPlaceholder(value, new Page.GetByPlaceholderOptions().setExact(exact));
            case TEXT -> page.getByText(value, new Page.GetByTextOptions().setExact(exact));
            case ALT_TEXT -> page.getByAltText(value, new Page.GetByAltTextOptions().setExact(exact));
            case CSS -> page.locator(value);
            case XPATH -> value.startsWith("xpath=") ? page.locator(value) : page.locator("xpath=" + value);
        };
    }

    /**
     * Constructs the Playwright Locator corresponding to the given
     * TestObjectLocator within a FrameLocator.
     */
    public Locator createFrameLocator(FrameLocator frameLocator, TestObjectLocator locatorDef) {
        if (locatorDef == null || locatorDef.getStrategy() == null || locatorDef.getValue() == null) {
            return null;
        }

        String value = locatorDef.getValue().trim();
        boolean exact = Boolean.TRUE.equals(locatorDef.getExact());
        LocatorStrategy strategy = locatorDef.getStrategy();

        return switch (strategy) {
            case TEST_ID -> {
                String escapedVal = escapeCssValue(value);
                yield frameLocator.locator(String.format(
                        "[data-testid='%s'], [data-test='%s'], [data-test-id='%s'], [data-automation-id='%s'], [data-qa='%s'], [data-cy='%s']",
                        escapedVal, escapedVal, escapedVal, escapedVal, escapedVal, escapedVal));
            }
            case ROLE -> createRoleLocator(frameLocator, value, exact);
            case LABEL -> frameLocator.getByLabel(value, new FrameLocator.GetByLabelOptions().setExact(exact));
            case PLACEHOLDER ->
                frameLocator.getByPlaceholder(value, new FrameLocator.GetByPlaceholderOptions().setExact(exact));
            case TEXT -> frameLocator.getByText(value, new FrameLocator.GetByTextOptions().setExact(exact));
            case ALT_TEXT -> frameLocator.getByAltText(value, new FrameLocator.GetByAltTextOptions().setExact(exact));
            case CSS -> frameLocator.locator(value);
            case XPATH ->
                value.startsWith("xpath=") ? frameLocator.locator(value) : frameLocator.locator("xpath=" + value);
        };
    }

    private Locator createRoleLocator(Page page, String roleExpression, boolean exact) {
        Matcher matcher = ROLE_PATTERN.matcher(roleExpression);
        if (matcher.matches()) {
            String roleName = matcher.group(1);
            String accessibleName = matcher.group(2);

            try {
                AriaRole ariaRole = AriaRole.valueOf(roleName.toUpperCase());
                Page.GetByRoleOptions options = new Page.GetByRoleOptions().setExact(exact);
                if (accessibleName != null && !accessibleName.isEmpty()) {
                    options.setName(accessibleName);
                }
                return page.getByRole(ariaRole, options);
            } catch (IllegalArgumentException iae) {
                return page.locator("[role='" + roleName + "']");
            }
        }
        return page.locator("[role='" + roleExpression + "']");
    }

    private Locator createRoleLocator(FrameLocator frameLocator, String roleExpression, boolean exact) {
        Matcher matcher = ROLE_PATTERN.matcher(roleExpression);
        if (matcher.matches()) {
            String roleName = matcher.group(1);
            String accessibleName = matcher.group(2);

            try {
                AriaRole ariaRole = AriaRole.valueOf(roleName.toUpperCase());
                FrameLocator.GetByRoleOptions options = new FrameLocator.GetByRoleOptions().setExact(exact);
                if (accessibleName != null && !accessibleName.isEmpty()) {
                    options.setName(accessibleName);
                }
                return frameLocator.getByRole(ariaRole, options);
            } catch (IllegalArgumentException iae) {
                return frameLocator.locator("[role='" + roleName + "']");
            }
        }
        return frameLocator.locator("[role='" + roleExpression + "']");
    }

    private String escapeCssValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }
}
