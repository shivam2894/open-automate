package com.openautomate.service.execution.flow;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.flow.ConditionClause;
import com.openautomate.model.flow.ConditionGroup;
import com.openautomate.model.flow.ConditionType;
import com.openautomate.model.flow.MatchPolicy;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.TestObjectResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlaywrightConditionEvaluatorTest {

    private final PlaywrightConditionEvaluator evaluator =
            new PlaywrightConditionEvaluator(new PlaywrightLocatorResolver(), new VariableInterpolator());

    private TestObject cssObject(String id, String name, String css) {
        TestObject obj = new TestObject();
        obj.setId(id);
        obj.setName(name);
        TestObjectLocator loc = new TestObjectLocator();
        loc.setStrategy(LocatorStrategy.CSS);
        loc.setValue(css);
        loc.setPriority(1);
        loc.setEnabled(true);
        obj.setLocators(List.of(loc));
        return obj;
    }

    private ConditionGroup singleClause(ConditionType type, String objectId, String expectedValue, String attrName) {
        ConditionClause c = new ConditionClause();
        c.setConditionType(type);
        c.setObjectId(objectId);
        c.setExpectedValue(expectedValue);
        c.setAttributeName(attrName);
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));
        return g;
    }

    @Test
    void returnsEvaluationErrorForInvalidConfigurationsAndClosedPage() {
        FlowExecutionContext nullSessionCtx = new FlowExecutionContext(
                "e1", "p1", 1, 1L, null, null, null, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()
        );

        assertThat(evaluator.evaluate(null, nullSessionCtx).getOutcome())
                .isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);

        ConditionGroup emptyGroup = new ConditionGroup();
        assertThat(evaluator.evaluate(emptyGroup, nullSessionCtx).getOutcome())
                .isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);

        ConditionGroup urlGroup = singleClause(ConditionType.URL_EQUALS, null, "https://example.com", null);
        ConditionEvaluationResult closedRes = evaluator.evaluate(urlGroup, nullSessionCtx);
        assertThat(closedRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);
        assertThat(closedRes.getDiagnosticCode()).isEqualTo("CONDITION_PAGE_CLOSED");
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    void evaluatesAllPhase2PredicatesAcrossChromiumFirefoxAndWebKit(BrowserEngine engineType) throws Exception {
        Path tmpDir = Files.createTempDirectory("pw-cond-test-");
        try (Playwright playwright = Playwright.create()) {
            BrowserType browserType = switch (engineType) {
                case CHROMIUM -> playwright.chromium();
                case FIREFOX -> playwright.firefox();
                case WEBKIT -> playwright.webkit();
            };
            try (Browser browser = browserType.launch(new BrowserType.LaunchOptions().setHeadless(true));
                 BrowserContext browserContext = browser.newContext();
                 Page page = browserContext.newPage();
                 BrowserSessionContext sessionCtx = new BrowserSessionContext(browserContext, page, tmpDir, "exec-pw")) {

                page.setContent("""
                        <html>
                          <body>
                            <h1 id="title" data-role="banner">Welcome Home</h1>
                            <button id="enabled-btn">Submit</button>
                            <button id="disabled-btn" disabled>Locked</button>
                            <div id="hidden-box" style="display:none">Hidden</div>
                            <input id="user-input" value="alice" />
                            <div class="dup">One</div>
                            <div class="dup">Two</div>
                          </body>
                        </html>
                        """);

                Map<String, TestObject> objects = Map.of(
                        "title", cssObject("title", "Title", "#title"),
                        "missing", cssObject("missing", "Missing", "#does-not-exist"),
                        "enabled", cssObject("enabled", "EnabledBtn", "#enabled-btn"),
                        "disabled", cssObject("disabled", "DisabledBtn", "#disabled-btn"),
                        "hidden", cssObject("hidden", "HiddenBox", "#hidden-box"),
                        "input", cssObject("input", "UserInput", "#user-input"),
                        "dup", cssObject("dup", "DupClass", ".dup")
                );
                TestObjectResolver resolver = objects::get;
                FlowExecutionContext ctx = new FlowExecutionContext(
                        "exec-pw", "proj-1", 1, 1L, sessionCtx, resolver, tmpDir, 5000,
                        new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()
                );

                // Element state
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_EXISTS, "title", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_EXISTS, "missing", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.FALSE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_NOT_EXISTS, "missing", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_VISIBLE, "title", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_VISIBLE, "hidden", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.FALSE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_NOT_VISIBLE, "hidden", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_NOT_VISIBLE, "missing", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_ENABLED, "enabled", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_DISABLED, "disabled", null, null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);

                // Text, value, attribute
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_TEXT_EQUALS, "title", "Welcome Home", null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_TEXT_CONTAINS, "title", "Welcome", null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_VALUE_EQUALS, "input", "alice", null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.ELEMENT_ATTRIBUTE_EQUALS, "title", "banner", "data-role"), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);

                // URL predicates (page.setContent -> about:blank)
                assertThat(evaluator.evaluate(singleClause(ConditionType.URL_EQUALS, null, "about:blank", null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);
                assertThat(evaluator.evaluate(singleClause(ConditionType.URL_CONTAINS, null, "blank", null), ctx).getOutcome())
                        .isEqualTo(ConditionEvaluationResult.Outcome.TRUE);

                // Strict ambiguity & missing object -> EVALUATION_ERROR (never FALSE)
                ConditionGroup dupGroup = singleClause(ConditionType.ELEMENT_VISIBLE, "dup", null, null);
                dupGroup.getClauses().get(0).setMatchPolicy(MatchPolicy.SINGLE);
                ConditionEvaluationResult ambigRes = evaluator.evaluate(dupGroup, ctx);
                assertThat(ambigRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);
                assertThat(ambigRes.getDiagnosticCode()).isEqualTo("CONDITION_LOCATOR_AMBIGUOUS");

                ConditionEvaluationResult missingObjRes = evaluator.evaluate(
                        singleClause(ConditionType.ELEMENT_EXISTS, "non-existent-obj", null, null), ctx);
                assertThat(missingObjRes.getOutcome()).isEqualTo(ConditionEvaluationResult.Outcome.EVALUATION_ERROR);
                assertThat(missingObjRes.getDiagnosticCode()).isEqualTo("CONDITION_OBJECT_NOT_FOUND");
            }
        }
    }
}
