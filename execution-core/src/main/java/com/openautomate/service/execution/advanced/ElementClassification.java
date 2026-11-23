package com.openautomate.service.execution.advanced;

/**
 * Immutable classification snapshot of a live DOM element's capabilities,
 * accessibility semantics, and container hierarchy.
 */
public record ElementClassification(
        String tagName,
        String inputType,
        boolean isContentEditable,
        String explicitRole,
        String implicitRole,
        boolean isReadonly,
        boolean isDisabled,
        Boolean isAriaExpanded,
        Boolean isAriaSelected,
        String ariaChecked,
        String ariaControls,
        String ariaHasPopup,
        String ariaActiveDescendant,
        Double sliderMin,
        Double sliderMax,
        Double sliderValueNow,
        String sliderOrientation,
        boolean isTree,
        boolean isTreeItem,
        boolean isGrid,
        boolean isGridRow,
        boolean isGridCell,
        boolean isListbox,
        boolean isOption,
        boolean isInsideShadowRoot,
        String shadowHostTagName,
        String shadowHostId,
        String shadowRootMode,
        boolean isShadowHost,
        String hostShadowRootMode,
        boolean isInsideIframe,
        String frameName,
        String frameUrl
) {
    public String getEffectiveRole() {
        if (explicitRole != null && !explicitRole.isBlank()) {
            return explicitRole;
        }
        return implicitRole != null ? implicitRole : "";
    }

    public boolean isCombobox() {
        return "combobox".equalsIgnoreCase(getEffectiveRole());
    }

    public boolean isSlider() {
        return "slider".equalsIgnoreCase(getEffectiveRole())
                || ("input".equalsIgnoreCase(tagName) && "range".equalsIgnoreCase(inputType));
    }

    public boolean isRichText() {
        return isContentEditable;
    }

    public boolean isClosedShadowRoot() {
        return (isInsideShadowRoot && "closed".equalsIgnoreCase(shadowRootMode))
                || (isShadowHost && "closed".equalsIgnoreCase(hostShadowRootMode));
    }

    public boolean isOpenShadowRoot() {
        return (isInsideShadowRoot && "open".equalsIgnoreCase(shadowRootMode))
                || (isShadowHost && "open".equalsIgnoreCase(hostShadowRootMode));
    }
}
