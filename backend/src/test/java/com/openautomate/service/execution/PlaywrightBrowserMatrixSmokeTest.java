package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaywrightBrowserMatrixSmokeTest {

    @Test
    @DisplayName("Smoke Test: Playwright launches Chromium successfully")
    void testChromiumLaunch() {
        try (Playwright playwright = Playwright.create()) {
            BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
            try (Browser browser = playwright.chromium().launch(options);
                 BrowserContext context = browser.newContext();
                 Page page = context.newPage()) {
                page.navigate("data:text/html,<html><body><h1 id='title'>Hello Chromium</h1></body></html>");
                String content = page.textContent("#title");
                assertEquals("Hello Chromium", content);
                assertNotNull(browser.version());
            }
        }
    }

    @Test
    @DisplayName("Smoke Test: Playwright launches Firefox successfully")
    void testFirefoxLaunch() {
        try (Playwright playwright = Playwright.create()) {
            BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
            try (Browser browser = playwright.firefox().launch(options);
                 BrowserContext context = browser.newContext();
                 Page page = context.newPage()) {
                page.navigate("data:text/html,<html><body><h1 id='title'>Hello Firefox</h1></body></html>");
                String content = page.textContent("#title");
                assertEquals("Hello Firefox", content);
                assertNotNull(browser.version());
            }
        }
    }

    @Test
    @DisplayName("Smoke Test: Playwright launches WebKit successfully")
    void testWebKitLaunch() {
        try (Playwright playwright = Playwright.create()) {
            BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
            try (Browser browser = playwright.webkit().launch(options);
                 BrowserContext context = browser.newContext();
                 Page page = context.newPage()) {
                page.navigate("data:text/html,<html><body><h1 id='title'>Hello WebKit</h1></body></html>");
                String content = page.textContent("#title");
                assertEquals("Hello WebKit", content);
                assertNotNull(browser.version());
            }
        }
    }
}
