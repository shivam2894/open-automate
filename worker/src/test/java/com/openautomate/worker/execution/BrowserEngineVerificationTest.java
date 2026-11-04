package com.openautomate.worker.execution;

import com.microsoft.playwright.*;
import com.openautomate.model.execution.BrowserEngine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrowserEngineVerificationTest {

    private static final String TEST_HTML = 
            "data:text/html,<!DOCTYPE html><html><body>" +
            "<h1 id='title'>OpenAutomate Grid</h1>" +
            "<button id='btn' onclick=\"document.getElementById('title').textContent='Clicked Successfully'\">Click Me</button>" +
            "</body></html>";

    @Test
    @DisplayName("Verify real headless Chromium execution and DOM interaction")
    void testChromiumExecution() {
        verifyBrowserEngine(BrowserEngine.CHROMIUM);
    }

    @Test
    @DisplayName("Verify real headless Firefox execution and DOM interaction")
    void testFirefoxExecution() {
        verifyBrowserEngine(BrowserEngine.FIREFOX);
    }

    @Test
    @DisplayName("Verify real headless WebKit execution and DOM interaction")
    void testWebKitExecution() {
        verifyBrowserEngine(BrowserEngine.WEBKIT);
    }

    private void verifyBrowserEngine(BrowserEngine engine) {
        try (Playwright playwright = Playwright.create()) {
            BrowserType browserType = engine.resolveBrowserType(playwright);
            try (Browser browser = browserType.launch(new BrowserType.LaunchOptions().setHeadless(true));
                 BrowserContext context = browser.newContext();
                 Page page = context.newPage()) {

                page.navigate(TEST_HTML);
                assertThat(page.textContent("#title")).isEqualTo("OpenAutomate Grid");

                page.click("#btn");
                assertThat(page.textContent("#title")).isEqualTo("Clicked Successfully");
            }
        }
    }
}

