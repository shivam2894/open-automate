package com.openautomate.service.execution.flow;

import com.openautomate.model.flow.VariableScope;
import com.openautomate.service.data.VariableInterpolator;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Structured execution variable store with strict layer precedence:
 * <ol>
 *   <li>Project / Environment defaults (immutable)</li>
 *   <li>Data Provider Row layer (immutable)</li>
 *   <li>Runtime Iteration / Flow layer (mutable)</li>
 *   <li>Nested Block / Local frames (mutable, LIFO)</li>
 * </ol>
 * Runtime assignments never mutate the immutable Data Provider row or environment defaults.
 */
public class ExecutionVariableStack {

    private final Map<String, String> environmentScope;
    private final Map<String, String> immutableRowScope;
    private final Map<String, String> runtimeIterationScope = new LinkedHashMap<>();
    private final Map<String, String> flowScope = new LinkedHashMap<>();
    private final Deque<Map<String, String>> localScopes = new ArrayDeque<>();
    private final Set<String> sensitiveKeys = new LinkedHashSet<>();

    public ExecutionVariableStack() {
        this(Collections.emptyMap(), Collections.emptyMap());
    }

    public ExecutionVariableStack(Map<String, String> initialIterationVariables) {
        this(Collections.emptyMap(), initialIterationVariables);
    }

    public ExecutionVariableStack(
            Map<String, String> environmentVariables,
            Map<String, String> immutableRowVariables
    ) {
        this.environmentScope = environmentVariables != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(environmentVariables))
                : Collections.emptyMap();
        this.immutableRowScope = immutableRowVariables != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(immutableRowVariables))
                : Collections.emptyMap();
        for (String key : this.environmentScope.keySet()) {
            if (VariableInterpolator.isSensitiveKey(key)) {
                sensitiveKeys.add(key);
            }
        }
        for (String key : this.immutableRowScope.keySet()) {
            if (VariableInterpolator.isSensitiveKey(key)) {
                sensitiveKeys.add(key);
            }
        }
    }

    public void pushLocalScope() {
        localScopes.push(new LinkedHashMap<>());
    }

    public void popLocalScope() {
        if (!localScopes.isEmpty()) {
            localScopes.pop();
        }
    }

    public void markSensitive(String name) {
        if (name != null && !name.isBlank()) {
            sensitiveKeys.add(name);
        }
    }

    public boolean isSensitive(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        if (VariableInterpolator.isSensitiveKey(name)) {
            return true;
        }
        if (name.startsWith("data.") && isSensitive(name.substring(5))) {
            return true;
        }
        return sensitiveKeys.contains(name);
    }

    public Set<String> getSensitiveKeys() {
        return Collections.unmodifiableSet(sensitiveKeys);
    }

    public Map<String, String> getEnvironmentScope() {
        return environmentScope;
    }

    public Map<String, String> getImmutableRowScope() {
        return immutableRowScope;
    }

    public void set(String name, String value, VariableScope scope) {
        if (name == null || name.isBlank()) {
            return;
        }
        if (VariableInterpolator.isSensitiveKey(name)) {
            sensitiveKeys.add(name);
        }
        VariableScope target = scope != null ? scope : VariableScope.FLOW;
        switch (target) {
            case LOCAL -> {
                if (localScopes.isEmpty()) {
                    flowScope.put(name, value);
                } else {
                    localScopes.peek().put(name, value);
                }
            }
            case ITERATION -> runtimeIterationScope.put(name, value);
            case FLOW -> flowScope.put(name, value);
        }
    }

    public void remove(String name, VariableScope scope) {
        if (name == null || name.isBlank()) {
            return;
        }
        VariableScope target = scope != null ? scope : VariableScope.FLOW;
        switch (target) {
            case LOCAL -> {
                if (!localScopes.isEmpty()) {
                    localScopes.peek().remove(name);
                }
            }
            case ITERATION -> runtimeIterationScope.remove(name);
            case FLOW -> flowScope.remove(name);
        }
    }

    public String get(String name) {
        if (name == null) {
            return null;
        }
        if (name.startsWith("data.")) {
            String rowKey = name.substring(5);
            if (immutableRowScope.containsKey(rowKey)) {
                return immutableRowScope.get(rowKey);
            }
        }
        for (Map<String, String> frame : localScopes) {
            if (frame.containsKey(name)) {
                return frame.get(name);
            }
        }
        if (flowScope.containsKey(name)) {
            return flowScope.get(name);
        }
        if (runtimeIterationScope.containsKey(name)) {
            return runtimeIterationScope.get(name);
        }
        if (immutableRowScope.containsKey(name)) {
            return immutableRowScope.get(name);
        }
        return environmentScope.get(name);
    }

    public boolean contains(String name) {
        if (name == null) {
            return false;
        }
        if (name.startsWith("data.")) {
            String rowKey = name.substring(5);
            if (immutableRowScope.containsKey(rowKey)) {
                return true;
            }
        }
        for (Map<String, String> frame : localScopes) {
            if (frame.containsKey(name)) {
                return true;
            }
        }
        return flowScope.containsKey(name)
                || runtimeIterationScope.containsKey(name)
                || immutableRowScope.containsKey(name)
                || environmentScope.containsKey(name);
    }

    /**
     * Flattens visible scopes in precedence order
     * ({@code environment < immutableRow < runtimeIteration < flow < outer local < inner local})
     * and exposes immutable {@code data.<key>} aliases for {@link VariableInterpolator}.
     */
    public Map<String, String> flattenForInterpolation() {
        Map<String, String> merged = new LinkedHashMap<>(environmentScope);
        merged.putAll(immutableRowScope);
        merged.putAll(runtimeIterationScope);
        merged.putAll(flowScope);
        if (!localScopes.isEmpty()) {
            var descending = localScopes.descendingIterator();
            while (descending.hasNext()) {
                merged.putAll(descending.next());
            }
        }
        for (Map.Entry<String, String> rowEntry : immutableRowScope.entrySet()) {
            merged.put("data." + rowEntry.getKey(), rowEntry.getValue());
        }
        return merged;
    }
}
