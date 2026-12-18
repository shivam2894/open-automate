package com.openautomate.service.execution.healing;

import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.SelectorEscapeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bounded Playwright Java 1.49.0 candidate extractor for Self-Healing DOM rediscovery (Phase 5C).
 * Evaluates inside accessible same-origin frames and pierces open ShadowRoots safely without
 * loading full HTML into Jsoup (closed ShadowRoots remain inaccessible and fail safely).
 */
public class PlaywrightCandidateExtractor {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightCandidateExtractor.class);

    public static final int DEFAULT_MAX_CANDIDATES = 100;
    public static final int MAX_VISITED_ELEMENTS = 1500;

    private static final String JS_EXTRACT_FRAME_CANDIDATES = """
            (opts) => {
              const maxCandidates = (opts && opts.maxCandidates) || 100;
              const maxVisited = (opts && opts.maxVisited) || 1500;
              const targetTag = opts && opts.targetTag ? String(opts.targetTag).toLowerCase() : '';
              const SKIP_TAGS = new Set(['script', 'style', 'noscript', 'meta', 'link', 'head', 'br', 'hr']);
              const INTERACTIVE_TAGS = new Set(['button', 'a', 'input', 'select', 'textarea', 'label', 'summary', 'details', 'option']);
              const APPROVED_ATTRS = [
                'role', 'aria-label', 'aria-labelledby', 'type', 'name',
                'for', 'alt', 'title', 'placeholder', 'href',
                'data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id'
              ];

              const cssEscape = (s) => {
                if (typeof CSS !== 'undefined' && typeof CSS.escape === 'function') {
                  return CSS.escape(String(s));
                }
                return String(s).replace(/([^a-zA-Z0-9_-])/g, '\\\\$1');
              };

              const isVisible = (el) => {
                try {
                  const style = window.getComputedStyle(el);
                  if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') === 0) {
                    return false;
                  }
                  const rect = el.getBoundingClientRect();
                  return rect.width > 0 && rect.height > 0;
                } catch (e) {
                  return false;
                }
              };

              const isEditable = (el) => {
                const tag = el.tagName ? el.tagName.toLowerCase() : '';
                if (el.isContentEditable) return true;
                if (tag === 'textarea') return !el.disabled && !el.readOnly;
                if (tag === 'input') {
                  const t = (el.getAttribute('type') || 'text').toLowerCase();
                  return !['button', 'submit', 'reset', 'checkbox', 'radio', 'file', 'hidden', 'image'].includes(t)
                    && !el.disabled && !el.readOnly;
                }
                return false;
              };

              const computeLabelText = (el) => {
                if (el.labels && el.labels.length > 0) {
                  return Array.from(el.labels).map(l => (l.innerText || l.textContent || '').trim()).filter(Boolean).join(' ');
                }
                const root = el.getRootNode();
                if (el.id && root && root.querySelector) {
                  try {
                    const lbl = root.querySelector('label[for="' + cssEscape(el.id) + '"]');
                    if (lbl) return (lbl.innerText || lbl.textContent || '').trim();
                  } catch (e) {}
                }
                const closestLabel = el.closest ? el.closest('label') : null;
                return closestLabel ? (closestLabel.innerText || closestLabel.textContent || '').trim() : '';
              };

              const computeAccessibleName = (el, labelText) => {
                const ariaLabel = el.getAttribute('aria-label');
                if (ariaLabel && ariaLabel.trim()) return ariaLabel.trim();
                const labelledBy = el.getAttribute('aria-labelledby');
                if (labelledBy) {
                  const root = el.getRootNode();
                  const parts = labelledBy.trim().split(/\\s+/).map(id => {
                    const ref = root && root.getElementById ? root.getElementById(id) : document.getElementById(id);
                    return ref ? (ref.innerText || ref.textContent || '').trim() : '';
                  }).filter(Boolean);
                  if (parts.length > 0) return parts.join(' ');
                }
                if (labelText) return labelText;
                const alt = el.getAttribute('alt');
                if (alt && alt.trim()) return alt.trim();
                const title = el.getAttribute('title');
                if (title && title.trim()) return title.trim();
                const text = (el.innerText || el.textContent || '').trim();
                if (text) return text;
                const val = el.getAttribute('value');
                return val ? val.trim() : '';
              };

              const extractTestId = (el) => {
                for (const attr of ['data-testid', 'data-test-id', 'data-test', 'data-qa', 'data-cy', 'data-automation-id']) {
                  const v = el.getAttribute(attr);
                  if (v && v.trim()) return { attr, val: v.trim() };
                }
                return { attr: null, val: null };
              };

              const buildLocalCssSelector = (el, rootNode) => {
                if (el.id && el.id.trim()) {
                  const idSel = '#' + cssEscape(el.id.trim());
                  try {
                    if (rootNode.querySelectorAll(idSel).length === 1) return idSel;
                  } catch (e) {}
                }
                const tid = extractTestId(el);
                if (tid.attr && tid.val) {
                  const attrSel = '[' + tid.attr + '="' + tid.val.replace(/"/g, '\\\\"') + '"]';
                  try {
                    if (rootNode.querySelectorAll(attrSel).length === 1) return attrSel;
                  } catch (e) {}
                }
                const parts = [];
                let cur = el;
                while (cur && cur.nodeType === 1 && cur !== rootNode) {
                  const tag = cur.tagName.toLowerCase();
                  if (cur.id && cur.id.trim()) {
                    parts.unshift('#' + cssEscape(cur.id.trim()));
                    break;
                  }
                  let idx = 1;
                  let sib = cur.previousElementSibling;
                  while (sib) {
                    if (sib.tagName === cur.tagName) idx++;
                    sib = sib.previousElementSibling;
                  }
                  const hasSameTagSib = (() => {
                    let s = cur.parentElement ? cur.parentElement.firstElementChild : null;
                    let c = 0;
                    while (s) {
                      if (s.tagName === cur.tagName) c++;
                      if (c > 1) return true;
                      s = s.nextElementSibling;
                    }
                    return false;
                  })();
                  parts.unshift(hasSameTagSib ? (tag + ':nth-of-type(' + idx + ')') : tag);
                  cur = cur.parentElement;
                }
                return parts.join(' > ') || (el.tagName ? el.tagName.toLowerCase() : '*');
              };

              const buildHostPiercingCss = (el, hostElements) => {
                const segs = [];
                for (let i = 0; i < hostElements.length; i++) {
                  const h = hostElements[i];
                  const hRoot = h.getRootNode();
                  segs.push(buildLocalCssSelector(h, hRoot && hRoot.querySelectorAll ? hRoot : document));
                }
                const elRoot = el.getRootNode();
                segs.push(buildLocalCssSelector(el, elRoot && elRoot.querySelectorAll ? elRoot : document));
                return segs.join(' ');
              };

              const buildAncestors = (el) => {
                const chain = [];
                let cur = el.parentElement;
                let depth = 0;
                while (cur && cur.nodeType === 1 && depth < 6) {
                  const tid = extractTestId(cur);
                  const attrs = {};
                  for (const a of APPROVED_ATTRS) {
                    const v = cur.getAttribute(a);
                    if (v && v.trim()) attrs[a] = v.trim();
                  }
                  chain.unshift({
                    tagName: cur.tagName.toLowerCase(),
                    id: cur.id || null,
                    testId: tid.val,
                    role: cur.getAttribute('role') || null,
                    classes: Array.from(cur.classList || []),
                    approvedAttributes: attrs
                  });
                  cur = cur.parentElement;
                  depth++;
                }
                return chain;
              };

              const isRelevantCandidate = (el) => {
                const tag = el.tagName ? el.tagName.toLowerCase() : '';
                if (SKIP_TAGS.has(tag)) return false;
                if (INTERACTIVE_TAGS.has(tag)) return true;
                if (targetTag && tag === targetTag) return true;
                if (el.getAttribute('role') || el.hasAttribute('onclick') || el.isContentEditable) return true;
                const ti = el.getAttribute('tabindex');
                if (ti !== null && ti !== '-1') return true;
                if (extractTestId(el).val) return true;
                return false;
              };

              const candidates = [];
              let visited = 0;
              let truncated = false;

              const queue = [{ root: document, hosts: [] }];
              while (queue.length > 0 && candidates.length < maxCandidates && visited < maxVisited) {
                const { root, hosts } = queue.shift();
                const container = root.body || root;
                if (!container || !container.querySelectorAll) continue;
                const allEls = container.querySelectorAll('*');
                for (let i = 0; i < allEls.length; i++) {
                  if (visited >= maxVisited || candidates.length >= maxCandidates) {
                    truncated = true;
                    break;
                  }
                  const el = allEls[i];
                  visited++;
                  const tag = el.tagName ? el.tagName.toLowerCase() : '';
                  if (SKIP_TAGS.has(tag)) continue;

                  if (el.shadowRoot) {
                    queue.push({ root: el.shadowRoot, hosts: [...hosts, el] });
                  }

                  if (!isRelevantCandidate(el)) continue;

                  const labelText = computeLabelText(el);
                  const accName = computeAccessibleName(el, labelText);
                  const tid = extractTestId(el);
                  const stableAttrs = {};
                  for (const a of APPROVED_ATTRS) {
                    const v = el.getAttribute(a);
                    if (v && v.trim()) stableAttrs[a] = v.trim();
                  }

                  const hostChain = hosts.map(h => {
                    const hTid = extractTestId(h);
                    return {
                      tagName: h.tagName ? h.tagName.toLowerCase() : 'div',
                      id: h.id || null,
                      testId: hTid.val,
                      role: h.getAttribute('role') || null,
                      classes: Array.from(h.classList || [])
                    };
                  });

                  const cssSelector = buildHostPiercingCss(el, hosts);
                  const role = el.getAttribute('role') || (tag === 'button' ? 'button' : (tag === 'a' && el.hasAttribute('href') ? 'link' : null));
                  const inputType = tag === 'input' ? (el.getAttribute('type') || 'text').toLowerCase() : null;
                  const interactive = INTERACTIVE_TAGS.has(tag) || !!role || el.hasAttribute('onclick') || el.isContentEditable;

                  let domDepth = 0;
                  let p = el.parentElement;
                  while (p) { domDepth++; p = p.parentElement; }

                  candidates.push({
                    tagName: tag,
                    inputType: inputType,
                    autocomplete: el.getAttribute('autocomplete') || null,
                    testId: tid.val,
                    testIdAttr: tid.attr,
                    id: el.id || null,
                    name: el.getAttribute('name') || null,
                    href: el.getAttribute('href') || null,
                    stableAttributes: stableAttrs,
                    role: role,
                    accessibleName: accName || null,
                    labelText: labelText || null,
                    placeholder: el.getAttribute('placeholder') || null,
                    alt: el.getAttribute('alt') || null,
                    title: el.getAttribute('title') || null,
                    textPreview: (el.innerText || el.textContent || '').trim(),
                    classes: Array.from(el.classList || []),
                    domDepth: domDepth,
                    siblingCount: el.parentElement ? el.parentElement.children.length : 1,
                    ancestorChain: buildAncestors(el),
                    visible: isVisible(el),
                    enabled: !el.disabled && el.getAttribute('aria-disabled') !== 'true',
                    interactive: interactive,
                    editable: isEditable(el),
                    insideShadowRoot: hosts.length > 0,
                    shadowDepth: hosts.length,
                    shadowHostChain: hostChain,
                    cssSelector: cssSelector
                  });
                }
              }

              return {
                candidates,
                visited,
                truncated
              };
            }
            """;

    public record ExtractedCandidate(
            ElementFingerprint fingerprint,
            LocatorStrategy proposedStrategy,
            String proposedValue,
            Frame frame,
            Locator resolvedLocator
    ) {}

    public record ExtractionOutput(
            List<ExtractedCandidate> candidates,
            int nodesInspected,
            long durationMs,
            boolean truncated
    ) {}

    /**
     * Extracts bounded DOM candidates across accessible frames and open ShadowRoots.
     */
    public ExtractionOutput extractCandidates(
            Page page,
            ElementFingerprint reference,
            int maxCandidates
    ) {
        long startNanos = System.nanoTime();
        int cap = maxCandidates > 0 ? Math.min(maxCandidates, DEFAULT_MAX_CANDIDATES) : DEFAULT_MAX_CANDIDATES;

        List<ExtractedCandidate> all = new ArrayList<>();
        int totalInspected = 0;
        boolean anyTruncated = false;

        if (page == null) {
            return new ExtractionOutput(List.of(), 0, 0L, false);
        }

        List<FrameDescriptor> frames = collectAccessibleFrames(page);
        String targetTag = reference != null && reference.tagName() != null ? reference.tagName() : "";

        for (FrameDescriptor fd : frames) {
            if (all.size() >= cap) {
                anyTruncated = true;
                break;
            }
            if (fd.frame().isDetached()) {
                continue;
            }
            int remaining = cap - all.size();
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> rawResult = (Map<String, Object>) fd.frame().evaluate(
                        JS_EXTRACT_FRAME_CANDIDATES,
                        Map.of(
                                "maxCandidates", remaining,
                                "maxVisited", MAX_VISITED_ELEMENTS,
                                "targetTag", targetTag
                        )
                );
                if (rawResult == null) {
                    continue;
                }
                totalInspected += asInt(rawResult.get("visited"), 0);
                if (Boolean.TRUE.equals(rawResult.get("truncated"))) {
                    anyTruncated = true;
                }
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rawList = (List<Map<String, Object>>) rawResult.get("candidates");
                if (rawList == null) {
                    continue;
                }
                for (Map<String, Object> raw : rawList) {
                    ExtractedCandidate candidate = buildCandidate(fd, raw, reference != null ? reference.objectId() : null);
                    if (candidate != null) {
                        all.add(candidate);
                    }
                }
            } catch (Exception ex) {
                log.debug("Skipping frame during candidate extraction (depth={}, url={}): {}",
                        fd.frameDepth(), FingerprintPrivacyFilter.sanitizeUrl(fd.frame().url()), ex.getMessage());
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new ExtractionOutput(List.copyOf(all), totalInspected, elapsedMs, anyTruncated);
    }

    private ExtractedCandidate buildCandidate(
            FrameDescriptor fd,
            Map<String, Object> raw,
            String objectId
    ) {
        String tagName = asString(raw.get("tagName"));
        if (tagName == null || tagName.isBlank()) {
            return null;
        }
        String inputType = asString(raw.get("inputType"));
        String autocomplete = asString(raw.get("autocomplete"));
        String id = asString(raw.get("id"));
        String name = asString(raw.get("name"));
        String href = FingerprintPrivacyFilter.sanitizeUrl(asString(raw.get("href")));
        String testId = asString(raw.get("testId"));
        String testIdAttr = asString(raw.get("testIdAttr"));
        String role = asString(raw.get("role"));
        String accName = asString(raw.get("accessibleName"));
        String labelText = asString(raw.get("labelText"));
        String placeholder = asString(raw.get("placeholder"));
        String alt = asString(raw.get("alt"));
        String title = asString(raw.get("title"));
        String textPreview = asString(raw.get("textPreview"));

        boolean sensitive = FingerprintPrivacyFilter.isSensitiveElement(
                tagName, inputType, autocomplete, name, id, accName, placeholder
        );

        Map<String, String> stableAttrs = filterAttrs(raw.get("stableAttributes"), sensitive);
        List<String> stableClasses = FingerprintPrivacyFilter.filterStableClasses(asStringList(raw.get("classes")), 12);

        List<ElementFingerprint.AncestorNode> ancestors = buildAncestors(raw.get("ancestorChain"));
        List<ElementFingerprint.ShadowHostNode> shadowHosts = buildShadowHosts(raw.get("shadowHostChain"));
        boolean insideShadow = Boolean.TRUE.equals(raw.get("insideShadowRoot"));
        int shadowDepth = asInt(raw.get("shadowDepth"), 0);

        ElementFingerprint fp = new ElementFingerprint(
                ElementFingerprint.SCHEMA_VERSION_1_0,
                objectId,
                Instant.now().toString(),
                tagName.toLowerCase(Locale.ROOT),
                inputType,
                new ElementFingerprint.IdentityAttributes(
                        testId,
                        testIdAttr,
                        id,
                        name,
                        href,
                        stableAttrs
                ),
                new ElementFingerprint.SemanticAttributes(
                        role,
                        sensitive ? null : FingerprintPrivacyFilter.redactText(accName),
                        sensitive ? null : FingerprintPrivacyFilter.redactText(labelText),
                        sensitive ? null : FingerprintPrivacyFilter.redactText(placeholder),
                        sensitive ? null : FingerprintPrivacyFilter.redactText(alt),
                        sensitive ? null : FingerprintPrivacyFilter.redactText(title),
                        sensitive ? "[SENSITIVE_REDACTED]" : FingerprintPrivacyFilter.redactText(textPreview)
                ),
                new ElementFingerprint.StructuralContext(
                        stableClasses,
                        asInt(raw.get("domDepth"), 0),
                        asInt(raw.get("siblingCount"), 1),
                        ancestors
                ),
                new ElementFingerprint.ElementState(
                        Boolean.TRUE.equals(raw.get("visible")),
                        Boolean.TRUE.equals(raw.get("enabled")),
                        Boolean.TRUE.equals(raw.get("interactive")),
                        Boolean.TRUE.equals(raw.get("editable")),
                        sensitive
                ),
                new ElementFingerprint.FrameContext(
                        fd.frameDepth() > 0,
                        fd.frameDepth(),
                        FingerprintPrivacyFilter.sanitizeUrl(fd.frame().url()),
                        fd.frameIdentityAttributes()
                ),
                new ElementFingerprint.ShadowContext(
                        insideShadow,
                        shadowDepth,
                        shadowHosts
                ),
                false,
                null
        );

        String cssSelector = asString(raw.get("cssSelector"));
        LocatorStrategy proposedStrategy = LocatorStrategy.CSS;
        String proposedValue = cssSelector != null && !cssSelector.isBlank() ? cssSelector : tagName;

        if (testId != null && !testId.isBlank()
                && ("data-testid".equals(testIdAttr) || "data-test".equals(testIdAttr) || "data-test-id".equals(testIdAttr))) {
            // Verify TEST_ID is unique in this frame before proposing it
            String testIdCss = String.format("[%s='%s']", testIdAttr, SelectorEscapeUtils.escapeCssString(testId));
            try {
                if (fd.frame().locator(testIdCss).count() == 1) {
                    proposedStrategy = LocatorStrategy.TEST_ID;
                    proposedValue = testId;
                }
            } catch (Exception ignored) {}
        }

        Locator resolvedLocator = createLocatorForFrame(fd, proposedStrategy, proposedValue, cssSelector);
        return new ExtractedCandidate(fp, proposedStrategy, proposedValue, fd.frame(), resolvedLocator);
    }

    private Locator createLocatorForFrame(
            FrameDescriptor fd,
            LocatorStrategy strategy,
            String value,
            String fallbackCss
    ) {
        String selector = switch (strategy) {
            case TEST_ID -> {
                String esc = SelectorEscapeUtils.escapeCssString(value);
                yield String.format("[data-testid='%s'], [data-test='%s'], [data-test-id='%s']", esc, esc, esc);
            }
            case ROLE -> "role=" + value;
            default -> (value != null && !value.isBlank()) ? value : fallbackCss;
        };
        if (fd.frameDepth() == 0 || fd.frameLocator() == null) {
            return fd.frame().locator(selector);
        }
        return fd.frameLocator().locator(selector);
    }

    private record FrameDescriptor(
            Frame frame,
            FrameLocator frameLocator,
            int frameDepth,
            List<Map<String, String>> frameIdentityAttributes
    ) {}

    private List<FrameDescriptor> collectAccessibleFrames(Page page) {
        List<FrameDescriptor> out = new ArrayList<>();
        Frame main = page.mainFrame();
        out.add(new FrameDescriptor(main, null, 0, List.of()));
        collectChildFrames(page, main, null, 1, List.of(), out);
        return out;
    }

    private void collectChildFrames(
            Page page,
            Frame parentFrame,
            FrameLocator parentFrameLocator,
            int depth,
            List<Map<String, String>> parentAttrs,
            List<FrameDescriptor> out
    ) {
        if (depth > 5) {
            return;
        }
        for (Frame child : parentFrame.childFrames()) {
            if (child.isDetached()) {
                continue;
            }
            Map<String, String> frameAttrs = new LinkedHashMap<>();
            String frameSelector = null;
            try {
                ElementHandle handle = child.frameElement();
                if (handle != null) {
                    try {
                        @SuppressWarnings("unchecked")
                        Map<String, String> extracted = (Map<String, String>) handle.evaluate("""
                                el => {
                                  const res = {};
                                  for (const a of ['id', 'name', 'title', 'data-testid']) {
                                    const v = el.getAttribute(a);
                                    if (v && v.trim()) res[a] = v.trim();
                                  }
                                  return res;
                                }
                                """);
                        if (extracted != null) {
                            frameAttrs.putAll(extracted);
                        }
                    } finally {
                        try { handle.dispose(); } catch (Exception ignored) {}
                    }
                }
            } catch (Exception ignored) {}

            if (frameAttrs.containsKey("data-testid")) {
                frameSelector = "[data-testid='" + SelectorEscapeUtils.escapeCssString(frameAttrs.get("data-testid")) + "']";
            } else if (frameAttrs.containsKey("id")) {
                frameSelector = "#" + SelectorEscapeUtils.escapeCssString(frameAttrs.get("id"));
            } else if (frameAttrs.containsKey("name")) {
                frameSelector = "iframe[name='" + SelectorEscapeUtils.escapeCssString(frameAttrs.get("name")) + "']";
            } else if (frameAttrs.containsKey("title")) {
                frameSelector = "iframe[title='" + SelectorEscapeUtils.escapeCssString(frameAttrs.get("title")) + "']";
            } else if (child.name() != null && !child.name().isBlank()) {
                frameSelector = "iframe[name='" + SelectorEscapeUtils.escapeCssString(child.name()) + "']";
            } else {
                frameSelector = "iframe";
            }

            List<Map<String, String>> chainAttrs = new ArrayList<>(parentAttrs);
            chainAttrs.add(Map.copyOf(frameAttrs));

            FrameLocator fl = parentFrameLocator == null
                    ? page.frameLocator(frameSelector).first()
                    : parentFrameLocator.frameLocator(frameSelector).first();

            out.add(new FrameDescriptor(child, fl, depth, List.copyOf(chainAttrs)));
            collectChildFrames(page, child, fl, depth + 1, chainAttrs, out);
        }
    }

    @SuppressWarnings("unchecked")
    private List<ElementFingerprint.AncestorNode> buildAncestors(Object rawObj) {
        if (!(rawObj instanceof List<?> list)) {
            return List.of();
        }
        List<ElementFingerprint.AncestorNode> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            Map<String, String> attrs = filterAttrs(m.get("approvedAttributes"), false);
            out.add(new ElementFingerprint.AncestorNode(
                    asString(m.get("tagName")),
                    asString(m.get("id")),
                    asString(m.get("testId")),
                    asString(m.get("role")),
                    FingerprintPrivacyFilter.filterStableClasses(asStringList(m.get("classes")), 8),
                    attrs
            ));
        }
        return List.copyOf(out);
    }

    @SuppressWarnings("unchecked")
    private List<ElementFingerprint.ShadowHostNode> buildShadowHosts(Object rawObj) {
        if (!(rawObj instanceof List<?> list)) {
            return List.of();
        }
        List<ElementFingerprint.ShadowHostNode> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> m)) continue;
            out.add(new ElementFingerprint.ShadowHostNode(
                    asString(m.get("tagName")),
                    asString(m.get("id")),
                    asString(m.get("testId")),
                    asString(m.get("role")),
                    FingerprintPrivacyFilter.filterStableClasses(asStringList(m.get("classes")), 8)
            ));
        }
        return List.copyOf(out);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> filterAttrs(Object rawObj, boolean sensitive) {
        if (!(rawObj instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, String> raw = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                String k = String.valueOf(e.getKey());
                String v = String.valueOf(e.getValue());
                if (sensitive && ("placeholder".equals(k) || "aria-label".equals(k))) {
                    continue;
                }
                raw.put(k, v);
            }
        }
        return FingerprintPrivacyFilter.filterApprovedAttributes(raw, sensitive);
    }

    private static String asString(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static int asInt(Object o, int fallback) {
        if (o instanceof Number n) return n.intValue();
        return fallback;
    }

    private static List<String> asStringList(Object o) {
        if (!(o instanceof List<?> list)) return List.of();
        List<String> out = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item != null) out.add(String.valueOf(item));
        }
        return out;
    }
}
