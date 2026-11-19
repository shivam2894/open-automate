package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Execution-scoped manager for multi-tab and popup lifecycle.
 * Tracks Playwright pages, maintains stable identifiers, enforces strict AND selection logic,
 * rejects ambiguous tab matches, and implements deterministic tab closure rules without OS window focus calls.
 */
public class BrowserTabManager {

    private static final Logger log = LoggerFactory.getLogger(BrowserTabManager.class);

    private final BrowserContext browserContext;
    private final Map<String, Page> pagesById = new ConcurrentHashMap<>();
    private final List<Page> openPages = new CopyOnWriteArrayList<>();
    private final AtomicInteger tabCounter = new AtomicInteger(0);
    private final Map<String, java.util.concurrent.atomic.AtomicLong> pageGenerations = new ConcurrentHashMap<>();

    private volatile String activePageId;
    private final List<Consumer<Page>> pageCreatedListeners = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<Page, String>> pageClosedListeners = new CopyOnWriteArrayList<>();

    public BrowserTabManager(BrowserContext context, Page initialPage) {
        this.browserContext = context;
        if (initialPage != null) {
            this.pagesById.put("main", initialPage);
            this.openPages.add(initialPage);
            this.pageGenerations.put("main", new java.util.concurrent.atomic.AtomicLong(1L));
            this.activePageId = "main";
            initialPage.onClose(p -> onPageClosed(p, "main"));
        }
        if (context != null) {
            context.onPage(this::onPageCreated);
        }
    }

    public synchronized void addPageCreatedListener(Consumer<Page> listener) {
        if (listener != null) {
            this.pageCreatedListeners.add(listener);
        }
    }

    public synchronized void addPageClosedListener(BiConsumer<Page, String> listener) {
        if (listener != null) {
            this.pageClosedListeners.add(listener);
        }
    }

    private void onPageCreated(Page page) {
        String id;
        synchronized (this) {
            if (openPages.contains(page)) {
                return;
            }
            id = "tab-" + tabCounter.incrementAndGet();
            pagesById.put(id, page);
            openPages.add(page);
            pageGenerations.put(id, new java.util.concurrent.atomic.AtomicLong(1L));
            log.info("Registered new browser page: id={}, totalOpen={}", id, openPages.size());
            page.onClose(p -> onPageClosed(p, id));
        }

        for (Consumer<Page> listener : pageCreatedListeners) {
            try {
                listener.accept(page);
            } catch (Exception ex) {
                log.warn("Error invoking pageCreatedListener for page {}: {}", id, ex.getMessage());
            }
        }
    }

    private void onPageClosed(Page page, String id) {
        boolean removedId;
        boolean removedPage;
        synchronized (this) {
            removedId = (pagesById.remove(id) != null);
            removedPage = openPages.remove(page);
            java.util.concurrent.atomic.AtomicLong gen = pageGenerations.get(id);
            if (gen != null) {
                gen.incrementAndGet();
            }
            if (!removedId && !removedPage) {
                return; // Idempotent deduplication: already processed
            }
            log.info("Browser page closed: id={}, remainingOpen={}", id, openPages.size());

            // Deterministic Active Tab Reversion Matrix (approved in REV3):
            if (openPages.isEmpty()) {
                activePageId = null;
                log.info("Last browser tab closed; activePageId is now null");
            } else if ("main".equals(id)) {
                activePageId = findIdForPage(openPages.get(0));
                log.info("Main tab closed; active focus transferred to oldest open secondary page '{}'", activePageId);
            } else if (id.equals(activePageId)) {
                if (pagesById.containsKey("main") && !pagesById.get("main").isClosed()) {
                    activePageId = "main";
                    log.info("Active tab closed; active focus reverted to 'main'");
                } else {
                    activePageId = findIdForPage(openPages.get(0));
                    log.info("Active tab closed; active focus transferred to oldest open page '{}'", activePageId);
                }
            } else {
                // Inactive secondary page closed: active page remains unchanged
                log.info("Inactive tab '{}' closed; activePageId remains '{}'", id, activePageId);
            }
        }

        for (BiConsumer<Page, String> listener : pageClosedListeners) {
            try {
                listener.accept(page, id);
            } catch (Exception ex) {
                log.warn("Error invoking pageClosedListener for page {}: {}", id, ex.getMessage());
            }
        }
    }

    public String findIdForPage(Page page) {
        for (Map.Entry<String, Page> entry : pagesById.entrySet()) {
            if (entry.getValue() == page) {
                return entry.getKey();
            }
        }
        return null;
    }

    public synchronized Page getActivePage() {
        if (activePageId == null || !pagesById.containsKey(activePageId)) {
            throw new IllegalStateException("Cannot execute step: all browser tabs have been closed");
        }
        Page p = pagesById.get(activePageId);
        if (p.isClosed()) {
            throw new IllegalStateException("Cannot execute step: active browser tab is closed");
        }
        return p;
    }

    public String getActivePageId() {
        return activePageId;
    }

    public int getOpenPageCount() {
        return openPages.size();
    }

