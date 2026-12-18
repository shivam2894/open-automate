package com.openautomate.model.execution;

/**
 * Distinguishes normal primary locator resolution, saved fallback resolution,
 * and genuine Self-Healing rediscovery (Phase 5 / 5C).
 */
public enum ResolutionOutcome {
    NORMAL_RESOLUTION,
    SAVED_LOCATOR_FALLBACK,
    HEALED_RESOLUTION
}
