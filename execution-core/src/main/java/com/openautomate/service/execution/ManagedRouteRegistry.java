package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Route;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Thread-safe managed route registry maintaining OpenAutomate-managed Playwright network routes.
 * Retains exact handler references to guarantee deterministic unrouting without using unrouteAll().
 */
public class ManagedRouteRegistry {

    private static final Logger log = LoggerFactory.getLogger(ManagedRouteRegistry.class);

    private final List<ManagedRouteEntry> entries = new CopyOnWriteArrayList<>();

    /**
     * Registers a managed route entry on the Playwright BrowserContext and records it in the registry.
     *
     * @param browserContext the active BrowserContext
     * @param entry          the managed route metadata and handler
     */
    public void register(BrowserContext browserContext, ManagedRouteEntry entry) {
        Objects.requireNonNull(browserContext, "BrowserContext must not be null");
        Objects.requireNonNull(entry, "ManagedRouteEntry must not be null");

        if (entry.isRegex()) {
            browserContext.route(entry.getCompiledPattern(), entry.getHandler());
            log.debug("Registered managed regex route in BrowserContext: {}", entry.getNormalizedPattern());
        } else {
            browserContext.route(entry.getGlobPattern(), entry.getHandler());
            log.debug("Registered managed glob route in BrowserContext: {}", entry.getGlobPattern());
        }
        entries.add(entry);
    }

    /**
     * Unroutes all OpenAutomate-managed registrations matching the supplied pattern.
     * Removes exact handler references via BrowserContext.unroute(...).
     *
     * @param browserContext the active BrowserContext
     * @param urlPattern     the pattern to unroute (glob or regex:...)
     * @return count of unrouted entries
     */
    public int unroutePattern(BrowserContext browserContext, String urlPattern) {
        if (urlPattern == null || urlPattern.isBlank()) {
            return 0;
        }
        String normalizedPattern = urlPattern.trim();
        List<ManagedRouteEntry> matching = new ArrayList<>();

        for (ManagedRouteEntry entry : entries) {
            if (entry.matchesPattern(normalizedPattern)) {
                matching.add(entry);
            }
        }

        if (browserContext != null) {
            for (ManagedRouteEntry entry : matching) {
                entry.unroute(browserContext);
            }
        }

        entries.removeAll(matching);
        log.debug("Unrouted {} managed route(s) matching pattern: '{}'", matching.size(), normalizedPattern);
        return matching.size();
    }

    /**
     * Unroutes every OpenAutomate-managed registration by exact reference.
     * Strictly does NOT call browserContext.unrouteAll() so that unrelated platform routes are preserved.
     *
     * @param browserContext the active BrowserContext
     * @return count of unrouted entries
     */
    public int clearAll(BrowserContext browserContext) {
        int count = entries.size();
        if (browserContext != null) {
            for (ManagedRouteEntry entry : entries) {
                entry.unroute(browserContext);
            }
        }
        entries.clear();
        log.debug("Cleared all {} managed routes by exact handler reference", count);
        return count;
    }

    /**
     * Purges registry entries without unrouting from BrowserContext.
     * Used upon whole-context closure/destruction.
     */
    public void clearRegistryOnly() {
        entries.clear();
    }

    public List<ManagedRouteEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public int size() {
        return entries.size();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    /**
     * Metadata record for an individual OpenAutomate-managed route registration.
     */
    public static class ManagedRouteEntry {
        private final String id;
        private final String rawPattern;
        private final String normalizedPattern;
        private final boolean isRegex;
        private final Pattern compiledPattern;
        private final String globPattern;
        private final String httpMethod;
        private final Consumer<Route> handler;
        private final Instant registeredAt;

        public ManagedRouteEntry(String rawPattern, boolean isRegex, Pattern compiledPattern,
                                 String globPattern, String httpMethod, Consumer<Route> handler) {
            this.id = UUID.randomUUID().toString();
            this.rawPattern = rawPattern;
            this.normalizedPattern = rawPattern != null ? rawPattern.trim() : "";
            this.isRegex = isRegex;
            this.compiledPattern = compiledPattern;
            this.globPattern = globPattern;
            this.httpMethod = (httpMethod != null && !httpMethod.isBlank()) ? httpMethod.trim().toUpperCase() : "*";
            this.handler = Objects.requireNonNull(handler, "Handler must not be null");
            this.registeredAt = Instant.now();
        }

        public void unroute(BrowserContext context) {
            try {
                if (isRegex && compiledPattern != null) {
                    context.unroute(compiledPattern, handler);
                } else if (globPattern != null) {
                    context.unroute(globPattern, handler);
                }
            } catch (Exception ex) {
                log.warn("Failed to unroute managed route '{}': {}", normalizedPattern, ex.getMessage());
            }
        }

        public boolean matchesPattern(String searchPattern) {
            if (searchPattern == null) return false;
            String trimmed = searchPattern.trim();
            if (trimmed.equals(normalizedPattern) || trimmed.equals(rawPattern)) {
                return true;
            }
            if (isRegex) {
                String targetRegex = trimmed.startsWith("regex:") ? trimmed.substring(6).trim() : trimmed;
                return compiledPattern != null && compiledPattern.pattern().equals(targetRegex);
            } else {
                return globPattern != null && globPattern.equals(trimmed);
            }
        }

        public String getId() { return id; }
        public String getRawPattern() { return rawPattern; }
        public String getNormalizedPattern() { return normalizedPattern; }
        public boolean isRegex() { return isRegex; }
        public Pattern getCompiledPattern() { return compiledPattern; }
        public String getGlobPattern() { return globPattern; }
        public String getHttpMethod() { return httpMethod; }
        public Consumer<Route> getHandler() { return handler; }
        public Instant getRegisteredAt() { return registeredAt; }
    }
}
