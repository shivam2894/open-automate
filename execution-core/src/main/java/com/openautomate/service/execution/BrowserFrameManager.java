package com.openautomate.service.execution;

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.PageSessionKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Execution-scoped manager for per-tab frame stacks, lifecycle isolation, and concurrency coordination.
 * Enforces atomic snapshotting, unlocked Playwright resolution, pre-commit validation of all 4 invariants,
 * monotonic stack revisions, and bounded retry within the step deadline.
 */
public class BrowserFrameManager {

    private static final Logger log = LoggerFactory.getLogger(BrowserFrameManager.class);

    public static class FrameScopeEntry {
        private final int level;
        private final String frameName;
        private final String selector;
        private final String expectedUrlPattern;
        private final List<TestObjectLocator> locators;
        private final String liveDomToken;

        public FrameScopeEntry(int level, String frameName, String selector, String expectedUrlPattern, List<TestObjectLocator> locators) {
            this(level, frameName, selector, expectedUrlPattern, locators, null);
        }

        public FrameScopeEntry(int level, String frameName, String selector, String expectedUrlPattern,
                               List<TestObjectLocator> locators, String liveDomToken) {
            this.level = level;
            this.frameName = frameName != null ? frameName : "[anonymous]";
            this.selector = selector;
            this.expectedUrlPattern = expectedUrlPattern;
            this.locators = locators != null ? Collections.unmodifiableList(new ArrayList<>(locators)) : Collections.emptyList();
            this.liveDomToken = liveDomToken;
        }

        public int getLevel() {
            return level;
        }

        public String getFrameName() {
            return frameName;
        }

        public String getSelector() {
            return selector;
        }

        public String getExpectedUrlPattern() {
            return expectedUrlPattern;
        }

        public List<TestObjectLocator> getLocators() {
            return locators;
        }

        public String getLiveDomToken() {
            return liveDomToken;
        }

        @Override
        public String toString() {
            return "FrameScopeEntry{" +
                    "level=" + level +
                    ", frameName='" + frameName + '\'' +
                    ", selector='" + selector + '\'' +
                    '}';
        }
    }

    public static class TabFrameContext {
        final ReentrantLock lock = new ReentrantLock();
        final AtomicLong navigationEpoch = new AtomicLong(1);
        final AtomicLong stackRevision = new AtomicLong(1);
        final Deque<FrameScopeEntry> frameStack = new ArrayDeque<>();
        final PageSessionKey sessionKey;
        final Page page;

        TabFrameContext(PageSessionKey sessionKey, Page page) {
            this.sessionKey = sessionKey;
            this.page = page;
        }

        public PageSessionKey getSessionKey() {
            return sessionKey;
        }

        public AtomicLong getNavigationEpoch() {
            return navigationEpoch;
        }

        public AtomicLong getStackRevision() {
            return stackRevision;
        }
    }

    private final Map<String, TabFrameContext> contextsByPageId = new ConcurrentHashMap<>();

    public BrowserFrameManager() {
    }

    public void registerPage(Page page, String pageId, long generation) {
        if (pageId == null || page == null) {
            return;
        }
        PageSessionKey sessionKey = new PageSessionKey(pageId, generation);
        TabFrameContext ctx = new TabFrameContext(sessionKey, page);
        contextsByPageId.put(pageId, ctx);
        log.info("Registered frame manager for page: id={}, generation={}", pageId, generation);

        // Bind distinct lifecycle event listeners
        try {
            page.onDOMContentLoaded(p -> onPageNavigated(p, pageId));
        } catch (Exception e) {
            log.debug("Could not attach onDOMContentLoaded to page {}: {}", pageId, e.getMessage());
        }

        try {
            page.onFrameNavigated(f -> {
                if (f.parentFrame() == null) {
                    onPageNavigated(page, pageId);
                } else {
                    onChildFrameNavigated(pageId, f);
                }
            });
        } catch (Exception e) {
            log.debug("Could not attach onFrameNavigated to page {}: {}", pageId, e.getMessage());
        }

        try {
            page.onFrameDetached(f -> onFrameDetached(pageId, f));
        } catch (Exception e) {
            log.debug("Could not attach onFrameDetached to page {}: {}", pageId, e.getMessage());
        }

        try {
            page.onClose(p -> onPageClosed(pageId));
        } catch (Exception e) {
            log.debug("Could not attach onClose to page {}: {}", pageId, e.getMessage());
        }
    }

