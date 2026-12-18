package com.openautomate.localagent;

import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.grid.RemoteHealingProposalRequestDto;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.net.ControlPlaneException;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.healing.HealingProposalPublisher;
import com.openautomate.service.execution.healing.PlaywrightDomNodeExtractor;
import com.openautomate.service.execution.healing.SelfHealingEngine;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies PERSONAL_AGENT LocalAgentControlPlaneClient remote proposal transport over HTTP,
 * bearer token propagation, 403 authorization rejection handling, and real Chromium healing.
 */
class LocalAgentHealingTransportTest {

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
    void personalAgentHttpTransportPublishesHealedProposalAndRespects403Rejection() {
        UUID proposalId = UUID.randomUUID();
        AtomicReference<String> authHeader = new AtomicReference<>();

        server.createContext("/api/v1/local-agents/runtime/agent-1/assignments/a-1/healing-proposals", ex -> {
            authHeader.set(ex.getRequestHeaders().getFirst("Authorization"));
            byte[] resp = ("{\"published\":true,\"proposalId\":\"" + proposalId + "\",\"status\":\"PENDING_APPROVAL\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(201, resp.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(resp);
            }
        });

        server.createContext("/api/v1/local-agents/runtime/agent-1/assignments/a-403/healing-proposals", ex -> {
            byte[] resp = "{\"error\":\"Forbidden\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(403, resp.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(resp);
            }
        });

        LocalAgentProperties props = new LocalAgentProperties();
        props.setServerUrl("http://127.0.0.1:" + port);
        LocalAgentControlPlaneClient client = new LocalAgentControlPlaneClient(props, new ObjectMapper());

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.setContent("<button id='old-id' data-testid='pa-btn' class='btn'>Continue</button>");
            ElementFingerprint ref = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-id"), "obj-pa1", 0, List.of()).fingerprint();

            page.setContent("<div><button id='new-id' data-testid='pa-btn' class='btn'>Continue</button></div>");
            TestObject obj = new TestObject();
            obj.setId("obj-pa1");
            obj.setName("Continue");
            TestObjectLocator l = new TestObjectLocator();
            l.setStrategy(LocatorStrategy.CSS);
            l.setValue("#old-id");
            l.setPriority(1);
            l.setEnabled(true);
            obj.setLocators(List.of(l));

            SelfHealingEngine engine = new SelfHealingEngine(rec -> {
                var r = client.publishHealingProposal("agent-1", "inc-1", "owk_sess_pa_token", "a-1",
                        RemoteHealingProposalRequestDto.fromRecord(rec, "PERSONAL_AGENT", "agent-1"));
                return new HealingProposalPublisher.PublishResult(
                        r.isPublished(), r.getProposalId(), r.getStatus(), r.getErrorMessage());
            });

            SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(
                    page,
                    new SelfHealingEngine.HealingContext(obj, ref, null, ActionType.CLICK, "tc-1", "s-1", "ex-1", "rev-1")
            );
            assertTrue(outcome.healed());
            assertTrue(outcome.proposalResult().published());
            assertEquals(proposalId, outcome.proposalResult().proposalId());
            assertEquals("Bearer owk_sess_pa_token", authHeader.get());

            // Verify 403 rejection throws ControlPlaneException & is caught safely without bypassing HIGH-risk block
            assertThrows(ControlPlaneException.class, () -> client.publishHealingProposal(
                    "agent-1", "inc-1", "owk_sess_pa_token", "a-403",
                    new RemoteHealingProposalRequestDto()));
        }
    }
}
