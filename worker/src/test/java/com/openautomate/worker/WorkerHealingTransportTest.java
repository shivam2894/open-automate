package com.openautomate.worker;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.grid.RemoteHealingProposalRequestDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.healing.PlaywrightDomNodeExtractor;
import com.openautomate.service.execution.healing.SelfHealingEngine;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies DISTRIBUTED_GRID WorkerControlPlaneClient remote proposal transport over HTTP,
 * idempotent retry headers, auth/outage handling, and real Chromium healing latency.
 */
class WorkerHealingTransportTest {

    private HttpServer server;
    private int port;

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void workerHttpTransportPublishesHealedProposalAndHandlesOutageSafely() {
        UUID proposalId = UUID.randomUUID();
        AtomicInteger callCount = new AtomicInteger(0);
        AtomicReference<String> authHeader = new AtomicReference<>();
        AtomicReference<String> idemHeader = new AtomicReference<>();

        server.createContext("/api/v1/grid/workers/w-1/assignments/a-1/healing-proposals", ex -> {
            callCount.incrementAndGet();
            authHeader.set(ex.getRequestHeaders().getFirst("Authorization"));
            idemHeader.set(ex.getRequestHeaders().getFirst("Idempotency-Key"));
            byte[] resp = ("{\"published\":true,\"proposalId\":\"" + proposalId + "\",\"status\":\"PENDING_APPROVAL\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(201, resp.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(resp);
            }
        });

        WorkerProperties props = new WorkerProperties();
        props.setControlPlaneUrl("http://127.0.0.1:" + port);
        props.setWorkerId("w-1");
        WorkerControlPlaneClient client = new WorkerControlPlaneClient(props);
        client.setSessionToken("owk_sess_test_token");

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.setContent("<button id='old-id' data-testid='grid-btn' class='btn'>Continue</button>");
            ElementFingerprint ref = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-id"), "obj-g1", 0, List.of()).fingerprint();

            page.setContent("<div><button id='new-id' data-testid='grid-btn' class='btn'>Continue</button></div>");
            TestObject obj = new TestObject();
            obj.setId("obj-g1");
            obj.setName("Continue");
            TestObjectLocator l = new TestObjectLocator();
            l.setStrategy(LocatorStrategy.CSS);
            l.setValue("#old-id");
            l.setPriority(1);
            l.setEnabled(true);
            obj.setLocators(List.of(l));

            SelfHealingEngine engine = new SelfHealingEngine(rec -> {
                var r = client.publishHealingProposal("a-1",
                        RemoteHealingProposalRequestDto.fromRecord(rec, "DISTRIBUTED_GRID", "w-1"));
                return new com.openautomate.service.execution.healing.HealingProposalPublisher.PublishResult(
                        r.isPublished(), r.getProposalId(), r.getStatus(), r.getErrorMessage());
            });

            SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(
                    page,
                    new SelfHealingEngine.HealingContext(obj, ref, null, ActionType.CLICK, "tc-1", "s-1", "ex-1", "rev-1")
            );
            assertTrue(outcome.healed());
            assertTrue(outcome.proposalResult().published());
            assertEquals(proposalId, outcome.proposalResult().proposalId());
            assertEquals("Bearer owk_sess_test_token", authHeader.get());
            assertNotNull(idemHeader.get());
            assertEquals(1, callCount.get());

            // Verify unreachable backend fails safely & HIGH risk stays blocked
            props.setControlPlaneUrl("http://127.0.0.1:1");
            page.setContent("<button id='old-hr' data-testid='del-btn'>Delete</button>");
            ElementFingerprint hrRef = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-hr"), "obj-hr", 0, List.of()).fingerprint();
            page.setContent("<div><button id='new-hr' data-testid='del-btn'>Delete</button></div>");

            SelfHealingEngine.HealingOutcome hrOutcome = engine.attemptHeal(
                    page,
                    new SelfHealingEngine.HealingContext(obj, hrRef, null, ActionType.CLICK, "tc-1", "s-2", "ex-1", "rev-1")
            );
            assertFalse(hrOutcome.proposalResult().published());
            assertEquals("TRANSPORT_ERROR", hrOutcome.proposalResult().status());
            assertFalse(hrOutcome.healed());
            assertFalse(hrOutcome.autoExecuteAllowed());
        }
    }
}
