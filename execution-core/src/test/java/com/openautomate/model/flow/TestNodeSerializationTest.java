package com.openautomate.model.flow;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.ActionType;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TestNodeSerializationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void roundTripsActionNodeAndPolymorphicHierarchy() {
        ActionNode open = new ActionNode("n-1", "Open App", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"));
        ConditionalNode cond = new ConditionalNode();
        cond.setId("n-2");
        cond.setName("If banner exists");

        ConditionClause clause = new ConditionClause();
        clause.setConditionType(ConditionType.ELEMENT_EXISTS);
        clause.setObjectId("obj-banner");
        ConditionGroup group = new ConditionGroup();
        group.setClauses(List.of(clause));

        ConditionalBranch branch = new ConditionalBranch();
        branch.setBranchKey("if");
        branch.setLabel("Banner Visible");
        branch.setCondition(group);
        branch.setNodes(List.of(new ActionNode("n-3", "Close Banner", ActionType.CLICK, "obj-close", Map.of())));
        cond.setBranches(List.of(branch));

        List<TestNode> original = List.of(open, cond);
        String json = objectMapper.writeValueAsString(original);

        assertThat(json).contains("\"nodeType\":\"ACTION\"");
        assertThat(json).contains("\"nodeType\":\"CONDITIONAL\"");
        // Ensure no duplicate nodeType property emitted
        assertThat(json.split("\"nodeType\"")).hasSize(4); // 3 nodes total => 3 occurrences => split size 4

        List<TestNode> restored = objectMapper.readValue(json, new TypeReference<List<TestNode>>() {});
        assertThat(restored).hasSize(2);
        assertThat(restored.get(0)).isInstanceOf(ActionNode.class);
        assertThat(((ActionNode) restored.get(0)).getAction()).isEqualTo(ActionType.OPEN_URL);
        assertThat(restored.get(1)).isInstanceOf(ConditionalNode.class);
        ConditionalNode restoredCond = (ConditionalNode) restored.get(1);
        assertThat(restoredCond.getBranches()).hasSize(1);
        assertThat(restoredCond.getBranches().get(0).getNodes().get(0)).isInstanceOf(ActionNode.class);
    }

    @Test
    void serializesAndDeserializesAssignmentPayloadWithCanonicalNodes() {
        ActionNode action = new ActionNode("n-10", "Click Submit", ActionType.CLICK, "obj-submit", Map.of());
        ExecutionAssignmentPackage.TestCasePayloadDto tc =
                new ExecutionAssignmentPackage.TestCasePayloadDto("tc-1", "Canonical Test", List.of(action));

        String json = objectMapper.writeValueAsString(tc);
        assertThat(json).contains("\"nodes\"");
        assertThat(json).doesNotContain("\"steps\"");

        ExecutionAssignmentPackage.TestCasePayloadDto deserialized =
                objectMapper.readValue(json, ExecutionAssignmentPackage.TestCasePayloadDto.class);
        assertThat(deserialized.getNodes()).hasSize(1);
        assertThat(deserialized.getNodes().get(0)).isInstanceOf(ActionNode.class);
    }
}
