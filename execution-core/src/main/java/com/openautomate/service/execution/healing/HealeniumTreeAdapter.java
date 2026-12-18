package com.openautomate.service.execution.healing;

import com.epam.healenium.treecomparing.HeuristicNodeDistance;
import com.epam.healenium.treecomparing.LCSPathDistance;
import com.epam.healenium.treecomparing.Node;
import com.epam.healenium.treecomparing.NodeBuilder;
import com.epam.healenium.treecomparing.Path;
import com.epam.healenium.treecomparing.PathFinder;
import com.epam.healenium.treecomparing.Scored;
import com.openautomate.model.healing.ElementFingerprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Direct adapter around Healenium `com.epam.healenium:tree-comparing:0.4.14`
 * (`PathFinder`, `LCSPathDistance`, `HeuristicNodeDistance`, `Node`, `NodeBuilder`, `Path`, `Scored`).
 * Avoids reimplementing LCS or heuristic node-distance algorithms.
 */
public class HealeniumTreeAdapter {

    private static final String CANDIDATE_MARKER_ATTR = "data-oa-healenium-cid";

    private final PathFinder pathFinder;

    public HealeniumTreeAdapter() {
        this.pathFinder = new PathFinder(new LCSPathDistance(), new HeuristicNodeDistance());
    }

    /**
     * Converts a Phase 5A ElementFingerprint into a Healenium `Path` (root-to-target Node array).
     */
    public Path toReferencePath(ElementFingerprint fp) {
        if (fp == null) {
            throw new IllegalArgumentException("ElementFingerprint must not be null");
        }
        fp.validate();
        List<Node> nodes = new ArrayList<>();
        if (fp.structural() != null && fp.structural().ancestorChain() != null) {
            for (ElementFingerprint.AncestorNode anc : fp.structural().ancestorChain()) {
                nodes.add(buildNode(
                        anc.tagName(),
                        anc.id(),
                        anc.stableClasses(),
                        buildAttrMap(anc.testId(), anc.role(), anc.approvedAttributes()),
                        null,
                        0
                ));
            }
        }
        Map<String, String> targetAttrs = new LinkedHashMap<>();
        if (fp.identity() != null) {
            if (fp.identity().stableAttributes() != null) {
                targetAttrs.putAll(fp.identity().stableAttributes());
            }
            if (fp.identity().testId() != null) targetAttrs.put("data-testid", fp.identity().testId());
            if (fp.identity().name() != null) targetAttrs.put("name", fp.identity().name());
        }
        if (fp.semantic() != null && fp.semantic().role() != null) {
            targetAttrs.put("role", fp.semantic().role());
        }
        String text = fp.semantic() != null ? fp.semantic().textPreview() : null;
        nodes.add(buildNode(
                fp.tagName(),
                fp.identity() != null ? fp.identity().id() : null,
                fp.structural() != null ? fp.structural().stableClasses() : List.of(),
                targetAttrs,
                text,
                0
        ));
        return new Path(nodes.toArray(new Node[0]));
    }

