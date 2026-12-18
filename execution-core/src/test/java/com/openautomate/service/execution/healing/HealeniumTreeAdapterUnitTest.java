package com.openautomate.service.execution.healing;

import com.epam.healenium.treecomparing.HeuristicNodeDistance;
import com.epam.healenium.treecomparing.LCSPathDistance;
import com.epam.healenium.treecomparing.Path;
import com.epam.healenium.treecomparing.PathFinder;
import com.openautomate.model.ActionType;
import com.openautomate.model.healing.ElementFingerprint;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Direct unit tests for HealeniumTreeAdapter (tree-comparing:0.4.14) and ActionRiskClassifier.
 */
class HealeniumTreeAdapterUnitTest {

    private final HealeniumTreeAdapter adapter = new HealeniumTreeAdapter();

    @Test
    void pathFinderDirectApiScoresIdenticalElementHighest() {
        ElementFingerprint ref = fp("btn-ref", "button", "submit-order", "Submit Order", List.of("btn", "btn-primary"),
                List.of(new ElementFingerprint.AncestorNode("form", "checkout-form", null, "form", List.of("checkout"), Map.of())));

        ElementFingerprint matching = fp("btn-ref", "button", "submit-order-v2", "Submit Order", List.of("btn", "btn-primary"),
                List.of(new ElementFingerprint.AncestorNode("form", "checkout-form", null, "form", List.of("checkout"), Map.of())));

        ElementFingerprint unrelated = fp("nav-link", "a", "cancel-nav", "Home", List.of("nav-link"),
                List.of(new ElementFingerprint.AncestorNode("nav", "top-nav", null, "navigation", List.of("navbar"), Map.of())));

        Path refPath = adapter.toReferencePath(ref);
        assertNotNull(refPath);
        assertEquals(2, refPath.getNodes().length);

        Map<Integer, Double> scores = adapter.scoreCandidatesWithHealenium(ref, List.of(unrelated, matching));
        assertTrue(scores.containsKey(1), "Matching candidate should be scored by PathFinder");
        assertTrue(scores.get(1) > scores.getOrDefault(0, 0.0),
                "Healenium PathFinder(LCSPathDistance, HeuristicNodeDistance) must rank matching subtree higher than unrelated");
    }

    @Test
    void deterministicOrderingAcrossRepeatedRuns() {
        List<ElementFingerprint.AncestorNode> formAnc = List.of(
                new ElementFingerprint.AncestorNode("form", "profile-form", null, "form", List.of("form"), Map.of())
        );
        ElementFingerprint ref = fp("save-btn", "button", "save", "Save Changes", List.of("btn", "primary"), formAnc);
        ElementFingerprint candA = fp("save-btn-new", "button", "save", "Save Changes", List.of("btn", "primary"), formAnc);
        ElementFingerprint candB = fp("other-btn", "button", "reset", "Reset", List.of("btn"), List.of());

        Map<Integer, Double> run1 = adapter.scoreCandidatesWithHealenium(ref, List.of(candA, candB));
        Map<Integer, Double> run2 = adapter.scoreCandidatesWithHealenium(ref, List.of(candA, candB));

        assertEquals(run1, run2);
        assertTrue(run1.getOrDefault(0, 0.0) > run1.getOrDefault(1, 0.0));
    }

    @Test
    void handlesEmptyOrNullCandidateListSafely() {
        ElementFingerprint ref = fp("x", "button", "x", "Click", List.of(), List.of());
        assertTrue(adapter.scoreCandidatesWithHealenium(ref, List.of()).isEmpty());
        assertTrue(adapter.scoreCandidatesWithHealenium(ref, null).isEmpty());
        assertTrue(adapter.scoreCandidatesWithHealenium(null, List.of(ref)).isEmpty());

        // Also verify direct PathFinder construction
        PathFinder pf = new PathFinder(new LCSPathDistance(), new HeuristicNodeDistance());
        assertNotNull(pf);
    }

    @Test
    void actionRiskClassifierEnforcesThresholdsAndHighRiskBlock() {
        ElementFingerprint safeButton = fp("ok", "button", "ok", "Continue", List.of(), List.of());
        ElementFingerprint deleteButton = fp("del", "button", "delete-user", "Delete Account", List.of(), List.of());
        ElementFingerprint payButton = fp("pay", "button", "pay-now", "Pay Now", List.of(), List.of());

        assertEquals(ActionRiskClassifier.ActionRisk.LOW, ActionRiskClassifier.classify(ActionType.VERIFY_TEXT, safeButton));
        assertEquals(ActionRiskClassifier.ActionRisk.LOW, ActionRiskClassifier.classify(ActionType.HOVER, safeButton));
        assertEquals(0.75, ActionRiskClassifier.ActionRisk.LOW.getMinConfidence());
        assertTrue(ActionRiskClassifier.ActionRisk.LOW.isAutoExecuteAllowed());

        assertEquals(ActionRiskClassifier.ActionRisk.MEDIUM, ActionRiskClassifier.classify(ActionType.CLICK, safeButton));
        assertEquals(ActionRiskClassifier.ActionRisk.MEDIUM, ActionRiskClassifier.classify(ActionType.SET_TEXT, safeButton));
        assertEquals(0.80, ActionRiskClassifier.ActionRisk.MEDIUM.getMinConfidence());
        assertTrue(ActionRiskClassifier.ActionRisk.MEDIUM.isAutoExecuteAllowed());

        assertEquals(ActionRiskClassifier.ActionRisk.HIGH, ActionRiskClassifier.classify(ActionType.CLICK, deleteButton));
        assertFalse(ActionRiskClassifier.ActionRisk.HIGH.isAutoExecuteAllowed());

        assertEquals(ActionRiskClassifier.ActionRisk.HIGH, ActionRiskClassifier.classify(ActionType.CLICK, payButton));
        assertEquals(ActionRiskClassifier.ActionRisk.HIGH, ActionRiskClassifier.classify(ActionType.UPLOAD_FILE, safeButton));
        assertEquals(ActionRiskClassifier.ActionRisk.HIGH, ActionRiskClassifier.classify(ActionType.CLOSE_TAB, safeButton));
        assertEquals(ActionRiskClassifier.ActionRisk.HIGH, ActionRiskClassifier.classify(null, safeButton));
        assertFalse(ActionRiskClassifier.classify(null, safeButton).isAutoExecuteAllowed());
    }

    private static ElementFingerprint fp(
            String id, String tag, String testId, String text,
            List<String> classes, List<ElementFingerprint.AncestorNode> ancestors
    ) {
        return new ElementFingerprint(
                ElementFingerprint.SCHEMA_VERSION_1_0,
                "obj-1",
                Instant.now().toString(),
                tag,
                null,
                new ElementFingerprint.IdentityAttributes(testId, "data-testid", id, null, null, Map.of()),
                new ElementFingerprint.SemanticAttributes("button", text, null, null, null, null, text),
                new ElementFingerprint.StructuralContext(classes, ancestors.size() + 1, 1, ancestors),
                new ElementFingerprint.ElementState(true, true, true, false, false),
                new ElementFingerprint.FrameContext(false, 0, "https://app.local/", List.of()),
                new ElementFingerprint.ShadowContext(false, 0, List.of()),
                false,
                null
        );
    }
}
