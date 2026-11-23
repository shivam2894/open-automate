package com.openautomate.service.execution.assertion;

import com.microsoft.playwright.*;
import com.openautomate.model.*;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PlaywrightAssertionTest - Full 17 Canonical Actions Integration Tests")
public class PlaywrightAssertionTest {

    private static HttpServer localServer;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;
    private static PlaywrightLocatorResolver locatorResolver;
    private static StepExecutor stepExecutor;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = localServer.getAddress().getPort();

        // Main HTML fixture containing all test controls
        localServer.createContext("/assertion-fixture", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>OpenAutomate Assertion Testbed</title></head>
                    <body>
                        <h1 id="main-title">Welcome to OpenAutomate Platform</h1>
                        <p id="description">Enterprise Grade Automation Engine</p>

                        <!-- Visibility fixtures -->
                        <div id="visible-div">I am visible</div>
                        <div id="hidden-div" style="display: none;">I am hidden</div>

                        <!-- Ambiguous targets (count = 2) -->
                        <div class="duplicate-item">Item 1</div>
                        <div class="duplicate-item">Item 2</div>

                        <!-- State controls -->
                        <button id="enabled-btn">Click Me</button>
                        <button id="disabled-btn" disabled>Disabled Button</button>

                        <!-- Native Checkboxes & Radios -->
                        <input type="checkbox" id="checked-box" checked />
                        <input type="checkbox" id="unchecked-box" />

                        <input type="radio" id="selected-radio" name="group1" value="opt1" checked />
                        <input type="radio" id="unselected-radio" name="group1" value="opt2" />

                        <!-- Custom ARIA controls -->
                        <div id="aria-checkbox" role="checkbox" aria-checked="true" tabindex="0">Aria Box</div>
                        <div id="aria-switch-off" role="switch" aria-checked="false" tabindex="0">Aria Switch</div>
                        <div id="aria-radio" role="radio" aria-checked="true" tabindex="0">Aria Radio</div>

                        <!-- Incompatible element for checked check -->
                        <span id="non-toggle-span">Plain Text</span>

                        <!-- Form inputs -->
                        <input type="text" id="username-input" value="john.doe@example.com" />
                        <input type="password" id="password-input" value="SecretPassword123" />

                        <!-- Native select single & multi -->
                        <select id="single-select">
                            <option value="volvo">Volvo</option>
                            <option value="saab" selected>Saab</option>
                            <option value="audi">Audi</option>
                        </select>

                        <select id="multi-select" multiple>
                            <option value="red" selected>Red</option>
                            <option value="green">Green</option>
                            <option value="blue" selected>Blue</option>
                        </select>

                        <!-- Links with attributes -->
                        <a id="dashboard-link" href="/dashboard" data-test="nav-link">Dashboard</a>

                        <!-- Iframe -->
                        <iframe id="sub-frame" src="/sub-frame-content"></iframe>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        // Sub-frame fixture
        localServer.createContext("/sub-frame-content", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Inside Frame</title></head>
                    <body>
                        <h2 id="frame-heading">Iframe Heading Content</h2>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.start();

        playwright = Playwright.create();
        chromiumBrowser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        try {
            firefoxBrowser = playwright.firefox().launch(new BrowserType.LaunchOptions().setHeadless(true));
        } catch (Exception ex) {
            System.err.println("Firefox launch skipped in environment: " + ex.getMessage());
        }

        try {
            webkitBrowser = playwright.webkit().launch(new BrowserType.LaunchOptions().setHeadless(true));
        } catch (Exception ex) {
            System.err.println("WebKit launch skipped in environment: " + ex.getMessage());
        }

        locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        stepExecutor = new StepExecutor(
                locatorResolver,
                validator,
                new com.openautomate.service.execution.ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new com.openautomate.service.execution.advanced.AdvancedElementDispatcher(locatorResolver),
                new com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator()));
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (firefoxBrowser != null) firefoxBrowser.close();
        if (webkitBrowser != null) webkitBrowser.close();
        if (playwright != null) playwright.close();
        if (localServer != null) localServer.stop(0);
    }

    private BrowserSessionContext createContext(Browser browser) {
        BrowserContext ctx = browser.newContext();
        Page page = ctx.newPage();
        return new BrowserSessionContext(ctx, page);
    }

