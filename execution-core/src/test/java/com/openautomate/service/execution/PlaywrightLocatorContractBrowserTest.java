package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 1 Cross-Layer & Browser-Level Contract Test against real Playwright Java 1.49.0.
 */
class PlaywrightLocatorContractBrowserTest {

    private static Playwright playwright;
    private static Browser browser;
    private final PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();

    @BeforeAll
    static void initBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @Test
    void resolvesCanonicalRawTestIdAndSpecialCharactersInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <button id="pay" data-testid="pay-now-btn">Pay Now</button>
                <button id="cy" data-cy="order:submit.btn[1]">Submit Cy</button>
                <div data-testid="dup-id">One</div>
                <div data-testid="dup-id">Two</div>
            """);

            TestObject payObj = new TestObject("obj-pay", "btn_pay", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "pay-now-btn", 1, true, false)
            ));
            ResolvedLocator payResolved = resolver.resolve(page, payObj, true, 2000);
            assertEquals(1, payResolved.getLocator().count());
            assertEquals(Boolean.TRUE, payResolved.getLocator().evaluate("el => el.id === 'pay'"));

            TestObject cyObj = new TestObject("obj-cy", "btn_cy", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "order:submit.btn[1]", 1, true, false)
            ));
            ResolvedLocator cyResolved = resolver.resolve(page, cyObj, true, 2000);
            assertEquals(1, cyResolved.getLocator().count());
            assertEquals(Boolean.TRUE, cyResolved.getLocator().evaluate("el => el.id === 'cy'"));

            TestObject dupObj = new TestObject("obj-dup", "dup", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "dup-id", 1, true, false)
            ));
            assertThrows(LocatorResolutionException.class, () -> resolver.resolve(page, dupObj, true, 1000));
        }
    }

    @Test
    void resolvesValidImplicitAndExplicitAriaRolesAndRejectsInvalidRolesInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <button id="b1">Click Me</button>
                <a id="a1" href="/home">Home</a>
                <input id="c1" type="checkbox" aria-label="Accept Terms" />
                <div id="t1" role="tab" aria-selected="true">Overview Tab</div>
                <span id="s1">Plain Span</span>
                <span id="lbl-zip">Billing Zip</span>
                <input id="z1" type="text" aria-labelledby="lbl-zip" />
            """);

            assertResolvedId(page, "button[name=\"Click Me\"]", "b1");
            assertResolvedId(page, "link[name=\"Home\"]", "a1");
            assertResolvedId(page, "checkbox[name=\"Accept Terms\"]", "c1");
            assertResolvedId(page, "tab[name=\"Overview Tab\"]", "t1");
            assertResolvedId(page, "textbox[name=\"Billing Zip\"]", "z1");

            // Invalid role ("span") must fail clearly and fall back to valid CSS candidate
            TestObject spanObj = new TestObject("obj-span", "txt_span", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.ROLE, "span[name=\"Plain Span\"]", 1, true, false),
                    new TestObjectLocator("l2", LocatorStrategy.CSS, "#s1", 2, true, false)
            ));
            ResolvedLocator spanResolved = resolver.resolve(page, spanObj, true, 2000);
            assertEquals("l2", spanResolved.getMatchedLocator().getId());
            assertEquals(Boolean.TRUE, spanResolved.getLocator().evaluate("el => el.id === 's1'"));
        }
    }

    @Test
    void resolvesFinderCssAndDevToolsXPathSelectorsInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <main>
                  <form id="checkout-form">
                    <input id="user-1" type="text" />
                    <button id="step2" class="btn-2" type="button">Next Step</button>
                    <section id="sec.alpha">
                      <button id="dup" class="btn-item">First</button>
                    </section>
                    <section id="sec:beta">
                      <button id="dup" class="btn-item" data-qa="pay.now:1">Second</button>
                    </section>
                    <ul class="pos-list">
                      <li>Item</li><li>Item</li><li>Item</li><li>Item</li><li>Item</li>
                    </ul>
                  </form>
                </main>
            """);

            // Finder-generated CSS selectors (digit-containing IDs, escaped special chars, positional nth-child)
            assertStrategyResolvesId(page, LocatorStrategy.CSS, "#user-1", "user-1");
            assertStrategyResolvesId(page, LocatorStrategy.CSS, "#step2", "step2");
            assertStrategyResolvesId(page, LocatorStrategy.CSS, "[data-qa=\"pay\\.now\\:1\"]", "dup");
            // Positional Finder CSS
            TestObject liObj = new TestObject("obj-li", "li_3", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.CSS, ".pos-list > li:nth-child(3)", 1, true, false)
            ));
            ResolvedLocator liResolved = resolver.resolve(page, liObj, true, 2000);
            assertEquals(1, liResolved.getLocator().count());

            // DevTools-generated XPath expressions (attribute XPath, ID XPath, text XPath)
            assertStrategyResolvesId(page, LocatorStrategy.XPATH, "//*[@id=\"user-1\"]", "user-1");
            assertStrategyResolvesId(page, LocatorStrategy.XPATH, "//button[normalize-space()='Next Step']", "step2");
            assertStrategyResolvesId(page, LocatorStrategy.XPATH, "//*[@data-qa=\"pay.now:1\"]", "dup");
        }
    }

    @Test
    void resolvesOpenShadowDomNestedShadowDomScopedContainersAndIframesInRealChromium() {
        long startNs = System.nanoTime();
        try (Page page = browser.newPage()) {
            page.setContent("""
                <main>
                  <button class="confirm">Global Confirm</button>
                  <div role="dialog" aria-label="Delete Account">
                    <button id="dlg-confirm" class="confirm">Delete</button>
                  </div>
                  <div id="host-a"></div>
                  <div id="host-b"></div>
                  <div id="outer-host"></div>
                  <iframe id="child-frame" srcdoc="<button id='frame-btn' data-testid='iframe-save'>Frame Save</button>"></iframe>
                </main>
                <script>
                  const srA = document.getElementById('host-a').attachShadow({ mode: 'open' });
                  srA.innerHTML = '<button id="dup-btn" data-testid="sr-a-btn">Submit A</button>';
                  const srB = document.getElementById('host-b').attachShadow({ mode: 'open' });
                  srB.innerHTML = '<button id="dup-btn" placeholder="Enter note">Submit B</button>';
                  const outerSr = document.getElementById('outer-host').attachShadow({ mode: 'open' });
                  const innerHost = document.createElement('div');
                  innerHost.id = 'inner-host';
                  outerSr.appendChild(innerHost);
                  const innerSr = innerHost.attachShadow({ mode: 'open' });
                  innerSr.innerHTML = '<button id="nested-btn" aria-label="Nested Action">Go</button>';
                </script>
            """);

            // 1. Container-scoped CSS
            assertStrategyResolvesId(page, LocatorStrategy.CSS, "[role=\"dialog\"][aria-label=\"Delete Account\"] #dlg-confirm", "dlg-confirm");

            // 2. Open ShadowRoot TEST_ID and ROLE
            assertStrategyResolvesId(page, LocatorStrategy.TEST_ID, "sr-a-btn", "dup-btn");
            assertStrategyResolvesId(page, LocatorStrategy.ROLE, "button[name=\"Nested Action\"]", "nested-btn");

            // 3. Sibling ShadowRoots disambiguated via host-piercing CSS (#host-a #dup-btn vs #host-b #dup-btn)
            TestObject hostBBtn = new TestObject("obj-sr-b", "btn_sr_b", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.CSS, "#host-b #dup-btn", 1, true, false)
            ));
            ResolvedLocator resB = resolver.resolve(page, hostBBtn, true, 2000);
            assertEquals(1, resB.getLocator().count());
            assertEquals("Submit B", resB.getLocator().textContent().trim());

            // 4. Nested open ShadowRoot CSS piercing
            assertStrategyResolvesId(page, LocatorStrategy.CSS, "#outer-host #inner-host #nested-btn", "nested-btn");

            // 5. Same-origin iframe via EXPLICIT_FRAME_ANCESTRY
            FrameAncestryEntry frameEntry = new FrameAncestryEntry(
                    1,
                    "child-frame",
                    null,
                    List.of(new TestObjectLocator("fl1", LocatorStrategy.CSS, "#child-frame", 1, true, false))
            );
            TestObject iframeObj = new TestObject(
                    TestObject.SCHEMA_VERSION_2_0,
                    "obj-iframe-btn",
                    "btn_frame",
                    null,
                    null,
                    TargetScope.EXPLICIT_FRAME_ANCESTRY,
                    false,
                    List.of(frameEntry),
                    List.of(
                            new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "iframe-save", 1, true, false),
                            new TestObjectLocator("l2", LocatorStrategy.CSS, "#frame-btn", 2, true, false)
                    ),
                    null,
                    null
            );
            ResolvedLocator iframeRes = resolver.resolve(page, iframeObj, true, 3000);
            assertEquals(1, iframeRes.getLocator().count());
            assertEquals("Frame Save", iframeRes.getLocator().textContent().trim());
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        System.out.println("[Phase 3 Real Chromium] Shadow DOM + Nested Shadow + Scoped + Iframe elapsedMs=" + elapsedMs);
    }

    private void assertStrategyResolvesId(Page page, LocatorStrategy strategy, String expr, String expectedId) {
        TestObject obj = new TestObject("obj-" + strategy.name() + "-" + expectedId, expectedId, List.of(
                new TestObjectLocator("l1", strategy, expr, 1, true, false)
        ));
        ResolvedLocator resolved = resolver.resolve(page, obj, true, 2000);
        assertEquals(1, resolved.getLocator().count());
        assertEquals(Boolean.TRUE, resolved.getLocator().evaluate("(el, id) => el.id === id", expectedId));
    }

    private void assertResolvedId(Page page, String roleExpr, String expectedId) {
        TestObject obj = new TestObject("obj-" + expectedId, expectedId, List.of(
                new TestObjectLocator("l1", LocatorStrategy.ROLE, roleExpr, 1, true, false)
        ));
        ResolvedLocator resolved = resolver.resolve(page, obj, true, 2000);
        assertEquals(1, resolved.getLocator().count());
        assertEquals(Boolean.TRUE, resolved.getLocator().evaluate("(el, id) => el.id === id", expectedId));
    }
}
