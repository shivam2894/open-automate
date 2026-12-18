package com.openautomate.service.execution.healing;

import com.microsoft.playwright.Locator;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.ResolvedLocator;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Bounded, privacy-conscious Playwright Java 1.49.0 DOM element fingerprint extractor (Phase 5A).
 * Operates identically across LOCAL_ENGINE, DISTRIBUTED_GRID, and PERSONAL_AGENT via shared execution-core.
 */
public class PlaywrightDomNodeExtractor {

    public static final int MAX_ANCESTOR_DEPTH = 12;
    public static final int MAX_CLASSES_PER_NODE = 8;

    private static final String[] TEST_ID_ATTRS = {
            "data-testid", "data-test-id", "data-test", "data-qa", "data-cy", "data-automation-id"
    };

    /**
     * Compact, deterministic browser-side DOM extraction script.
     * Never modifies the DOM, never reads input `.value`, and never serializes full-page HTML.
     */
    private static final String EXTRACTION_SCRIPT = """
            (el) => {
              if (!el || !el.isConnected) {
                return { detached: true };
              }
              const MAX_DEPTH = 12;
              const TEST_ID_ATTRS = ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id'];
              const APPROVED = new Set([
                'role', 'aria-label', 'aria-labelledby', 'type', 'name', 'for',
                'alt', 'title', 'placeholder', 'href', ...TEST_ID_ATTRS
              ]);

              const readApproved = (node) => {
                const map = {};
                if (!node || !node.attributes) return map;
                for (let i = 0; i < node.attributes.length; i++) {
                  const a = node.attributes[i];
                  const k = a.name.toLowerCase();
                  if (APPROVED.has(k) && a.value) {
                    map[k] = a.value;
                  }
                }
                return map;
              };

              const findTestId = (node) => {
                if (!node || !node.getAttribute) return { attr: '', val: '' };
                for (const attr of TEST_ID_ATTRS) {
                  const v = (node.getAttribute(attr) || '').trim();
                  if (v) return { attr, val: v };
                }
                return { attr: '', val: '' };
              };

              const inferImplicitRole = (node) => {
                const explicit = (node.getAttribute('role') || '').trim().toLowerCase();
                if (explicit) return explicit;
                const tag = node.tagName.toLowerCase();
                const type = (node.getAttribute('type') || '').toLowerCase();
                if (tag === 'button') return 'button';
                if (tag === 'a' && node.hasAttribute('href')) return 'link';
                if (tag === 'textarea') return 'textbox';
                if (tag === 'select') return node.hasAttribute('multiple') ? 'listbox' : 'combobox';
                if (tag === 'img') return 'img';
                if (tag === 'input') {
                  if (type === 'checkbox') return 'checkbox';
                  if (type === 'radio') return 'radio';
                  if (type === 'submit' || type === 'button' || type === 'reset') return 'button';
                  if (type === 'range') return 'slider';
                  if (type === 'search') return 'searchbox';
                  return 'textbox';
                }
                return '';
              };

              const rootNode = el.getRootNode();
              let labelText = '';
              if (el.id && rootNode && typeof rootNode.querySelector === 'function') {
                try {
                  const lbl = rootNode.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                  if (lbl) labelText = (lbl.textContent || '').trim();
                } catch (_) {}
              }
              if (!labelText && el.closest) {
                const wrapLbl = el.closest('label');
                if (wrapLbl) labelText = (wrapLbl.textContent || '').trim();
              }

              let labelledByText = '';
              const labelledBy = (el.getAttribute('aria-labelledby') || '').trim();
              if (labelledBy && rootNode && typeof rootNode.querySelector === 'function') {
                labelledByText = labelledBy.split(/\\s+/).map((id) => {
                  try {
                    const ref = rootNode.querySelector('#' + CSS.escape(id));
                    return ref ? (ref.textContent || '').trim() : '';
                  } catch (_) { return ''; }
                }).filter(Boolean).join(' ');
              }

              const rawText = (el.innerText || el.textContent || '').replace(/\\s+/g, ' ').trim();
              const ariaLabel = (el.getAttribute('aria-label') || '').trim();
              const placeholder = (el.getAttribute('placeholder') || '').trim();
              const alt = (el.getAttribute('alt') || '').trim();
              const title = (el.getAttribute('title') || '').trim();
              const accessibleName = ariaLabel || labelledByText || labelText || alt || rawText || title || '';

              const rect = el.getBoundingClientRect();
              const style = window.getComputedStyle ? window.getComputedStyle(el) : null;
              const visible = rect.width > 0 && rect.height > 0 && (!style || (style.visibility !== 'hidden' && style.display !== 'none'));
              const tag = el.tagName.toLowerCase();
              const inputType = (el.getAttribute('type') || '').toLowerCase();
              const interactive = ['a', 'button', 'input', 'select', 'textarea', 'option'].includes(tag) ||
                Boolean(el.getAttribute('role')) || el.isContentEditable;
              const editable = (['input', 'textarea'].includes(tag) && !el.readOnly && !el.disabled) || Boolean(el.isContentEditable);

              const ancestors = [];
              const shadowHosts = [];
              const visited = new Set();
              let nodesInspected = 1;
              let curr = el;
              let depth = 0;

              while (curr && depth < MAX_DEPTH) {
                let next = curr.parentElement;
                if (!next && curr.parentNode && curr.parentNode.nodeType === 11 && curr.parentNode.host) {
                  const host = curr.parentNode.host;
                  if (!visited.has(host)) {
                    visited.add(host);
                    const hTid = findTestId(host);
                    shadowHosts.unshift({
                      tagName: host.tagName.toLowerCase(),
                      id: host.id || '',
                      testId: hTid.val,
                      role: (host.getAttribute('role') || '').toLowerCase(),
                      classes: typeof host.className === 'string' ? host.className.trim().split(/\\s+/).filter(Boolean) : []
                    });
                  }
                  next = host;
                }
                if (!next || next === el.ownerDocument.documentElement) break;
                nodesInspected++;
                depth++;
                const aTid = findTestId(next);
                ancestors.unshift({
                  tagName: next.tagName.toLowerCase(),
                  id: next.id || '',
                  testId: aTid.val,
                  role: (next.getAttribute('role') || '').toLowerCase(),
                  classes: typeof next.className === 'string' ? next.className.trim().split(/\\s+/).filter(Boolean) : [],
                  approvedAttributes: readApproved(next)
                });
                curr = next;
              }

              const elTid = findTestId(el);
              let inIframe = false;
              try { inIframe = window.self !== window.top; } catch (_) { inIframe = true; }

              return {
                detached: false,
                tagName: tag,
                inputType,
                id: el.id || '',
                name: el.getAttribute('name') || '',
                href: el.getAttribute('href') || '',
                autocomplete: el.getAttribute('autocomplete') || '',
                testId: elTid.val,
                testIdAttr: elTid.attr,
                approvedAttributes: readApproved(el),
                role: inferImplicitRole(el),
                accessibleName,
                labelText,
                placeholder,
                alt,
                title,
                textPreview: rawText,
                classes: typeof el.className === 'string' ? el.className.trim().split(/\\s+/).filter(Boolean) : [],
                domDepth: depth,
                siblingCount: el.parentElement ? el.parentElement.children.length : 1,
                visible,
                enabled: !el.disabled,
                interactive,
                editable,
                insideShadowRoot: shadowHosts.length > 0,
                shadowHosts,
                ancestors,
                inIframe,
                locationHref: window.location ? window.location.href : '',
                nodesInspected
              };
            }
            """;

