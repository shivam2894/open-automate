package com.openautomate.service.execution.assertion;

import com.openautomate.model.ActionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("ResolvedStepContext Deep Immutability & Contract Tests")
class ResolvedStepContextTest {

    @Test
    @DisplayName("1. Deep defensive copying prevents post-construction mutation of nested maps")
    void testNestedMapImmutability() {
        Map<String, Object> nested = new HashMap<>();
        nested.put("innerKey", "originalValue");

        Map<String, Object> params = new HashMap<>();
        params.put("config", nested);

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        );

        // Mutate original source map
        nested.put("innerKey", "mutatedValue");
        nested.put("newKey", "injectedValue");

        @SuppressWarnings("unchecked")
        Map<String, Object> retrievedConfig = (Map<String, Object>) ctx.resolvedParameters().get("config");
        assertThat(retrievedConfig.get("innerKey")).isEqualTo("originalValue");
        assertThat(retrievedConfig).doesNotContainKey("newKey");
    }

    @Test
    @DisplayName("2. Accessor immutability: mutating retrieved collections throws UnsupportedOperationException")
    void testAccessorImmutability() {
        List<String> list = new ArrayList<>(List.of("alpha", "beta"));
        Map<String, Object> params = new HashMap<>();
        params.put("options", list);

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_SELECTED_OPTION, "obj1",
                params, Set.of("options"), Map.of(), 1
        );

        assertThatThrownBy(() -> ctx.resolvedParameters().put("newParam", "value"))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThatThrownBy(() -> ctx.sensitiveParameterKeys().add("leak"))
                .isInstanceOf(UnsupportedOperationException.class);

        assertThatThrownBy(() -> ctx.parameterSensitivities().put("leak", ParameterSensitivity.SENSITIVE))
                .isInstanceOf(UnsupportedOperationException.class);

        @SuppressWarnings("unchecked")
        List<String> retrievedList = (List<String>) ctx.resolvedParameters().get("options");
        assertThatThrownBy(() -> retrievedList.add("gamma"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("3. Null parameter values are strictly preserved (not dropped or crashing)")
    void testNullParameterPreservation() {
        Map<String, Object> params = new HashMap<>();
        params.put("nullString", null);
        params.put("validString", "hello");

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_ATTRIBUTE, "obj1",
                params, Set.of(), Map.of(), 1
        );

        assertThat(ctx.resolvedParameters()).containsKey("nullString");
        assertThat(ctx.resolvedParameters().get("nullString")).isNull();
        assertThat(ctx.resolvedParameters().get("validString")).isEqualTo("hello");
    }

    @Test
    @DisplayName("4. Array parameters are defensively copied and converted to immutable lists")
    void testArrayImmutability() {
        String[] originalArray = new String[]{"one", "two"};
        Map<String, Object> params = new HashMap<>();
        params.put("arrayData", originalArray);

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        );

        originalArray[0] = "mutated";

        @SuppressWarnings("unchecked")
        List<Object> retrieved = (List<Object>) ctx.resolvedParameters().get("arrayData");
        assertThat(retrieved.get(0)).isEqualTo("one");
    }

    @Test
    @DisplayName("5. Parameter sensitivity classification queries work accurately")
    void testParameterSensitivityQueries() {
        Map<String, ParameterSensitivity> sensMap = new HashMap<>();
        sensMap.put("secretKey", ParameterSensitivity.SENSITIVE);
        sensMap.put("publicParam", ParameterSensitivity.NON_SENSITIVE);

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                Map.of("secretKey", "xyz", "publicParam", "abc", "unknownParam", "123"),
                Set.of("secretKey"), sensMap, 1
        );

        assertThat(ctx.isParameterExplicitlySensitive("secretKey")).isTrue();
        assertThat(ctx.isParameterExplicitlyNonSensitive("secretKey")).isFalse();
        assertThat(ctx.isParameterSensitivityUnknown("secretKey")).isFalse();

        assertThat(ctx.isParameterExplicitlySensitive("publicParam")).isFalse();
        assertThat(ctx.isParameterExplicitlyNonSensitive("publicParam")).isTrue();
        assertThat(ctx.isParameterSensitivityUnknown("publicParam")).isFalse();

        assertThat(ctx.isParameterExplicitlySensitive("unknownParam")).isFalse();
        assertThat(ctx.isParameterExplicitlyNonSensitive("unknownParam")).isFalse();
        assertThat(ctx.isParameterSensitivityUnknown("unknownParam")).isTrue();
    }

    @Test
    @DisplayName("6. Typed parameter extraction helper works with type casting and defaults")
    void testTypedParameterHelper() {
        Map<String, Object> params = Map.of(
                "str", "value",
                "num", 42,
                "bool", true
        );

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        );

        assertThat(ctx.getParameter("str", String.class, "default")).isEqualTo("value");
        assertThat(ctx.getParameter("missing", String.class, "fallback")).isEqualTo("fallback");
        assertThat(ctx.getParameter("num", Integer.class, 0)).isEqualTo(42);
        assertThat(ctx.getParameter("bool", Boolean.class, false)).isTrue();
    }

    @Test
    @DisplayName("7. Data iteration index scoping is preserved")
    void testIterationIndexScoping() {
        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                Map.of(), Set.of(), Map.of(), 5
        );

        assertThat(ctx.dataIterationIndex()).isEqualTo(5);
    }

    @Test
    @DisplayName("8. Map-key normalization collision detection throws IllegalArgumentException")
    void testMapKeyNormalizationCollision() {
        Map<Object, Object> rawMap = new HashMap<>();
        rawMap.put(1, "integerOne");
        rawMap.put("1", "stringOne");

        Map<String, Object> params = new HashMap<>();
        params.put("options", rawMap);

        assertThatThrownBy(() -> new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        )).isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Map key collision detected during parameter normalization");
    }

    @Test
    @DisplayName("8b. Case-normalized map-key collision ('param' vs 'PARAM') throws IllegalArgumentException")
    void testCaseNormalizedMapKeyCollision() {
        Map<String, Object> params = new HashMap<>();
        params.put("expectedText", "value1");
        params.put("EXPECTEDTEXT", "value2");

        assertThatThrownBy(() -> new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        )).isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("conflicts with an existing case-normalized key");
    }

    @Test
    @DisplayName("9. Unsupported mutable POJO throws IllegalArgumentException under explicit safe policy")
    void testUnsupportedMutablePojoRejection() {
        class MutablePerson {
            String name = "Alice";
        }

        Map<String, Object> params = new HashMap<>();
        params.put("person", new MutablePerson());

        assertThatThrownBy(() -> new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_TEXT, "obj1",
                params, Set.of(), Map.of(), 1
        )).isInstanceOf(IllegalArgumentException.class)
          .hasMessageContaining("Unsupported mutable parameter type");
    }

    @Test
    @DisplayName("10. Retained source collection mutation does not contaminate context")
    void testRetainedSourceCollectionsImmutability() {
        Set<String> originalSet = new HashSet<>(Set.of("optA", "optB"));
        Map<String, Object> params = new HashMap<>();
        params.put("allowed", originalSet);

        ResolvedStepContext ctx = new ResolvedStepContext(
                "s1", 1, "Step 1", ActionType.VERIFY_SELECTED_OPTION, "obj1",
                params, Set.of(), Map.of(), 1
        );

        originalSet.add("optC");

        @SuppressWarnings("unchecked")
        Set<Object> retrievedSet = (Set<Object>) ctx.resolvedParameters().get("allowed");
        assertThat(retrievedSet).containsExactlyInAnyOrder("optA", "optB");
        assertThatThrownBy(() -> retrievedSet.add("optD")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("11. Concurrent iterations isolation verifies no cross-contamination")
    void testConcurrentIterationIsolation() throws Exception {
        int threadCount = 8;
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(threadCount);
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(threadCount);
        java.util.concurrent.atomic.AtomicBoolean hasError = new java.util.concurrent.atomic.AtomicBoolean(false);

        for (int i = 0; i < threadCount; i++) {
            final int iterIndex = i + 1;
            executor.submit(() -> {
                try {
                    Map<String, Object> threadParams = new HashMap<>();
                    threadParams.put("iterationId", "iter-" + iterIndex);
                    threadParams.put("items", new ArrayList<>(List.of("item-" + iterIndex)));

                    ResolvedStepContext ctx = new ResolvedStepContext(
                            "s-" + iterIndex, 1, "Step " + iterIndex, ActionType.VERIFY_TEXT, "obj-" + iterIndex,
                            threadParams, Set.of("iterationId"), Map.of(), iterIndex
                    );

                    assertThat(ctx.dataIterationIndex()).isEqualTo(iterIndex);
                    assertThat(ctx.getParameter("iterationId", String.class, null)).isEqualTo("iter-" + iterIndex);
                    @SuppressWarnings("unchecked")
                    List<Object> items = (List<Object>) ctx.resolvedParameters().get("items");
                    assertThat(items).containsExactly("item-" + iterIndex);
                } catch (Throwable t) {
                    hasError.set(true);
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();
        assertThat(hasError.get()).isFalse();
    }
}
