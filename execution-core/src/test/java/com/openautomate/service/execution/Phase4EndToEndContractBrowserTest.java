package com.openautomate.service.execution;

import tools.jackson.databind.ObjectMapper;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class Phase4EndToEndContractBrowserTest {

    private static Playwright playwright;
    private static Browser browser;
    private final PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
    private final ObjectMapper objectMapper = new ObjectMapper();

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
    void verifiesAllEightStrategiesAndJsonRoundTripInRealChromium() throws Exception {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <main>
                  <button id="el-tid" data-testid="pay-now-btn">Pay Now</button>
                  <div id="el-role" role="switch" aria-checked="true" aria-label="Auto Sync">On</div>
                  <label for="el-label">Work Email</label>
                  <input id="el-label" type="email" />
                  <input id="el-placeholder" placeholder="Search orders..." type="text" />
                  <p id="el-text">Unique Release Summary</p>
                  <img id="el-alt" src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" alt="Company Crest" />
                  <div id="el-css" class="card-panel"><span id="el-badge" class="badge-item">VIP</span></div>
                  <button id="el-xpath" name="confirmAction">Confirm Action</button>
                </main>
            """);

            List<Map.Entry<TestObjectLocator, String>> cases = List.of(
                    Map.entry(new TestObjectLocator("1", LocatorStrategy.TEST_ID, "pay-now-btn", 1, true, true), "el-tid"),
                    Map.entry(new TestObjectLocator("2", LocatorStrategy.ROLE, "switch[name=\"Auto Sync\"]", 1, true, false), "el-role"),
                    Map.entry(new TestObjectLocator("3", LocatorStrategy.LABEL, "Work Email", 1, true, true), "el-label"),
                    Map.entry(new TestObjectLocator("4", LocatorStrategy.PLACEHOLDER, "Search orders...", 1, true, true), "el-placeholder"),
                    Map.entry(new TestObjectLocator("5", LocatorStrategy.TEXT, "Unique Release Summary", 1, true, true), "el-text"),
                    Map.entry(new TestObjectLocator("6", LocatorStrategy.ALT_TEXT, "Company Crest", 1, true, true), "el-alt"),
                    Map.entry(new TestObjectLocator("7", LocatorStrategy.CSS, "#el-css > .badge-item", 1, true, false), "el-badge"),
                    Map.entry(new TestObjectLocator("8", LocatorStrategy.XPATH, "//button[@name='confirmAction']", 1, true, false), "el-xpath")
            );

            for (var entry : cases) {
                TestObject original = new TestObject("obj-" + entry.getKey().getStrategy().name(), "obj", List.of(entry.getKey()));
                String json = objectMapper.writeValueAsString(original);
                TestObject deserialized = objectMapper.readValue(json, TestObject.class);

                ResolvedLocator resolved = resolver.resolve(page, deserialized, true, 2000);
                assertEquals(1, resolved.getLocator().count());
                if (entry.getValue() != null) {
                    assertEquals(Boolean.TRUE, resolved.getLocator().evaluate("(el, id) => el.id === id", entry.getValue()));
                }
            }
        }
    }

    @Test
    void verifiesRankedFallbackAmbiguityRejectionAndDiagnosticsInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <button class="dup-btn">Duplicate 1</button>
                <button class="dup-btn">Duplicate 2</button>
                <button id="unique-target" data-testid="real-target">Target Button</button>
            """);

            // 1. Ambiguous (count=2) + invalid role + missing -> falls back to priority 4 unique TEST_ID
            TestObject fallbackObj = new TestObject("obj-fb", "btn_fb", List.of(
                    new TestObjectLocator("l1", LocatorStrategy.CSS, ".dup-btn", 1, true, false),
                    new TestObjectLocator("l2", LocatorStrategy.ROLE, "span[name=\"Bad\"]", 2, true, false),
                    new TestObjectLocator("l3", LocatorStrategy.CSS, "#does-not-exist", 3, true, false),
                    new TestObjectLocator("l4", LocatorStrategy.TEST_ID, "real-target", 4, true, false)
            ));
            ResolvedLocator resolved = resolver.resolve(page, fallbackObj, true, 4000);
            assertEquals("l4", resolved.getMatchedLocator().getId());
            assertEquals(Boolean.TRUE, resolved.getLocator().evaluate("el => el.id === 'unique-target'"));

            // 2. All fail -> LocatorResolutionException preserves diagnostics
            TestObject failObj = new TestObject("obj-fail", "btn_fail", List.of(
                    new TestObjectLocator("f1", LocatorStrategy.CSS, ".dup-btn", 1, true, false),
                    new TestObjectLocator("f2", LocatorStrategy.CSS, "#missing-1", 2, true, false)
            ));
            LocatorResolutionException ex = assertThrows(LocatorResolutionException.class,
                    () -> resolver.resolve(page, failObj, true, 2500));
            assertEquals(2, ex.getLocatorAttempts().size());
            assertEquals("AMBIGUOUS", ex.getLocatorAttempts().get(0).getStatus());
        }
    }

    @Test
    void verifiesNestedIframesAndInvalidFrameAncestryInRealChromium() {
        try (Page page = browser.newPage()) {
            page.setContent("""
                <button id="shared">Parent</button>
                <iframe id="outer-frame" srcdoc="
                  <button id='shared'>Outer</button>
                  <iframe id='inner-frame' srcdoc='<button id=&quot;shared&quot; data-testid=&quot;inner-shared&quot;>Inner</button>'></iframe>
                "></iframe>
            """);

            FrameAncestryEntry level1 = new FrameAncestryEntry(
                    1, "outer-frame", null,
                    List.of(new TestObjectLocator("fl1", LocatorStrategy.CSS, "#outer-frame", 1, true, false))
            );
            FrameAncestryEntry level2 = new FrameAncestryEntry(
                    2, "inner-frame", null,
                    List.of(new TestObjectLocator("fl2", LocatorStrategy.CSS, "#inner-frame", 1, true, false))
            );

            TestObject nestedObj = new TestObject(
                    TestObject.SCHEMA_VERSION_2_0,
                    "obj-nested-frame",
                    "btn_inner",
                    null,
                    null,
                    TargetScope.EXPLICIT_FRAME_ANCESTRY,
                    false,
                    List.of(level1, level2),
                    List.of(new TestObjectLocator("l1", LocatorStrategy.TEST_ID, "inner-shared", 1, true, false)),
                    null,
                    null
            );

            ResolvedLocator res = resolver.resolve(page, nestedObj, true, 3000);
            assertEquals(1, res.getLocator().count());
            assertEquals("Inner", res.getLocator().textContent().trim());
            assertEquals(2, res.getFrameLevel());

            // Empty frameAncestry under EXPLICIT_FRAME_ANCESTRY must throw INVALID_FRAME_ANCESTRY
            TestObject badAncestry = new TestObject(
                    TestObject.SCHEMA_VERSION_2_0,
                    "obj-bad",
                    "btn_bad",
                    null,
                    null,
                    TargetScope.EXPLICIT_FRAME_ANCESTRY,
                    false,
                    List.of(),
                    List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, "#shared", 1, true, false)),
                    null,
                    null
            );
            assertThrows(LocatorResolutionException.class, () -> resolver.resolve(page, badAncestry, true, 2000));
        }
    }

    @Test
    void runsRealChromiumExpandedBenchmarkAndRecordsMedianAndP95Latency() {
        List<Double> latenciesMs = new ArrayList<>();
        try (Page page = browser.newPage()) {
            page.setContent("""
                <main>
                  <button id="t1" data-testid="tid-1">One</button>
                  <button id="t2">Two</button>
                  <a id="t3" href="/docs">Docs</a>
                  <label for="t4">Email</label><input id="t4" type="email" />
                  <input id="t5" placeholder="Zip Code" type="text" />
                  <img id="t6" src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" alt="Logo" />
                  <p id="t7">Release 2026</p>
                  <div id="t8" role="switch" aria-label="Theme">On</div>
                  <div id="t9" data-card="c1"><button class="card-act">Go</button></div>
                  <div id="sh1"></div>
                  <div id="sh2"></div>
                  <iframe id="f1" srcdoc="<button id='fbtn'>Frame Btn</button>"></iframe>
                </main>
                <script>
                  const s1 = document.getElementById('sh1').attachShadow({ mode: 'open' });
                  s1.innerHTML = '<button id="sbtn" data-testid="sr1-btn">S1</button>';
                  const s2 = document.getElementById('sh2').attachShadow({ mode: 'open' });
                  s2.innerHTML = '<button id="sbtn">S2</button>';
                </script>
            """);

            List<TestObject> objects = List.of(
                    new TestObject("o1", "o1", List.of(new TestObjectLocator("1", LocatorStrategy.TEST_ID, "tid-1", 1, true, false))),
                    new TestObject("o2", "o2", List.of(new TestObjectLocator("1", LocatorStrategy.ROLE, "button[name=\"Two\"]", 1, true, false))),
                    new TestObject("o3", "o3", List.of(new TestObjectLocator("1", LocatorStrategy.ROLE, "link[name=\"Docs\"]", 1, true, false))),
                    new TestObject("o4", "o4", List.of(new TestObjectLocator("1", LocatorStrategy.LABEL, "Email", 1, true, false))),
                    new TestObject("o5", "o5", List.of(new TestObjectLocator("1", LocatorStrategy.PLACEHOLDER, "Zip Code", 1, true, false))),
                    new TestObject("o6", "o6", List.of(new TestObjectLocator("1", LocatorStrategy.ALT_TEXT, "Logo", 1, true, false))),
                    new TestObject("o7", "o7", List.of(new TestObjectLocator("1", LocatorStrategy.TEXT, "Release 2026", 1, true, false))),
                    new TestObject("o8", "o8", List.of(new TestObjectLocator("1", LocatorStrategy.ROLE, "switch[name=\"Theme\"]", 1, true, false))),
                    new TestObject("o9", "o9", List.of(new TestObjectLocator("1", LocatorStrategy.CSS, "[data-card=\"c1\"] .card-act", 1, true, false))),
                    new TestObject("o10", "o10", List.of(new TestObjectLocator("1", LocatorStrategy.TEST_ID, "sr1-btn", 1, true, false))),
                    new TestObject("o11", "o11", List.of(new TestObjectLocator("1", LocatorStrategy.CSS, "#sh2 #sbtn", 1, true, false))),
                    new TestObject("o12", "o12", List.of(new TestObjectLocator("1", LocatorStrategy.XPATH, "//*[@id='t2']", 1, true, false))),
                    new TestObject(TestObject.SCHEMA_VERSION_2_0, "o13", "o13", null, null, TargetScope.EXPLICIT_FRAME_ANCESTRY, false,
                            List.of(new FrameAncestryEntry(1, "f1", null, List.of(new TestObjectLocator("fl", LocatorStrategy.CSS, "#f1", 1, true, false)))),
                            List.of(new TestObjectLocator("1", LocatorStrategy.CSS, "#fbtn", 1, true, false)), null, null)
            );

            for (TestObject obj : objects) {
                long t0 = System.nanoTime();
                ResolvedLocator res = resolver.resolve(page, obj, true, 2000);
                double ms = (System.nanoTime() - t0) / 1_000_000.0;
                latenciesMs.add(ms);
                assertEquals(1, res.getLocator().count());
            }
        }

        Collections.sort(latenciesMs);
        double median = latenciesMs.get(latenciesMs.size() / 2);
        double p95 = latenciesMs.get(Math.min(latenciesMs.size() - 1, (int) Math.ceil(0.95 * latenciesMs.size()) - 1));
        System.out.printf("[Phase 4 Real Chromium Benchmark] sampleCount=%d successRate=100.0%% medianMs=%.2f p95Ms=%.2f%n",
                latenciesMs.size(), median, p95);
    }
}