    public void unregisterPage(String pageId) {
        if (pageId != null) {
            TabFrameContext removed = contextsByPageId.remove(pageId);
            if (removed != null) {
                removed.lock.lock();
                try {
                    removed.frameStack.clear();
                    removed.stackRevision.incrementAndGet();
                } finally {
                    removed.lock.unlock();
                }
                log.info("Unregistered frame manager for page: id={}", pageId);
            }
        }
    }

    public void onPageClosed(String pageId) {
        unregisterPage(pageId);
    }

    public void onFrameDetached(String pageId, com.microsoft.playwright.Frame frame) {
        if (frame == null) return;
        TabFrameContext ctx = contextsByPageId.get(pageId);
        if (ctx != null) {
            ctx.lock.lock();
            try {
                String frameName = frame.name();
                if (frameName == null || frameName.isBlank()) return;

                boolean found = false;
                for (FrameScopeEntry entry : ctx.frameStack) {
                    if (frameName.equals(entry.getFrameName())) {
                        found = true;
                        break;
                    }
                }

                if (found) {
                    while (!ctx.frameStack.isEmpty()) {
                        FrameScopeEntry popped = ctx.frameStack.pop();
                        if (frameName.equals(popped.getFrameName())) {
                            break;
                        }
                    }
                    ctx.stackRevision.incrementAndGet();
                    log.info("Frame detached: truncated frame stack for page '{}', newDepth={}, newRevision={}",
                            pageId, ctx.frameStack.size(), ctx.stackRevision.get());
                }
            } finally {
                ctx.lock.unlock();
            }
        }
    }

    public void onChildFrameNavigated(String pageId, com.microsoft.playwright.Frame frame) {
        if (frame == null) return;
        TabFrameContext ctx = contextsByPageId.get(pageId);
        if (ctx != null) {
            ctx.lock.lock();
            try {
                String frameName = frame.name();
                if (frameName == null || frameName.isBlank()) return;

                boolean found = false;
                for (FrameScopeEntry entry : ctx.frameStack) {
                    if (frameName.equals(entry.getFrameName())) {
                        found = true;
                        break;
                    }
                }

                if (found) {
                    while (!ctx.frameStack.isEmpty()) {
                        FrameScopeEntry popped = ctx.frameStack.pop();
                        if (frameName.equals(popped.getFrameName())) {
                            break;
                        }
                    }
                    ctx.stackRevision.incrementAndGet();
                    log.info("Child frame '{}' navigated: truncated frame stack for page '{}', newDepth={}, newRevision={}",
                            frameName, pageId, ctx.frameStack.size(), ctx.stackRevision.get());
                }
            } finally {
                ctx.lock.unlock();
            }
        }
    }

    public void onPageNavigated(Page page, String pageId) {
        TabFrameContext ctx = contextsByPageId.get(pageId);
        if (ctx != null) {
            ctx.lock.lock();
            try {
                ctx.navigationEpoch.incrementAndGet();
                ctx.frameStack.clear();
                ctx.stackRevision.incrementAndGet();
                log.info("Page navigated: eagerly invalidated frame stack for page '{}', newEpoch={}, newRevision={}",
                        pageId, ctx.navigationEpoch.get(), ctx.stackRevision.get());
            } finally {
                ctx.lock.unlock();
            }
        }
    }

    public TabFrameContext getContext(String pageId) {
        return contextsByPageId.get(pageId);
    }

    public TabFrameContext requireContext(String pageId, long expectedGeneration) {
        TabFrameContext ctx = contextsByPageId.get(pageId);
        if (ctx == null) {
            throw new LocatorResolutionException(
                    "Page '" + pageId + "' has no registered frame manager context",
                    LocatorResolutionException.Category.FRAME_CONTEXT_NOT_AVAILABLE,
                    0L, 0, pageId, "[FRAME_CONTEXT_NOT_AVAILABLE]"
            );
        }
        if (ctx.sessionKey.getGeneration() != expectedGeneration) {
            throw new LocatorResolutionException(
                    "Stale page generation: expected=" + expectedGeneration + ", actual=" + ctx.sessionKey.getGeneration(),
                    LocatorResolutionException.Category.PAGE_CLOSED,
                    0L, 0, pageId, "[STALE_PAGE_GENERATION]"
            );
        }
        if (ctx.page.isClosed()) {
            throw new LocatorResolutionException(
                    "Target page '" + pageId + "' is closed",
                    LocatorResolutionException.Category.PAGE_CLOSED,
                    0L, 0, pageId, "[PAGE_CLOSED]"
            );
        }
        return ctx;
    }

