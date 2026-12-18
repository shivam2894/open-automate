package com.openautomate.service.execution.healing;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.ResolutionOutcome;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.service.execution.ResolvedLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Shared Self-Healing Engine for execution-core (Phase 5C).
 * Invoked ONLY when all saved locator candidates fail during normal/fallback resolution.
 * Uses PlaywrightCandidateExtractor + HealeniumTreeAdapter + HealingSafetyGateEvaluator +
 * ActionRiskClassifier + HealingProposalPublisher + immediate pre-action revalidation.
 */
public class SelfHealingEngine {

    private static final Logger log = LoggerFactory.getLogger(SelfHealingEngine.class);
    public static final Duration DEFAULT_MAX_FINGERPRINT_AGE = Duration.ofDays(90);

    private final PlaywrightCandidateExtractor candidateExtractor;
    private final HealeniumTreeAdapter healeniumAdapter;
    private final HealingSafetyGateEvaluator safetyGateEvaluator;
    private final HealingProposalPublisher proposalPublisher;
    private final Duration maxFingerprintAge;

    public SelfHealingEngine(HealingProposalPublisher proposalPublisher) {
        this(
                new PlaywrightCandidateExtractor(),
                new HealeniumTreeAdapter(),
                new HealingSafetyGateEvaluator(),
                proposalPublisher != null ? proposalPublisher : HealingProposalPublisher.noOp(),
                DEFAULT_MAX_FINGERPRINT_AGE
        );
    }

    public SelfHealingEngine(
            PlaywrightCandidateExtractor candidateExtractor,
            HealeniumTreeAdapter healeniumAdapter,
            HealingSafetyGateEvaluator safetyGateEvaluator,
            HealingProposalPublisher proposalPublisher,
            Duration maxFingerprintAge
    ) {
        this.candidateExtractor = Objects.requireNonNull(candidateExtractor);
        this.healeniumAdapter = Objects.requireNonNull(healeniumAdapter);
        this.safetyGateEvaluator = Objects.requireNonNull(safetyGateEvaluator);
        this.proposalPublisher = proposalPublisher != null ? proposalPublisher : HealingProposalPublisher.noOp();
        this.maxFingerprintAge = maxFingerprintAge != null ? maxFingerprintAge : DEFAULT_MAX_FINGERPRINT_AGE;
    }

    public record HealingContext(
            TestObject testObject,
            ElementFingerprint referenceFingerprint,
            UUID referenceFingerprintId,
            ActionType actionType,
            String testCaseId,
            String stepId,
            String executionId,
            String objectRevision,
            int maxCandidates
    ) {
        public HealingContext(
                TestObject testObject,
                ElementFingerprint referenceFingerprint,
                UUID referenceFingerprintId,
                ActionType actionType,
                String testCaseId,
                String stepId,
                String executionId,
                String objectRevision
        ) {
            this(testObject, referenceFingerprint, referenceFingerprintId, actionType,
                    testCaseId, stepId, executionId, objectRevision, PlaywrightCandidateExtractor.DEFAULT_MAX_CANDIDATES);
        }
    }

    public record HealingDiagnostic(
            boolean attempted,
            boolean healed,
            boolean autoExecuteAllowed,
            String actionRisk,
            int candidatesEvaluated,
            int nodesInspected,
            boolean truncated,
            double bestConfidence,
            double runnerUpMargin,
            LocatorStrategy proposedStrategy,
            String proposedValue,
            UUID proposalId,
            String rejectionReason,
            long durationMs
    ) {}

    public record HealingOutcome(
            boolean healed,
            boolean autoExecuteAllowed,
            ResolvedLocator resolvedLocator,
            HealingDiagnostic diagnostic,
            HealingProposalPublisher.PublishResult proposalResult
    ) {}

