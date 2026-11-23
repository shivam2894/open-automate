package com.openautomate.service;

import com.openautomate.model.*;
import com.openautomate.service.execution.KeyboardKeyValidator;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.ResourceSecurityException;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Service providing in-depth structural, parameter, and reference validation
 * for OpenAutomate test cases without executing them.
 */
@Service
public class TestCaseValidationService {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$");

    private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_TIME_MIN = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_TIME_SEC = DateTimeFormatter.ofPattern("HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DT_MIN = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DT_SEC = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private static final Set<String> PHASE10_ALLOWED_HTTP_METHODS = Set.of(
            "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "*"
    );
    private static final Set<String> PHASE10_CANONICAL_PERMISSIONS = Set.of(
            "geolocation", "notifications", "camera", "microphone",
            "clipboard-read", "clipboard-write", "midi"
    );
    private static final Pattern MIME_TYPE_PATTERN = Pattern.compile(
            "^[a-zA-Z0-9_+.-]+/[a-zA-Z0-9_+.-]+(?:;\\s*[^;=]+=[^;]+)*$"
    );
    private static final Pattern REDOS_CATASTROPHIC_PATTERN = Pattern.compile(
            "(\\([^)]*[+*][^)]*\\)[+*])|([+*]{2,})|(\\([^)]*\\)[+*][+*])|(\\([^)]*[+*][^)]*\\)\\{[0-9]+,[^}]*\\})"
    );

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
                if (action.isAdvancedBrowserCapability()) {
                    if (objectId != null && !objectId.isBlank()) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Action '" + action + "' is a browser-context action and does not accept a target object"));
                    }
                    if (params.containsKey("targetLocator") && params.get("targetLocator") != null && !String.valueOf(params.get("targetLocator")).isBlank()) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.targetLocator",
                                "Action '" + action + "' is a browser-context action and does not accept a target locator"));
                    }
                } else if (action == ActionType.SWITCH_FRAME) {
                    if (objectId != null && !objectId.isBlank() && !knownObjects.contains(objectId)) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Referenced target object ID '" + objectId + "' does not exist in the Object Repository"));
                    }
                } else if (action == ActionType.SWITCH_TO_PARENT_FRAME) {
                    if (objectId != null && !objectId.isBlank()) {
                        issues.add(ValidationIssue.warning(stepId, stepIndex, "objectId",
                                "Action 'SWITCH_TO_PARENT_FRAME' does not utilize an Object Repository reference"));
                    }
                } else if (action.requiresObject()) {
                    if (objectId == null || objectId.isBlank()) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Action '" + action + "' requires a valid Object Repository reference"));
                    } else if (!knownObjects.contains(objectId)) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Referenced object ID '" + objectId + "' does not exist in the Object Repository"));
                    }
                } else if (action == ActionType.PRESS_KEY || action == ActionType.SCROLL_PAGE || action == ActionType.HANDLE_DIALOG || action == ActionType.WAIT_FOR_NETWORK_RESPONSE) {
                    if (objectId != null && !objectId.isBlank() && !knownObjects.contains(objectId)) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "objectId",
                                "Referenced target object ID '" + objectId + "' does not exist in the Object Repository"));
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
                        if (params.containsKey("typingDelayMs") && params.get("typingDelayMs") != null) {
                            try {
                                int delay = Integer.parseInt(String.valueOf(params.get("typingDelayMs")).trim());
                                if (delay < 0) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.typingDelayMs",
                                            "Parameter 'typingDelayMs' cannot be negative"));
                                }
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.typingDelayMs",
                                        "Parameter 'typingDelayMs' must be a valid integer"));
                            }
                        }
                        break;

                    case SELECT_OPTION:
                        boolean hasVal = params.containsKey("optionValue") && params.get("optionValue") != null && !String.valueOf(params.get("optionValue")).isBlank();
                        boolean hasLbl = params.containsKey("optionLabel") && params.get("optionLabel") != null && !String.valueOf(params.get("optionLabel")).isBlank();
                        boolean hasIdx = params.containsKey("optionIndex") && params.get("optionIndex") != null;
                        boolean hasVals = params.containsKey("optionValues") && params.get("optionValues") instanceof List<?> list && !list.isEmpty();
                        boolean hasLbls = params.containsKey("optionLabels") && params.get("optionLabels") instanceof List<?> list && !list.isEmpty();
                        boolean hasIdxs = params.containsKey("optionIndexes") && params.get("optionIndexes") instanceof List<?> list && !list.isEmpty();
                        if (!hasVal && !hasLbl && !hasIdx && !hasVals && !hasLbls && !hasIdxs) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Parameter 'optionValue' or 'optionLabel' is required for SELECT_OPTION"));
                        }
                        break;

                    case SELECT_CUSTOM_OPTION:
                        Object trigObj = params.get("triggerObjectId");
                        if (trigObj == null || String.valueOf(trigObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.triggerObjectId",
                                    "Parameter 'triggerObjectId' is required for SELECT_CUSTOM_OPTION"));
                        } else if (!knownObjects.contains(String.valueOf(trigObj))) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.triggerObjectId",
                                    "Referenced trigger object ID '" + trigObj + "' does not exist in the Object Repository"));
                        }

                        boolean hasOptTxt = params.containsKey("optionText") && params.get("optionText") != null && !String.valueOf(params.get("optionText")).isBlank();
                        boolean hasOptObjId = params.containsKey("optionObjectId") && params.get("optionObjectId") != null && !String.valueOf(params.get("optionObjectId")).isBlank();
                        if (hasOptTxt == hasOptObjId) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Choose exactly one of 'optionText' or 'optionObjectId' for SELECT_CUSTOM_OPTION"));
                        } else if (hasOptObjId && !knownObjects.contains(String.valueOf(params.get("optionObjectId")))) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.optionObjectId",
                                    "Referenced option object ID '" + params.get("optionObjectId") + "' does not exist in the Object Repository"));
                        }
                        break;

                    case SET_CHECKED:
                        if (!params.containsKey("checked") || params.get("checked") == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.checked",
                                    "Parameter 'checked' is required for SET_CHECKED"));
                        }
                        break;

                    case SET_RANGE_VALUE:
                        Object rangeVal = params.get("value");
                        if (rangeVal == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                    "Parameter 'value' is required for SET_RANGE_VALUE"));
                        } else {
                            try {
                                Double.parseDouble(String.valueOf(rangeVal).trim());
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                        "Parameter 'value' for SET_RANGE_VALUE must be numeric"));
                            }
                        }
                        break;

                    case SET_COLOR:
                        Object colorVal = params.containsKey("color") ? params.get("color") : params.get("value");
                        if (colorVal == null || String.valueOf(colorVal).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                    "Parameter 'value' or 'color' is required for SET_COLOR"));
                        } else {
                            String cStr = String.valueOf(colorVal).trim();
                            if (!cStr.matches("^#[0-9a-fA-F]{6}$")) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                        "Parameter 'value' for SET_COLOR must be in 7-character hexadecimal format (#rrggbb)"));
                            }
                        }
                        break;

                    case SET_DATE_TIME:
                        Object dtVal = params.get("value");
                        if (dtVal == null || String.valueOf(dtVal).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                    "Parameter 'value' is required for SET_DATE_TIME"));
                        } else {
                            String dtStr = String.valueOf(dtVal).trim();
                            if (!dtStr.contains("${") && !isValidStrictIsoDateTime(dtStr)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                        "Parameter 'value' for SET_DATE_TIME must be a valid ISO-8601 calendar date, time, or date-time"));
                            }
                        }
                        break;

                    case VERIFY_SELECTED_OPTION:
                        int verifyModes = 0;
                        if (params.containsKey("expectedValue") && params.get("expectedValue") != null && !String.valueOf(params.get("expectedValue")).isBlank()) verifyModes++;
                        if (params.containsKey("expectedLabel") && params.get("expectedLabel") != null && !String.valueOf(params.get("expectedLabel")).isBlank()) verifyModes++;
                        if (params.containsKey("expectedIndex") && params.get("expectedIndex") != null) verifyModes++;
                        if (params.containsKey("expectedValues") && params.get("expectedValues") instanceof List<?> list && !list.isEmpty()) verifyModes++;
                        if (params.containsKey("expectedLabels") && params.get("expectedLabels") instanceof List<?> list && !list.isEmpty()) verifyModes++;
                        if (params.containsKey("expectedIndexes") && params.get("expectedIndexes") instanceof List<?> list && !list.isEmpty()) verifyModes++;

                        if (verifyModes == 0) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Parameter 'expectedValue', 'expectedLabel', or 'expectedIndex' is required for VERIFY_SELECTED_OPTION"));
                        } else if (verifyModes > 1) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Choose exactly one of expectedValue, expectedLabel, expectedIndex, expectedValues, expectedLabels, or expectedIndexes for VERIFY_SELECTED_OPTION"));
                        }

                        for (String k : List.of("expectedValues", "expectedLabels", "expectedIndexes")) {
                            if (params.get(k) instanceof List<?> list) {
                                Set<Object> unique = new HashSet<>(list);
                                if (unique.size() < list.size()) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters." + k,
                                            "Parameter '" + k + "' cannot contain duplicate entries"));
                                }
                            }
                        }
                        break;

                    case PRESS_KEY:
                        Object keyObj = params.get("key");
                        if (keyObj == null || keyObj.toString().isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.key",
                                    "Parameter 'key' is required for PRESS_KEY"));
                        } else {
                            String keyStr = keyObj.toString().trim();
                            if (!keyStr.contains("${")) {
                                try {
                                    KeyboardKeyValidator.validateAndNormalizeKey(keyStr);
                                } catch (IllegalArgumentException iae) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.key", iae.getMessage()));
                                }
                            }
                        }
                        break;

                    case DRAG_TO:
                        Object destObj = params.get("destinationObjectId");
                        if (destObj == null || String.valueOf(destObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.destinationObjectId",
                                    "Parameter 'destinationObjectId' is required for DRAG_TO"));
                        } else {
                            String destId = String.valueOf(destObj).trim();
                            if (destId.equals(objectId)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.destinationObjectId",
                                        "Action DRAG_TO cannot specify the same element as both source and destination: '" + destId + "'"));
                            } else if (!knownObjects.contains(destId)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.destinationObjectId",
                                        "Referenced destination object ID '" + destId + "' does not exist in the Object Repository"));
                            }
                        }
                        break;

                    case SCROLL_PAGE:
                        boolean hasDir = params.containsKey("direction") && params.get("direction") != null && !String.valueOf(params.get("direction")).isBlank();
                        boolean hasDeltaX = params.containsKey("deltaX") && params.get("deltaX") != null;
                        boolean hasDeltaY = params.containsKey("deltaY") && params.get("deltaY") != null;
                        if (!hasDir && !hasDeltaX && !hasDeltaY) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SCROLL_PAGE requires either 'direction' or 'deltaX'/'deltaY' parameters"));
                        }
                        if (hasDir) {
                            String dir = String.valueOf(params.get("direction")).trim().toUpperCase(Locale.ROOT);
                            if (!dir.contains("${") && !Set.of("DOWN", "UP", "LEFT", "RIGHT").contains(dir)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.direction",
                                        "Invalid scroll direction '" + dir + "'. Supported directions: DOWN, UP, LEFT, RIGHT"));
                            }
                            if (params.containsKey("amount") && params.get("amount") != null) {
                                try {
                                    int amt = Integer.parseInt(String.valueOf(params.get("amount")).trim());
                                    if (amt < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.amount",
                                                "Parameter 'amount' cannot be negative"));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.amount",
                                            "Parameter 'amount' must be an integer"));
                                }
                            }
                        }
                        break;

                    case UPLOAD_FILE:
                        boolean isClear = Boolean.parseBoolean(String.valueOf(params.get("clear")));
                        boolean isUnassociated = Boolean.parseBoolean(String.valueOf(params.get("unassociated")));
                        Object recFile = params.get("recordedFileName");
                        Object upFp = params.get("filePath");
                        Object upFps = params.get("filePaths");
                        boolean hasUpFp = upFp != null && !String.valueOf(upFp).isBlank();
                        boolean hasUpFps = upFps instanceof List<?> upList && !upList.isEmpty();

                        if (isUnassociated || (recFile != null && !String.valueOf(recFile).isBlank() && !hasUpFp && !hasUpFps)) {
                            issues.add(ValidationIssue.warning(stepId, stepIndex, "parameters.filePath",
                                    "File upload step requires explicit project resource association before execution"));
                        }

                        if (isClear && (hasUpFp || hasUpFps)) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action UPLOAD_FILE parameters are mutually exclusive: specify either 'clear' or 'filePath'/'filePaths', not both"));
                        } else if (!isClear && !isUnassociated && (recFile == null || String.valueOf(recFile).isBlank())) {
                            if (!hasUpFp && !hasUpFps && !params.containsKey("filePaths")) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                        "Action UPLOAD_FILE requires 'filePath', 'filePaths', or 'clear' parameter"));
                            } else if (hasUpFp && hasUpFps) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                        "Action UPLOAD_FILE parameters are mutually exclusive: specify either 'filePath' or 'filePaths', not both"));
                            }
                        }

                        if (!isUnassociated && params.containsKey("filePaths") && params.get("filePaths") instanceof List<?> emptyList && emptyList.isEmpty()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths",
                                    "Parameter 'filePaths' must not be empty"));
                        }

                        if (hasUpFp) {
                            validateResourcePathSecurity(stepId, stepIndex, "parameters.filePath", String.valueOf(upFp).trim(), issues);
                        }
                        if (hasUpFps && upFps instanceof List<?> fList) {
                            Set<String> seenPaths = new HashSet<>();
                            for (int idx = 0; idx < fList.size(); idx++) {
                                Object item = fList.get(idx);
                                String itemStr = item != null ? String.valueOf(item).trim() : "";
                                if (itemStr.isBlank()) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths[" + idx + "]",
                                            "File path entry in 'filePaths' must not be blank"));
                                } else if (!seenPaths.add(itemStr)) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths",
                                            "Duplicate file path detected in 'filePaths': '" + itemStr + "'"));
                                } else {
                                    validateResourcePathSecurity(stepId, stepIndex, "parameters.filePaths[" + idx + "]", itemStr, issues);
                                }
                            }
                        }
                        break;

                    case VERIFY_TEXT: {
                        Object expectedTextObj = params.get("expectedText");
                        if (expectedTextObj == null || String.valueOf(expectedTextObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedText",
                                    "Parameter 'expectedText' is required for VERIFY_TEXT"));
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "CONTAINS", "NOT_CONTAINS", "MATCHES_REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_TEXT. Supported modes: EQUALS, CONTAINS, NOT_CONTAINS, MATCHES_REGEX"));
                            }
                        }
                        if (params.containsKey("textSource") && params.get("textSource") != null) {
                            String src = String.valueOf(params.get("textSource")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("INNER_TEXT", "TEXT_CONTENT").contains(src)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.textSource",
                                        "Invalid text source '" + src + "' for VERIFY_TEXT. Supported sources: INNER_TEXT, TEXT_CONTENT"));
                            }
                        }
                        break;
                    }

                    case VERIFY_ATTRIBUTE: {
                        Object attrObj = params.get("attributeName");
                        if (attrObj == null || String.valueOf(attrObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.attributeName",
                                    "Parameter 'attributeName' is required for VERIFY_ATTRIBUTE"));
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "CONTAINS", "NOT_CONTAINS", "EXISTS", "ABSENT", "MATCHES_REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_ATTRIBUTE. Supported modes: EQUALS, CONTAINS, NOT_CONTAINS, EXISTS, ABSENT, MATCHES_REGEX"));
                            }
                        }
                        break;
                    }

                    case VERIFY_INPUT_VALUE: {
                        Object expectedValObj = params.get("expectedValue");
                        if (expectedValObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedValue",
                                    "Parameter 'expectedValue' is required for VERIFY_INPUT_VALUE"));
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "CONTAINS", "NOT_CONTAINS", "MATCHES_REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_INPUT_VALUE. Supported modes: EQUALS, CONTAINS, NOT_CONTAINS, MATCHES_REGEX"));
                            }
                        }
                        break;
                    }

                    case VERIFY_ELEMENT_COUNT: {
                        Object countObj = params.get("expectedCount");
                        if (countObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedCount",
                                    "Parameter 'expectedCount' is required for VERIFY_ELEMENT_COUNT"));
                        } else {
                            try {
                                int count = Integer.parseInt(String.valueOf(countObj).trim());
                                if (count < 0) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedCount",
                                            "Parameter 'expectedCount' must be an integer >= 0 for VERIFY_ELEMENT_COUNT"));
                                }
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedCount",
                                        "Parameter 'expectedCount' must be a valid integer for VERIFY_ELEMENT_COUNT"));
                            }
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "GREATER_THAN", "LESS_THAN", "AT_LEAST", "AT_MOST").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_ELEMENT_COUNT. Supported modes: EQUALS, GREATER_THAN, LESS_THAN, AT_LEAST, AT_MOST"));
                            }
                        }
                        break;
                    }

                    case VERIFY_PAGE_TITLE: {
                        Object titleObj = params.get("expectedTitle");
                        if (titleObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedTitle",
                                    "Parameter 'expectedTitle' is required for VERIFY_PAGE_TITLE"));
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "CONTAINS", "NOT_CONTAINS", "MATCHES_REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_PAGE_TITLE. Supported modes: EQUALS, CONTAINS, NOT_CONTAINS, MATCHES_REGEX"));
                            }
                        }
                        break;
                    }

                    case VERIFY_URL: {
                        Object expectedUrlObj = params.get("expectedUrl");
                        if (expectedUrlObj == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedUrl",
                                    "Parameter 'expectedUrl' is required for VERIFY_URL"));
                        }
                        if (params.containsKey("comparisonMode") && params.get("comparisonMode") != null) {
                            String mode = String.valueOf(params.get("comparisonMode")).trim().toUpperCase(Locale.ROOT);
                            if (!Set.of("EQUALS", "CONTAINS", "NOT_CONTAINS", "MATCHES_REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.comparisonMode",
                                        "Invalid comparison mode '" + mode + "' for VERIFY_URL. Supported modes: EQUALS, CONTAINS, NOT_CONTAINS, MATCHES_REGEX"));
                            }
                        }
                        break;
                    }

                    case VERIFY_ELEMENT_PRESENT:
                    case VERIFY_ELEMENT_NOT_PRESENT:
                    case VERIFY_ELEMENT_VISIBLE:
                    case VERIFY_ELEMENT_NOT_VISIBLE:
                    case VERIFY_ELEMENT_ENABLED:
                    case VERIFY_ELEMENT_DISABLED:
                    case VERIFY_CHECKED:
                    case VERIFY_NOT_CHECKED:
                    case VERIFY_RADIO_SELECTED:
                    case VERIFY_RADIO_NOT_SELECTED:
                    case CLICK:
                    case CLEAR_TEXT:
                    case CLOSE_TAB:
                    case SWITCH_TO_MAIN_TAB:
                        // Target element presence validated by requiresObject(); no extra required parameters
                        break;

                    case HANDLE_DIALOG:
                        if (params.containsKey("operation") && params.get("operation") != null) {
                            String op = String.valueOf(params.get("operation")).trim().toLowerCase(Locale.ROOT);
                            if (!op.contains("${") && !Set.of("accept", "dismiss").contains(op)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.operation",
                                        "Invalid dialog operation '" + op + "'. Supported operations: accept, dismiss"));
                            }
                        }
                        if (params.containsKey("dialogType") && params.get("dialogType") != null) {
                            String dt = String.valueOf(params.get("dialogType")).trim().toLowerCase(Locale.ROOT);
                            if (!dt.contains("${") && !Set.of("alert", "confirm", "prompt", "beforeunload").contains(dt)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.dialogType",
                                        "Invalid dialog type '" + dt + "'. Supported types: alert, confirm, prompt, beforeunload"));
                            }
                        }
                        if (params.containsKey("messageMatchMode") && params.get("messageMatchMode") != null) {
                            String mode = String.valueOf(params.get("messageMatchMode")).trim().toUpperCase(Locale.ROOT);
                            if (!mode.contains("${") && !Set.of("CONTAINS", "EQUALS", "REGEX").contains(mode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.messageMatchMode",
                                        "Invalid message match mode '" + mode + "'. Supported modes: CONTAINS, EQUALS, REGEX"));
                            }
                            if ("REGEX".equals(mode) && params.containsKey("expectedMessage") && params.get("expectedMessage") != null) {
                                String regex = String.valueOf(params.get("expectedMessage"));
                                if (!regex.contains("${")) {
                                    try {
                                        Pattern.compile(regex);
                                    } catch (java.util.regex.PatternSyntaxException pse) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedMessage",
                                                "Invalid regex pattern in expectedMessage: " + pse.getMessage()));
                                    }
                                }
                            }
                        }
                        break;

                    case SELECT_FILE_CHOOSER:
                        Object fcFilePathObj = params.get("filePath");
                        Object fcFilePathsObj = params.get("filePaths");
                        boolean fcHasFilePath = fcFilePathObj != null && !String.valueOf(fcFilePathObj).isBlank();
                        boolean fcHasFilePaths = fcFilePathsObj instanceof List<?> fcList && !fcList.isEmpty();

                        if (!fcHasFilePath && !fcHasFilePaths) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SELECT_FILE_CHOOSER requires either 'filePath' or 'filePaths' parameter"));
                        } else if (fcHasFilePath && fcHasFilePaths) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SELECT_FILE_CHOOSER parameters are mutually exclusive: specify either 'filePath' or 'filePaths', not both"));
                        } else if (fcHasFilePath) {
                            validateResourcePathSecurity(stepId, stepIndex, "parameters.filePath", String.valueOf(fcFilePathObj).trim(), issues);
                        } else if (fcFilePathsObj instanceof List<?> list) {
                            if (list.isEmpty()) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths",
                                        "Parameter 'filePaths' must not be empty"));
                            } else {
                                Set<String> seen = new HashSet<>();
                                for (int k = 0; k < list.size(); k++) {
                                    Object item = list.get(k);
                                    if (item == null || String.valueOf(item).isBlank()) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths[" + k + "]",
                                                "File path entry in 'filePaths' must not be blank"));
                                    } else {
                                        String itemStr = String.valueOf(item).trim();
                                        if (!seen.add(itemStr)) {
                                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.filePaths",
                                                    "Duplicate file path detected in 'filePaths': '" + itemStr + "'"));
                                        } else {
                                            validateResourcePathSecurity(stepId, stepIndex, "parameters.filePaths[" + k + "]", itemStr, issues);
                                        }
                                    }
                                }
                            }
                        }
                        break;

                    case SWITCH_TAB:
                        boolean hasTabId = params.containsKey("tabId") && params.get("tabId") != null && !String.valueOf(params.get("tabId")).isBlank();
                        boolean hasTabIndex = params.containsKey("tabIndex") && params.get("tabIndex") != null && !String.valueOf(params.get("tabIndex")).isBlank();
                        boolean hasTitle = params.containsKey("title") && params.get("title") != null && !String.valueOf(params.get("title")).isBlank();
                        boolean hasUrlPattern = params.containsKey("urlPattern") && params.get("urlPattern") != null && !String.valueOf(params.get("urlPattern")).isBlank();

                        if (!hasTabId && !hasTabIndex && !hasTitle && !hasUrlPattern) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SWITCH_TAB requires at least one selector criterion ('tabId', 'tabIndex', 'title', or 'urlPattern')"));
                        }
                        if (hasTabIndex) {
                            String idxStr = String.valueOf(params.get("tabIndex")).trim();
                            if (!idxStr.contains("${")) {
                                try {
                                    int idx = Integer.parseInt(idxStr);
                                    if (idx < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.tabIndex",
                                                "Parameter 'tabIndex' must be non-negative, got: " + idx));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.tabIndex",
                                            "Parameter 'tabIndex' must be a valid integer: " + idxStr));
                                }
                            }
                        }
                        if (hasUrlPattern) {
                            String urlPat = String.valueOf(params.get("urlPattern")).trim();
                            if (!urlPat.contains("${")) {
                                try {
                                    Pattern.compile(urlPat);
                                } catch (java.util.regex.PatternSyntaxException pse) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                            "Invalid regex pattern in urlPattern: " + pse.getMessage()));
                                }
                            }
                        }
                        break;

                    case DOWNLOAD_FILE:
                        Long minBytes = null;
                        Long maxBytes = null;
                        if (params.containsKey("minSizeBytes") && params.get("minSizeBytes") != null) {
                            String minStr = String.valueOf(params.get("minSizeBytes")).trim();
                            if (!minStr.contains("${")) {
                                try {
                                    minBytes = Long.parseLong(minStr);
                                    if (minBytes < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.minSizeBytes",
                                                "Parameter 'minSizeBytes' cannot be negative"));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.minSizeBytes",
                                            "Parameter 'minSizeBytes' must be a valid integer/long"));
                                }
                            }
                        }
                        if (params.containsKey("maxSizeBytes") && params.get("maxSizeBytes") != null) {
                            String maxStr = String.valueOf(params.get("maxSizeBytes")).trim();
                            if (!maxStr.contains("${")) {
                                try {
                                    maxBytes = Long.parseLong(maxStr);
                                    if (maxBytes < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.maxSizeBytes",
                                                "Parameter 'maxSizeBytes' cannot be negative"));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.maxSizeBytes",
                                            "Parameter 'maxSizeBytes' must be a valid integer/long"));
                                }
                            }
                        }
                        if (minBytes != null && maxBytes != null && minBytes > maxBytes) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.minSizeBytes",
                                    "minSizeBytes (" + minBytes + ") cannot exceed maxSizeBytes (" + maxBytes + ")"));
                        }
                        break;

                    case SWITCH_FRAME:
                        boolean sfHasObjectId = objectId != null && !objectId.isBlank();
                        boolean sfHasIndex = params.containsKey("frameIndex") && params.get("frameIndex") != null && !String.valueOf(params.get("frameIndex")).isBlank();
                        boolean sfHasName = params.containsKey("frameName") && params.get("frameName") != null && !String.valueOf(params.get("frameName")).isBlank();
                        boolean sfHasUrl = params.containsKey("urlPattern") && params.get("urlPattern") != null && !String.valueOf(params.get("urlPattern")).isBlank();

                        int sfCriteriaCount = 0;
                        if (sfHasObjectId) sfCriteriaCount++;
                        if (sfHasIndex) sfCriteriaCount++;
                        if (sfHasName) sfCriteriaCount++;
                        if (sfHasUrl) sfCriteriaCount++;

                        if (sfCriteriaCount == 0) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SWITCH_FRAME requires one of 'objectId', 'frameIndex', 'frameName', or 'urlPattern'"));
                        } else if (sfCriteriaCount > 1) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Action SWITCH_FRAME criteria ('objectId', 'frameIndex', 'frameName', 'urlPattern') are mutually exclusive"));
                        }

                        if (sfHasIndex) {
                            String idxStr = String.valueOf(params.get("frameIndex")).trim();
                            if (!idxStr.contains("${")) {
                                try {
                                    int idx = Integer.parseInt(idxStr);
                                    if (idx < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.frameIndex",
                                                "Parameter 'frameIndex' must be non-negative, got: " + idx));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.frameIndex",
                                            "Parameter 'frameIndex' must be a valid integer: " + idxStr));
                                }
                            }
                        }

                        if (sfHasUrl) {
                            String urlPat = String.valueOf(params.get("urlPattern")).trim();
                            if (!urlPat.contains("${")) {
                                try {
                                    Pattern.compile(urlPat);
                                } catch (java.util.regex.PatternSyntaxException pse) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                            "Invalid regex pattern in urlPattern: " + pse.getMessage()));
                                }
                            }
                        }
                        break;

                    case SWITCH_TO_PARENT_FRAME:
                        // No extra parameters required
                        break;

                    case WAIT_FOR_ELEMENT_VISIBLE:
                    case WAIT_FOR_ELEMENT_HIDDEN:
                    case WAIT_FOR_ELEMENT_PRESENT:
                    case WAIT_FOR_ELEMENT_ABSENT:
                    case WAIT_FOR_ELEMENT_ENABLED:
                    case WAIT_FOR_ELEMENT_DISABLED:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        break;

                    case WAIT_FOR_ELEMENT_STABLE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (params.containsKey("stabilityWindowMs") && params.get("stabilityWindowMs") != null) {
                            String winStr = String.valueOf(params.get("stabilityWindowMs")).trim();
                            if (!winStr.contains("${")) {
                                try {
                                    int win = Integer.parseInt(winStr);
                                    if (win <= 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.stabilityWindowMs",
                                                "Parameter 'stabilityWindowMs' must be a positive integer, got: " + win));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.stabilityWindowMs",
                                            "Parameter 'stabilityWindowMs' must be a valid integer: " + winStr));
                                }
                            }
                        }
                        break;

                    case WAIT_FOR_TEXT:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (!params.containsKey("expectedText") || params.get("expectedText") == null) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.expectedText",
                                    "Parameter 'expectedText' is required for WAIT_FOR_TEXT"));
                        }
                        break;

                    case WAIT_FOR_ATTRIBUTE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (!params.containsKey("attributeName") || params.get("attributeName") == null || String.valueOf(params.get("attributeName")).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.attributeName",
                                    "Parameter 'attributeName' is required for WAIT_FOR_ATTRIBUTE"));
                        }
                        break;

                    case WAIT_FOR_URL:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        boolean hasUrl = (params.containsKey("url") && params.get("url") != null && !String.valueOf(params.get("url")).isBlank())
                                || (params.containsKey("targetUrl") && params.get("targetUrl") != null && !String.valueOf(params.get("targetUrl")).isBlank());
                        if (!hasUrl) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                    "Parameter 'url' is required for WAIT_FOR_URL"));
                        } else if ("REGEX".equalsIgnoreCase(String.valueOf(params.get("matchType")))) {
                            String urlPat = String.valueOf(params.get("url") != null ? params.get("url") : params.get("targetUrl")).trim();
                            if (!urlPat.contains("${")) {
                                try {
                                    Pattern.compile(urlPat);
                                } catch (java.util.regex.PatternSyntaxException pse) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.url",
                                            "Invalid regex pattern in url: " + pse.getMessage()));
                                }
                            }
                        }
                        break;

                    case WAIT_FOR_PAGE_READINESS:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (params.containsKey("state") && params.get("state") != null) {
                            String state = String.valueOf(params.get("state")).trim().toUpperCase();
                            if (!"DOMCONTENTLOADED".equals(state) && !"LOAD".equals(state) && !"NETWORKIDLE".equals(state)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.state",
                                        "Parameter 'state' must be one of: DOMCONTENTLOADED, LOAD, NETWORKIDLE; got: " + state));
                            }
                        }
                        break;

                    case WAIT_FOR_FUNCTION:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (!params.containsKey("predicate") || params.get("predicate") == null || String.valueOf(params.get("predicate")).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.predicate",
                                    "Parameter 'predicate' is required for WAIT_FOR_FUNCTION"));
                        } else {
                            String pred = String.valueOf(params.get("predicate"));
                            if (pred.length() > 2048) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.predicate",
                                        "Parameter 'predicate' exceeds maximum length of 2048 characters"));
                            }
                        }
                        break;

                    case WAIT_FOR_NETWORK_RESPONSE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        if (!params.containsKey("urlPattern") || params.get("urlPattern") == null || String.valueOf(params.get("urlPattern")).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                    "Parameter 'urlPattern' is required for WAIT_FOR_NETWORK_RESPONSE"));
                        }
                        break;

                    case SET_CONTENTEDITABLE_TEXT:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        String ceMode = params.get("mode") != null ? String.valueOf(params.get("mode")).trim().toUpperCase() : "REPLACE";
                        if (!Set.of("REPLACE", "APPEND", "PREPEND", "CLEAR", "INSERT_HTML").contains(ceMode)) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.mode",
                                    "Parameter 'mode' must be one of: REPLACE, APPEND, PREPEND, CLEAR, INSERT_HTML; got: " + ceMode));
                        }
                        if (!"CLEAR".equals(ceMode)) {
                            Object text = params.get("text");
                            Object html = params.get("html");
                            if ((text == null || String.valueOf(text).isBlank()) && (html == null || String.valueOf(html).isBlank())) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.text",
                                        "Parameter 'text' or 'html' is required for SET_CONTENTEDITABLE_TEXT when mode is " + ceMode));
                            }
                            if ("INSERT_HTML".equals(ceMode) && html != null) {
                                String hStr = String.valueOf(html);
                                if (!hStr.contains("${")) {
                                    if (hStr.toLowerCase().contains("<script") || hStr.toLowerCase().contains("<iframe") || hStr.toLowerCase().contains("javascript:")) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.html",
                                                "Prohibited unsafe tag or scheme detected in parameter 'html' for SET_CONTENTEDITABLE_TEXT"));
                                    }
                                }
                            }
                        }
                        if (params.containsKey("typingDelayMs") && params.get("typingDelayMs") != null) {
                            String dStr = String.valueOf(params.get("typingDelayMs")).trim();
                            if (!dStr.contains("${")) {
                                try {
                                    int delay = Integer.parseInt(dStr);
                                    if (delay < 0 || delay > 1000) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.typingDelayMs",
                                                "Parameter 'typingDelayMs' must be between 0 and 1000; got: " + delay));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.typingDelayMs",
                                            "Parameter 'typingDelayMs' must be numeric: " + dStr));
                                }
                            }
                        }
                        break;

                    case FORMAT_RICH_TEXT:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        Object cmd = params.get("command");
                        if (cmd == null || String.valueOf(cmd).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.command",
                                    "Parameter 'command' is required for FORMAT_RICH_TEXT"));
                        } else {
                            String cmdStr = String.valueOf(cmd).trim().toUpperCase();
                            if (!Set.of("BOLD", "ITALIC", "UNDERLINE", "STRIKETHROUGH", "ORDERED_LIST", "UNORDERED_LIST", "LINK", "CLEAR_FORMAT").contains(cmdStr)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.command",
                                        "Unsupported formatting command '" + cmdStr + "' for FORMAT_RICH_TEXT"));
                            } else if ("LINK".equals(cmdStr)) {
                                Object linkUrl = params.get("linkUrl");
                                if (linkUrl == null || String.valueOf(linkUrl).isBlank()) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.linkUrl",
                                            "Parameter 'linkUrl' is required for command LINK in FORMAT_RICH_TEXT"));
                                } else if (String.valueOf(linkUrl).toLowerCase().startsWith("javascript:")) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.linkUrl",
                                            "Dangerous URI scheme detected in linkUrl for FORMAT_RICH_TEXT"));
                                }
                            }
                        }
                        break;

                    case SELECT_COMBOBOX_OPTION: {
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        String cbMode = params.get("selectionMode") != null ? String.valueOf(params.get("selectionMode")).trim().toUpperCase() : "SINGLE";
                        if (!Set.of("SINGLE", "MULTI", "SELECT_ALL", "CLEAR_ALL").contains(cbMode)) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.selectionMode",
                                    "Parameter 'selectionMode' must be one of: SINGLE, MULTI, SELECT_ALL, CLEAR_ALL; got: " + cbMode));
                        }
                        if ("SINGLE".equals(cbMode)) {
                            boolean hasCbTxt = params.containsKey("optionText") && params.get("optionText") != null && !String.valueOf(params.get("optionText")).isBlank();
                            boolean hasCbIdx = params.containsKey("optionIndex") && params.get("optionIndex") != null;
                            if (!hasCbTxt && !hasCbIdx) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.optionText",
                                        "Choose at least one of 'optionText' or 'optionIndex' for SELECT_COMBOBOX_OPTION"));
                            }
                            if (hasCbIdx) {
                                String idxStr = String.valueOf(params.get("optionIndex")).trim();
                                if (!idxStr.contains("${")) {
                                    try {
                                        int oi = Integer.parseInt(idxStr);
                                        if (oi < 0) {
                                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.optionIndex",
                                                    "Parameter 'optionIndex' must be non-negative; got: " + oi));
                                        }
                                    } catch (NumberFormatException nfe) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.optionIndex",
                                                "Parameter 'optionIndex' must be numeric: " + idxStr));
                                    }
                                }
                            }
                        } else if ("MULTI".equals(cbMode)) {
                            Object values = params.get("optionValues");
                            boolean hasCbVals = values instanceof List<?> list && !list.isEmpty();
                            boolean hasCbTxt = params.containsKey("optionText") && params.get("optionText") != null && !String.valueOf(params.get("optionText")).isBlank();
                            if (!hasCbVals && !hasCbTxt) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.optionValues",
                                        "Parameter 'optionValues' or 'optionText' is required for SELECT_COMBOBOX_OPTION in MULTI mode"));
                            }
                        }
                        break;
                    }

                    case SELECT_CALENDAR_DATE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        Object dateObj = params.get("date");
                        if (dateObj == null || String.valueOf(dateObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.date",
                                    "Parameter 'date' is required for SELECT_CALENDAR_DATE"));
                        } else {
                            String dStr = String.valueOf(dateObj).trim();
                            if (!dStr.contains("${")) {
                                if (!dStr.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.date",
                                            "Parameter 'date' must be in YYYY-MM-DD format; got: " + dStr));
                                } else {
                                    try {
                                        java.time.LocalDate.parse(dStr);
                                    } catch (java.time.format.DateTimeParseException dtpe) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.date",
                                                "Parameter 'date' is not a valid calendar date: " + dStr));
                                    }
                                }
                            }
                        }
                        if (params.containsKey("endDate") && params.get("endDate") != null) {
                            String endStr = String.valueOf(params.get("endDate")).trim();
                            if (!endStr.contains("${")) {
                                if (!endStr.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.endDate",
                                            "Parameter 'endDate' must be in YYYY-MM-DD format; got: " + endStr));
                                } else {
                                    try {
                                        java.time.LocalDate ed = java.time.LocalDate.parse(endStr);
                                        if (dateObj != null) {
                                            String dStr = String.valueOf(dateObj).trim();
                                            if (!dStr.contains("${") && dStr.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                                                try {
                                                    java.time.LocalDate d = java.time.LocalDate.parse(dStr);
                                                    if (ed.isBefore(d)) {
                                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.endDate",
                                                                "Parameter 'endDate' (" + endStr + ") cannot precede 'date' (" + dStr + ")"));
                                                    }
                                                } catch (Exception ignored) {}
                                            }
                                        }
                                    } catch (java.time.format.DateTimeParseException dtpe) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.endDate",
                                                "Parameter 'endDate' is not a valid calendar date: " + endStr));
                                    }
                                }
                            }
                        }
                        if (params.containsKey("interactionMode") && params.get("interactionMode") != null) {
                            String iMode = String.valueOf(params.get("interactionMode")).trim().toUpperCase();
                            if (!Set.of("AUTO", "CALENDAR_ONLY", "DIRECT_ONLY").contains(iMode)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.interactionMode",
                                        "Parameter 'interactionMode' must be one of: AUTO, CALENDAR_ONLY, DIRECT_ONLY; got: " + iMode));
                            }
                        }
                        break;

                    case SET_SLIDER_VALUE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        Object sVal = params.get("value");
                        if (sVal == null || String.valueOf(sVal).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                    "Parameter 'value' is required for SET_SLIDER_VALUE"));
                        } else {
                            String svStr = String.valueOf(sVal).trim();
                            if (!svStr.contains("${")) {
                                try {
                                    Double.parseDouble(svStr);
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.value",
                                            "Parameter 'value' for SET_SLIDER_VALUE must be numeric: " + svStr));
                                }
                            }
                        }
                        if (params.containsKey("handle") && params.get("handle") != null) {
                            String hStr = String.valueOf(params.get("handle")).trim().toUpperCase();
                            if (!Set.of("PRIMARY", "START", "END", "MIN", "MAX").contains(hStr)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.handle",
                                        "Parameter 'handle' must be one of: PRIMARY, START, END, MIN, MAX; got: " + hStr));
                            }
                        }
                        if (params.containsKey("interactionMode") && params.get("interactionMode") != null) {
                            String smStr = String.valueOf(params.get("interactionMode")).trim().toUpperCase();
                            if (!Set.of("AUTO", "DRAG", "KEYBOARD", "VALUE_PROPERTY").contains(smStr)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.interactionMode",
                                        "Parameter 'interactionMode' must be one of: AUTO, DRAG, KEYBOARD, VALUE_PROPERTY; got: " + smStr));
                            }
                        }
                        if (params.containsKey("tolerance") && params.get("tolerance") != null) {
                            String tolStr = String.valueOf(params.get("tolerance")).trim();
                            if (!tolStr.contains("${")) {
                                try {
                                    double tol = Double.parseDouble(tolStr);
                                    if (tol < 0.0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.tolerance",
                                                "Parameter 'tolerance' must be non-negative; got: " + tol));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.tolerance",
                                            "Parameter 'tolerance' must be numeric: " + tolStr));
                                }
                            }
                        }
                        break;

                    case INTERACT_TABLE_CELL:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        boolean hasRowIdx = params.containsKey("rowIndex") && params.get("rowIndex") != null;
                        boolean hasRowMatch = params.containsKey("rowMatchColumn") && params.containsKey("rowMatchValue");
                        boolean hasRowKey = params.containsKey("rowKey") && params.get("rowKey") != null && !String.valueOf(params.get("rowKey")).isBlank();
                        if (!hasRowIdx && !hasRowMatch && !hasRowKey) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.rowIndex",
                                    "Either 'rowIndex', 'rowKey', or ('rowMatchColumn' and 'rowMatchValue') is required for INTERACT_TABLE_CELL"));
                        }
                        if (hasRowIdx) {
                            String rStr = String.valueOf(params.get("rowIndex")).trim();
                            if (!rStr.contains("${")) {
                                try {
                                    int r = Integer.parseInt(rStr);
                                    if (r < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.rowIndex",
                                                "Parameter 'rowIndex' must be non-negative; got: " + r));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.rowIndex",
                                            "Parameter 'rowIndex' must be numeric: " + rStr));
                                }
                            }
                        }
                        boolean hasColIdx = params.containsKey("columnIndex") && params.get("columnIndex") != null;
                        boolean hasColHdr = params.containsKey("columnHeader") && params.get("columnHeader") != null && !String.valueOf(params.get("columnHeader")).isBlank();
                        if (!hasColIdx && !hasColHdr) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.columnHeader",
                                    "Either 'columnIndex' or 'columnHeader' is required for INTERACT_TABLE_CELL"));
                        }
                        if (hasColIdx) {
                            String cStr = String.valueOf(params.get("columnIndex")).trim();
                            if (!cStr.contains("${")) {
                                try {
                                    int c = Integer.parseInt(cStr);
                                    if (c < 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.columnIndex",
                                                "Parameter 'columnIndex' must be non-negative; got: " + c));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.columnIndex",
                                            "Parameter 'columnIndex' must be numeric: " + cStr));
                                }
                            }
                        }
                        if (params.containsKey("operation") && params.get("operation") != null) {
                            String op = String.valueOf(params.get("operation")).trim().toUpperCase();
                            if (!Set.of("CLICK", "DOUBLE_CLICK", "RIGHT_CLICK", "HOVER", "SET_VALUE", "CLEAR", "VERIFY_VALUE", "SELECT_ROW", "READ", "GET_TEXT").contains(op)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.operation",
                                        "Parameter 'operation' must be one of: CLICK, DOUBLE_CLICK, RIGHT_CLICK, HOVER, SET_VALUE, CLEAR, VERIFY_VALUE, SELECT_ROW, READ, GET_TEXT; got: " + op));
                            } else if ("SET_VALUE".equals(op)) {
                                Object cellVal = params.get("cellValue");
                                if (cellVal == null) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.cellValue",
                                            "Parameter 'cellValue' is required when operation is SET_VALUE in INTERACT_TABLE_CELL"));
                                }
                            } else if ("VERIFY_VALUE".equals(op)) {
                                if (!params.containsKey("cellValue") && !params.containsKey("expectedValue")) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.cellValue",
                                            "Parameter 'cellValue' or 'expectedValue' is required when operation is VERIFY_VALUE in INTERACT_TABLE_CELL"));
                                }
                            }
                        }
                        if (params.containsKey("commitMode") && params.get("commitMode") != null) {
                            String cm = String.valueOf(params.get("commitMode")).trim().toUpperCase();
                            if (!Set.of("AUTO", "ENTER", "TAB", "BLUR", "CLICK_OUTSIDE", "SUBMIT", "ESCAPE", "CANCEL", "NONE").contains(cm)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.commitMode",
                                        "Parameter 'commitMode' must be one of: AUTO, ENTER, TAB, BLUR, CLICK_OUTSIDE, SUBMIT, ESCAPE, CANCEL, NONE; got: " + cm));
                            }
                        }
                        break;

                    case EXPAND_TREE_NODE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        Object expPath = params.get("nodePath");
                        if (expPath == null || (expPath instanceof List<?> el && el.isEmpty()) || String.valueOf(expPath).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.nodePath",
                                    "Parameter 'nodePath' is required for EXPAND_TREE_NODE"));
                        }
                        if (params.containsKey("desiredState") && params.get("desiredState") != null) {
                            String ds = String.valueOf(params.get("desiredState")).trim().toUpperCase();
                            if (!Set.of("EXPAND", "COLLAPSE", "TOGGLE").contains(ds)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.desiredState",
                                        "Parameter 'desiredState' must be one of: EXPAND, COLLAPSE, TOGGLE; got: " + ds));
                            }
                        }
                        if (params.containsKey("lazyLoadTimeoutMs") && params.get("lazyLoadTimeoutMs") != null) {
                            String llStr = String.valueOf(params.get("lazyLoadTimeoutMs")).trim();
                            if (!llStr.contains("${")) {
                                try {
                                    int ll = Integer.parseInt(llStr);
                                    if (ll <= 0) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.lazyLoadTimeoutMs",
                                                "Parameter 'lazyLoadTimeoutMs' must be a positive integer, got: " + ll));
                                    }
                                } catch (NumberFormatException nfe) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.lazyLoadTimeoutMs",
                                            "Parameter 'lazyLoadTimeoutMs' must be a valid integer: " + llStr));
                                }
                            }
                        }
                        break;

                    case SELECT_TREE_NODE:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        Object selPath = params.get("nodePath");
                        if (selPath == null || (selPath instanceof List<?> sl && sl.isEmpty()) || String.valueOf(selPath).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.nodePath",
                                    "Parameter 'nodePath' is required for SELECT_TREE_NODE"));
                        }
                        if (params.containsKey("selectionMode") && params.get("selectionMode") != null) {
                            String sm = String.valueOf(params.get("selectionMode")).trim().toUpperCase();
                            if (!Set.of("SELECT", "DESELECT", "TOGGLE", "CHECK", "UNCHECK", "SINGLE", "MULTI", "DOUBLE_CLICK").contains(sm)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.selectionMode",
                                        "Parameter 'selectionMode' must be one of: SELECT, DESELECT, TOGGLE, CHECK, UNCHECK, SINGLE, MULTI, DOUBLE_CLICK; got: " + sm));
                            }
                        }
                        break;

                    case SCROLL_TO_VIRTUAL_ITEM:
                        validateTimeoutParameter(stepId, stepIndex, params, issues);
                        boolean hasVTxt = params.containsKey("targetText") && params.get("targetText") != null && !String.valueOf(params.get("targetText")).isBlank();
                        boolean hasVSel = params.containsKey("targetSelector") && params.get("targetSelector") != null && !String.valueOf(params.get("targetSelector")).isBlank();
                        boolean hasVKey = params.containsKey("itemKey") && params.get("itemKey") != null && !String.valueOf(params.get("itemKey")).isBlank();
                        int targets = (hasVTxt ? 1 : 0) + (hasVSel ? 1 : 0) + (hasVKey ? 1 : 0);
                        if (targets != 1) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters",
                                    "Choose exactly one of 'targetText', 'targetSelector', or 'itemKey' for SCROLL_TO_VIRTUAL_ITEM"));
                        }
                        if (params.containsKey("direction") && params.get("direction") != null) {
                            String dir = String.valueOf(params.get("direction")).trim().toUpperCase();
                            if (!Set.of("DOWN", "UP", "RIGHT", "LEFT").contains(dir)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.direction",
                                        "Parameter 'direction' must be one of: DOWN, UP, RIGHT, LEFT; got: " + dir));
                            }
                        }
                        if (params.containsKey("alignment") && params.get("alignment") != null) {
                            String al = String.valueOf(params.get("alignment")).trim().toUpperCase();
                            if (!Set.of("START", "CENTER", "END", "NEAREST").contains(al)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.alignment",
                                        "Parameter 'alignment' must be one of: START, CENTER, END, NEAREST; got: " + al));
                            }
                        }
                        if (params.containsKey("maxScrollIterations") && params.get("maxScrollIterations") != null) {
                            try {
                                int iter = Integer.parseInt(String.valueOf(params.get("maxScrollIterations")).trim());
                                if (iter < 1 || iter > 100) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.maxScrollIterations",
                                            "Parameter 'maxScrollIterations' must be between 1 and 100; got: " + iter));
                                }
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.maxScrollIterations",
                                        "Parameter 'maxScrollIterations' must be an integer; got: " + params.get("maxScrollIterations")));
                            }
                        }
                        if (params.containsKey("scrollDelta") && params.get("scrollDelta") != null) {
                            try {
                                int delta = Integer.parseInt(String.valueOf(params.get("scrollDelta")).trim());
                                if (delta <= 0) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.scrollDelta",
                                            "Parameter 'scrollDelta' must be a positive integer; got: " + delta));
                                }
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.scrollDelta",
                                        "Parameter 'scrollDelta' must be an integer: " + params.get("scrollDelta")));
                            }
                        }
                        break;

                    case MOCK_NETWORK_RESPONSE:
                        Object urlPatternObj = params.get("urlPattern");
                        if (urlPatternObj == null || String.valueOf(urlPatternObj).isBlank()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                    "Parameter 'urlPattern' is required for MOCK_NETWORK_RESPONSE"));
                        } else {
                            String pattern = String.valueOf(urlPatternObj).trim();
                            String lowerPattern = pattern.toLowerCase();
                            if (lowerPattern.contains("169.254.169.254") || lowerPattern.contains("metadata.google.internal")
                                    || lowerPattern.contains("100.100.100.200") || lowerPattern.contains("169.254.")) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                        "Targeting cloud metadata service ('" + pattern + "') is strictly prohibited"));
                            }
                            if (pattern.startsWith("regex:")) {
                                String rawRegex = pattern.substring(6);
                                try {
                                    Pattern.compile(rawRegex);
                                    if (REDOS_CATASTROPHIC_PATTERN.matcher(rawRegex).find()) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                                "Regular expression contains potentially catastrophic nested quantifiers (ReDoS risk): " + rawRegex));
                                    }
                                } catch (Exception ex) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                            "Invalid regular expression syntax in urlPattern: " + ex.getMessage()));
                                }
                            }
                        }

                        if (params.containsKey("httpMethod") && params.get("httpMethod") != null) {
                            String method = String.valueOf(params.get("httpMethod")).trim().toUpperCase();
                            if (!PHASE10_ALLOWED_HTTP_METHODS.contains(method)) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.httpMethod",
                                        "Parameter 'httpMethod' must be one of: GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS, *; got: " + params.get("httpMethod")));
                            }
                        }

                        if (params.containsKey("statusCode") && params.get("statusCode") != null) {
                            try {
                                int code = Integer.parseInt(String.valueOf(params.get("statusCode")).trim());
                                if (code < 100 || code > 599) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.statusCode",
                                            "Parameter 'statusCode' must be between 100 and 599; got: " + code));
                                }
                            } catch (NumberFormatException nfe) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.statusCode",
                                        "Parameter 'statusCode' must be a valid integer: " + params.get("statusCode")));
                            }
                        }

                        if (params.containsKey("contentType") && params.get("contentType") != null) {
                            String ct = String.valueOf(params.get("contentType")).trim();
                            if (ct.isBlank() || !MIME_TYPE_PATTERN.matcher(ct).matches()) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.contentType",
                                        "Parameter 'contentType' must be a valid MIME type format (e.g. 'application/json'); got: " + ct));
                            }
                        }
                        break;

                    case CLEAR_NETWORK_MOCKS:
                        if (params.containsKey("urlPattern") && params.get("urlPattern") != null && !String.valueOf(params.get("urlPattern")).isBlank()) {
                            String clearPattern = String.valueOf(params.get("urlPattern")).trim();
                            String lowerClear = clearPattern.toLowerCase();
                            if (lowerClear.contains("169.254.169.254") || lowerClear.contains("metadata.google.internal")
                                    || lowerClear.contains("100.100.100.200") || lowerClear.contains("169.254.")) {
                                issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                        "Targeting cloud metadata service ('" + clearPattern + "') is strictly prohibited"));
                            }
                            if (clearPattern.startsWith("regex:")) {
                                String rawRegex = clearPattern.substring(6);
                                try {
                                    Pattern.compile(rawRegex);
                                    if (REDOS_CATASTROPHIC_PATTERN.matcher(rawRegex).find()) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                                "Regular expression contains potentially catastrophic nested quantifiers (ReDoS risk): " + rawRegex));
                                    }
                                } catch (Exception ex) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.urlPattern",
                                            "Invalid regular expression syntax in urlPattern: " + ex.getMessage()));
                                }
                            }
                        }
                        break;

                    case GRANT_PERMISSIONS:
                        Object permissionsObj = params.get("permissions");
                        if (!(permissionsObj instanceof List<?>) || ((List<?>) permissionsObj).isEmpty()) {
                            issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.permissions",
                                    "Parameter 'permissions' is required and must be a non-empty list"));
                        } else {
                            List<?> permList = (List<?>) permissionsObj;
                            for (Object permItem : permList) {
                                if (permItem == null || permItem.toString().isBlank()) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.permissions",
                                            "Permission token cannot be empty or null"));
                                } else {
                                    String permToken = permItem.toString().trim().toLowerCase();
                                    if (!PHASE10_CANONICAL_PERMISSIONS.contains(permToken)) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.permissions",
                                                "Unrecognized or invalid permission token: '" + permItem + "'. Supported tokens: "
                                                        + String.join(", ", PHASE10_CANONICAL_PERMISSIONS)));
                                    }
                                }
                            }
                        }
                        if (params.containsKey("origin") && params.get("origin") != null && !String.valueOf(params.get("origin")).isBlank()) {
                            String originStr = String.valueOf(params.get("origin")).trim();
                            if (!originStr.contains("${")) {
                                try {
                                    URI originUri = URI.create(originStr);
                                    String originScheme = originUri.getScheme();
                                    if (originScheme == null || (!originScheme.equalsIgnoreCase("http") && !originScheme.equalsIgnoreCase("https"))) {
                                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.origin",
                                                "Origin URL must use http or https scheme; got: " + originStr));
                                    }
                                } catch (Exception ex) {
                                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.origin",
                                            "Invalid origin URL syntax: " + ex.getMessage()));
                                }
                            }
                        }
                        break;

                    case CLEAR_PERMISSIONS:
                        break;
                }
            }
        }

        return new TestCaseValidationResult(issues);
    }

    private void validateTimeoutParameter(String stepId, Integer stepIndex, Map<String, Object> params, List<ValidationIssue> issues) {
        if (params.containsKey("timeoutMs") && params.get("timeoutMs") != null) {
            String tStr = String.valueOf(params.get("timeoutMs")).trim();
            if (!tStr.contains("${")) {
                try {
                    int t = Integer.parseInt(tStr);
                    if (t <= 0) {
                        issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.timeoutMs",
                                "Parameter 'timeoutMs' must be a positive integer, got: " + t));
                    }
                } catch (NumberFormatException nfe) {
                    issues.add(ValidationIssue.error(stepId, stepIndex, "parameters.timeoutMs",
                            "Parameter 'timeoutMs' must be a valid integer: " + tStr));
                }
            }
        }
    }

    private static boolean isValidStrictIsoDateTime(String val) {
        if (val == null || val.isBlank()) return false;
        try { LocalDate.parse(val, STRICT_DATE); return true; } catch (DateTimeParseException ignored) {}
        try { LocalTime.parse(val, STRICT_TIME_MIN); return true; } catch (DateTimeParseException ignored) {}
        try { LocalTime.parse(val, STRICT_TIME_SEC); return true; } catch (DateTimeParseException ignored) {}
        try { LocalDateTime.parse(val, STRICT_DT_MIN); return true; } catch (DateTimeParseException ignored) {}
        try { LocalDateTime.parse(val, STRICT_DT_SEC); return true; } catch (DateTimeParseException ignored) {}
        return false;
    }

    private void validateResourcePathSecurity(String stepId, Integer stepIndex, String field, String pathStr, List<ValidationIssue> issues) {
        if (pathStr == null || pathStr.isBlank()) return;
        if (pathStr.contains("\0")) {
            issues.add(ValidationIssue.error(stepId, stepIndex, field, "Resource path contains illegal null byte character"));
            return;
        }
        if (pathStr.contains("${")) {
            return;
        }
        try {
            new ProjectResourcePathValidator().validateRelativeReference(pathStr);
        } catch (ResourceSecurityException rse) {
            issues.add(ValidationIssue.error(stepId, stepIndex, field, rse.getMessage()));
        }
    }
}