    public record ExtractionResult(
            ElementFingerprint fingerprint,
            int nodesInspected,
            long durationMs,
            int serializedBytes
    ) {}

    public ExtractionResult extract(ResolvedLocator resolvedLocator) {
        if (resolvedLocator == null || resolvedLocator.getLocator() == null) {
            throw new IllegalArgumentException("ResolvedLocator and its Playwright Locator must be non-null");
        }
        TestObject obj = resolvedLocator.getTestObject();
        String objectId = obj != null ? obj.getId() : null;
        int frameLevel = resolvedLocator.getFrameLevel();
        List<Map<String, String>> frameAttrs = extractFrameIdentityAttributes(obj);
        return extract(resolvedLocator.getLocator(), objectId, frameLevel, frameAttrs);
    }

    public ExtractionResult extract(Locator locator, String objectId) {
        return extract(locator, objectId, 0, List.of());
    }

    @SuppressWarnings("unchecked")
    public ExtractionResult extract(
            Locator locator,
            String objectId,
            int frameDepth,
            List<Map<String, String>> frameIdentityAttributes
    ) {
        if (locator == null) {
            throw new IllegalArgumentException("Playwright Locator must be non-null");
        }
        long startNs = System.nanoTime();
        Object rawObj = locator.evaluate(EXTRACTION_SCRIPT);
        if (!(rawObj instanceof Map<?, ?> rawMap)) {
            throw new IllegalStateException("Unexpected DOM extraction payload");
        }
        Map<String, Object> raw = (Map<String, Object>) rawMap;
        if (Boolean.TRUE.equals(raw.get("detached"))) {
            throw new IllegalStateException("Target element is detached from DOM");
        }

        ElementFingerprint fp = buildSanitizedFingerprint(raw, objectId, frameDepth, frameIdentityAttributes);
        ElementFingerprint bounded = FingerprintSizeLimiter.enforceLimit(fp);
        int serializedBytes = FingerprintSizeLimiter.serialize(bounded).length;
        long durationMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        int nodesInspected = toInt(raw.get("nodesInspected"), 1);

        return new ExtractionResult(bounded, nodesInspected, durationMs, serializedBytes);
    }