    public HealingOutcome attemptHeal(Page page, HealingContext context) {
        long startNanos = System.nanoTime();
        if (context == null || context.referenceFingerprint() == null) {
            return failed(
                    ActionRiskClassifier.ActionRisk.HIGH,
                    0, 0, false, 0.0, 0.0, null, null, null,
                    "REFERENCE_FINGERPRINT_MISSING",
                    elapsedMs(startNanos)
            );
        }

        ElementFingerprint ref = context.referenceFingerprint();
        try {
            ref.validate();
        } catch (IllegalArgumentException ex) {
            return failed(
                    ActionRiskClassifier.ActionRisk.HIGH,
                    0, 0, false, 0.0, 0.0, null, null, null,
                    "INVALID_REFERENCE_FINGERPRINT",
                    elapsedMs(startNanos)
            );
        }

        if (isStale(ref.capturedAt())) {
            return failed(
                    ActionRiskClassifier.ActionRisk.HIGH,
                    0, 0, false, 0.0, 0.0, null, null, null,
                    "STALE_REFERENCE_FINGERPRINT",
                    elapsedMs(startNanos)
            );
        }

        ActionRiskClassifier.ActionRisk risk = ActionRiskClassifier.classify(context.actionType(), ref);
        PlaywrightCandidateExtractor.ExtractionOutput extracted =
                candidateExtractor.extractCandidates(page, ref, context.maxCandidates());

        if (extracted.candidates().isEmpty()) {
            return failed(
                    risk,
                    0, extracted.nodesInspected(), extracted.truncated(), 0.0, 0.0, null, null, null,
                    "NO_DOM_CANDIDATES_FOUND",
                    elapsedMs(startNanos)
            );
        }

        List<ElementFingerprint> candidateFingerprints = extracted.candidates().stream()
                .map(PlaywrightCandidateExtractor.ExtractedCandidate::fingerprint)
                .toList();

        Map<Integer, Double> healeniumScores = healeniumAdapter.scoreCandidatesWithHealenium(ref, candidateFingerprints);
        HealingSafetyGateEvaluator.GateDecision decision = safetyGateEvaluator.evaluate(
                ref,
                extracted.candidates(),
                healeniumScores,
                context.actionType(),
                risk
        );

        double bestConf = decision.selected() != null ? decision.selected().compositeConfidence() : 0.0;
        if (!decision.accepted() || decision.selected() == null) {
            return failed(
                    risk,
                    extracted.candidates().size(),
                    extracted.nodesInspected(),
                    extracted.truncated(),
                    bestConf,
                    decision.margin(),
                    decision.selected() != null ? decision.selected().candidate().proposedStrategy() : null,
                    decision.selected() != null ? decision.selected().candidate().proposedValue() : null,
                    null,
                    decision.rejectionReason(),
                    elapsedMs(startNanos)
            );
        }

        HealingSafetyGateEvaluator.ScoredCandidate winner = decision.selected();
        PlaywrightCandidateExtractor.ExtractedCandidate winnerCand = winner.candidate();

        TestObjectLocator primaryOriginal = firstOriginalLocator(context.testObject());
        LocatorStrategy origStrat = primaryOriginal != null && primaryOriginal.getStrategy() != null
                ? primaryOriginal.getStrategy()
                : LocatorStrategy.CSS;
        String origVal = primaryOriginal != null && primaryOriginal.getValue() != null
                ? primaryOriginal.getValue()
                : "<unknown>";

        Map<String, Object> evidence = HealingSafetyGateEvaluator.buildConfidenceEvidence(
                winner, decision.runnerUp(), decision.margin()
        );
        String idempotencyKey = buildIdempotencyKey(
                context, origStrat, origVal, winnerCand.proposedStrategy(), winnerCand.proposedValue()
        );

        HealingProposalPublisher.ProposedHealingRecord proposalRecord =
                new HealingProposalPublisher.ProposedHealingRecord(
                        context.testObject() != null ? context.testObject().getId() : ref.objectId(),
                        context.testCaseId(),
                        context.stepId(),
                        context.executionId(),
                        origStrat,
                        origVal,
                        winnerCand.proposedStrategy(),
                        winnerCand.proposedValue(),
                        context.referenceFingerprintId(),
                        winnerCand.fingerprint(),
                        BigDecimal.valueOf(winner.compositeConfidence()).setScale(4, RoundingMode.HALF_UP),
                        evidence,
                        risk.name(),
                        idempotencyKey,
                        context.objectRevision()
                );

        HealingProposalPublisher.PublishResult publishResult = publishSafely(proposalRecord);

        if (!risk.isAutoExecuteAllowed()) {
            return new HealingOutcome(
                    false,
                    false,
                    null,
                    new HealingDiagnostic(
                            true,
                            false,
                            false,
                            risk.name(),
                            extracted.candidates().size(),
                            extracted.nodesInspected(),
                            extracted.truncated(),
                            winner.compositeConfidence(),
                            decision.margin(),
                            winnerCand.proposedStrategy(),
                            winnerCand.proposedValue(),
                            publishResult.proposalId(),
                            "HIGH_RISK_ACTION_REQUIRES_APPROVAL",
                            elapsedMs(startNanos)
                    ),
                    publishResult
            );
        }

        // Immediate pre-action revalidation (TOCTOU protection)
        if (!revalidateBeforeAction(winnerCand, context.actionType())) {
            return new HealingOutcome(
                    false,
                    false,
                    null,
                    new HealingDiagnostic(
                            true,
                            false,
                            false,
                            risk.name(),
                            extracted.candidates().size(),
                            extracted.nodesInspected(),
                            extracted.truncated(),
                            winner.compositeConfidence(),
                            decision.margin(),
                            winnerCand.proposedStrategy(),
                            winnerCand.proposedValue(),
                            publishResult.proposalId(),
                            "PRE_ACTION_REVALIDATION_FAILED",
                            elapsedMs(startNanos)
                    ),
                    publishResult
            );
        }

        TestObjectLocator healedMatchedLocator = new TestObjectLocator();
        healedMatchedLocator.setStrategy(winnerCand.proposedStrategy());
        healedMatchedLocator.setValue(winnerCand.proposedValue());
        healedMatchedLocator.setPriority(1);
        healedMatchedLocator.setEnabled(true);

        int frameLevel = winnerCand.fingerprint().frameContext() != null
                ? winnerCand.fingerprint().frameContext().frameDepth()
                : 0;
        String framePath = frameLevel > 0 ? "healed-frame-depth-" + frameLevel : "mainFrame";

        ResolvedLocator resolved = new ResolvedLocator(
                winnerCand.resolvedLocator(),
                healedMatchedLocator,
                context.testObject(),
                frameLevel,
                framePath,
                ResolutionOutcome.HEALED_RESOLUTION,
                () -> revalidateBeforeAction(winnerCand, context.actionType())
        );

        HealingDiagnostic diag = new HealingDiagnostic(
                true,
                true,
                true,
                risk.name(),
                extracted.candidates().size(),
                extracted.nodesInspected(),
                extracted.truncated(),
                winner.compositeConfidence(),
                decision.margin(),
                winnerCand.proposedStrategy(),
                winnerCand.proposedValue(),
                publishResult.proposalId(),
                null,
                elapsedMs(startNanos)
        );

        return new HealingOutcome(true, true, resolved, diag, publishResult);
    }

