package com.openautomate.service.execution.healing;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.ResolutionOutcome;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ResolvedLocator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Real Chromium end-to-end verification of Phase 5C SelfHealingEngine across 20 scenarios,
 * action-risk gating, proposal publisher contracts, and performance benchmarks.
 */
class SelfHealingEngineBrowserTest {

    private static Playwright playwright;
    private static Browser browser;

    private BrowserContext context;
    private Page page;
    private final PlaywrightDomNodeExtractor nodeExtractor = new PlaywrightDomNodeExtractor();
    private final PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();

    @BeforeAll
    static void launchBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @BeforeEach
    void createPage() {
        context = browser.newContext();
        page = context.newPage();
    }

    @AfterEach
    void closePage() {
        if (context != null) context.close();
    }

    @Test
    void scenario01_normalResolutionSkipsHealing() {
        page.setContent("<button id='btn-ok' data-testid='submit-btn'>Submit</button>");
        TestObject obj = testObject("obj-1", "Submit",
                loc(1, LocatorStrategy.TEST_ID, "submit-btn"),
                loc(2, LocatorStrategy.CSS, "#btn-ok"));

        ResolvedLocator resolved = resolver.resolve(page, new BrowserSessionContext(page), obj, true, 1000, 1L);
        assertEquals(ResolutionOutcome.NORMAL_RESOLUTION, resolved.getResolutionOutcome());
        assertEquals(LocatorStrategy.TEST_ID, resolved.getMatchedLocator().getStrategy());
    }

    @Test
    void scenario02_savedLocatorFallbackDoesNotClassifyAsHealed() {
        page.setContent("<button id='btn-ok'>Submit</button>");
        TestObject obj = testObject("obj-2", "Submit",
                loc(1, LocatorStrategy.TEST_ID, "missing-testid"),
                loc(2, LocatorStrategy.CSS, "#btn-ok"));

        ResolvedLocator resolved = resolver.resolve(page, new BrowserSessionContext(page), obj, true, 1000, 1L);
        assertEquals(ResolutionOutcome.SAVED_LOCATOR_FALLBACK, resolved.getResolutionOutcome());
        assertEquals(LocatorStrategy.CSS, resolved.getMatchedLocator().getStrategy());
    }

    @Test
    void scenario03_healedResolutionWhenSavedLocatorsFail() {
        page.setContent("<form id='checkout'><button id='old-id' data-testid='continue-submit' class='btn primary'>Continue Order</button></form>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#old-id"), "obj-3", 0, List.of()).fingerprint();

        // Mutate DOM so old locators fail, but semantics/identity/structure remain strong
        page.setContent("<main><form id='checkout'><div class='actions'><button id='new-id' data-testid='continue-submit' class='btn primary'>Continue Order</button></div></form></main>");
        TestObject obj = testObject("obj-3", "Continue", loc(1, LocatorStrategy.CSS, "#old-id"));

        List<HealingProposalPublisher.ProposedHealingRecord> published = new ArrayList<>();
        SelfHealingEngine engine = new SelfHealingEngine(rec -> {
            published.add(rec);
            return new HealingProposalPublisher.PublishResult(true, UUID.randomUUID(), "PENDING", null);
        });

