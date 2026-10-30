package com.openautomate.service;

import com.openautomate.model.*;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Service providing in-depth structural, parameter, and reference validation
 * for OpenAutomate test cases without executing them.
 */
@Service
public class TestCaseValidationService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$");

    /**
     * Validates a test case against rules and a provided set of valid Object Repository IDs.
     */
    public TestCaseValidationResult validate(TestCase testCase, Set<String> existingObjectIds) {
        List<ValidationIssue> issues = new ArrayList<>();
        Set<String> knownObjects = existingObjectIds != null ? existingObjectIds : Collections.emptySet();

        // 1. Validate Schema Version
        if (testCase.getSchemaVersion() == null || testCase.getSchemaVersion().isBlank()) {
            issues.add(ValidationIssue.error(null, null, "schemaVersion", "Schema version is required"));
        } else if (!"1.0".equals(testCase.getSchemaVersion())) {
            issues.add(ValidationIssue.error(null, null, "schemaVersion", "Unsupported schema version: " + testCase.getSchemaVersion()));
        }

        // 2. Validate Name
        if (testCase.getName() == null || testCase.getName().isBlank()) {
            issues.add(ValidationIssue.error(null, null, "name", "Test case name is required"));
        } else {
            String trimmedName = testCase.getName().trim();
            if (trimmedName.length() > 120) {
                issues.add(ValidationIssue.error(null, null, "name", "Test case name cannot exceed 120 characters"));
            } else if (!NAME_PATTERN.matcher(trimmedName).matches()) {
                issues.add(ValidationIssue.error(null, null, "name",
                        "Test case name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space"));
            }
        }

        // 3. Validate Steps
        List<TestStep> steps = testCase.getSteps();
        if (steps == null || steps.isEmpty()) {
            issues.add(ValidationIssue.warning(null, null, "steps", "Test case currently contains no steps (draft mode)"));
        } else {
            Set<String> seenStepIds = new HashSet<>();

            for (int i = 0; i < steps.size(); i++) {
                TestStep step = steps.get(i);
                int stepIndex = i + 1;
                String stepId = step.getId();

                // Step ID validation
                if (stepId == null || stepId.isBlank()) {
                    issues.add(ValidationIssue.error(null, stepIndex, "id", "Step #" + stepIndex + " is missing a unique step ID"));
                } else {
                    if (!seenStepIds.add(stepId)) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "id", "Duplicate step ID '" + stepId + "' found in step #" + stepIndex));
                    }
                }

                // Action type validation
                ActionType action = step.getAction();
                if (action == null) {
                    issues.add(ValidationIssue.error(stepId, stepIndex, "action", "Action type is required for step #" + stepIndex));
                    continue;
                }

                Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
                String objectId = step.getObjectId();

                // Object-based checks
                if (action.requiresObject()) {
                    if (objectId == null || objectId.isBlank()) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Action '" + action + "' requires a valid Object Repository reference"));
                    } else if (!knownObjects.contains(objectId)) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Referenced object ID '" + objectId + "' does not exist in the Object Repository"));
                    }
                } else {
                    if (objectId != null && !objectId.isBlank()) {
                        issues.add(ValidationIssue.warning(stepId, stepIndex, "objectId",
                                "Action '" + action + "' does not utilize an Object Repository reference"));
                    }
                }

                // Action-specific parameter checks
                switch (action) {
                    case OPEN_URL:
                        Object urlObj = params.get("url");
                        if (urlObj == null || urlObj.toString().isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                    "Parameter 'url' is required for OPEN_URL"));
                        } else {
                            String urlStr = urlObj.toString().trim();
                            if (urlStr.contains("${")) {
                                // Variable parameterized URL (e.g., ${targetUrl} or https://${env}.example.com)
                                if (urlStr.startsWith("http://")) {
                                    issues.add(ValidationIssue.warning(stepId, stepIndex, "parameters.url",
                                            "URL uses unencrypted HTTP; HTTPS is recommended"));
                                }
                            } else {
                                try {
                                    URI uri = URI.create(urlStr);
                                    String scheme = uri.getScheme();
                                    if (scheme == null) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                                "Invalid URL format: missing protocol scheme (e.g., https://) in '" + urlStr + "'"));
                                    } else if (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                                "Unsupported protocol scheme '" + scheme + "'. Supported schemes: http, https"));
                                    } else if (scheme.equalsIgnoreCase("http")) {
                                        issues.add(ValidationIssue.warning(stepId, stepIndex, "parameters.url",
                                                "URL uses unencrypted HTTP; HTTPS is recommended"));
                                    }
                                } catch (Exception ex) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                            "Invalid URL syntax: " + ex.getMessage()));
                                }
                            }
                        }
                        break;

                    case SET_TEXT:
                        Object textObj = params.get("text");
                        if (textObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.text",
                                    "Parameter 'text' is required for SET_TEXT"));
                        }
                        break;

                    case SELECT_OPTION:
                        Object optValObj = params.get("optionValue");
                        Object optLblObj = params.get("optionLabel");
                        boolean hasVal = optValObj != null && !optValObj.toString().isBlank();
                        boolean hasLbl = optLblObj != null && !optLblObj.toString().isBlank();
                        if (!hasVal && !hasLbl) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Parameter 'optionValue' or 'optionLabel' is required for SELECT_OPTION"));
                        }
                        break;

                    case PRESS_KEY:
                        Object keyObj = params.get("key");
                        if (keyObj == null || keyObj.toString().isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.key",
                                    "Parameter 'key' is required for PRESS_KEY"));
                        } else {
                            String keyStr = keyObj.toString().trim();
                            if (!keyStr.equalsIgnoreCase("Enter")) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.key",
                                        "Unsupported key '" + keyStr + "' for PRESS_KEY. Only 'Enter' is supported in this stage."));
                            }
                        }
                        break;

                    case VERIFY_TEXT:
                    case VERIFY_TEXT_EQUALS:
                        Object expectedTextObj = params.get("expectedText");
                        if (expectedTextObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedText",
                                    "Parameter 'expectedText' is required for " + action));
                        }
                        break;

                    case CLICK:
                    case CLEAR_TEXT:
                    case VERIFY_ELEMENT_VISIBLE:
                        // No extra required parameters
                        break;
                }
            }
        }

        return new TestCaseValidationResult(issues);
    }
}
