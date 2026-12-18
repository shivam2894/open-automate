package com.openautomate.service.execution.healing;

import com.openautomate.model.healing.ElementFingerprint;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Enforces deterministic 4 KB maximum serialized size for ElementFingerprint
 * by progressively trimming optional fields while preserving required identity and context.
 */
public final class FingerprintSizeLimiter {

    public static final int MAX_FINGERPRINT_BYTES = 4096;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FingerprintSizeLimiter() {
    }

    public static byte[] serialize(ElementFingerprint fp) {
        String json = MAPPER.writeValueAsString(fp);
        return json.getBytes(StandardCharsets.UTF_8);
    }

    public static ElementFingerprint enforceLimit(ElementFingerprint fp) {
        fp.validate();
        if (serialize(fp).length <= MAX_FINGERPRINT_BYTES) {
            return fp;
        }

        // Step 1: Trim optional semantic text lengths
        ElementFingerprint current = new ElementFingerprint(
                fp.fingerprintVersion(),
                fp.objectId(),
                fp.capturedAt(),
                fp.tagName(),
                fp.inputType(),
                fp.identity(),
                new ElementFingerprint.SemanticAttributes(
                        fp.semantic().role(),
                        trimTo(fp.semantic().accessibleName(), 64),
                        trimTo(fp.semantic().labelText(), 64),
                        trimTo(fp.semantic().placeholder(), 48),
                        trimTo(fp.semantic().alt(), 48),
                        trimTo(fp.semantic().title(), 48),
                        trimTo(fp.semantic().textPreview(), 64)
                ),
                fp.structural(),
                fp.state(),
                fp.frameContext(),
                fp.shadowContext(),
                true,
                "Trimmed semantic text to stay within 4096-byte limit"
        );
        if (serialize(current).length <= MAX_FINGERPRINT_BYTES) {
            return current;
        }

        // Step 2: Progressively drop outermost ancestors (preserving at least the immediate parent)
        List<ElementFingerprint.AncestorNode> ancestors = current.structural().ancestorChain();
        while (ancestors.size() > 1 && serialize(current).length > MAX_FINGERPRINT_BYTES) {
            ancestors = ancestors.subList(1, ancestors.size());
            current = new ElementFingerprint(
                    current.fingerprintVersion(),
                    current.objectId(),
                    current.capturedAt(),
                    current.tagName(),
                    current.inputType(),
                    current.identity(),
                    current.semantic(),
                    new ElementFingerprint.StructuralContext(
                            current.structural().stableClasses(),
                            current.structural().domDepth(),
                            current.structural().siblingCount(),
                            List.copyOf(ancestors)
                    ),
                    current.state(),
                    current.frameContext(),
                    current.shadowContext(),
                    true,
                    "Truncated outer ancestor chain to stay within 4096-byte limit"
            );
        }
        if (serialize(current).length <= MAX_FINGERPRINT_BYTES) {
            return current;
        }

        // Step 3: Clear optional approvedAttributes on remaining ancestors and target stableAttributes
        List<ElementFingerprint.AncestorNode> slimAncestors = ancestors.stream()
                .map(a -> new ElementFingerprint.AncestorNode(
                        a.tagName(), a.id(), a.testId(), a.role(), List.of(), java.util.Map.of()))
                .toList();
        current = new ElementFingerprint(
                current.fingerprintVersion(),
                current.objectId(),
                current.capturedAt(),
                current.tagName(),
                current.inputType(),
                new ElementFingerprint.IdentityAttributes(
                        current.identity().testId(),
                        current.identity().testIdAttr(),
                        current.identity().id(),
                        current.identity().name(),
                        current.identity().href(),
                        java.util.Map.of()
                ),
                current.semantic(),
                new ElementFingerprint.StructuralContext(
                        List.of(),
                        current.structural().domDepth(),
                        current.structural().siblingCount(),
                        slimAncestors
                ),
                current.state(),
                current.frameContext(),
                current.shadowContext(),
                true,
                "Truncated optional attributes and classes to stay within 4096-byte limit"
        );
        return current;
    }

    private static String trimTo(String s, int max) {
        if (s == null || s.length() <= max) {
            return s;
        }
        return s.substring(0, max);
    }
}