    /**
     * Scores extracted DOM candidates against the reference ElementFingerprint using Healenium's
     * `PathFinder(new LCSPathDistance(), new HeuristicNodeDistance())` and returns a map of
     * candidate index -> raw Healenium tree similarity score in [0.0, 1.0].
     */
    public Map<Integer, Double> scoreCandidatesWithHealenium(
            ElementFingerprint reference,
            List<ElementFingerprint> candidateFingerprints
    ) {
        if (reference == null || candidateFingerprints == null || candidateFingerprints.isEmpty()) {
            return Map.of();
        }
        Path refPath = toReferencePath(reference);

        // Build a synthetic root tree containing each candidate's ancestor chain + leaf Node
        // tagged with CANDIDATE_MARKER_ATTR so PathFinder evaluates LCSPathDistance + HeuristicNodeDistance
        // across both regular DOM and ShadowRoot candidates uniformly.
        List<Node> rootChildren = new ArrayList<>(candidateFingerprints.size());
        for (int idx = 0; idx < candidateFingerprints.size(); idx++) {
            ElementFingerprint cand = candidateFingerprints.get(idx);
            Node candChainRoot = buildCandidateSubtree(cand, String.valueOf(idx));
            rootChildren.add(candChainRoot);
        }

        Node syntheticRoot = new NodeBuilder()
                .setTag("oa-root")
                .setIndex(0)
                .setChildren(rootChildren)
                .build();

        var scoresToNodes = pathFinder.findScoresToNodes(refPath, syntheticRoot);
        List<Scored<Node>> scoredNodes = pathFinder.getSortedNodes(
                scoresToNodes.getValue(),
                Math.max(100, candidateFingerprints.size() * 4),
                -1.0
        );

        Map<Integer, Double> rawScores = new LinkedHashMap<>();
        for (Scored<Node> scored : scoredNodes) {
            Node n = scored.getValue();
            if (n == null || n.getOtherAttributes() == null) continue;
            String marker = n.getOtherAttributes().get(CANDIDATE_MARKER_ATTR);
            if (marker != null) {
                try {
                    int idx = Integer.parseInt(marker);
                    rawScores.merge(idx, clamp01(scored.getScore()), Math::max);
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return rawScores;
    }

    private Node buildCandidateSubtree(ElementFingerprint cand, String markerId) {
        Map<String, String> targetAttrs = new LinkedHashMap<>();
        if (cand.identity() != null) {
            if (cand.identity().stableAttributes() != null) {
                targetAttrs.putAll(cand.identity().stableAttributes());
            }
            if (cand.identity().testId() != null) targetAttrs.put("data-testid", cand.identity().testId());
            if (cand.identity().name() != null) targetAttrs.put("name", cand.identity().name());
        }
        if (cand.semantic() != null && cand.semantic().role() != null) {
            targetAttrs.put("role", cand.semantic().role());
        }
        targetAttrs.put(CANDIDATE_MARKER_ATTR, markerId);

        Node leaf = buildNode(
                cand.tagName(),
                cand.identity() != null ? cand.identity().id() : null,
                cand.structural() != null ? cand.structural().stableClasses() : List.of(),
                targetAttrs,
                cand.semantic() != null ? cand.semantic().textPreview() : null,
                0
        );

        List<ElementFingerprint.AncestorNode> ancestors = cand.structural() != null && cand.structural().ancestorChain() != null
                ? cand.structural().ancestorChain()
                : List.of();
        Node current = leaf;
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            ElementFingerprint.AncestorNode anc = ancestors.get(i);
            current = new NodeBuilder()
                    .setAttributes(buildAttrMap(anc.testId(), anc.role(), anc.approvedAttributes()))
                    .setTag(anc.tagName() != null ? anc.tagName() : "div")
                    .setId(anc.id() != null ? anc.id() : "")
                    .setClasses(anc.stableClasses() != null ? new LinkedHashSet<>(anc.stableClasses()) : Set.of())
                    .setIndex(0)
                    .addChild(current)
                    .build();
        }
        return current;
    }

    private static Node buildNode(
            String tag,
            String id,
            List<String> classes,
            Map<String, String> attrs,
            String content,
            int index
    ) {
        // Note: NodeBuilder.setAttributes overrides id/classes if called after setId/setClasses,
        // so setAttributes MUST be called first.
        NodeBuilder builder = new NodeBuilder()
                .setAttributes(attrs != null ? attrs : Map.of())
                .setTag(tag != null ? tag : "div")
                .setId(id != null ? id : "")
                .setClasses(classes != null ? new LinkedHashSet<>(classes) : Set.of())
                .setIndex(index);
        if (content != null && !content.isBlank()) {
            builder.addContent(content);
        }
        return builder.build();
    }

    private static Map<String, String> buildAttrMap(
            String testId,
            String role,
            Map<String, String> approved
    ) {
        Map<String, String> map = new LinkedHashMap<>();
        if (approved != null) map.putAll(approved);
        if (testId != null && !testId.isBlank()) map.put("data-testid", testId);
        if (role != null && !role.isBlank()) map.put("role", role);
        return map;
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v) || v < 0.0) return 0.0;
        return Math.min(1.0, v);
    }
}
