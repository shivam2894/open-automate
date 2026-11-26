package com.openautomate.service.data;

import com.openautomate.model.TestStep;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VariableInterpolatorTest {

    private VariableInterpolator interpolator;

    @BeforeEach
    void setUp() {
        interpolator = new VariableInterpolator();
    }

    @Test
    @DisplayName("Interpolates simple ${varName} expressions from row variables")
    void testSimpleInterpolation() {
        Map<String, String> row = Map.of("username", "testuser", "domain", "example.com");
        String result = interpolator.interpolate("https://${domain}/login?user=${username}", row, null);

        assertThat(result).isEqualTo("https://example.com/login?user=testuser");
    }

    @Test
    @DisplayName("Interpolates {varName} expressions without leading dollar sign")
    void testInterpolationWithoutDollarSign() {
        Map<String, String> row = Map.of("username", "testuser", "password", "secret");
        String result = interpolator.interpolate("{username}:{password}", row, null);

        assertThat(result).isEqualTo("testuser:secret");
    }

    @Test
    @DisplayName("Interpolates ${data.varName} prefix expressions")
    void testDataPrefixInterpolation() {
        Map<String, String> row = Map.of("email", "john@example.com");
        String result = interpolator.interpolate("Welcome ${data.email}!", row, null);

        assertThat(result).isEqualTo("Welcome john@example.com!");
    }

    @Test
    @DisplayName("Respects column mapping parameter overrides")
    void testColumnMappingInterpolation() {
        Map<String, String> row = Map.of("user_col", "mapped_user");
        Map<String, String> mapping = Map.of("username", "user_col");

        String result = interpolator.interpolate("User is ${username}", row, mapping);
        assertThat(result).isEqualTo("User is mapped_user");
    }

    @Test
    @DisplayName("Retains original ${token} if variable is not found in row")
    void testMissingVariableRetained() {
        Map<String, String> row = Map.of("city", "Boston");
        String result = interpolator.interpolate("Hello from ${city}, zip ${zipCode}", row, null);

        assertThat(result).isEqualTo("Hello from Boston, zip ${zipCode}");
    }

    @Test
    @DisplayName("Does not perform recursive interpolation if variable value contains tokens")
    void testNonRecursiveInterpolation() {
        Map<String, String> row = Map.of("greeting", "Hello ${target}", "target", "World");
        String result = interpolator.interpolate("${greeting}!", row, null);

        // Replacement of greeting is "Hello ${target}", which must NOT be evaluated recursively into "Hello World"
        assertThat(result).isEqualTo("Hello ${target}!");
    }

    @Test
    @DisplayName("Deeply clones and interpolates TestStep parameters without mutating original")
    void testInterpolateTestStep() {
        TestStep step = new TestStep();
        step.setId("step-1");
        step.setName("Input credentials");
        step.setAction(com.openautomate.model.ActionType.SET_TEXT);
        step.setObjectId("txt-username");
        step.setParameters(Map.of("text", "${username}", "timeout", 5000));

        Map<String, String> row = Map.of("username", "adminUser");
        TestStep interpolated = interpolator.interpolateStep(step, row, null);

        assertThat(interpolated).isNotNull();
        assertThat(interpolated.getParameters()).containsEntry("text", "adminUser");
        assertThat(interpolated.getParameters()).containsEntry("timeout", 5000);

        // Original step must remain unmutated
        assertThat(step.getParameters()).containsEntry("text", "${username}");
    }

    @Test
    @DisplayName("Accurately identifies sensitive credential keys")
    void testSensitiveKeyDetection() {
        assertThat(interpolator.isSensitiveKey("password")).isTrue();
        assertThat(interpolator.isSensitiveKey("user_password")).isTrue();
        assertThat(interpolator.isSensitiveKey("PASSWD")).isTrue();
        assertThat(interpolator.isSensitiveKey("current_pwd")).isTrue();
        assertThat(interpolator.isSensitiveKey("secretKey")).isTrue();
        assertThat(interpolator.isSensitiveKey("authToken")).isTrue();
        assertThat(interpolator.isSensitiveKey("api_token_v2")).isTrue();

        assertThat(interpolator.isSensitiveKey("username")).isFalse();
        assertThat(interpolator.isSensitiveKey("email")).isFalse();
        assertThat(interpolator.isSensitiveKey("url")).isFalse();
    }

    @Test
    @DisplayName("Builds masked iteration summary JSON hiding sensitive parameters as [MASKED]")
    void testMaskedIterationSummary() {
        Map<String, String> row = Map.of(
                "username", "john_doe",
                "password", "SuperSecret123!",
                "token", "eyJhbGciOi...",
                "city", "Chicago"
        );

        String summary = interpolator.buildMaskedIterationSummary(row);

        assertThat(summary).contains("\"username\":\"john_doe\"");
        assertThat(summary).contains("\"city\":\"Chicago\"");
        assertThat(summary).contains("\"password\":\"[MASKED]\"");
        assertThat(summary).contains("\"token\":\"[MASKED]\"");
        assertThat(summary).doesNotContain("SuperSecret123!");
        assertThat(summary).doesNotContain("eyJhbGciOi...");
    }

    @Test
    @DisplayName("Extracts variable names from test steps with either ${var} or {var} syntax")
    void testExtractVariableNamesSupportsBothFormats() {
        TestStep s1 = new TestStep();
        s1.setParameters(Map.of("text", "${username}"));

        TestStep s2 = new TestStep();
        s2.setParameters(Map.of("text", "{password}"));

        TestStep s3 = new TestStep();
        s3.setParameters(Map.of("url", "https://example.com/{data.tenant}/${env}"));

        java.util.Set<String> extracted = VariableInterpolator.extractVariableNames(java.util.List.of(s1, s2, s3));
        assertThat(extracted).containsExactlyInAnyOrder("username", "password", "tenant", "env");

        com.openautomate.model.flow.ActionNode n1 = new com.openautomate.model.flow.ActionNode(
                "n1", "Set User", com.openautomate.model.ActionType.SET_TEXT, "obj", Map.of("text", "${username}"));
        com.openautomate.model.flow.ActionNode n2 = new com.openautomate.model.flow.ActionNode(
                "n2", "Set Pass", com.openautomate.model.ActionType.SET_TEXT, "obj", Map.of("text", "{password}"));
        com.openautomate.model.flow.ConditionClause clause = new com.openautomate.model.flow.ConditionClause();
        clause.setVariableName("flag");
        clause.setExpectedValue("${expectedFlag}");
        com.openautomate.model.flow.ConditionGroup group = new com.openautomate.model.flow.ConditionGroup();
        group.setOperator(com.openautomate.model.flow.LogicalOperator.AND);
        group.setClauses(java.util.List.of(clause));
        com.openautomate.model.flow.ConditionalBranch branch = new com.openautomate.model.flow.ConditionalBranch();
        branch.setBranchKey("THEN");
        branch.setCondition(group);
        branch.setNodes(java.util.List.of(new com.openautomate.model.flow.ActionNode(
                "n3", "Open", com.openautomate.model.ActionType.OPEN_URL, null,
                Map.of("url", "https://example.com/{data.tenant}/${env}"))));
        com.openautomate.model.flow.ConditionalNode cond = new com.openautomate.model.flow.ConditionalNode();
        cond.setId("c1");
        cond.setName("Branch");
        cond.setBranches(java.util.List.of(branch));

        java.util.Set<String> fromNodes = VariableInterpolator.extractVariableNamesFromNodes(java.util.List.of(n1, n2, cond));
        assertThat(fromNodes).containsExactlyInAnyOrder("username", "password", "expectedFlag", "flag", "tenant", "env");
    }

    @Test
    @DisplayName("Data Provider source-column-to-resolved-parameter sensitivity mapping survives interpolation")
    void testDataProviderSensitivityPropagationToStepParameters() {
        TestStep step = new TestStep();
        step.setId("step-verify");
        step.setName("Verify Token Value");
        step.setAction(com.openautomate.model.ActionType.VERIFY_TEXT);
        step.setObjectId("obj-token");
        step.setParameters(Map.of(
                "expectedText", "${user_token}",
                "expectedCount", "${user_count}"
        ));

        Map<String, String> row = Map.of(
                "token_column", "secret-token-xyz-987",
                "count_column", "42"
        );
        Map<String, String> mapping = Map.of(
                "user_token", "token_column",
                "user_count", "count_column"
        );

        TestStep interpolated = interpolator.interpolateStep(step, row, mapping);

        assertThat(interpolated.getParameters().get("expectedText")).isEqualTo("secret-token-xyz-987");
        assertThat(interpolated.getParameters().get("expectedCount")).isEqualTo("42");

        // token_column contains 'token' -> sensitiveKey -> mapped parameter 'expectedText' is classified as sensitive!
        assertThat(interpolated.getSensitiveParameterKeys()).contains("expectedText");
        assertThat(interpolated.getNonSensitiveParameterKeys()).contains("expectedCount");
        assertThat(interpolated.getSensitiveParameterKeys()).doesNotContain("expectedCount");
    }
}
