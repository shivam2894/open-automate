package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class ElementClassifierTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/classification", exchange -> serveFixture(exchange, "fixtures/advanced/classification-test.html"));
        server.createContext("/shadow", exchange -> serveFixture(exchange, "fixtures/advanced/shadow-dom-test.html"));
        server.createContext("/frame-shadow", exchange -> serveFixture(exchange, "fixtures/advanced/frame-shadow-test.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    private void serveFixture(com.sun.net.httpserver.HttpExchange exchange, String fixturePath) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(fixturePath)) {
            if (is == null) {
                byte[] notFound = "Fixture not found".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, notFound.length);
                exchange.getResponseBody().write(notFound);
                exchange.close();
                return;
            }
            byte[] bytes = is.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    @BeforeEach
    void setup() {
        page = browser.newPage();
    }

    @AfterEach
    void teardown() {
        if (page != null) {
            page.close();
        }
    }

    @AfterAll
    void teardownAll() {
        if (browser != null) {
            browser.close();
        }
        if (playwright != null) {
            playwright.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("B1-CLS-01: Classify native text input")
    void testClassifyNativeTextInput() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification c = ElementClassifier.classify(page.locator("#input-text"));

        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("input");
        assertThat(c.inputType()).isEqualTo("text");
        assertThat(c.implicitRole()).isEqualTo("textbox");
        assertThat(c.isContentEditable()).isFalse();
        assertThat(c.isDisabled()).isFalse();
        assertThat(c.isReadonly()).isFalse();
        assertThat(c.isInsideShadowRoot()).isFalse();
        assertThat(c.isInsideIframe()).isFalse();
    }

    @Test
    @DisplayName("B1-CLS-02: Classify native range input")
    void testClassifyNativeRangeInput() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification c = ElementClassifier.classify(page.locator("#input-range"));

        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("input");
        assertThat(c.inputType()).isEqualTo("range");
        assertThat(c.implicitRole()).isEqualTo("slider");
        assertThat(c.isSlider()).isTrue();
        assertThat(c.sliderMin()).isEqualTo(10.0);
        assertThat(c.sliderMax()).isEqualTo(200.0);
        assertThat(c.sliderValueNow()).isEqualTo(50.0);
    }

    @Test
    @DisplayName("B1-CLS-03: Classify native date input")
    void testClassifyNativeDateInput() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification c = ElementClassifier.classify(page.locator("#input-date"));

        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("input");
        assertThat(c.inputType()).isEqualTo("date");
        assertThat(c.isReadonly()).isFalse();
    }

    @Test
    @DisplayName("B1-CLS-04: Classify contenteditable editor")
    void testClassifyContenteditableEditor() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification c = ElementClassifier.classify(page.locator("#rich-editor"));

        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("div");
        assertThat(c.isContentEditable()).isTrue();
        assertThat(c.isRichText()).isTrue();
        assertThat(c.implicitRole()).isEqualTo("textbox");
        assertThat(c.getEffectiveRole()).isEqualTo("textbox");
    }

    @Test
    @DisplayName("B1-CLS-05: Classify ARIA combobox trigger and listbox")
    void testClassifyAriaCombobox() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification trigger = ElementClassifier.classify(page.locator("#aria-combobox-trigger"));

        assertThat(trigger).isNotNull();
        assertThat(trigger.explicitRole()).isEqualTo("combobox");
        assertThat(trigger.isCombobox()).isTrue();
        assertThat(trigger.isAriaExpanded()).isFalse();
        assertThat(trigger.ariaControls()).isEqualTo("aria-options-list");
        assertThat(trigger.ariaHasPopup()).isEqualTo("listbox");

        ElementClassification option = ElementClassifier.classify(page.locator("#opt-usa"));
        assertThat(option).isNotNull();
        assertThat(option.explicitRole()).isEqualTo("option");
        assertThat(option.isOption()).isTrue();
        assertThat(option.isAriaSelected()).isFalse();
    }

    @Test
    @DisplayName("B1-CLS-06: Classify ARIA custom slider")
    void testClassifyAriaSlider() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification c = ElementClassifier.classify(page.locator("#aria-slider"));

        assertThat(c).isNotNull();
        assertThat(c.explicitRole()).isEqualTo("slider");
        assertThat(c.isSlider()).isTrue();
        assertThat(c.sliderMin()).isEqualTo(0.0);
        assertThat(c.sliderMax()).isEqualTo(100.0);
        assertThat(c.sliderValueNow()).isEqualTo(65.0);
        assertThat(c.sliderOrientation()).isEqualTo("horizontal");
    }

    @Test
    @DisplayName("B1-CLS-07: Classify ARIA hierarchical tree and item")
    void testClassifyAriaTree() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification tree = ElementClassifier.classify(page.locator("#aria-tree"));
        assertThat(tree).isNotNull();
        assertThat(tree.isTree()).isTrue();

        ElementClassification item = ElementClassifier.classify(page.locator("#tree-node-1"));
        assertThat(item).isNotNull();
        assertThat(item.isTreeItem()).isTrue();
        assertThat(item.isAriaExpanded()).isTrue();

        ElementClassification leaf = ElementClassifier.classify(page.locator("#tree-node-1-1"));
        assertThat(leaf).isNotNull();
        assertThat(leaf.isTreeItem()).isTrue();
        assertThat(leaf.isAriaSelected()).isTrue();
    }

    @Test
    @DisplayName("B1-CLS-08: Classify table and ARIA grid")
    void testClassifyTableAndGrid() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        ElementClassification table = ElementClassifier.classify(page.locator("#test-table"));
        assertThat(table).isNotNull();
        assertThat(table.isGrid()).isTrue();

        ElementClassification th = ElementClassifier.classify(page.locator("#th-name"));
        assertThat(th).isNotNull();
        assertThat(th.implicitRole()).isEqualTo("columnheader");

        ElementClassification grid = ElementClassifier.classify(page.locator("#aria-grid"));
        assertThat(grid).isNotNull();
        assertThat(grid.isGrid()).isTrue();

        ElementClassification cell = ElementClassifier.classify(page.locator("#aria-grid-cell-1"));
        assertThat(cell).isNotNull();
        assertThat(cell.isGridCell()).isTrue();
    }

    @Test
    @DisplayName("B1-CLS-09: Classify disabled and read-only elements")
    void testClassifyDisabledAndReadonly() {
        page.navigate("http://127.0.0.1:" + port + "/classification");

        ElementClassification disabledInput = ElementClassifier.classify(page.locator("#input-disabled"));
        assertThat(disabledInput).isNotNull();
        assertThat(disabledInput.isDisabled()).isTrue();

        ElementClassification disabledAria = ElementClassifier.classify(page.locator("#aria-disabled"));
        assertThat(disabledAria).isNotNull();
        assertThat(disabledAria.isDisabled()).isTrue();

        ElementClassification readonlyInput = ElementClassifier.classify(page.locator("#input-readonly"));
        assertThat(readonlyInput).isNotNull();
        assertThat(readonlyInput.isReadonly()).isTrue();

        ElementClassification readonlyAria = ElementClassifier.classify(page.locator("#aria-readonly"));
        assertThat(readonlyAria).isNotNull();
        assertThat(readonlyAria.isReadonly()).isTrue();
    }

    @Test
    @DisplayName("B1-CLS-10: Classify element inside open Shadow DOM")
    void testClassifyOpenShadowDom() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        // Locate element inside open shadow DOM
        ElementClassification c = ElementClassifier.classify(page.locator("#shadow-btn"));
        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("button");
        assertThat(c.isInsideShadowRoot()).isTrue();
        assertThat(c.shadowRootMode()).isEqualTo("open");
        assertThat(c.shadowHostId()).isEqualTo("open-host");
    }

    @Test
    @DisplayName("B1-CLS-11: Classify element inside nested Shadow DOM")
    void testClassifyNestedShadowDom() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        ElementClassification c = ElementClassifier.classify(page.locator("#nested-span"));
        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("span");
        assertThat(c.isInsideShadowRoot()).isTrue();
        assertThat(c.shadowRootMode()).isEqualTo("open");
        assertThat(c.shadowHostId()).isEqualTo("nested-host");
    }

    @Test
    @DisplayName("B1-CLS-12: Classify element inside frame with open shadow DOM")
    void testClassifyFrameAndShadowDom() {
        page.navigate("http://127.0.0.1:" + port + "/frame-shadow");

        ElementClassification c = ElementClassifier.classify(
                page.frameLocator("#test-iframe").locator("#frame-shadow-btn")
        );
        assertThat(c).isNotNull();
        assertThat(c.tagName()).isEqualTo("button");
        assertThat(c.isInsideShadowRoot()).isTrue();
        assertThat(c.isInsideIframe()).isTrue();
    }

    @Test
    @DisplayName("B1-CLS-13: Missing, detached or null locator returns null safely")
    void testClassifyMissingOrDetached() {
        page.navigate("http://127.0.0.1:" + port + "/classification");

        assertThat(ElementClassifier.classify(null)).isNull();
        assertThat(ElementClassifier.classify(page.locator("#does-not-exist"))).isNull();
    }

    @Test
    @DisplayName("B2-CLS-14: Classify element on normal host with no shadow root")
    void testClassifyNoShadowHost() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        ElementClassification c = ElementClassifier.classify(page.locator("#no-shadow-host"));
        assertThat(c).isNotNull();
        assertThat(c.isShadowHost()).isFalse();
        assertThat(c.hostShadowRootMode()).isNull();
        assertThat(c.isClosedShadowRoot()).isFalse();
        assertThat(c.isOpenShadowRoot()).isFalse();
    }

    @Test
    @DisplayName("B2-CLS-15: Classify open shadow host element")
    void testClassifyOpenShadowHost() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        ElementClassification c = ElementClassifier.classify(page.locator("#open-host"));
        assertThat(c).isNotNull();
        assertThat(c.isShadowHost()).isTrue();
        assertThat(c.hostShadowRootMode()).isEqualTo("open");
        assertThat(c.isOpenShadowRoot()).isTrue();
        assertThat(c.isClosedShadowRoot()).isFalse();
    }

    @Test
    @DisplayName("B2-CLS-16: Classify closed shadow host with reliable provenance instrumentation")
    void testClassifyClosedShadowHostInstrumented() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        ElementClassification c = ElementClassifier.classify(page.locator("#closed-host"));
        assertThat(c).isNotNull();
        assertThat(c.isShadowHost()).isTrue();
        assertThat(c.hostShadowRootMode()).isEqualTo("closed");
        assertThat(c.isClosedShadowRoot()).isTrue();
        assertThat(c.isOpenShadowRoot()).isFalse();
    }

    @Test
    @DisplayName("B2-CLS-17: Inaccessible closed shadow host without provenance does NOT falsely report closed")
    void testClassifyUninstrumentedClosedShadowHost() {
        page.navigate("http://127.0.0.1:" + port + "/shadow");

        ElementClassification c = ElementClassifier.classify(page.locator("#uninstrumented-closed-host"));
        assertThat(c).isNotNull();
        assertThat(c.isShadowHost()).isFalse();
        assertThat(c.hostShadowRootMode()).isNull();
        assertThat(c.isClosedShadowRoot()).isFalse();
        assertThat(c.isOpenShadowRoot()).isFalse();
    }
}