    private boolean revalidateBeforeAction(PlaywrightCandidateExtractor.ExtractedCandidate candidate, ActionType actionType) {
        try {
            Locator loc = candidate.resolvedLocator();
            if (loc.count() != 1) {
                return false;
            }
            if (!loc.isVisible()) {
                return false;
            }
            ElementFingerprint expected = candidate.fingerprint();
            boolean expectedShadow = expected.shadowContext() != null && expected.shadowContext().insideShadowRoot();
            boolean requireEditable = actionType == ActionType.SET_TEXT
                    || actionType == ActionType.CLEAR_TEXT
                    || actionType == ActionType.SET_CONTENTEDITABLE_TEXT
                    || actionType == ActionType.FORMAT_RICH_TEXT;
            boolean isWaitOrVerify = actionType != null
                    && (actionType.name().startsWith("WAIT_") || actionType.name().startsWith("VERIFY_"));

            @SuppressWarnings("unchecked")
            Map<String, Object> live = (Map<String, Object>) loc.evaluate("""
                    el => {
                      const root = el.getRootNode ? el.getRootNode() : null;
                      const inShadow = typeof ShadowRoot !== 'undefined' && root instanceof ShadowRoot;
                      const tag = el.tagName ? el.tagName.toLowerCase() : '';
                      const type = tag === 'input' ? (el.getAttribute('type') || 'text').toLowerCase() : '';
                      const editable = !!el.isContentEditable
                        || (tag === 'textarea' && !el.disabled && !el.readOnly)
                        || (tag === 'input' && !['button','submit','reset','checkbox','radio','file','hidden','image'].includes(type) && !el.disabled && !el.readOnly);
                      return {
                        connected: !!el.isConnected,
                        tag: tag,
                        id: el.id || null,
                        testId: el.getAttribute('data-testid') || el.getAttribute('data-test') || el.getAttribute('data-test-id') || null,
                        inShadow: inShadow,
                        enabled: !el.disabled && el.getAttribute('aria-disabled') !== 'true',
                        editable: editable
                      };
                    }
                    """);
            if (live == null || !Boolean.TRUE.equals(live.get("connected"))) {
                return false;
            }
            if (!Objects.equals(expected.tagName(), live.get("tag"))) {
                return false;
            }
            if (expectedShadow != Boolean.TRUE.equals(live.get("inShadow"))) {
                return false;
            }
            if (!isWaitOrVerify && !Boolean.TRUE.equals(live.get("enabled"))) {
                return false;
            }
            if (requireEditable && !Boolean.TRUE.equals(live.get("editable"))) {
                return false;
            }
            String expectedTid = expected.identity() != null ? expected.identity().testId() : null;
            if (expectedTid != null && !Objects.equals(expectedTid, live.get("testId"))) {
                return false;
            }
            String expectedId = expected.identity() != null ? expected.identity().id() : null;
            if (expectedId != null && !Objects.equals(expectedId, live.get("id"))) {
                return false;
            }
            return true;
        } catch (Exception ex) {
            log.debug("Pre-action revalidation failed: {}", ex.getMessage());
            return false;
        }
    }

