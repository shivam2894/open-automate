package com.openautomate.service;

import com.openautomate.model.ActionType;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class Phase6ValidationTest {

    private final TestCaseValidationService validationService = new TestCaseValidationService();

    @Test
    void validatesLoopAndLoopControlNodesAndRejectsInvalidPlacementOrBounds() {
        ConditionClause c = new ConditionClause();
        c.setConditionType(ConditionType.ELEMENT_VISIBLE);
        c.setObjectId("obj-next");
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));

        LoopControlNode brkInside = new LoopControlNode();
        brkInside.setId("brk-in");
        brkInside.setControlType(LoopControlType.BREAK);

        ConditionalNode innerCond = new ConditionalNode();
        innerCond.setId("cond-in");
        ConditionalBranch branch = new ConditionalBranch();
        branch.setBranchKey("if");
        branch.setCondition(g);
        branch.setNodes(List.of(brkInside));
        innerCond.setBranches(List.of(branch));

        LoopNode validWhile = new LoopNode();
        validWhile.setId("loop-while");
        validWhile.setLoopType(LoopType.WHILE);
        validWhile.setCondition(g);
        validWhile.setMaxIterations(10);
        validWhile.setBodyNodes(List.of(
                new ActionNode("a1", "Click Next", ActionType.CLICK, "obj-next", Map.of()),
                innerCond
        ));

        LoopNode validForEach = new LoopNode();
        validForEach.setId("loop-fe");
        validForEach.setLoopType(LoopType.FOR_EACH);
        validForEach.setCollectionVariable("rows");
        validForEach.setItemVariable("row");
        validForEach.setIndexVariable("i");
        validForEach.setMaxIterations(25);
        validForEach.setBodyNodes(List.of(new ActionNode("a2", "Click Row", ActionType.CLICK, "obj-next", Map.of())));

        TestCase validTc = new TestCase();
        validTc.setSchemaVersion("2.0");
        validTc.setName("Valid Phase 6 Flow");
        validTc.setNodes(List.of(validWhile, validForEach));

        TestCaseValidationResult okRes = validationService.validate(validTc, Set.of("obj-next"));
        assertThat(okRes.isValid()).isTrue();

        // Invalid: BREAK outside loop, WHILE missing condition, FOR_EACH missing item/collection, maxIterations > 1000, empty body
        LoopControlNode brkOutside = new LoopControlNode();
        brkOutside.setId("brk-out");
        brkOutside.setControlType(LoopControlType.BREAK);

        LoopNode badWhile = new LoopNode();
        badWhile.setId("bad-while");
        badWhile.setLoopType(LoopType.WHILE);
        badWhile.setMaxIterations(2000);

        LoopNode badForEach = new LoopNode();
        badForEach.setId("bad-fe");
        badForEach.setLoopType(LoopType.FOR_EACH);
        badForEach.setBodyNodes(List.of(new ActionNode("a3", "Click", ActionType.CLICK, "obj-next", Map.of())));

        TestCase badTc = new TestCase();
        badTc.setSchemaVersion("2.0");
        badTc.setName("Invalid Phase 6 Flow");
        badTc.setNodes(List.of(brkOutside, badWhile, badForEach));

        TestCaseValidationResult badRes = validationService.validate(badTc, Set.of("obj-next"));
        assertThat(badRes.isValid()).isFalse();
        assertThat(badRes.getIssues()).anyMatch(i -> "brk-out".equals(i.getAuthoredNodeId()) && i.getMessage().contains("enclosing LoopNode"));
        assertThat(badRes.getIssues()).anyMatch(i -> "bad-while".equals(i.getAuthoredNodeId()) && "condition".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "bad-while".equals(i.getAuthoredNodeId()) && "maxIterations".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "bad-while".equals(i.getAuthoredNodeId()) && "bodyNodes".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "bad-fe".equals(i.getAuthoredNodeId()) && "collectionVariable".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "bad-fe".equals(i.getAuthoredNodeId()) && "itemVariable".equals(i.getField()));
    }
}
