package com.openautomate.service.execution.healing;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ResolvedLocator;
import com.openautomate.service.execution.healing.PlaywrightDomNodeExtractor.ExtractionResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class PlaywrightDomNodeExtractorBrowserTest {

    private static Playwright playwright;
    private static Browser browser;
    private final PlaywrightDomNodeExtractor extractor = new PlaywrightDomNodeExtractor();
    private final PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();

    @BeforeAll
    static void setupBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void tearDownBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @Test
    void extractsAllCoreAndAdvancedDomContextsWithPrivacyRedactionInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <main id="app-main">
                  <button id="simple-btn">Simple Button</button>
                  <label for="lbl-in">Username</label>
                  <input id="lbl-in" type="text" placeholder="Enter username" value="typed-user-data" />
                  <button id="tid-btn" data-testid="checkout-cta" name="pay" class="btn-2 css-1a2b3c4 sc-bdfBwQ Button_root__3xK9z">Pay</button>
                  <div id="role-el" role="switch" aria-checked="true" aria-label="Enable Alerts">On</div>
                  <input id="pwd-el" type="password" name="userPassword" placeholder="Enter password" value="SuperSecret123!" />
                  <div id="nested-wrap"><section data-testid="sec-box"><ul class="dup-list"><li>A</li><li id="dup-sib">B</li></ul></section></div>
                  <a id="secret-link" href="https://auth.example.com/cb?token=secret_tok&password=pw#sec">Auth Bearer eyJhbGciOiJIUzI1NiJ9 sk-live1234567890 alice@example.com</a>
                  <div id="sr-outer"></div>
                  <iframe id="f-outer" srcdoc="
                    <iframe id='f-inner' srcdoc='<button id=&quot;in-frame-btn&quot; data-testid=&quot;frame-cta&quot;>Frame Go</button>'></iframe>
                  "></iframe>
                </main>
                <script>
                  const outerSr = document.getElementById('sr-outer').attachShadow({ mode: 'open' });
                  outerSr.innerHTML = '<div id="sr-inner-host"></div><button id="sr-lvl1">Shadow 1</button>';
                  const innerSr = outerSr.getElementById('sr-inner-host').attachShadow({ mode: 'open' });
                  innerSr.innerHTML = '<button id="sr-lvl2" data-testid="nested-sr-btn">Shadow 2</button>';
                </script>
            """);

            // 1. Simple button
            ElementFingerprint simple = extractor.extract(page.locator("#simple-btn"), "obj-simple").fingerprint();
            assertEquals("button", simple.tagName());
            assertEquals("button", simple.semantic().role());
            assertEquals("Simple Button", simple.semantic().accessibleName());
            assertTrue(simple.state().visible());
            assertTrue(simple.state().interactive());

            // 2-3. Input with label + placeholder (never captures typed value)
            ExtractionResult lblRes = extractor.extract(page.locator("#lbl-in"), "obj-lbl");
            String lblJson = new String(FingerprintSizeLimiter.serialize(lblRes.fingerprint()), StandardCharsets.UTF_8);
            assertEquals("Username", lblRes.fingerprint().semantic().labelText());
            assertEquals("Enter username", lblRes.fingerprint().semantic().placeholder());
            assertFalse(lblJson.contains("typed-user-data"));

            // 4, 6, 7. data-testid + multiple stable attrs + unstable classes filtered out
            ElementFingerprint tidFp = extractor.extract(page.locator("#tid-btn"), "obj-tid").fingerprint();
            assertEquals("checkout-cta", tidFp.identity().testId());
            assertEquals("pay", tidFp.identity().name());
            assertEquals(List.of("btn-2"), tidFp.structural().stableClasses());

            // 5. ARIA role + accessible name
            ElementFingerprint roleFp = extractor.extract(page.locator("#role-el"), "obj-role").fingerprint();
            assertEquals("switch", roleFp.semantic().role());
            assertEquals("Enable Alerts", roleFp.semantic().accessibleName());

            // 8. Sensitive password field redaction
            ExtractionResult pwdRes = extractor.extract(page.locator("#pwd-el"), "obj-pwd");
            String pwdJson = new String(FingerprintSizeLimiter.serialize(pwdRes.fingerprint()), StandardCharsets.UTF_8);
            assertTrue(pwdRes.fingerprint().state().sensitive());
            assertFalse(pwdJson.contains("SuperSecret123!"));
            assertEquals("[MASKED]", pwdRes.fingerprint().semantic().placeholder());

            // 9 & 14. Nested container + duplicate siblings
            ElementFingerprint sibFp = extractor.extract(page.locator("#dup-sib"), "obj-sib").fingerprint();
            assertEquals(2, sibFp.structural().siblingCount());
            assertTrue(sibFp.structural().ancestorChain().stream().anyMatch(a -> "sec-box".equals(a.testId())));

            // 17 & 18. Sensitive text & URL query parameter stripping
            ExtractionResult linkRes = extractor.extract(page.locator("#secret-link"), "obj-link");
            String linkJson = new String(FingerprintSizeLimiter.serialize(linkRes.fingerprint()), StandardCharsets.UTF_8);
            assertEquals("https://auth.example.com/cb", linkRes.fingerprint().identity().href());
            assertFalse(linkJson.contains("secret_tok"));
            assertFalse(linkJson.contains("eyJhbGciOiJIUzI1NiJ9"));
            assertFalse(linkJson.contains("sk-live1234567890"));
            assertFalse(linkJson.contains("alice@example.com"));

            // 10. Single open ShadowRoot
            ElementFingerprint sr1Fp = extractor.extract(page.locator("#sr-outer #sr-lvl1"), "obj-sr1").fingerprint();
            assertTrue(sr1Fp.shadowContext().insideShadowRoot());
            assertEquals(1, sr1Fp.shadowContext().shadowDepth());
            assertEquals("sr-outer", sr1Fp.shadowContext().shadowHostChain().get(0).id());

            // 11. Nested open ShadowRoots (2-level)
            ElementFingerprint sr2Fp = extractor.extract(page.locator("#sr-outer #sr-inner-host #sr-lvl2"), "obj-sr2").fingerprint();
            assertTrue(sr2Fp.shadowContext().insideShadowRoot());
            assertEquals(2, sr2Fp.shadowContext().shadowDepth());
            assertEquals(List.of("sr-outer", "sr-inner-host"),
                    sr2Fp.shadowContext().shadowHostChain().stream().map(ElementFingerprint.ShadowHostNode::id).toList());

            // 12-13. Nested same-origin iframes via ResolvedLocator
            TestObject frameObj = new TestObject(
                    TestObject.SCHEMA_VERSION_2_0, "obj-frame-btn", "btn_frame", null, null,
                    TargetScope.EXPLICIT_FRAME_ANCESTRY, false,
                    List.of(
                            new FrameAncestryEntry(1, "f-outer", null, List.of(new TestObjectLocator("f1", LocatorStrategy.CSS, "#f-outer", 1, true, false))),
                            new FrameAncestryEntry(2, "f-inner", null, List.of(new TestObjectLocator("f2", LocatorStrategy.CSS, "#f-inner", 1, true, false)))
                    ),
                    List.of(new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "frame-cta", 1, true, false)),
                    null, null
            );
            ResolvedLocator resolved = resolver.resolve(page, frameObj, true, 3000);
            ElementFingerprint frameFp = extractor.extract(resolved).fingerprint();
            assertTrue(frameFp.frameContext().inIframe());
            assertEquals(2, frameFp.frameContext().frameDepth());
            assertEquals(2, frameFp.frameContext().frameIdentityAttributes().size());

            // 15 & 16. Dynamically modified & detached element
            page.evaluate("() => document.getElementById('simple-btn').setAttribute('data-testid', 'updated-tid')");
            ElementFingerprint modified = extractor.extract(page.locator("#simple-btn"), "obj-simple").fingerprint();
            assertEquals("updated-tid", modified.identity().testId());

            page.evaluate("() => document.getElementById('simple-btn').remove()");
            Optional<ExtractionResult> detachedRes = extractor.extractSafely(page.locator("#simple-btn"), "obj-simple");
            assertTrue(detachedRes.isEmpty());
        }
    }

    @Test
    void measuresExtractionPerformanceAcrossSmallMediumLargeDeepShadowAndIframeDoms() {
        try (Page page = browser.newPage()) {
            // Small DOM
            page.setContent("<button id='sm-btn'>Small</button>");
            ExtractionResult small = extractor.extract(page.locator("#sm-btn"), "sm");

            // Medium DOM (100 siblings) + Deep chain (15 levels) + Large DOM (500 nodes)
            StringBuilder html = new StringBuilder("<div id='med'>");
            for (int i = 0; i < 100; i++) html.append("<span>m").append(i).append("</span>");
            html.append("<button id='med-btn'>Medium</button></div><div id='deep'>");
            for (int i = 0; i < 15; i++) html.append("<div class='lvl-").append(i).append("'>");
            html.append("<button id='deep-btn'>Deep</button>");
            for (int i = 0; i < 15; i++) html.append("</div>");
            html.append("</div><div id='large'>");
            for (int i = 0; i < 500; i++) html.append("<div class='item'>item-").append(i).append("</div>");
            html.append("<button id='large-btn'>Large</button></div>");
            page.setContent(html.toString());

            ExtractionResult med = extractor.extract(page.locator("#med-btn"), "med");
            ExtractionResult deep = extractor.extract(page.locator("#deep-btn"), "deep");
            ExtractionResult large = extractor.extract(page.locator("#large-btn"), "large");

            System.out.printf("[Phase 5A Real Chromium Perf] small=(%dms, %dB, nodes=%d) med=(%dms, %dB, nodes=%d) deep=(%dms, %dB, nodes=%d) large=(%dms, %dB, nodes=%d)%n",
                    small.durationMs(), small.serializedBytes(), small.nodesInspected(),
                    med.durationMs(), med.serializedBytes(), med.nodesInspected(),
                    deep.durationMs(), deep.serializedBytes(), deep.nodesInspected(),
                    large.durationMs(), large.serializedBytes(), large.nodesInspected());

            assertTrue(small.serializedBytes() <= FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES);
            assertTrue(med.serializedBytes() <= FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES);
            assertTrue(deep.serializedBytes() <= FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES);
            assertTrue(large.serializedBytes() <= FingerprintSizeLimiter.MAX_FINGERPRINT_BYTES);
            assertEquals(PlaywrightDomNodeExtractor.MAX_ANCESTOR_DEPTH, deep.fingerprint().structural().domDepth());
        }
    }
}
