package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Normative element capability detection engine for Phase 9 Advanced Element Support.
 * Inspects a live DOM element in a single atomic evaluation call, extracting tag, input type,
 * explicit/implicit ARIA roles, states, container contexts, and open/closed Shadow DOM roots.
 */
public final class ElementClassifier {

    private static final Logger log = LoggerFactory.getLogger(ElementClassifier.class);

    private static final String CLASSIFY_SCRIPT = """
            (el) => {
                if (!el || !(el instanceof Element)) {
                    return null;
                }

                const tagName = el.tagName ? el.tagName.toLowerCase() : '';
                const inputType = (el instanceof HTMLInputElement) ? (el.type || 'text').toLowerCase() : (el.getAttribute('type') || null);
                const isContentEditable = Boolean(el.isContentEditable || el.getAttribute('contenteditable') === 'true' || el.getAttribute('contenteditable') === '');
                const explicitRole = el.getAttribute('role') ? el.getAttribute('role').trim().toLowerCase() : null;

                let implicitRole = null;
                if (tagName === 'input') {
                    if (inputType === 'range') implicitRole = 'slider';
                    else if (inputType === 'checkbox') implicitRole = 'checkbox';
                    else if (inputType === 'radio') implicitRole = 'radio';
                    else if (inputType === 'button' || inputType === 'submit' || inputType === 'reset') implicitRole = 'button';
                    else implicitRole = 'textbox';
                } else if (tagName === 'select') {
                    implicitRole = (el.multiple || el.size > 1) ? 'listbox' : 'combobox';
                } else if (tagName === 'button') {
                    implicitRole = 'button';
                } else if (tagName === 'textarea') {
                    implicitRole = 'textbox';
                } else if (tagName === 'table') {
                    implicitRole = 'table';
                } else if (tagName === 'tr') {
                    implicitRole = 'row';
                } else if (tagName === 'td') {
                    implicitRole = 'cell';
                } else if (tagName === 'th') {
                    implicitRole = 'columnheader';
                } else if (isContentEditable) {
                    implicitRole = 'textbox';
                }

                const isReadonly = Boolean(el.readOnly || el.getAttribute('readonly') !== null || el.getAttribute('aria-readonly') === 'true');
                const isDisabled = Boolean(el.disabled || el.getAttribute('disabled') !== null || el.getAttribute('aria-disabled') === 'true');

                const ariaExpandedAttr = el.getAttribute('aria-expanded');
                const isAriaExpanded = ariaExpandedAttr !== null ? ariaExpandedAttr.toLowerCase() === 'true' : null;

                const ariaSelectedAttr = el.getAttribute('aria-selected');
                const isAriaSelected = ariaSelectedAttr !== null ? ariaSelectedAttr.toLowerCase() === 'true' : null;

                const ariaChecked = el.getAttribute('aria-checked');
                const ariaControls = el.getAttribute('aria-controls');
                const ariaHasPopup = el.getAttribute('aria-haspopup');
                const ariaActiveDescendant = el.getAttribute('aria-activedescendant');

                let sliderMin = null;
                let sliderMax = null;
                let sliderValueNow = null;
                let sliderOrientation = el.getAttribute('aria-orientation');
                if (explicitRole === 'slider' || implicitRole === 'slider') {
                    if (el instanceof HTMLInputElement && el.type === 'range') {
                        sliderMin = el.min !== '' ? parseFloat(el.min) : 0;
                        sliderMax = el.max !== '' ? parseFloat(el.max) : 100;
                        sliderValueNow = el.value !== '' ? parseFloat(el.value) : 0;
                    } else {
                        const minAttr = el.getAttribute('aria-valuemin');
                        const maxAttr = el.getAttribute('aria-valuemax');
                        const nowAttr = el.getAttribute('aria-valuenow');
                        sliderMin = minAttr !== null && minAttr !== '' ? parseFloat(minAttr) : null;
                        sliderMax = maxAttr !== null && maxAttr !== '' ? parseFloat(maxAttr) : null;
                        sliderValueNow = nowAttr !== null && nowAttr !== '' ? parseFloat(nowAttr) : null;
                    }
                }

                const effectiveRole = explicitRole || implicitRole || '';
                const isTree = effectiveRole === 'tree';
                const isTreeItem = effectiveRole === 'treeitem';
                const isGrid = effectiveRole === 'grid' || effectiveRole === 'table';
                const isGridRow = effectiveRole === 'row';
                const isGridCell = effectiveRole === 'gridcell' || effectiveRole === 'cell' || effectiveRole === 'columnheader';
                const isListbox = effectiveRole === 'listbox';
                const isOption = effectiveRole === 'option';

                let isInsideShadowRoot = false;
                let shadowHostTagName = null;
                let shadowHostId = null;
                let shadowRootMode = null;
                let isShadowHost = false;
                let hostShadowRootMode = null;

                try {
                    // Check if element is inside a shadow root
                    const rootNode = el.getRootNode ? el.getRootNode() : null;
                    if (rootNode && rootNode instanceof ShadowRoot) {
                        isInsideShadowRoot = true;
                        shadowRootMode = rootNode.mode || 'open';
                        if (rootNode.host) {
                            shadowHostTagName = rootNode.host.tagName ? rootNode.host.tagName.toLowerCase() : null;
                            shadowHostId = rootNode.host.id || null;
                        }
                    }

                    // Check if element is itself a shadow host
                    if (el.shadowRoot) {
                        isShadowHost = true;
                        hostShadowRootMode = el.shadowRoot.mode || 'open';
                    } else if (window.__oaClosedShadowHosts && window.__oaClosedShadowHosts.has(el)) {
                        // Reliable provenance: element was recorded at attachShadow({ mode: 'closed' }) time
                        isShadowHost = true;
                        hostShadowRootMode = 'closed';
                    } else if (el.hasAttribute && (el.hasAttribute('data-oa-closed-shadow') || el.getAttribute('data-shadow-mode') === 'closed')) {
                        // Reliable attribute provenance
                        isShadowHost = true;
                        hostShadowRootMode = 'closed';
                    }
                    // Crucial: If el.shadowRoot is null and no reliable provenance exists,
                    // we do NOT report closed shadow root (hostShadowRootMode remains null).
                } catch (ignored) {}

                let isInsideIframe = false;
                let frameName = null;
                let frameUrl = null;
                try {
                    isInsideIframe = window.self !== window.top;
                    frameName = window.name || null;
                    frameUrl = window.location.href || null;
                } catch (ignored) {
                    isInsideIframe = true;
                }

                return {
                    tagName,
                    inputType,
                    isContentEditable,
                    explicitRole,
                    implicitRole,
                    isReadonly,
                    isDisabled,
                    isAriaExpanded,
                    isAriaSelected,
                    ariaChecked,
                    ariaControls,
                    ariaHasPopup,
                    ariaActiveDescendant,
                    sliderMin,
                    sliderMax,
                    sliderValueNow,
                    sliderOrientation,
                    isTree,
                    isTreeItem,
                    isGrid,
                    isGridRow,
                    isGridCell,
                    isListbox,
                    isOption,
                    isInsideShadowRoot,
                    shadowHostTagName,
                    shadowHostId,
                    shadowRootMode,
                    isShadowHost,
                    hostShadowRootMode,
                    isInsideIframe,
                    frameName,
                    frameUrl
                };
            }
            """;

