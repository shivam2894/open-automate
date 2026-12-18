package com.openautomate.service.execution.healing;

import com.openautomate.model.ActionType;
import com.openautomate.model.healing.ElementFingerprint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates multi-signal confidence (Identity 0.30, Semantic 0.35, Element Type 0.15, Structure 0.20),
 * ambiguity margin (0.12), and mandatory hard runtime safety gates before allowing a healed candidate.
 */
public class HealingSafetyGateEvaluator {

    public static final double WEIGHT_IDENTITY = 0.30;
    public static final double WEIGHT_SEMANTIC = 0.35;
    public static final double WEIGHT_ELEMENT_TYPE = 0.15;
    public static final double WEIGHT_STRUCTURE = 0.20;
    public static final double AMBIGUITY_MARGIN = 0.12;

    private static final Set<ActionType> EDITABLE_REQUIRED_ACTIONS = Set.of(
            ActionType.SET_TEXT,
            ActionType.CLEAR_TEXT,
            ActionType.SET_CONTENTEDITABLE_TEXT,
            ActionType.FORMAT_RICH_TEXT
    );

    public record ScoredCandidate(
            PlaywrightCandidateExtractor.ExtractedCandidate candidate,
            double identityScore,
            double semanticScore,
            double elementTypeScore,
            double structureScore,
            double healeniumRawScore,
            double compositeConfidence,
            boolean hardGatesPassed,
            List<String> rejectionReasons
    ) {}

    public record GateDecision(
            boolean accepted,
            ScoredCandidate selected,
            ScoredCandidate runnerUp,
            double margin,
            String rejectionReason,
            List<ScoredCandidate> rankedCandidates
    ) {}

    public GateDecision evaluate(
            ElementFingerprint reference,
            List<PlaywrightCandidateExtractor.ExtractedCandidate> candidates,
            Map<Integer, Double> healeniumScores,
            ActionType actionType,
            ActionRiskClassifier.ActionRisk actionRisk
    ) {
        if (reference == null) {
            return new GateDecision(false, null, null, 0.0, "REFERENCE_FINGERPRINT_MISSING", List.of());
        }
        if (candidates == null || candidates.isEmpty()) {
            return new GateDecision(false, null, null, 0.0, "NO_DOM_CANDIDATES_FOUND", List.of());
        }

        List<ScoredCandidate> scored = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            PlaywrightCandidateExtractor.ExtractedCandidate cand = candidates.get(i);
            double hRaw = healeniumScores != null ? healeniumScores.getOrDefault(i, 0.0) : 0.0;
            scored.add(scoreSingle(reference, cand, hRaw, actionType));
        }

        scored.sort(Comparator
                .comparing(ScoredCandidate::hardGatesPassed).reversed()
                .thenComparing(Comparator.comparingDouble(ScoredCandidate::compositeConfidence).reversed())
                .thenComparing(Comparator.comparingDouble(ScoredCandidate::healeniumRawScore).reversed())
        );

        List<ScoredCandidate> eligible = scored.stream().filter(ScoredCandidate::hardGatesPassed).toList();
        if (eligible.isEmpty()) {
            ScoredCandidate top = scored.get(0);
            String reason = top.rejectionReasons().isEmpty()
                    ? "ALL_CANDIDATES_FAILED_SAFETY_GATES"
                    : String.join(",", top.rejectionReasons());
            return new GateDecision(false, null, null, 0.0, reason, List.copyOf(scored));
        }

        ScoredCandidate top1 = eligible.get(0);
        ScoredCandidate top2 = eligible.size() > 1 ? eligible.get(1) : null;
        double margin = top2 != null ? (top1.compositeConfidence() - top2.compositeConfidence()) : 1.0;

        if (top2 != null && margin < AMBIGUITY_MARGIN) {
            return new GateDecision(
                    false,
                    top1,
                    top2,
                    margin,
                    "AMBIGUOUS_CANDIDATE_MARGIN_BELOW_0_12",
                    List.copyOf(scored)
            );
        }

        double gateThreshold = actionRisk.isAutoExecuteAllowed()
                ? actionRisk.getMinConfidence()
                : ActionRiskClassifier.ActionRisk.MEDIUM.getMinConfidence();
        if (top1.compositeConfidence() < gateThreshold) {
            return new GateDecision(
                    false,
                    top1,
                    top2,
                    margin,
                    "CONFIDENCE_BELOW_RISK_THRESHOLD",
                    List.copyOf(scored)
            );
        }

