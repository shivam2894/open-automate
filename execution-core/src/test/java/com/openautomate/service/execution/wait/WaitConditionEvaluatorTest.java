package com.openautomate.service.execution.wait;

import com.microsoft.playwright.Page;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.wait.condition.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WaitConditionEvaluatorTest {

    @Test
    @DisplayName("UNIT-01: Monotonic deadline clamps step timeout to remaining test-case budget")
    void testMonotonicDeadline_clampsStepTimeout() {
        BrowserSessionContext sessionContext = Mockito.mock(BrowserSessionContext.class);
        Page page = Mockito.mock(Page.class);
        Mockito.when(page.isClosed()).thenReturn(false);

        long now = System.nanoTime();
        // Test case has only 1,500ms remaining
        long testCaseDeadlineNano = now + 1_500_000_000L;

        // Step requests 10,000ms
        WaitExecutionContext context = new WaitExecutionContext(
                sessionContext, page, 10000, "testObj", "root", testCaseDeadlineNano
        );

        // Remaining timeout must be clamped to ~1500ms (<= 1500ms and > 1000ms)
        assertThat(context.getRemainingTimeoutMs()).isLessThanOrEqualTo(1500);
        assertThat(context.getRemainingTimeoutMs()).isGreaterThan(1000);
    }

    @Test
    @DisplayName("UNIT-02: Cooperative cancellation immediately throws WAIT_EXECUTION_CANCELLED")
    void testCancellation_throwsWaitExecutionCancelled() {
        BrowserSessionContext sessionContext = Mockito.mock(BrowserSessionContext.class);
        Mockito.when(sessionContext.isCancelled()).thenReturn(true);
        Page page = Mockito.mock(Page.class);

        WaitExecutionContext context = new WaitExecutionContext(
                sessionContext, page, 10000, "testObj", "root"
        );

        assertThatThrownBy(context::checkCancelled)
                .isInstanceOf(WaitExecutionException.class)
                .satisfies(ex -> {
                    WaitExecutionException wee = (WaitExecutionException) ex;
                    assertThat(wee.getReason()).isEqualTo(WaitFailureReason.WAIT_EXECUTION_CANCELLED);
                    assertThat(wee.getDiagnosticCode()).isEqualTo("[WAIT_EXECUTION_CANCELLED]");
                });
    }

    @Test
    @DisplayName("UNIT-03: Closed page immediately throws WAIT_PAGE_CLOSED")
    void testPageClosed_throwsWaitPageClosed() {
        BrowserSessionContext sessionContext = Mockito.mock(BrowserSessionContext.class);
        Mockito.when(sessionContext.isCancelled()).thenReturn(false);
        Page page = Mockito.mock(Page.class);
        Mockito.when(page.isClosed()).thenReturn(true);

        WaitExecutionContext context = new WaitExecutionContext(
                sessionContext, page, 10000, "testObj", "root"
        );

        assertThatThrownBy(context::checkCancelled)
                .isInstanceOf(WaitExecutionException.class)
                .satisfies(ex -> {
                    WaitExecutionException wee = (WaitExecutionException) ex;
                    assertThat(wee.getReason()).isEqualTo(WaitFailureReason.WAIT_PAGE_CLOSED);
                    assertThat(wee.getDiagnosticCode()).isEqualTo("[WAIT_PAGE_CLOSED]");
                });
    }

    @Test
    @DisplayName("UNIT-04: WAIT_FOR_URL condition validates empty URL and malformed regex")
    void testUrlCondition_validatesParameters() {
        assertThatThrownBy(() -> new UrlCondition("   ", "CONTAINS"))
                .isInstanceOf(WaitExecutionException.class)
                .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));

        assertThatThrownBy(() -> new UrlCondition("[unclosed-regex", "REGEX"))
                .isInstanceOf(WaitExecutionException.class)
                .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));
    }

    @Test
    @DisplayName("UNIT-05: WAIT_FOR_FUNCTION validates predicate length and content")
    void testJavaScriptFunctionCondition_validatesPredicate() {
        assertThatThrownBy(() -> {
            WaitExecutionContext ctx = new WaitExecutionContext(null, null, 5000, "Page", "root");
            new JavaScriptFunctionCondition("", 100).evaluate(ctx);
        }).isInstanceOf(WaitExecutionException.class)
          .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));

        String hugePredicate = "x".repeat(2049);
        assertThatThrownBy(() -> {
            WaitExecutionContext ctx = new WaitExecutionContext(null, null, 5000, "Page", "root");
            new JavaScriptFunctionCondition(hugePredicate, 100).evaluate(ctx);
        }).isInstanceOf(WaitExecutionException.class)
          .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));
    }

    @Test
    @DisplayName("UNIT-06: WAIT_FOR_NETWORK_RESPONSE validates empty urlPattern")
    void testNetworkResponseCondition_validatesUrlPattern() {
        assertThatThrownBy(() -> {
            WaitExecutionContext ctx = new WaitExecutionContext(null, null, 5000, "Network", "root");
            new NetworkResponseCondition("", null, null, null).evaluate(ctx);
        }).isInstanceOf(WaitExecutionException.class)
          .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));
    }

    @Test
    @DisplayName("UNIT-07: WAIT_FOR_ATTRIBUTE validates empty attributeName")
    void testAttributeCondition_validatesAttributeName() {
        assertThatThrownBy(() -> {
            WaitExecutionContext ctx = new WaitExecutionContext(null, null, 5000, "Element", "root");
            new ElementAttributeCondition(null, "  ", null, "EQUALS", false).evaluate(ctx);
        }).isInstanceOf(WaitExecutionException.class)
          .satisfies(ex -> assertThat(((WaitExecutionException) ex).getReason()).isEqualTo(WaitFailureReason.WAIT_INVALID_CONFIGURATION));
    }
}
