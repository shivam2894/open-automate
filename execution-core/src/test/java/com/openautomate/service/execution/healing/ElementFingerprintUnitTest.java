package com.openautomate.service.execution.healing;

import com.openautomate.model.healing.ElementFingerprint;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ElementFingerprintUnitTest {

    @Test
    void validatesRequiredFieldsAndSerializesDeterministically() {
        ElementFingerprint fp = sampleFingerprint("obj-1", "button", List.of());
        fp.validate();

        byte[] first = FingerprintSizeLimiter.serialize(fp);
        byte[] second = FingerprintSizeLimiter.serialize(fp);
        assertArrayEquals(first, second);
        assertTrue(new String(first, StandardCharsets.UTF_8).contains("\"fingerprintVersion\":\"1.0\""));

        ElementFingerprint invalid = new ElementFingerprint(
                "", "obj-1", "2026-12-18T00:00:00Z", "button", null,
                fp.identity(), fp.semantic(), fp.structural(), fp.state(), fp.frameContext(), fp.shadowContext(),
                false, null
        );
        assertThrows(IllegalArgumentException.class, invalid::validate);
    }

    @Test
    void privacyFilterRedactsSecretsEmailsTokensAndQueryParams() {
        assertTrue(FingerprintPrivacyFilter.isSensitiveElement("input", "password", "", "pwd", "pwd-1", "", ""));
        assertTrue(FingerprintPrivacyFilter.isSensitiveElement("input", "text", "one-time-code", "otp", "", "", ""));
        assertFalse(FingerprintPrivacyFilter.isSensitiveElement("button", "submit", "", "save", "save-btn", "Save", ""));

        String redacted = FingerprintPrivacyFilter.redactText(
                "Bearer eyJhbGciOiJIUzI1NiJ9 sk-live1234567890 alice@example.com owk_abc123 aut_xyz987");
        assertFalse(redacted.contains("eyJhbGciOiJIUzI1NiJ9"));
        assertFalse(redacted.contains("sk-live1234567890"));
        assertFalse(redacted.contains("alice@example.com"));
        assertFalse(redacted.contains("owk_abc123"));
        assertFalse(redacted.contains("aut_xyz987"));

        String cleanUrl = FingerprintPrivacyFilter.sanitizeUrl("https://app.example.com:8443/checkout?token=secret123&password=pw#frag");
        assertEquals("https://app.example.com:8443/checkout", cleanUrl);

        List<String> classes = FingerprintPrivacyFilter.filterStableClasses(
                List.of("btn-primary", "css-1a2b3c4", "sc-bdfBwQ", "Button_root__3xK9z", "btn-2"), 10);
        assertEquals(List.of("btn-primary", "btn-2"), classes);
    }

    @Test
    void enforcesMax4KbSizeLimitWithProgressiveDeterministicTruncation() {
        List<ElementFingerprint.AncestorNode> hugeAncestors = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            hugeAncestors.add(new ElementFingerprint.AncestorNode(
                    "div",
                    "ancestor-container-identifier-number-" + i,
                    "testid-ancestor-" + i,
                    "region",
                    List.of("wrapper-class-alpha-" + i, "wrapper-class-beta-" + i, "wrapper-class-gamma-" + i),
                    Map.of("aria-label", "Long ancestor section label number " + i + " with extra descriptive text")
            ));
        }

        ElementFingerprint oversized = sampleFingerprint("obj-huge", "button", hugeAncestors);
        assertTrue(FingerprintSizeLimiter.serialize(oversized).length > FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES);

        ElementFingerprint bounded = FingerprintSizeLimiter.enforceLimit(oversized);
        byte[] serialized = FingerprintSizeLimiter.serialize(bounded);
        assertTrue(serialized.length <= FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES,
                "Expected <= 4096 bytes, got " + serialized.length);
        assertTrue(bounded.truncated());
        assertNotNull(bounded.truncationReason());
        assertEquals("1.0", bounded.fingerprintVersion());
        assertEquals("button", bounded.tagName());
        assertEquals("pay-now-btn", bounded.identity().testId());
        assertFalse(bounded.structural().ancestorChain().isEmpty());
    }

    private ElementFingerprint sampleFingerprint(
            String objectId,
            String tagName,
            List<ElementFingerprint.AncestorNode> ancestors
    ) {
        return new ElementFingerprint(
                ElementFingerprint.SCHEMA_VERSION_1_0,
                objectId,
                "2026-12-18T18:00:00Z",
                tagName,
                "submit",
                new ElementFingerprint.IdentityAttributes("pay-now-btn", "data-testid", "btn-pay", "submitPay", "/pay",
                        Map.of("data-testid", "pay-now-btn", "name", "submitPay")),
                new ElementFingerprint.SemanticAttributes("button", "Pay Now", null, null, null, "Complete", "Pay Now"),
                new ElementFingerprint.StructuralContext(List.of("btn-primary"), ancestors.size(), 2, ancestors),
                new ElementFingerprint.ElementState(true, true, true, false, false),
                new ElementFingerprint.FrameContext(false, 0, "https://app.example.com/checkout", List.of()),
                new ElementFingerprint.ShadowContext(false, 0, List.of()),
                false,
                null
        );
    }
}