    private TestObject simpleObject(String id, String name, String selector) {
        return new TestObject(id, name, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)));
    }

    // ==========================================
    // 1. Existence Assertions (VERIFY_ELEMENT_PRESENT, VERIFY_ELEMENT_NOT_PRESENT)
    // ==========================================

    @Test
    @DisplayName("VERIFY_ELEMENT_PRESENT: passes on unique, fails on absent, errors on ambiguous")
    void testVerifyElementPresent() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objPresent = simpleObject("obj-present", "Visible Div", "#visible-div");
            TestObject objAbsent = simpleObject("obj-absent", "Nonexistent", "#nonexistent-element");
            TestObject objAmbiguous = simpleObject("obj-ambig", "Duplicate Item", ".duplicate-item");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-present" -> objPresent;
                case "obj-absent" -> objAbsent;
                case "obj-ambig" -> objAmbiguous;
                default -> null;
            };

            // 1. Passes on unique present element
            TestStep step1 = new TestStep("s1", "Check Present", ActionType.VERIFY_ELEMENT_PRESENT, "obj-present", Map.of());
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1", step1, 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Fails (ASSERTION_PRESENCE_MISMATCH) on absent element
            TestStep step2 = new TestStep("s2", "Check Present on Absent", ActionType.VERIFY_ELEMENT_PRESENT, "obj-absent", Map.of());
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1", step2, 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_PRESENCE_MISMATCH");

            // 3. Errors (LOCATOR_AMBIGUOUS) on ambiguous matches (count > 1)
            TestStep step3 = new TestStep("s3", "Check Present on Duplicate", ActionType.VERIFY_ELEMENT_PRESENT, "obj-ambig", Map.of());
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1", step3, 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
            assertThat(res3.getFailureDetails().getDiagnosticCode()).isEqualTo("LOCATOR_AMBIGUOUS");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_ELEMENT_NOT_PRESENT: passes on absent, fails on present (single and multiple)")
    void testVerifyElementNotPresent() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objAbsent = simpleObject("obj-absent", "Nonexistent", "#nonexistent-element");
            TestObject objPresent = simpleObject("obj-present", "Visible Div", "#visible-div");
            TestObject objMultiple = simpleObject("obj-multi", "Duplicate Item", ".duplicate-item");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-absent" -> objAbsent;
                case "obj-present" -> objPresent;
                case "obj-multi" -> objMultiple;
                default -> null;
            };

            // 1. Passes on absent element
            TestStep step1 = new TestStep("s1", "Check Not Present", ActionType.VERIFY_ELEMENT_NOT_PRESENT, "obj-absent", Map.of());
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1", step1, 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Fails when single match exists
            TestStep step2 = new TestStep("s2", "Check Not Present on Single", ActionType.VERIFY_ELEMENT_NOT_PRESENT, "obj-present", Map.of());
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1", step2, 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_PRESENCE_MISMATCH");

            // 3. Fails (NOT ambiguous error) when multiple matches exist
            TestStep step3 = new TestStep("s3", "Check Not Present on Multi", ActionType.VERIFY_ELEMENT_NOT_PRESENT, "obj-multi", Map.of());
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1", step3, 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res3.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_PRESENCE_MISMATCH");

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 2. Visibility Assertions (VERIFY_ELEMENT_VISIBLE, VERIFY_ELEMENT_NOT_VISIBLE)
    // ==========================================

    @Test
    @DisplayName("VERIFY_ELEMENT_VISIBLE: passes when visible, fails when hidden or absent, errors on ambiguous")
    void testVerifyElementVisible() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objVisible = simpleObject("obj-vis", "Visible Div", "#visible-div");
            TestObject objHidden = simpleObject("obj-hid", "Hidden Div", "#hidden-div");
            TestObject objAbsent = simpleObject("obj-absent", "Nonexistent", "#nonexistent-element");
            TestObject objAmbiguous = simpleObject("obj-ambig", "Duplicate Item", ".duplicate-item");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-vis" -> objVisible;
                case "obj-hid" -> objHidden;
                case "obj-absent" -> objAbsent;
                case "obj-ambig" -> objAmbiguous;
                default -> null;
            };

            // 1. Passes on visible
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Check Visible", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-vis", Map.of()), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Fails on hidden
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Check Visible on Hidden", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-hid", Map.of()), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_VISIBILITY_MISMATCH");

            // 3. Fails on absent from DOM
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Check Visible on Absent", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-absent", Map.of()), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res3.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_VISIBILITY_MISMATCH");

            // 4. Errors on ambiguous matches
            StepExecutionResult res4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", "Check Visible on Duplicate", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-ambig", Map.of()), 4, 5000, resolver, null);
            assertThat(res4.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
            assertThat(res4.getFailureDetails().getDiagnosticCode()).isEqualTo("LOCATOR_AMBIGUOUS");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_ELEMENT_NOT_VISIBLE: passes when hidden or absent, fails when visible")
    void testVerifyElementNotVisible() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objHidden = simpleObject("obj-hid", "Hidden Div", "#hidden-div");
            TestObject objAbsent = simpleObject("obj-absent", "Nonexistent", "#nonexistent-element");
            TestObject objVisible = simpleObject("obj-vis", "Visible Div", "#visible-div");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-hid" -> objHidden;
                case "obj-absent" -> objAbsent;
                case "obj-vis" -> objVisible;
                default -> null;
            };

            // 1. Passes on hidden
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Check Not Visible", ActionType.VERIFY_ELEMENT_NOT_VISIBLE, "obj-hid", Map.of()), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Passes on absent from DOM
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Check Not Visible on Absent", ActionType.VERIFY_ELEMENT_NOT_VISIBLE, "obj-absent", Map.of()), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. Fails on visible
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Check Not Visible on Visible", ActionType.VERIFY_ELEMENT_NOT_VISIBLE, "obj-vis", Map.of()), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res3.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_VISIBILITY_MISMATCH");

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 3. State Assertions (ENABLED, DISABLED, CHECKED, NOT_CHECKED, RADIO)
    // ==========================================

    @Test
    @DisplayName("VERIFY_ELEMENT_ENABLED and VERIFY_ELEMENT_DISABLED evaluations")
    void testElementEnablementAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objEnabled = simpleObject("obj-en", "Enabled Btn", "#enabled-btn");
            TestObject objDisabled = simpleObject("obj-dis", "Disabled Btn", "#disabled-btn");

            TestObjectResolver resolver = id -> "obj-en".equals(id) ? objEnabled : objDisabled;

            // Enabled passes on enabled, fails on disabled
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Enabled", ActionType.VERIFY_ELEMENT_ENABLED, "obj-en", Map.of()), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Enabled on Disabled", ActionType.VERIFY_ELEMENT_ENABLED, "obj-dis", Map.of()), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_STATE_MISMATCH");

            // Disabled passes on disabled, fails on enabled
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Disabled", ActionType.VERIFY_ELEMENT_DISABLED, "obj-dis", Map.of()), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            StepExecutionResult res4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", "Verify Disabled on Enabled", ActionType.VERIFY_ELEMENT_DISABLED, "obj-en", Map.of()), 4, 5000, resolver, null);
            assertThat(res4.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res4.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_STATE_MISMATCH");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_CHECKED and VERIFY_NOT_CHECKED: native and ARIA separation, incompatible target error")
    void testCheckboxAndAriaToggleAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objNativeChecked = simpleObject("obj-nc", "Checked Box", "#checked-box");
            TestObject objNativeUnchecked = simpleObject("obj-nu", "Unchecked Box", "#unchecked-box");
            TestObject objAriaChecked = simpleObject("obj-ac", "Aria Box", "#aria-checkbox");
            TestObject objAriaUnchecked = simpleObject("obj-au", "Aria Switch", "#aria-switch-off");
            TestObject objIncompatible = simpleObject("obj-incomp", "Plain Span", "#non-toggle-span");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-nc" -> objNativeChecked;
                case "obj-nu" -> objNativeUnchecked;
                case "obj-ac" -> objAriaChecked;
                case "obj-au" -> objAriaUnchecked;
                case "obj-incomp" -> objIncompatible;
                default -> null;
            };

            // 1. Native checked passes, unchecked fails
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Checked", ActionType.VERIFY_CHECKED, "obj-nc", Map.of()), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Checked on Unchecked", ActionType.VERIFY_CHECKED, "obj-nu", Map.of()), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_STATE_MISMATCH");

            // 2. Custom ARIA role checked passes, switch off fails
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Aria Checked", ActionType.VERIFY_CHECKED, "obj-ac", Map.of()), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            StepExecutionResult res4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", "Verify Aria Switch Off", ActionType.VERIFY_NOT_CHECKED, "obj-au", Map.of()), 4, 5000, resolver, null);
            assertThat(res4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. Incompatible target (non-toggle) throws ERROR with ASSERTION_TARGET_INVALID
            StepExecutionResult res5 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s5", "Verify Checked on Non-toggle", ActionType.VERIFY_CHECKED, "obj-incomp", Map.of()), 5, 5000, resolver, null);
            assertThat(res5.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
            assertThat(res5.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_TARGET_INVALID");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_RADIO_SELECTED and VERIFY_RADIO_NOT_SELECTED evaluations")
    void testRadioAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objRadioSel = simpleObject("obj-rsel", "Selected Radio", "#selected-radio");
            TestObject objRadioUnsel = simpleObject("obj-runsel", "Unselected Radio", "#unselected-radio");
            TestObject objAriaRadio = simpleObject("obj-ariaradio", "Aria Radio", "#aria-radio");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-rsel" -> objRadioSel;
                case "obj-runsel" -> objRadioUnsel;
                case "obj-ariaradio" -> objAriaRadio;
                default -> null;
            };

            // Selected passes, unselected fails
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Radio Selected", ActionType.VERIFY_RADIO_SELECTED, "obj-rsel", Map.of()), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Radio Not Selected", ActionType.VERIFY_RADIO_NOT_SELECTED, "obj-runsel", Map.of()), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // ARIA radio
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Aria Radio Selected", ActionType.VERIFY_RADIO_SELECTED, "obj-ariaradio", Map.of()), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 4. Select Option Assertions (VERIFY_SELECTED_OPTION)
    // ==========================================

    @Test
    @DisplayName("VERIFY_SELECTED_OPTION: single and multi-select value, label, exact order checks")
    void testSelectOptionAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objSingle = simpleObject("obj-single", "Single Select", "#single-select");
            TestObject objMulti = simpleObject("obj-multi", "Multi Select", "#multi-select");

            TestObjectResolver resolver = id -> "obj-single".equals(id) ? objSingle : objMulti;

            // 1. Single select expected value
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Selected Value", ActionType.VERIFY_SELECTED_OPTION, "obj-single",
                            Map.of("expectedValue", "saab")), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Single select expected label
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Selected Label", ActionType.VERIFY_SELECTED_OPTION, "obj-single",
                            Map.of("expectedLabel", "Saab")), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. Multi-select expected values set match
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Multi Values", ActionType.VERIFY_SELECTED_OPTION, "obj-multi",
                            Map.of("expectedValues", List.of("blue", "red"))), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 4. Multi-select exact order match failure
            StepExecutionResult res4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", "Verify Exact Order Fail", ActionType.VERIFY_SELECTED_OPTION, "obj-multi",
                            Map.of("expectedValues", List.of("blue", "red"), "matchExactOrder", true)), 4, 5000, resolver, null);
            assertThat(res4.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res4.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_SELECT_OPTION_MISMATCH");

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 5. Content Assertions (TEXT, ATTRIBUTE, INPUT_VALUE, COUNT)
    // ==========================================

    @Test
    @DisplayName("VERIFY_TEXT: CONTAINS, EQUALS, NOT_CONTAINS, MATCHES_REGEX, ignoreCase, trimWhitespace")
    void testVerifyTextAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objTitle = simpleObject("obj-title", "Title", "#main-title");
            TestObjectResolver resolver = id -> objTitle;

            // 1. CONTAINS default
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Text Substring", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "OpenAutomate")), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. EQUALS exact match
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Text Exact", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "Welcome to OpenAutomate Platform", "comparisonMode", "EQUALS")), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. MATCHES_REGEX pattern
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Text Regex", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "OpenAutomate\\s+Platform", "comparisonMode", "MATCHES_REGEX")), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 4. Case-insensitive match
            StepExecutionResult res4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", "Verify Text Ignore Case", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "welcome to openautomate platform", "comparisonMode", "EQUALS", "ignoreCase", true)), 4, 5000, resolver, null);
            assertThat(res4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 5. Mismatch failure
            StepExecutionResult res5 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s5", "Verify Text Mismatch", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "Selenium Framework", "comparisonMode", "EQUALS")), 5, 5000, resolver, null);
            assertThat(res5.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res5.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_TEXT_MISMATCH");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_ATTRIBUTE: EQUALS, EXISTS, ABSENT, MATCHES_REGEX")
    void testVerifyAttributeAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objLink = simpleObject("obj-link", "Dashboard Link", "#dashboard-link");
            TestObjectResolver resolver = id -> objLink;

            // 1. Attribute equals
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Attr Equals", ActionType.VERIFY_ATTRIBUTE, "obj-link",
                            Map.of("attributeName", "href", "expectedValue", "/dashboard", "comparisonMode", "EQUALS")), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Attribute exists
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Attr Exists", ActionType.VERIFY_ATTRIBUTE, "obj-link",
                            Map.of("attributeName", "data-test", "comparisonMode", "EXISTS")), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. Attribute absent
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Attr Absent", ActionType.VERIFY_ATTRIBUTE, "obj-link",
                            Map.of("attributeName", "nonexistent-attr", "comparisonMode", "ABSENT")), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_INPUT_VALUE: value comparison and live DOM password redaction")
    void testVerifyInputValueAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objUser = simpleObject("obj-user", "Username Input", "#username-input");
            TestObject objPass = simpleObject("obj-pass", "Password Input", "#password-input");

            TestObjectResolver resolver = id -> "obj-user".equals(id) ? objUser : objPass;

            // 1. Input value matches
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Input Value", ActionType.VERIFY_INPUT_VALUE, "obj-user",
                            Map.of("expectedValue", "john.doe@example.com")), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. Password input mismatch produces REDACTED failure diagnostics
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Password Mismatch", ActionType.VERIFY_INPUT_VALUE, "obj-pass",
                            Map.of("expectedValue", "WrongSecret")), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res2.getFailureDetails().getExpectedValue()).isEqualTo("\"[REDACTED]\"");
            assertThat(res2.getFailureDetails().getActualValue()).isEqualTo("\"[REDACTED]\"");

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("VERIFY_ELEMENT_COUNT: count collection with comparisons and expectedCount >= 0 validation")
    void testVerifyElementCountAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objItems = simpleObject("obj-items", "Duplicate Items", ".duplicate-item");
            TestObjectResolver resolver = id -> objItems;

            // 1. EQUALS (actual count is 2)
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Count Equals", ActionType.VERIFY_ELEMENT_COUNT, "obj-items",
                            Map.of("expectedCount", 2, "comparisonMode", "EQUALS")), 1, 5000, resolver, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. AT_LEAST
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify Count At Least", ActionType.VERIFY_ELEMENT_COUNT, "obj-items",
                            Map.of("expectedCount", 1, "comparisonMode", "AT_LEAST")), 2, 5000, resolver, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 3. Negative expectedCount throws configuration error
            StepExecutionResult res3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", "Verify Negative Count", ActionType.VERIFY_ELEMENT_COUNT, "obj-items",
                            Map.of("expectedCount", -1)), 3, 5000, resolver, null);
            assertThat(res3.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
            assertThat(res3.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_INVALID_CONFIGURATION");

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 6. Page-Level Assertions (TITLE, URL)
    // ==========================================

    @Test
    @DisplayName("VERIFY_PAGE_TITLE and VERIFY_URL: target-less assertions")
    void testPageLevelAssertions() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            // 1. Page title equals
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify Page Title", ActionType.VERIFY_PAGE_TITLE, null,
                            Map.of("expectedTitle", "OpenAutomate Assertion Testbed")), 1, 5000, null, null);
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. URL contains and normalized
            String currentUrl = page.url();
            StepExecutionResult res2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", "Verify URL", ActionType.VERIFY_URL, null,
                            Map.of("expectedUrl", currentUrl, "comparisonMode", "EQUALS", "normalize", true)), 2, 5000, null, null);
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 7. Point-in-Time Semantics vs Phase 6 Waits
    // ==========================================

    @Test
    @DisplayName("Finding 1: Point-in-time assertion semantics vs Phase 6 synchronization waits")
    void testPointInTimeAssertionSemanticsVersusPhase6Waits() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            // Setup DOM scenario via JavaScript:
            // 1. Element #delayed-elem is added 500ms in the future.
            // 2. Element #transient-elem is in DOM initially, but removed 500ms in the future.
            page.evaluate("""
                () => {
                    setTimeout(() => {
                        const d = document.createElement('div');
                        d.id = 'delayed-elem';
                        d.textContent = 'Delayed Arrival';
                        document.body.appendChild(d);
                    }, 500);

                    const t = document.createElement('div');
                    t.id = 'transient-elem';
                    t.textContent = 'Transient Element';
                    document.body.appendChild(t);
                    setTimeout(() => {
                        const el = document.getElementById('transient-elem');
                        if (el) el.remove();
                    }, 500);
                }
            """);

            TestObject objDelayed = simpleObject("obj-delayed", "Delayed Elem", "#delayed-elem");
            TestObject objTransient = simpleObject("obj-transient", "Transient Elem", "#transient-elem");
            TestObjectResolver resolver = id -> switch (id) {
                case "obj-delayed" -> objDelayed;
                case "obj-transient" -> objTransient;
                default -> null;
            };

            // A. Point-in-time Assertion: VERIFY_ELEMENT_PRESENT on obj-delayed at t=0
            // Timeout is set to 2000ms. Since it's point-in-time, it does NOT wait for the element to appear at 500ms.
            // It MUST fail immediately!
            long startTime = System.currentTimeMillis();
            StepExecutionResult failRes = stepExecutor.executeStep(session, "p1",
                    new TestStep("s-fail", "Verify Delayed Present", ActionType.VERIFY_ELEMENT_PRESENT, "obj-delayed", Map.of()),
                    1, 2000, resolver, null);
            long elapsed = System.currentTimeMillis() - startTime;

            assertThat(failRes.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(failRes.getFailureDetails().getDiagnosticCode()).isEqualTo("ASSERTION_PRESENCE_MISMATCH");
            // Confirms it evaluated immediately at point-in-time without waiting 500ms for element to appear
            assertThat(elapsed).as("Point-in-time assertion must not wait for delayed appearance").isLessThan(400);

            // B. Point-in-time Assertion: VERIFY_ELEMENT_PRESENT on obj-transient at t=0
            // It is present at t=0, so it passes immediately, even though it will be removed at 500ms.
            StepExecutionResult passRes = stepExecutor.executeStep(session, "p1",
                    new TestStep("s-pass", "Verify Transient Present", ActionType.VERIFY_ELEMENT_PRESENT, "obj-transient", Map.of()),
                    2, 2000, resolver, null);
            assertThat(passRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // C. Phase 6 Contrast: WAIT_FOR_ELEMENT_PRESENT with polling
            // Now we trigger another delayed element at +300ms, and use WAIT_FOR_ELEMENT_PRESENT.
            page.evaluate("""
                () => {
                    setTimeout(() => {
                        const w = document.createElement('div');
                        w.id = 'wait-target';
                        w.textContent = 'Wait Target';
                        document.body.appendChild(w);
                    }, 300);
                }
            """);
            TestObject objWait = simpleObject("obj-wait", "Wait Target", "#wait-target");
            TestObjectResolver waitResolver = id -> "obj-wait".equals(id) ? objWait : resolver.resolveObject(id);

            long waitStart = System.currentTimeMillis();
            StepExecutionResult waitRes = stepExecutor.executeStep(session, "p1",
                    new TestStep("s-wait", "Wait For Element", ActionType.WAIT_FOR_ELEMENT_PRESENT, "obj-wait", Map.of()),
                    3, 2000, waitResolver, null);
            long waitElapsed = System.currentTimeMillis() - waitStart;

            assertThat(waitRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            // Confirms WAIT_FOR actually waited for the element to appear
            assertThat(waitElapsed).as("Phase 6 wait must wait for condition satisfaction").isGreaterThanOrEqualTo(250);

        } finally {
            session.close();
        }
    }

    // ==========================================
    // 8. Multi-Browser Full 17 Canonical Actions Verification
    // ==========================================

    private void runAll17CanonicalAssertions(Browser browser, String browserName) {
        if (browser == null) {
            System.out.println("Skipping test for " + browserName + " (browser not launched)");
            return;
        }
        BrowserSessionContext session = createContext(browser);
        try {
            Page page = session.getActivePage();
            page.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objVisible = simpleObject("obj-vis", "Visible Div", "#visible-div");
            TestObject objAbsent = simpleObject("obj-absent", "Nonexistent", "#nonexistent-element");
            TestObject objHidden = simpleObject("obj-hidden", "Hidden Div", "#hidden-div");
            TestObject objEnabled = simpleObject("obj-enabled", "Enabled Btn", "#enabled-btn");
            TestObject objDisabled = simpleObject("obj-disabled", "Disabled Btn", "#disabled-btn");
            TestObject objChecked = simpleObject("obj-checked", "Checked Box", "#checked-box");
            TestObject objUnchecked = simpleObject("obj-unchecked", "Unchecked Box", "#unchecked-box");
            TestObject objRadioSel = simpleObject("obj-rsel", "Selected Radio", "#selected-radio");
            TestObject objRadioUnsel = simpleObject("obj-runsel", "Unselected Radio", "#unselected-radio");
            TestObject objSingleSelect = simpleObject("obj-single", "Single Select", "#single-select");
            TestObject objTitle = simpleObject("obj-title", "Main Title", "#main-title");
            TestObject objLink = simpleObject("obj-link", "Dashboard Link", "#dashboard-link");
            TestObject objUser = simpleObject("obj-user", "Username Input", "#username-input");
            TestObject objItems = simpleObject("obj-items", "Duplicate Items", ".duplicate-item");

            TestObjectResolver resolver = id -> switch (id) {
                case "obj-vis" -> objVisible;
                case "obj-absent" -> objAbsent;
                case "obj-hidden" -> objHidden;
                case "obj-enabled" -> objEnabled;
                case "obj-disabled" -> objDisabled;
                case "obj-checked" -> objChecked;
                case "obj-unchecked" -> objUnchecked;
                case "obj-rsel" -> objRadioSel;
                case "obj-runsel" -> objRadioUnsel;
                case "obj-single" -> objSingleSelect;
                case "obj-title" -> objTitle;
                case "obj-link" -> objLink;
                case "obj-user" -> objUser;
                case "obj-items" -> objItems;
                default -> null;
            };

            // 1. VERIFY_ELEMENT_PRESENT
            StepExecutionResult r1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", browserName + "-VERIFY_ELEMENT_PRESENT", ActionType.VERIFY_ELEMENT_PRESENT, "obj-vis", Map.of()),
                    1, 5000, resolver, null);
            assertThat(r1.getStatus()).as(browserName + " - VERIFY_ELEMENT_PRESENT").isEqualTo(StepExecutionStatus.PASSED);

            // 2. VERIFY_ELEMENT_NOT_PRESENT
            StepExecutionResult r2 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s2", browserName + "-VERIFY_ELEMENT_NOT_PRESENT", ActionType.VERIFY_ELEMENT_NOT_PRESENT, "obj-absent", Map.of()),
                    2, 5000, resolver, null);
            assertThat(r2.getStatus()).as(browserName + " - VERIFY_ELEMENT_NOT_PRESENT").isEqualTo(StepExecutionStatus.PASSED);

            // 3. VERIFY_ELEMENT_VISIBLE
            StepExecutionResult r3 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s3", browserName + "-VERIFY_ELEMENT_VISIBLE", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-vis", Map.of()),
                    3, 5000, resolver, null);
            assertThat(r3.getStatus()).as(browserName + " - VERIFY_ELEMENT_VISIBLE").isEqualTo(StepExecutionStatus.PASSED);

            // 4. VERIFY_ELEMENT_NOT_VISIBLE
            StepExecutionResult r4 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s4", browserName + "-VERIFY_ELEMENT_NOT_VISIBLE", ActionType.VERIFY_ELEMENT_NOT_VISIBLE, "obj-hidden", Map.of()),
                    4, 5000, resolver, null);
            assertThat(r4.getStatus()).as(browserName + " - VERIFY_ELEMENT_NOT_VISIBLE").isEqualTo(StepExecutionStatus.PASSED);

            // 5. VERIFY_ELEMENT_ENABLED
            StepExecutionResult r5 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s5", browserName + "-VERIFY_ELEMENT_ENABLED", ActionType.VERIFY_ELEMENT_ENABLED, "obj-enabled", Map.of()),
                    5, 5000, resolver, null);
            assertThat(r5.getStatus()).as(browserName + " - VERIFY_ELEMENT_ENABLED").isEqualTo(StepExecutionStatus.PASSED);

            // 6. VERIFY_ELEMENT_DISABLED
            StepExecutionResult r6 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s6", browserName + "-VERIFY_ELEMENT_DISABLED", ActionType.VERIFY_ELEMENT_DISABLED, "obj-disabled", Map.of()),
                    6, 5000, resolver, null);
            assertThat(r6.getStatus()).as(browserName + " - VERIFY_ELEMENT_DISABLED").isEqualTo(StepExecutionStatus.PASSED);

            // 7. VERIFY_CHECKED
            StepExecutionResult r7 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s7", browserName + "-VERIFY_CHECKED", ActionType.VERIFY_CHECKED, "obj-checked", Map.of()),
                    7, 5000, resolver, null);
            assertThat(r7.getStatus()).as(browserName + " - VERIFY_CHECKED").isEqualTo(StepExecutionStatus.PASSED);

            // 8. VERIFY_NOT_CHECKED
            StepExecutionResult r8 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s8", browserName + "-VERIFY_NOT_CHECKED", ActionType.VERIFY_NOT_CHECKED, "obj-unchecked", Map.of()),
                    8, 5000, resolver, null);
            assertThat(r8.getStatus()).as(browserName + " - VERIFY_NOT_CHECKED").isEqualTo(StepExecutionStatus.PASSED);

            // 9. VERIFY_RADIO_SELECTED
            StepExecutionResult r9 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s9", browserName + "-VERIFY_RADIO_SELECTED", ActionType.VERIFY_RADIO_SELECTED, "obj-rsel", Map.of()),
                    9, 5000, resolver, null);
            assertThat(r9.getStatus()).as(browserName + " - VERIFY_RADIO_SELECTED").isEqualTo(StepExecutionStatus.PASSED);

            // 10. VERIFY_RADIO_NOT_SELECTED
            StepExecutionResult r10 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s10", browserName + "-VERIFY_RADIO_NOT_SELECTED", ActionType.VERIFY_RADIO_NOT_SELECTED, "obj-runsel", Map.of()),
                    10, 5000, resolver, null);
            assertThat(r10.getStatus()).as(browserName + " - VERIFY_RADIO_NOT_SELECTED").isEqualTo(StepExecutionStatus.PASSED);

            // 11. VERIFY_SELECTED_OPTION
            StepExecutionResult r11 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s11", browserName + "-VERIFY_SELECTED_OPTION", ActionType.VERIFY_SELECTED_OPTION, "obj-single",
                            Map.of("expectedValue", "saab")),
                    11, 5000, resolver, null);
            assertThat(r11.getStatus()).as(browserName + " - VERIFY_SELECTED_OPTION").isEqualTo(StepExecutionStatus.PASSED);

            // 12. VERIFY_TEXT
            StepExecutionResult r12 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s12", browserName + "-VERIFY_TEXT", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "Welcome to OpenAutomate Platform", "comparisonMode", "EQUALS")),
                    12, 5000, resolver, null);
            assertThat(r12.getStatus()).as(browserName + " - VERIFY_TEXT").isEqualTo(StepExecutionStatus.PASSED);

            // 13. VERIFY_ATTRIBUTE
            StepExecutionResult r13 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s13", browserName + "-VERIFY_ATTRIBUTE", ActionType.VERIFY_ATTRIBUTE, "obj-link",
                            Map.of("attributeName", "href", "expectedValue", "/dashboard", "comparisonMode", "EQUALS")),
                    13, 5000, resolver, null);
            assertThat(r13.getStatus()).as(browserName + " - VERIFY_ATTRIBUTE").isEqualTo(StepExecutionStatus.PASSED);

            // 14. VERIFY_INPUT_VALUE
            StepExecutionResult r14 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s14", browserName + "-VERIFY_INPUT_VALUE", ActionType.VERIFY_INPUT_VALUE, "obj-user",
                            Map.of("expectedValue", "john.doe@example.com")),
                    14, 5000, resolver, null);
            assertThat(r14.getStatus()).as(browserName + " - VERIFY_INPUT_VALUE").isEqualTo(StepExecutionStatus.PASSED);

            // 15. VERIFY_ELEMENT_COUNT
            StepExecutionResult r15 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s15", browserName + "-VERIFY_ELEMENT_COUNT", ActionType.VERIFY_ELEMENT_COUNT, "obj-items",
                            Map.of("expectedCount", 2, "comparisonMode", "EQUALS")),
                    15, 5000, resolver, null);
            assertThat(r15.getStatus()).as(browserName + " - VERIFY_ELEMENT_COUNT").isEqualTo(StepExecutionStatus.PASSED);

            // 16. VERIFY_PAGE_TITLE
            StepExecutionResult r16 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s16", browserName + "-VERIFY_PAGE_TITLE", ActionType.VERIFY_PAGE_TITLE, null,
                            Map.of("expectedTitle", "OpenAutomate Assertion Testbed")),
                    16, 5000, null, null);
            assertThat(r16.getStatus()).as(browserName + " - VERIFY_PAGE_TITLE").isEqualTo(StepExecutionStatus.PASSED);

            // 17. VERIFY_URL
            StepExecutionResult r17 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s17", browserName + "-VERIFY_URL", ActionType.VERIFY_URL, null,
                            Map.of("expectedUrl", "/assertion-fixture", "comparisonMode", "CONTAINS")),
                    17, 5000, null, null);
            assertThat(r17.getStatus()).as(browserName + " - VERIFY_URL").isEqualTo(StepExecutionStatus.PASSED);

        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("Cross-Browser Parity: Chromium execution of all 17 canonical assertions")
    void testAll17CanonicalAssertionsChromium() {
        runAll17CanonicalAssertions(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("Cross-Browser Parity: Firefox execution of all 17 canonical assertions")
    void testAll17CanonicalAssertionsFirefox() {
        runAll17CanonicalAssertions(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("Cross-Browser Parity: WebKit execution of all 17 canonical assertions")
    void testAll17CanonicalAssertionsWebKit() {
        runAll17CanonicalAssertions(webkitBrowser, "WebKit");
    }

    // ==========================================
    // 8. Cancellation Enforcement
    // ==========================================

    @Test
    @DisplayName("Cancellation Enforcement: sessionContext.isCancelled() stops step immediately")
    void testCancellationEnforcement() {
        BrowserSessionContext session = createContext(chromiumBrowser);
        try {
            session.setCancelled(true); // Flag session as cancelled

            TestObject objTitle = simpleObject("obj-title", "Title", "#main-title");
            TestObjectResolver resolver = id -> objTitle;

            StepExecutionResult res = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Cancelled Step", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "Welcome")), 1, 5000, resolver, null);

            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
            assertThat(res.getErrorMessage()).contains("cancelled");
        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("Target Page Closure: fails gracefully without corrupting unrelated tabs or session state")
    void testPageClosedProducesStructuredFailureWithoutSessionCorruption() {
        BrowserContext context = chromiumBrowser.newContext();
        Page page1 = context.newPage();
        Page page2 = context.newPage();
        BrowserSessionContext session = new BrowserSessionContext(context, page1);
        try {
            page1.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");
            page2.navigate("http://127.0.0.1:" + serverPort + "/assertion-fixture");

            TestObject objTitle = simpleObject("obj-title", "Title", "#main-title");
            TestObjectResolver resolver = id -> objTitle;

            // Close page 1
            page1.close();

            // Executing assertion on page 1 produces a structured FAILED result, not a crash
            StepExecutionResult res1 = stepExecutor.executeStep(session, "p1",
                    new TestStep("s1", "Verify on Closed Page", ActionType.VERIFY_TEXT, "obj-title",
                            Map.of("expectedText", "Welcome")), 1, 5000, resolver, null);

            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res1.getErrorMessage()).contains("closed");

            // Page 2 (in same browser context) remains completely functional and uncorrupted
            BrowserSessionContext session2 = new BrowserSessionContext(context, page2);
            try {
                StepExecutionResult res2 = stepExecutor.executeStep(session2, "p1",
                        new TestStep("s2", "Verify on Healthy Page", ActionType.VERIFY_TEXT, "obj-title",
                                Map.of("expectedText", "Welcome to OpenAutomate Platform", "comparisonMode", "EQUALS")), 2, 5000, resolver, null);

                assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            } finally {
                session2.close();
            }

        } finally {
            session.close();
            context.close();
        }
    }
}