    /**
     * Executes a thread-safe frame switch with monotonic stack revision tracking,
     * unlocked resolution, pre-commit validation of all 4 invariants, conservative post-commit
     * verification, and bounded retry. Never holds a Java lock during blocking Playwright RPCs.
     */
    public void executeFrameSwitch(String pageId, long generation,
                                   java.util.function.Function<List<FrameScopeEntry>, FrameScopeEntry> resolverFunction,
                                   Supplier<Boolean> targetFrameAttachedCheck,
                                   int timeoutMs) {
        long deadlineNano = System.nanoTime() + ((long) timeoutMs * 1_000_000L);

        while (true) {
            TabFrameContext ctx = requireContext(pageId, generation);
            long observedEpoch;
            long observedRevision;
            List<FrameScopeEntry> currentStackSnapshot;

            // 1. Atomic snapshot under lock
            ctx.lock.lock();
            try {
                observedEpoch = ctx.navigationEpoch.get();
                observedRevision = ctx.stackRevision.get();
                currentStackSnapshot = new ArrayList<>(ctx.frameStack);
            } finally {
                ctx.lock.unlock();
            }

            // 2. Playwright resolution runs UNLOCKED (outside lock)
            FrameScopeEntry resolvedEntry = resolverFunction.apply(currentStackSnapshot);
            if (resolvedEntry == null) {
                throw new LocatorResolutionException(
                        "Frame resolver failed to produce a valid FrameScopeEntry",
                        LocatorResolutionException.Category.FRAME_NOT_FOUND,
                        0L, currentStackSnapshot.size() + 1, "[RESOLVE_FAILED]", "[FRAME_RESOLVE_FAILED]"
                );
            }

            // Evaluate pre-commit attachment outside lock (never hold lock during Playwright RPC)
            boolean preCommitAttached = (targetFrameAttachedCheck == null) || Boolean.TRUE.equals(targetFrameAttachedCheck.get());
            if (!preCommitAttached) {
                throw new LocatorResolutionException(
                        "Resolved frame detached before commit",
                        LocatorResolutionException.Category.FRAME_DETACHED,
                        0L, currentStackSnapshot.size() + 1, resolvedEntry.getFrameName(), "[FRAME_DETACHED_PRE_COMMIT]"
                );
            }

            // 3. Pre-commit validation & push under lock
            boolean committed = false;
            ctx.lock.lock();
            try {
                if (ctx.sessionKey.getGeneration() != generation || ctx.page.isClosed()) {
                    throw new LocatorResolutionException(
                            "Page closed or session expired during asynchronous frame resolution",
                            LocatorResolutionException.Category.PAGE_CLOSED,
                            0L, 0, pageId, "[PAGE_CLOSED_DURING_SWITCH]"
                    );
                }

                if (ctx.navigationEpoch.get() != observedEpoch) {
                    throw new LocatorResolutionException(
                            "Navigation occurred during frame switch resolution; frame context invalidated",
                            LocatorResolutionException.Category.FRAME_DETACHED,
                            0L, currentStackSnapshot.size() + 1, resolvedEntry.getFrameName(), "[NAVIGATION_DURING_SWITCH]"
                    );
                }

                if (ctx.stackRevision.get() != observedRevision) {
                    // Concurrent stack mutation detected
                    long remainingNano = deadlineNano - System.nanoTime();
                    if (remainingNano <= 0) {
                        throw new LocatorResolutionException(
                                "Step deadline exhausted during frame switch retry due to concurrent stack mutations",
                                LocatorResolutionException.Category.FRAME_NAVIGATION_TIMEOUT,
                                0L, currentStackSnapshot.size() + 1, resolvedEntry.getFrameName(), "[STACK_MUTATION_CONTENTION]"
                        );
                    }
                    log.info("Concurrent frame stack mutation detected (observedRevision={}, currentRevision={}); retrying switch within remaining {}ms",
                            observedRevision, ctx.stackRevision.get(), remainingNano / 1_000_000L);
                    continue; // Loop re-snapshots and re-resolves from new base scope
                }

                // Max depth check
                if (ctx.frameStack.size() >= PlaywrightLocatorResolver.MAX_FRAME_ANCESTRY_DEPTH) {
                    throw new LocatorResolutionException(
                            "Frame stack maximum depth exceeded: " + ctx.frameStack.size(),
                            LocatorResolutionException.Category.INVALID_FRAME_ANCESTRY,
                            0L, ctx.frameStack.size(), resolvedEntry.getFrameName(), "[MAX_DEPTH_EXCEEDED]"
                    );
                }

                // All invariants satisfied: commit push
                ctx.frameStack.push(resolvedEntry);
                ctx.stackRevision.incrementAndGet();
                committed = true;
                log.info("Successfully pushed frame scope '{}' (depth={}) on page '{}', newRevision={}",
                        resolvedEntry.getFrameName(), ctx.frameStack.size(), pageId, ctx.stackRevision.get());
            } finally {
                ctx.lock.unlock();
            }

            // 4. Conservative post-commit verification outside lock
            if (committed && targetFrameAttachedCheck != null) {
                boolean stillAttached = false;
                try {
                    stillAttached = Boolean.TRUE.equals(targetFrameAttachedCheck.get());
                } catch (Exception ex) {
                    stillAttached = false;
                }
                if (!stillAttached) {
                    // Safe conditional rollback: only rollback down through resolvedEntry if it is still present in active stack
                    ctx.lock.lock();
                    try {
                        if (ctx.frameStack.contains(resolvedEntry)) {
                            while (!ctx.frameStack.isEmpty()) {
                                FrameScopeEntry popped = ctx.frameStack.pop();
                                if (popped == resolvedEntry) {
                                    break;
                                }
                            }
                            ctx.stackRevision.incrementAndGet();
                            log.warn("Post-commit detachment detected for '{}'; safely rolled back frame push on page '{}'",
                                    resolvedEntry.getFrameName(), pageId);
                        } else {
                            log.info("Post-commit detachment detected for '{}', but entry was already removed/invalidated; rollback skipped",
                                    resolvedEntry.getFrameName());
                        }
                    } finally {
                        ctx.lock.unlock();
                    }
                    throw new LocatorResolutionException(
                            "Resolved frame detached immediately following commit",
                            LocatorResolutionException.Category.FRAME_DETACHED,
                            0L, currentStackSnapshot.size() + 1, resolvedEntry.getFrameName(), "[FRAME_DETACHED_POST_COMMIT]"
                    );
                }
            }

            return;
        }
    }

