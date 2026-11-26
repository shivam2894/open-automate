package com.openautomate.service;

import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class Phase7ComponentValidationTest {

    private final TestCaseValidationService validationService = new TestCaseValidationService();

    @Test
    void validatesCallComponentReferencesRequiredAndUnknownArgumentsAndOutputMappings() {
        FlowComponent comp = new FlowComponent();
        comp.setId("comp-auth");
        comp.setName("Authenticate");
        comp.setInputParameters(List.of(
                new ComponentParameterDefinition("username", ComponentParameterType.STRING, true, null),
                new ComponentParameterDefinition("role", ComponentParameterType.STRING, false, "USER")
        ));
        comp.setOutputParameters(List.of(
                new ComponentParameterDefinition("token", ComponentParameterType.STRING, false, null)
        ));

        CallComponentNode validCall = new CallComponentNode();
        validCall.setId("call-ok");
        validCall.setComponentId("comp-auth");
        validCall.setInputBindings(Map.of("username", "alice"));
        validCall.setOutputBindings(Map.of("token", "authToken"));

        TestCase validTc = new TestCase();
        validTc.setSchemaVersion("2.0");
        validTc.setName("Valid Component Call");
        validTc.setNodes(List.of(validCall));

        TestCaseValidationResult okRes = validationService.validate(validTc, Set.of(), Map.of("comp-auth", comp));
        assertThat(okRes.isValid()).isTrue();

        // Missing component, missing required input, unknown input, unknown output
        CallComponentNode missingComp = new CallComponentNode();
        missingComp.setId("call-missing");
        missingComp.setComponentId("comp-404");

        CallComponentNode badArgs = new CallComponentNode();
        badArgs.setId("call-bad-args");
        badArgs.setComponentId("comp-auth");
        badArgs.setInputBindings(Map.of("extraArg", "x"));
        badArgs.setOutputBindings(Map.of("badOut", "y"));

        TestCase badTc = new TestCase();
        badTc.setSchemaVersion("2.0");
        badTc.setName("Invalid Component Calls");
        badTc.setNodes(List.of(missingComp, badArgs));

        TestCaseValidationResult badRes = validationService.validate(badTc, Set.of(), Map.of("comp-auth", comp));
        assertThat(badRes.isValid()).isFalse();
        assertThat(badRes.getIssues()).anyMatch(i -> "call-missing".equals(i.getAuthoredNodeId()) && "componentId".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "call-bad-args".equals(i.getAuthoredNodeId()) && i.getMessage().contains("Missing required input parameter 'username'"));
        assertThat(badRes.getIssues()).anyMatch(i -> "call-bad-args".equals(i.getAuthoredNodeId()) && i.getMessage().contains("Unknown input argument 'extraArg'"));
        assertThat(badRes.getIssues()).anyMatch(i -> "call-bad-args".equals(i.getAuthoredNodeId()) && i.getMessage().contains("Unknown output parameter 'badOut'"));
    }
}
