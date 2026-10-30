package com.openautomate.service;

import com.openautomate.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class TestCaseValidationServiceTest {

    private TestCaseValidationService validationService;
    private Set<String> knownObjects;

    @BeforeEach
    void setUp() {
        validationService = new TestCaseValidationService();
        knownObjects = Set.of("obj-user-input", "obj-login-btn", "obj-greeting");
    }

    @Test
    void shouldValidateValidTestCaseSuccessfully() {
        TestCase testCase = new TestCase();
        testCase.setSchemaVersion("1.0");
        testCase.setName("Valid Login TestCase");
        testCase.setSteps(List.of(
                new TestStep("step-1", "Open Landing Page", ActionType.OPEN_URL, null, Map.of("url", "https://app.example.com")),
                new TestStep("step-2", "Type Username", ActionType.SET_TEXT, "obj-user-input", Map.of("text", "admin")),
                new TestStep("step-3", "Clear and Re-type", ActionType.CLEAR_TEXT, "obj-user-input", Map.of()),
                new TestStep("step-4", "Click Login Button", ActionType.CLICK, "obj-login-btn", Map.of()),
                new TestStep("step-5", "Check Element Visible", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-greeting", Map.of()),
                new TestStep("step-6", "Check Partial Text", ActionType.VERIFY_TEXT, "obj-greeting", Map.of("expectedText", "Welcome")),
                new TestStep("step-7", "Check Exact Text", ActionType.VERIFY_TEXT_EQUALS, "obj-greeting", Map.of("expectedText", "Welcome, admin!"))
        ));

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isTrue();
        assertThat(result.getErrorCount()).isEqualTo(0);
        assertThat(result.getIssues()).isEmpty();
    }

    @Test
    void shouldRejectInvalidNameAndSchemaVersion() {
        TestCase testCase = new TestCase();
        testCase.setSchemaVersion("99.0");
        testCase.setName("   "); // blank name

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(2);
        assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("schemaVersion"));
        assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("name"));
    }

    @Test
    void shouldDetectDuplicateStepIds() {
        TestCase testCase = new TestCase();
        testCase.setName("Duplicate Step Test");
        testCase.setSteps(List.of(
                new TestStep("step-dup", "Step 1", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                new TestStep("step-dup", "Step 2", ActionType.OPEN_URL, null, Map.of("url", "https://example.com/2"))
        ));

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Duplicate step ID 'step-dup'"));
    }

    @Test
    void shouldValidateUrlParametersForOpenUrl() {
        TestCase testCase = new TestCase();
        testCase.setName("Url Param Test");

        // Missing url parameter
        testCase.setSteps(List.of(
                new TestStep("s-1", "No URL", ActionType.OPEN_URL, null, Map.of()),
                new TestStep("s-2", "Invalid Protocol URL", ActionType.OPEN_URL, null, Map.of("url", "ftp://example.com")),
                new TestStep("s-3", "Http warning URL", ActionType.OPEN_URL, null, Map.of("url", "http://insecure.example.com"))
        ));

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'url' is required"));
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Unsupported protocol scheme 'ftp'"));
        assertThat(result.getIssues()).anyMatch(i -> i.getSeverity() == ValidationSeverity.WARNING && i.getMessage().contains("unencrypted HTTP"));
    }

    @Test
    void shouldValidateObjectReferenceAndParametersForObjectActions() {
        TestCase testCase = new TestCase();
        testCase.setName("Object Action Test");
        testCase.setSteps(List.of(
                // Missing objectId
                new TestStep("s-1", "Click without object", ActionType.CLICK, null, Map.of()),
                // Non-existent objectId
                new TestStep("s-2", "Click deleted object", ActionType.CLICK, "deleted-object-id", Map.of()),
                // SET_TEXT missing text
                new TestStep("s-3", "Set text missing text param", ActionType.SET_TEXT, "obj-user-input", Map.of()),
                // VERIFY_TEXT missing expectedText
                new TestStep("s-4", "Verify text missing expectedText", ActionType.VERIFY_TEXT, "obj-greeting", Map.of())
        ));

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorCount()).isEqualTo(4);
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("requires a valid Object Repository reference"));
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("does not exist in the Object Repository"));
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'text' is required"));
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'expectedText' is required"));
    }

    @Test
    void shouldWarnOnEmptyStepsDraft() {
        TestCase testCase = new TestCase();
        testCase.setName("Draft Test");
        testCase.setSteps(Collections.emptyList());

        TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
        assertThat(result.isValid()).isTrue(); // Warnings do not make valid = false
        assertThat(result.getWarningCount()).isEqualTo(1);
        assertThat(result.getIssues()).anyMatch(i -> i.getSeverity() == ValidationSeverity.WARNING && i.getMessage().contains("draft mode"));
    }

    @Test
    void shouldValidateSelectOptionParameters() {
        TestCase validCase = new TestCase();
        validCase.setSchemaVersion("1.0");
        validCase.setName("Select Option Valid");
        validCase.setSteps(List.of(
                new TestStep("s-1", "Select by Value", ActionType.SELECT_OPTION, "obj-user-input", Map.of("optionValue", "us")),
                new TestStep("s-2", "Select by Label", ActionType.SELECT_OPTION, "obj-user-input", Map.of("optionLabel", "United States"))
        ));

        TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
        assertThat(validResult.isValid()).isTrue();

        TestCase invalidCase = new TestCase();
        invalidCase.setSchemaVersion("1.0");
        invalidCase.setName("Select Option Invalid");
        invalidCase.setSteps(List.of(
                new TestStep("s-3", "Select missing both", ActionType.SELECT_OPTION, "obj-user-input", Map.of())
        ));

        TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
        assertThat(invalidResult.isValid()).isFalse();
        assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'optionValue' or 'optionLabel' is required"));
    }

    @Test
    void shouldValidatePressKeyParameters() {
        TestCase validCase = new TestCase();
        validCase.setSchemaVersion("1.0");
        validCase.setName("Press Key Valid");
        validCase.setSteps(List.of(
                new TestStep("s-1", "Press Enter", ActionType.PRESS_KEY, "obj-user-input", Map.of("key", "Enter"))
        ));

        TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
        assertThat(validResult.isValid()).isTrue();

        TestCase invalidCase = new TestCase();
        invalidCase.setSchemaVersion("1.0");
        invalidCase.setName("Press Key Invalid");
        invalidCase.setSteps(List.of(
                new TestStep("s-2", "Missing key", ActionType.PRESS_KEY, "obj-user-input", Map.of()),
                new TestStep("s-3", "Unsupported key", ActionType.PRESS_KEY, "obj-user-input", Map.of("key", "Escape"))
        ));

        TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
        assertThat(invalidResult.isValid()).isFalse();
        assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'key' is required"));
        assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("Only 'Enter' is supported"));
    }
}