    public boolean switchToParentFrame(String pageId, long generation) {
        TabFrameContext ctx = requireContext(pageId, generation);
        ctx.lock.lock();
        try {
            if (ctx.frameStack.isEmpty()) {
                log.info("Frame stack already at root document for page '{}'; pop is a no-op", pageId);
                return false;
            }
            FrameScopeEntry popped = ctx.frameStack.pop();
            ctx.stackRevision.incrementAndGet();
            log.info("Popped frame scope '{}' (newDepth={}) on page '{}', newRevision={}",
                    popped.getFrameName(), ctx.frameStack.size(), pageId, ctx.stackRevision.get());
            return true;
        } finally {
            ctx.lock.unlock();
        }
    }

    public void resetToMainScope(String pageId, long generation) {
        TabFrameContext ctx = requireContext(pageId, generation);
        ctx.lock.lock();
        try {
            if (!ctx.frameStack.isEmpty()) {
                ctx.frameStack.clear();
                ctx.stackRevision.incrementAndGet();
                log.info("Reset frame stack to root document for page '{}', newRevision={}", pageId, ctx.stackRevision.get());
            }
        } finally {
            ctx.lock.unlock();
        }
    }

    public List<FrameScopeEntry> getFrameStackSnapshot(String pageId, long generation) {
        TabFrameContext ctx = requireContext(pageId, generation);
        ctx.lock.lock();
        try {
            List<FrameScopeEntry> list = new ArrayList<>(ctx.frameStack);
            Collections.reverse(list); // root-to-deepest order
            return list;
        } finally {
            ctx.lock.unlock();
        }
    }

    public String getFramePathString(String pageId, long generation) {
        List<FrameScopeEntry> stack = getFrameStackSnapshot(pageId, generation);
        if (stack.isEmpty()) {
            return "root";
        }
        StringBuilder sb = new StringBuilder("root");
        for (FrameScopeEntry entry : stack) {
            sb.append(" > ").append(entry.getFrameName());
        }
        return sb.toString();
    }

    public void clearAll() {
        for (Map.Entry<String, TabFrameContext> entry : contextsByPageId.entrySet()) {
            TabFrameContext ctx = entry.getValue();
            ctx.lock.lock();
            try {
                ctx.frameStack.clear();
                ctx.stackRevision.incrementAndGet();
            } finally {
                ctx.lock.unlock();
            }
        }
        contextsByPageId.clear();
    }
}
