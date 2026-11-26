package com.openautomate.service;

import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class Phase4ValidationAndDataProviderTest {

    private final TestCaseValidationService validationService = new TestCaseValidationService();

    @Test
    void validatesVariableNodesAndCompoundConditionGroupsWithRegexAndNumericGuards() {
        VariableNode validSet = new VariableNode();
        validSet.setId("v-set");
        validSet.setVariableName("expectedStatus");
        validSet.setOperation(VariableOperation.SET_VARIABLE);
        validSet.setValue("READY");

        VariableNode validCap = new VariableNode();
        validCap.setId("v-cap");
        validCap.setVariableName("badgeText");
        validCap.setOperation(VariableOperation.CAPTURE_TEXT);
        validCap.setObjectId("obj-badge");

        ConditionClause varClause = new ConditionClause();
        varClause.setConditionType(ConditionType.VARIABLE_COMPARE);
        varClause.setVariableName("badgeText");
        varClause.setOperator(ComparisonOperator.EQUALS);
        varClause.setExpectedValue("${expectedStatus}");

        ConditionClause regexClause = new ConditionClause();
        regexClause.setConditionType(ConditionType.URL_MATCHES_REGEX);
        regexClause.setExpectedValue("^https://example\\.com/orders/\\d+$");

        ConditionClause countClause = new ConditionClause();
        countClause.setConditionType(ConditionType.COUNT_COMPARE);
        countClause.setObjectId("obj-badge");
        countClause.setOperator(ComparisonOperator.GREATER_THAN_OR_EQUAL);
        countClause.setExpectedValue("1");

        ConditionGroup nestedGroup = new ConditionGroup();
        nestedGroup.setOperator(LogicalOperator.OR);
        nestedGroup.setClauses(List.of(regexClause, countClause));

        ConditionGroup rootGroup = new ConditionGroup();
        rootGroup.setOperator(LogicalOperator.AND);
        rootGroup.setClauses(List.of(varClause));
        rootGroup.setNestedGroups(List.of(nestedGroup));

        ConditionalBranch ifBranch = new ConditionalBranch();
        ifBranch.setBranchKey("if");
        ifBranch.setCondition(rootGroup);
        ifBranch.setNodes(List.of());

        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-1");
        cond.setBranches(List.of(ifBranch));

        TestCase validTc = new TestCase();
        validTc.setSchemaVersion("2.0");
        validTc.setName("Valid Phase 4 Flow");
        validTc.setNodes(List.of(validSet, validCap, cond));

        TestCaseValidationResult validRes = validationService.validate(validTc, Set.of("obj-badge"));
        assertThat(validRes.isValid()).isTrue();

        // Invalid: ReDoS regex + invalid numeric comparison + missing attributeName on CAPTURE_ATTRIBUTE
        VariableNode badAttrCap = new VariableNode();
        badAttrCap.setId("v-bad-attr");
        badAttrCap.setVariableName("attrVal");
        badAttrCap.setOperation(VariableOperation.CAPTURE_ATTRIBUTE);
        badAttrCap.setObjectId("obj-badge");

        ConditionClause badRegex = new ConditionClause();
        badRegex.setConditionType(ConditionType.URL_MATCHES_REGEX);
        badRegex.setExpectedValue("(a+)+$");

        ConditionClause badNum = new ConditionClause();
        badNum.setConditionType(ConditionType.COUNT_COMPARE);
        badNum.setObjectId("obj-badge");
        badNum.setOperator(ComparisonOperator.GREATER_THAN);
        badNum.setExpectedValue("abc");

        ConditionGroup badGroup = new ConditionGroup();
        badGroup.setOperator(LogicalOperator.AND);
        badGroup.setClauses(List.of(badRegex, badNum));

        ConditionalBranch badBranch = new ConditionalBranch();
        badBranch.setBranchKey("if");
        badBranch.setCondition(badGroup);

        ConditionalNode badCond = new ConditionalNode();
        badCond.setId("cond-bad");
        badCond.setBranches(List.of(badBranch));

        TestCase badTc = new TestCase();
        badTc.setSchemaVersion("2.0");
        badTc.setName("Invalid Phase 4 Flow");
        badTc.setNodes(List.of(badAttrCap, badCond));

        TestCaseValidationResult badRes = validationService.validate(badTc, Set.of("obj-badge"));
        assertThat(badRes.isValid()).isFalse();
        assertThat(badRes.getIssues()).anyMatch(i -> "v-bad-attr".equals(i.getAuthoredNodeId()) && "attributeName".equals(i.getField()));
        assertThat(badRes.getIssues()).anyMatch(i -> "cond-bad".equals(i.getAuthoredNodeId()) && i.getMessage().contains("Unsafe regex"));
        assertThat(badRes.getIssues()).anyMatch(i -> "cond-bad".equals(i.getAuthoredNodeId()) && i.getMessage().contains("valid number"));
    }
}