    public Optional<ExtractionResult> extractSafely(Locator locator, String objectId) {
        try {
            return Optional.of(extract(locator, objectId));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private ElementFingerprint buildSanitizedFingerprint(
            Map<String, Object> raw,
            String objectId,
            int frameDepth,
            List<Map<String, String>> frameIdentityAttributes
    ) {
        String tagName = str(raw.get("tagName")).toLowerCase(Locale.ROOT);
        String inputType = emptyToNull(str(raw.get("inputType")).toLowerCase(Locale.ROOT));
        String id = emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("id")), 80));
        String name = emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("name")), 80));
        String href = emptyToNull(FingerprintPrivacyFilter.sanitizeUrl(str(raw.get("href"))));
        String autocomplete = str(raw.get("autocomplete"));
        String ariaLabelRaw = raw.get("approvedAttributes") instanceof Map<?, ?> m
                ? str(m.get("aria-label"))
                : "";
        String placeholderRaw = str(raw.get("placeholder"));

        boolean sensitive = FingerprintPrivacyFilter.isSensitiveElement(
                tagName, inputType, autocomplete, name, id, ariaLabelRaw, placeholderRaw);

        Map<String, String> rawAttrs = toStringMap(raw.get("approvedAttributes"));
        Map<String, String> approvedAttrs = FingerprintPrivacyFilter.filterApprovedAttributes(rawAttrs, sensitive);

        String testId = emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("testId")), 80));
        String testIdAttr = testId != null ? emptyToNull(str(raw.get("testIdAttr"))) : null;

        ElementFingerprint.IdentityAttributes identity = new ElementFingerprint.IdentityAttributes(
                testId, testIdAttr, id, name, href, approvedAttrs);

        String role = emptyToNull(str(raw.get("role")));
        String accessibleName = sensitive ? "[MASKED]" : emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("accessibleName"))));
        String labelText = sensitive ? "[MASKED]" : emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("labelText"))));
        String placeholder = sensitive ? "[MASKED]" : emptyToNull(FingerprintPrivacyFilter.redactText(placeholderRaw));
        String alt = emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("alt"))));
        String title = sensitive ? "[MASKED]" : emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("title"))));
        String textPreview = sensitive ? "[MASKED]" : emptyToNull(FingerprintPrivacyFilter.redactText(str(raw.get("textPreview"))));

        ElementFingerprint.SemanticAttributes semantic = new ElementFingerprint.SemanticAttributes(
                role, accessibleName, labelText, placeholder, alt, title, textPreview);

        List<String> stableClasses = FingerprintPrivacyFilter.filterStableClasses(
                toStringList(raw.get("classes")), MAX_CLASSES_PER_NODE);

        List<ElementFingerprint.AncestorNode> ancestorChain = new ArrayList<>();
        Object rawAncestors = raw.get("ancestors");
        if (rawAncestors instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> aMap) {
                    Map<String, Object> am = (Map<String, Object>) aMap;
                    Map<String, String> ancAttrs = FingerprintPrivacyFilter.filterApprovedAttributes(
                            toStringMap(am.get("approvedAttributes")), false);
                    ancestorChain.add(new ElementFingerprint.AncestorNode(
                            str(am.get("tagName")),
                            emptyToNull(FingerprintPrivacyFilter.redactText(str(am.get("id")), 80)),
                            emptyToNull(FingerprintPrivacyFilter.redactText(str(am.get("testId")), 80)),
                            emptyToNull(str(am.get("role"))),
                            FingerprintPrivacyFilter.filterStableClasses(toStringList(am.get("classes")), MAX_CLASSES_PER_NODE),
                            ancAttrs
                    ));
                }
            }
        }

        ElementFingerprint.StructuralContext structural = new ElementFingerprint.StructuralContext(
                stableClasses,
                toInt(raw.get("domDepth"), ancestorChain.size()),
                toInt(raw.get("siblingCount"), 1),
                Collections.unmodifiableList(ancestorChain)
        );

        ElementFingerprint.ElementState state = new ElementFingerprint.ElementState(
                Boolean.TRUE.equals(raw.get("visible")),
                Boolean.TRUE.equals(raw.get("enabled")),
                Boolean.TRUE.equals(raw.get("interactive")),
                Boolean.TRUE.equals(raw.get("editable")),
                sensitive
        );

        boolean inIframe = Boolean.TRUE.equals(raw.get("inIframe")) || frameDepth > 0;
        String sanitizedUrl = FingerprintPrivacyFilter.sanitizeUrl(str(raw.get("locationHref")));
        ElementFingerprint.FrameContext frameContext = new ElementFingerprint.FrameContext(
                inIframe,
                frameDepth,
                sanitizedUrl,
                frameIdentityAttributes != null ? frameIdentityAttributes : List.of()
        );

        List<ElementFingerprint.ShadowHostNode> shadowHosts = new ArrayList<>();
        Object rawHosts = raw.get("shadowHosts");
        if (rawHosts instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> hMap) {
                    Map<String, Object> hm = (Map<String, Object>) hMap;
                    shadowHosts.add(new ElementFingerprint.ShadowHostNode(
                            str(hm.get("tagName")),
                            emptyToNull(FingerprintPrivacyFilter.redactText(str(hm.get("id")), 80)),
                            emptyToNull(FingerprintPrivacyFilter.redactText(str(hm.get("testId")), 80)),
                            emptyToNull(str(hm.get("role"))),
                            FingerprintPrivacyFilter.filterStableClasses(toStringList(hm.get("classes")), MAX_CLASSES_PER_NODE)
                    ));
                }
            }
        }

        ElementFingerprint.ShadowContext shadowContext = new ElementFingerprint.ShadowContext(
                Boolean.TRUE.equals(raw.get("insideShadowRoot")) || !shadowHosts.isEmpty(),
                shadowHosts.size(),
                Collections.unmodifiableList(shadowHosts)
        );

        return new ElementFingerprint(
                ElementFingerprint.SCHEMA_VERSION_1_0,
                objectId,
                Instant.now().toString(),
                tagName,
                inputType,
                identity,
                semantic,
                structural,
                state,
                frameContext,
                shadowContext,
                false,
                null
        );
    }

    private static List<Map<String, String>> extractFrameIdentityAttributes(TestObject obj) {
        if (obj == null || obj.getFrameAncestry() == null || obj.getFrameAncestry().isEmpty()) {
            return List.of();
        }
        List<Map<String, String>> list = new ArrayList<>();
        for (FrameAncestryEntry entry : obj.getFrameAncestry()) {
            Map<String, String> frameMeta = new LinkedHashMap<>();
            frameMeta.put("level", String.valueOf(entry.getLevel()));
            if (entry.getFrameName() != null && !entry.getFrameName().isBlank()) {
                frameMeta.put("frameName", FingerprintPrivacyFilter.redactText(entry.getFrameName(), 80));
            }
            if (entry.getLocators() != null && !entry.getLocators().isEmpty()) {
                TestObjectLocator primary = entry.getLocators().get(0);
                frameMeta.put("strategy", primary.getStrategy() != null ? primary.getStrategy().name() : "");
                frameMeta.put("locator", FingerprintPrivacyFilter.redactText(primary.getValue(), 120));
            }
            list.add(Collections.unmodifiableMap(frameMeta));
        }
        return Collections.unmodifiableList(list);
    }

    private static String str(Object o) {
        return o != null ? String.valueOf(o) : "";
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        return def;
    }

    private static List<String> toStringList(Object o) {
        if (!(o instanceof List<?> list)) return List.of();
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item != null) out.add(String.valueOf(item));
        }
        return out;
    }

    private static Map<String, String> toStringMap(Object o) {
        if (!(o instanceof Map<?, ?> m)) return Collections.emptyMap();
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
        }
        return out;
    }
}