        return new GateDecision(true, top1, top2, margin, null, List.copyOf(scored));
    }

    private ScoredCandidate scoreSingle(
            ElementFingerprint ref,
            PlaywrightCandidateExtractor.ExtractedCandidate cand,
            double healeniumRawScore,
            ActionType actionType
    ) {
        ElementFingerprint cfp = cand.fingerprint();
        List<String> rejections = new ArrayList<>();

        // Hard Gate 1: Frame & ShadowRoot context match
        if (!frameContextCompatible(ref, cfp)) {
            rejections.add("FRAME_CONTEXT_MISMATCH");
        }
        if (!shadowContextCompatible(ref, cfp)) {
            rejections.add("SHADOW_CONTEXT_MISMATCH");
        }

        // Hard Gate 2: Conflicting explicit testId / id
        if (hasConflictingExplicitIdentity(ref, cfp)) {
            rejections.add("CONFLICTING_EXPLICIT_IDENTITY");
        }

        // Hard Gate 3: Element type / semantic role compatibility
        double typeScore = computeElementTypeScore(ref, cfp);
        if (typeScore <= 0.0) {
            rejections.add("INCOMPATIBLE_ELEMENT_TYPE");
        }

        // Hard Gate 4: Visibility, enabled, and action compatibility
        if (!cfp.state().visible()) {
            rejections.add("CANDIDATE_NOT_VISIBLE");
        }
        if (!cfp.state().enabled() && !isVerificationOrWait(actionType)) {
            rejections.add("CANDIDATE_DISABLED");
        }
        if (actionType != null && EDITABLE_REQUIRED_ACTIONS.contains(actionType) && !cfp.state().editable()) {
            rejections.add("CANDIDATE_NOT_EDITABLE");
        }

        // Hard Gate 5: Uniqueness (count == 1) in target frame/shadow context
        try {
            int count = cand.resolvedLocator().count();
            if (count != 1) {
                rejections.add(count == 0 ? "LOCATOR_COUNT_ZERO" : "LOCATOR_AMBIGUOUS_COUNT_" + count);
            }
        } catch (Exception ex) {
            rejections.add("LOCATOR_VALIDATION_ERROR");
        }

        double identityScore = computeIdentityScore(ref, cfp);
        double semanticScore = computeSemanticScore(ref, cfp);
        double structureScore = computeStructureScore(ref, cfp, healeniumRawScore);

        double composite = WEIGHT_IDENTITY * identityScore
                + WEIGHT_SEMANTIC * semanticScore
                + WEIGHT_ELEMENT_TYPE * typeScore
                + WEIGHT_STRUCTURE * structureScore;

        return new ScoredCandidate(
                cand,
                clamp01(identityScore),
                clamp01(semanticScore),
                clamp01(typeScore),
                clamp01(structureScore),
                clamp01(healeniumRawScore),
                clamp01(composite),
                rejections.isEmpty(),
                List.copyOf(rejections)
        );
    }

    private boolean frameContextCompatible(ElementFingerprint ref, ElementFingerprint cand) {
        boolean refInIframe = ref.frameContext() != null && ref.frameContext().inIframe();
        boolean candInIframe = cand.frameContext() != null && cand.frameContext().inIframe();
        if (refInIframe != candInIframe) {
            return false;
        }
        if (refInIframe) {
            return ref.frameContext().frameDepth() == cand.frameContext().frameDepth();
        }
        return true;
    }

    private boolean shadowContextCompatible(ElementFingerprint ref, ElementFingerprint cand) {
        boolean refShadow = ref.shadowContext() != null && ref.shadowContext().insideShadowRoot();
        boolean candShadow = cand.shadowContext() != null && cand.shadowContext().insideShadowRoot();
        if (refShadow != candShadow) {
            return false;
        }
        if (refShadow) {
            if (ref.shadowContext().shadowDepth() != cand.shadowContext().shadowDepth()) {
                return false;
            }
            List<ElementFingerprint.ShadowHostNode> rHosts = ref.shadowContext().shadowHostChain();
            List<ElementFingerprint.ShadowHostNode> cHosts = cand.shadowContext().shadowHostChain();
            if (rHosts != null && cHosts != null && rHosts.size() == cHosts.size()) {
                for (int i = 0; i < rHosts.size(); i++) {
                    if (!equalsIgnoreCase(rHosts.get(i).tagName(), cHosts.get(i).tagName())) {
                        return false;
                    }
                    if (nonBlank(rHosts.get(i).id()) && nonBlank(cHosts.get(i).id())
                            && !Objects.equals(rHosts.get(i).id(), cHosts.get(i).id())) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean hasConflictingExplicitIdentity(ElementFingerprint ref, ElementFingerprint cand) {
        if (ref.identity() == null || cand.identity() == null) {
            return false;
        }
        String rTid = ref.identity().testId();
        String cTid = cand.identity().testId();
        if (nonBlank(rTid) && nonBlank(cTid) && !rTid.equals(cTid)) {
            return true;
        }
        String rId = ref.identity().id();
        String cId = cand.identity().id();
        if (nonBlank(rId) && nonBlank(cId) && !rId.equals(cId) && !isLikelyDynamicId(rId) && !isLikelyDynamicId(cId)) {
            // Two distinct stable IDs without matching semantic/testId identity are conflicting
            boolean sameSemantic = ref.semantic() != null && cand.semantic() != null
                    && nonBlank(ref.semantic().accessibleName())
                    && Objects.equals(normalize(ref.semantic().accessibleName()), normalize(cand.semantic().accessibleName()));
            if (!sameSemantic && !(nonBlank(rTid) && rTid.equals(cTid))) {
                return true;
            }
        }
        return false;
    }

    private double computeIdentityScore(ElementFingerprint ref, ElementFingerprint cand) {
        if (ref.identity() == null || cand.identity() == null) {
            return 0.0;
        }
        double totalWeight = 0.0;
        double matchedWeight = 0.0;

        if (nonBlank(ref.identity().testId())) {
            totalWeight += 0.45;
            if (Objects.equals(ref.identity().testId(), cand.identity().testId())) {
                matchedWeight += 0.45;
            }
        }
        if (nonBlank(ref.identity().id())) {
            totalWeight += 0.25;
            if (Objects.equals(ref.identity().id(), cand.identity().id())) {
                matchedWeight += 0.25;
            }
        }
        if (nonBlank(ref.identity().name())) {
            totalWeight += 0.20;
            if (Objects.equals(ref.identity().name(), cand.identity().name())) {
                matchedWeight += 0.20;
            }
        }
        if (nonBlank(ref.identity().href())) {
            totalWeight += 0.10;
            if (Objects.equals(ref.identity().href(), cand.identity().href())) {
                matchedWeight += 0.10;
            }
        }
        if (totalWeight == 0.0) {
            // Neutral baseline when reference had no explicit identity attributes
            return 0.50;
        }
        double score = matchedWeight / totalWeight;
        if (nonBlank(ref.identity().testId()) && Objects.equals(ref.identity().testId(), cand.identity().testId())) {
            score = Math.max(score, 0.85);
        }
        return score;
    }

    private double computeSemanticScore(ElementFingerprint ref, ElementFingerprint cand) {
        if (ref.semantic() == null || cand.semantic() == null) {
            return 0.0;
        }
        double total = 0.0;
        double matched = 0.0;

        if (nonBlank(ref.semantic().role())) {
            total += 0.25;
            if (equalsIgnoreCase(ref.semantic().role(), cand.semantic().role())) {
                matched += 0.25;
            }
        }
        if (nonBlank(ref.semantic().accessibleName())) {
            total += 0.35;
            matched += 0.35 * stringSimilarity(ref.semantic().accessibleName(), cand.semantic().accessibleName());
        }
        if (nonBlank(ref.semantic().labelText())) {
            total += 0.20;
            matched += 0.20 * stringSimilarity(ref.semantic().labelText(), cand.semantic().labelText());
        }
        if (nonBlank(ref.semantic().placeholder())) {
            total += 0.10;
            matched += 0.10 * stringSimilarity(ref.semantic().placeholder(), cand.semantic().placeholder());
        }
        if (nonBlank(ref.semantic().textPreview()) && !"[SENSITIVE_REDACTED]".equals(ref.semantic().textPreview())) {
            total += 0.10;
            matched += 0.10 * stringSimilarity(ref.semantic().textPreview(), cand.semantic().textPreview());
        }

        if (total == 0.0) {
            return 0.50;
        }
        return matched / total;
    }

    private double computeElementTypeScore(ElementFingerprint ref, ElementFingerprint cand) {
        String rTag = normalize(ref.tagName());
        String cTag = normalize(cand.tagName());
        if (rTag.equals(cTag)) {
            if ("input".equals(rTag)) {
                String rType = normalize(ref.inputType());
                String cType = normalize(cand.inputType());
                if (!rType.isEmpty() && !cType.isEmpty() && !rType.equals(cType)) {
                    boolean bothTextLike = isTextInputType(rType) && isTextInputType(cType);
                    return bothTextLike ? 0.70 : 0.0;
                }
            }
            return 1.0;
        }
        // Compatible interactive transitions: e.g. <button> <-> <a role="button"> or <input type="submit">
        String rRole = ref.semantic() != null ? normalize(ref.semantic().role()) : "";
        String cRole = cand.semantic() != null ? normalize(cand.semantic().role()) : "";
        if (!rRole.isEmpty() && rRole.equals(cRole)) {
            return 0.85;
        }
        if (("button".equals(rTag) || "button".equals(rRole)) && ("button".equals(cTag) || "button".equals(cRole))) {
            return 0.80;
        }
        return 0.0;
    }

    private double computeStructureScore(ElementFingerprint ref, ElementFingerprint cand, double healeniumRawScore) {
        double classJaccard = jaccard(
                ref.structural() != null ? ref.structural().stableClasses() : List.of(),
                cand.structural() != null ? cand.structural().stableClasses() : List.of()
        );
        if (healeniumRawScore > 0.0) {
            return 0.75 * healeniumRawScore + 0.25 * classJaccard;
        }
        return classJaccard;
    }

    private static boolean isTextInputType(String t) {
        return "text".equals(t) || "email".equals(t) || "search".equals(t) || "tel".equals(t) || "url".equals(t);
    }

    private static boolean isVerificationOrWait(ActionType actionType) {
        if (actionType == null) return false;
        String name = actionType.name();
        return name.startsWith("VERIFY_") || name.startsWith("WAIT_");
    }

    private static boolean isLikelyDynamicId(String id) {
        return id.matches(".*\\d{4,}.*") || id.matches(".*[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-.*");
    }

    private static double stringSimilarity(String a, String b) {
        String na = normalize(a);
        String nb = normalize(b);
        if (na.isEmpty() || nb.isEmpty()) return 0.0;
        if (na.equals(nb)) return 1.0;
        if (na.contains(nb) || nb.contains(na)) return 0.75;
        return 0.0;
    }

    private static double jaccard(List<String> a, List<String> b) {
        if ((a == null || a.isEmpty()) && (b == null || b.isEmpty())) return 0.5;
        if (a == null || a.isEmpty() || b == null || b.isEmpty()) return 0.0;
        Set<String> sa = Set.copyOf(a);
        Set<String> sb = Set.copyOf(b);
        long intersection = sa.stream().filter(sb::contains).count();
        long union = sa.size() + sb.size() - intersection;
        return union == 0 ? 0.0 : (double) intersection / union;
    }

    public static Map<String, Object> buildConfidenceEvidence(ScoredCandidate top1, ScoredCandidate top2, double margin) {
        Map<String, Object> evidence = new LinkedHashMap<>();
        evidence.put("identityScore", round4(top1.identityScore()));
        evidence.put("semanticScore", round4(top1.semanticScore()));
        evidence.put("elementTypeScore", round4(top1.elementTypeScore()));
        evidence.put("structureScore", round4(top1.structureScore()));
        evidence.put("healeniumRawScore", round4(top1.healeniumRawScore()));
        evidence.put("compositeConfidence", round4(top1.compositeConfidence()));
        evidence.put("marginToRunnerUp", round4(margin));
        evidence.put("runnerUpConfidence", top2 != null ? round4(top2.compositeConfidence()) : null);
        return evidence;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static boolean nonBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static boolean equalsIgnoreCase(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
