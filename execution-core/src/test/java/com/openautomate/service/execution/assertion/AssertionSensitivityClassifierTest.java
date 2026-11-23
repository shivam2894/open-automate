package com.openautomate.service.execution.assertion;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.AssertionFailureException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AssertionSensitivityClassifier Precedence & Policy Tests")
class AssertionSensitivityClassifierTest {

    @Test
    @DisplayName("1. Action-Aware Filtering: State and existence assertions are never marked sensitive")
    void testActionAwareFiltering() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Password Field Visible", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-password",
                Map.of("name", "passwordField"), Set.of("passwordField"), Map.of(), 1
        );
        TestObject target = new TestObject("obj-password", "User Password", null);
        target.setIsSensitive(true);

        boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(ctx, "name", target, null);
        assertThat(sensitive).as("State assertions must never mask layout state strings").isFalse();
    }

    @Test
    @DisplayName("2. Tier 1 Authoritative Precedence: Explicitly sensitive parameter returns true")
    void testTier1ExplicitSensitiveParameter() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Token Text", ActionType.VERIFY_TEXT, "obj1",
                Map.of("expectedText", "xyz-token-value"),
                Set.of("expectedText"), Map.of("expectedText", ParameterSensitivity.SENSITIVE), 1
        );

        boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(ctx, "expectedText", null, null);
        assertThat(sensitive).isTrue();
    }

    @Test
    @DisplayName("3. Tier 1 Authoritative Precedence: Target object marked sensitive returns true")
    void testTier1SensitiveTargetObject() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Input Text", ActionType.VERIFY_INPUT_VALUE, "obj-secret-field",
                Map.of("expectedValue", "secretVal"),
                Set.of(), Map.of(), 1
        );
        TestObject target = new TestObject("obj-secret-field", "Secret Field", null);
        target.setIsSensitive(true);

        boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(ctx, "expectedValue", target, null);
        assertThat(sensitive).isTrue();
    }

    @Test
    @DisplayName("4. Tier 1 Authoritative Override: Explicitly non-sensitive parameter overrides Tier 2 heuristic")
    void testTier1NonSensitiveOverride() {
        // "passwordHint" would trigger Tier 2 heuristic (contains "password")
        // but parameter is explicitly marked NON_SENSITIVE in Tier 1 metadata
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Hint", ActionType.VERIFY_TEXT, "obj1",
                Map.of("expectedText", "Enter your password"),
                Set.of(), Map.of("expectedText", ParameterSensitivity.NON_SENSITIVE), 1
        );

        boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(ctx, "expectedText", null, null);
        assertThat(sensitive).as("Explicit non-sensitive classification must override heuristic safety net").isFalse();
    }

    @Test
    @DisplayName("5. Tier 2 Heuristic Fallback: Unknown sensitivity falls back to keyword matching")
    void testTier2HeuristicFallback() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Secret Value", ActionType.VERIFY_TEXT, "obj1",
                Map.of("secret_token", "val123"),
                Set.of(), Map.of(), 1
        );

        boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(ctx, "secret_token", null, null);
        assertThat(sensitive).isTrue();
    }

    @Test
    @DisplayName("6. Parameter-Specific Isolation: Unrelated sensitive parameter does NOT mask evaluatedParamKey")
    void testUnrelatedSensitiveParameterDoesNotMaskEvaluatedParamKey() {
        // Step context contains a sensitive secret_key parameter and a non-sensitive expectedCount parameter
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Element Count Step", ActionType.VERIFY_TEXT, "obj-list",
                Map.of(
                        "secret_api_key", "sk-1234567890abcdef",
                        "expectedCount", "5"
                ),
                Set.of("secret_api_key"),
                Map.of(
                        "secret_api_key", ParameterSensitivity.SENSITIVE,
                        "expectedCount", ParameterSensitivity.NON_SENSITIVE
                ),
                1
        );

        TestObject nonSensitiveObject = new TestObject("obj-list", "Items List", null);
        nonSensitiveObject.setIsSensitive(false);

        // Checking expectedCount must NOT be masked just because secret_api_key is present in the context
        boolean countSensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                ctx, "expectedCount", nonSensitiveObject, null
        );
        assertThat(countSensitive).as("Unrelated sensitive parameter must not contaminate non-sensitive parameter diagnostics").isFalse();

        // But checking secret_api_key directly must be flagged as sensitive
        boolean keySensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                ctx, "secret_api_key", nonSensitiveObject, null
        );
        assertThat(keySensitive).as("Sensitive parameter must be flagged sensitive").isTrue();
    }

    @Test
    @DisplayName("7. Native Live DOM Password Field Inspection: Dynamically detects input type='password'")
    void testLiveDomPasswordInspection() {
        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            page.setContent("""
                    <html><body>
                        <input id="pwd-field" type="password" value="my-secret-pw" />
                        <input id="text-field" type="text" value="public-username" />
                    </body></html>
                    """);

            Locator pwdLocator = page.locator("#pwd-field");
            Locator textLocator = page.locator("#text-field");

            ResolvedStepContext ctx = new ResolvedStepContext(
                    "s1", 1, "Verify Input", ActionType.VERIFY_INPUT_VALUE, "obj-field",
                    Map.of("expectedValue", "my-secret-pw"),
                    Set.of(), Map.of(), 1
            );

            // Even if targetObject metadata is UNKNOWN / null, live DOM inspection discovers type="password"
            boolean pwdSensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                    ctx, "expectedValue", null, pwdLocator
            );
            assertThat(pwdSensitive).as("Live DOM input type='password' must be detected and marked sensitive").isTrue();

            // Text input without sensitive metadata is not sensitive
            boolean textSensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                    ctx, "expectedValue", null, textLocator
            );
            assertThat(textSensitive).as("Standard text input must not be marked sensitive").isFalse();
        }
    }

    @Test
    @DisplayName("7b. Live DOM password detection OVERRIDES explicit NON_SENSITIVE parameter metadata")
    void testLiveDomPasswordInputOverridesExplicitNonSensitive() {
        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            page.setContent("""
                    <html><body>
                        <input id="pwd-field" type="password" value="TopSecret123!" />
                    </body></html>
                    """);

            Locator pwdLocator = page.locator("#pwd-field");

            // Even if author mistakenly marked the parameter as NON_SENSITIVE:
            ResolvedStepContext ctx = new ResolvedStepContext(
                    "s1", 1, "Verify Password Value", ActionType.VERIFY_INPUT_VALUE, "obj-field",
                    Map.of("expectedValue", "TopSecret123!"),
                    Set.of(), Map.of("expectedValue", ParameterSensitivity.NON_SENSITIVE), 1
            );

            // Live DOM detection on <input type="password"> must take precedence and return true
            boolean sensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                    ctx, "expectedValue", null, pwdLocator
            );
            assertThat(sensitive).as("Live DOM password detection must strictly override explicit NON_SENSITIVE metadata").isTrue();
        }
    }

    @Test
    @DisplayName("8. Masking Preserves Diagnostic Structure: Diagnostic code and comparison mode are intact")
    void testMaskingPreservesDiagnosticStructure() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Verify Secret Token", ActionType.VERIFY_TEXT, "obj-token",
                Map.of("expectedText", "my-secret-token-val"),
                Set.of("expectedText"), Map.of("expectedText", ParameterSensitivity.SENSITIVE), 1
        );

        boolean isSensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                ctx, "expectedText", null, null
        );
        assertThat(isSensitive).isTrue();

        // When sensitive, expected and actual values are redacted, but diagnostic metadata is fully preserved
        String expectedSerialized = BoundedDiagnosticSerializer.serialize("my-secret-token-val", isSensitive);
        String actualSerialized = BoundedDiagnosticSerializer.serialize("received-wrong-token-val", isSensitive);

        assertThat(expectedSerialized).isEqualTo("\"[REDACTED]\"");
        assertThat(actualSerialized).isEqualTo("\"[REDACTED]\"");

        // Construct AssertionFailureException
        AssertionFailureException afe = new AssertionFailureException(
                "Assertion failed: text mismatch",
                expectedSerialized,
                actualSerialized,
                "ASSERTION_TEXT_MISMATCH",
                "EQUALS"
        );

        assertThat(afe.getMessage()).isEqualTo("Assertion failed: text mismatch");
        assertThat(afe.getDiagnosticCode()).isEqualTo("ASSERTION_TEXT_MISMATCH");
        assertThat(afe.getComparisonMode()).isEqualTo("EQUALS");
        assertThat(afe.getExpectedValue()).isEqualTo("\"[REDACTED]\"");
        assertThat(afe.getActualValue()).isEqualTo("\"[REDACTED]\"");
    }
}
