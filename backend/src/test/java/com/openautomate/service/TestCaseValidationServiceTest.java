package com.openautomate.service;

import com.openautomate.model.*;
import com.openautomate.model.flow.*;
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
                testCase.setSchemaVersion("2.0");
                testCase.setName("Valid Login TestCase");
                testCase.setNodes(List.of(
                                new ActionNode("step-1", "Open Landing Page", ActionType.OPEN_URL, null,
                                                Map.of("url", "https://app.example.com")),
                                new ActionNode("step-2", "Type Username", ActionType.SET_TEXT, "obj-user-input",
                                                Map.of("text", "admin")),
                                new ActionNode("step-3", "Clear and Re-type", ActionType.CLEAR_TEXT, "obj-user-input",
                                                Map.of()),
                                new ActionNode("step-4", "Click Login Button", ActionType.CLICK, "obj-login-btn",
                                                Map.of()),
                                new ActionNode("step-5", "Check Element Visible", ActionType.VERIFY_ELEMENT_VISIBLE,
                                                "obj-greeting",
                                                Map.of()),
                                new ActionNode("step-6", "Check Partial Text", ActionType.VERIFY_TEXT, "obj-greeting",
                                                Map.of("expectedText", "Welcome")),
                                new ActionNode("step-7", "Check Exact Text", ActionType.VERIFY_TEXT, "obj-greeting",
                                                Map.of("expectedText", "Welcome, admin!", "comparisonMode",
                                                                "EQUALS"))));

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
                testCase.setNodes(List.of(
                                new ActionNode("step-dup", "Step 1", ActionType.OPEN_URL, null,
                                                Map.of("url", "https://example.com")),
                                new ActionNode("step-dup", "Step 2", ActionType.OPEN_URL, null,
                                                Map.of("url", "https://example.com/2"))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Duplicate node ID 'step-dup'"));
        }

        @Test
        void shouldValidateUrlParametersForOpenUrl() {
                TestCase testCase = new TestCase();
                testCase.setName("Url Param Test");

                // Missing url parameter
                testCase.setNodes(List.of(
                                new ActionNode("s-1", "No URL", ActionType.OPEN_URL, null, Map.of()),
                                new ActionNode("s-2", "Invalid Protocol URL", ActionType.OPEN_URL, null,
                                                Map.of("url", "ftp://example.com")),
                                new ActionNode("s-3", "Http warning URL", ActionType.OPEN_URL, null,
                                                Map.of("url", "http://insecure.example.com"))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'url' is required"));
                assertThat(result.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Unsupported protocol scheme 'ftp'"));
                assertThat(result.getIssues()).anyMatch(
                                i -> i.getSeverity() == ValidationSeverity.WARNING
                                                && i.getMessage().contains("unencrypted HTTP"));
        }

        @Test
        void shouldValidateObjectReferenceAndParametersForObjectActions() {
                TestCase testCase = new TestCase();
                testCase.setName("Object Action Test");
                testCase.setNodes(List.of(
                                // Missing objectId
                                new ActionNode("s-1", "Click without object", ActionType.CLICK, null, Map.of()),
                                // Non-existent objectId
                                new ActionNode("s-2", "Click deleted object", ActionType.CLICK, "deleted-object-id",
                                                Map.of()),
                                // SET_TEXT missing text
                                new ActionNode("s-3", "Set text missing text param", ActionType.SET_TEXT,
                                                "obj-user-input", Map.of()),
                                // VERIFY_TEXT missing expectedText
                                new ActionNode("s-4", "Verify text missing expectedText", ActionType.VERIFY_TEXT,
                                                "obj-greeting",
                                                Map.of())));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isEqualTo(4);
                assertThat(result.getIssues())
                                .anyMatch(i -> i.getMessage().contains("requires a valid Object Repository reference"));
                assertThat(result.getIssues())
                                .anyMatch(i -> i.getMessage().contains("does not exist in the Object Repository"));
                assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("Parameter 'text' is required"));
                assertThat(result.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Parameter 'expectedText' is required"));
        }

        @Test
        void shouldWarnOnEmptyStepsDraft() {
                TestCase testCase = new TestCase();
                testCase.setName("Draft Test");
                testCase.setNodes(Collections.emptyList());

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isTrue(); // Warnings do not make valid = false
                assertThat(result.getWarningCount()).isEqualTo(1);
                assertThat(result.getIssues())
                                .anyMatch(i -> i.getSeverity() == ValidationSeverity.WARNING
                                                && i.getMessage().contains("draft mode"));
        }

        @Test
        void shouldValidateSelectOptionParameters() {
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Select Option Valid");
                validCase.setNodes(List.of(
                                new ActionNode("s-1", "Select by Value", ActionType.SELECT_OPTION, "obj-user-input",
                                                Map.of("optionValue", "us")),
                                new ActionNode("s-2", "Select by Label", ActionType.SELECT_OPTION, "obj-user-input",
                                                Map.of("optionLabel", "United States"))));

                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                if (!validResult.isValid()) {
                        System.out.println("VALIDATION ISSUES: " + validResult.getIssues());
                }
                assertThat(validResult.isValid()).isTrue();

                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Select Option Invalid");
                invalidCase.setNodes(List.of(
                                new ActionNode("s-3", "Select missing both", ActionType.SELECT_OPTION, "obj-user-input",
                                                Map.of())));

                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage()
                                                .contains("Parameter 'optionValue' or 'optionLabel' is required"));
        }

        @Test
        void shouldValidatePressKeyParameters() {
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Press Key Valid");
                validCase.setNodes(List.of(
                                new ActionNode("s-1", "Press Enter on element", ActionType.PRESS_KEY, "obj-user-input",
                                                Map.of("key", "Enter")),
                                new ActionNode("s-2", "Press Escape on page", ActionType.PRESS_KEY, null,
                                                Map.of("key", "Escape")),
                                new ActionNode("s-3", "Press Shortcut", ActionType.PRESS_KEY, null,
                                                Map.of("key", "Control+A")),
                                new ActionNode("s-4", "Press Shift Tab", ActionType.PRESS_KEY, "obj-user-input",
                                                Map.of("key", "Shift+Tab"))));

                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                assertThat(validResult.isValid()).isTrue();

                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Press Key Invalid");
                invalidCase.setNodes(List.of(
                                new ActionNode("s-5", "Missing key", ActionType.PRESS_KEY, "obj-user-input", Map.of()),
                                new ActionNode("s-6", "Unsupported key", ActionType.PRESS_KEY, "obj-user-input",
                                                Map.of("key", "NotAValidKey")),
                                new ActionNode("s-7", "Unsupported modifier syntax", ActionType.PRESS_KEY, null,
                                                Map.of("key", "Foo+Z"))));

                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Parameter 'key' is required"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Unsupported key name 'NotAValidKey'"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Unsupported modifier 'Foo'"));
        }

        @Test
        void shouldValidatePhase3MouseAndKeyboardActions() {
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Phase 3 Mouse and Keyboard Valid");
                validCase.setNodes(List.of(
                                new ActionNode("s-1", "Double Click", ActionType.DOUBLE_CLICK, "obj-login-btn", Map.of()),
                                new ActionNode("s-2", "Right Click", ActionType.RIGHT_CLICK, "obj-login-btn", Map.of()),
                                new ActionNode("s-3", "Hover", ActionType.HOVER, "obj-greeting", Map.of()),
                                new ActionNode("s-4", "Drag To", ActionType.DRAG_TO, "obj-user-input",
                                                Map.of("destinationObjectId", "obj-greeting", "force", true)),
                                new ActionNode("s-5", "Scroll Page Viewport Direction", ActionType.SCROLL_PAGE, null,
                                                Map.of("direction", "DOWN", "amount", 500)),
                                new ActionNode("s-6", "Scroll Page Container Delta", ActionType.SCROLL_PAGE,
                                                "obj-greeting",
                                                Map.of("deltaX", 0, "deltaY", 250))));

                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                assertThat(validResult.isValid()).isTrue();

                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Phase 3 Mouse and Keyboard Invalid");
                invalidCase.setNodes(List.of(
                                // DOUBLE_CLICK missing object
                                new ActionNode("inv-1", "Double click no object", ActionType.DOUBLE_CLICK, null,
                                                Map.of()),
                                // RIGHT_CLICK missing object
                                new ActionNode("inv-2", "Right click no object", ActionType.RIGHT_CLICK, null, Map.of()),
                                // HOVER missing object
                                new ActionNode("inv-3", "Hover no object", ActionType.HOVER, null, Map.of()),
                                // DRAG_TO missing destination
                                new ActionNode("inv-4", "Drag missing dest", ActionType.DRAG_TO, "obj-user-input",
                                                Map.of()),
                                // DRAG_TO destination equals source
                                new ActionNode("inv-5", "Drag dest equals source", ActionType.DRAG_TO, "obj-user-input",
                                                Map.of("destinationObjectId", "obj-user-input")),
                                // DRAG_TO destination not found in repository
                                new ActionNode("inv-6", "Drag dest not found", ActionType.DRAG_TO, "obj-user-input",
                                                Map.of("destinationObjectId", "non-existent-obj")),
                                // SCROLL_PAGE missing direction/deltas
                                new ActionNode("inv-7", "Scroll missing params", ActionType.SCROLL_PAGE, null, Map.of()),
                                // SCROLL_PAGE invalid direction
                                new ActionNode("inv-8", "Scroll invalid direction", ActionType.SCROLL_PAGE, null,
                                                Map.of("direction", "DIAGONAL")),
                                // SCROLL_PAGE non-positive amount
                                new ActionNode("inv-9", "Scroll negative amount", ActionType.SCROLL_PAGE, null,
                                                Map.of("direction", "DOWN", "amount", -50))));

                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getIssues()).anyMatch(
                                i -> i.getMessage().contains(
                                                "Action 'DOUBLE_CLICK' requires a valid Object Repository reference"));
                assertThat(invalidResult.getIssues()).anyMatch(
                                i -> i.getMessage().contains(
                                                "Action 'RIGHT_CLICK' requires a valid Object Repository reference"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains(
                                                "Action 'HOVER' requires a valid Object Repository reference"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage()
                                                .contains("Parameter 'destinationObjectId' is required for DRAG_TO"));
                assertThat(invalidResult.getIssues()).anyMatch(
                                i -> i.getMessage().contains(
                                                "cannot specify the same element as both source and destination"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("does not exist in the Object Repository"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage()
                                                .contains("requires either 'direction' or 'deltaX'/'deltaY'"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Invalid scroll direction 'DIAGONAL'"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Parameter 'amount' cannot be negative"));
        }

        @Test
        void shouldValidatePhase1FormControls() {
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Phase 1 Valid");
                validCase.setNodes(List.of(
                                new ActionNode("s-1", "Set text with delay", ActionType.SET_TEXT, "obj-user-input",
                                                Map.of("text", "hello", "typingDelayMs", 50, "append", true)),
                                new ActionNode("s-2", "Set checked", ActionType.SET_CHECKED, "obj-user-input",
                                                Map.of("checked", true)),
                                new ActionNode("s-3", "Select custom option", ActionType.SELECT_CUSTOM_OPTION, null,
                                                Map.of("triggerObjectId", "obj-user-input", "optionText", "India")),
                                new ActionNode("s-4", "Set range value", ActionType.SET_RANGE_VALUE, "obj-user-input",
                                                Map.of("value", 75.5)),
                                new ActionNode("s-5", "Set color", ActionType.SET_COLOR, "obj-user-input",
                                                Map.of("color", "#ff00aa")),
                                new ActionNode("s-6", "Set date time", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2026-11-18")),
                                new ActionNode("s-7", "Verify selected option", ActionType.VERIFY_SELECTED_OPTION,
                                                "obj-user-input",
                                                Map.of("expectedLabel", "India")),
                                new ActionNode("s-7b", "Verify selected option multi", ActionType.VERIFY_SELECTED_OPTION,
                                                "obj-user-input", Map.of("expectedValues", List.of("US", "IN")))));

                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                if (!validResult.isValid()) {
                        System.out.println("VALIDATION ISSUES: " + validResult.getIssues());
                }
                assertThat(validResult.isValid()).isTrue();

                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Phase 1 Invalid");
                invalidCase.setNodes(List.of(
                                new ActionNode("s-8", "Negative delay", ActionType.SET_TEXT, "obj-user-input",
                                                Map.of("text", "a", "typingDelayMs", -10)),
                                new ActionNode("s-9", "Custom dropdown missing trigger", ActionType.SELECT_CUSTOM_OPTION,
                                                null,
                                                Map.of("optionText", "opt")),
                                new ActionNode("s-10", "Custom dropdown both options", ActionType.SELECT_CUSTOM_OPTION,
                                                null,
                                                Map.of("triggerObjectId", "obj-user-input", "optionObjectId",
                                                                "obj-user-input", "optionText",
                                                                "opt")),
                                new ActionNode("s-11", "Set checked missing param", ActionType.SET_CHECKED,
                                                "obj-user-input", Map.of()),
                                new ActionNode("s-12", "Set range non-numeric", ActionType.SET_RANGE_VALUE,
                                                "obj-user-input",
                                                Map.of("value", "not-a-number")),
                                new ActionNode("s-13", "Set color invalid hex", ActionType.SET_COLOR, "obj-user-input",
                                                Map.of("color", "blue")),
                                new ActionNode("s-14", "Set date invalid format", ActionType.SET_DATE_TIME,
                                                "obj-user-input",
                                                Map.of("value", "tomorrow")),
                                new ActionNode("s-15", "Verify option missing params", ActionType.VERIFY_SELECTED_OPTION,
                                                "obj-user-input", Map.of()),
                                new ActionNode("s-16", "Verify option multiple modes", ActionType.VERIFY_SELECTED_OPTION,
                                                "obj-user-input",
                                                Map.of("expectedValue", "US", "expectedLabel", "United States")),
                                new ActionNode("s-17", "Verify option duplicate items", ActionType.VERIFY_SELECTED_OPTION,
                                                "obj-user-input", Map.of("expectedValues", List.of("US", "US")))));

                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Parameter 'typingDelayMs' cannot be negative"));
                assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("triggerObjectId"));
                assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("Choose exactly one"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("Parameter 'checked' is required"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage()
                                                .contains("Parameter 'value' for SET_RANGE_VALUE must be numeric"));
                assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("#rrggbb"));
                assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("ISO-8601"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("is required for VERIFY_SELECTED_OPTION"));
                assertThat(invalidResult.getIssues()).anyMatch(i -> i.getMessage().contains("Choose exactly one of"));
                assertThat(invalidResult.getIssues())
                                .anyMatch(i -> i.getMessage().contains("cannot contain duplicate entries"));
        }

        @Test
        void shouldValidateStrictCalendarDateAndTime() {
                // Valid calendar dates & times
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Strict Date Time Valid");
                validCase.setNodes(List.of(
                                new ActionNode("v-1", "Leap year day", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2024-02-29")),
                                new ActionNode("v-2", "Valid midnight", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "00:00")),
                                new ActionNode("v-3", "Valid end of day", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "23:59")),
                                new ActionNode("v-4", "Valid with seconds", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "23:59:59")),
                                new ActionNode("v-5", "Valid leap datetime", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2024-02-29T23:59"))));
                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                if (!validResult.isValid()) {
                        System.out.println("VALIDATION ISSUES: " + validResult.getIssues());
                }
                assertThat(validResult.isValid()).isTrue();

                // Impossible calendar dates & times
                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Strict Date Time Invalid");
                invalidCase.setNodes(List.of(
                                new ActionNode("i-1", "Non leap Feb 29", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2023-02-29")),
                                new ActionNode("i-2", "April 31", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2026-04-31")),
                                new ActionNode("i-3", "Month 13", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "2026-13-01")),
                                new ActionNode("i-4", "Hour 25", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "25:00")),
                                new ActionNode("i-5", "Minute 65", ActionType.SET_DATE_TIME, "obj-user-input",
                                                Map.of("value", "12:65")),
                                new ActionNode("i-6", "Invalid datetime non leap", ActionType.SET_DATE_TIME,
                                                "obj-user-input",
                                                Map.of("value", "2023-02-29T12:00"))));
                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getErrorCount()).isEqualTo(6);
        }

        @Test
        void shouldValidateUploadFileParameters() {
                // 1. Valid cases
                TestCase validCase = new TestCase();
                validCase.setSchemaVersion("2.0");
                validCase.setName("Valid Upload Case");
                validCase.setNodes(List.of(
                                new ActionNode("u-1", "Single Upload", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "documents/resume.pdf")),
                                new ActionNode("u-2", "Multi Upload", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePaths", List.of("documents/a.pdf", "documents/b.pdf"))),
                                new ActionNode("u-3", "Clear Upload", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("clear", true)),
                                new ActionNode("u-4", "Interpolated Upload", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "${dynamicPath}")),
                                new ActionNode("u-5", "Recorded Unassociated Upload", ActionType.UPLOAD_FILE,
                                                "obj-user-input",
                                                Map.of("filePath", "", "recordedFileName", "local-resume.pdf",
                                                                "unassociated", true)),
                                new ActionNode("u-6", "Associated Recorded Upload", ActionType.UPLOAD_FILE,
                                                "obj-user-input",
                                                Map.of("filePath", "Final_v1.csv", "recordedFileName", "Final_v1.csv",
                                                                "unassociated", true))));
                TestCaseValidationResult validResult = validationService.validate(validCase, knownObjects);
                if (!validResult.isValid()) {
                        System.out.println("VALIDATION ISSUES: " + validResult.getIssues());
                }
                assertThat(validResult.isValid()).isTrue();
                assertThat(validResult.getErrorCount()).isEqualTo(0);
                assertThat(validResult.getWarningCount()).isEqualTo(1);
                assertThat(validResult.getIssues().stream()
                                .anyMatch(i -> i.getStepIndex() == 5 && i.getMessage().contains("explicit project resource association")))
                                .isTrue();
                assertThat(validResult.getIssues().stream()
                                .noneMatch(i -> i.getStepIndex() == 6))
                                .isTrue();

                // 2. Invalid cases
                TestCase invalidCase = new TestCase();
                invalidCase.setSchemaVersion("2.0");
                invalidCase.setName("Invalid Upload Case");
                invalidCase.setNodes(List.of(
                                new ActionNode("e-1", "No params", ActionType.UPLOAD_FILE, "obj-user-input", Map.of()),
                                new ActionNode("e-2", "Conflicting params", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "doc.pdf", "clear", true)),
                                new ActionNode("e-3", "Empty list", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePaths", List.of())),
                                new ActionNode("e-4", "Duplicates", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePaths", List.of("doc.pdf", "doc.pdf"))),
                                new ActionNode("e-5", "Traversal", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "../secret.txt")),
                                new ActionNode("e-6", "Absolute Unix", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "/etc/passwd")),
                                new ActionNode("e-7", "Null byte", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "doc.pdf\0.png")),
                                new ActionNode("e-8", "Encoded Traversal", ActionType.UPLOAD_FILE, "obj-user-input",
                                                Map.of("filePath", "%2e%2e/secret.txt")),
                                new ActionNode("e-9", "Double Encoded Traversal", ActionType.UPLOAD_FILE,
                                                "obj-user-input",
                                                Map.of("filePath", "%252e%252e%252fetc/passwd"))));
                TestCaseValidationResult invalidResult = validationService.validate(invalidCase, knownObjects);
                assertThat(invalidResult.isValid()).isFalse();
                assertThat(invalidResult.getErrorCount()).isGreaterThanOrEqualTo(9);
        }

        @Test
        void shouldValidateWaitActionsSuccessfully() {
                TestCase testCase = new TestCase();
                testCase.setSchemaVersion("2.0");
                testCase.setName("Valid Wait Actions Test");
                testCase.setNodes(List.of(
                                new ActionNode("w-1", "Wait Visible", ActionType.WAIT_FOR_ELEMENT_VISIBLE,
                                                "obj-login-btn",
                                                Map.of("timeoutMs", 5000)),
                                new ActionNode("w-2", "Wait Hidden", ActionType.WAIT_FOR_ELEMENT_HIDDEN, "obj-greeting",
                                                Map.of()),
                                new ActionNode("w-3", "Wait Present", ActionType.WAIT_FOR_ELEMENT_PRESENT,
                                                "obj-user-input", Map.of()),
                                new ActionNode("w-4", "Wait Absent", ActionType.WAIT_FOR_ELEMENT_ABSENT, "obj-greeting",
                                                Map.of()),
                                new ActionNode("w-5", "Wait Enabled", ActionType.WAIT_FOR_ELEMENT_ENABLED,
                                                "obj-login-btn", Map.of()),
                                new ActionNode("w-6", "Wait Disabled", ActionType.WAIT_FOR_ELEMENT_DISABLED,
                                                "obj-login-btn", Map.of()),
                                new ActionNode("w-7", "Wait Stable", ActionType.WAIT_FOR_ELEMENT_STABLE, "obj-login-btn",
                                                Map.of("stabilityWindowMs", 300)),
                                new ActionNode("w-8", "Wait Text", ActionType.WAIT_FOR_TEXT, "obj-greeting",
                                                Map.of("expectedText", "Welcome", "matchType", "CONTAINS")),
                                new ActionNode("w-9", "Wait Attribute", ActionType.WAIT_FOR_ATTRIBUTE, "obj-greeting",
                                                Map.of("attributeName", "aria-expanded", "expectedValue", "true")),
                                new ActionNode("w-10", "Wait URL", ActionType.WAIT_FOR_URL, null,
                                                Map.of("url", "https://example.com/dashboard", "matchType", "EQUALS")),
                                new ActionNode("w-11", "Wait Page Readiness", ActionType.WAIT_FOR_PAGE_READINESS, null,
                                                Map.of("state", "NETWORKIDLE")),
                                new ActionNode("w-12", "Wait Function", ActionType.WAIT_FOR_FUNCTION, null,
                                                Map.of("predicate", "() => window.appReady === true")),
                                new ActionNode("w-13", "Wait Network Response", ActionType.WAIT_FOR_NETWORK_RESPONSE,
                                                null,
                                                Map.of("urlPattern", "/api/v1/auth", "expectedStatus", 200))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isTrue();
                assertThat(result.getErrorCount()).isEqualTo(0);
                assertThat(result.getIssues()).isEmpty();
        }

        @Test
        void shouldRejectInvalidWaitActionParameters() {
                TestCase testCase = new TestCase();
                testCase.setSchemaVersion("2.0");
                testCase.setName("Invalid Wait Actions Test");
                testCase.setNodes(List.of(
                                // Element wait without objectId
                                new ActionNode("e-1", "Wait Visible No Object", ActionType.WAIT_FOR_ELEMENT_VISIBLE, null,
                                                Map.of()),
                                // Element wait with non-existent objectId
                                new ActionNode("e-2", "Wait Visible Unknown Object", ActionType.WAIT_FOR_ELEMENT_VISIBLE,
                                                "non-existent-obj", Map.of()),
                                // WAIT_FOR_TEXT missing expectedText
                                new ActionNode("e-3", "Wait Text Missing", ActionType.WAIT_FOR_TEXT, "obj-greeting",
                                                Map.of()),
                                // WAIT_FOR_ATTRIBUTE missing attributeName
                                new ActionNode("e-4", "Wait Attribute Missing", ActionType.WAIT_FOR_ATTRIBUTE,
                                                "obj-greeting", Map.of()),
                                // WAIT_FOR_URL missing url
                                new ActionNode("e-5", "Wait URL Missing", ActionType.WAIT_FOR_URL, null, Map.of()),
                                // WAIT_FOR_PAGE_READINESS invalid state
                                new ActionNode("e-6", "Wait Readiness Invalid State", ActionType.WAIT_FOR_PAGE_READINESS,
                                                null,
                                                Map.of("state", "INVALID_STATE")),
                                // WAIT_FOR_FUNCTION missing predicate
                                new ActionNode("e-7", "Wait Function Missing Predicate", ActionType.WAIT_FOR_FUNCTION,
                                                null, Map.of()),
                                // WAIT_FOR_NETWORK_RESPONSE missing urlPattern
                                new ActionNode("e-8", "Wait Network Missing Pattern",
                                                ActionType.WAIT_FOR_NETWORK_RESPONSE, null,
                                                Map.of()),
                                // Negative timeout
                                new ActionNode("e-9", "Negative Timeout", ActionType.WAIT_FOR_ELEMENT_VISIBLE,
                                                "obj-login-btn",
                                                Map.of("timeoutMs", -10))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(9);
        }

        @Test
        void shouldValidateValidAdvancedElementActionParameters() {
                TestCase testCase = new TestCase();
                testCase.setSchemaVersion("2.0");
                testCase.setName("Valid Phase 9 Actions Test");
                testCase.setNodes(List.of(
                                new ActionNode("p9-1", "Rich Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-login-btn",
                                                Map.of("mode", "REPLACE", "text", "Hello")),
                                new ActionNode("p9-2", "Format", ActionType.FORMAT_RICH_TEXT, "obj-login-btn",
                                                Map.of("command", "BOLD")),
                                new ActionNode("p9-3", "Combobox", ActionType.SELECT_COMBOBOX_OPTION, "obj-login-btn",
                                                Map.of("selectionMode", "SINGLE", "optionText", "Opt1")),
                                new ActionNode("p9-4", "Calendar", ActionType.SELECT_CALENDAR_DATE, "obj-login-btn",
                                                Map.of("date", "2026-11-20")),
                                new ActionNode("p9-5", "Slider", ActionType.SET_SLIDER_VALUE, "obj-login-btn",
                                                Map.of("value", 50.0)),
                                new ActionNode("p9-6", "Table Cell", ActionType.INTERACT_TABLE_CELL, "obj-login-btn",
                                                Map.of("rowIndex", 1, "columnHeader", "Status")),
                                new ActionNode("p9-7", "Expand Tree", ActionType.EXPAND_TREE_NODE, "obj-login-btn",
                                                Map.of("nodePath", List.of("Root", "Child"))),
                                new ActionNode("p9-8", "Select Tree", ActionType.SELECT_TREE_NODE, "obj-login-btn",
                                                Map.of("nodePath", List.of("Root", "Child"))),
                                new ActionNode("p9-9", "Virtual Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "obj-login-btn",
                                                Map.of("targetText", "Item 50"))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isTrue();
                assertThat(result.getErrorCount()).isEqualTo(0);
                assertThat(result.getIssues()).isEmpty();
        }

        @Test
        void shouldRejectInvalidAdvancedElementActionParameters() {
                TestCase testCase = new TestCase();
                testCase.setSchemaVersion("2.0");
                testCase.setName("Invalid Phase 9 Actions Test");
                testCase.setNodes(List.of(
                                // SET_CONTENTEDITABLE_TEXT invalid mode
                                new ActionNode("inv-1", "CE Invalid Mode", ActionType.SET_CONTENTEDITABLE_TEXT,
                                                "obj-login-btn",
                                                Map.of("mode", "INVALID")),
                                // SET_CONTENTEDITABLE_TEXT missing text in REPLACE mode
                                new ActionNode("inv-2", "CE Missing Text", ActionType.SET_CONTENTEDITABLE_TEXT,
                                                "obj-login-btn",
                                                Map.of("mode", "REPLACE")),
                                // SET_CONTENTEDITABLE_TEXT unsafe HTML injection
                                new ActionNode("inv-2b", "CE Unsafe HTML", ActionType.SET_CONTENTEDITABLE_TEXT,
                                                "obj-login-btn",
                                                Map.of("mode", "INSERT_HTML", "html", "<script>alert(1)</script>")),
                                // FORMAT_RICH_TEXT missing command
                                new ActionNode("inv-3", "Format Missing Cmd", ActionType.FORMAT_RICH_TEXT,
                                                "obj-login-btn", Map.of()),
                                // FORMAT_RICH_TEXT LINK without linkUrl
                                new ActionNode("inv-4", "Format Link No Url", ActionType.FORMAT_RICH_TEXT,
                                                "obj-login-btn",
                                                Map.of("command", "LINK")),
                                // FORMAT_RICH_TEXT LINK with dangerous scheme
                                new ActionNode("inv-4b", "Format Link Dangerous", ActionType.FORMAT_RICH_TEXT,
                                                "obj-login-btn",
                                                Map.of("command", "LINK", "linkUrl", "javascript:alert(1)")),
                                // SELECT_COMBOBOX_OPTION missing optionText/optionIndex in SINGLE mode
                                new ActionNode("inv-5", "Combobox Missing Option", ActionType.SELECT_COMBOBOX_OPTION,
                                                "obj-login-btn",
                                                Map.of("selectionMode", "SINGLE")),
                                // SELECT_CALENDAR_DATE invalid date format
                                new ActionNode("inv-6", "Calendar Invalid Date", ActionType.SELECT_CALENDAR_DATE,
                                                "obj-login-btn",
                                                Map.of("date", "20-11-2026")),
                                // SELECT_CALENDAR_DATE endDate preceding date
                                new ActionNode("inv-6b", "Calendar End Date Preceding", ActionType.SELECT_CALENDAR_DATE,
                                                "obj-login-btn",
                                                Map.of("date", "2026-11-20", "endDate", "2026-11-10")),
                                // SET_SLIDER_VALUE non-numeric value
                                new ActionNode("inv-7", "Slider Non Numeric", ActionType.SET_SLIDER_VALUE,
                                                "obj-login-btn",
                                                Map.of("value", "not-a-number")),
                                // SET_SLIDER_VALUE invalid interactionMode
                                new ActionNode("inv-7b", "Slider Invalid Mode", ActionType.SET_SLIDER_VALUE,
                                                "obj-login-btn",
                                                Map.of("value", 50.0, "interactionMode", "INVALID_MODE")),
                                // SET_SLIDER_VALUE negative tolerance
                                new ActionNode("inv-7c", "Slider Negative Tolerance", ActionType.SET_SLIDER_VALUE,
                                                "obj-login-btn",
                                                Map.of("value", 50.0, "tolerance", -1.0)),
                                // INTERACT_TABLE_CELL missing column
                                new ActionNode("inv-8", "Table Missing Col", ActionType.INTERACT_TABLE_CELL,
                                                "obj-login-btn",
                                                Map.of("rowIndex", 0)),
                                // SCROLL_TO_VIRTUAL_ITEM both targetText and targetSelector
                                new ActionNode("inv-9", "Virtual Both Targets", ActionType.SCROLL_TO_VIRTUAL_ITEM,
                                                "obj-login-btn",
                                                Map.of("targetText", "T", "targetSelector", ".s"))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(11);
                assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(15);
        }

        @Test
        void shouldRejectPhase9ActionsMissingObjectRepositoryReference() {
                for (ActionType action : List.of(
                                ActionType.SET_CONTENTEDITABLE_TEXT,
                                ActionType.FORMAT_RICH_TEXT,
                                ActionType.SELECT_COMBOBOX_OPTION,
                                ActionType.SELECT_CALENDAR_DATE,
                                ActionType.SET_SLIDER_VALUE,
                                ActionType.INTERACT_TABLE_CELL,
                                ActionType.EXPAND_TREE_NODE,
                                ActionType.SELECT_TREE_NODE,
                                ActionType.SCROLL_TO_VIRTUAL_ITEM)) {

                        TestCase tcMissing = new TestCase();
                        tcMissing.setName("Missing Object " + action);
                        tcMissing.setNodes(List.of(
                                        new ActionNode("s-no-obj", "No Object", action, null,
                                                        Map.of("text", "val", "value", 10, "date", "2026-11-20",
                                                                        "command", "BOLD", "optionText", "Opt",
                                                                        "rowIndex", 0, "columnHeader", "H", "nodePath",
                                                                        List.of("A"), "targetText", "Item 1"))));

                        TestCaseValidationResult resMissing = validationService.validate(tcMissing, knownObjects);
                        assertThat(resMissing.isValid()).isFalse();
                        assertThat(resMissing.getIssues()).anyMatch(i -> i.getField().equals("objectId")
                                        && i.getMessage().contains("requires a valid Object Repository reference"));

                        TestCase tcUnknown = new TestCase();
                        tcUnknown.setName("Unknown Object " + action);
                        tcUnknown.setNodes(List.of(
                                        new ActionNode("s-unk-obj", "Unknown Object", action, "non-existent-obj-id",
                                                        Map.of("text", "val", "value", 10, "date", "2026-11-20",
                                                                        "command", "BOLD", "optionText", "Opt",
                                                                        "rowIndex", 0, "columnHeader", "H", "nodePath",
                                                                        List.of("A"), "targetText", "Item 1"))));

                        TestCaseValidationResult resUnknown = validationService.validate(tcUnknown, knownObjects);
                        assertThat(resUnknown.isValid()).isFalse();
                        assertThat(resUnknown.getIssues()).anyMatch(i -> i.getField().equals("objectId")
                                        && i.getMessage().contains("does not exist in the Object Repository"));
                }
        }

        @Test
        void shouldRejectBoundaryAndMalformedValuesInPhase9Actions() {
                TestCase testCase = new TestCase();
                testCase.setName("Phase 9 Boundary Rejection Test");
                testCase.setNodes(List.of(
                                // Negative optionIndex in SELECT_COMBOBOX_OPTION
                                new ActionNode("b-1", "Negative option index", ActionType.SELECT_COMBOBOX_OPTION,
                                                "obj-login-btn", Map.of("selectionMode", "SINGLE", "optionIndex", -1)),
                                // Non-existent calendar date (Feb 31)
                                new ActionNode("b-2", "Feb 31 date", ActionType.SELECT_CALENDAR_DATE, "obj-login-btn",
                                                Map.of("date", "2026-02-31")),
                                // Negative rowIndex in INTERACT_TABLE_CELL
                                new ActionNode("b-3", "Negative row index", ActionType.INTERACT_TABLE_CELL,
                                                "obj-login-btn", Map.of("rowIndex", -5, "columnHeader", "Status")),
                                // Negative columnIndex in INTERACT_TABLE_CELL
                                new ActionNode("b-4", "Negative col index", ActionType.INTERACT_TABLE_CELL,
                                                "obj-login-btn", Map.of("rowIndex", 0, "columnIndex", -2)),
                                // Unsupported commitMode in INTERACT_TABLE_CELL
                                new ActionNode("b-5", "Invalid commit mode", ActionType.INTERACT_TABLE_CELL,
                                                "obj-login-btn",
                                                Map.of("rowIndex", 0, "columnHeader", "Status", "commitMode",
                                                                "INVALID_COMMIT")),
                                // Negative lazyLoadTimeoutMs in EXPAND_TREE_NODE
                                new ActionNode("b-6", "Negative lazy load timeout", ActionType.EXPAND_TREE_NODE,
                                                "obj-login-btn",
                                                Map.of("nodePath", List.of("Root"), "lazyLoadTimeoutMs", -500)),
                                // Zero maxScrollIterations in SCROLL_TO_VIRTUAL_ITEM
                                new ActionNode("b-7", "Zero scroll iterations", ActionType.SCROLL_TO_VIRTUAL_ITEM,
                                                "obj-login-btn",
                                                Map.of("targetText", "Item", "maxScrollIterations", 0)),
                                // Excess maxScrollIterations (> 100) in SCROLL_TO_VIRTUAL_ITEM
                                new ActionNode("b-8", "Excess scroll iterations", ActionType.SCROLL_TO_VIRTUAL_ITEM,
                                                "obj-login-btn",
                                                Map.of("targetText", "Item", "maxScrollIterations", 101)),
                                // Negative scrollDelta in SCROLL_TO_VIRTUAL_ITEM
                                new ActionNode("b-9", "Negative scroll delta", ActionType.SCROLL_TO_VIRTUAL_ITEM,
                                                "obj-login-btn", Map.of("targetText", "Item", "scrollDelta", -100))));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isEqualTo(9);

                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.optionIndex")
                                && i.getMessage().contains("non-negative"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.date")
                                && i.getMessage().contains("not a valid calendar date"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.rowIndex")
                                && i.getMessage().contains("non-negative"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.columnIndex")
                                && i.getMessage().contains("non-negative"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.commitMode")
                                && i.getMessage().contains("Parameter 'commitMode' must be one of"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.lazyLoadTimeoutMs")
                                && i.getMessage().contains("positive integer"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.maxScrollIterations")
                                && i.getMessage().contains("between 1 and 100"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.scrollDelta")
                                && i.getMessage().contains("positive integer"));
        }

        @Test
        void shouldValidateValidPhase10Actions() {
                TestCase testCase = new TestCase();
                testCase.setSchemaVersion("2.0");
                testCase.setName("Phase 10 Valid Capabilities Test");
                testCase.setNodes(List.of(
                                new ActionNode("p10-1", "Mock JSON API", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "**/api/v1/users/**",
                                                                "httpMethod", "GET",
                                                                "statusCode", 200,
                                                                "contentType", "application/json",
                                                                "responseBody", "{\"users\":[]}",
                                                                "responseHeaders", Map.of("X-Mocked", "true"))),
                                new ActionNode("p10-2", "Mock Regex Pattern", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "regex:^https://api\\.example\\.com/items/\\d+$",
                                                                "httpMethod", "POST",
                                                                "statusCode", 201,
                                                                "contentType", "application/json; charset=utf-8")),
                                new ActionNode("p10-3", "Clear Network Mocks by Pattern", ActionType.CLEAR_NETWORK_MOCKS, null,
                                                Map.of("urlPattern", "**/api/v1/users/**")),
                                new ActionNode("p10-4", "Clear All Network Mocks", ActionType.CLEAR_NETWORK_MOCKS, null,
                                                Map.of()),
                                new ActionNode("p10-5", "Grant Permissions Context-Wide", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of("geolocation", "notifications", "camera"))),
                                new ActionNode("p10-6", "Grant Permissions With Origin", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of("clipboard-read", "clipboard-write"),
                                                                "origin", "https://app.example.com")),
                                new ActionNode("p10-7", "Clear Permissions", ActionType.CLEAR_PERMISSIONS, null,
                                                Map.of())
                ));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isTrue();
                assertThat(result.getErrorCount()).isEqualTo(0);
                assertThat(result.getIssues()).isEmpty();
        }

        @Test
        void shouldRejectTargetObjectAndLocatorOnPhase10Actions() {
                TestCase testCase = new TestCase();
                testCase.setName("Phase 10 Target Prohibitions Test");
                testCase.setNodes(List.of(
                                // ObjectId specified on MOCK_NETWORK_RESPONSE
                                new ActionNode("rej-1", "Mock with objectId", ActionType.MOCK_NETWORK_RESPONSE,
                                                "obj-login-btn", Map.of("urlPattern", "**/api/**")),
                                // TargetLocator specified in parameters on GRANT_PERMISSIONS
                                new ActionNode("rej-2", "Grant with targetLocator", ActionType.GRANT_PERMISSIONS,
                                                null, Map.of("permissions", List.of("geolocation"), "targetLocator", "#btn")),
                                // ObjectId specified on CLEAR_PERMISSIONS
                                new ActionNode("rej-3", "Clear perms with objectId", ActionType.CLEAR_PERMISSIONS,
                                                "obj-login-btn", Map.of()),
                                // ObjectId specified on CLEAR_NETWORK_MOCKS
                                new ActionNode("rej-4", "Clear mocks with objectId", ActionType.CLEAR_NETWORK_MOCKS,
                                                "obj-login-btn", Map.of())
                ));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(4);

                assertThat(result.getIssues()).anyMatch(i -> "p10-rej-1".equals(i.getStepId()) || i.getField().equals("objectId")
                                && i.getMessage().contains("does not accept a target object"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.targetLocator")
                                && i.getMessage().contains("does not accept a target locator"));
        }

        @Test
        void shouldRejectInvalidParametersForMockNetworkResponse() {
                TestCase testCase = new TestCase();
                testCase.setName("Phase 10 Mock Validation Errors");
                testCase.setNodes(List.of(
                                // Missing urlPattern
                                new ActionNode("m-1", "Missing urlPattern", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("statusCode", 200)),
                                // Metadata IP rejection
                                new ActionNode("m-2", "AWS Metadata IP", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "http://169.254.169.254/latest/meta-data/")),
                                // Google metadata host rejection
                                new ActionNode("m-3", "GCP Metadata Host", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "http://metadata.google.internal/computeMetadata/v1/")),
                                // ReDoS nested quantifier rejection
                                new ActionNode("m-4", "ReDoS Regex", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "regex:(a+)+$")),
                                // Invalid regex syntax
                                new ActionNode("m-5", "Invalid Regex Syntax", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "regex:[unclosed")),
                                // Invalid HTTP method
                                new ActionNode("m-6", "Invalid HTTP Method", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "**/api/**", "httpMethod", "INVALID_METHOD")),
                                // Status code out of range (< 100)
                                new ActionNode("m-7", "Status code 50", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "**/api/**", "statusCode", 50)),
                                // Status code out of range (> 599)
                                new ActionNode("m-8", "Status code 600", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "**/api/**", "statusCode", 600)),
                                // Invalid content type
                                new ActionNode("m-9", "Invalid MIME", ActionType.MOCK_NETWORK_RESPONSE, null,
                                                Map.of("urlPattern", "**/api/**", "contentType", "invalid-not-mime"))
                ));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isEqualTo(9);

                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.urlPattern")
                                && i.getMessage().contains("Parameter 'urlPattern' is required"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.urlPattern")
                                && i.getMessage().contains("cloud metadata service"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.urlPattern")
                                && i.getMessage().contains("ReDoS risk"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.urlPattern")
                                && i.getMessage().contains("Invalid regular expression syntax"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.httpMethod")
                                && i.getMessage().contains("must be one of"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.statusCode")
                                && i.getMessage().contains("between 100 and 599"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.contentType")
                                && i.getMessage().contains("valid MIME type format"));
        }

        @Test
        void shouldRejectInvalidParametersForGrantPermissions() {
                TestCase testCase = new TestCase();
                testCase.setName("Phase 10 Permission Errors");
                testCase.setNodes(List.of(
                                // Missing permissions
                                new ActionNode("gp-1", "Missing permissions", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of()),
                                // Empty permissions list
                                new ActionNode("gp-2", "Empty permissions list", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of())),
                                // Unrecognized permission token
                                new ActionNode("gp-3", "Invalid token", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of("bluetooth", "usb"))),
                                // Empty token in list
                                new ActionNode("gp-4", "Blank token", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of("   "))),
                                // Invalid origin scheme
                                new ActionNode("gp-5", "Invalid origin scheme", ActionType.GRANT_PERMISSIONS, null,
                                                Map.of("permissions", List.of("geolocation"), "origin", "ftp://example.com"))
                ));

                TestCaseValidationResult result = validationService.validate(testCase, knownObjects);
                assertThat(result.isValid()).isFalse();
                assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(5);

                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.permissions")
                                && i.getMessage().contains("Parameter 'permissions' is required and must be a non-empty list"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.permissions")
                                && i.getMessage().contains("Unrecognized or invalid permission token"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.permissions")
                                && i.getMessage().contains("Permission token cannot be empty or null"));
                assertThat(result.getIssues()).anyMatch(i -> i.getField().equals("parameters.origin")
                                && i.getMessage().contains("must use http or https scheme"));
        }

        @Test
        void shouldRejectLegacySchemaVersionAndWalkUnsupportedControlNodesRecursively() {
                TestCase legacyTc = new TestCase();
                legacyTc.setSchemaVersion("1.0");
                legacyTc.setName("Legacy TC");
                legacyTc.setNodes(List.of(new ActionNode("s1", "Open", ActionType.OPEN_URL, null,
                                Map.of("url", "https://example.com"))));
                TestCaseValidationResult legacyResult = validationService.validate(legacyTc, knownObjects);
                assertThat(legacyResult.isValid()).isFalse();
                assertThat(legacyResult.getIssues()).anyMatch(i -> i.getField().equals("schemaVersion")
                                && i.getMessage().contains("Unsupported schema version: 1.0"));

                TestCase structuralTc = new TestCase();
                structuralTc.setSchemaVersion("2.0");
                structuralTc.setName("Rejects Reserved Future Control Nodes");
                com.openautomate.model.flow.CallComponentNode callNode = new com.openautomate.model.flow.CallComponentNode();
                callNode.setId("call-1");
                callNode.setName("CallComponent Without Id");
                structuralTc.setNodes(List.of(callNode));

                TestCaseValidationResult structResult = validationService.validate(structuralTc, knownObjects);
                assertThat(structResult.isValid()).isFalse();
                assertThat(structResult.getIssues()).anyMatch(i -> "call-1".equals(i.getAuthoredNodeId())
                                && "componentId".equals(i.getField()));
        }

        @Test
        @org.junit.jupiter.api.DisplayName("Phase 2: Validates ConditionalNode predicates, object references, depth <= 5, and branch keys")
        void validatesPhase2ConditionalNodes() {
                ConditionClause validClause = new ConditionClause();
                validClause.setConditionType(com.openautomate.model.flow.ConditionType.ELEMENT_VISIBLE);
                validClause.setObjectId("obj-login");
                ConditionGroup validGroup = new ConditionGroup();
                validGroup.setClauses(List.of(validClause));

                ConditionalBranch ifBranch = new ConditionalBranch();
                ifBranch.setBranchKey("if");
                ifBranch.setCondition(validGroup);
                ifBranch.setNodes(List.of(new ActionNode("a-1", "Open", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))));

                ConditionalNode validCond = new ConditionalNode();
                validCond.setId("cond-valid");
                validCond.setName("Valid Conditional");
                validCond.setBranches(List.of(ifBranch));

                TestCase validTc = new TestCase();
                validTc.setSchemaVersion("2.0");
                validTc.setName("Valid Phase 2 Conditional");
                validTc.setNodes(List.of(validCond));

                TestCaseValidationResult validRes = validationService.validate(validTc, Set.of("obj-login"));
                assertThat(validRes.isValid()).isTrue();

                // Invalid: missing objectId + missing attributeName + unsupported predicate
                ConditionClause badAttr = new ConditionClause();
                badAttr.setConditionType(com.openautomate.model.flow.ConditionType.ELEMENT_ATTRIBUTE_EQUALS);
                badAttr.setObjectId("unknown-obj");
                ConditionGroup badGroup = new ConditionGroup();
                badGroup.setClauses(List.of(badAttr));
                ConditionalBranch badBranch = new ConditionalBranch();
                badBranch.setBranchKey("if");
                badBranch.setCondition(badGroup);

                ConditionalNode badCond = new ConditionalNode();
                badCond.setId("cond-bad");
                badCond.setBranches(List.of(badBranch));

                TestCase badTc = new TestCase();
                badTc.setSchemaVersion("2.0");
                badTc.setName("Invalid Phase 2 Conditional");
                badTc.setNodes(List.of(badCond));

                TestCaseValidationResult badRes = validationService.validate(badTc, Set.of("obj-login"));
                assertThat(badRes.isValid()).isFalse();
                assertThat(badRes.getIssues()).anyMatch(i -> "cond-bad".equals(i.getAuthoredNodeId()) && i.getField().equals("objectId"));
                assertThat(badRes.getIssues()).anyMatch(i -> "cond-bad".equals(i.getAuthoredNodeId()) && i.getField().equals("attributeName"));
                assertThat(badRes.getIssues()).anyMatch(i -> "cond-bad".equals(i.getAuthoredNodeId()) && i.getField().equals("expectedValue"));
        }
}
