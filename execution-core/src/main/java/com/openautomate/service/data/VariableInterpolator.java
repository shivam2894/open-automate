package com.openautomate.service.data;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.model.TestStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluates and interpolates test parameters with dataset variable values (${variableName}).
 * Operates without mutating saved test case definitions on disk.
 * Enforces sensitive data masking for passwords, secrets, and tokens.
 */
@Component
public class VariableInterpolator {

    private static final Logger log = LoggerFactory.getLogger(VariableInterpolator.class);

    // Matches ${varName}, {varName}, ${data.varName}, or {data.varName}
    private static final Pattern VARIABLE_PATTERN = Pattern.compile("\\$?\\{([a-zA-Z0-9_.-]+)\\}");
    // Matches sensitive parameter names
    private static final Pattern SENSITIVE_KEY_PATTERN = Pattern.compile("(?i).*(password|passwd|pwd|secret|token).*");

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Checks if a variable or column name corresponds to sensitive credentials.
     */
    public static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        return SENSITIVE_KEY_PATTERN.matcher(key).matches();
    }

    /**
     * Interpolates ${variableName} expressions in a given string.
     * Prevents recursive interpolation by performing single-pass token replacement.
     *
     * @param input         the raw string containing potential ${var} tokens
     * @param rowVariables  the row data key-value pairs
     * @param columnMapping optional parameter-to-column mapping
     * @return interpolated string with variable values substituted
     */
    public String interpolate(String input, Map<String, String> rowVariables, Map<String, String> columnMapping) {
        if (input == null || !input.contains("{")) {
            return input;
        }

        Map<String, String> variables = rowVariables != null ? rowVariables : Collections.emptyMap();
        Map<String, String> mapping = columnMapping != null ? columnMapping : Collections.emptyMap();

        Matcher matcher = VARIABLE_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder();

        while (matcher.find()) {
            String token = matcher.group(1); // e.g., "username" or "data.username"
            String resolvedValue = resolveVariableValue(token, variables, mapping);

            if (resolvedValue != null) {
                // Escape replacement string to prevent regex group references ($1, etc.)
                matcher.appendReplacement(sb, Matcher.quoteReplacement(resolvedValue));
            } else {
                // Fallback: retain original ${token} if not present in dataset
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

    /**
     * Resolves the variable value by checking mapping, direct name, and 'data.' prefix.
     */
    public String resolveVariableValue(String token, Map<String, String> variables, Map<String, String> mapping) {
        if (token == null) return null;

        // 1. Check explicit mapping first (paramName -> columnName)
        if (mapping.containsKey(token)) {
            String mappedColumn = mapping.get(token);
            if (variables.containsKey(mappedColumn)) {
                String val = variables.get(mappedColumn);
                return val != null ? val : "";
            }
        }

        // 2. Direct variable match
        if (variables.containsKey(token)) {
            String val = variables.get(token);
            return val != null ? val : "";
        }

        // 3. If token starts with "data." (e.g. data.userEmail), try suffix
        if (token.startsWith("data.")) {
            String stripped = token.substring(5);
            if (mapping.containsKey(stripped)) {
                String mappedColumn = mapping.get(stripped);
                if (variables.containsKey(mappedColumn)) {
                    String val = variables.get(mappedColumn);
                    return val != null ? val : "";
                }
            }
            if (variables.containsKey(stripped)) {
                String val = variables.get(stripped);
                return val != null ? val : "";
            }
        }

        // 4. Case-insensitive lookup fallback
        for (Map.Entry<String, String> entry : variables.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(token)) {
                return entry.getValue() != null ? entry.getValue() : "";
            }
        }

        return null;
    }

    /**
     * Creates a deep-cloned TestStep with all string parameters interpolated with row variables.
     * The original TestStep definition remains untouched.
     */
    public TestStep interpolateStep(TestStep originalStep, Map<String, String> rowVariables, Map<String, String> columnMapping) {
        if (originalStep == null) return null;

        TestStep cloned = new TestStep();
        cloned.setId(originalStep.getId());
        cloned.setName(originalStep.getName());
        cloned.setAction(originalStep.getAction());
        cloned.setObjectId(originalStep.getObjectId());

        java.util.Set<String> sensitiveKeys = new java.util.LinkedHashSet<>(originalStep.getSensitiveParameterKeys());
        java.util.Set<String> nonSensitiveKeys = new java.util.LinkedHashSet<>(originalStep.getNonSensitiveParameterKeys());

        Map<String, Object> interpolatedParams = new LinkedHashMap<>();
        if (originalStep.getParameters() != null) {
            for (Map.Entry<String, Object> entry : originalStep.getParameters().entrySet()) {
                String paramKey = entry.getKey();
                Object originalVal = entry.getValue();
                interpolatedParams.put(paramKey, interpolateValue(originalVal, rowVariables, columnMapping));

                if (originalVal instanceof String strVal) {
                    java.util.regex.Matcher matcher = VARIABLE_PATTERN.matcher(strVal);
                    boolean foundSensitiveRef = false;
                    boolean foundAnyRef = false;
                    while (matcher.find()) {
                        foundAnyRef = true;
                        String token = matcher.group(1);
                        String mapped = columnMapping != null ? columnMapping.get(token) : null;
                        if (isSensitiveKey(token) || (mapped != null && isSensitiveKey(mapped))) {
                            foundSensitiveRef = true;
                            break;
                        }
                    }
                    if (foundSensitiveRef) {
                        sensitiveKeys.add(paramKey);
                        nonSensitiveKeys.remove(paramKey);
                    } else if (foundAnyRef && !sensitiveKeys.contains(paramKey)) {
                        nonSensitiveKeys.add(paramKey);
                    }
                }
            }
        }
        cloned.setParameters(interpolatedParams);
        cloned.setSensitiveParameterKeys(sensitiveKeys);
        cloned.setNonSensitiveParameterKeys(nonSensitiveKeys);

        return cloned;
    }

    @SuppressWarnings("unchecked")
    private Object interpolateValue(Object val, Map<String, String> rowVariables, Map<String, String> columnMapping) {
        if (val instanceof String) {
            return interpolate((String) val, rowVariables, columnMapping);
        } else if (val instanceof List<?>) {
            List<Object> interpolatedList = new ArrayList<>();
            for (Object item : (List<?>) val) {
                interpolatedList.add(interpolateValue(item, rowVariables, columnMapping));
            }
            return interpolatedList;
        } else if (val instanceof Map<?, ?>) {
            Map<String, Object> interpolatedMap = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) val).entrySet()) {
                interpolatedMap.put(String.valueOf(entry.getKey()), interpolateValue(entry.getValue(), rowVariables, columnMapping));
            }
            return interpolatedMap;
        }
        return val;
    }

    /**
     * Builds a JSON summary of the dataset row with sensitive values masked as [MASKED].
     */
    public String buildMaskedIterationSummary(Map<String, String> rowVariables) {
        if (rowVariables == null || rowVariables.isEmpty()) {
            return "{}";
        }

        Map<String, String> masked = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rowVariables.entrySet()) {
            String k = entry.getKey();
            String v = entry.getValue();
            if (isSensitiveKey(k)) {
                masked.put(k, "[MASKED]");
            } else {
                masked.put(k, v != null ? v : "");
            }
        }

        try {
            return objectMapper.writeValueAsString(masked);
        } catch (Exception ex) {
            return masked.toString();
        }
    }

    /**
     * Builds a JSON summary of the dataset row with sensitive values masked as [MASKED].
     * Alias for buildMaskedIterationSummary.
     */
    public String buildMaskedDataSummary(Map<String, String> rowVariables) {
        return buildMaskedIterationSummary(rowVariables);
    }

    /**
     * Prepares effective iteration variables combining the raw row variables with any mapped alias keys.
     */
    public Map<String, String> prepareIterationVariables(Map<String, String> rowVariables, Map<String, String> mapping) {
        if (rowVariables == null) {
            return Collections.emptyMap();
        }
        Map<String, String> combined = new LinkedHashMap<>(rowVariables);
        if (mapping != null) {
            for (Map.Entry<String, String> entry : mapping.entrySet()) {
                String paramName = entry.getKey();
                String colName = entry.getValue();
                if (rowVariables.containsKey(colName)) {
                    combined.put(paramName, rowVariables.get(colName));
                }
            }
        }
        return combined;
    }

    /**
     * Extracts all variable names referenced in test steps via ${varName} or ${data.varName}.
     */
    public static Set<String> extractVariableNames(List<TestStep> steps) {
        Set<String> variables = new LinkedHashSet<>();
        if (steps == null) return variables;
        for (TestStep step : steps) {
            if (step.getParameters() != null) {
                for (Object val : step.getParameters().values()) {
                    extractVariablesFromObject(val, variables, new LinkedHashSet<>());
                }
            }
        }
        return variables;
    }

    /**
     * Recursively extracts all variable names referenced across a canonical hierarchical
     * {@link com.openautomate.model.flow.TestNode} AST.
     */
    public static Set<String> extractVariableNamesFromNodes(List<com.openautomate.model.flow.TestNode> nodes) {
        return extractVariableNamesFromNodes(nodes, false);
    }

    /**
     * Extracts dataset variable names required from a Data Provider for a canonical {@code TestNode} AST.
     * Runtime variables assigned by {@link com.openautomate.model.flow.VariableNode}s are excluded unless
     * explicitly referenced with the {@code data.} prefix.
     */
    public static Set<String> extractRequiredDatasetVariableNamesFromNodes(List<com.openautomate.model.flow.TestNode> nodes) {
        return extractVariableNamesFromNodes(nodes, true);
    }

    private static Set<String> extractVariableNamesFromNodes(
            List<com.openautomate.model.flow.TestNode> nodes,
            boolean excludeRuntimeAssigned
    ) {
        Set<String> variables = new LinkedHashSet<>();
        Set<String> explicitDataVars = new LinkedHashSet<>();
        Set<String> assignedRuntimeVars = new LinkedHashSet<>();
        if (nodes == null || nodes.isEmpty()) {
            return variables;
        }
        com.openautomate.model.flow.TestNodeTreeWalker.walk(nodes, walked -> {
            com.openautomate.model.flow.TestNode node = walked.node();
            if (node instanceof com.openautomate.model.flow.ActionNode actionNode && actionNode.getParameters() != null) {
                for (Object val : actionNode.getParameters().values()) {
                    extractVariablesFromObject(val, variables, explicitDataVars);
                }
            } else if (node instanceof com.openautomate.model.flow.VariableNode varNode) {
                if (varNode.getVariableName() != null && !varNode.getVariableName().isBlank()) {
                    assignedRuntimeVars.add(varNode.getVariableName().trim());
                }
                if (varNode.getValue() != null) {
                    extractVariablesFromString(varNode.getValue(), variables, explicitDataVars);
                }
                if (varNode.getAttributeName() != null) {
                    extractVariablesFromString(varNode.getAttributeName(), variables, explicitDataVars);
                }
            } else if (node instanceof com.openautomate.model.flow.ConditionalNode condNode) {
                for (var b : condNode.getBranches()) {
                    if (b != null) extractVariablesFromConditionGroup(b.getCondition(), variables, explicitDataVars);
                }
            } else if (node instanceof com.openautomate.model.flow.WaitNode waitNode) {
                extractVariablesFromConditionGroup(waitNode.getCondition(), variables, explicitDataVars);
            } else if (node instanceof com.openautomate.model.flow.LoopNode loopNode) {
                extractVariablesFromConditionGroup(loopNode.getCondition(), variables, explicitDataVars);
            } else if (node instanceof com.openautomate.model.flow.CallComponentNode callNode && callNode.getInputBindings() != null) {
                for (Object val : callNode.getInputBindings().values()) {
                    extractVariablesFromObject(val, variables, explicitDataVars);
                }
            }
        });
        if (excludeRuntimeAssigned) {
            variables.removeAll(assignedRuntimeVars);
            variables.addAll(explicitDataVars);
        }
        return variables;
    }

    private static void extractVariablesFromConditionGroup(
            com.openautomate.model.flow.ConditionGroup group,
            Set<String> variables,
            Set<String> explicitDataVars) {
        if (group == null) return;
        for (var clause : group.getClauses()) {
            if (clause != null) {
                extractVariablesFromString(clause.getExpectedValue(), variables, explicitDataVars);
                extractVariablesFromString(clause.getAttributeName(), variables, explicitDataVars);
                if (clause.getVariableName() != null && !clause.getVariableName().isBlank()) {
                    String vn = clause.getVariableName().trim();
                    if (vn.startsWith("data.")) {
                        String stripped = vn.substring(5);
                        variables.add(stripped);
                        explicitDataVars.add(stripped);
                    } else {
                        variables.add(vn);
                    }
                }
            }
        }
        for (var nested : group.getNestedGroups()) {
            extractVariablesFromConditionGroup(nested, variables, explicitDataVars);
        }
    }

    private static void extractVariablesFromObject(Object val, Set<String> variables, Set<String> explicitDataVars) {
        if (val instanceof String) {
            extractVariablesFromString((String) val, variables, explicitDataVars);
        } else if (val instanceof List<?>) {
            for (Object item : (List<?>) val) {
                extractVariablesFromObject(item, variables, explicitDataVars);
            }
        } else if (val instanceof Map<?, ?>) {
            for (Object item : ((Map<?, ?>) val).values()) {
                extractVariablesFromObject(item, variables, explicitDataVars);
            }
        }
    }

    private static void extractVariablesFromString(String str, Set<String> variables, Set<String> explicitDataVars) {
        if (str == null || !str.contains("{")) return;
        Matcher matcher = VARIABLE_PATTERN.matcher(str);
        while (matcher.find()) {
            String token = matcher.group(1);
            if (token.startsWith("data.")) {
                String stripped = token.substring(5);
                variables.add(stripped);
                explicitDataVars.add(stripped);
            } else {
                variables.add(token);
            }
        }
    }
}