    private ElementClassifier() {
    }

    /**
     * Inspects and classifies the live element matched by the given locator.
     * Returns null safely if the locator matches 0 elements or is detached.
     */
    public static ElementClassification classify(Locator locator) {
        if (locator == null) {
            return null;
        }
        try {
            if (locator.count() == 0) {
                return null;
            }
            Object raw = locator.first().evaluate(CLASSIFY_SCRIPT);
            if (!(raw instanceof Map<?, ?> map)) {
                return null;
            }
            return fromMap(map);
        } catch (Exception ex) {
            log.debug("Element classification failed or element detached: {}", ex.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static ElementClassification fromMap(Map<?, ?> map) {
        if (map == null) {
            return null;
        }

        String tagName = getString(map, "tagName");
        String inputType = getString(map, "inputType");
        boolean isContentEditable = getBoolean(map, "isContentEditable");
        String explicitRole = getString(map, "explicitRole");
        String implicitRole = getString(map, "implicitRole");
        boolean isReadonly = getBoolean(map, "isReadonly");
        boolean isDisabled = getBoolean(map, "isDisabled");

        Boolean isAriaExpanded = getBooleanObject(map, "isAriaExpanded");
        Boolean isAriaSelected = getBooleanObject(map, "isAriaSelected");
        String ariaChecked = getString(map, "ariaChecked");
        String ariaControls = getString(map, "ariaControls");
        String ariaHasPopup = getString(map, "ariaHasPopup");
        String ariaActiveDescendant = getString(map, "ariaActiveDescendant");

        Double sliderMin = getDouble(map, "sliderMin");
        Double sliderMax = getDouble(map, "sliderMax");
        Double sliderValueNow = getDouble(map, "sliderValueNow");
        String sliderOrientation = getString(map, "sliderOrientation");

        boolean isTree = getBoolean(map, "isTree");
        boolean isTreeItem = getBoolean(map, "isTreeItem");
        boolean isGrid = getBoolean(map, "isGrid");
        boolean isGridRow = getBoolean(map, "isGridRow");
        boolean isGridCell = getBoolean(map, "isGridCell");
        boolean isListbox = getBoolean(map, "isListbox");
        boolean isOption = getBoolean(map, "isOption");

        boolean isInsideShadowRoot = getBoolean(map, "isInsideShadowRoot");
        String shadowHostTagName = getString(map, "shadowHostTagName");
        String shadowHostId = getString(map, "shadowHostId");
        String shadowRootMode = getString(map, "shadowRootMode");
        boolean isShadowHost = getBoolean(map, "isShadowHost");
        String hostShadowRootMode = getString(map, "hostShadowRootMode");

        boolean isInsideIframe = getBoolean(map, "isInsideIframe");
        String frameName = getString(map, "frameName");
        String frameUrl = getString(map, "frameUrl");

        return new ElementClassification(
                tagName,
                inputType,
                isContentEditable,
                explicitRole,
                implicitRole,
                isReadonly,
                isDisabled,
                isAriaExpanded,
                isAriaSelected,
                ariaChecked,
                ariaControls,
                ariaHasPopup,
                ariaActiveDescendant,
                sliderMin,
                sliderMax,
                sliderValueNow,
                sliderOrientation,
                isTree,
                isTreeItem,
                isGrid,
                isGridRow,
                isGridCell,
                isListbox,
                isOption,
                isInsideShadowRoot,
                shadowHostTagName,
                shadowHostId,
                shadowRootMode,
                isShadowHost,
                hostShadowRootMode,
                isInsideIframe,
                frameName,
                frameUrl
        );
    }

    private static String getString(Map<?, ?> map, String key) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val).trim() : null;
    }

    private static boolean getBoolean(Map<?, ?> map, String key) {
        Object val = map.get(key);
        if (val instanceof Boolean b) {
            return b;
        }
        return val != null && Boolean.parseBoolean(String.valueOf(val));
    }

    private static Boolean getBooleanObject(Map<?, ?> map, String key) {
        Object val = map.get(key);
        if (val == null) {
            return null;
        }
        if (val instanceof Boolean b) {
            return b;
        }
        return Boolean.valueOf(String.valueOf(val));
    }

    private static Double getDouble(Map<?, ?> map, String key) {
        Object val = map.get(key);
        if (val == null) {
            return null;
        }
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(val).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