    private boolean isStale(String capturedAt) {
        if (capturedAt == null || capturedAt.isBlank()) {
            return false;
        }
        try {
            Instant captured = Instant.parse(capturedAt);
            return Duration.between(captured, Instant.now()).compareTo(maxFingerprintAge) > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private HealingProposalPublisher.PublishResult publishSafely(
            HealingProposalPublisher.ProposedHealingRecord record
    ) {
        try {
            HealingProposalPublisher.PublishResult res = proposalPublisher.publishProposal(record);
            return res != null ? res : HealingProposalPublisher.PublishResult.skipped("NULL_PUBLISHER_RESULT");
        } catch (Exception ex) {
            log.warn("Healing proposal publishing failed (continuing with runtime decision): {}", ex.getMessage());
            return new HealingProposalPublisher.PublishResult(false, null, "PUBLISH_ERROR", ex.getMessage());
        }
    }

    private static TestObjectLocator firstOriginalLocator(TestObject obj) {
        if (obj == null || obj.getLocators() == null || obj.getLocators().isEmpty()) {
            return null;
        }
        return obj.getLocators().get(0);
    }

    private static String buildIdempotencyKey(
            HealingContext ctx,
            LocatorStrategy origStrat,
            String origVal,
            LocatorStrategy propStrat,
            String propVal
    ) {
        String raw = String.join("|",
                safe(ctx.testObject() != null ? ctx.testObject().getId() : null),
                safe(ctx.executionId()),
                safe(ctx.stepId()),
                origStrat.name(),
                safe(origVal),
                propStrat.name(),
                safe(propVal)
        );
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (Exception ex) {
            return raw.substring(0, Math.min(raw.length(), 120));
        }
    }

    private static HealingOutcome failed(
            ActionRiskClassifier.ActionRisk risk,
            int candidatesEvaluated,
            int nodesInspected,
            boolean truncated,
            double bestConfidence,
            double margin,
            LocatorStrategy proposedStrategy,
            String proposedValue,
            UUID proposalId,
            String reason,
            long durationMs
    ) {
        return new HealingOutcome(
                false,
                false,
                null,
                new HealingDiagnostic(
                        true,
                        false,
                        false,
                        risk.name(),
                        candidatesEvaluated,
                        nodesInspected,
                        truncated,
                        bestConfidence,
                        margin,
                        proposedStrategy,
                        proposedValue,
                        proposalId,
                        reason,
                        durationMs
                ),
                HealingProposalPublisher.PublishResult.skipped(reason)
        );
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
