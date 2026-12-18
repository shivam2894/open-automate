package com.openautomate.model.healing;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * Canonical, versioned DOM element fingerprint for future Self-Healing rediscovery (Phase 5A).
 * Independent of TestObject Schema 2.0 and free of Playwright/Selenium runtime types.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ElementFingerprint(
        String fingerprintVersion,
        String objectId,
        String capturedAt,
        String tagName,
        String inputType,
        IdentityAttributes identity,
        SemanticAttributes semantic,
        StructuralContext structural,
        ElementState state,
        FrameContext frameContext,
        ShadowContext shadowContext,
        boolean truncated,
        String truncationReason
) {
    public static final String SCHEMA_VERSION_1_0 = "1.0";

    public void validate() {
        if (fingerprintVersion == null || fingerprintVersion.isBlank()) {
            throw new IllegalArgumentException("fingerprintVersion is required");
        }
        if (tagName == null || tagName.isBlank()) {
            throw new IllegalArgumentException("tagName is required");
        }
        if (identity == null || semantic == null || structural == null || state == null
                || frameContext == null || shadowContext == null) {
            throw new IllegalArgumentException("All fingerprint sections must be non-null");
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IdentityAttributes(
            String testId,
            String testIdAttr,
            String id,
            String name,
            String href,
            Map<String, String> stableAttributes
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SemanticAttributes(
            String role,
            String accessibleName,
            String labelText,
            String placeholder,
            String alt,
            String title,
            String textPreview
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AncestorNode(
            String tagName,
            String id,
            String testId,
            String role,
            List<String> stableClasses,
            Map<String, String> approvedAttributes
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StructuralContext(
            List<String> stableClasses,
            int domDepth,
            int siblingCount,
            List<AncestorNode> ancestorChain
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ElementState(
            boolean visible,
            boolean enabled,
            boolean interactive,
            boolean editable,
            boolean sensitive
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FrameContext(
            boolean inIframe,
            int frameDepth,
            String sanitizedUrl,
            List<Map<String, String>> frameIdentityAttributes
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ShadowHostNode(
            String tagName,
            String id,
            String testId,
            String role,
            List<String> stableClasses
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ShadowContext(
            boolean insideShadowRoot,
            int shadowDepth,
            List<ShadowHostNode> shadowHostChain
    ) {}
}
