package com.openautomate.service.execution.flow;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class Phase4ExecutionCoreTest {

    @TempDir
    Path tempDir;

    private StepExecutor createStepExecutor() {
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        var safetyValidator = new com.openautomate.service.execution.NetworkSafetyValidator(true);
        VariableInterpolator interpolator = new VariableInterpolator();
        return new StepExecutor(
                locatorResolver,
                safetyValidator,
                new com.openautomate.service.execution.ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                new NetworkRouteStrategyHandler(safetyValidator, interpolator),
                new BrowserPermissionStrategyHandler(interpolator)
        );
    }

    private TestObject obj(String id, String name, String css) {
        TestObject o = new TestObject();
        o.setId(id);
        o.setName(name);
        TestObjectLocator loc = new TestObjectLocator();
        loc.setId(id + "-loc");
        loc.setStrategy(LocatorStrategy.CSS);
        loc.setValue(css);
        loc.setPriority(1);
        loc.setEnabled(true);
        o.setLocators(List.of(loc));
        return o;
    }

    @Test
    void variableStackEnforcesLayerPrecedenceAndImmutableRowScope() {
        ExecutionVariableStack stack = new ExecutionVariableStack(
                Map.of("envUrl", "https://env.local", "tier", "ENV_DEFAULT"),
                Map.of("tier", "GOLD", "api_secret", "SuperSecretRow123")
        );

        assertThat(stack.get("envUrl")).isEqualTo("https://env.local");
        assertThat(stack.get("tier")).isEqualTo("GOLD");
        assertThat(stack.get("data.tier")).isEqualTo("GOLD");
        assertThat(stack.isSensitive("api_secret")).isTrue();

        // Runtime assignment shadows row without mutating immutableRowScope
        stack.set("tier", "PLATINUM", VariableScope.FLOW);
        assertThat(stack.get("tier")).isEqualTo("PLATINUM");
        assertThat(stack.get("data.tier")).isEqualTo("GOLD");
        assertThat(stack.getImmutableRowScope().get("tier")).isEqualTo("GOLD");

        // Local scope shadows flow scope and cleans up on pop
        stack.pushLocalScope();
        stack.set("tier", "LOCAL_TEMP", VariableScope.LOCAL);
        assertThat(stack.get("tier")).isEqualTo("LOCAL_TEMP");
        stack.popLocalScope();
        assertThat(stack.get("tier")).isEqualTo("PLATINUM");
    }

    @Test
    void variableNodeCaptureActionsAndSensitiveMaskingWorkEndToEnd() {
        Map<String, TestObject> objects = Map.of(
                "obj-title", obj("obj-title", "Heading", "#title"),
                "obj-input", obj("obj-input", "Email Input", "#email"),
                "obj-items", obj("obj-items", "List Items", ".item"),
                "obj-token", obj("obj-token", "Token Input", "#token-input"),
                "obj-missing", obj("obj-missing", "Missing", "#does-not-exist")
        );
        TestObjectResolver resolver = objects::get;

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext();
             Page page = ctx.newPage();
             BrowserSessionContext session = new BrowserSessionContext(ctx, page, tempDir, "exec-p4-vars")) {

            page.setContent("""
                    <html><head><title>Phase 4 Checkout</title></head><body>
                      <h1 id="title" data-plan="enterprise">Order #42</h1>
                      <input id="email" value="alice@example.com" />
                      <input id="token-input" value="tok_live_987654321" />
                      <ul><li class="item">A</li><li class="item">B</li><li class="item">C</li></ul>
                    </body></html>
                    """);

            VariableNode setVar = new VariableNode();
            setVar.setId("v-set");
            setVar.setVariableName("greeting");
            setVar.setOperation(VariableOperation.SET_VARIABLE);
            setVar.setValue("Hello ${data.userName}");

            VariableNode capText = new VariableNode();
            capText.setId("v-text");
            capText.setVariableName("headingText");
            capText.setOperation(VariableOperation.CAPTURE_TEXT);
            capText.setObjectId("obj-title");

            VariableNode capAttr = new VariableNode();
            capAttr.setId("v-attr");
            capAttr.setVariableName("planTier");
            capAttr.setOperation(VariableOperation.CAPTURE_ATTRIBUTE);
            capAttr.setObjectId("obj-title");
            capAttr.setAttributeName("data-plan");

            VariableNode capVal = new VariableNode();
            capVal.setId("v-val");
            capVal.setVariableName("capturedEmail");
            capVal.setOperation(VariableOperation.CAPTURE_VALUE);
            capVal.setObjectId("obj-input");

            VariableNode capCount = new VariableNode();
            capCount.setId("v-count");
            capCount.setVariableName("itemCount");
            capCount.setOperation(VariableOperation.COUNT_ELEMENTS);
            capCount.setObjectId("obj-items");

            VariableNode capSecret = new VariableNode();
            capSecret.setId("v-secret");
            capSecret.setVariableName("authToken");
            capSecret.setSensitive(true);
            capSecret.setOperation(VariableOperation.CAPTURE_VALUE);
            capSecret.setObjectId("obj-token");

            // Compound condition using captured variables + numeric + regex + nested group
            ConditionClause c1 = new ConditionClause();
            c1.setConditionType(ConditionType.VARIABLE_COMPARE);
            c1.setVariableName("itemCount");
            c1.setOperator(ComparisonOperator.GREATER_THAN_OR_EQUAL);
            c1.setExpectedValue("3");

            ConditionClause c2 = new ConditionClause();
            c2.setConditionType(ConditionType.VARIABLE_COMPARE);
            c2.setVariableName("planTier");
            c2.setOperator(ComparisonOperator.EQUALS);
            c2.setExpectedValue("enterprise");

            ConditionClause c3 = new ConditionClause();
            c3.setConditionType(ConditionType.TITLE_CONTAINS);
            c3.setExpectedValue("Checkout");

            ConditionGroup innerGroup = new ConditionGroup();
            innerGroup.setOperator(LogicalOperator.AND);
            innerGroup.setClauses(List.of(c2, c3));

            ConditionGroup outerGroup = new ConditionGroup();
            outerGroup.setOperator(LogicalOperator.AND);
            outerGroup.setClauses(List.of(c1));
            outerGroup.setNestedGroups(List.of(innerGroup));

            // Conditional checking sensitive variable (must mask in conditionSummary!)
            ConditionClause secretClause = new ConditionClause();
            secretClause.setConditionType(ConditionType.VARIABLE_COMPARE);
            secretClause.setVariableName("authToken");
            secretClause.setOperator(ComparisonOperator.CONTAINS);
            secretClause.setExpectedValue("tok_live");

            ConditionGroup secretGroup = new ConditionGroup();
            secretGroup.setClauses(List.of(secretClause));

            ConditionalBranch ifBranch = new ConditionalBranch();
            ifBranch.setBranchKey("if");
            ifBranch.setCondition(outerGroup);
            ifBranch.setNodes(List.of());

            ConditionalNode condNode = new ConditionalNode();
            condNode.setId("cond-compound");
            condNode.setBranches(List.of(ifBranch));

            ConditionalBranch secretBranch = new ConditionalBranch();
            secretBranch.setBranchKey("if");
            secretBranch.setCondition(secretGroup);
            secretBranch.setNodes(List.of());

            ConditionalNode secretCond = new ConditionalNode();
            secretCond.setId("cond-secret");
            secretCond.setBranches(List.of(secretBranch));

            FlowExecutionEngine engine = new FlowExecutionEngine(createStepExecutor(), new VariableInterpolator());
            ExecutionVariableStack stack = new ExecutionVariableStack(Map.of("userName", "Alice"));
            FlowExecutionContext flowCtx = new FlowExecutionContext(
                    "exec-p4-vars", "proj-1", 1, 1L, session, resolver, tempDir, 5000,
                    stack, Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()
            );

            FlowExecutionResult res = engine.execute(
                    List.of(setVar, capText, capAttr, capVal, capCount, capSecret, condNode, secretCond),
                    flowCtx
            );
            assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
            assertThat(stack.get("greeting")).isEqualTo("Hello Alice");
            assertThat(stack.get("headingText")).isEqualTo("Order #42");
            assertThat(stack.get("planTier")).isEqualTo("enterprise");
            assertThat(stack.get("capturedEmail")).isEqualTo("alice@example.com");
            assertThat(stack.get("itemCount")).isEqualTo("3");
            assertThat(stack.get("authToken")).isEqualTo("tok_live_987654321");

            // Ensure raw secret NEVER appears in any recorded telemetry!
            for (StepExecutionResult stepRes : res.getInvocationResults()) {
                if (stepRes.getDiagnostic() != null) {
                    assertThat(stepRes.getDiagnostic()).doesNotContain("tok_live_987654321");
                }
                if (stepRes.getConditionSummary() != null) {
                    assertThat(stepRes.getConditionSummary()).doesNotContain("tok_live_987654321");
                }
                if (stepRes.getErrorMessage() != null) {
                    assertThat(stepRes.getErrorMessage()).doesNotContain("tok_live_987654321");
                }
            }
        }
    }

    @Test
    void compoundConditionShortCircuitsAndPropagatesTriStateErrors() {
        AtomicInteger evalCount = new AtomicInteger(0);
        ConditionEvaluator countingEvaluator = (group, ctx) -> {
            // Delegate to PlaywrightConditionEvaluator after wrapping
            return new PlaywrightConditionEvaluator().evaluate(group, ctx);
        };
        assertThat(countingEvaluator).isNotNull();

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext();
             Page page = ctx.newPage();
             BrowserSessionContext session = new BrowserSessionContext(ctx, page, tempDir, "exec-sc")) {

            page.setContent("<html><body><div id='ok'>ready</div></body></html>");
            PlaywrightConditionEvaluator evaluator = new PlaywrightConditionEvaluator();
            ExecutionVariableStack stack = new ExecutionVariableStack(Map.of("flag", "false", "numStr", "not-a-number"));
            FlowExecutionContext flowCtx = new FlowExecutionContext(
                    "exec-sc", "proj-1", 1, 1L, session, id -> null, tempDir, 5000,
                    stack, Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()
            );

            // AND short-circuit: first clause is FALSE -> second clause (missing object -> would EVALUATION_ERROR) MUST NOT run!
            ConditionClause falseClause = new ConditionClause();
            falseClause.setConditionType(ConditionType.VARIABLE_COMPARE);
            falseClause.setVariableName("flag");
            falseClause.setOperator(ComparisonOperator.EQUALS);
            falseClause.setExpectedValue("true");

            ConditionClause errorClause = new ConditionClause();
            errorClause.setConditionType(ConditionType.ELEMENT_VISIBLE);
            errorClause.setObjectId("non-existent-obj");

            ConditionGroup andGroup = new ConditionGroup();
            andGroup.setOperator(LogicalOperator.AND);
            andGroup.setClauses(List.of(falseClause, errorClause));

            ConditionEvaluationResult andRes = evaluator.evaluate(andGroup, flowCtx);
            assertThat(andRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.FALSE);
            assertThat(andRes.getSummary()).contains("[short-circuit]");

            // OR short-circuit: first clause is TRUE -> second erroring clause MUST NOT run!
            ConditionClause trueClause = new ConditionClause();
            trueClause.setConditionType(ConditionType.VARIABLE_COMPARE);
            trueClause.setVariableName("flag");
            trueClause.setOperator(ComparisonOperator.EQUALS);
            trueClause.setExpectedValue("false");

            ConditionGroup orGroup = new ConditionGroup();
            orGroup.setOperator(LogicalOperator.OR);
            orGroup.setClauses(List.of(trueClause, errorClause));

            ConditionEvaluationResult orRes = evaluator.evaluate(orGroup, flowCtx);
            assertThat(orRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
            assertThat(orRes.getSummary()).contains("[short-circuit]");

            // Negated group NEVER swallows EVALUATION_ERROR
            ConditionClause badNum = new ConditionClause();
            badNum.setConditionType(ConditionType.VARIABLE_COMPARE);
            badNum.setVariableName("numStr");
            badNum.setOperator(ComparisonOperator.GREATER_THAN);
            badNum.setExpectedValue("10");

            ConditionGroup negatedErrGroup = new ConditionGroup();
            negatedErrGroup.setNegated(true);
            negatedErrGroup.setClauses(List.of(badNum));

            ConditionEvaluationResult errRes = evaluator.evaluate(negatedErrGroup, flowCtx);
            assertThat(errRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);
            assertThat(errRes.getDiagnosticCode()).isEqualTo("INVALID_NUMERIC_COMPARISON");

            // ReDoS regex guard
            ConditionClause redosClause = new ConditionClause();
            redosClause.setConditionType(ConditionType.URL_MATCHES_REGEX);
            redosClause.setExpectedValue("(a+)+$");
            ConditionGroup redosGroup = new ConditionGroup();
            redosGroup.setClauses(List.of(redosClause));
            ConditionEvaluationResult redosRes = evaluator.evaluate(redosGroup, flowCtx);
            assertThat(redosRes.isError()).isTrue();
            assertThat(redosRes.getDiagnosticCode()).isEqualTo("INVALID_REGEX_PATTERN");
        }
    }

    @Test
    void variableInterpolatorExcludesAssignedRuntimeVarsFromRequiredDatasetVars() {
        VariableNode cap = new VariableNode();
        cap.setId("v1");
        cap.setVariableName("capturedRole");
        cap.setOperation(VariableOperation.CAPTURE_TEXT);
        cap.setObjectId("obj-role");
        cap.setValue("${data.rolePrefix}");

        ConditionClause c1 = new ConditionClause();
        c1.setConditionType(ConditionType.VARIABLE_COMPARE);
        c1.setVariableName("capturedRole");
        c1.setOperator(ComparisonOperator.EQUALS);
        c1.setExpectedValue("${expectedRole}");

        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c1));

        ConditionalBranch br = new ConditionalBranch();
        br.setBranchKey("if");
        br.setCondition(g);
        br.setNodes(List.of());

        ConditionalNode cond = new ConditionalNode();
        cond.setId("c1");
        cond.setBranches(List.of(br));

        Set<String> requiredDatasetVars = VariableInterpolator.extractRequiredDatasetVariableNamesFromNodes(List.of(cap, cond));
        assertThat(requiredDatasetVars).containsExactlyInAnyOrder("rolePrefix", "expectedRole");
        assertThat(requiredDatasetVars).doesNotContain("capturedRole");
    }
}