    public Map<String, Page> getPagesSnapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(pagesById));
    }

    /**
     * Resolves and switches to a tab matching all provided criteria using strict AND logic.
     * Rejects ambiguous results if more than one tab matches.
     */
    public Page switchTab(String tabId, Integer tabIndex, String title, String urlPattern, int timeoutMs) {
        Pattern pattern = null;
        if (urlPattern != null && !urlPattern.isBlank()) {
            try {
                pattern = Pattern.compile(urlPattern.trim());
            } catch (PatternSyntaxException pse) {
                throw new IllegalArgumentException("Invalid regex pattern in urlPattern: " + pse.getMessage(), pse);
            }
        }

        long deadlineNano = System.nanoTime() + (long) Math.max(500, timeoutMs) * 1_000_000L;
        List<Map.Entry<String, Page>> matched = new ArrayList<>();

        while (true) {
            matched.clear();
            synchronized (this) {
                List<Page> currentOpen = new ArrayList<>(openPages);
                for (int i = 0; i < currentOpen.size(); i++) {
                    Page p = currentOpen.get(i);
                    if (p.isClosed()) {
                        continue;
                    }
                    String id = findIdForPage(p);
                    if (id == null) {
                        continue;
                    }

                    boolean matches = true;

                    // 1. tabId match
                    if (tabId != null && !tabId.isBlank()) {
                        if (!id.equalsIgnoreCase(tabId.trim())) {
                            matches = false;
                        }
                    }

                    // 2. tabIndex match (0-based creation order among open pages)
                    if (matches && tabIndex != null) {
                        if (tabIndex < 0) {
                            throw new IllegalArgumentException("Invalid tabIndex " + tabIndex + ": index must be non-negative");
                        }
                        if (i != tabIndex) {
                            matches = false;
                        }
                    }

                    // 3. title match (strict exact case-insensitive match)
                    if (matches && title != null && !title.isBlank()) {
                        String currentTitle = "";
                        try {
                            currentTitle = p.title();
                        } catch (Exception ignored) {}
                        if (!currentTitle.trim().equalsIgnoreCase(title.trim())) {
                            matches = false;
                        }
                    }

                    // 4. urlPattern match
                    if (matches && pattern != null) {
                        String currentUrl = "";
                        try {
                            currentUrl = p.url();
                        } catch (Exception ignored) {}
                        if (!pattern.matcher(currentUrl).find()) {
                            matches = false;
                        }
                    }

                    if (matches) {
                        matched.add(Map.entry(id, p));
                    }
                }
            }

            if (matched.size() > 1) {
                List<String> details = matched.stream()
                        .map(m -> m.getKey() + " (title='" + getSafeTitle(m.getValue()) + "', url='" + m.getValue().url() + "')")
                        .toList();
                throw new IllegalStateException("AMBIGUOUS_TAB_SELECTION: Tab selection criteria matched " + matched.size()
                        + " open tabs: " + details + ". Provide more specific criteria.");
            }

            if (matched.size() == 1) {
                Map.Entry<String, Page> target = matched.get(0);
                synchronized (this) {
                    this.activePageId = target.getKey();
                }
                log.info("Switched logical execution tab to '{}' (title='{}')", target.getKey(), getSafeTitle(target.getValue()));
                return target.getValue();
            }

            if (System.nanoTime() >= deadlineNano) {
                break;
            }

            try {
                Thread.sleep(50);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Interrupted while waiting for matching tab", ie);
            }
        }

        throw new NoSuchElementException("TAB_NOT_FOUND: No open tab matched criteria {tabId='" + tabId + "', tabIndex="
                + tabIndex + ", title='" + title + "', urlPattern='" + urlPattern + "'} within timeout (" + timeoutMs + "ms)");
    }

    private String getSafeTitle(Page page) {
        try {
            return page.title();
        } catch (Exception ignored) {
            return "";
        }
    }

    public synchronized void closeTab(String tabId) {
        String targetId = (tabId != null && !tabId.isBlank()) ? tabId.trim() : activePageId;
        if (targetId == null || !pagesById.containsKey(targetId)) {
            throw new IllegalStateException("TAB_ALREADY_CLOSED: Cannot close tab '" + targetId
                    + "': tab does not exist or has already been closed");
        }

        Page targetPage = pagesById.get(targetId);
        if (targetPage.isClosed()) {
            throw new IllegalStateException("TAB_ALREADY_CLOSED: Cannot close tab '" + targetId + "': tab is already closed");
        }

        try {
            targetPage.close();
        } catch (Exception ex) {
            log.warn("Error calling page.close() on tab '{}': {}", targetId, ex.getMessage());
        }
        onPageClosed(targetPage, targetId);
    }

    public synchronized Page switchToMainTab() {
        if (!pagesById.containsKey("main") || pagesById.get("main").isClosed()) {
            throw new IllegalStateException("TAB_ALREADY_CLOSED: Cannot return to main tab: main tab has been closed");
        }
        this.activePageId = "main";
        log.info("Switched logical execution tab back to 'main'");
        return pagesById.get("main");
    }

    public synchronized void closeAll() {
        for (Page page : openPages) {
            try {
                if (!page.isClosed()) {
                    page.close();
                }
            } catch (Exception ignored) {}
        }
        openPages.clear();
        pagesById.clear();
        activePageId = null;
    }

    public long getPageGeneration(String id) {
        if (id == null) return 1L;
        java.util.concurrent.atomic.AtomicLong gen = pageGenerations.get(id);
        return gen != null ? gen.get() : 1L;
    }

    public com.openautomate.model.execution.PageSessionKey getSessionKey(String id) {
        String targetId = (id != null && !id.isBlank()) ? id : activePageId;
        if (targetId == null) {
            targetId = "main";
        }
        return new com.openautomate.model.execution.PageSessionKey(targetId, getPageGeneration(targetId));
    }

    public com.openautomate.model.execution.PageSessionKey getActiveSessionKey() {
        String activeId = getActivePageId();
        if (activeId == null) {
            activeId = "main";
        }
        return new com.openautomate.model.execution.PageSessionKey(activeId, getPageGeneration(activeId));
    }
}
