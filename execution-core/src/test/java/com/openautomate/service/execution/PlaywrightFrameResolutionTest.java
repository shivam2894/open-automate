package com.openautomate.service.execution;

import com.microsoft.playwright.*;
import com.openautomate.model.*;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaywrightFrameResolutionTest {

    private static HttpServer localServer;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;
    private static StepExecutor stepExecutor;
    private static PlaywrightLocatorResolver locatorResolver;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = localServer.getAddress().getPort();

        localServer.createContext("/main", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Frame Main Page</title></head>
                    <body>
                        <h1 id="main-title">Main Page Header</h1>
                        <iframe id="outer-iframe" name="outerFrame" src="/outer"></iframe>
                        <div id="not-a-frame">Fake Frame</div>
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

        localServer.createContext("/outer", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Outer Frame</title></head>
                    <body>
                        <h2 id="outer-title">Outer Frame Heading</h2>
                        <iframe id="inner-iframe" name="innerFrame" src="/inner"></iframe>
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

        localServer.createContext("/inner", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Inner Frame</title></head>
                    <body>
                        <h3 id="inner-title">Inner Frame Heading</h3>
                        <button id="deep-btn" onclick="this.innerText='Clicked In Deep Frame';">Click Deep</button>
                        <input id="deep-input" value="original deep value" />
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
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), locatorResolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(locatorResolver),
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

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    @Test
    void testRootDocumentResolution() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/main");

            TestObject obj = new TestObject();
            obj.setSchemaVersion("2.0");
            obj.setId("obj-main-title");
            obj.setName("Main Title");
            obj.setTargetScope(TargetScope.ROOT_DOCUMENT);
            obj.setLocators(List.of(new TestObjectLocator("loc1", LocatorStrategy.CSS, "#main-title", 1, true, false)));

            ResolvedLocator resolved = locatorResolver.resolve(page, obj, true, 5000);
            assertThat(resolved).isNotNull();
            assertThat(resolved.getFrameLevel()).isEqualTo(0);
            assertThat(resolved.getFramePath()).isEqualTo("root");
            assertThat(resolved.getLocator().innerText()).isEqualTo("Main Page Header");
        } finally {
            page.close();
        }
    }

    @Test
    void testExplicitFrameAncestry_resolvesNestedElement() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/main");

            // Define 2-level frame ancestry: root -> outer-iframe -> inner-iframe
            FrameAncestryEntry level1 = new FrameAncestryEntry(
                    1, "outerFrame", null,
                    List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false))
            );
            FrameAncestryEntry level2 = new FrameAncestryEntry(
                    2, "innerFrame", null,
                    List.of(new TestObjectLocator("l2", LocatorStrategy.CSS, "#inner-iframe", 1, true, false))
            );

            TestObject deepBtn = new TestObject();
            deepBtn.setSchemaVersion("2.0");
            deepBtn.setId("obj-deep-btn");
            deepBtn.setName("Deep Button");
            deepBtn.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
            deepBtn.setFrameAncestry(List.of(level1, level2));
            deepBtn.setLocators(List.of(new TestObjectLocator("btn-loc", LocatorStrategy.CSS, "#deep-btn", 1, true, false)));

            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            // Execute CLICK action via StepExecutor
            TestStep clickStep = new TestStep();
            clickStep.setAction(ActionType.CLICK);
            clickStep.setObjectId("obj-deep-btn");

            StepExecutionResult result = stepExecutor.executeStep(
                    sessionContext, "proj-1", clickStep, 1, 5000,
                    id -> "obj-deep-btn".equals(id) ? deepBtn : null,
                    null
            );

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getFrameLevel()).isEqualTo(2);
            assertThat(result.getFramePath()).isEqualTo("root > outerFrame > innerFrame");

            // Verify the button text inside the inner iframe changed to 'Clicked In Deep Frame'
            FrameLocator outerFrame = page.frameLocator("#outer-iframe");
            FrameLocator innerFrame = outerFrame.frameLocator("#inner-iframe");
            assertThat(innerFrame.locator("#deep-btn").innerText()).isEqualTo("Clicked In Deep Frame");
        } finally {
            page.close();
        }
    }

    @Test
    void testExplicitFrameAncestry_invalidHierarchy_throwsInvalidFrameAncestry() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/main");

            // Level 2 without Level 1 (non-sequential)
            FrameAncestryEntry invalidLevel = new FrameAncestryEntry(
                    2, "innerFrame", null,
                    List.of(new TestObjectLocator("l2", LocatorStrategy.CSS, "#inner-iframe", 1, true, false))
            );

            TestObject obj = new TestObject();
            obj.setSchemaVersion("2.0");
            obj.setId("obj-bad-hierarchy");
            obj.setName("Bad Hierarchy");
            obj.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
            obj.setFrameAncestry(List.of(invalidLevel));
            obj.setLocators(List.of(new TestObjectLocator("loc", LocatorStrategy.CSS, "#deep-btn", 1, true, false)));

            assertThatThrownBy(() -> locatorResolver.resolve(page, obj, true, 5000))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.INVALID_FRAME_ANCESTRY);
                    });
        } finally {
            page.close();
        }
    }

    @Test
    void testActiveFrameScope_switchFrameAndExecute() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.navigate(getBaseUrl() + "/main");

            // Container object for outer iframe
            TestObject outerContainer = new TestObject();
            outerContainer.setSchemaVersion("2.0");
            outerContainer.setId("outer-container");
            outerContainer.setName("outerFrame");
            outerContainer.setTargetScope(TargetScope.ROOT_DOCUMENT);
            outerContainer.setIframeContainer(true);
            outerContainer.setLocators(List.of(new TestObjectLocator("c1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false)));

            Map<String, TestObject> repo = new HashMap<>();
            repo.put("outer-container", outerContainer);

            // 1. SWITCH_FRAME into outer frame using container objectId
            TestStep switchOuterStep = new TestStep();
            switchOuterStep.setAction(ActionType.SWITCH_FRAME);
            switchOuterStep.setObjectId("outer-container");

            StepExecutionResult r1 = stepExecutor.executeStep(
                    sessionContext, "proj-1", switchOuterStep, 1, 5000,
                    repo::get, null
            );
            assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(r1.getFrameLevel()).isEqualTo(1);
            assertThat(r1.getFramePath()).isEqualTo("root > outerFrame");

            // 2. Resolve element inside outer frame heading using ACTIVE_FRAME_SCOPE
            TestObject outerTitleObj = new TestObject();
            outerTitleObj.setSchemaVersion("2.0");
            outerTitleObj.setId("outer-title-obj");
            outerTitleObj.setName("Outer Title");
            outerTitleObj.setTargetScope(TargetScope.ACTIVE_FRAME_SCOPE);
            outerTitleObj.setLocators(List.of(new TestObjectLocator("t1", LocatorStrategy.CSS, "#outer-title", 1, true, false)));

            ResolvedLocator resolvedOuter = locatorResolver.resolve(page, sessionContext, outerTitleObj, true, 5000, 2L);
            assertThat(resolvedOuter.getLocator().innerText()).isEqualTo("Outer Frame Heading");

            // 3. SWITCH_TO_PARENT_FRAME
            TestStep switchParentStep = new TestStep();
            switchParentStep.setAction(ActionType.SWITCH_TO_PARENT_FRAME);

            StepExecutionResult r2 = stepExecutor.executeStep(
                    sessionContext, "proj-1", switchParentStep, 2, 5000,
                    repo::get, null
            );
            assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(r2.getFrameLevel()).isEqualTo(0);
            assertThat(r2.getFramePath()).isEqualTo("root");
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testContainerObject_directInteractionRejected() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.navigate(getBaseUrl() + "/main");

            TestObject containerObj = new TestObject();
            containerObj.setSchemaVersion("2.0");
            containerObj.setId("container-obj");
            containerObj.setName("Container");
            containerObj.setTargetScope(TargetScope.ROOT_DOCUMENT);
            containerObj.setIframeContainer(true); // Container object
            containerObj.setLocators(List.of(new TestObjectLocator("c1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false)));

            // Attempting to CLICK container directly should be rejected
            TestStep clickContainerStep = new TestStep();
            clickContainerStep.setAction(ActionType.CLICK);
            clickContainerStep.setObjectId("container-obj");

            StepExecutionResult result = stepExecutor.executeStep(
                    sessionContext, "proj-1", clickContainerStep, 1, 5000,
                    id -> "container-obj".equals(id) ? containerObj : null,
                    null
            );

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(result.getFailureDetails()).isNotNull();
            assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo(
                    LocatorResolutionException.Category.UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT.name()
            );
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_successAndDynamicAttributes() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.navigate(getBaseUrl() + "/main");

            // Index 0 corresponds to #outer-iframe
            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            assertThat(derived).isNotNull();
            assertThat(derived.getSchemaVersion()).isEqualTo("2.0");
            assertThat(derived.isIframeContainer()).isTrue();
            assertThat(derived.getTargetScope()).isEqualTo(TargetScope.ROOT_DOCUMENT);
            assertThat(derived.getLocators()).isNotEmpty();

            // Should have derived CSS locator matching #outer-iframe
            boolean hasIdLocator = derived.getLocators().stream()
                    .anyMatch(l -> l.getValue().contains("#outer-iframe"));
            assertThat(hasIdLocator).isTrue();
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_outOfBounds_throwsFrameNotFound() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.navigate(getBaseUrl() + "/main");

            assertThatThrownBy(() -> locatorResolver.resolveByFrameIndex(page, sessionContext, 99, 5000, 1L))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_NOT_FOUND);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_INDEX_OUT_OF_BOUNDS]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_duplicateIdsAndNames_failsWithNoUniqueAttributes() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe id='dup' name='dup' src='about:blank'></iframe>"
                    + "<iframe id='dup' name='dup' src='about:blank'></iframe>"
                    + "</body></html>");

            // Resolving frame 0 when neither id nor name is unique must fail with FRAME_LOCATOR_NOT_REPRODUCIBLE
            assertThatThrownBy(() -> locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_LOCATOR_NOT_REPRODUCIBLE);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[NO_UNIQUE_ATTRIBUTES]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_specialCharactersInFrameAttributes_escapesProperly() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe id='frame:special.id#1' name='frame special [0]' title='my \"special\" frame' src='about:blank'></iframe>"
                    + "</body></html>");

            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            assertThat(derived).isNotNull();
            assertThat(derived.getLocators()).isNotEmpty();

            // Verify the generated CSS identifier locator properly escaped colon, dot, and hash
            TestObjectLocator idLoc = derived.getLocators().stream()
                    .filter(l -> l.getStrategy() == LocatorStrategy.CSS && l.getValue().startsWith("#"))
                    .findFirst().orElse(null);
            assertThat(idLoc).isNotNull();
            assertThat(idLoc.getValue()).isEqualTo("#frame\\:special\\.id\\#1");
            assertThat(page.locator(idLoc.getValue()).count()).isEqualTo(1);
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_xpathConcatAndQuoteEscaping() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe id='fquotes' name=\"quote'and&quot;more\" src='about:blank'></iframe>"
                    + "</body></html>");

            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            assertThat(derived).isNotNull();
            assertThat(derived.getLocators()).isNotEmpty();

            // Check if XPath locator was safely formed with concat()
            TestObjectLocator xpathLoc = derived.getLocators().stream()
                    .filter(l -> l.getStrategy() == LocatorStrategy.XPATH)
                    .findFirst().orElse(null);
            if (xpathLoc != null) {
                assertThat(xpathLoc.getValue()).contains("concat(");
                assertThat(page.locator(xpathLoc.getValue()).count()).isEqualTo(1);
            }
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_elementDetachedDuringDerivation_throwsFrameDetached() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe id='self-destruct-frame' title='initial-title' src='about:blank'></iframe>"
                    + "</body></html>");

            // Define a property getter on HTMLIFrameElement title that removes the element from DOM during extraction
            page.evaluate("() => {"
                    + "  Object.defineProperty(HTMLIFrameElement.prototype, 'title', {"
                    + "    get: function() { this.remove(); return 'boom'; },"
                    + "    configurable: true"
                    + "  });"
                    + "}");

            // Post-derivation isConnected check must catch the detachment and throw FRAME_DETACHED [DETACHED_POST_EXTRACTION]
            assertThatThrownBy(() -> locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[DETACHED_POST_EXTRACTION]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testPollForContentFrame_physicallyDetachedOwnerElement_throwsFrameDetached() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body><iframe id='detached-owner' src='about:blank'></iframe></body></html>");
            ElementHandle handle = page.querySelector("#detached-owner");
            assertThat(handle).isNotNull();

            // Detach element from DOM
            page.evaluate("() => document.getElementById('detached-owner').remove()");

            // Polling for content frame on detached owner must throw FRAME_DETACHED [FRAME_OWNER_DETACHED]
            long deadline = System.nanoTime() + 1_000_000_000L;
            assertThatThrownBy(() -> locatorResolver.pollForContentFrame(handle, deadline))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_OWNER_DETACHED]");
                    });

            handle.dispose();
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_frameReplacementWithIdenticalAttributes_detectedAndFails() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body><iframe id='swap-frame' name='swapFrame' src='about:blank'></iframe></body></html>");

            // 1. Derive container TestObject at index 0 (attaches durable DOM identity token)
            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            assertThat(derived).isNotNull();
            TestObjectLocator primaryLoc = PlaywrightLocatorResolver.getPrimaryLocator(derived.getLocators());
            assertThat(primaryLoc).isNotNull();
            String selector = PlaywrightLocatorResolver.toSelectorString(primaryLoc);
            String token = derived.getTransientDomToken();
            assertThat(token).isNotNull().startsWith("oa-frame-");
            assertThat(derived.getDescription()).isEqualTo("Derived container for frame 0");

            // Immediate verification before mutation succeeds
            PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, token);

            // 2. DOM mutation: Replace the iframe with a new element that has the IDENTICAL id and name
            page.evaluate("() => {"
                    + "  const oldEl = document.getElementById('swap-frame');"
                    + "  const newEl = document.createElement('iframe');"
                    + "  newEl.id = 'swap-frame';"
                    + "  newEl.name = 'swapFrame';"
                    + "  newEl.src = 'about:blank';"
                    + "  oldEl.replaceWith(newEl);"
                    + "}");

            // 3. Identity verification must detect that the original DOM node was replaced and throw FRAME_DETACHED [FRAME_ELEMENT_REPLACED]
            assertThatThrownBy(() -> PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, token))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_DETACHED);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_ELEMENT_REPLACED]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_changedFrameTag_detectedAndFails() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body><iframe id='tag-change' src='about:blank'></iframe></body></html>");

            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            String selector = PlaywrightLocatorResolver.toSelectorString(PlaywrightLocatorResolver.getPrimaryLocator(derived.getLocators()));
            String token = derived.getTransientDomToken();

            // Replace iframe element with a <div> element with identical id
            page.evaluate("() => {"
                    + "  const oldEl = document.getElementById('tag-change');"
                    + "  const div = document.createElement('div');"
                    + "  div.id = 'tag-change';"
                    + "  oldEl.replaceWith(div);"
                    + "}");

            assertThatThrownBy(() -> PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, token))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_LOCATOR_NOT_REPRODUCIBLE);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[INVALID_FRAME_TAG:div]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testResolveByFrameIndex_frameNavigationWithoutElementReplacement_succeeds() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.navigate(getBaseUrl() + "/main");

            // Derive container for outer iframe
            TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, 0, 5000, 1L);
            String selector = PlaywrightLocatorResolver.toSelectorString(PlaywrightLocatorResolver.getPrimaryLocator(derived.getLocators()));
            String token = derived.getTransientDomToken();

            // Navigate frame internal URL without replacing the outer <iframe> element
            page.evaluate("() => {"
                    + "  const frame = document.getElementById('outer-iframe');"
                    + "  frame.src = '/inner';"
                    + "}");

            // The container <iframe> element is unchanged; verification succeeds
            PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, token);
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testPersistedLocatorIdentity_resolvesInFreshSessionWithoutDomToken() {
        // Session 1: Inspect frame and create canonical Schema 2.0 persisted TestObject
        // Notice: No live DOM token, description is human-readable, pure durable locator strategy
        TestObject persistedContainer = new TestObject();
        persistedContainer.setSchemaVersion("2.0");
        persistedContainer.setId("persisted-outer-container");
        persistedContainer.setName("Outer Frame Container");
        persistedContainer.setDescription("Durable container for outer iframe");
        persistedContainer.setTargetScope(TargetScope.ROOT_DOCUMENT);
        persistedContainer.setIframeContainer(true);
        persistedContainer.setLocators(List.of(new TestObjectLocator("loc1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false)));

        TestObject childElement = new TestObject();
        childElement.setSchemaVersion("2.0");
        childElement.setId("child-btn-in-frame");
        childElement.setName("Outer Title In Frame");
        childElement.setTargetScope(TargetScope.ACTIVE_FRAME_SCOPE);
        childElement.setLocators(List.of(new TestObjectLocator("loc2", LocatorStrategy.CSS, "#outer-title", 1, true, false)));

        // Session 1 opens, closes completely
        Page session1Page = chromiumBrowser.newPage();
        session1Page.navigate(getBaseUrl() + "/main");
        session1Page.close();

        // Session 2: Fresh browser context & page representing a brand-new run or execution session
        Page session2Page = chromiumBrowser.newPage();
        BrowserSessionContext session2Context = new BrowserSessionContext(session2Page);
        try {
            session2Page.navigate(getBaseUrl() + "/main");

            // 1. Verify persisted container object identity verification succeeds in fresh session without any DOM token
            String containerSelector = PlaywrightLocatorResolver.toSelectorString(persistedContainer.getLocators().get(0));
            PlaywrightLocatorResolver.verifyFrameElementIdentity(session2Page, containerSelector, persistedContainer.getTransientDomToken());

            // 2. Switch to frame using the persisted container object
            TestStep switchStep = new TestStep();
            switchStep.setAction(ActionType.SWITCH_FRAME);
            switchStep.setObjectId("persisted-outer-container");

            Map<String, TestObject> repo = Map.of(
                    "persisted-outer-container", persistedContainer,
                    "child-btn-in-frame", childElement
            );

            StepExecutionResult switchResult = stepExecutor.executeStep(
                    session2Context, "proj-1", switchStep, 1, 5000,
                    repo::get, null
            );
            assertThat(switchResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(switchResult.getFrameLevel()).isEqualTo(1);

            // 3. Resolve and click child element inside the frame in this fresh session
            TestStep clickStep = new TestStep();
            clickStep.setAction(ActionType.CLICK);
            clickStep.setObjectId("child-btn-in-frame");

            StepExecutionResult clickResult = stepExecutor.executeStep(
                    session2Context, "proj-1", clickStep, 2, 5000,
                    repo::get, null
            );
            assertThat(clickResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(clickResult.getFrameLevel()).isEqualTo(1);
        } finally {
            session2Context.close();
            session2Page.close();
        }
    }

    @Test
    void testMultiBrowserVerification() {
        List<Browser> browsers = new ArrayList<>();
        browsers.add(chromiumBrowser);
        if (firefoxBrowser != null) browsers.add(firefoxBrowser);
        if (webkitBrowser != null) browsers.add(webkitBrowser);

        for (Browser browser : browsers) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);
            try {
                page.navigate(getBaseUrl() + "/main");

                FrameAncestryEntry level1 = new FrameAncestryEntry(
                        1, "outerFrame", null,
                        List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, "#outer-iframe", 1, true, false))
                );
                FrameAncestryEntry level2 = new FrameAncestryEntry(
                        2, "innerFrame", null,
                        List.of(new TestObjectLocator("l2", LocatorStrategy.CSS, "#inner-iframe", 1, true, false))
                );

                TestObject deepBtn = new TestObject();
                deepBtn.setSchemaVersion("2.0");
                deepBtn.setId("obj-deep-btn-multi");
                deepBtn.setName("Deep Button Multi");
                deepBtn.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
                deepBtn.setFrameAncestry(List.of(level1, level2));
                deepBtn.setLocators(List.of(new TestObjectLocator("btn-loc", LocatorStrategy.CSS, "#deep-btn", 1, true, false)));

                ResolvedLocator resolved = locatorResolver.resolve(page, deepBtn, true, 5000);
                assertThat(resolved).isNotNull();
                assertThat(resolved.getFrameLevel()).isEqualTo(2);
                assertThat(resolved.getLocator().innerText()).contains("Click Deep");
            } finally {
                sessionContext.close();
                page.close();
            }
        }
    }

    @Test
    void testSwitchFrame_multipleIdenticalIframes_primaryAmbiguous_secondaryUnique_succeeds() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe class='embed-frame' id='iframe-a' srcdoc='<h1>Frame A</h1>'></iframe>"
                    + "<iframe class='embed-frame' id='unique-iframe' srcdoc='<button id=\"btn-in-b\">Button B</button>'></iframe>"
                    + "</body></html>");

            // Container TestObject has Priority 1 (.embed-frame: matches 2) and Priority 2 (#unique-iframe: matches 1)
            TestObject container = new TestObject();
            container.setSchemaVersion("2.0");
            container.setId("container-b");
            container.setName("Container Frame B");
            container.setIframeContainer(true);
            container.setTargetScope(TargetScope.ROOT_DOCUMENT);
            container.setLocators(List.of(
                    new TestObjectLocator("loc1", LocatorStrategy.CSS, ".embed-frame", 1, true, false),
                    new TestObjectLocator("loc2", LocatorStrategy.CSS, "#unique-iframe", 2, true, false)
            ));

            TestObject childBtn = new TestObject();
            childBtn.setSchemaVersion("2.0");
            childBtn.setId("btn-in-b-obj");
            childBtn.setName("Button in B");
            childBtn.setTargetScope(TargetScope.ACTIVE_FRAME_SCOPE);
            childBtn.setLocators(List.of(new TestObjectLocator("btn-loc", LocatorStrategy.CSS, "#btn-in-b", 1, true, false)));

            Map<String, TestObject> repo = Map.of(
                    "container-b", container,
                    "btn-in-b-obj", childBtn
            );

            // 1. SWITCH_FRAME: evaluates candidate locators, skips ambiguous .embed-frame, selects unique #unique-iframe
            TestStep switchStep = new TestStep();
            switchStep.setAction(ActionType.SWITCH_FRAME);
            switchStep.setObjectId("container-b");

            StepExecutionResult switchResult = stepExecutor.executeStep(
                    sessionContext, "proj-1", switchStep, 1, 5000, repo::get, null
            );
            assertThat(switchResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(switchResult.getFrameLevel()).isEqualTo(1);

            // 2. Click button inside Frame B
            TestStep clickStep = new TestStep();
            clickStep.setAction(ActionType.CLICK);
            clickStep.setObjectId("btn-in-b-obj");

            StepExecutionResult clickResult = stepExecutor.executeStep(
                    sessionContext, "proj-1", clickStep, 2, 5000, repo::get, null
            );
            assertThat(clickResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testSwitchFrame_allLocatorsAmbiguous_failsWithFrameLocatorAmbiguous() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe class='dup-frame' name='dup-name' src='about:blank'></iframe>"
                    + "<iframe class='dup-frame' name='dup-name' src='about:blank'></iframe>"
                    + "</body></html>");

            TestObject container = new TestObject();
            container.setSchemaVersion("2.0");
            container.setId("container-dup");
            container.setName("Duplicate Container");
            container.setIframeContainer(true);
            container.setTargetScope(TargetScope.ROOT_DOCUMENT);
            container.setLocators(List.of(
                    new TestObjectLocator("l1", LocatorStrategy.CSS, ".dup-frame", 1, true, false),
                    new TestObjectLocator("l2", LocatorStrategy.CSS, "iframe[name='dup-name']", 2, true, false)
            ));

            TestStep switchStep = new TestStep();
            switchStep.setAction(ActionType.SWITCH_FRAME);
            switchStep.setObjectId("container-dup");

            Map<String, TestObject> repo = Map.of("container-dup", container);

            StepExecutionResult switchResult = stepExecutor.executeStep(
                    sessionContext, "proj-1", switchStep, 1, 5000, repo::get, null
            );
            assertThat(switchResult.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(switchResult.getFailureDetails()).isNotNull();
            assertThat(switchResult.getFailureDetails().getErrorCategory()).isEqualTo(
                    LocatorResolutionException.Category.FRAME_LOCATOR_NOT_REPRODUCIBLE.name()
            );
            assertThat(switchResult.getFailureDetails().getDiagnosticCode()).isEqualTo("[FRAME_LOCATOR_AMBIGUOUS]");
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testVerifyFrameElementIdentity_ambiguousSelector_throwsFrameElementAmbiguous() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe class='shared-frame' src='about:blank'></iframe>"
                    + "<iframe class='shared-frame' src='about:blank'></iframe>"
                    + "</body></html>");

            assertThatThrownBy(() -> PlaywrightLocatorResolver.verifyFrameElementIdentity(page, ".shared-frame", null))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_LOCATOR_NOT_REPRODUCIBLE);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_ELEMENT_AMBIGUOUS]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testExplicitFrameAncestry_ambiguousLevel_resolvesViaUniqueFallbackCandidate() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe class='outer-dup' id='first-outer' src='about:blank'></iframe>"
                    + "<iframe class='outer-dup' id='target-outer' srcdoc='<button id=\"target-btn\">Hello Target</button>'></iframe>"
                    + "</body></html>");

            FrameAncestryEntry level1 = new FrameAncestryEntry(
                    1, "outerFrame", null,
                    List.of(
                            new TestObjectLocator("l1", LocatorStrategy.CSS, ".outer-dup", 1, true, false),
                            new TestObjectLocator("l2", LocatorStrategy.CSS, "#target-outer", 2, true, false)
                    )
            );

            TestObject targetBtn = new TestObject();
            targetBtn.setSchemaVersion("2.0");
            targetBtn.setId("target-btn-obj");
            targetBtn.setName("Target Button In Frame");
            targetBtn.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
            targetBtn.setFrameAncestry(List.of(level1));
            targetBtn.setLocators(List.of(new TestObjectLocator("btn-loc", LocatorStrategy.CSS, "#target-btn", 1, true, false)));

            ResolvedLocator resolved = locatorResolver.resolve(page, targetBtn, true, 5000);
            assertThat(resolved).isNotNull();
            assertThat(resolved.getFrameLevel()).isEqualTo(1);
            assertThat(resolved.getLocator().innerText()).isEqualTo("Hello Target");
        } finally {
            sessionContext.close();
            page.close();
        }
    }

    @Test
    void testExplicitFrameAncestry_allCandidatesAmbiguous_throwsFrameAncestryAmbiguous() {
        Page page = chromiumBrowser.newPage();
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        try {
            page.setContent("<!DOCTYPE html><html><body>"
                    + "<iframe class='outer-dup' src='about:blank'></iframe>"
                    + "<iframe class='outer-dup' src='about:blank'></iframe>"
                    + "</body></html>");

            FrameAncestryEntry level1 = new FrameAncestryEntry(
                    1, "outerFrame", null,
                    List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, ".outer-dup", 1, true, false))
            );

            TestObject targetBtn = new TestObject();
            targetBtn.setSchemaVersion("2.0");
            targetBtn.setId("target-btn-obj");
            targetBtn.setName("Target Button In Ambiguous Frame");
            targetBtn.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
            targetBtn.setFrameAncestry(List.of(level1));
            targetBtn.setLocators(List.of(new TestObjectLocator("btn-loc", LocatorStrategy.CSS, "#target-btn", 1, true, false)));

            assertThatThrownBy(() -> locatorResolver.resolve(page, targetBtn, true, 5000))
                    .isInstanceOf(LocatorResolutionException.class)
                    .satisfies(ex -> {
                        LocatorResolutionException lre = (LocatorResolutionException) ex;
                        assertThat(lre.getCategory()).isEqualTo(LocatorResolutionException.Category.FRAME_LOCATOR_NOT_REPRODUCIBLE);
                        assertThat(lre.getDiagnosticCode()).isEqualTo("[FRAME_ANCESTRY_AMBIGUOUS]");
                    });
        } finally {
            sessionContext.close();
            page.close();
        }
    }
}
