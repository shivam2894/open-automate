package com.openautomate.service.execution.assertion;

import com.openautomate.model.ActionType;

import java.util.*;

/**
 * Genuinely deep-immutable execution snapshot for a test step execution or Data Provider iteration.
 * Recursively copies nested maps, lists, sets, and arrays, preserving null parameter values
 * while preventing post-construction or accessor-driven mutation.
 */
public record ResolvedStepContext(
    String stepId,
    int stepIndex,
    String name,
    ActionType action,
    String targetObjectId,
    Map<String, Object> resolvedParameters,
    Set<String> sensitiveParameterKeys,
    Map<String, ParameterSensitivity> parameterSensitivities,
    int dataIterationIndex
) {
    public ResolvedStepContext {
        resolvedParameters = deepUnmodifiableCopy(resolvedParameters);

        Set<String> sensKeys = new LinkedHashSet<>();
        if (sensitiveParameterKeys != null) {
            sensKeys.addAll(sensitiveParameterKeys);
        }

        Map<String, ParameterSensitivity> sensMap = new LinkedHashMap<>();
        if (parameterSensitivities != null) {
            for (Map.Entry<String, ParameterSensitivity> e : parameterSensitivities.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    sensMap.put(e.getKey(), e.getValue());
                    if (e.getValue() == ParameterSensitivity.SENSITIVE) {
                        sensKeys.add(e.getKey());
                    }
                }
            }
        }
        for (String k : sensKeys) {
            sensMap.putIfAbsent(k, ParameterSensitivity.SENSITIVE);
        }

        sensitiveParameterKeys = Collections.unmodifiableSet(sensKeys);
        parameterSensitivities = Collections.unmodifiableMap(sensMap);
    }

    public static ResolvedStepContext fromTestStep(com.openautomate.model.TestStep step, int stepIndex, int dataIterationIndex,
                                                   Set<String> sensitiveKeys, Map<String, ParameterSensitivity> sensitivities) {
        return new ResolvedStepContext(
                step != null ? step.getId() : null,
                stepIndex,
                step != null ? step.getName() : null,
                step != null ? step.getAction() : null,
                step != null ? step.getObjectId() : null,
                step != null ? step.getParameters() : null,
                sensitiveKeys,
                sensitivities,
                dataIterationIndex
        );
    }

    public boolean isParameterExplicitlySensitive(String key) {
        if (key == null) return false;
        return parameterSensitivities.get(key) == ParameterSensitivity.SENSITIVE
                || sensitiveParameterKeys.contains(key);
    }

    public boolean isParameterExplicitlyNonSensitive(String key) {
        if (key == null) return false;
        return parameterSensitivities.get(key) == ParameterSensitivity.NON_SENSITIVE;
    }

    public boolean isParameterSensitivityUnknown(String key) {
        if (key == null) return true;
        ParameterSensitivity s = parameterSensitivities.get(key);
        return s == null || s == ParameterSensitivity.UNKNOWN;
    }

    @SuppressWarnings("unchecked")
    public <T> T getParameter(String key, Class<T> targetType, T defaultValue) {
        if (resolvedParameters == null || key == null) return defaultValue;
        Object val = resolvedParameters.get(key);
        if (val == null) return defaultValue;
        if (targetType.isInstance(val)) return (T) val;
        if (targetType == String.class) return (T) String.valueOf(val);
        if (targetType == Integer.class && val instanceof Number num) return (T) Integer.valueOf(num.intValue());
        if (targetType == Long.class && val instanceof Number num) return (T) Long.valueOf(num.longValue());
        if (targetType == Boolean.class) return (T) Boolean.valueOf(String.valueOf(val));
        return defaultValue;
    }

    private static Map<String, Object> deepUnmodifiableCopy(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        Set<String> normalizedKeys = new HashSet<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey() != null) {
                String keyStr = entry.getKey();
                String normalizedKey = keyStr.toLowerCase(Locale.ROOT);
                if (!normalizedKeys.add(normalizedKey)) {
                    throw new IllegalArgumentException(
                            "Map key collision detected during parameter normalization: key '" + keyStr + "' conflicts with an existing case-normalized key '" + normalizedKey + "'."
                    );
                }
                copy.put(keyStr, deepCopyValue(entry.getValue()));
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Object deepCopyValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> nested = new LinkedHashMap<>();
            Set<String> normalizedKeys = new HashSet<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() != null) {
                    String keyStr = String.valueOf(e.getKey());
                    String normalizedKey = keyStr.toLowerCase(Locale.ROOT);
                    if (!normalizedKeys.add(normalizedKey)) {
                        throw new IllegalArgumentException(
                                "Map key collision detected during parameter normalization: key '" + keyStr + "' conflicts with an existing case-normalized key '" + normalizedKey + "'."
                        );
                    }
                    nested.put(keyStr, deepCopyValue(e.getValue()));
                }
            }
            return Collections.unmodifiableMap(nested);
        }
        if (value instanceof List<?> l) {
            List<Object> nested = new ArrayList<>(l.size());
            for (Object item : l) {
                nested.add(deepCopyValue(item));
            }
            return Collections.unmodifiableList(nested);
        }
        if (value instanceof Set<?> s) {
            Set<Object> nested = new LinkedHashSet<>(s.size());
            for (Object item : s) {
                nested.add(deepCopyValue(item));
            }
            return Collections.unmodifiableSet(nested);
        }
        if (value.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(value);
            List<Object> nested = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                nested.add(deepCopyValue(java.lang.reflect.Array.get(value, i)));
            }
            return Collections.unmodifiableList(nested);
        }
        // Supported immutable scalar types
        if (value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum<?>
                || value instanceof java.util.UUID || value instanceof java.time.temporal.Temporal
                || value instanceof java.time.Duration || value instanceof java.util.regex.Pattern) {
            return value;
        }
        // Explicit fail-safe policy for unsupported mutable POJOs (replaces arbitrary toString())
        throw new IllegalArgumentException("Unsupported mutable parameter type: " + value.getClass().getName()
                + ". ResolvedStepContext strictly permits immutable scalars (String, Number, Boolean, Character, Enum, UUID, Temporal, Duration, Pattern), Map, List, Set, or Array types.");
    }
}