        assertThrows(LocatorResolutionException.class,
                () -> resolver.resolve(page, new BrowserSessionContext(page), obj, true, 300, 1L));

        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(obj, ref, ActionType.CLICK));
        assertTrue(outcome.healed(), "Expected healed=true, rejection=" + outcome.diagnostic().rejectionReason());
        assertTrue(outcome.autoExecuteAllowed());
        assertEquals(ResolutionOutcome.HEALED_RESOLUTION, outcome.resolvedLocator().getResolutionOutcome());
        assertEquals(1, published.size());
        assertEquals("MEDIUM", published.get(0).actionRisk());
        assertEquals("Continue Order", outcome.resolvedLocator().getLocator().innerText().trim());
    }

    @Test
    void scenario04_missingElementFailsSafely() {
        page.setContent("<button id='target'>Save Profile</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#target"), "obj-4", 0, List.of()).fingerprint();

        page.setContent("<div><p>Empty page</p></div>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-4", "Save", loc(1, LocatorStrategy.CSS, "#target")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertFalse(outcome.autoExecuteAllowed());
        assertNotNull(outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario05_ambiguousCandidatesRejected() {
        page.setContent("<button id='b1' class='btn'>Save</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#b1"), "obj-5", 0, List.of()).fingerprint();

        page.setContent("<div><button class='btn'>Save</button><button class='btn'>Save</button></div>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-5", "Save", loc(1, LocatorStrategy.CSS, "#b1")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("AMBIGUOUS_CANDIDATE_MARGIN_BELOW_0_12", outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario06_marginViolationRejected() {
        page.setContent("<button id='orig' name='actionBtn' class='btn'>Proceed</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-6", 0, List.of()).fingerprint();

        page.setContent("<section><button name='actionBtn' class='btn'>Proceed</button></section><section><button name='actionBtn' class='btn'>Proceed Now</button></section>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-6", "Proceed", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("AMBIGUOUS_CANDIDATE_MARGIN_BELOW_0_12", outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario07_conflictingTestIdRejected() {
        page.setContent("<button id='orig' data-testid='checkout-btn'>Next</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-7", 0, List.of()).fingerprint();

        page.setContent("<button id='other' data-testid='different-btn'>Next</button>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-7", "Next", loc(1, LocatorStrategy.TEST_ID, "checkout-btn")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("CONFLICTING_EXPLICIT_IDENTITY"));
    }

    @Test
    void scenario08_incompatibleElementTypeRejected() {
        page.setContent("<input id='orig' type='text' placeholder='Username' />");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-8", 0, List.of()).fingerprint();

        page.setContent("<input id='moved' type='checkbox' aria-label='Username' />");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-8", "User", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.SET_TEXT));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("INCOMPATIBLE_ELEMENT_TYPE"));
    }

    @Test
    void scenario09_hiddenElementRejected() {
        page.setContent("<button id='orig' data-testid='save-btn'>Save</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-9", 0, List.of()).fingerprint();

        page.setContent("<button id='moved' data-testid='save-btn' style='display:none'>Save</button>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-9", "Save", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("CANDIDATE_NOT_VISIBLE"));
    }

    @Test
    void scenario10_disabledElementRejected() {
        page.setContent("<button id='orig' data-testid='save-btn'>Save</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-10", 0, List.of()).fingerprint();

        page.setContent("<button id='moved' data-testid='save-btn' disabled>Save</button>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-10", "Save", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("CANDIDATE_DISABLED"));
    }

    @Test
    void scenario11_detachedBeforePreActionRevalidationRejected() {
        page.setContent("<button id='orig' data-testid='save-btn'>Save</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-11", 0, List.of()).fingerprint();

        page.setContent("<button id='moved' data-testid='save-btn'>Save</button>");
        SelfHealingEngine engine = new SelfHealingEngine(rec -> {
            // Simulate DOM detachment right before pre-action revalidation!
            page.evaluate("() => { const el = document.getElementById('moved'); if (el) el.remove(); }");
            return new HealingProposalPublisher.PublishResult(true, UUID.randomUUID(), "PENDING", null);
        });
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-11", "Save", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("PRE_ACTION_REVALIDATION_FAILED", outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario12_mutatedBeforePreActionRevalidationRejected() {
        page.setContent("<button id='orig' data-testid='save-btn'>Save</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-12", 0, List.of()).fingerprint();

        page.setContent("<button id='moved' data-testid='save-btn'>Save</button>");
        SelfHealingEngine engine = new SelfHealingEngine(rec -> {
            // Simulate attribute mutation right before pre-action revalidation!
            page.evaluate("() => { const el = document.getElementById('moved'); if (el) el.setAttribute('data-testid', 'hijacked-btn'); }");
            return new HealingProposalPublisher.PublishResult(true, UUID.randomUUID(), "PENDING", null);
        });
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-12", "Save", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("PRE_ACTION_REVALIDATION_FAILED", outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario13_wrongFrameContextRejected() {
        page.setContent("<button id='orig' data-testid='frame-btn'>Apply</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-13", 0, List.of()).fingerprint();

        page.setContent("<iframe id='f1' srcdoc=\"<button id='moved' data-testid='frame-btn'>Apply</button>\"></iframe>");
        page.waitForFunction("() => document.getElementById('f1').contentDocument && document.getElementById('f1').contentDocument.getElementById('moved')");

        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-13", "Apply", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("FRAME_CONTEXT_MISMATCH"));
    }

    @Test
    void scenario14_wrongShadowRootContextRejected() {
        page.setContent("<button id='orig' data-testid='sh-btn'>Apply</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-14", 0, List.of()).fingerprint();

        page.setContent("<div id='host'></div><script>const sr = document.getElementById('host').attachShadow({mode:'open'}); sr.innerHTML = \"<button id='moved' data-testid='sh-btn'>Apply</button>\";</script>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-14", "Apply", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertTrue(outcome.diagnostic().rejectionReason().contains("SHADOW_CONTEXT_MISMATCH"));
    }

    @Test
    void scenario15_openShadowDomHealed() {
        page.setContent("<div id='host'></div><script>(() => { const sr = document.getElementById('host').attachShadow({mode:'open'}); sr.innerHTML = \"<button id='orig' data-testid='sh-save' class='btn'>Save Item</button>\"; })();</script>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#host #orig"), "obj-15", 0, List.of()).fingerprint();

        page.setContent("<div id='host'></div><script>(() => { const sr = document.getElementById('host').attachShadow({mode:'open'}); sr.innerHTML = \"<div class='wrap'><button id='moved' data-testid='sh-save' class='btn'>Save Item</button></div>\"; })();</script>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-15", "Save", loc(1, LocatorStrategy.CSS, "#host #orig")), ref, ActionType.CLICK));

        assertTrue(outcome.healed(), "Expected open Shadow DOM heal, got: " + outcome.diagnostic().rejectionReason());
        assertTrue(outcome.autoExecuteAllowed());
        assertEquals(ResolutionOutcome.HEALED_RESOLUTION, outcome.resolvedLocator().getResolutionOutcome());
    }

    @Test
    void scenario16_closedShadowDomFailsSafely() {
        page.setContent("<button id='orig' data-testid='closed-btn'>Secret</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-16", 0, List.of()).fingerprint();

        page.setContent("<div id='closed-host'></div><script>const sr = document.getElementById('closed-host').attachShadow({mode:'closed'}); sr.innerHTML = \"<button id='moved' data-testid='closed-btn'>Secret</button>\";</script>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-16", "Secret", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertNotNull(outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario17_nestedIframeHealed() {
        String innerDoc = "<button id='orig' data-testid='nested-btn' class='btn'>Confirm</button>";
        String midDoc = "<iframe id='inner-f' srcdoc=\"" + innerDoc.replace("\"", "&quot;") + "\"></iframe>";
        page.setContent("<iframe id='outer-f' srcdoc=\"" + midDoc.replace("\"", "&quot;") + "\"></iframe>");
        page.waitForFunction("() => { const o = document.getElementById('outer-f'); const i = o && o.contentDocument && o.contentDocument.getElementById('inner-f'); return i && i.contentDocument && i.contentDocument.getElementById('orig'); }");

        ElementFingerprint ref = nodeExtractor.extract(
                page.frameLocator("#outer-f").frameLocator("#inner-f").locator("#orig"),
                "obj-17", 2, List.of(Map.of("id", "outer-f"), Map.of("id", "inner-f"))
        ).fingerprint();

        String innerDocMoved = "<section><button id='moved' data-testid='nested-btn' class='btn'>Confirm</button></section>";
        String midDocMoved = "<iframe id='inner-f' srcdoc=\"" + innerDocMoved.replace("\"", "&quot;") + "\"></iframe>";
        page.setContent("<iframe id='outer-f' srcdoc=\"" + midDocMoved.replace("\"", "&quot;") + "\"></iframe>");
        page.waitForFunction("() => { const o = document.getElementById('outer-f'); const i = o && o.contentDocument && o.contentDocument.getElementById('inner-f'); return i && i.contentDocument && i.contentDocument.getElementById('moved'); }");

        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-17", "Confirm", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertTrue(outcome.healed(), "Expected nested iframe heal, got: " + outcome.diagnostic().rejectionReason());
        assertEquals(2, outcome.resolvedLocator().getFrameLevel());
        assertEquals(ResolutionOutcome.HEALED_RESOLUTION, outcome.resolvedLocator().getResolutionOutcome());
    }

    @Test
    void scenario18_nestedOpenShadowDomHealed() {
        page.setContent("<div id='outer'></div><script>(() => {"
                + "const s1 = document.getElementById('outer').attachShadow({mode:'open'});"
                + "s1.innerHTML = \"<div id='inner'></div>\";"
                + "const s2 = s1.getElementById('inner').attachShadow({mode:'open'});"
                + "s2.innerHTML = \"<button id='orig' data-testid='deep-btn'>Deep Action</button>\";"
                + "})();</script>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#outer #inner #orig"), "obj-18", 0, List.of()).fingerprint();

        page.setContent("<div id='outer'></div><script>(() => {"
                + "const s1 = document.getElementById('outer').attachShadow({mode:'open'});"
                + "s1.innerHTML = \"<div id='inner'></div>\";"
                + "const s2 = s1.getElementById('inner').attachShadow({mode:'open'});"
                + "s2.innerHTML = \"<div><button id='moved' data-testid='deep-btn'>Deep Action</button></div>\";"
                + "})();</script>");

        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-18", "Deep", loc(1, LocatorStrategy.CSS, "#outer #inner #orig")), ref, ActionType.CLICK));

        assertTrue(outcome.healed(), "Expected nested open Shadow DOM heal, got: " + outcome.diagnostic().rejectionReason());
        assertEquals(ResolutionOutcome.HEALED_RESOLUTION, outcome.resolvedLocator().getResolutionOutcome());
    }

    @Test
    void scenario19_staleFingerprintRejected() {
        page.setContent("<button id='orig' data-testid='save-btn'>Save</button>");
        ElementFingerprint fresh = nodeExtractor.extract(page.locator("#orig"), "obj-19", 0, List.of()).fingerprint();
        ElementFingerprint stale = new ElementFingerprint(
                fresh.fingerprintVersion(), fresh.objectId(),
                Instant.now().minus(120, ChronoUnit.DAYS).toString(),
                fresh.tagName(), fresh.inputType(), fresh.identity(), fresh.semantic(),
                fresh.structural(), fresh.state(), fresh.frameContext(), fresh.shadowContext(),
                fresh.truncated(), fresh.truncationReason()
        );

        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-19", "Save", loc(1, LocatorStrategy.CSS, "#orig")), stale, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("STALE_REFERENCE_FINGERPRINT", outcome.diagnostic().rejectionReason());
    }

    @Test
    void scenario20_missingFingerprintRejected() {
        page.setContent("<button id='orig'>Save</button>");
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-20", "Save", loc(1, LocatorStrategy.CSS, "#orig")), null, ActionType.CLICK));

        assertFalse(outcome.healed());
        assertEquals("REFERENCE_FINGERPRINT_MISSING", outcome.diagnostic().rejectionReason());
    }

    @Test
    void highRiskActionPublishesProposalButNeverAutoExecutes() {
        page.setContent("<button id='orig' data-testid='del-btn'>Delete Account</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-hr", 0, List.of()).fingerprint();

        page.setContent("<div><button id='moved' data-testid='del-btn'>Delete Account</button></div>");
        List<HealingProposalPublisher.ProposedHealingRecord> published = new ArrayList<>();
        SelfHealingEngine engine = new SelfHealingEngine(rec -> {
            published.add(rec);
            return new HealingProposalPublisher.PublishResult(true, UUID.randomUUID(), "PENDING", null);
        });

        SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, ctx(testObject("obj-hr", "Delete", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.CLICK));

        assertFalse(outcome.healed(), "HIGH risk action must never auto-execute");
        assertFalse(outcome.autoExecuteAllowed());
        assertEquals("HIGH", outcome.diagnostic().actionRisk());
        assertEquals("HIGH_RISK_ACTION_REQUIRES_APPROVAL", outcome.diagnostic().rejectionReason());
        assertEquals(1, published.size(), "Proposal must still be created for human approval");
    }

    @Test
    void unknownOrNullActionNeverAutoExecutesRegardlessOfConfidence() {
        page.setContent("<button id='orig' data-testid='safe-btn' class='btn'>Continue</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "obj-unk", 0, List.of()).fingerprint();

        page.setContent("<div><button id='moved' data-testid='safe-btn' class='btn'>Continue</button></div>");
        List<HealingProposalPublisher.ProposedHealingRecord> published = new ArrayList<>();
        SelfHealingEngine engine = new SelfHealingEngine(rec -> {
            published.add(rec);
            return new HealingProposalPublisher.PublishResult(true, UUID.randomUUID(), "PENDING", null);
        });

        // Both null and high-impact UPLOAD_FILE must classify as HIGH and never auto-execute
        SelfHealingEngine.HealingOutcome nullOutcome = engine.attemptHeal(
                page, ctx(testObject("obj-unk", "Continue", loc(1, LocatorStrategy.CSS, "#orig")), ref, null));
        assertFalse(nullOutcome.healed());
        assertFalse(nullOutcome.autoExecuteAllowed());
        assertEquals("HIGH", nullOutcome.diagnostic().actionRisk());
        assertEquals("HIGH_RISK_ACTION_REQUIRES_APPROVAL", nullOutcome.diagnostic().rejectionReason());

        SelfHealingEngine.HealingOutcome uploadOutcome = engine.attemptHeal(
                page, ctx(testObject("obj-unk", "Continue", loc(1, LocatorStrategy.CSS, "#orig")), ref, ActionType.UPLOAD_FILE));
        assertFalse(uploadOutcome.healed());
        assertFalse(uploadOutcome.autoExecuteAllowed());
        assertEquals("HIGH", uploadOutcome.diagnostic().actionRisk());
        assertEquals("HIGH_RISK_ACTION_REQUIRES_APPROVAL", uploadOutcome.diagnostic().rejectionReason());
        assertEquals(2, published.size());
    }

    @Test
    void stepExecutorActionBoundaryRevalidationBlocksMutatedCandidate() {
        page.setContent("<form id='checkout'><button id='old-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked = true'>Continue Order</button></form>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#old-id"), "obj-step-1", 0, List.of()).fingerprint();

        page.setContent("<main><form id='checkout'><div class='actions'><button id='new-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked = true'>Continue Order</button></div></form></main>");
        TestObject obj = testObject("obj-step-1", "Continue", loc(1, LocatorStrategy.CSS, "#old-id"));

        com.openautomate.service.execution.StepExecutor stepExecutor = createTestStepExecutor();
        stepExecutor.setSelfHealingEngine(new SelfHealingEngine(HealingProposalPublisher.noOp()));
        stepExecutor.setReferenceFingerprintLookup(id -> "obj-step-1".equals(id) ? ref : null);

        // Mutate DOM AFTER SelfHealingEngine returns ResolvedLocator and BEFORE Playwright click dispatch
        stepExecutor.setHealedActionBoundaryHook(() ->
                page.evaluate("() => { const el = document.getElementById('new-id'); if (el) el.setAttribute('data-testid', 'replaced-target'); }"));

        com.openautomate.model.TestStep step = new com.openautomate.model.TestStep();
        step.setId("step-boundary");
        step.setName("Click Continue");
        step.setAction(ActionType.CLICK);
        step.setObjectId("obj-step-1");

        com.openautomate.model.execution.StepExecutionResult res = stepExecutor.executeStep(
                new BrowserSessionContext(page), "proj-1", step, 1, 500, id -> obj, null);

        assertEquals(com.openautomate.model.execution.StepExecutionStatus.FAILED, res.getStatus());
        assertNotNull(res.getFailureDetails());
        assertTrue(res.getFailureDetails().getTechnicalDetails() != null
                        && res.getFailureDetails().getTechnicalDetails().contains("action-boundary revalidation"),
                "Expected action-boundary revalidation message, got: " + res.getFailureDetails().getTechnicalDetails());
        assertNotEquals(Boolean.TRUE, page.evaluate("() => window.__clicked === true"),
                "Playwright CLICK action must NOT execute when action-boundary revalidation fails");
    }

    @Test
    void stepExecutorNormalAndHealedEndToEnd() {
        page.setContent("<form id='checkout'><button id='old-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked = true'>Continue Order</button></form>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#old-id"), "obj-step-2", 0, List.of()).fingerprint();

        page.setContent("<main><form id='checkout'><div class='actions'><button id='new-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked = true'>Continue Order</button></div></form></main>");
        TestObject obj = testObject("obj-step-2", "Continue", loc(1, LocatorStrategy.CSS, "#old-id"));

        com.openautomate.service.execution.StepExecutor stepExecutor = createTestStepExecutor();
        stepExecutor.setSelfHealingEngine(new SelfHealingEngine(HealingProposalPublisher.noOp()));
        stepExecutor.setReferenceFingerprintLookup(id -> "obj-step-2".equals(id) ? ref : null);

        com.openautomate.model.TestStep step = new com.openautomate.model.TestStep();
        step.setId("step-heal-ok");
        step.setName("Click Continue");
        step.setAction(ActionType.CLICK);
        step.setObjectId("obj-step-2");

        com.openautomate.model.execution.StepExecutionResult res = stepExecutor.executeStep(
                new BrowserSessionContext(page), "proj-1", step, 1, 500, id -> obj, null);

        assertEquals(com.openautomate.model.execution.StepExecutionStatus.PASSED, res.getStatus(),
                "Expected PASSED, got error: " + res.getErrorMessage());
        assertEquals(ResolutionOutcome.HEALED_RESOLUTION, res.getResolutionOutcome());
        assertEquals(Boolean.TRUE, page.evaluate("() => window.__clicked === true"));
    }

    private com.openautomate.service.execution.StepExecutor createTestStepExecutor() {
        com.openautomate.service.execution.NetworkSafetyValidator validator =
                new com.openautomate.service.execution.NetworkSafetyValidator(true);
        return new com.openautomate.service.execution.StepExecutor(
                resolver,
                validator,
                new com.openautomate.service.execution.ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(
                        new com.openautomate.service.execution.wait.WaitConditionEvaluator(), resolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(resolver),
                new com.openautomate.service.execution.advanced.AdvancedElementDispatcher(resolver),
                new com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(
                        new com.openautomate.service.data.VariableInterpolator())
        );
    }

    @Test
    void realChromiumPerformanceBenchmark() {
        final int warmups = 2;
        final int iterations = 10;

        // 1. Normal resolution benchmark
        page.setContent("<button id='b1' data-testid='fast-btn'>Run</button>");
        TestObject normalObj = testObject("bench-n", "Run", loc(1, LocatorStrategy.TEST_ID, "fast-btn"));
        long[] normalTimes = measure(warmups, iterations, () ->
                resolver.resolve(page, new BrowserSessionContext(page), normalObj, true, 500, 1L));

        // 2. Saved fallback benchmark
        TestObject fbObj = testObject("bench-fb", "Run",
                loc(1, LocatorStrategy.CSS, "#nonexistent-fast"),
                loc(2, LocatorStrategy.TEST_ID, "fast-btn"));
        long[] fbTimes = measure(warmups, iterations, () ->
                resolver.resolve(page, new BrowserSessionContext(page), fbObj, true, 150, 1L));

        // 3. Small DOM healing (~30 elements)
        ElementFingerprint smallRef = setupDomAndRef(30, false);
        SelfHealingEngine engine = new SelfHealingEngine(HealingProposalPublisher.noOp());
        long[] smallHealTimes = measure(warmups, iterations, () ->
                assertTrue(engine.attemptHeal(page, ctx(testObject("b-s", "T", loc(1, LocatorStrategy.CSS, "#orig")), smallRef, ActionType.CLICK)).healed()));

        // 4. Medium DOM healing (~250 elements)
        ElementFingerprint medRef = setupDomAndRef(250, false);
        long[] medHealTimes = measure(warmups, iterations, () ->
                assertTrue(engine.attemptHeal(page, ctx(testObject("b-m", "T", loc(1, LocatorStrategy.CSS, "#orig")), medRef, ActionType.CLICK)).healed()));

        // 5. Large DOM healing (~1200 elements)
        ElementFingerprint largeRef = setupDomAndRef(1200, false);
        long[] largeHealTimes = measure(warmups, iterations, () ->
                assertTrue(engine.attemptHeal(page, ctx(testObject("b-l", "T", loc(1, LocatorStrategy.CSS, "#orig")), largeRef, ActionType.CLICK)).healed()));

        // 6. Open Shadow DOM healing
        page.setContent("<div id='host'></div><script>(() => { const sr = document.getElementById('host').attachShadow({mode:'open'}); sr.innerHTML = \"<button id='orig' data-testid='sh-bench'>Go</button>\"; })();</script>");
        ElementFingerprint shRef = nodeExtractor.extract(page.locator("#host #orig"), "b-sh", 0, List.of()).fingerprint();
        page.setContent("<div id='host'></div><script>(() => { const sr = document.getElementById('host').attachShadow({mode:'open'}); sr.innerHTML = \"<div><button id='moved' data-testid='sh-bench'>Go</button></div>\"; })();</script>");
        long[] shadowTimes = measure(warmups, iterations, () ->
                assertTrue(engine.attemptHeal(page, ctx(testObject("b-sh", "T", loc(1, LocatorStrategy.CSS, "#orig")), shRef, ActionType.CLICK)).healed()));

        System.out.printf("PHASE5C_BENCHMARK normal_ms(med=%d,p95=%d) fallback_ms(med=%d,p95=%d) small_heal_ms(med=%d,p95=%d) medium_heal_ms(med=%d,p95=%d) large_heal_ms(med=%d,p95=%d) shadow_heal_ms(med=%d,p95=%d)%n",
                median(normalTimes), p95(normalTimes),
                median(fbTimes), p95(fbTimes),
                median(smallHealTimes), p95(smallHealTimes),
                median(medHealTimes), p95(medHealTimes),
                median(largeHealTimes), p95(largeHealTimes),
                median(shadowTimes), p95(shadowTimes));

        assertTrue(median(normalTimes) < 250, "Normal resolution median must stay low");
    }

    private ElementFingerprint setupDomAndRef(int count, boolean unused) {
        page.setContent("<button id='orig' data-testid='target-btn' class='btn primary'>Submit Form</button>");
        ElementFingerprint ref = nodeExtractor.extract(page.locator("#orig"), "bench-dom", 0, List.of()).fingerprint();

        StringBuilder sb = new StringBuilder("<div>");
        for (int i = 0; i < count - 1; i++) {
            sb.append("<span class='item'>Row ").append(i).append("</span>");
        }
        sb.append("<button id='moved' data-testid='target-btn' class='btn primary'>Submit Form</button></div>");
        page.setContent(sb.toString());
        return ref;
    }

    private static long[] measure(int warmups, int iterations, Runnable r) {
        for (int i = 0; i < warmups; i++) r.run();
        long[] times = new long[iterations];
        for (int i = 0; i < iterations; i++) {
            long t0 = System.nanoTime();
            r.run();
            times[i] = (System.nanoTime() - t0) / 1_000_000L;
        }
        return times;
    }

    private static long median(long[] arr) {
        List<Long> sorted = new ArrayList<>(arr.length);
        for (long v : arr) sorted.add(v);
        Collections.sort(sorted);
        return sorted.get(sorted.size() / 2);
    }

    private static long p95(long[] arr) {
        List<Long> sorted = new ArrayList<>(arr.length);
        for (long v : arr) sorted.add(v);
        Collections.sort(sorted);
        int idx = Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * 0.95) - 1);
        return sorted.get(Math.max(0, idx));
    }

    private static SelfHealingEngine.HealingContext ctx(TestObject obj, ElementFingerprint ref, ActionType actionType) {
        return new SelfHealingEngine.HealingContext(
                obj, ref, UUID.randomUUID(), actionType, "tc-1", "step-1", "exec-1", "rev-1"
        );
    }

    private static TestObject testObject(String id, String name, TestObjectLocator... locs) {
        TestObject obj = new TestObject();
        obj.setId(id);
        obj.setName(name);
        obj.setLocators(List.of(locs));
        return obj;
    }

    private static TestObjectLocator loc(int priority, LocatorStrategy strategy, String value) {
        TestObjectLocator l = new TestObjectLocator();
        l.setPriority(priority);
        l.setStrategy(strategy);
        l.setValue(value);
        l.setEnabled(true);
        return l;
    }
}
