package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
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
import static org.junit.jupiter.api.Assertions.*;

class StepExecutorTest {

    private static HttpServer localServer;
    private static int localServerPort;
    private static Playwright playwright;
    private static Browser browser;
    private static StepExecutor stepExecutor;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServerPort = localServer.getAddress().getPort();

        localServer.createContext("/test", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>StepExecutor Test Page</title></head>
                    <body>
                        <h1 id="header">Welcome to OpenAutomate</h1>
                        <input id="username" type="text" placeholder="Enter username" />
                        <button id="submit-btn" onclick="document.getElementById('header').innerText = 'Submitted: ' + document.getElementById('username').value;">Submit</button>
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
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        stepExecutor = new StepExecutor(locatorResolver, validator);
    }

    @AfterAll
    static void tearDownAll() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
        if (localServer != null) localServer.stop(0);
    }

    @Test
    void testEndToEndStepExecutionFlow() {
        Page page = browser.newPage();
        try {
            String testUrl = "http://127.0.0.1:" + localServerPort + "/test";

            // In-memory test objects
            Map<String, TestObject> repo = new HashMap<>();

            // Header object
            TestObject headerObj = new TestObject("obj-header", "Page Header", List.of(
                    new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#header", 1, true, null)
            ));
            repo.put("obj-header", headerObj);

            // Username input with fallback locator (priority 1 fails, priority 2 succeeds)
            TestObject usernameObj = new TestObject("obj-user", "Username Input", List.of(
                    new TestObjectLocator("loc-fail", LocatorStrategy.CSS, "#non-existent-user-id", 1, true, null),
                    new TestObjectLocator("loc-pass", LocatorStrategy.CSS, "#username", 2, true, null)
            ));
            repo.put("obj-user", usernameObj);

            // Submit button
            TestObject submitObj = new TestObject("obj-btn", "Submit Button", List.of(
                    new TestObjectLocator("loc-btn", LocatorStrategy.CSS, "#submit-btn", 1, true, null)
            ));
            repo.put("obj-btn", submitObj);

            TestObjectResolver resolver = repo::get;

            // Step 1: OPEN_URL
            TestStep step1 = new TestStep("s1", "Navigate to Test Page", ActionType.OPEN_URL, null, Map.of("url", testUrl));
            StepExecutionResult r1 = stepExecutor.executeStep(page, "proj-1", step1, 1, 5000, resolver);
            assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Step 2: VERIFY_ELEMENT_VISIBLE on Header
            TestStep step2 = new TestStep("s2", "Verify Header Visible", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-header", Collections.emptyMap());
            StepExecutionResult r2 = stepExecutor.executeStep(page, "proj-1", step2, 2, 5000, resolver);
            assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Step 3: SET_TEXT with fallback locator
            TestStep step3 = new TestStep("s3", "Set Username", ActionType.SET_TEXT, "obj-user", Map.of("text", "admin-tester"));
            StepExecutionResult r3 = stepExecutor.executeStep(page, "proj-1", step3, 3, 5000, resolver);
            assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(r3.getMatchedLocatorValue()).isEqualTo("#username");

            // Step 4: CLICK submit button
            TestStep step4 = new TestStep("s4", "Click Submit", ActionType.CLICK, "obj-btn", Collections.emptyMap());
            StepExecutionResult r4 = stepExecutor.executeStep(page, "proj-1", step4, 4, 5000, resolver);
            assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Step 5: VERIFY_TEXT_EQUALS
            TestStep step5 = new TestStep("s5", "Verify Header Updated", ActionType.VERIFY_TEXT_EQUALS, "obj-header", Map.of("expectedText", "Submitted: admin-tester"));
            StepExecutionResult r5 = stepExecutor.executeStep(page, "proj-1", step5, 5, 5000, resolver);
            assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Step 6: Failed Assertion Test
            TestStep step6 = new TestStep("s6", "Verify Header Wrong Text", ActionType.VERIFY_TEXT_EQUALS, "obj-header", Map.of("expectedText", "Incorrect Text"));
            StepExecutionResult r6 = stepExecutor.executeStep(page, "proj-1", step6, 6, 5000, resolver);
            assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(r6.getErrorMessage()).contains("Expected exact text 'Incorrect Text'");
            assertThat(r6.getFailureDetails()).isNotNull();
            assertThat(r6.getFailureDetails().getErrorCategory()).isEqualTo("ASSERTION_FAILED");

        } finally {
            page.close();
        }
    }

    @Test
    void testUnsupportedActionFailsClearly() {
        Page page = browser.newPage();
        try {
            TestStep invalid = new TestStep("s-invalid", "Invalid Step", null, null, Collections.emptyMap());
            StepExecutionResult res = stepExecutor.executeStep(page, "proj-1", invalid, 1, 5000, id -> null);
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
            assertThat(res.getErrorMessage()).contains("Step action cannot be null");
        } finally {
            page.close();
        }
    }

    @Test
    void testMissingObjectInResolverFailsClearly() {
        Page page = browser.newPage();
        try {
            TestStep step = new TestStep("s-missing", "Click Missing", ActionType.CLICK, "obj-unknown", Collections.emptyMap());
            StepExecutionResult res = stepExecutor.executeStep(page, "proj-1", step, 1, 5000, id -> null);
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(res.getFailureDetails().getErrorCategory()).isEqualTo("LOCATOR_RESOLUTION_FAILED");
        } finally {
            page.close();
        }
    }
}

