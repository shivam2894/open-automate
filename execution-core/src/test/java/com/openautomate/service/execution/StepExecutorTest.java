package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.*;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StepExecutorTest {

        private static HttpServer localServer;
        private static int localServerPort;
        private static Playwright playwright;
        private static Browser chromiumBrowser;
        private static Browser firefoxBrowser;
        private static Browser webkitBrowser;
        private static StepExecutor stepExecutor;

        private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex,
                        int timeoutMs) {
                return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs,
                                null, null);
        }

        private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex,
                        int timeoutMs,
                        TestObjectResolver objectResolver) {
                return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs,
                                objectResolver, null);
        }

        private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex,
                        int timeoutMs,
                        TestObjectResolver objectResolver, java.nio.file.Path resourceBaseDir) {
                return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs,
                                objectResolver, resourceBaseDir);
        }

        private StepExecutionResult executeStep(BrowserSessionContext sessionContext, String projectId, TestStep step,
                        int stepIndex, int timeoutMs,
                        TestObjectResolver objectResolver) {
                return stepExecutor.executeStep(sessionContext, projectId, step, stepIndex, timeoutMs, objectResolver,
                                null);
        }

        @BeforeAll
        static void setUpAll() throws Exception {
                localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                localServerPort = localServer.getAddress().getPort();

                localServer.createContext("/test", exchange -> {
                        String html = """
                                        <!DOCTYPE html>
                                        <html>
                                        <head><title>Phase 1 Form Controls Test Page</title></head>
                                        <body>
                                            <h1 id="header">Welcome to OpenAutomate</h1>
                                            <input id="username" type="text" placeholder="Enter username" />
                                            <input id="password" type="password" placeholder="Enter password" />
                                            <input id="prefilled-input" type="text" value="Original Value" />
                                            <textarea id="prefilled-textarea">Original Textarea Content</textarea>
                                            <button id="submit-btn" onclick="document.getElementById('header').innerText = 'Submitted: ' + document.getElementById('username').value;">Submit</button>

                                            <!-- Native Selects -->
                                            <select id="country">
                                                <option value="">-- Select Country --</option>
                                                <option value="US">United States</option>
                                                <option value="IN">India</option>
                                                <option value="UK">United Kingdom</option>
                                                <option value="CA">Canada</option>
                                            </select>

                                            <select id="skills" multiple>
                                                <option value="java">Java</option>
                                                <option value="python">Python</option>
                                                <option value="ts">TypeScript</option>
                                                <option value="go">Go</option>
                                            </select>

                                            <select id="empty-select">
                                            </select>

                                            <!-- Checkboxes & Switches -->
                                            <input id="chk-newsletter" type="checkbox" />
                                            <input id="chk-terms" type="checkbox" checked />
                                            <div id="toggle-dark" role="switch" aria-checked="false" onclick="this.setAttribute('aria-checked', this.getAttribute('aria-checked') === 'true' ? 'false' : 'true');">Dark Mode</div>
                                            <div id="aria-checkbox" role="checkbox" aria-checked="false" onclick="this.setAttribute('aria-checked', this.getAttribute('aria-checked') === 'true' ? 'false' : 'true');">ARIA Checkbox</div>

                                            <!-- Radio Buttons -->
                                            <input id="radio-card" type="radio" name="payment" value="card" checked />
                                            <input id="radio-upi" type="radio" name="payment" value="upi" />
                                            <input id="radio-netbanking" type="radio" name="payment" value="netbanking" />

                                            <!-- HTML5 Extended Controls -->
                                            <input id="rng-volume" type="range" min="0" max="100" step="5" value="20" />
                                            <input id="clr-theme" type="color" value="#000000" />
                                            <input id="dt-birth" type="date" />
                                            <input id="tm-alarm" type="time" />
                                            <input id="dt-appointment" type="datetime-local" />

                                            <!-- Custom Dropdown Mock -->
                                            <div id="custom-dropdown-trigger" aria-expanded="false" onclick="var m = document.getElementById('custom-dropdown-menu'); var open = m.style.display==='block'; m.style.display = open ? 'none' : 'block'; this.setAttribute('aria-expanded', !open);">Select Option</div>
                                            <div id="custom-dropdown-menu" style="display:none;">
                                                <input id="custom-search-input" type="text" placeholder="Search..." oninput="/* filter */" />
                                                <div class="custom-opt" role="option" id="custom-opt-india" onclick="document.getElementById('custom-dropdown-trigger').innerText='India'; document.getElementById('custom-dropdown-menu').style.display='none'; document.getElementById('custom-dropdown-trigger').setAttribute('aria-expanded', 'false');">India</div>
                                                <div class="custom-opt" role="option" id="custom-opt-usa" onclick="document.getElementById('custom-dropdown-trigger').innerText='United States'; document.getElementById('custom-dropdown-menu').style.display='none'; document.getElementById('custom-dropdown-trigger').setAttribute('aria-expanded', 'false');">United States</div>
                                            </div>

                                            <!-- Multi-Select Custom Dropdown Mock -->
                                            <div id="custom-multi-trigger" aria-expanded="false" onclick="var m = document.getElementById('custom-multi-menu'); var open = m.style.display==='block'; m.style.display = open ? 'none' : 'block'; this.setAttribute('aria-expanded', !open);">Multi Options</div>
                                            <div id="custom-multi-menu" class="custom-dropdown-menu" style="display:none;">
                                                <div class="custom-multi-opt" role="option" id="multi-opt-apple" onclick="this.classList.toggle('selected');">Apple</div>
                                                <div class="custom-multi-opt" role="option" id="multi-opt-banana" onclick="this.classList.toggle('selected');">Banana</div>
                                            </div>

                                            <!-- Portal-Rendered Dropdown Mock -->
                                            <div id="portal-container">
                                                <div id="portal-trigger" aria-expanded="false" onclick="document.getElementById('portal-body-menu').style.display='block'; this.setAttribute('aria-expanded', 'true');">Portal Trigger</div>
                                            </div>
                                            <div id="portal-body-menu" style="display:none;">
                                                <div class="portal-opt" role="option" id="portal-opt-x" onclick="document.getElementById('portal-trigger').innerText='Option X'; document.getElementById('portal-body-menu').style.display='none'; document.getElementById('portal-trigger').setAttribute('aria-expanded', 'false');">Option X</div>
                                            </div>

                                            <!-- Phase 2 File Upload Inputs -->
                                            <input id="single-file-input" type="file" />
                                            <input id="multi-file-input" type="file" multiple />
                                            <input id="hidden-file-input" type="file" style="display:none;" />
                                            <button id="not-file-input">Not a file input</button>

                                            <!-- Phase 3 Mouse and Keyboard Interactions -->
                                            <div id="dblclick-box" ondblclick="this.innerText = 'Double Clicked!'; this.classList.add('done');">Double Click Me</div>
                                            <div id="rightclick-box" oncontextmenu="event.preventDefault(); this.innerText = 'Context Menu Triggered!'; this.classList.add('done');">Right Click Me</div>
                                            <div id="hover-box" onmouseenter="this.innerText = 'Hovered!'; document.getElementById('hover-menu').style.display = 'block';">Hover Over Me</div>
                                            <div id="hover-menu" style="display:none;">Dynamic Menu Content</div>
                                            <div id="drag-source" draggable="true" ondragstart="event.dataTransfer.setData('text', 'source-data'); this.innerText = 'Dragging';">Drag Item</div>
                                            <div id="drag-dest" ondragover="event.preventDefault();" ondrop="event.preventDefault(); this.innerText = 'Dropped!'; this.classList.add('dropped');">Drop Target</div>
                                            <input id="key-input" onkeydown="document.getElementById('key-log').innerText = 'Key: ' + (event.ctrlKey ? 'Ctrl+' : '') + (event.shiftKey ? 'Shift+' : '') + event.key;" />
                                            <span id="key-log">None</span>
                                            <div id="scroll-container" style="height: 100px; width: 100px; overflow: scroll;">
                                                <div style="height: 1000px; width: 1000px;">Inside Scroll Container</div>
                                            </div>
                                            <div id="bottom-marker" style="margin-top: 2000px;">Bottom of Page</div>

                                            <!-- Phase 4 Browser Dialogs, Tabs, Popups & Downloads -->
                                            <button id="btn-alert" onclick="alert('Hello from Alert!');">Show Alert</button>
                                            <button id="btn-confirm" onclick="document.getElementById('confirm-result').innerText = confirm('Are you sure?') ? 'Confirmed' : 'Cancelled';">Show Confirm</button>
                                            <span id="confirm-result"></span>
                                            <button id="btn-prompt" onclick="document.getElementById('prompt-result').innerText = prompt('Enter your name:', 'DefaultName');">Show Prompt</button>
                                            <span id="prompt-result"></span>
                                            <button id="btn-delayed-alert" onclick="alert('Delayed Alert!');">Delayed Alert</button>

                                            <button id="btn-custom-file-picker" onclick="document.getElementById('custom-hidden-file-input').click();">Pick File</button>
                                            <input type="file" id="custom-hidden-file-input" multiple style="display:none;" onchange="document.getElementById('custom-file-result').innerText = this.files.length + ' files: ' + this.files[0].name;" />
                                            <span id="custom-file-result"></span>

                                            <a id="link-popup" href="/popup" target="_blank">Open Popup</a>
                                            <a id="link-download" href="/download-text" download="sample-download.txt">Download Sample</a>
                                            <a id="link-download-empty" href="/download-empty" download="empty-file.dat">Download Empty</a>

                                            <script>
                                                window.recordedKeyEvents = [];
                                                window.addEventListener('keydown', function(e) {
                                                    window.recordedKeyEvents.push({ type: 'keydown', key: e.key, ctrl: e.ctrlKey, alt: e.altKey, shift: e.shiftKey, meta: e.metaKey });
                                                });
                                                window.addEventListener('keyup', function(e) {
                                                    window.recordedKeyEvents.push({ type: 'keyup', key: e.key, ctrl: e.ctrlKey, alt: e.altKey, shift: e.shiftKey, meta: e.metaKey });
                                                });
                                            </script>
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

                localServer.createContext("/popup", exchange -> {
                        String html = """
                                        <!DOCTYPE html>
                                        <html>
                                        <head><title>Popup Tab</title></head>
                                        <body>
                                            <h1 id="popup-header">Popup Window</h1>
                                            <button id="btn-popup-close" onclick="window.close();">Close Me</button>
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

                localServer.createContext("/download-text", exchange -> {
                        byte[] bytes = "OpenAutomate Sample Download Content 12345\n".getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "text/plain");
                        exchange.getResponseHeaders().set("Content-Disposition",
                                        "attachment; filename=\"sample-download.txt\"");
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (OutputStream os = exchange.getResponseBody()) {
                                os.write(bytes);
                        }
                });

                localServer.createContext("/download-empty", exchange -> {
                        byte[] bytes = new byte[0];
                        exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                        exchange.getResponseHeaders().set("Content-Disposition",
                                        "attachment; filename=\"empty-file.dat\"");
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

                NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
                PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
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
                if (chromiumBrowser != null)
                        chromiumBrowser.close();
                if (firefoxBrowser != null)
                        firefoxBrowser.close();
                if (webkitBrowser != null)
                        webkitBrowser.close();
                if (playwright != null)
                        playwright.close();
                if (localServer != null)
                        localServer.stop(0);
        }

        private Map<String, TestObject> buildTestRepository() {
                Map<String, TestObject> repo = new HashMap<>();

                repo.put("obj-header", new TestObject("obj-header", "Page Header", List.of(
                                new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#header", 1, true, null))));
                repo.put("obj-username", new TestObject("obj-username", "Username Input", List.of(
                                new TestObjectLocator("loc-user", LocatorStrategy.CSS, "#username", 1, true, null))));
                repo.put("obj-btn", new TestObject("obj-btn", "Submit Button", List.of(
                                new TestObjectLocator("loc-btn", LocatorStrategy.CSS, "#submit-btn", 1, true, null))));
                repo.put("obj-country", new TestObject("obj-country", "Country Select", List.of(
                                new TestObjectLocator("loc-country", LocatorStrategy.CSS, "#country", 1, true, null))));
                repo.put("obj-skills", new TestObject("obj-skills", "Skills Multi-Select", List.of(
                                new TestObjectLocator("loc-skills", LocatorStrategy.CSS, "#skills", 1, true, null))));
                repo.put("obj-newsletter", new TestObject("obj-newsletter", "Newsletter Checkbox", List.of(
                                new TestObjectLocator("loc-news", LocatorStrategy.CSS, "#chk-newsletter", 1, true,
                                                null))));
                repo.put("obj-terms", new TestObject("obj-terms", "Terms Checkbox", List.of(
                                new TestObjectLocator("loc-terms", LocatorStrategy.CSS, "#chk-terms", 1, true, null))));
                repo.put("obj-toggle-dark", new TestObject("obj-toggle-dark", "Dark Mode Switch", List.of(
                                new TestObjectLocator("loc-dark", LocatorStrategy.CSS, "#toggle-dark", 1, true,
                                                null))));
                repo.put("obj-radio-card", new TestObject("obj-radio-card", "Card Radio", List.of(
                                new TestObjectLocator("loc-rcard", LocatorStrategy.CSS, "#radio-card", 1, true,
                                                null))));
                repo.put("obj-radio-upi", new TestObject("obj-radio-upi", "UPI Radio", List.of(
                                new TestObjectLocator("loc-rupi", LocatorStrategy.CSS, "#radio-upi", 1, true, null))));
                repo.put("obj-volume", new TestObject("obj-volume", "Volume Slider", List.of(
                                new TestObjectLocator("loc-vol", LocatorStrategy.CSS, "#rng-volume", 1, true, null))));
                repo.put("obj-color", new TestObject("obj-color", "Theme Color", List.of(
                                new TestObjectLocator("loc-clr", LocatorStrategy.CSS, "#clr-theme", 1, true, null))));
                repo.put("obj-birth", new TestObject("obj-birth", "Birth Date", List.of(
                                new TestObjectLocator("loc-bdt", LocatorStrategy.CSS, "#dt-birth", 1, true, null))));
                repo.put("obj-alarm", new TestObject("obj-alarm", "Alarm Time", List.of(
                                new TestObjectLocator("loc-alm", LocatorStrategy.CSS, "#tm-alarm", 1, true, null))));
                repo.put("obj-appointment", new TestObject("obj-appointment", "Appointment DateTime", List.of(
                                new TestObjectLocator("loc-app", LocatorStrategy.CSS, "#dt-appointment", 1, true,
                                                null))));
                repo.put("obj-cust-trigger", new TestObject("obj-cust-trigger", "Custom Dropdown Trigger", List.of(
                                new TestObjectLocator("loc-cdtrig", LocatorStrategy.CSS, "#custom-dropdown-trigger", 1,
                                                true, null))));
                repo.put("obj-cust-opt-india", new TestObject("obj-cust-opt-india", "Custom Option India", List.of(
                                new TestObjectLocator("loc-cdin", LocatorStrategy.CSS, "#custom-opt-india", 1, true,
                                                null))));
                repo.put("obj-password", new TestObject("obj-password", "Password Input", List.of(
                                new TestObjectLocator("loc-pass", LocatorStrategy.CSS, "#password", 1, true, null))));
                repo.put("obj-empty-select", new TestObject("obj-empty-select", "Empty Select", List.of(
                                new TestObjectLocator("loc-empty", LocatorStrategy.CSS, "#empty-select", 1, true,
                                                null))));
                repo.put("obj-aria-checkbox", new TestObject("obj-aria-checkbox", "ARIA Checkbox", List.of(
                                new TestObjectLocator("loc-ariachk", LocatorStrategy.CSS, "#aria-checkbox", 1, true,
                                                null))));
                repo.put("obj-multi-trigger", new TestObject("obj-multi-trigger", "Multi Dropdown Trigger", List.of(
                                new TestObjectLocator("loc-mtrig", LocatorStrategy.CSS, "#custom-multi-trigger", 1,
                                                true, null))));
                repo.put("obj-multi-opt-apple", new TestObject("obj-multi-opt-apple", "Option Apple", List.of(
                                new TestObjectLocator("loc-apple", LocatorStrategy.CSS, "#multi-opt-apple", 1, true,
                                                null))));
                repo.put("obj-multi-opt-banana", new TestObject("obj-multi-opt-banana", "Option Banana", List.of(
                                new TestObjectLocator("loc-banana", LocatorStrategy.CSS, "#multi-opt-banana", 1, true,
                                                null))));
                repo.put("obj-portal-trigger", new TestObject("obj-portal-trigger", "Portal Trigger", List.of(
                                new TestObjectLocator("loc-ptrig", LocatorStrategy.CSS, "#portal-trigger", 1, true,
                                                null))));
                repo.put("obj-portal-opt-x", new TestObject("obj-portal-opt-x", "Portal Option X", List.of(
                                new TestObjectLocator("loc-popt", LocatorStrategy.CSS, "#portal-opt-x", 1, true,
                                                null))));
                repo.put("obj-prefilled-input", new TestObject("obj-prefilled-input", "Prefilled Input", List.of(
                                new TestObjectLocator("loc-pi", LocatorStrategy.CSS, "#prefilled-input", 1, true,
                                                null))));
                repo.put("obj-prefilled-textarea",
                                new TestObject("obj-prefilled-textarea", "Prefilled Textarea", List.of(
                                                new TestObjectLocator("loc-pt", LocatorStrategy.CSS,
                                                                "#prefilled-textarea", 1, true, null))));

                // Phase 2 Objects
                repo.put("obj-single-file", new TestObject("obj-single-file", "Single File Input", List.of(
                                new TestObjectLocator("loc-sfile", LocatorStrategy.CSS, "#single-file-input", 1, true,
                                                null))));
                repo.put("obj-multi-file", new TestObject("obj-multi-file", "Multiple File Input", List.of(
                                new TestObjectLocator("loc-mfile", LocatorStrategy.CSS, "#multi-file-input", 1, true,
                                                null))));
                repo.put("obj-hidden-file", new TestObject("obj-hidden-file", "Hidden File Input", List.of(
                                new TestObjectLocator("loc-hfile", LocatorStrategy.CSS, "#hidden-file-input", 1, true,
                                                null))));
                repo.put("obj-not-file", new TestObject("obj-not-file", "Not A File Input", List.of(
                                new TestObjectLocator("loc-nfile", LocatorStrategy.CSS, "#not-file-input", 1, true,
                                                null))));

                // Phase 3 Objects
                repo.put("obj-dblclick", new TestObject("obj-dblclick", "Double Click Target", List.of(
                                new TestObjectLocator("loc-dbl", LocatorStrategy.CSS, "#dblclick-box", 1, true,
                                                null))));
                repo.put("obj-rightclick", new TestObject("obj-rightclick", "Right Click Target", List.of(
                                new TestObjectLocator("loc-rc", LocatorStrategy.CSS, "#rightclick-box", 1, true,
                                                null))));
                repo.put("obj-hover", new TestObject("obj-hover", "Hover Target", List.of(
                                new TestObjectLocator("loc-hov", LocatorStrategy.CSS, "#hover-box", 1, true, null))));
                repo.put("obj-hover-menu", new TestObject("obj-hover-menu", "Hover Menu Target", List.of(
                                new TestObjectLocator("loc-hmenu", LocatorStrategy.CSS, "#hover-menu", 1, true,
                                                null))));
                repo.put("obj-drag-src", new TestObject("obj-drag-src", "Drag Source", List.of(
                                new TestObjectLocator("loc-dsrc", LocatorStrategy.CSS, "#drag-source", 1, true,
                                                null))));
                repo.put("obj-drag-dst", new TestObject("obj-drag-dst", "Drag Destination", List.of(
                                new TestObjectLocator("loc-ddst", LocatorStrategy.CSS, "#drag-dest", 1, true, null))));
                repo.put("obj-key-input", new TestObject("obj-key-input", "Key Input", List.of(
                                new TestObjectLocator("loc-kinput", LocatorStrategy.CSS, "#key-input", 1, true,
                                                null))));
                repo.put("obj-key-log", new TestObject("obj-key-log", "Key Log", List.of(
                                new TestObjectLocator("loc-klog", LocatorStrategy.CSS, "#key-log", 1, true, null))));
                repo.put("obj-scroll-container", new TestObject("obj-scroll-container", "Scroll Container", List.of(
                                new TestObjectLocator("loc-scont", LocatorStrategy.CSS, "#scroll-container", 1, true,
                                                null))));
                repo.put("obj-bottom-marker", new TestObject("obj-bottom-marker", "Bottom Marker", List.of(
                                new TestObjectLocator("loc-bmark", LocatorStrategy.CSS, "#bottom-marker", 1, true,
                                                null))));

                // Phase 4 Objects
                repo.put("obj-btn-alert", new TestObject("obj-btn-alert", "Alert Button", List.of(
                                new TestObjectLocator("loc-alert", LocatorStrategy.CSS, "#btn-alert", 1, true, null))));
                repo.put("obj-btn-confirm", new TestObject("obj-btn-confirm", "Confirm Button", List.of(
                                new TestObjectLocator("loc-confirm", LocatorStrategy.CSS, "#btn-confirm", 1, true,
                                                null))));
                repo.put("obj-btn-prompt", new TestObject("obj-btn-prompt", "Prompt Button", List.of(
                                new TestObjectLocator("loc-prompt", LocatorStrategy.CSS, "#btn-prompt", 1, true,
                                                null))));
                repo.put("obj-btn-delayed-alert",
                                new TestObject("obj-btn-delayed-alert", "Delayed Alert Button", List.of(
                                                new TestObjectLocator("loc-delayed-alert", LocatorStrategy.CSS,
                                                                "#btn-delayed-alert", 1, true, null))));
                repo.put("obj-btn-custom-picker",
                                new TestObject("obj-btn-custom-picker", "Custom Picker Button", List.of(
                                                new TestObjectLocator("loc-cpick", LocatorStrategy.CSS,
                                                                "#btn-custom-file-picker", 1, true, null))));
                repo.put("obj-link-popup", new TestObject("obj-link-popup", "Popup Link", List.of(
                                new TestObjectLocator("loc-pop", LocatorStrategy.CSS, "#link-popup", 1, true, null))));
                repo.put("obj-link-download", new TestObject("obj-link-download", "Download Link", List.of(
                                new TestObjectLocator("loc-dl", LocatorStrategy.CSS, "#link-download", 1, true,
                                                null))));
                repo.put("obj-link-download-empty",
                                new TestObject("obj-link-download-empty", "Empty Download Link", List.of(
                                                new TestObjectLocator("loc-dle", LocatorStrategy.CSS,
                                                                "#link-download-empty", 1, true, null))));

                return repo;
        }

        @Test
        void testTextInputsAppendAndTypingDelayAndSensitiveMasking() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        // 1. Navigate
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 2. SET_TEXT append=false (replace)
                        TestStep set1 = new TestStep("s2", "Set initial text", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", "Hello"));
                        StepExecutionResult r1 = executeStep(page, "p1", set1, 2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo("Hello");

                        // 3. SET_TEXT append=true (append)
                        TestStep set2 = new TestStep("s3", "Append text", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", " World", "append", true));
                        StepExecutionResult r2 = executeStep(page, "p1", set2, 3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo("Hello World");

                        // 4. SET_TEXT with typingDelayMs > 0
                        TestStep set3 = new TestStep("s4", "Type with delay", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", "!", "append", true, "typingDelayMs", 20));
                        StepExecutionResult r3 = executeStep(page, "p1", set3, 4, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo("Hello World!");

                        // 5. Negative typingDelayMs should fail with IllegalArgumentException
                        TestStep setInvalid = new TestStep("s5", "Negative delay", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", "x", "typingDelayMs", -50));
                        StepExecutionResult rInvalid = executeStep(page, "p1", setInvalid, 5, 5000, resolver);
                        assertThat(rInvalid.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rInvalid.getErrorMessage()).contains("typingDelayMs");

                        // 6. Sensitive value masking: SET_TEXT on password field
                        TestStep setPass = new TestStep("s6", "Enter Password", ActionType.SET_TEXT, "obj-password",
                                        Map.of("text", "SuperSecretPassword123!"));
                        StepExecutionResult rPass = executeStep(page, "p1", setPass, 6, 5000, resolver);
                        assertThat(rPass.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#password").inputValue()).isEqualTo("SuperSecretPassword123!");

                        // 7. Sensitive value masking on failure: if step targeting password field
                        // fails, password must be masked
                        TestStep setPassFail = new TestStep("s7", "Enter Password Invalid", ActionType.SET_TEXT,
                                        "obj-password",
                                        Map.of("text", "SuperSecretPassword123!", "typingDelayMs", -10));
                        StepExecutionResult rPassFail = executeStep(page, "p1", setPassFail, 7, 5000, resolver);
                        assertThat(rPassFail.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rPassFail.getErrorMessage()).doesNotContain("SuperSecretPassword123!");
                        if (rPassFail.getDiagnostic() != null) {
                                assertThat(rPassFail.getDiagnostic()).doesNotContain("SuperSecretPassword123!");
                        }
                        if (rPassFail.getFailureDetails() != null
                                        && rPassFail.getFailureDetails().getTechnicalDetails() != null) {
                                assertThat(rPassFail.getFailureDetails().getTechnicalDetails())
                                                .doesNotContain("SuperSecretPassword123!");
                        }

                } finally {
                        page.close();
                }
        }

        /**
         * Corrective Task D: Comprehensive SET_TEXT replace/append & typingDelayMs
         * matrix
         * on inputs and textareas with non-empty initial values, sensitive masking, and
         * empty strings.
         * Note: Contenteditable elements are explicitly documented as outside the scope
         * of Phase 1
         * form controls and are not evaluated here.
         */
        @Test
        void testSetTextFourWayMatrixAndEmptyStringHandling() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // A. INPUT WITH NON-EMPTY INITIAL VALUE ("Original Value")
                        // 1. append=false, typingDelayMs=0 -> replaces original value immediately
                        TestStep in1 = new TestStep("in1", "Replace instant", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", "Replaced Value", "append", false, "typingDelayMs", 0));
                        StepExecutionResult resIn1 = executeStep(page, "p1", in1, 2, 5000, resolver);
                        assertThat(resIn1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue()).isEqualTo("Replaced Value");

                        // Reset back to Original Value
                        page.locator("#prefilled-input").fill("Original Value");

                        // 2. append=false, typingDelayMs>0 -> clears original value first, types
                        // sequentially (does NOT append!)
                        TestStep in2 = new TestStep("in2", "Replace sequential", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", "Typed Replacement", "append", false, "typingDelayMs", 20));
                        StepExecutionResult resIn2 = executeStep(page, "p1", in2, 3, 5000, resolver);
                        assertThat(resIn2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue()).isEqualTo("Typed Replacement");
                        assertThat(page.locator("#prefilled-input").inputValue()).doesNotContain("Original Value");

                        // 3. append=true, typingDelayMs=0 -> appends instantly to existing content
                        TestStep in3 = new TestStep("in3", "Append instant", ActionType.SET_TEXT, "obj-prefilled-input",
                                        Map.of("text", " - Appended Instant", "append", true, "typingDelayMs", 0));
                        StepExecutionResult resIn3 = executeStep(page, "p1", in3, 4, 5000, resolver);
                        assertThat(resIn3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue())
                                        .isEqualTo("Typed Replacement - Appended Instant");

                        // 4. append=true, typingDelayMs>0 -> appends sequentially with delay
                        TestStep in4 = new TestStep("in4", "Append sequential", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", " - Appended Delayed", "append", true, "typingDelayMs", 20));
                        StepExecutionResult resIn4 = executeStep(page, "p1", in4, 5, 5000, resolver);
                        assertThat(resIn4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue())
                                        .isEqualTo("Typed Replacement - Appended Instant - Appended Delayed");

                        // B. TEXTAREA WITH NON-EMPTY INITIAL VALUE ("Original Textarea Content")
                        // 1. append=false, typingDelayMs=0 -> replaces original value immediately
                        TestStep ta1 = new TestStep("ta1", "Replace textarea instant", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", "Replaced Textarea", "append", false, "typingDelayMs", 0));
                        StepExecutionResult resTa1 = executeStep(page, "p1", ta1, 6, 5000, resolver);
                        assertThat(resTa1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue()).isEqualTo("Replaced Textarea");

                        // Reset back to Original Textarea Content
                        page.locator("#prefilled-textarea").fill("Original Textarea Content");

                        // 2. append=false, typingDelayMs>0 -> clears original value first, types
                        // sequentially (does NOT append!)
                        TestStep ta2 = new TestStep("ta2", "Replace textarea sequential", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", "Typed Textarea", "append", false, "typingDelayMs", 20));
                        StepExecutionResult resTa2 = executeStep(page, "p1", ta2, 7, 5000, resolver);
                        assertThat(resTa2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue()).isEqualTo("Typed Textarea");
                        assertThat(page.locator("#prefilled-textarea").inputValue())
                                        .doesNotContain("Original Textarea Content");

                        // 3. append=true, typingDelayMs=0 -> appends instantly to existing content
                        TestStep ta3 = new TestStep("ta3", "Append textarea instant", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", " Appended", "append", true, "typingDelayMs", 0));
                        StepExecutionResult resTa3 = executeStep(page, "p1", ta3, 8, 5000, resolver);
                        assertThat(resTa3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue())
                                        .isEqualTo("Typed Textarea Appended");

                        // 4. append=true, typingDelayMs>0 -> appends sequentially with delay
                        TestStep ta4 = new TestStep("ta4", "Append textarea sequential", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", " Delayed", "append", true, "typingDelayMs", 20));
                        StepExecutionResult resTa4 = executeStep(page, "p1", ta4, 9, 5000, resolver);
                        assertThat(resTa4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue())
                                        .isEqualTo("Typed Textarea Appended Delayed");

                        // C. EMPTY STRING HANDLING
                        // 1. append=false, text="" -> clears input value
                        TestStep emptyReplace = new TestStep("empty1", "Empty string replace", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", "", "append", false));
                        StepExecutionResult resEmptyReplace = executeStep(page, "p1", emptyReplace, 10, 5000, resolver);
                        assertThat(resEmptyReplace.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue()).isEqualTo("");

                        // 2. append=true, text="" -> leaves existing text unchanged
                        page.locator("#prefilled-input").fill("Preserved Content");
                        TestStep emptyAppend = new TestStep("empty2", "Empty string append", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", "", "append", true));
                        StepExecutionResult resEmptyAppend = executeStep(page, "p1", emptyAppend, 11, 5000, resolver);
                        assertThat(resEmptyAppend.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue()).isEqualTo("Preserved Content");

                } finally {
                        page.close();
                }
        }

        @Test
        void testNativeSelectAndVerificationMatrix() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 1. SELECT_OPTION by value
                        TestStep selVal = new TestStep("s2", "Select IN by value", ActionType.SELECT_OPTION,
                                        "obj-country", Map.of("optionValue", "IN"));
                        StepExecutionResult r1 = executeStep(page, "p1", selVal, 2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("IN");

                        // 2. VERIFY_SELECTED_OPTION by value (PASSED)
                        TestStep verVal = new TestStep("s3", "Verify IN selected", ActionType.VERIFY_SELECTED_OPTION,
                                        "obj-country", Map.of("expectedValue", "IN"));
                        StepExecutionResult r2 = executeStep(page, "p1", verVal, 3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 3. VERIFY_SELECTED_OPTION by value mismatch (FAILED)
                        TestStep verValMismatch = new TestStep("s4", "Verify US selected when IN is",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-country",
                                        Map.of("expectedValue", "US"));
                        StepExecutionResult rMismatch = executeStep(page, "p1", verValMismatch, 4, 5000, resolver);
                        assertThat(rMismatch.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rMismatch.getFailureDetails().getErrorCategory()).isEqualTo("ASSERTION_FAILED");
                        assertThat(rMismatch.getFailureDetails().getExpectedValue()).isEqualTo("\"US\"");
                        assertThat(rMismatch.getFailureDetails().getActualValue()).isEqualTo("\"IN\"");

                        // 4. SELECT_OPTION by visible label
                        TestStep selLbl = new TestStep("s5", "Select Canada by label", ActionType.SELECT_OPTION,
                                        "obj-country", Map.of("optionLabel", "Canada"));
                        StepExecutionResult r3 = executeStep(page, "p1", selLbl, 5, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("CA");

                        // 5. VERIFY_SELECTED_OPTION by label (PASSED)
                        TestStep verLbl = new TestStep("s6", "Verify Canada label selected",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-country",
                                        Map.of("expectedLabel", "Canada"));
                        StepExecutionResult r4 = executeStep(page, "p1", verLbl, 6, 5000, resolver);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 6. SELECT_OPTION by index (0-based)
                        TestStep selIdx = new TestStep("s7", "Select index 1 (US)", ActionType.SELECT_OPTION,
                                        "obj-country", Map.of("optionIndex", 1));
                        StepExecutionResult r5 = executeStep(page, "p1", selIdx, 7, 5000, resolver);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("US");

                        // 7. Multi-select <select multiple> with optionValues
                        TestStep selMulti = new TestStep("s8", "Select Java and TypeScript", ActionType.SELECT_OPTION,
                                        "obj-skills", Map.of("optionValues", List.of("java", "ts")));
                        StepExecutionResult r6 = executeStep(page, "p1", selMulti, 8, 5000, resolver);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 8. Single-select assertion on multi-select element fails with
                        // multiple-selected error
                        TestStep verSingleOnMulti = new TestStep("s9", "Verify single on multi",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValue", "java"));
                        StepExecutionResult rSingleOnMulti = executeStep(page, "p1", verSingleOnMulti, 9, 5000,
                                        resolver);
                        assertThat(rSingleOnMulti.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rSingleOnMulti.getErrorMessage()).contains("multiple options were selected");

                        // 9. VERIFY_SELECTED_OPTION multi-select exact set equality (order-independent)
                        TestStep verMultiSet = new TestStep("s10", "Verify multi-select set",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("ts", "java"), "matchExactOrder", false));
                        StepExecutionResult r7 = executeStep(page, "p1", verMultiSet, 10, 5000, resolver);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 10. VERIFY_SELECTED_OPTION multi-select exact sequence equality (order
                        // mismatch fails)
                        TestStep verMultiOrderFail = new TestStep("s11", "Verify multi-select order fail",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("ts", "java"), "matchExactOrder", true));
                        StepExecutionResult r8 = executeStep(page, "p1", verMultiOrderFail, 11, 5000, resolver);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r8.getFailureDetails().getErrorCategory()).isEqualTo("ASSERTION_FAILED");

                        // 11. VERIFY_SELECTED_OPTION multi-select exact sequence equality (order
                        // matches passes)
                        TestStep verMultiOrderPass = new TestStep("s12", "Verify multi-select order pass",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("java", "ts"), "matchExactOrder", true));
                        StepExecutionResult rOrderPass = executeStep(page, "p1", verMultiOrderPass, 12, 5000, resolver);
                        assertThat(rOrderPass.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 12. Multi-select missing expected option diagnostic
                        TestStep verMissing = new TestStep("s13", "Verify missing expected",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("java", "go")));
                        StepExecutionResult rMissing = executeStep(page, "p1", verMissing, 13, 5000, resolver);
                        assertThat(rMissing.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rMissing.getErrorMessage()).contains("missing: [go]");

                        // 13. Multi-select unexpected option diagnostic
                        TestStep verUnexpected = new TestStep("s14", "Verify unexpected option",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("java")));
                        StepExecutionResult rUnexpected = executeStep(page, "p1", verUnexpected, 14, 5000, resolver);
                        assertThat(rUnexpected.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rUnexpected.getErrorMessage()).contains("unexpected: [ts]");

                        // 14. Empty collection [] asserting zero selections
                        TestStep verEmptyOnPopulated = new TestStep("s15", "Empty on populated fails",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", Collections.emptyList()));
                        StepExecutionResult rEmptyPop = executeStep(page, "p1", verEmptyOnPopulated, 15, 5000,
                                        resolver);
                        assertThat(rEmptyPop.getStatus()).isEqualTo(StepExecutionStatus.FAILED);

                        TestStep verEmptyOnEmpty = new TestStep("s16", "Empty on empty passes",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-empty-select",
                                        Map.of("expectedValues", Collections.emptyList()));
                        StepExecutionResult rEmptyPass = executeStep(page, "p1", verEmptyOnEmpty, 16, 5000, resolver);
                        assertThat(rEmptyPass.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 15. Zero options selected failure when expecting an option
                        TestStep verZeroFail = new TestStep("s17", "Zero options failure",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-empty-select",
                                        Map.of("expectedValue", "US"));
                        StepExecutionResult rZeroFail = executeStep(page, "p1", verZeroFail, 17, 5000, resolver);
                        assertThat(rZeroFail.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rZeroFail.getErrorMessage()).contains("no option was selected");

                        // 16. Duplicate expected values rejection
                        TestStep verDup = new TestStep("s18", "Duplicate expected", ActionType.VERIFY_SELECTED_OPTION,
                                        "obj-skills", Map.of("expectedValues", List.of("java", "java")));
                        StepExecutionResult rDup = executeStep(page, "p1", verDup, 18, 5000, resolver);
                        assertThat(rDup.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rDup.getErrorMessage().toLowerCase()).contains("duplicate");

                        // 17. Ambiguous mode rejection
                        TestStep verAmbiguous = new TestStep("s19", "Ambiguous modes",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-country",
                                        Map.of("expectedValue", "US", "expectedLabel", "United States"));
                        StepExecutionResult rAmbiguous = executeStep(page, "p1", verAmbiguous, 19, 5000, resolver);
                        assertThat(rAmbiguous.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rAmbiguous.getErrorMessage())
                                        .contains("requires exactly one assertion target parameter");

                } finally {
                        page.close();
                }
        }

        @Test
        void testCheckboxAndAriaToggleIdempotencyMatrix() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // ==================== 1. Native Checkbox ====================
                        // Initial: chk-newsletter is unchecked, chk-terms is checked
                        executeStep(page, "p1", new TestStep("s2", "Verify unchecked", ActionType.VERIFY_NOT_CHECKED,
                                        "obj-newsletter", Collections.emptyMap()), 2, 5000, resolver);
                        executeStep(page, "p1", new TestStep("s3", "Verify checked", ActionType.VERIFY_CHECKED,
                                        "obj-terms", Collections.emptyMap()), 3, 5000, resolver);

                        // unchecked + CHECK -> checked
                        StepExecutionResult r1 = executeStep(page, "p1", new TestStep("s4", "Check newsletter",
                                        ActionType.CHECK, "obj-newsletter", Collections.emptyMap()), 4, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-newsletter").isChecked()).isTrue();

                        // checked + CHECK -> checked (idempotent no-op)
                        StepExecutionResult r2 = executeStep(page, "p1", new TestStep("s5", "Check newsletter again",
                                        ActionType.CHECK, "obj-newsletter", Collections.emptyMap()), 5, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-newsletter").isChecked()).isTrue();

                        // checked + UNCHECK -> unchecked
                        StepExecutionResult r3 = executeStep(page, "p1", new TestStep("s6", "Uncheck terms",
                                        ActionType.UNCHECK, "obj-terms", Collections.emptyMap()), 6, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        // unchecked + UNCHECK -> unchecked (idempotent no-op)
                        StepExecutionResult r4 = executeStep(page, "p1", new TestStep("s7", "Uncheck terms again",
                                        ActionType.UNCHECK, "obj-terms", Collections.emptyMap()), 7, 5000, resolver);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        // unchecked + SET_CHECKED(true) -> checked
                        StepExecutionResult r5 = executeStep(page, "p1", new TestStep("s8", "SetChecked true terms",
                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", true)), 8, 5000,
                                        resolver);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isTrue();

                        // checked + SET_CHECKED(true) -> checked (idempotent no-op)
                        StepExecutionResult r6 = executeStep(
                                        page, "p1", new TestStep("s9", "SetChecked true terms again",
                                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", true)),
                                        9, 5000, resolver);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isTrue();

                        // checked + SET_CHECKED(false) -> unchecked
                        StepExecutionResult r7 = executeStep(
                                        page, "p1", new TestStep("s10", "SetChecked false terms",
                                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", false)),
                                        10, 5000, resolver);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        // unchecked + SET_CHECKED(false) -> unchecked (idempotent no-op)
                        StepExecutionResult r8 = executeStep(
                                        page, "p1", new TestStep("s11", "SetChecked false terms again",
                                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", false)),
                                        11, 5000, resolver);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        // ==================== 2. ARIA Switch (role="switch") ====================
                        // Initial: toggle-dark is aria-checked="false"
                        executeStep(page, "p1", new TestStep("s12", "Verify switch unchecked",
                                        ActionType.VERIFY_NOT_CHECKED, "obj-toggle-dark", Collections.emptyMap()), 12,
                                        5000, resolver);

                        // unchecked + CHECK -> checked
                        executeStep(page, "p1", new TestStep("s13", "Check switch", ActionType.CHECK, "obj-toggle-dark",
                                        Collections.emptyMap()), 13, 5000, resolver);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("true");
                        executeStep(page, "p1", new TestStep("s14", "Verify switch checked", ActionType.VERIFY_CHECKED,
                                        "obj-toggle-dark", Collections.emptyMap()), 14, 5000, resolver);

                        // checked + CHECK -> checked (idempotent no-op, must NOT toggle back to false)
                        executeStep(page, "p1", new TestStep("s15", "Check switch again", ActionType.CHECK,
                                        "obj-toggle-dark", Collections.emptyMap()), 15, 5000, resolver);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("true");

                        // checked + UNCHECK -> unchecked
                        executeStep(page, "p1", new TestStep("s16", "Uncheck switch", ActionType.UNCHECK,
                                        "obj-toggle-dark", Collections.emptyMap()), 16, 5000, resolver);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("false");
                        executeStep(page, "p1", new TestStep("s17", "Verify switch unchecked",
                                        ActionType.VERIFY_NOT_CHECKED, "obj-toggle-dark", Collections.emptyMap()), 17,
                                        5000, resolver);

                        // unchecked + UNCHECK -> unchecked (idempotent no-op, must NOT toggle to true)
                        executeStep(page, "p1", new TestStep("s18", "Uncheck switch again", ActionType.UNCHECK,
                                        "obj-toggle-dark", Collections.emptyMap()), 18, 5000, resolver);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("false");

                        // unchecked + SET_CHECKED(true) -> checked
                        executeStep(page, "p1",
                                        new TestStep("s19", "SetChecked true switch", ActionType.SET_CHECKED,
                                                        "obj-toggle-dark", Map.of("checked", true)),
                                        19, 5000, resolver);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("true");

                        // ==================== 3. ARIA Checkbox (role="checkbox") ====================
                        // Initial: aria-checkbox is aria-checked="false"
                        executeStep(page, "p1",
                                        new TestStep("s20", "Verify aria-chk unchecked", ActionType.VERIFY_NOT_CHECKED,
                                                        "obj-aria-checkbox", Collections.emptyMap()),
                                        20, 5000, resolver);

                        // unchecked + CHECK -> checked
                        executeStep(page, "p1", new TestStep("s21", "Check aria-chk", ActionType.CHECK,
                                        "obj-aria-checkbox", Collections.emptyMap()), 21, 5000, resolver);
                        assertThat(page.locator("#aria-checkbox").getAttribute("aria-checked")).isEqualTo("true");

                        // checked + CHECK -> checked (idempotent no-op)
                        executeStep(page, "p1",
                                        new TestStep("s22", "Check aria-chk again", ActionType.CHECK,
                                                        "obj-aria-checkbox", Collections.emptyMap()),
                                        22, 5000, resolver);
                        assertThat(page.locator("#aria-checkbox").getAttribute("aria-checked")).isEqualTo("true");

                        // checked + UNCHECK -> unchecked
                        executeStep(page, "p1", new TestStep("s23", "Uncheck aria-chk", ActionType.UNCHECK,
                                        "obj-aria-checkbox", Collections.emptyMap()), 23, 5000, resolver);
                        assertThat(page.locator("#aria-checkbox").getAttribute("aria-checked")).isEqualTo("false");

                } finally {
                        page.close();
                }
        }

        @Test
        void testRadioButtons() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 1. Initial state
                        executeStep(page, "p1", new TestStep("s2", "Verify card selected",
                                        ActionType.VERIFY_RADIO_SELECTED, "obj-radio-card", Collections.emptyMap()), 2,
                                        5000, resolver);
                        executeStep(page, "p1", new TestStep("s3", "Verify UPI not selected",
                                        ActionType.VERIFY_RADIO_NOT_SELECTED, "obj-radio-upi", Collections.emptyMap()),
                                        3, 5000, resolver);

                        // 2. Select UPI radio
                        TestStep selUpi = new TestStep("s4", "Select UPI", ActionType.SELECT_RADIO, "obj-radio-upi",
                                        Collections.emptyMap());
                        StepExecutionResult r1 = executeStep(page, "p1", selUpi, 4, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 3. Verify state flipped
                        executeStep(page, "p1", new TestStep("s5", "Verify UPI now selected",
                                        ActionType.VERIFY_RADIO_SELECTED, "obj-radio-upi", Collections.emptyMap()), 5,
                                        5000, resolver);
                        executeStep(page, "p1", new TestStep("s6", "Verify Card now unselected",
                                        ActionType.VERIFY_RADIO_NOT_SELECTED, "obj-radio-card", Collections.emptyMap()),
                                        6, 5000, resolver);

                } finally {
                        page.close();
                }
        }

        @Test
        void testExtendedHtml5Controls() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 1. Range Slider with step constraint validation
                        TestStep setVol = new TestStep("s2", "Set Volume to 75", ActionType.SET_RANGE_VALUE,
                                        "obj-volume", Map.of("value", 75));
                        StepExecutionResult r1 = executeStep(page, "p1", setVol, 2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#rng-volume").inputValue()).isEqualTo("75");

                        // Out-of-bounds range slider fails
                        TestStep setVolInvalid = new TestStep("s3", "Set Volume out of bounds",
                                        ActionType.SET_RANGE_VALUE, "obj-volume", Map.of("value", 150));
                        StepExecutionResult rInvalid = executeStep(page, "p1", setVolInvalid, 3, 5000, resolver);
                        assertThat(rInvalid.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rInvalid.getErrorMessage()).contains("out of range");

                        // Step constraint violation fails (rng-volume has step=5, min=0, so 23 violates
                        // step constraint)
                        TestStep setVolStepViolate = new TestStep("s3b", "Set Volume step violation",
                                        ActionType.SET_RANGE_VALUE, "obj-volume", Map.of("value", 23));
                        StepExecutionResult rStepViolate = executeStep(page, "p1", setVolStepViolate, 3, 5000,
                                        resolver);
                        assertThat(rStepViolate.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rStepViolate.getErrorMessage()).contains("step constraint");

                        // 2. Color Input with normalization and read-back
                        TestStep setColor = new TestStep("s4", "Set Color", ActionType.SET_COLOR, "obj-color",
                                        Map.of("value", "#3b82f6"));
                        StepExecutionResult r2 = executeStep(page, "p1", setColor, 4, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#clr-theme").inputValue()).isEqualTo("#3b82f6");

                        // Uppercase hex normalizes to lowercase
                        TestStep setColorUpper = new TestStep("s4b", "Set Color Uppercase", ActionType.SET_COLOR,
                                        "obj-color", Map.of("value", "#FFAA00"));
                        StepExecutionResult rUpper = executeStep(page, "p1", setColorUpper, 4, 5000, resolver);
                        assertThat(rUpper.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#clr-theme").inputValue()).isEqualTo("#ffaa00");

                        // Invalid color format fails
                        TestStep setColorInvalid = new TestStep("s5", "Set Invalid Color", ActionType.SET_COLOR,
                                        "obj-color", Map.of("value", "blue"));
                        StepExecutionResult rColorInvalid = executeStep(page, "p1", setColorInvalid, 5, 5000, resolver);
                        assertThat(rColorInvalid.getStatus()).isEqualTo(StepExecutionStatus.ERROR);

                        // 3. Date / Time Inputs with read-back verification
                        TestStep setDate = new TestStep("s6", "Set Date", ActionType.SET_DATE_TIME, "obj-birth",
                                        Map.of("value", "2026-11-18"));
                        StepExecutionResult r3 = executeStep(page, "p1", setDate, 6, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-birth").inputValue()).isEqualTo("2026-11-18");

                        TestStep setTime = new TestStep("s7", "Set Time", ActionType.SET_DATE_TIME, "obj-alarm",
                                        Map.of("value", "14:30"));
                        StepExecutionResult r4 = executeStep(page, "p1", setTime, 7, 5000, resolver);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#tm-alarm").inputValue()).isEqualTo("14:30");

                        TestStep setDateTime = new TestStep("s8", "Set DateTime", ActionType.SET_DATE_TIME,
                                        "obj-appointment", Map.of("value", "2026-11-18T14:30"));
                        StepExecutionResult r5 = executeStep(page, "p1", setDateTime, 8, 5000, resolver);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-appointment").inputValue()).isEqualTo("2026-11-18T14:30");

                        // Invalid date format fails
                        TestStep setDateInvalid = new TestStep("s9", "Set Invalid Date", ActionType.SET_DATE_TIME,
                                        "obj-birth", Map.of("value", "not-a-date"));
                        StepExecutionResult rDateInvalid = executeStep(page, "p1", setDateInvalid, 9, 5000, resolver);
                        assertThat(rDateInvalid.getStatus()).isEqualTo(StepExecutionStatus.ERROR);

                } finally {
                        page.close();
                }
        }

        @Test
        void testCustomDropdownSelection() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 1. SELECT_CUSTOM_OPTION by optionObjectId
                        TestStep selCustomObj = new TestStep("s2", "Select India via optionObjectId",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionObjectId",
                                                        "obj-cust-opt-india"));
                        StepExecutionResult r1 = executeStep(page, "p1", selCustomObj, 2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-dropdown-trigger").innerText()).isEqualTo("India");

                        // 2. SELECT_CUSTOM_OPTION by optionText with search query
                        TestStep selCustomText = new TestStep("s3", "Select United States via optionText",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionText", "United States",
                                                        "searchQuery", "Uni"));
                        StepExecutionResult r2 = executeStep(page, "p1", selCustomText, 3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-dropdown-trigger").innerText()).isEqualTo("United States");

                        // 3. Portal-rendered dropdown selection
                        TestStep selPortal = new TestStep("s4", "Select Portal Option", ActionType.SELECT_CUSTOM_OPTION,
                                        null,
                                        Map.of("triggerObjectId", "obj-portal-trigger", "optionObjectId",
                                                        "obj-portal-opt-x"));
                        StepExecutionResult rPortal = executeStep(page, "p1", selPortal, 4, 5000, resolver);
                        assertThat(rPortal.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#portal-trigger").innerText()).isEqualTo("Option X");

                        // 4. Multi-select custom dropdown staying open (isMultiSelect: true)
                        TestStep selMulti1 = new TestStep("s5", "Select Apple multi", ActionType.SELECT_CUSTOM_OPTION,
                                        null,
                                        Map.of("triggerObjectId", "obj-multi-trigger", "optionObjectId",
                                                        "obj-multi-opt-apple", "isMultiSelect", true));
                        StepExecutionResult rMulti1 = executeStep(page, "p1", selMulti1, 5, 5000, resolver);
                        assertThat(rMulti1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#multi-opt-apple").getAttribute("class")).contains("selected");
                        assertThat(page.locator("#custom-multi-menu").isVisible()).isTrue();

                        TestStep selMulti2 = new TestStep("s6", "Select Banana multi without closing",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-multi-trigger", "optionObjectId",
                                                        "obj-multi-opt-banana", "isMultiSelect", true));
                        StepExecutionResult rMulti2 = executeStep(page, "p1", selMulti2, 6, 5000, resolver);
                        assertThat(rMulti2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#multi-opt-banana").getAttribute("class")).contains("selected");
                        assertThat(page.locator("#custom-multi-menu").isVisible()).isTrue();

                        // 5. Specifying both optionObjectId and optionText fails validation
                        TestStep selBoth = new TestStep("s7", "Select with ambiguous targets",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionObjectId",
                                                        "obj-cust-opt-india", "optionText", "India"));
                        StepExecutionResult rBoth = executeStep(page, "p1", selBoth, 7, 5000, resolver);
                        assertThat(rBoth.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rBoth.getErrorMessage()).contains("cannot specify both");

                        // 6. Actionable failure message when option not found listing available options
                        TestStep selMissing = new TestStep("s8", "Select missing option",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionText",
                                                        "NonExistentCountry", "timeoutMs", 1000));
                        StepExecutionResult rMissing = executeStep(page, "p1", selMissing, 8, 1000, resolver);
                        assertThat(rMissing.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rMissing.getDiagnostic()).contains("Available options were:");

                } finally {
                        page.close();
                }
        }

        /**
         * Corrective Task E: Strict Date and Time Validation using java.time parsing
         * (ResolverStyle.STRICT).
         * Validates leap years, impossible days, invalid months/hours/minutes.
         */
        @Test
        void testSetDateTimeStrictCalendarValidation() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1",
                                        new TestStep("s1", "Nav", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1,
                                        5000, resolver);

                        // 1. Valid leap year date (2024-02-29) succeeds
                        TestStep leapValid = new TestStep("s2", "Valid Leap Date", ActionType.SET_DATE_TIME,
                                        "obj-birth", Map.of("value", "2024-02-29"));
                        StepExecutionResult rLeap = executeStep(page, "p1", leapValid, 2, 5000, resolver);
                        assertThat(rLeap.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-birth").inputValue()).isEqualTo("2024-02-29");

                        // 2. Non-leap year date (2023-02-29) fails with strict validation
                        TestStep nonLeapFail = new TestStep("s3", "Non Leap Feb 29", ActionType.SET_DATE_TIME,
                                        "obj-birth", Map.of("value", "2023-02-29"));
                        StepExecutionResult rNonLeap = executeStep(page, "p1", nonLeapFail, 3, 5000, resolver);
                        assertThat(rNonLeap.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rNonLeap.getErrorMessage()).contains("Invalid date format for <input type='date'>");

                        // 3. Impossible calendar day (2026-04-31) fails
                        TestStep april31 = new TestStep("s4", "April 31", ActionType.SET_DATE_TIME, "obj-birth",
                                        Map.of("value", "2026-04-31"));
                        StepExecutionResult rApr31 = executeStep(page, "p1", april31, 4, 5000, resolver);
                        assertThat(rApr31.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rApr31.getErrorMessage()).contains("Invalid date format for <input type='date'>");

                        // 4. Invalid month (2026-13-01) fails
                        TestStep month13 = new TestStep("s5", "Month 13", ActionType.SET_DATE_TIME, "obj-birth",
                                        Map.of("value", "2026-13-01"));
                        StepExecutionResult rM13 = executeStep(page, "p1", month13, 5, 5000, resolver);
                        assertThat(rM13.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rM13.getErrorMessage()).contains("Invalid date format for <input type='date'>");

                        // 5. Valid boundary times (00:00, 23:59, 23:59:59) succeed
                        TestStep midnight = new TestStep("s6", "Midnight", ActionType.SET_DATE_TIME, "obj-alarm",
                                        Map.of("value", "00:00"));
                        StepExecutionResult rMid = executeStep(page, "p1", midnight, 6, 5000, resolver);
                        assertThat(rMid.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#tm-alarm").inputValue()).isEqualTo("00:00");

                        TestStep endOfDay = new TestStep("s7", "End of day", ActionType.SET_DATE_TIME, "obj-alarm",
                                        Map.of("value", "23:59"));
                        StepExecutionResult rEnd = executeStep(page, "p1", endOfDay, 7, 5000, resolver);
                        assertThat(rEnd.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#tm-alarm").inputValue()).isEqualTo("23:59");

                        // 6. Invalid hour (25:00) fails
                        TestStep hour25 = new TestStep("s8", "Hour 25", ActionType.SET_DATE_TIME, "obj-alarm",
                                        Map.of("value", "25:00"));
                        StepExecutionResult rH25 = executeStep(page, "p1", hour25, 8, 5000, resolver);
                        assertThat(rH25.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rH25.getErrorMessage()).contains("Invalid time format for <input type='time'>");

                        // 7. Invalid minute (12:65) fails
                        TestStep min65 = new TestStep("s9", "Minute 65", ActionType.SET_DATE_TIME, "obj-alarm",
                                        Map.of("value", "12:65"));
                        StepExecutionResult rM65 = executeStep(page, "p1", min65, 9, 5000, resolver);
                        assertThat(rM65.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rM65.getErrorMessage()).contains("Invalid time format for <input type='time'>");

                        // 8. Valid leap datetime (2024-02-29T23:59) succeeds
                        TestStep dtLeap = new TestStep("s10", "Leap datetime", ActionType.SET_DATE_TIME,
                                        "obj-appointment", Map.of("value", "2024-02-29T23:59"));
                        StepExecutionResult rDtLeap = executeStep(page, "p1", dtLeap, 10, 5000, resolver);
                        assertThat(rDtLeap.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-appointment").inputValue()).isEqualTo("2024-02-29T23:59");

                        // 9. Non-leap datetime (2023-02-29T12:00) fails
                        TestStep dtNonLeap = new TestStep("s11", "Non leap datetime", ActionType.SET_DATE_TIME,
                                        "obj-appointment", Map.of("value", "2023-02-29T12:00"));
                        StepExecutionResult rDtNonLeap = executeStep(page, "p1", dtNonLeap, 11, 5000, resolver);
                        assertThat(rDtNonLeap.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(rDtNonLeap.getErrorMessage())
                                        .contains("Invalid datetime-local format for <input type='datetime-local'>");

                } finally {
                        page.close();
                }
        }

        /**
         * Corrective Task A: Complete Cross-Browser Verification covering all 15 Phase
         * 1 actions.
         */
        private void runFullPhase1ActionMatrix(Browser browser, String browserName) {
                if (browser == null) {
                        System.out.println(
                                        "Skipping " + browserName + " - browser binary not available in environment.");
                        return;
                }
                Page page = browser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1", new TestStep("nav", "Open Test Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver);

                        // ==================== 1. TEXT PARAMETER VARIANTS ====================
                        // (a) Replace with zero typing delay
                        TestStep st1 = new TestStep("st1", "Replace zero delay", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", browserName + "_User", "append", false, "typingDelayMs", 0));
                        StepExecutionResult r1 = executeStep(page, "p1", st1, 2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo(browserName + "_User");

                        // (b) Replace with positive typing delay
                        TestStep st2 = new TestStep("st2", "Replace positive delay", ActionType.SET_TEXT,
                                        "obj-prefilled-input",
                                        Map.of("text", browserName + "_DelayReplace", "append", false, "typingDelayMs",
                                                        15));
                        StepExecutionResult r2 = executeStep(page, "p1", st2, 3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-input").inputValue())
                                        .isEqualTo(browserName + "_DelayReplace");

                        // (c) Append with zero typing delay
                        TestStep st3 = new TestStep("st3", "Append zero delay", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", "_App0", "append", true, "typingDelayMs", 0));
                        StepExecutionResult r3 = executeStep(page, "p1", st3, 4, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo(browserName + "_User_App0");

                        // (d) Append with positive typing delay
                        TestStep st4 = new TestStep("st4", "Append positive delay", ActionType.SET_TEXT, "obj-username",
                                        Map.of("text", "_App15", "append", true, "typingDelayMs", 15));
                        StepExecutionResult r4 = executeStep(page, "p1", st4, 5, 5000, resolver);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#username").inputValue()).isEqualTo(browserName + "_User_App0_App15");

                        // (e) Empty replacement
                        TestStep st5 = new TestStep("st5", "Empty replacement", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", "", "append", false));
                        StepExecutionResult r5 = executeStep(page, "p1", st5, 6, 5000, resolver);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue()).isEmpty();

                        // (f) Empty append
                        TestStep st6 = new TestStep("st6", "Empty append", ActionType.SET_TEXT,
                                        "obj-prefilled-textarea",
                                        Map.of("text", "", "append", true));
                        StepExecutionResult r6 = executeStep(page, "p1", st6, 7, 5000, resolver);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prefilled-textarea").inputValue()).isEmpty();

                        // ==================== 2. NATIVE SELECT PARAMETER VARIANTS ====================
                        // (a) Single-select by value
                        TestStep selVal = new TestStep("selVal", "Select IN by value", ActionType.SELECT_OPTION,
                                        "obj-country",
                                        Map.of("optionValue", "IN"));
                        StepExecutionResult r7 = executeStep(page, "p1", selVal, 8, 5000, resolver);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("IN");

                        // (b) Single-select by label
                        TestStep selLbl = new TestStep("selLbl", "Select Canada by label", ActionType.SELECT_OPTION,
                                        "obj-country",
                                        Map.of("optionLabel", "Canada"));
                        StepExecutionResult r8 = executeStep(page, "p1", selLbl, 9, 5000, resolver);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("CA");

                        // (c) Single-select by index
                        TestStep selIdx = new TestStep("selIdx", "Select index 3 (UK)", ActionType.SELECT_OPTION,
                                        "obj-country",
                                        Map.of("optionIndex", 3));
                        StepExecutionResult r9 = executeStep(page, "p1", selIdx, 10, 5000, resolver);
                        assertThat(r9.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#country").inputValue()).isEqualTo("UK");

                        // (d) Multi-select by values
                        TestStep selMultiVal = new TestStep("selMultiVal", "Multi-select by values",
                                        ActionType.SELECT_OPTION, "obj-skills",
                                        Map.of("optionValues", List.of("java", "ts")));
                        StepExecutionResult r10 = executeStep(page, "p1", selMultiVal, 11, 5000, resolver);
                        assertThat(r10.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (e) Multi-select by labels
                        TestStep selMultiLbl = new TestStep("selMultiLbl", "Multi-select by labels",
                                        ActionType.SELECT_OPTION, "obj-skills",
                                        Map.of("optionLabels", List.of("Python", "Go")));
                        StepExecutionResult r11 = executeStep(page, "p1", selMultiLbl, 12, 5000, resolver);
                        assertThat(r11.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (f) Multi-select by indexes
                        TestStep selMultiIdx = new TestStep("selMultiIdx", "Multi-select by indexes",
                                        ActionType.SELECT_OPTION, "obj-skills",
                                        Map.of("optionIndexes", List.of(0, 2))); // Java and TypeScript
                        StepExecutionResult r12 = executeStep(page, "p1", selMultiIdx, 13, 5000, resolver);
                        assertThat(r12.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // ==================== 3. SELECTED-OPTION ASSERTIONS ====================
                        // (a) Single-select assertion by value
                        TestStep verVal = new TestStep("verVal", "Verify UK selected by value",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-country",
                                        Map.of("expectedValue", "UK"));
                        StepExecutionResult r13 = executeStep(page, "p1", verVal, 14, 5000, resolver);
                        assertThat(r13.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (b) Single-select assertion by label
                        TestStep verLbl = new TestStep("verLbl", "Verify UK selected by label",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-country",
                                        Map.of("expectedLabel", "United Kingdom"));
                        StepExecutionResult r14 = executeStep(page, "p1", verLbl, 15, 5000, resolver);
                        assertThat(r14.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (c) Multi-select exact set equality (order-independent)
                        TestStep verSet = new TestStep("verSet", "Verify multi-select set equality",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("ts", "java"), "matchExactOrder", false));
                        StepExecutionResult r15 = executeStep(page, "p1", verSet, 16, 5000, resolver);
                        assertThat(r15.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (d) Multi-select exact ordered equality (order-dependent)
                        TestStep verOrder = new TestStep("verOrder", "Verify multi-select ordered equality",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedLabels", List.of("Java", "TypeScript"), "matchExactOrder",
                                                        true));
                        StepExecutionResult r16 = executeStep(page, "p1", verOrder, 17, 5000, resolver);
                        assertThat(r16.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (e) Missing and unexpected selection failure diagnostics
                        TestStep verMissing = new TestStep("verMissing", "Verify missing diagnostic",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("java", "go")));
                        StepExecutionResult rMissing = executeStep(page, "p1", verMissing, 18, 5000, resolver);
                        assertThat(rMissing.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rMissing.getErrorMessage()).contains("missing: [go]");

                        TestStep verUnexpected = new TestStep("verUnexpected", "Verify unexpected diagnostic",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-skills",
                                        Map.of("expectedValues", List.of("java")));
                        StepExecutionResult rUnexpected = executeStep(page, "p1", verUnexpected, 19, 5000, resolver);
                        assertThat(rUnexpected.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(rUnexpected.getErrorMessage()).contains("unexpected: [ts]");

                        // (f) Empty expected collection on empty select
                        TestStep verEmpty = new TestStep("verEmpty", "Verify empty collection",
                                        ActionType.VERIFY_SELECTED_OPTION, "obj-empty-select",
                                        Map.of("expectedValues", Collections.emptyList()));
                        StepExecutionResult r17 = executeStep(page, "p1", verEmpty, 20, 5000, resolver);
                        assertThat(r17.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // ==================== 4. CUSTOM DROPDOWN VARIANTS ====================
                        // (a) Standard option selection
                        TestStep custStd = new TestStep("custStd", "Select Custom Dropdown India",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionObjectId",
                                                        "obj-cust-opt-india"));
                        StepExecutionResult r18 = executeStep(page, "p1", custStd, 21, 5000, resolver);
                        assertThat(r18.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-dropdown-trigger").innerText()).isEqualTo("India");

                        // (b) Searchable dropdown
                        TestStep custSearch = new TestStep("custSearch", "Select Custom Dropdown USA with search",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionText", "United States",
                                                        "searchQuery", "Uni"));
                        StepExecutionResult r19 = executeStep(page, "p1", custSearch, 22, 5000, resolver);
                        assertThat(r19.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-dropdown-trigger").innerText()).isEqualTo("United States");

                        // (c) Portal-rendered dropdown
                        TestStep custPortal = new TestStep("custPortal", "Select Portal Dropdown Option X",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-portal-trigger", "optionObjectId",
                                                        "obj-portal-opt-x", "portalRoot", "#portal-body-menu"));
                        StepExecutionResult r20 = executeStep(page, "p1", custPortal, 23, 5000, resolver);
                        assertThat(r20.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#portal-trigger").innerText()).isEqualTo("Option X");

                        // (d) Multi-select custom dropdown with menu that remains open
                        TestStep custMulti1 = new TestStep("custMulti1", "Select Apple multi open",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-multi-trigger", "optionObjectId",
                                                        "obj-multi-opt-apple", "isMultiSelect", true));
                        StepExecutionResult r21 = executeStep(page, "p1", custMulti1, 24, 5000, resolver);
                        assertThat(r21.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#multi-opt-apple").getAttribute("class")).contains("selected");
                        assertThat(page.locator("#custom-multi-menu").isVisible()).isTrue();

                        TestStep custMulti2 = new TestStep("custMulti2", "Select Banana multi staying open",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-multi-trigger", "optionObjectId",
                                                        "obj-multi-opt-banana", "isMultiSelect", true));
                        StepExecutionResult r22 = executeStep(page, "p1", custMulti2, 25, 5000, resolver);
                        assertThat(r22.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#multi-opt-banana").getAttribute("class")).contains("selected");

                        // (e) Menu that closes and must reopen
                        TestStep custReopen = new TestStep("custReopen", "Reopen and select India",
                                        ActionType.SELECT_CUSTOM_OPTION, null,
                                        Map.of("triggerObjectId", "obj-cust-trigger", "optionObjectId",
                                                        "obj-cust-opt-india"));
                        StepExecutionResult r23 = executeStep(page, "p1", custReopen, 26, 5000, resolver);
                        assertThat(r23.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-dropdown-trigger").innerText()).isEqualTo("India");

                        // ==================== 5. CHECKBOX AND SWITCHES ====================
                        // (a) Native checkbox: check, uncheck, idempotent SET_CHECKED
                        TestStep chk = new TestStep("chk", "Check Newsletter", ActionType.CHECK, "obj-newsletter",
                                        Collections.emptyMap());
                        StepExecutionResult r24 = executeStep(page, "p1", chk, 27, 5000, resolver);
                        assertThat(r24.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-newsletter").isChecked()).isTrue();

                        TestStep chkIdemp = new TestStep("chkIdemp", "Check Newsletter idempotent", ActionType.CHECK,
                                        "obj-newsletter", Collections.emptyMap());
                        StepExecutionResult r25 = executeStep(page, "p1", chkIdemp, 28, 5000, resolver);
                        assertThat(r25.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-newsletter").isChecked()).isTrue();

                        TestStep unchk = new TestStep("unchk", "Uncheck Terms", ActionType.UNCHECK, "obj-terms",
                                        Collections.emptyMap());
                        StepExecutionResult r26 = executeStep(page, "p1", unchk, 29, 5000, resolver);
                        assertThat(r26.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        TestStep setChkIdempTrue = new TestStep("setChkIdempTrue", "SetChecked true Terms",
                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", true));
                        StepExecutionResult r27 = executeStep(page, "p1", setChkIdempTrue, 30, 5000, resolver);
                        assertThat(r27.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isTrue();

                        TestStep setChkIdempTrue2 = new TestStep("setChkIdempTrue2", "SetChecked true Terms idempotent",
                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", true));
                        StepExecutionResult r28 = executeStep(page, "p1", setChkIdempTrue2, 31, 5000, resolver);
                        assertThat(r28.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isTrue();

                        TestStep setChkIdempFalse = new TestStep("setChkIdempFalse", "SetChecked false Terms",
                                        ActionType.SET_CHECKED, "obj-terms", Map.of("checked", false));
                        StepExecutionResult r29 = executeStep(page, "p1", setChkIdempFalse, 32, 5000, resolver);
                        assertThat(r29.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#chk-terms").isChecked()).isFalse();

                        // (b) ARIA Switch
                        TestStep setSwitchOn = new TestStep("setSwitchOn", "Set Toggle Dark On", ActionType.SET_CHECKED,
                                        "obj-toggle-dark", Map.of("checked", true));
                        StepExecutionResult r30 = executeStep(page, "p1", setSwitchOn, 33, 5000, resolver);
                        assertThat(r30.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#toggle-dark").getAttribute("aria-checked")).isEqualTo("true");

                        // (c) ARIA Checkbox
                        TestStep chkAria = new TestStep("chkAria", "Check ARIA Checkbox", ActionType.CHECK,
                                        "obj-aria-checkbox", Collections.emptyMap());
                        StepExecutionResult r31 = executeStep(page, "p1", chkAria, 34, 5000, resolver);
                        assertThat(r31.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#aria-checkbox").getAttribute("aria-checked")).isEqualTo("true");

                        TestStep unchkAria = new TestStep("unchkAria", "Uncheck ARIA Checkbox", ActionType.UNCHECK,
                                        "obj-aria-checkbox", Collections.emptyMap());
                        StepExecutionResult r32 = executeStep(page, "p1", unchkAria, 35, 5000, resolver);
                        assertThat(r32.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#aria-checkbox").getAttribute("aria-checked")).isEqualTo("false");

                        // (d) Positive & Negative Assertions
                        TestStep verChk = new TestStep("verChk", "Verify Newsletter Checked", ActionType.VERIFY_CHECKED,
                                        "obj-newsletter", Collections.emptyMap());
                        StepExecutionResult r33 = executeStep(page, "p1", verChk, 36, 5000, resolver);
                        assertThat(r33.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        TestStep verNotChk = new TestStep("verNotChk", "Verify Terms Not Checked",
                                        ActionType.VERIFY_NOT_CHECKED, "obj-terms", Collections.emptyMap());
                        StepExecutionResult r34 = executeStep(page, "p1", verNotChk, 37, 5000, resolver);
                        assertThat(r34.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // Failure when asserting VERIFY_CHECKED on unchecked element
                        TestStep verChkFail = new TestStep("verChkFail", "Verify unchecked as checked fails",
                                        ActionType.VERIFY_CHECKED, "obj-terms", Collections.emptyMap());
                        StepExecutionResult rChkFail = executeStep(page, "p1", verChkFail, 38, 5000, resolver);
                        assertThat(rChkFail.getStatus()).isEqualTo(StepExecutionStatus.FAILED);

                        // ==================== 6. RADIO BUTTONS ====================
                        // (a) Selection
                        TestStep selRadio = new TestStep("selRadio", "Select UPI Radio", ActionType.SELECT_RADIO,
                                        "obj-radio-upi", Collections.emptyMap());
                        StepExecutionResult r35 = executeStep(page, "p1", selRadio, 39, 5000, resolver);
                        assertThat(r35.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (b) Selected assertion
                        TestStep verRadioSel = new TestStep("verRadioSel", "Verify UPI Selected",
                                        ActionType.VERIFY_RADIO_SELECTED, "obj-radio-upi", Collections.emptyMap());
                        StepExecutionResult r36 = executeStep(page, "p1", verRadioSel, 40, 5000, resolver);
                        assertThat(r36.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (c) Not-selected assertion
                        TestStep verRadioNotSel = new TestStep("verRadioNotSel", "Verify Card Not Selected",
                                        ActionType.VERIFY_RADIO_NOT_SELECTED, "obj-radio-card", Collections.emptyMap());
                        StepExecutionResult r37 = executeStep(page, "p1", verRadioNotSel, 41, 5000, resolver);
                        assertThat(r37.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // (d) Failure assertion
                        TestStep verRadioSelFail = new TestStep("verRadioSelFail",
                                        "Verify unselected card radio as selected fails",
                                        ActionType.VERIFY_RADIO_SELECTED, "obj-radio-card", Collections.emptyMap());
                        StepExecutionResult rRadioFail = executeStep(page, "p1", verRadioSelFail, 42, 5000, resolver);
                        assertThat(rRadioFail.getStatus()).isEqualTo(StepExecutionStatus.FAILED);

                        // ==================== 7. HTML5 CONTROLS ====================
                        // (a) Range slider min/max/step
                        TestStep setRange = new TestStep("setRange", "Set Volume Slider to 60",
                                        ActionType.SET_RANGE_VALUE, "obj-volume", Map.of("value", 60));
                        StepExecutionResult r38 = executeStep(page, "p1", setRange, 43, 5000, resolver);
                        assertThat(r38.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#rng-volume").inputValue()).isEqualTo("60");

                        // (b) Color hex normalization (lowercase and uppercase input)
                        TestStep setColor = new TestStep("setColor", "Set Theme Color #10b981", ActionType.SET_COLOR,
                                        "obj-color", Map.of("value", "#10b981"));
                        StepExecutionResult r39 = executeStep(page, "p1", setColor, 44, 5000, resolver);
                        assertThat(r39.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#clr-theme").inputValue()).isEqualTo("#10b981");

                        TestStep setColorUpper = new TestStep("setColorUpper", "Set Theme Color #FFAA00",
                                        ActionType.SET_COLOR, "obj-color", Map.of("value", "#FFAA00"));
                        StepExecutionResult r40 = executeStep(page, "p1", setColorUpper, 45, 5000, resolver);
                        assertThat(r40.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#clr-theme").inputValue()).isEqualTo("#ffaa00");

                        // (c) Date input
                        TestStep setDate = new TestStep("setDate", "Set Birth Date", ActionType.SET_DATE_TIME,
                                        "obj-birth", Map.of("value", "2026-11-18"));
                        StepExecutionResult r41 = executeStep(page, "p1", setDate, 46, 5000, resolver);
                        assertThat(r41.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-birth").inputValue()).isEqualTo("2026-11-18");

                        // (d) Time input
                        TestStep setTime = new TestStep("setTime", "Set Alarm Time", ActionType.SET_DATE_TIME,
                                        "obj-alarm", Map.of("value", "14:30"));
                        StepExecutionResult r42 = executeStep(page, "p1", setTime, 47, 5000, resolver);
                        assertThat(r42.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#tm-alarm").inputValue()).isEqualTo("14:30");

                        // (e) Datetime-local input
                        TestStep setDateTime = new TestStep("setDateTime", "Set Appointment DateTime",
                                        ActionType.SET_DATE_TIME, "obj-appointment",
                                        Map.of("value", "2026-11-18T14:30"));
                        StepExecutionResult r43 = executeStep(page, "p1", setDateTime, 48, 5000, resolver);
                        assertThat(r43.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#dt-appointment").inputValue()).isEqualTo("2026-11-18T14:30");

                } finally {
                        page.close();
                }
        }

        @Test
        void testPhase1Matrix_Chromium() {
                runFullPhase1ActionMatrix(chromiumBrowser, "Chromium");
        }

        @Test
        void testPhase1Matrix_Firefox() {
                runFullPhase1ActionMatrix(firefoxBrowser, "Firefox");
        }

        @Test
        void testPhase1Matrix_WebKit() {
                runFullPhase1ActionMatrix(webkitBrowser, "WebKit");
        }

        @Test
        void testFileUploadCapabilities_Chromium(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir)
                        throws Exception {
                runFileUploadTestMatrix(chromiumBrowser, tempDir, "Chromium");
        }

        @Test
        void testFileUploadCapabilities_Firefox(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir)
                        throws Exception {
                if (firefoxBrowser != null) {
                        runFileUploadTestMatrix(firefoxBrowser, tempDir, "Firefox");
                }
        }

        @Test
        void testFileUploadCapabilities_WebKit(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir)
                        throws Exception {
                if (webkitBrowser != null) {
                        runFileUploadTestMatrix(webkitBrowser, tempDir, "WebKit");
                }
        }

        private void runFileUploadTestMatrix(Browser browser, java.nio.file.Path tempDir, String engineName)
                        throws Exception {
                // Prepare test files in temporary resource directory
                java.nio.file.Path docsDir = tempDir.resolve("documents");
                java.nio.file.Files.createDirectories(docsDir);

                java.nio.file.Path doc1 = docsDir.resolve("resume.pdf");
                java.nio.file.Files.writeString(doc1, "Test Resume Content");

                java.nio.file.Path doc2 = docsDir.resolve("cover_letter.pdf");
                java.nio.file.Files.writeString(doc2, "Test Cover Letter Content");

                java.nio.file.Path doc3 = docsDir.resolve("portfolio.pdf");
                java.nio.file.Files.writeString(doc3, "Test Portfolio Content");

                Page page = browser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        // Open page
                        StepExecutionResult navResult = executeStep(
                                        page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, tempDir);
                        assertThat(navResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 1. Single file upload
                        TestStep singleUpload = new TestStep("up-1", "Upload Resume", ActionType.UPLOAD_FILE,
                                        "obj-single-file", Map.of("filePath", "documents/resume.pdf"));
                        StepExecutionResult r1 = executeStep(page, "p1", singleUpload, 2, 5000, resolver, tempDir);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((Integer) page.locator("#single-file-input").evaluate("el => el.files.length"))
                                        .isEqualTo(1);
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("resume.pdf");

                        // 2. File replacement
                        TestStep replaceUpload = new TestStep("up-2", "Replace Resume", ActionType.UPLOAD_FILE,
                                        "obj-single-file", Map.of("filePath", "documents/cover_letter.pdf"));
                        StepExecutionResult r2 = executeStep(page, "p1", replaceUpload, 3, 5000, resolver, tempDir);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((Integer) page.locator("#single-file-input").evaluate("el => el.files.length"))
                                        .isEqualTo(1);
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("cover_letter.pdf");

                        // 3. Clear file selection
                        TestStep clearUpload = new TestStep("up-3", "Clear Selection", ActionType.UPLOAD_FILE,
                                        "obj-single-file", Map.of("clear", true));
                        StepExecutionResult r3 = executeStep(page, "p1", clearUpload, 4, 5000, resolver, tempDir);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((Integer) page.locator("#single-file-input").evaluate("el => el.files.length"))
                                        .isEqualTo(0);

                        // 4. Multiple files upload in preserved order
                        TestStep multiUpload = new TestStep("up-4", "Upload Multi Files", ActionType.UPLOAD_FILE,
                                        "obj-multi-file",
                                        Map.of("filePaths", List.of("documents/resume.pdf",
                                                        "documents/cover_letter.pdf", "documents/portfolio.pdf")));
                        StepExecutionResult r4 = executeStep(page, "p1", multiUpload, 5, 5000, resolver, tempDir);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((Integer) page.locator("#multi-file-input").evaluate("el => el.files.length"))
                                        .isEqualTo(3);
                        assertThat((String) page.locator("#multi-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("resume.pdf");
                        assertThat((String) page.locator("#multi-file-input").evaluate("el => el.files[1].name"))
                                        .isEqualTo("cover_letter.pdf");
                        assertThat((String) page.locator("#multi-file-input").evaluate("el => el.files[2].name"))
                                        .isEqualTo("portfolio.pdf");

                        // 5. Hidden file input upload (display:none)
                        TestStep hiddenUpload = new TestStep("up-5", "Upload Hidden File", ActionType.UPLOAD_FILE,
                                        "obj-hidden-file", Map.of("filePath", "documents/resume.pdf"));
                        StepExecutionResult r5 = executeStep(page, "p1", hiddenUpload, 6, 5000, resolver, tempDir);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((Integer) page.locator("#hidden-file-input").evaluate("el => el.files.length"))
                                        .isEqualTo(1);
                        assertThat((String) page.locator("#hidden-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("resume.pdf");

                        // 6. Rejection of non-file input element
                        TestStep nonFileTarget = new TestStep("up-6", "Upload To Button", ActionType.UPLOAD_FILE,
                                        "obj-not-file", Map.of("filePath", "documents/resume.pdf"));
                        StepExecutionResult r6 = executeStep(page, "p1", nonFileTarget, 7, 5000, resolver, tempDir);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r6.getFailureDetails()).isNotNull();
                        assertThat(r6.getFailureDetails().getErrorCategory()).isEqualTo("INVALID_TARGET_ELEMENT");
                        assertThat(r6.getErrorMessage()).contains("Target element is not a file input");

                        // 7. Rejection of multiple files on non-multiple input
                        TestStep multiOnSingle = new TestStep("up-7", "Multi On Single Input", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePaths",
                                                        List.of("documents/resume.pdf", "documents/cover_letter.pdf")));
                        StepExecutionResult r7 = executeStep(page, "p1", multiOnSingle, 8, 5000, resolver, tempDir);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r7.getFailureDetails()).isNotNull();
                        assertThat(r7.getFailureDetails().getErrorCategory()).isEqualTo("INVALID_TARGET_ELEMENT");
                        assertThat(r7.getErrorMessage()).contains("missing 'multiple' attribute");

                        // 8. Rejection of conflicting parameters
                        TestStep conflictingParams = new TestStep("up-8", "Conflicting Params", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "documents/resume.pdf", "clear", true));
                        StepExecutionResult r8 = executeStep(page, "p1", conflictingParams, 9, 5000, resolver, tempDir);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r8.getFailureDetails()).isNotNull();
                        assertThat(r8.getFailureDetails().getErrorCategory()).isEqualTo("INVALID_ARGUMENT");
                        assertThat(r8.getErrorMessage()).contains("mutually exclusive");

                        // 9. Rejection of traversal escape (Security Violation)
                        TestStep traversalStep = new TestStep("up-9", "Traversal Escape", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "../secret.txt"));
                        StepExecutionResult r9 = executeStep(page, "p1", traversalStep, 10, 5000, resolver, tempDir);
                        assertThat(r9.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r9.getFailureDetails()).isNotNull();
                        assertThat(r9.getFailureDetails().getErrorCategory()).isEqualTo("SECURITY_VIOLATION");
                        assertThat(r9.getErrorMessage()).contains("Path traversal sequence '..' detected");

                        // 10. Rejection of non-existent resource
                        TestStep missingStep = new TestStep("up-10", "Missing Resource", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "documents/ghost_file.pdf"));
                        StepExecutionResult r10 = executeStep(page, "p1", missingStep, 11, 5000, resolver, tempDir);
                        assertThat(r10.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r10.getFailureDetails()).isNotNull();
                        assertThat(r10.getFailureDetails().getErrorCategory()).isEqualTo("RESOURCE_NOT_FOUND");
                        assertThat(r10.getErrorMessage()).contains("Project resource does not exist");

                } finally {
                        page.close();
                }
        }

        @Test
        void testExecuteStep_UploadFile_DataProviderIterations() throws Exception {
                java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("playwright-upload-dp-test");
                java.nio.file.Path docsDir = tempDir.resolve("documents");
                java.nio.file.Files.createDirectories(docsDir);

                java.nio.file.Path doc1 = docsDir.resolve("iteration1.txt");
                java.nio.file.Files.writeString(doc1, "Iteration 1 Content");

                java.nio.file.Path doc2 = docsDir.resolve("iteration2.txt");
                java.nio.file.Files.writeString(doc2, "Iteration 2 Content");

                VariableInterpolator interpolator = new VariableInterpolator();
                Page page = chromiumBrowser.newPage();

                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver, tempDir);

                        TestStep rawStep = new TestStep("up-dp", "Upload Dynamic Doc", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "${env.docPath}"));

                        // Iteration 1
                        Map<String, String> iter1Vars = Map.of("env.docPath", "documents/iteration1.txt");
                        TestStep step1 = interpolator.interpolateStep(rawStep, iter1Vars, null);
                        StepExecutionResult r1 = executeStep(page, "p1", step1, 2, 5000, resolver, tempDir);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("iteration1.txt");
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].text()"))
                                        .isEqualTo("Iteration 1 Content");

                        // Iteration 2
                        Map<String, String> iter2Vars = Map.of("env.docPath", "documents/iteration2.txt");
                        TestStep step2 = interpolator.interpolateStep(rawStep, iter2Vars, null);
                        StepExecutionResult r2 = executeStep(page, "p1", step2, 3, 5000, resolver, tempDir);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].name"))
                                        .isEqualTo("iteration2.txt");
                        assertThat((String) page.locator("#single-file-input").evaluate("el => el.files[0].text()"))
                                        .isEqualTo("Iteration 2 Content");

                } finally {
                        page.close();
                        try (var stream = java.nio.file.Files.walk(tempDir)) {
                                stream.sorted(Comparator.reverseOrder()).forEach(p -> {
                                        try {
                                                java.nio.file.Files.deleteIfExists(p);
                                        } catch (Exception ignored) {
                                        }
                                });
                        }
                }
        }

        @Test
        void testExecuteStep_UploadFile_UnresolvedVariable_FailsFast() throws Exception {
                java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("playwright-upload-unres-test");
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver, tempDir);

                        TestStep unresolvedStep = new TestStep("up-unres", "Upload Unresolved", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "${env.docPath}"));

                        StepExecutionResult result = executeStep(page, "p1", unresolvedStep, 2, 5000, resolver,
                                        tempDir);
                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("INVALID_ARGUMENT");
                        assertThat(result.getErrorMessage()).contains("Unresolved variable expression detected");
                } finally {
                        page.close();
                        java.nio.file.Files.deleteIfExists(tempDir);
                }
        }

        @Test
        void testExecuteStep_UploadFile_ResolvedTraversal_FailsWithSecurityViolation() throws Exception {
                java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("playwright-upload-trav-test");
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver, tempDir);

                        VariableInterpolator interpolator = new VariableInterpolator();
                        TestStep rawStep = new TestStep("up-trav", "Upload Traversal", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "${docPath}"));
                        TestStep step = interpolator.interpolateStep(rawStep, Map.of("docPath", "../secret.txt"), null);

                        StepExecutionResult result = executeStep(page, "p1", step, 2, 5000, resolver, tempDir);
                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("SECURITY_VIOLATION");
                        assertThat(result.getErrorMessage()).contains("Path traversal sequence '..' detected");
                } finally {
                        page.close();
                        java.nio.file.Files.deleteIfExists(tempDir);
                }
        }

        @Test
        void testExecuteStep_UploadFile_ResolvedMissingResource_FailsWithResourceNotFound() throws Exception {
                java.nio.file.Path tempDir = java.nio.file.Files.createTempDirectory("playwright-upload-missing-test");
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver, tempDir);

                        VariableInterpolator interpolator = new VariableInterpolator();
                        TestStep rawStep = new TestStep("up-missing", "Upload Missing", ActionType.UPLOAD_FILE,
                                        "obj-single-file",
                                        Map.of("filePath", "${docPath}"));
                        TestStep step = interpolator.interpolateStep(rawStep,
                                        Map.of("docPath", "documents/non_existent.pdf"), null);

                        StepExecutionResult result = executeStep(page, "p1", step, 2, 5000, resolver, tempDir);
                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("RESOURCE_NOT_FOUND");
                        assertThat(result.getErrorMessage()).contains("Project resource does not exist");
                } finally {
                        page.close();
                        java.nio.file.Files.deleteIfExists(tempDir);
                }
        }

        private void runFullPhase3ActionMatrix(Browser browser, String browserName) {
                if (browser == null) {
                        System.err.println("Skipping Phase 3 matrix for " + browserName + " (browser not launched)");
                        return;
                }

                Page page = browser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                        // 1. Navigate to test page
                        StepExecutionResult navResult = executeStep(page, "p1",
                                        new TestStep("s-nav", "Open Test Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver);
                        assertThat(navResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 2. Double Click
                        StepExecutionResult dblResult = executeStep(page, "p1",
                                        new TestStep("s-dbl", "Double Click", ActionType.DOUBLE_CLICK, "obj-dblclick",
                                                        Collections.emptyMap()),
                                        2, 5000, resolver);
                        assertThat(dblResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        String dblText = page.locator("#dblclick-box").innerText();
                        assertThat(dblText).isEqualTo("Double Clicked!");

                        // 3. Right Click (Context Menu)
                        StepExecutionResult rcResult = executeStep(page, "p1",
                                        new TestStep("s-rc", "Right Click", ActionType.RIGHT_CLICK, "obj-rightclick",
                                                        Collections.emptyMap()),
                                        3, 5000, resolver);
                        assertThat(rcResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        String rcText = page.locator("#rightclick-box").innerText();
                        assertThat(rcText).isEqualTo("Context Menu Triggered!");

                        // 4. Hover
                        StepExecutionResult hovResult = executeStep(page, "p1",
                                        new TestStep("s-hov", "Hover Target", ActionType.HOVER, "obj-hover",
                                                        Collections.emptyMap()),
                                        4, 5000, resolver);
                        assertThat(hovResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        String hovText = page.locator("#hover-box").innerText();
                        assertThat(hovText).isEqualTo("Hovered!");
                        assertThat(page.locator("#hover-menu").isVisible()).isTrue();

                        // 5. Drag To
                        StepExecutionResult dragResult = executeStep(page, "p1",
                                        new TestStep("s-drag", "Drag Source To Dest", ActionType.DRAG_TO,
                                                        "obj-drag-src",
                                                        Map.of("destinationObjectId", "obj-drag-dst")),
                                        5, 5000, resolver);
                        assertThat(dragResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        String dstText = page.locator("#drag-dest").innerText();
                        assertThat(dstText).isEqualTo("Dropped!");

                        // 6. Press Key: Element-targeted navigation & editing keys
                        StepExecutionResult key1 = executeStep(page, "p1",
                                        new TestStep("s-k1", "Press Enter on Username", ActionType.PRESS_KEY,
                                                        "obj-username",
                                                        Map.of("key", "Enter")),
                                        6, 5000, resolver);
                        assertThat(key1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        StepExecutionResult keyTab = executeStep(page, "p1",
                                        new TestStep("s-ktab", "Press Tab on Key Input", ActionType.PRESS_KEY,
                                                        "obj-key-input",
                                                        Map.of("key", "Tab")),
                                        7, 5000, resolver);
                        assertThat(keyTab.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 7. Press Key: Modifier combinations
                        StepExecutionResult keyCombo = executeStep(page, "p1",
                                        new TestStep("s-kcombo", "Press Control+A on Key Input", ActionType.PRESS_KEY,
                                                        "obj-key-input",
                                                        Map.of("key", "Control+A")),
                                        8, 5000, resolver);
                        assertThat(keyCombo.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 8. Press Key: Page-level keystroke (null objectId)
                        StepExecutionResult keyPage = executeStep(page, "p1",
                                        new TestStep("s-kpage", "Press Escape at page level", ActionType.PRESS_KEY,
                                                        null,
                                                        Map.of("key", "Escape")),
                                        9, 5000, resolver);
                        assertThat(keyPage.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        // 9. Page Scrolling (explicit down and up) with DOM assertions
                        // Reset page scroll position to ensure deterministic scroll test baseline
                        page.evaluate("() => window.scrollTo(0, 0)");
                        StepExecutionResult scrollDown = executeStep(page, "p1",
                                        new TestStep("s-scrdn", "Scroll Down", ActionType.SCROLL_PAGE, null,
                                                        Map.of("direction", "DOWN", "amount", 600)),
                                        10, 5000, resolver);
                        assertThat(scrollDown.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double pageYAfterDown = ((Number) page.evaluate("() => window.scrollY")).doubleValue();
                        assertThat(pageYAfterDown).isGreaterThanOrEqualTo(500.0);

                        StepExecutionResult scrollUp = executeStep(page, "p1",
                                        new TestStep("s-scrup", "Scroll Up", ActionType.SCROLL_PAGE, null,
                                                        Map.of("direction", "UP", "amount", 300)),
                                        11, 5000, resolver);
                        assertThat(scrollUp.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double pageYAfterUp = ((Number) page.evaluate("() => window.scrollY")).doubleValue();
                        assertThat(pageYAfterUp).isLessThan(pageYAfterDown);
                        assertThat(pageYAfterUp).isLessThanOrEqualTo(350.0);

                        // 10. Container Scrolling (DOWN, UP, RIGHT, LEFT, and explicit deltas) with DOM
                        // assertions
                        // Reset container scroll position
                        page.locator("#scroll-container").evaluate("el => { el.scrollTop = 0; el.scrollLeft = 0; }");

                        // Container DOWN
                        StepExecutionResult contScrollDown = executeStep(page, "p1",
                                        new TestStep("s-csdown", "Scroll Container Down", ActionType.SCROLL_PAGE,
                                                        "obj-scroll-container",
                                                        Map.of("direction", "DOWN", "amount", 200)),
                                        12, 5000, resolver);
                        assertThat(contScrollDown.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contTop1 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollTop"))
                                        .doubleValue();
                        assertThat(contTop1).isGreaterThanOrEqualTo(190.0).isLessThanOrEqualTo(210.0);

                        // Container UP
                        StepExecutionResult contScrollUp = executeStep(page, "p1",
                                        new TestStep("s-csup", "Scroll Container Up", ActionType.SCROLL_PAGE,
                                                        "obj-scroll-container",
                                                        Map.of("direction", "UP", "amount", 100)),
                                        13, 5000, resolver);
                        assertThat(contScrollUp.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contTop2 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollTop"))
                                        .doubleValue();
                        assertThat(contTop2).isGreaterThanOrEqualTo(90.0).isLessThanOrEqualTo(110.0);

                        // Container RIGHT
                        StepExecutionResult contScrollRight = executeStep(page, "p1",
                                        new TestStep("s-csright", "Scroll Container Right", ActionType.SCROLL_PAGE,
                                                        "obj-scroll-container",
                                                        Map.of("direction", "RIGHT", "amount", 150)),
                                        14, 5000, resolver);
                        assertThat(contScrollRight.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contLeft1 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollLeft"))
                                        .doubleValue();
                        assertThat(contLeft1).isGreaterThanOrEqualTo(140.0).isLessThanOrEqualTo(160.0);

                        // Container LEFT
                        StepExecutionResult contScrollLeft = executeStep(page, "p1",
                                        new TestStep("s-csleft", "Scroll Container Left", ActionType.SCROLL_PAGE,
                                                        "obj-scroll-container",
                                                        Map.of("direction", "LEFT", "amount", 50)),
                                        15, 5000, resolver);
                        assertThat(contScrollLeft.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contLeft2 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollLeft"))
                                        .doubleValue();
                        assertThat(contLeft2).isGreaterThanOrEqualTo(90.0).isLessThanOrEqualTo(110.0);

                        // Container Explicit deltas: deltaX: 40, deltaY: 60
                        StepExecutionResult contScrollDelta = executeStep(page, "p1",
                                        new TestStep("s-csdelta", "Scroll Container Delta", ActionType.SCROLL_PAGE,
                                                        "obj-scroll-container",
                                                        Map.of("deltaX", 40, "deltaY", 60)),
                                        16, 5000, resolver);
                        assertThat(contScrollDelta.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contTop3 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollTop"))
                                        .doubleValue();
                        double contLeft3 = ((Number) page.locator("#scroll-container").evaluate("el => el.scrollLeft"))
                                        .doubleValue();
                        assertThat(contTop3).isGreaterThanOrEqualTo(contTop2 + 35.0)
                                        .isLessThanOrEqualTo(contTop2 + 65.0);
                        assertThat(contLeft3).isGreaterThanOrEqualTo(contLeft2 + 35.0)
                                        .isLessThanOrEqualTo(contLeft2 + 45.0);

                        // 11. Container Scrolling in Non-Scrollable Viewport (document.body overflow:
                        // hidden)
                        page.evaluate("() => { document.body.style.overflow = 'hidden'; window.scrollTo(0, 0); }");
                        StepExecutionResult nonScrollableViewport = executeStep(page, "p1",
                                        new TestStep("s-csnonscroll", "Scroll Container in Non-Scrollable Viewport",
                                                        ActionType.SCROLL_PAGE, "obj-scroll-container",
                                                        Map.of("direction", "DOWN", "amount", 50)),
                                        17, 5000, resolver);
                        assertThat(nonScrollableViewport.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        double contTopNonScroll = ((Number) page.locator("#scroll-container")
                                        .evaluate("el => el.scrollTop")).doubleValue();
                        double windowYNonScroll = ((Number) page.evaluate("() => window.scrollY")).doubleValue();
                        assertThat(contTopNonScroll).isGreaterThanOrEqualTo(contTop3 + 45.0);
                        assertThat(windowYNonScroll).isEqualTo(0.0);
                        page.evaluate("() => { document.body.style.overflow = 'auto'; }");

                } finally {
                        page.close();
                }
        }

        @Test
        void testPhase3Matrix_Chromium() {
                runFullPhase3ActionMatrix(chromiumBrowser, "Chromium");
        }

        @Test
        void testPhase3Matrix_Firefox() {
                runFullPhase3ActionMatrix(firefoxBrowser, "Firefox");
        }

        @Test
        void testPhase3Matrix_WebKit() {
                runFullPhase3ActionMatrix(webkitBrowser, "WebKit");
        }

        @Test
        void testPhase3_DragTo_Validations() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver);

                        // Missing destinationObjectId
                        StepExecutionResult r1 = executeStep(page, "p1",
                                        new TestStep("d1", "Drag without dest", ActionType.DRAG_TO, "obj-drag-src",
                                                        Collections.emptyMap()),
                                        2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r1.getErrorMessage()).contains("requires a non-empty 'destinationObjectId'");

                        // Destination same as source
                        StepExecutionResult r2 = executeStep(page, "p1",
                                        new TestStep("d2", "Drag to self", ActionType.DRAG_TO, "obj-drag-src",
                                                        Map.of("destinationObjectId", "obj-drag-src")),
                                        3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r2.getErrorMessage())
                                        .contains("cannot specify the same element as both source and destination");

                        // Destination unresolvable
                        StepExecutionResult r3 = executeStep(page, "p1",
                                        new TestStep("d3", "Drag to missing", ActionType.DRAG_TO, "obj-drag-src",
                                                        Map.of("destinationObjectId", "non-existent-obj")),
                                        4, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r3.getFailureDetails().getErrorCategory()).isEqualTo("LOCATOR_RESOLUTION_FAILED");
                } finally {
                        page.close();
                }
        }

        @Test
        void testPhase3_PressKey_ValidationsAndModifierCleanup() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver);

                        // Empty key
                        StepExecutionResult r1 = executeStep(page, "p1",
                                        new TestStep("k1", "Empty Key", ActionType.PRESS_KEY, null,
                                                        Map.of("key", "  ")),
                                        2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r1.getErrorMessage()).contains("requires a non-empty 'key' parameter");

                        // Malformed key combination
                        StepExecutionResult r2 = executeStep(page, "p1",
                                        new TestStep("k2", "Malformed Key", ActionType.PRESS_KEY, null,
                                                        Map.of("key", "Control++A")),
                                        3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r2.getErrorMessage()).contains("Malformed modifier combination");

                        // Duplicate modifiers
                        StepExecutionResult r3 = executeStep(page, "p1",
                                        new TestStep("k3", "Duplicate Modifiers", ActionType.PRESS_KEY, null,
                                                        Map.of("key", "Control+Control+A")),
                                        4, 5000, resolver);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r3.getErrorMessage()).contains("Duplicate modifier");

                        // Unsupported key name
                        StepExecutionResult r4 = executeStep(page, "p1",
                                        new TestStep("k4", "Unsupported Key", ActionType.PRESS_KEY, null,
                                                        Map.of("key", "TotallyFakeKey")),
                                        5, 5000, resolver);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r4.getErrorMessage()).contains("Unsupported key name");

                        // 5. Successful single keypress: assert NO spurious modifier keyup events
                        page.evaluate("() => { window.recordedKeyEvents = []; }");
                        StepExecutionResult r5 = executeStep(page, "p1",
                                        new TestStep("k5", "Press Enter", ActionType.PRESS_KEY, "obj-key-input",
                                                        Map.of("key", "Enter")),
                                        6, 5000, resolver);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        List<?> eventsR5 = (List<?>) page.evaluate("() => window.recordedKeyEvents");
                        assertThat(eventsR5).isNotEmpty();
                        // Verify no modifier keyups were fired
                        boolean hasSpuriousModifierKeyup = (boolean) page.evaluate(
                                        "() => window.recordedKeyEvents.some(e => e.type === 'keyup' && ['Control', 'Alt', 'Shift', 'Meta'].includes(e.key))");
                        assertThat(hasSpuriousModifierKeyup).isFalse();

                        // 6. Successful modifier shortcut: assert exactly ONE keydown/keyup per pressed
                        // key, NO duplicates
                        page.evaluate("() => { window.recordedKeyEvents = []; }");
                        StepExecutionResult r6 = executeStep(page, "p1",
                                        new TestStep("k6", "Press Control+A", ActionType.PRESS_KEY, "obj-key-input",
                                                        Map.of("key", "Control+A")),
                                        7, 5000, resolver);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                        long ctrlKeyupCount = ((Number) page.evaluate(
                                        "() => window.recordedKeyEvents.filter(e => e.type === 'keyup' && e.key === 'Control').length"))
                                        .longValue();
                        long altKeyupCount = ((Number) page.evaluate(
                                        "() => window.recordedKeyEvents.filter(e => e.type === 'keyup' && e.key === 'Alt').length"))
                                        .longValue();
                        long shiftKeyupCount = ((Number) page.evaluate(
                                        "() => window.recordedKeyEvents.filter(e => e.type === 'keyup' && e.key === 'Shift').length"))
                                        .longValue();
                        long metaKeyupCount = ((Number) page.evaluate(
                                        "() => window.recordedKeyEvents.filter(e => e.type === 'keyup' && e.key === 'Meta').length"))
                                        .longValue();

                        assertThat(ctrlKeyupCount).isEqualTo(1L); // exactly 1, no duplicate keyup!
                        assertThat(altKeyupCount).isEqualTo(0L); // never pressed, no spurious keyup!
                        assertThat(shiftKeyupCount).isEqualTo(0L);
                        assertThat(metaKeyupCount).isEqualTo(0L);

                        // 7. Failed shortcut on unresolvable target: assert cleanup runs and subsequent
                        // typing is clean
                        StepExecutionResult r7 = executeStep(page, "p1",
                                        new TestStep("k7", "Failed Shortcut", ActionType.PRESS_KEY, "non-existent-obj",
                                                        Map.of("key", "Control+Shift+A")),
                                        8, 5000, resolver);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.FAILED);

                        // Verify subsequent typing is completely unaffected by stuck modifiers
                        StepExecutionResult r8 = executeStep(page, "p1",
                                        new TestStep("k8", "Subsequent Typing", ActionType.SET_TEXT, "obj-key-input",
                                                        Map.of("text", "clean typing")),
                                        9, 5000, resolver);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        String inputVal = page.locator("#key-input").inputValue();
                        assertThat(inputVal).isEqualTo("clean typing");
                } finally {
                        page.close();
                }
        }

        @Test
        void testPhase3_ScrollPage_Validations() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        executeStep(page, "p1", new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                        Map.of("url", testUrl)), 1, 5000, resolver);

                        // Invalid direction
                        StepExecutionResult r1 = executeStep(page, "p1",
                                        new TestStep("sc1", "Invalid Direction", ActionType.SCROLL_PAGE, null,
                                                        Map.of("direction", "SIDEWAYS")),
                                        2, 5000, resolver);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r1.getErrorMessage()).contains("Invalid scroll direction 'SIDEWAYS'");

                        // Negative amount
                        StepExecutionResult r2 = executeStep(page, "p1",
                                        new TestStep("sc2", "Negative Amount", ActionType.SCROLL_PAGE, null,
                                                        Map.of("amount", -50)),
                                        3, 5000, resolver);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
                        assertThat(r2.getErrorMessage()).contains("cannot be negative");
                } finally {
                        page.close();
                }
        }

        @Test
        void testPhase4_HandleDialog_Alert_CrossBrowser() {
                List<Browser> browsers = new ArrayList<>();
                if (chromiumBrowser != null)
                        browsers.add(chromiumBrowser);
                if (firefoxBrowser != null)
                        browsers.add(firefoxBrowser);
                if (webkitBrowser != null)
                        browsers.add(webkitBrowser);

                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                for (Browser browser : browsers) {
                        com.microsoft.playwright.BrowserContext context = browser.newContext();
                        Page page = context.newPage();
                        try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                                // Navigate to test page
                                StepExecutionResult navResult = stepExecutor.executeStep(sessionContext, "p1",
                                                new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                                Map.of("url", testUrl)),
                                                1, 5000, resolver, null);
                                assertThat(navResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                                // Pattern A: Atomic trigger click with HANDLE_DIALOG
                                StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                                new TestStep("d1", "Handle Alert Atomic", ActionType.HANDLE_DIALOG,
                                                                "obj-btn-alert",
                                                                Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                                "expectedMessage", "Hello from Alert!",
                                                                                "messageMatchMode", "EQUALS")),
                                                2, 5000, resolver, null);
                                assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                                assertThat(r1.getDurationMs()).isGreaterThan(0);

                                // Pattern B: Pre-arm dialog for step N+1
                                StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                                new TestStep("d2", "Pre-arm Alert", ActionType.HANDLE_DIALOG, null,
                                                                Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                                "expectedMessage", "Delayed Alert!",
                                                                                "messageMatchMode", "EQUALS")),
                                                3, 5000, resolver, null);
                                assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                                // Trigger in step N+1 via click
                                StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, "p1",
                                                new TestStep("d3", "Click Delayed Alert", ActionType.CLICK,
                                                                "obj-btn-delayed-alert", Map.of()),
                                                4, 5000, resolver, null);
                                if (r3.getStatus() != StepExecutionStatus.PASSED) {
                                        System.err.println("Browser: " + browser + ", r3 status: " + r3.getStatus()
                                                        + ", error: " + r3.getErrorMessage() + ", details: "
                                                        + (r3.getFailureDetails() != null
                                                                        ? r3.getFailureDetails().getErrorCategory()
                                                                        : "none"));
                                }
                                assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        } finally {
                                context.close();
                        }
                }
        }

        @Test
        void testPhase4_HandleDialog_Confirm_AcceptAndDismiss() {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        // Accept confirm
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d1", "Accept Confirm", ActionType.HANDLE_DIALOG,
                                                        "obj-btn-confirm",
                                                        Map.of("operation", "ACCEPT", "dialogType", "CONFIRM",
                                                                        "expectedMessage", "Are you sure?")),
                                        2, 5000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#confirm-result").innerText()).isEqualTo("Confirmed");

                        // Dismiss confirm
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d2", "Dismiss Confirm", ActionType.HANDLE_DIALOG,
                                                        "obj-btn-confirm",
                                                        Map.of("operation", "DISMISS", "dialogType", "CONFIRM")),
                                        3, 5000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#confirm-result").innerText()).isEqualTo("Cancelled");
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4_HandleDialog_Prompt_InputAndSensitive() {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        // Input prompt text
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d1", "Prompt Text", ActionType.HANDLE_DIALOG, "obj-btn-prompt",
                                                        Map.of("operation", "ACCEPT", "dialogType", "PROMPT",
                                                                        "promptText", "AutomatedTester")),
                                        2, 5000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prompt-result").innerText()).isEqualTo("AutomatedTester");

                        // Sensitive prompt text masking
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d2", "Sensitive Prompt", ActionType.HANDLE_DIALOG,
                                                        "obj-btn-prompt",
                                                        Map.of("operation", "ACCEPT", "dialogType", "PROMPT",
                                                                        "promptText", "SuperSecretKey999",
                                                                        "isSensitive", true)),
                                        3, 5000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#prompt-result").innerText()).isEqualTo("SuperSecretKey999");
                        if (r2.getDiagnostic() != null) {
                                assertThat(r2.getDiagnostic()).doesNotContain("SuperSecretKey999");
                        }
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4_HandleDialog_MismatchesAndUniversalSafetyDismissal() {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        // Type mismatch: Expect CONFIRM, but alert is shown
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d1", "Type Mismatch", ActionType.HANDLE_DIALOG, "obj-btn-alert",
                                                        Map.of("operation", "ACCEPT", "dialogType", "CONFIRM")),
                                        2, 3000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r1.getFailureDetails()).isNotNull();
                        assertThat(r1.getFailureDetails().getErrorCategory()).isEqualTo("DIALOG_TYPE_MISMATCH");

                        // Universal safety invariant: Dialog was auto-dismissed on mismatch!
                        // Verify browser is not hung and next step executes cleanly.
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d2", "Message Mismatch", ActionType.HANDLE_DIALOG,
                                                        "obj-btn-alert",
                                                        Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                        "expectedMessage", "Unmatched Text",
                                                                        "messageMatchMode", "EQUALS")),
                                        3, 3000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r2.getFailureDetails().getErrorCategory()).isEqualTo("DIALOG_MESSAGE_MISMATCH");

                        // Regex message matching succeeds
                        StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d3", "Regex Match", ActionType.HANDLE_DIALOG, "obj-btn-alert",
                                                        Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                        "expectedMessage", "Hello.*Alert!",
                                                                        "messageMatchMode", "REGEX")),
                                        4, 5000, resolver, null);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4_HandleDialog_TimeoutAndPrecedence() {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        // Pre-arm dialog, but step N+1 does not trigger any dialog -> timeout
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d1", "Arm Expectation", ActionType.HANDLE_DIALOG, null,
                                                        Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                        "timeoutMs", 1000)),
                                        2, 5000, resolver, null);

                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d2", "Click Normal Button", ActionType.CLICK, "obj-btn",
                                                        Map.of()),
                                        3, 5000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r1.getFailureDetails().getErrorCategory()).isEqualTo("EXPECTED_DIALOG_NOT_FOUND");

                        // Action failure precedence: Pre-arm dialog, but step N+1 click fails on
                        // non-existent element
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d3", "Arm Expectation Again", ActionType.HANDLE_DIALOG, null,
                                                        Map.of("operation", "ACCEPT", "dialogType", "ALERT",
                                                                        "timeoutMs", 1000)),
                                        4, 5000, resolver, null);

                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("d4", "Click Nonexistent", ActionType.CLICK, "non-existent-obj",
                                                        Map.of()),
                                        5, 2000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r2.getFailureDetails().getErrorCategory()).isEqualTo("LOCATOR_RESOLUTION_FAILED");

                        // Verify expectation was disarmed and clean for subsequent steps
                        assertThat(sessionContext.getDialogManager().hasArmedExpectation()).isFalse();
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4_SelectFileChooser_CustomUI() throws Exception {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                Path tempDir = Files.createTempDirectory("file-chooser-test-");
                Path file1 = Files.writeString(tempDir.resolve("upload1.txt"), "File 1 content");
                Path file2 = Files.writeString(tempDir.resolve("upload2.txt"), "File 2 content");

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, tempDir);

                        // Single file selection via custom picker button
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("fc1", "Pick Single File", ActionType.SELECT_FILE_CHOOSER,
                                                        "obj-btn-custom-picker",
                                                        Map.of("filePath", "upload1.txt")),
                                        2, 5000, resolver, tempDir);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-file-result").innerText()).isEqualTo("1 files: upload1.txt");

                        // Multi-file selection
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("fc2", "Pick Multi Files", ActionType.SELECT_FILE_CHOOSER,
                                                        "obj-btn-custom-picker",
                                                        Map.of("filePaths", List.of("upload1.txt", "upload2.txt"))),
                                        3, 5000, resolver, tempDir);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(page.locator("#custom-file-result").innerText()).contains("2 files:");

                        // Path traversal rejection
                        StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("fc3", "Traversal Path", ActionType.SELECT_FILE_CHOOSER,
                                                        "obj-btn-custom-picker",
                                                        Map.of("filePath", "../secret.txt")),
                                        4, 5000, resolver, tempDir);
                        assertThat(r3.getStatus()).isIn(StepExecutionStatus.FAILED, StepExecutionStatus.ERROR);
                } finally {
                        context.close();
                        Files.deleteIfExists(file1);
                        Files.deleteIfExists(file2);
                        Files.deleteIfExists(tempDir);
                }
        }

        @Test
        void testPhase4_MultiTab_LifecycleAndReversionMatrix() {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        assertThat(sessionContext.getTabManager().getOpenPageCount()).isEqualTo(1);
                        assertThat(sessionContext.getTabManager().getActivePageId()).isEqualTo("main");

                        // Click popup link (target="_blank")
                        page.locator("#link-popup").click();
                        page.waitForTimeout(500);

                        assertThat(sessionContext.getTabManager().getOpenPageCount()).isEqualTo(2);

                        // Switch tab by title
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("st1", "Switch Tab by Title", ActionType.SWITCH_TAB, null,
                                                        Map.of("title", "Popup Tab")),
                                        2, 5000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getActivePage().title()).isEqualTo("Popup Tab");

                        // Switch tab by index
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("st2", "Switch Tab by Index", ActionType.SWITCH_TAB, null,
                                                        Map.of("tabIndex", 0)),
                                        3, 5000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getTabManager().getActivePageId()).isEqualTo("main");

                        // Switch back to popup by urlPattern regex
                        StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("st3", "Switch Tab by URL Pattern", ActionType.SWITCH_TAB, null,
                                                        Map.of("urlPattern", ".*popup.*")),
                                        4, 5000, resolver, null);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getActivePage().title()).isEqualTo("Popup Tab");

                        // Ambiguous / mismatched criteria rejected
                        StepExecutionResult r4 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("st4", "Mismatched Criteria", ActionType.SWITCH_TAB, null,
                                                        Map.of("title", "Popup Tab", "urlPattern", ".*nonexistent.*")),
                                        5, 5000, resolver, null);
                        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r4.getFailureDetails().getErrorCategory()).isEqualTo("TAB_NOT_FOUND");

                        // Close active secondary tab -> deterministically reverts to 'main'
                        StepExecutionResult r5 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("ct1", "Close Secondary Tab", ActionType.CLOSE_TAB, null,
                                                        Map.of()),
                                        6, 5000, resolver, null);
                        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getTabManager().getActivePageId()).isEqualTo("main");
                        assertThat(sessionContext.getActivePage().title()).isEqualTo("Phase 1 Form Controls Test Page");

                        // Switch to main tab action
                        StepExecutionResult r6 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("smt", "Switch to Main Tab", ActionType.SWITCH_TO_MAIN_TAB, null,
                                                        Map.of()),
                                        7, 5000, resolver, null);
                        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getTabManager().getActivePageId()).isEqualTo("main");

                        // Close main tab -> since no secondary tab is open, active becomes null
                        StepExecutionResult r7 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("ct2", "Close Main Tab", ActionType.CLOSE_TAB, null, Map.of()),
                                        8, 5000, resolver, null);
                        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(sessionContext.getTabManager().getOpenPageCount()).isEqualTo(0);

                        // Subsequent step on closed session fails with NO_ACTIVE_TAB
                        StepExecutionResult r8 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("fail-step", "Action on Closed Tab", ActionType.CLICK, "obj-btn",
                                                        Map.of()),
                                        9, 5000, resolver, null);
                        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r8.getFailureDetails().getErrorCategory()).isEqualTo("NO_ACTIVE_TAB");
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4_DownloadFile_CaptureAndVerification() throws Exception {
                Map<String, TestObject> repo = buildTestRepository();
                TestObjectResolver resolver = repo::get;
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

                Path artifactBaseDir = Files.createTempDirectory("download-artifacts-test-");

                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page page = context.newPage();
                try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page, artifactBaseDir,
                                "exec-dl-1")) {
                        stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("nav", "Open Page", ActionType.OPEN_URL, null,
                                                        Map.of("url", testUrl)),
                                        1, 5000, resolver, null);

                        // Valid download with SHA-256 and bounds validation
                        StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("dl1", "Download Sample File", ActionType.DOWNLOAD_FILE,
                                                        "obj-link-download",
                                                        Map.of("expectedFilename", "sample-download.txt",
                                                                        "expectedExtension", "txt",
                                                                        "verifyNotEmpty", true,
                                                                        "minSizeBytes", 5,
                                                                        "maxSizeBytes", 1000)),
                                        2, 5000, resolver, null);
                        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                        assertThat(r1.getDownloadArtifact()).isNotNull();
                        assertThat(r1.getDownloadArtifact().getSanitizedFilename()).isEqualTo("sample-download.txt");
                        assertThat(r1.getDownloadArtifact().getSha256Hash()).isNotBlank();
                        assertThat(r1.getDownloadArtifact().getFileSizeBytes()).isGreaterThan(0);
                        assertThat(sessionContext.getRecordedDownloads()).hasSize(1);

                        // Empty download failure with verifyNotEmpty = true
                        StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("dl2", "Download Empty File", ActionType.DOWNLOAD_FILE,
                                                        "obj-link-download-empty",
                                                        Map.of("verifyNotEmpty", true)),
                                        3, 5000, resolver, null);
                        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r2.getFailureDetails().getErrorCategory()).isEqualTo("DOWNLOAD_VALIDATION_FAILED");
                        assertThat(r2.getErrorMessage()).containsIgnoringCase("empty");

                        // Bounds check failure: minSizeBytes higher than actual file
                        StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, "p1",
                                        new TestStep("dl3", "Download Bounds Exceeded", ActionType.DOWNLOAD_FILE,
                                                        "obj-link-download",
                                                        Map.of("minSizeBytes", 100000)),
                                        4, 5000, resolver, null);
                        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(r3.getFailureDetails().getErrorCategory()).isEqualTo("DOWNLOAD_VALIDATION_FAILED");
                        assertThat(r3.getErrorMessage()).containsIgnoringCase("minSizeBytes");
                } finally {
                        context.close();
                        // Cleanup temp dir
                        try {
                                java.nio.file.Files.walk(artifactBaseDir)
                                                .sorted(Comparator.reverseOrder())
                                                .forEach(p -> {
                                                        try {
                                                                Files.deleteIfExists(p);
                                                        } catch (Exception ignored) {
                                                        }
                                                });
                        } catch (Exception ignored) {
                        }
                }
        }

        @Test
        void testPhase4TabClosureMatrix_ComprehensiveCoverage() throws Exception {
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page mainPage = context.newPage();
                BrowserSessionContext sessionContext = new BrowserSessionContext(context, mainPage);
                BrowserTabManager tabManager = sessionContext.getTabManager();

                try {
                        mainPage.navigate(testUrl);
                        assertThat(tabManager.getActivePageId()).isEqualTo("main");
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(1);

                        // Open secondary tab 1
                        Page page1 = context.newPage();
                        page1.navigate(testUrl);
                        String id1 = tabManager.findIdForPage(page1);
                        assertThat(id1).isNotNull();

                        // Open secondary tab 2
                        Page page2 = context.newPage();
                        page2.navigate(testUrl);
                        String id2 = tabManager.findIdForPage(page2);
                        assertThat(id2).isNotNull();
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(3);

                        // Switch active to id2
                        tabManager.switchTab(id2, null, null, null, 1000);
                        assertThat(tabManager.getActivePageId()).isEqualTo(id2);

                        // 1. Inactive secondary tab closed -> preserves existing active page unchanged
                        tabManager.closeTab(id1);
                        assertThat(tabManager.getActivePageId()).isEqualTo(id2);
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(2);

                        // 2. Active secondary tab closed when main is open -> reverts to 'main'
                        tabManager.closeTab(id2);
                        assertThat(tabManager.getActivePageId()).isEqualTo("main");
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(1);

                        // Open secondary tab 3 and switch to it
                        Page page3 = context.newPage();
                        page3.navigate(testUrl);
                        String id3 = tabManager.findIdForPage(page3);
                        tabManager.switchTab(id3, null, null, null, 1000);
                        assertThat(tabManager.getActivePageId()).isEqualTo(id3);

                        // 3. Main tab closed while secondary tab is open -> transfers to oldest remaining open page
                        tabManager.closeTab("main");
                        assertThat(tabManager.getActivePageId()).isEqualTo(id3);
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(1);

                        // Open secondary tab 4 and switch to it
                        Page page4 = context.newPage();
                        page4.navigate(testUrl);
                        String id4 = tabManager.findIdForPage(page4);
                        tabManager.switchTab(id4, null, null, null, 1000);
                        assertThat(tabManager.getActivePageId()).isEqualTo(id4);
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(2);

                        // 4. Active secondary tab closed when main was already closed -> selects oldest remaining open page (id3)
                        tabManager.closeTab(id4);
                        assertThat(tabManager.getActivePageId()).isEqualTo(id3);
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(1);

                        // 5. Final remaining open tab closed -> activePageId becomes null
                        tabManager.closeTab(id3);
                        assertThat(tabManager.getActivePageId()).isNull();
                        assertThat(tabManager.getOpenPageCount()).isEqualTo(0);
                } finally {
                        context.close();
                }
        }

        @Test
        void testPhase4DialogManager_PageMismatchAndPageClosure() throws Exception {
                String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                com.microsoft.playwright.BrowserContext context = chromiumBrowser.newContext();
                Page mainPage = context.newPage();
                BrowserSessionContext sessionContext = new BrowserSessionContext(context, mainPage);
                BrowserDialogManager dialogManager = sessionContext.getDialogManager();

                try {
                        mainPage.navigate(testUrl);

                        // Open popup tab
                        Page popupPage = context.newPage();
                        popupPage.navigate(testUrl);
                        String popupId = null;
                        for (int i = 0; i < 20 && popupId == null; i++) {
                                popupId = sessionContext.getTabManager().findIdForPage(popupPage);
                                if (popupId == null) Thread.sleep(50);
                        }
                        assertThat(popupId).isNotNull();

                        // 1. Arm expectation bound to 'main', but popup page triggers a dialog
                        BrowserDialogManager.ArmedDialogExpectation exp = dialogManager.armAtomicExpectation(
                                "main", "accept", "alert", null, "CONTAINS", null, false, 3000);

                        // Trigger alert on popup page (not main page) on separate thread
                        java.util.concurrent.CompletableFuture.runAsync(() -> {
                                try {
                                        popupPage.evaluate("() => alert('Unexpected popup alert')");
                                } catch (Exception ignored) {}
                        });

                        // Expectation must fail with EXPECTATION_PAGE_MISMATCH
                        assertThatThrownBy(() -> dialogManager.awaitExpectation(exp, 3000))
                                .isInstanceOf(DialogExecutionException.class)
                                .satisfies(t -> assertThat(((DialogExecutionException) t).getErrorCategory()).isEqualTo("EXPECTATION_PAGE_MISMATCH"));

                        // 2. Arm expectation bound to popup page, then close the popup page
                        BrowserDialogManager.ArmedDialogExpectation exp2 = dialogManager.armAtomicExpectation(
                                popupId, "accept", "confirm", null, "CONTAINS", null, false, 3000);

                        // Close the target page
                        sessionContext.getTabManager().closeTab(popupId);

                        // Expectation must immediately fail with PAGE_CLOSED
                        assertThatThrownBy(() -> dialogManager.awaitExpectation(exp2, 3000))
                                .isInstanceOf(DialogExecutionException.class)
                                .satisfies(t -> assertThat(((DialogExecutionException) t).getErrorCategory()).isEqualTo("PAGE_CLOSED"));
                } finally {
                        context.close();
                }
        }

        @Test
        void testUncertaintyTracking_ResolutionFailureIsNotUncertain() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        repo.put("obj-missing", new TestObject("obj-missing", "Missing Element", List.of(
                                        new TestObjectLocator("loc-missing", LocatorStrategy.CSS, "#non-existent-selector-12345", 1, true, null))));
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        page.navigate(testUrl);

                        TestStep step = new TestStep("s-miss", "Click missing", ActionType.CLICK, "obj-missing", Collections.emptyMap());
                        StepExecutionResult result = executeStep(page, "p1", step, 1, 200, resolver);

                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(result.isUncertain()).isFalse();
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().isUncertain()).isFalse();
                        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("LOCATOR_TIMEOUT");
                } finally {
                        page.close();
                }
        }

        @Test
        void testUncertaintyTracking_InFlightNonIdempotentFailureIsUncertain() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        page.navigate(testUrl);

                        // Install an invisible overlay that blocks pointer events to trigger actionability timeout during click
                        page.evaluate("() => { const blocker = document.createElement('div'); blocker.id = 'blocker-div'; blocker.style.cssText = 'position:fixed;top:0;left:0;width:100%;height:100%;z-index:999999;background:rgba(0,0,0,0.1);'; document.body.appendChild(blocker); }");

                        // CLICK is non-idempotent. When Playwright dispatches the click and times out waiting for actionability,
                        // currentPhase is DISPATCHED_IN_FLIGHT, producing uncertain: true.
                        TestStep clickStep = new TestStep("s-click-blocked", "Click blocked button", ActionType.CLICK, "obj-btn", Collections.emptyMap());
                        StepExecutionResult result = executeStep(page, "p1", clickStep, 1, 300, resolver);

                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(result.isUncertain()).isTrue();
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().isUncertain()).isTrue();
                        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("EXECUTION_ERROR");
                } finally {
                        page.close();
                }
        }

        @Test
        void testUncertaintyTracking_IdempotentActionFailureIsNotUncertain() {
                Page page = chromiumBrowser.newPage();
                try {
                        Map<String, TestObject> repo = buildTestRepository();
                        TestObjectResolver resolver = repo::get;
                        String testUrl = "http://127.0.0.1:" + localServerPort + "/test";
                        page.navigate(testUrl);

                        // Install blocker that intercepts pointer events
                        page.evaluate("() => { const blocker = document.createElement('div'); blocker.id = 'blocker-div2'; blocker.style.cssText = 'position:fixed;top:0;left:0;width:100%;height:100%;z-index:999999;background:rgba(0,0,0,0.1);'; document.body.appendChild(blocker); }");

                        // HOVER is idempotent. Even if it fails while in-flight, uncertainty must remain false.
                        TestStep hoverStep = new TestStep("s-hover-blocked", "Hover blocked element", ActionType.HOVER, "obj-btn", Collections.emptyMap());
                        StepExecutionResult result = executeStep(page, "p1", hoverStep, 1, 300, resolver);

                        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
                        assertThat(result.isUncertain()).isFalse();
                        assertThat(result.getFailureDetails()).isNotNull();
                        assertThat(result.getFailureDetails().isUncertain()).isFalse();
                } finally {
                        page.close();
                }
        }

        @Test
        void testUncertaintyTracking_ActionInterruptedNavigationIsUncertain() {
                // When driver action is interrupted by frame detachment/navigation,
                // PlaywrightErrorClassifier must classify it as ACTION_INTERRUPTED_NAVIGATION.
                com.microsoft.playwright.PlaywrightException navEx = new com.microsoft.playwright.PlaywrightException("navigating frame was detached");
                LocatorResolutionException.Category cat = PlaywrightErrorClassifier.classify(navEx, null, true);
                assertThat(cat).isEqualTo(LocatorResolutionException.Category.ACTION_INTERRUPTED_NAVIGATION);
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.EnumSource(value = ActionType.class, names = {
                "CLICK", "DOUBLE_CLICK", "RIGHT_CLICK", "DRAG_TO", "PRESS_KEY",
                "UPLOAD_FILE", "SELECT_FILE_CHOOSER", "DOWNLOAD_FILE", "CLOSE_TAB",
                "SWITCH_FRAME", "SWITCH_TO_PARENT_FRAME", "SELECT_CUSTOM_OPTION",
                "HANDLE_DIALOG", "SCROLL_PAGE", "FORMAT_RICH_TEXT", "INTERACT_TABLE_CELL"
        })
        void testActionRegistry_nonIdempotentActionsAreMarkedNonIdempotent(ActionType action) {
                boolean nonIdempotent = stepExecutor.isNonIdempotent(action);
                assertThat(nonIdempotent)
                        .as("Action %s must be classified as non-idempotent by default", action)
                        .isTrue();
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.EnumSource(value = ActionType.class, names = {
                "OPEN_URL", "HOVER", "SET_TEXT", "CLEAR_TEXT", "SELECT_OPTION",
                "CHECK", "UNCHECK", "SET_CHECKED", "SELECT_RADIO", "SET_RANGE_VALUE",
                "SET_COLOR", "SET_DATE_TIME", "SWITCH_TAB", "SWITCH_TO_MAIN_TAB",
                "VERIFY_ELEMENT_PRESENT", "VERIFY_ELEMENT_NOT_PRESENT",
                "VERIFY_ELEMENT_VISIBLE", "VERIFY_ELEMENT_NOT_VISIBLE",
                "VERIFY_ELEMENT_ENABLED", "VERIFY_ELEMENT_DISABLED",
                "VERIFY_CHECKED", "VERIFY_NOT_CHECKED",
                "VERIFY_RADIO_SELECTED", "VERIFY_RADIO_NOT_SELECTED",
                "VERIFY_SELECTED_OPTION", "VERIFY_TEXT", "VERIFY_ATTRIBUTE",
                "VERIFY_INPUT_VALUE", "VERIFY_ELEMENT_COUNT",
                "VERIFY_PAGE_TITLE", "VERIFY_URL",
                "SET_CONTENTEDITABLE_TEXT", "SELECT_COMBOBOX_OPTION", "SELECT_CALENDAR_DATE",
                "SET_SLIDER_VALUE", "EXPAND_TREE_NODE", "SELECT_TREE_NODE", "SCROLL_TO_VIRTUAL_ITEM",
                "MOCK_NETWORK_RESPONSE", "CLEAR_NETWORK_MOCKS", "GRANT_PERMISSIONS", "CLEAR_PERMISSIONS"
        })
        void testActionRegistry_idempotentActionsAreNotMarkedNonIdempotent(ActionType action) {
                boolean nonIdempotent = stepExecutor.isNonIdempotent(action);
                assertThat(nonIdempotent)
                        .as("Action %s must be classified as idempotent by default", action)
                        .isFalse();
        }

        @Test
        void testActionRegistry_allActionTypesCoveredDeterministically() {
                // Verify that every declared ActionType (28 base + 13 wait + 17 assertion + 9 advanced element
                // + 4 advanced browser + 1 interactive PAUSE_FOR_USER = 72) is unique and deterministically classified.
                ActionType[] declared = ActionType.values();
                assertThat(declared).hasSize(72);
                assertThat(java.util.Set.of(declared)).hasSize(declared.length);
                assertThat(stepExecutor.isNonIdempotent(ActionType.PAUSE_FOR_USER)).isTrue();
                for (ActionType action : declared) {
                        TestStep step = new TestStep("s", "step", action, null, Collections.emptyMap());
                        boolean stepClassification = stepExecutor.isNonIdempotent(step);
                        boolean actionClassification = stepExecutor.isNonIdempotent(action);
                        assertThat(stepClassification)
                                .as("Step and ActionType classification must align for %s", action)
                                .isEqualTo(actionClassification);
                }
        }

        @Test
        void testScrollPage_modeSpecificIdempotency() {
                // 1. Default relative cumulative scroll -> non-idempotent
                TestStep defaultScroll = new TestStep("s1", "Relative Scroll", ActionType.SCROLL_PAGE, null, Map.of("direction", "DOWN"));
                assertThat(stepExecutor.isNonIdempotent(defaultScroll)).isTrue();

                // 2. Absolute scrollTo -> idempotent
                TestStep absoluteScroll = new TestStep("s2", "Absolute Scroll", ActionType.SCROLL_PAGE, null, Map.of("mode", "ABSOLUTE", "deltaY", 300));
                assertThat(stepExecutor.isNonIdempotent(absoluteScroll)).isFalse();

                // 3. Target scrollIntoViewIfNeeded -> idempotent
                TestStep intoViewScroll = new TestStep("s3", "Target Scroll", ActionType.SCROLL_PAGE, "obj-btn", Map.of("scrollIntoView", true));
                assertThat(stepExecutor.isNonIdempotent(intoViewScroll)).isFalse();
        }

        @Test
        void testSetText_modeSpecificIdempotency() {
                // 1. Standard fill() overwrite -> idempotent
                TestStep standardFill = new TestStep("s1", "Fill Text", ActionType.SET_TEXT, "obj-btn", Map.of("text", "admin"));
                assertThat(stepExecutor.isNonIdempotent(standardFill)).isFalse();

                // 2. append: true -> non-idempotent (cumulative)
                TestStep appendText = new TestStep("s2", "Append Text", ActionType.SET_TEXT, "obj-btn", Map.of("text", "admin", "append", true));
                assertThat(stepExecutor.isNonIdempotent(appendText)).isTrue();

                // 3. typingDelayMs > 0 (sequential keystrokes) -> non-idempotent (event emission)
                TestStep typingText = new TestStep("s3", "Type Sequentially", ActionType.SET_TEXT, "obj-btn", Map.of("text", "admin", "typingDelayMs", 50));
                assertThat(stepExecutor.isNonIdempotent(typingText)).isTrue();
        }

        @Test
        void testAdvancedElements_parameterSpecificIdempotency() {
                // 1. Contenteditable: REPLACE/CLEAR without delay -> idempotent
                TestStep ceReplace = new TestStep("ce1", "CE Replace", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "REPLACE", "text", "new"));
                assertThat(stepExecutor.isNonIdempotent(ceReplace)).isFalse();

                TestStep ceClear = new TestStep("ce2", "CE Clear", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "CLEAR"));
                assertThat(stepExecutor.isNonIdempotent(ceClear)).isFalse();

                // Contenteditable: APPEND, PREPEND, INSERT_HTML, or typingDelay -> non-idempotent
                TestStep ceAppend = new TestStep("ce3", "CE Append", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "APPEND", "text", "more"));
                assertThat(stepExecutor.isNonIdempotent(ceAppend)).isTrue();

                TestStep cePrepend = new TestStep("ce4", "CE Prepend", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "PREPEND", "text", "prefix"));
                assertThat(stepExecutor.isNonIdempotent(cePrepend)).isTrue();

                TestStep ceInsertHtml = new TestStep("ce5", "CE Insert HTML", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "INSERT_HTML", "html", "<b>tag</b>"));
                assertThat(stepExecutor.isNonIdempotent(ceInsertHtml)).isTrue();

                TestStep ceTyping = new TestStep("ce6", "CE Typing", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-1", Map.of("mode", "REPLACE", "text", "new", "typingDelayMs", 50));
                assertThat(stepExecutor.isNonIdempotent(ceTyping)).isTrue();

                // 2. Combobox: SINGLE / CLEAR_ALL / MULTI without preserveExisting -> idempotent
                TestStep cbSingle = new TestStep("cb1", "CB Single", ActionType.SELECT_COMBOBOX_OPTION, "obj-1", Map.of("selectionMode", "SINGLE", "optionText", "Option A"));
                assertThat(stepExecutor.isNonIdempotent(cbSingle)).isFalse();

                TestStep cbMultiClean = new TestStep("cb2", "CB Multi Fresh", ActionType.SELECT_COMBOBOX_OPTION, "obj-1", Map.of("selectionMode", "MULTI", "optionValues", List.of("A", "B"), "preserveExisting", false));
                assertThat(stepExecutor.isNonIdempotent(cbMultiClean)).isFalse();

                TestStep cbClear = new TestStep("cb3", "CB Clear", ActionType.SELECT_COMBOBOX_OPTION, "obj-1", Map.of("selectionMode", "CLEAR_ALL"));
                assertThat(stepExecutor.isNonIdempotent(cbClear)).isFalse();

                // Combobox: MULTI with preserveExisting: true -> non-idempotent
                TestStep cbMultiPreserve = new TestStep("cb4", "CB Multi Append", ActionType.SELECT_COMBOBOX_OPTION, "obj-1", Map.of("selectionMode", "MULTI", "optionValues", List.of("C"), "preserveExisting", true));
                assertThat(stepExecutor.isNonIdempotent(cbMultiPreserve)).isTrue();

                // 3. Slider: absolute -> idempotent; relative -> non-idempotent
                TestStep sliderAbs = new TestStep("sl1", "Slider Absolute", ActionType.SET_SLIDER_VALUE, "obj-1", Map.of("value", 45.0));
                assertThat(stepExecutor.isNonIdempotent(sliderAbs)).isFalse();

                TestStep sliderRel = new TestStep("sl2", "Slider Relative", ActionType.SET_SLIDER_VALUE, "obj-1", Map.of("value", 10.0, "relative", true));
                assertThat(stepExecutor.isNonIdempotent(sliderRel)).isTrue();

                // 4. Table cell: SET_VALUE -> idempotent; CLICK/DOUBLE_CLICK -> non-idempotent
                TestStep tableSet = new TestStep("tc1", "Table Set", ActionType.INTERACT_TABLE_CELL, "obj-1", Map.of("operation", "SET_VALUE", "rowIndex", 1, "columnIndex", 2, "cellValue", "Hello"));
                assertThat(stepExecutor.isNonIdempotent(tableSet)).isFalse();

                TestStep tableClick = new TestStep("tc2", "Table Click", ActionType.INTERACT_TABLE_CELL, "obj-1", Map.of("operation", "CLICK", "rowIndex", 1, "columnIndex", 2));
                assertThat(stepExecutor.isNonIdempotent(tableClick)).isTrue();
        }
}
