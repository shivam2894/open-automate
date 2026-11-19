package com.openautomate.model;

/**
 * Declares the resolution scope for a TestObject.
 * - ROOT_DOCUMENT: Resolves from the top-level page document.
 * - EXPLICIT_FRAME_ANCESTRY: Resolves through an ordered, immutable chain of frame ancestors from page root.
 * - ACTIVE_FRAME_SCOPE: Resolves within the dynamically active frame context managed by BrowserFrameManager.
 */
public enum TargetScope {
    ROOT_DOCUMENT,
    EXPLICIT_FRAME_ANCESTRY,
    ACTIVE_FRAME_SCOPE
}
