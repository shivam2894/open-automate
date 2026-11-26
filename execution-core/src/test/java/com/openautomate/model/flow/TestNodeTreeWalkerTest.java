package com.openautomate.model.flow;

import com.openautomate.model.ActionType;
import com.openautomate.service.data.VariableInterpolator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TestNodeTreeWalkerTest {

    @Test
    void walksNestedHierarchyInDeterministicDepthFirstOrder() {
        ActionNode a1 = new ActionNode("a1", "Open", ActionType.OPEN_URL, null, Map.of("url", "${baseUrl}"));
        ActionNode a2 = new ActionNode("a2", "Then Click", ActionType.CLICK, "obj-1", Map.of());
        ActionNode a3 = new ActionNode("a3", "Else Type", ActionType.SET_TEXT, "obj-2", Map.of("text", "${username}"));
        ActionNode a4 = new ActionNode("a4", "Loop Type", ActionType.SET_TEXT, "obj-3", Map.of("text", "${item}"));

        ConditionalBranch ifBranch = new ConditionalBranch();
        ifBranch.setBranchKey("if");
        ifBranch.setNodes(List.of(a2));

        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-1");
        cond.setBranches(List.of(ifBranch));
        cond.setElseNodes(List.of(a3));

        LoopNode loop = new LoopNode();
        loop.setId("loop-1");
        loop.setLoopType(LoopType.FOR_COUNT);
        loop.setCount(3);
        loop.setBodyNodes(List.of(a4));

        List<TestNode> roots = List.of(a1, cond, loop);
        List<TestNodeTreeWalker.WalkedNode> walked = TestNodeTreeWalker.collectAllNodes(roots);

        assertThat(walked).extracting(w -> w.node().getId())
                .containsExactly("a1", "cond-1", "a2", "a3", "loop-1", "a4");
        assertThat(walked.get(2).path()).isEqualTo("nodes[1].branches[0].nodes[0]");
        assertThat(walked.get(2).branchKey()).isEqualTo("if");
        assertThat(walked.get(2).depth()).isEqualTo(1);
        assertThat(walked.get(3).path()).isEqualTo("nodes[1].elseNodes[0]");
        assertThat(walked.get(3).branchKey()).isEqualTo("else");
        assertThat(walked.get(5).path()).isEqualTo("nodes[2].bodyNodes[0]");

        assertThat(TestNodeTreeWalker.countTotalNodes(roots)).isEqualTo(6);
        assertThat(TestNodeTreeWalker.countActionNodes(roots)).isEqualTo(4);

        Set<String> vars = VariableInterpolator.extractVariableNamesFromNodes(roots);
        assertThat(vars).containsExactly("baseUrl", "username", "item");
    }
}
