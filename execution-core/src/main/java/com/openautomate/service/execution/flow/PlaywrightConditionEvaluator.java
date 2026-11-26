package com.openautomate.service.execution.flow;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.flow.ComparisonOperator;
import com.openautomate.model.flow.ConditionClause;
import com.openautomate.model.flow.ConditionGroup;
import com.openautomate.model.flow.ConditionType;
import com.openautomate.model.flow.LogicalOperator;
import com.openautomate.model.flow.MatchPolicy;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Shared Playwright-backed {@link ConditionEvaluator} supporting recursive compound
 * {@link ConditionGroup}s ({@code AND}/{@code OR}/{@code NOT} with strict short-circuiting),
 * runtime variable &amp; numeric/regex predicates, and strict tri-state semantics
 * ({@code TRUE}, {@code FALSE}, {@code EVALUATION_ERROR}).
 */
public class PlaywrightConditionEvaluator implements ConditionEvaluator {

    public static final int MAX_REGEX_LENGTH = 512;
    public static final int MAX_GROUP_DEPTH = 10;
    private static final Pattern REDOS_NESTED_QUANTIFIER_PATTERN =
            Pattern.compile("\\((?:[^()]*[+*]|[^()]*\\{\\d+,\\d*})[^()]*\\)\\s*(?:[+*]|\\{\\d+,\\d*})");

    private final PlaywrightLocatorResolver locatorResolver;
    private final VariableInterpolator variableInterpolator;

    public PlaywrightConditionEvaluator() {
        this(new PlaywrightLocatorResolver(), new VariableInterpolator());
    }

    public PlaywrightConditionEvaluator(
            PlaywrightLocatorResolver locatorResolver,
            VariableInterpolator variableInterpolator
    ) {
        this.locatorResolver = locatorResolver != null ? locatorResolver : new PlaywrightLocatorResolver();
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
    }

    @Override
    public ConditionEvaluationResult evaluate(ConditionGroup conditionGroup, FlowExecutionContext context) {
        return evaluateGroup(conditionGroup, context, 0);
    }

    private ConditionEvaluationResult evaluateGroup(
            ConditionGroup conditionGroup,
            FlowExecutionContext context,
            int groupDepth
    ) {
        if (conditionGroup == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITION_MISSING",
                    "Condition group is missing",
                    "Condition group is missing"
            );
        }
        if (groupDepth > MAX_GROUP_DEPTH) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITION_GROUP_DEPTH_EXCEEDED",
                    "Condition group nesting depth exceeds maximum of " + MAX_GROUP_DEPTH,
                    "Condition group nesting depth exceeded"
            );
        }

        List<ConditionClause> clauses = conditionGroup.getClauses();
        List<ConditionGroup> nestedGroups = conditionGroup.getNestedGroups();
        boolean hasClauses = clauses != null && !clauses.isEmpty();
        boolean hasNested = nestedGroups != null && !nestedGroups.isEmpty();

        if (!hasClauses && !hasNested) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITION_EMPTY",
                    "Condition group must contain at least one clause or nested group",
                    "Condition group is empty"
            );
        }

        LogicalOperator op = conditionGroup.getOperator();
        boolean isOr = op == LogicalOperator.OR;
        List<String> evaluatedSummaries = new ArrayList<>();
        boolean aggregateMatched = !isOr; // AND starts true; OR starts false

        if (hasClauses) {
            for (ConditionClause clause : clauses) {
                ConditionEvaluationResult clauseRes = evaluateClauseWithNegation(clause, context);
                if (clauseRes.isError()) {
                    return clauseRes;
                }
                evaluatedSummaries.add(clauseRes.getSummary());
                if (isOr && clauseRes.matched()) {
                    aggregateMatched = true;
                    return applyGroupNegation(conditionGroup, true,
                            buildGroupSummary(op, evaluatedSummaries, true, true));
                }
                if (!isOr && !clauseRes.matched()) {
                    aggregateMatched = false;
                    return applyGroupNegation(conditionGroup, false,
                            buildGroupSummary(op, evaluatedSummaries, false, true));
                }
            }
        }

        if (hasNested) {
            for (ConditionGroup nested : nestedGroups) {
                ConditionEvaluationResult nestedRes = evaluateGroup(nested, context, groupDepth + 1);
                if (nestedRes.isError()) {
                    return nestedRes;
                }
                evaluatedSummaries.add("(" + nestedRes.getSummary() + ")");
                if (isOr && nestedRes.matched()) {
                    aggregateMatched = true;
                    return applyGroupNegation(conditionGroup, true,
                            buildGroupSummary(op, evaluatedSummaries, true, true));
                }
                if (!isOr && !nestedRes.matched()) {
                    aggregateMatched = false;
                    return applyGroupNegation(conditionGroup, false,
                            buildGroupSummary(op, evaluatedSummaries, false, true));
                }
            }
        }

        String summary = evaluatedSummaries.size() == 1
                ? evaluatedSummaries.get(0)
                : buildGroupSummary(op, evaluatedSummaries, aggregateMatched, false);
        return applyGroupNegation(conditionGroup, aggregateMatched, summary);
    }

    private ConditionEvaluationResult evaluateClauseWithNegation(
            ConditionClause clause,
            FlowExecutionContext context
    ) {
        if (clause == null || clause.getConditionType() == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITION_TYPE_MISSING",
                    "Condition clause or conditionType is missing",
                    "Condition type is missing"
            );
        }
        ConditionEvaluationResult rawResult = evaluateSingleClause(clause, context);
        if (rawResult.isError()) {
            return rawResult;
        }
        if (!clause.isNegated()) {
            return rawResult;
        }
        boolean flipped = !rawResult.matched();
        String negatedSummary = "NOT (" + rawResult.getSummary() + ") -> " + flipped;
        return flipped
                ? ConditionEvaluationResult.ofTrue(negatedSummary)
                : ConditionEvaluationResult.ofFalse(negatedSummary);
    }

    private ConditionEvaluationResult applyGroupNegation(
            ConditionGroup group,
            boolean matched,
            String summary
    ) {
        if (!group.isNegated()) {
            return matched ? ConditionEvaluationResult.ofTrue(summary) : ConditionEvaluationResult.ofFalse(summary);
        }
        boolean flipped = !matched;
        String negatedSummary = "NOT (" + summary + ") -> " + flipped;
        return flipped ? ConditionEvaluationResult.ofTrue(negatedSummary) : ConditionEvaluationResult.ofFalse(negatedSummary);
    }

    private String buildGroupSummary(
            LogicalOperator op,
            List<String> parts,
            boolean result,
            boolean shortCircuited
    ) {
        String joiner = op == LogicalOperator.OR ? " OR " : " AND ";
        String base = String.join(joiner, parts);
        if (shortCircuited && parts.size() >= 1) {
            return "(" + base + ") [short-circuit] -> " + result;
        }
        return "(" + base + ") -> " + result;
    }

    private ConditionEvaluationResult evaluateSingleClause(ConditionClause clause, FlowExecutionContext context) {
        if (context == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_EXECUTION_CONTEXT",
                    "CONTEXT_MISSING",
                    "FlowExecutionContext is null",
                    "Execution context is unavailable"
            );
        }

        ExecutionVariableStack stack = context.getVariableStack();
        Map<String, String> vars = stack.flattenForInterpolation();
        Map<String, String> cols = context.getColumnMapping();
        String rawExpected = clause.getExpectedValue();
        String expected = rawExpected != null
                ? variableInterpolator.interpolate(rawExpected, vars, cols)
                : null;
        boolean expectedIsSensitive = containsSensitiveToken(rawExpected, stack);
        String attributeName = clause.getAttributeName() != null
                ? variableInterpolator.interpolate(clause.getAttributeName(), vars, cols)
                : null;
        boolean caseSensitive = clause.getCaseSensitive() == null || clause.getCaseSensitive();

        ConditionType type = clause.getConditionType();
        if (type == ConditionType.VARIABLE_COMPARE) {
            return evaluateVariableCompare(clause, expected, expectedIsSensitive, caseSensitive, stack, cols);
        }

        BrowserSessionContext session = context.getSessionContext();
        Page page = session != null ? session.getActivePage() : null;
        if (page == null || page.isClosed()) {
            return ConditionEvaluationResult.error(
                    "PAGE_CLOSED",
                    "CONDITION_PAGE_CLOSED",
                    "Browser page is null or closed during condition evaluation",
                    "Page unavailable or closed"
            );
        }

        return switch (type) {
            case URL_EQUALS -> evaluateUrlEquals(page, expected, caseSensitive);
            case URL_CONTAINS -> evaluateUrlContains(page, expected, caseSensitive);
            case URL_MATCHES_REGEX -> evaluateUrlMatchesRegex(page, expected, caseSensitive);
            case TITLE_CONTAINS -> evaluateTitleContains(page, expected, caseSensitive);
            case ELEMENT_EXISTS,
                    ELEMENT_NOT_EXISTS,
                    ELEMENT_VISIBLE,
                    ELEMENT_NOT_VISIBLE,
                    ELEMENT_HIDDEN,
                    ELEMENT_ENABLED,
                    ELEMENT_DISABLED,
                    ELEMENT_CHECKED,
                    ELEMENT_TEXT_EQUALS,
                    TEXT_EQUALS,
                    ELEMENT_TEXT_CONTAINS,
                    TEXT_CONTAINS,
                    TEXT_MATCHES_REGEX,
                    ELEMENT_VALUE_EQUALS,
                    ELEMENT_ATTRIBUTE_EQUALS,
                    ATTRIBUTE_EQUALS,
                    COUNT_COMPARE -> evaluateElementPredicate(
                    type, clause, expected, expectedIsSensitive, attributeName, caseSensitive, page, session, context);
            default -> ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "UNSUPPORTED_CONDITION_TYPE",
                    "Unsupported condition type: " + type,
                    "Unsupported condition type: " + type
            );
        };
    }

    private ConditionEvaluationResult evaluateUrlEquals(Page page, String expected, boolean caseSensitive) {
        if (expected == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    "URL_EQUALS requires an expectedValue",
                    "Missing expectedValue for URL_EQUALS"
            );
        }
        try {
            String actualUrl = page.url();
            boolean match = caseSensitive ? expected.equals(actualUrl) : expected.equalsIgnoreCase(actualUrl);
            String summary = "URL_EQUALS('" + expected + "') [actual='" + actualUrl + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(summary) : ConditionEvaluationResult.ofFalse(summary);
        } catch (PlaywrightException ex) {
            return ConditionEvaluationResult.error(
                    "CONDITION_EVALUATION_FAILED",
                    "URL_EVALUATION_ERROR",
                    "Failed to read page URL: " + ex.getMessage(),
                    "Failed to read page URL"
            );
        }
    }

    private ConditionEvaluationResult evaluateUrlContains(Page page, String expected, boolean caseSensitive) {
        if (expected == null || expected.isEmpty()) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    "URL_CONTAINS requires a non-empty expectedValue",
                    "Missing expectedValue for URL_CONTAINS"
            );
        }
        try {
            String actualUrl = page.url();
            boolean match;
            if (actualUrl == null) {
                match = false;
            } else if (caseSensitive) {
                match = actualUrl.contains(expected);
            } else {
                match = actualUrl.toLowerCase().contains(expected.toLowerCase());
            }
            String summary = "URL_CONTAINS('" + expected + "') [actual='" + actualUrl + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(summary) : ConditionEvaluationResult.ofFalse(summary);
        } catch (PlaywrightException ex) {
            return ConditionEvaluationResult.error(
                    "CONDITION_EVALUATION_FAILED",
                    "URL_EVALUATION_ERROR",
                    "Failed to read page URL: " + ex.getMessage(),
                    "Failed to read page URL"
            );
        }
    }

    private ConditionEvaluationResult evaluateVariableCompare(
            ConditionClause clause,
            String expected,
            boolean expectedIsSensitive,
            boolean caseSensitive,
            ExecutionVariableStack stack,
            Map<String, String> columnMapping
    ) {
        String varName = clause.getVariableName() != null ? clause.getVariableName().trim() : "";
        if (varName.isBlank()) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "VARIABLE_NAME_MISSING",
                    "VARIABLE_COMPARE requires variableName",
                    "Missing variableName for VARIABLE_COMPARE"
            );
        }

        ComparisonOperator op = clause.getOperator() != null ? clause.getOperator() : ComparisonOperator.EQUALS;
        boolean varIsSensitive = stack.isSensitive(varName) || expectedIsSensitive;

        // Resolve from ExecutionVariableStack first, then columnMapping fallback
        String actual = stack.get(varName);
        if (actual == null && columnMapping != null && columnMapping.containsKey(varName)) {
            actual = stack.get(columnMapping.get(varName));
        }

        String displayActual = varIsSensitive ? "[PROTECTED]" : (actual != null ? actual : "<null>");
        String displayExpected = varIsSensitive ? "[PROTECTED]" : (expected != null ? expected : "<null>");

        if (op == ComparisonOperator.IS_EMPTY) {
            boolean match = actual == null || actual.isEmpty();
            String s = "VARIABLE_COMPARE(" + varName + " IS_EMPTY) [actual='" + displayActual + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
        }
        if (op == ComparisonOperator.IS_NOT_EMPTY) {
            boolean match = actual != null && !actual.isEmpty();
            String s = "VARIABLE_COMPARE(" + varName + " IS_NOT_EMPTY) [actual='" + displayActual + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
        }

        if (actual == null) {
            if (op == ComparisonOperator.GREATER_THAN
                    || op == ComparisonOperator.GREATER_THAN_OR_EQUAL
                    || op == ComparisonOperator.LESS_THAN
                    || op == ComparisonOperator.LESS_THAN_OR_EQUAL) {
                return ConditionEvaluationResult.error(
                        "INVALID_NUMERIC_COMPARISON",
                        "VARIABLE_MISSING_FOR_NUMERIC",
                        "Variable '" + varName + "' is not defined for numeric comparison " + op,
                        "Undefined variable '" + varName + "' for numeric comparison"
                );
            }
            if (op == ComparisonOperator.NOT_EQUALS || op == ComparisonOperator.NOT_CONTAINS) {
                String s = "VARIABLE_COMPARE(" + varName + " " + op + " '" + displayExpected + "') [actual=<null>] -> true";
                return ConditionEvaluationResult.ofTrue(s);
            }
            String s = "VARIABLE_COMPARE(" + varName + " " + op + " '" + displayExpected + "') [actual=<null>] -> false";
            return ConditionEvaluationResult.ofFalse(s);
        }

        if (expected == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    "VARIABLE_COMPARE with operator " + op + " requires expectedValue",
                    "Missing expectedValue for VARIABLE_COMPARE"
            );
        }

        try {
            boolean match = evaluateComparison(actual, expected, op, caseSensitive);
            String s = "VARIABLE_COMPARE(" + varName + " " + op + " '" + displayExpected + "') [actual='" + displayActual + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
        } catch (IllegalArgumentException ex) {
            String code = (op == ComparisonOperator.MATCHES_REGEX) ? "INVALID_REGEX_PATTERN" : "INVALID_NUMERIC_COMPARISON";
            String cat = (op == ComparisonOperator.MATCHES_REGEX) ? "INVALID_CONDITION_PARAMETER" : "INVALID_NUMERIC_COMPARISON";
            return ConditionEvaluationResult.error(cat, code, ex.getMessage(), ex.getMessage());
        }
    }

    private ConditionEvaluationResult evaluateUrlMatchesRegex(Page page, String expected, boolean caseSensitive) {
        if (expected == null || expected.isEmpty()) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    "URL_MATCHES_REGEX requires a non-empty regex pattern",
                    "Missing regex pattern for URL_MATCHES_REGEX"
            );
        }
        try {
            Pattern pattern = compileSafeRegex(expected, caseSensitive);
            String actualUrl = page.url();
            boolean match = actualUrl != null && pattern.matcher(actualUrl).find();
            String s = "URL_MATCHES_REGEX('" + expected + "') [actual='" + actualUrl + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
        } catch (IllegalArgumentException ex) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "INVALID_REGEX_PATTERN",
                    ex.getMessage(),
                    ex.getMessage()
            );
        } catch (PlaywrightException ex) {
            return ConditionEvaluationResult.error(
                    "CONDITION_EVALUATION_FAILED",
                    "URL_EVALUATION_ERROR",
                    "Failed to read page URL: " + ex.getMessage(),
                    "Failed to read page URL"
            );
        }
    }

    private ConditionEvaluationResult evaluateTitleContains(Page page, String expected, boolean caseSensitive) {
        if (expected == null || expected.isEmpty()) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    "TITLE_CONTAINS requires a non-empty expectedValue",
                    "Missing expectedValue for TITLE_CONTAINS"
            );
        }
        try {
            String actualTitle = page.title();
            boolean match = actualTitle != null && (caseSensitive
                    ? actualTitle.contains(expected)
                    : actualTitle.toLowerCase().contains(expected.toLowerCase()));
            String s = "TITLE_CONTAINS('" + expected + "') [actual='" + actualTitle + "'] -> " + match;
            return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
        } catch (PlaywrightException ex) {
            return ConditionEvaluationResult.error(
                    "CONDITION_EVALUATION_FAILED",
                    "TITLE_EVALUATION_ERROR",
                    "Failed to read page title: " + ex.getMessage(),
                    "Failed to read page title"
            );
        }
    }

    private ConditionEvaluationResult evaluateElementPredicate(
            ConditionType type,
            ConditionClause clause,
            String expected,
            boolean expectedIsSensitive,
            String attributeName,
            boolean caseSensitive,
            Page page,
            BrowserSessionContext session,
            FlowExecutionContext context
    ) {
        // Validate parameter prerequisites before DOM inspection
        if ((type == ConditionType.ELEMENT_TEXT_EQUALS || type == ConditionType.TEXT_EQUALS
                || type == ConditionType.ELEMENT_TEXT_CONTAINS || type == ConditionType.TEXT_CONTAINS
                || type == ConditionType.TEXT_MATCHES_REGEX
                || type == ConditionType.ELEMENT_VALUE_EQUALS
                || type == ConditionType.COUNT_COMPARE) && expected == null) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "EXPECTED_VALUE_MISSING",
                    type + " requires expectedValue",
                    "Missing expectedValue for " + type
            );
        }
        if ((type == ConditionType.ELEMENT_ATTRIBUTE_EQUALS || type == ConditionType.ATTRIBUTE_EQUALS)
                && (attributeName == null || attributeName.isBlank() || expected == null)) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "ATTRIBUTE_PARAMETER_MISSING",
                    type + " requires both attributeName and expectedValue",
                    "Missing attributeName or expectedValue for " + type
            );
        }

        String objectId = clause.getObjectId();
        if (objectId == null || objectId.isBlank()) {
            return ConditionEvaluationResult.error(
                    "MISSING_OBJECT_DEFINITION",
                    "CONDITION_MISSING_OBJECT_ID",
                    "Element condition '" + type + "' requires an objectId",
                    "Missing objectId for " + type
            );
        }

        TestObjectResolver resolver = context.getObjectResolver();
        TestObject targetObject = resolver != null ? resolver.resolveObject(objectId) : null;
        if (targetObject == null) {
            return ConditionEvaluationResult.error(
                    "MISSING_OBJECT_DEFINITION",
                    "CONDITION_OBJECT_NOT_FOUND",
                    "Target TestObject '" + objectId + "' could not be resolved",
                    "Missing object '" + objectId + "'"
            );
        }

        ScopedLocator scoped;
        try {
            scoped = locatorResolver.buildScopedLocator(page, session, targetObject, 0L);
        } catch (LocatorResolutionException ex) {
            String cat = ex.getCategory() != null ? ex.getCategory().name() : "LOCATOR_RESOLUTION_ERROR";
            String code = ex.getDiagnosticCode() != null ? ex.getDiagnosticCode() : "CONDITION_LOCATOR_ERROR";
            return ConditionEvaluationResult.error(cat, code, ex.getMessage(), ex.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ConditionEvaluationResult.error(
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITION_LOCATOR_INVALID",
                    ex.getMessage(),
                    ex.getMessage()
            );
        }

        List<TestObjectLocator> candidates = scoped.getEnabledLocators();
        if (candidates == null || candidates.isEmpty()) {
            return ConditionEvaluationResult.error(
                    "MISSING_OBJECT_DEFINITION",
                    "NO_ENABLED_LOCATORS",
                    "TestObject '" + targetObject.getName() + "' has no enabled locators",
                    "No enabled locators for '" + targetObject.getName() + "'"
            );
        }

        Locator matchedLocator = null;
        int matchedCount = 0;
        for (TestObjectLocator locDef : candidates) {
            Locator candidate = scoped.getLocator(locDef);
            if (candidate == null) {
                continue;
            }
            try {
                int count = candidate.count();
                if (count > 0) {
                    matchedLocator = candidate;
                    matchedCount = count;
                    break;
                }
            } catch (PlaywrightException ex) {
                if (page.isClosed()) {
                    return ConditionEvaluationResult.error(
                            "PAGE_CLOSED",
                            "CONDITION_PAGE_CLOSED",
                            "Browser page closed during locator evaluation",
                            "Page closed during condition evaluation"
                    );
                }
                return ConditionEvaluationResult.error(
                        "CONDITION_EVALUATION_FAILED",
                        "LOCATOR_EVALUATION_ERROR",
                        "Locator evaluation failed for '" + targetObject.getName() + "': " + ex.getMessage(),
                        "Locator evaluation error"
                );
            }
        }

        String objLabel = targetObject.getName() != null ? targetObject.getName() : objectId;
        MatchPolicy matchPolicy = clause.getMatchPolicy();

        // Check absent element (count == 0)
        if (matchedLocator == null || matchedCount == 0) {
            if (type == ConditionType.COUNT_COMPARE) {
                ComparisonOperator op = clause.getOperator() != null ? clause.getOperator() : ComparisonOperator.EQUALS;
                try {
                    boolean match = evaluateComparison("0", expected, op, caseSensitive);
                    String s = "COUNT_COMPARE('" + objLabel + "' " + op + " " + expected + ") [actual=0] -> " + match;
                    return match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                } catch (IllegalArgumentException ex) {
                    return ConditionEvaluationResult.error(
                            "INVALID_NUMERIC_COMPARISON",
                            "INVALID_NUMERIC_COMPARISON",
                            ex.getMessage(),
                            ex.getMessage()
                    );
                }
            }
            return switch (type) {
                case ELEMENT_NOT_EXISTS -> ConditionEvaluationResult.ofTrue(
                        "ELEMENT_NOT_EXISTS('" + objLabel + "') -> true (count=0)");
                case ELEMENT_NOT_VISIBLE, ELEMENT_HIDDEN -> ConditionEvaluationResult.ofTrue(
                        type + "('" + objLabel + "') -> true (absent/hidden)");
                default -> ConditionEvaluationResult.ofFalse(
                        type + "('" + objLabel + "') -> false (count=0)");
            };
        }

        // Strict ambiguity check when multiple elements match
        boolean requiresUnique = matchPolicy == MatchPolicy.SINGLE
                || (matchPolicy == null
                        && type != ConditionType.ELEMENT_EXISTS
                        && type != ConditionType.ELEMENT_NOT_EXISTS
                        && type != ConditionType.COUNT_COMPARE);
        if (matchedCount > 1 && requiresUnique) {
            return ConditionEvaluationResult.error(
                    "LOCATOR_AMBIGUOUS",
                    "CONDITION_LOCATOR_AMBIGUOUS",
                    "Ambiguous match: '" + objLabel + "' matched " + matchedCount + " elements for " + type,
                    "Ambiguous match (" + matchedCount + " elements) for '" + objLabel + "'"
            );
        }

        Locator target = matchedCount > 1 ? matchedLocator.first() : matchedLocator;

        try {
            return switch (type) {
                case ELEMENT_EXISTS -> ConditionEvaluationResult.ofTrue(
                        "ELEMENT_EXISTS('" + objLabel + "') -> true (count=" + matchedCount + ")");
                case ELEMENT_NOT_EXISTS -> ConditionEvaluationResult.ofFalse(
                        "ELEMENT_NOT_EXISTS('" + objLabel + "') -> false (count=" + matchedCount + ")");
                case ELEMENT_VISIBLE -> {
                    boolean visible = target.isVisible();
                    String s = "ELEMENT_VISIBLE('" + objLabel + "') -> " + visible;
                    yield visible ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_NOT_VISIBLE, ELEMENT_HIDDEN -> {
                    boolean notVisible = !target.isVisible();
                    String s = type + "('" + objLabel + "') -> " + notVisible;
                    yield notVisible ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_ENABLED -> {
                    boolean enabled = target.isEnabled();
                    String s = "ELEMENT_ENABLED('" + objLabel + "') -> " + enabled;
                    yield enabled ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_DISABLED -> {
                    boolean disabled = target.isDisabled();
                    String s = "ELEMENT_DISABLED('" + objLabel + "') -> " + disabled;
                    yield disabled ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_CHECKED -> {
                    boolean checked = target.isChecked();
                    String s = "ELEMENT_CHECKED('" + objLabel + "') -> " + checked;
                    yield checked ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case COUNT_COMPARE -> {
                    ComparisonOperator op = clause.getOperator() != null ? clause.getOperator() : ComparisonOperator.EQUALS;
                    try {
                        boolean match = evaluateComparison(String.valueOf(matchedCount), expected, op, caseSensitive);
                        String s = "COUNT_COMPARE('" + objLabel + "' " + op + " " + expected + ") [actual=" + matchedCount + "] -> " + match;
                        yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                    } catch (IllegalArgumentException ex) {
                        yield ConditionEvaluationResult.error(
                                "INVALID_NUMERIC_COMPARISON",
                                "INVALID_NUMERIC_COMPARISON",
                                ex.getMessage(),
                                ex.getMessage()
                        );
                    }
                }
                case ELEMENT_TEXT_EQUALS, TEXT_EQUALS -> {
                    String actual = readElementText(target);
                    boolean match = actual != null && (caseSensitive ? expected.equals(actual) : expected.equalsIgnoreCase(actual));
                    String dispExp = expectedIsSensitive ? "[PROTECTED]" : expected;
                    String s = type + "('" + objLabel + "', '" + dispExp + "') [actual='" + actual + "'] -> " + match;
                    yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_TEXT_CONTAINS, TEXT_CONTAINS -> {
                    String actual = readElementText(target);
                    boolean match = actual != null && (caseSensitive
                            ? actual.contains(expected)
                            : actual.toLowerCase().contains(expected.toLowerCase()));
                    String dispExp = expectedIsSensitive ? "[PROTECTED]" : expected;
                    String s = type + "('" + objLabel + "', '" + dispExp + "') [actual='" + actual + "'] -> " + match;
                    yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case TEXT_MATCHES_REGEX -> {
                    String actual = readElementText(target);
                    try {
                        Pattern pattern = compileSafeRegex(expected, caseSensitive);
                        boolean match = actual != null && pattern.matcher(actual).find();
                        String s = "TEXT_MATCHES_REGEX('" + objLabel + "', '" + expected + "') [actual='" + actual + "'] -> " + match;
                        yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                    } catch (IllegalArgumentException ex) {
                        yield ConditionEvaluationResult.error(
                                "INVALID_CONDITION_PARAMETER",
                                "INVALID_REGEX_PATTERN",
                                ex.getMessage(),
                                ex.getMessage()
                        );
                    }
                }
                case ELEMENT_VALUE_EQUALS -> {
                    String actual = target.inputValue();
                    boolean match = actual != null && (caseSensitive ? expected.equals(actual) : expected.equalsIgnoreCase(actual));
                    String s = "ELEMENT_VALUE_EQUALS('" + objLabel + "', '" + expected + "') [actual='" + actual + "'] -> " + match;
                    yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                case ELEMENT_ATTRIBUTE_EQUALS, ATTRIBUTE_EQUALS -> {
                    String actual = target.getAttribute(attributeName);
                    boolean match = actual != null && (caseSensitive ? expected.equals(actual) : expected.equalsIgnoreCase(actual));
                    String s = type + "('" + objLabel + "'@" + attributeName + ", '" + expected + "') [actual='" + actual + "'] -> " + match;
                    yield match ? ConditionEvaluationResult.ofTrue(s) : ConditionEvaluationResult.ofFalse(s);
                }
                default -> ConditionEvaluationResult.error(
                        "INVALID_CONDITION_PARAMETER",
                        "UNSUPPORTED_CONDITION_TYPE",
                        "Unsupported condition type: " + type,
                        "Unsupported condition type: " + type
                );
            };
        } catch (PlaywrightException ex) {
            if (page.isClosed()) {
                return ConditionEvaluationResult.error(
                        "PAGE_CLOSED",
                        "CONDITION_PAGE_CLOSED",
                        "Browser page closed during condition evaluation: " + ex.getMessage(),
                        "Page closed during condition evaluation"
                );
            }
            return ConditionEvaluationResult.error(
                    "CONDITION_EVALUATION_FAILED",
                    "PLAYWRIGHT_EVALUATION_ERROR",
                    "Playwright error evaluating " + type + " on '" + objLabel + "': " + ex.getMessage(),
                    "Condition evaluation failed on '" + objLabel + "'"
            );
        }
    }

    private String readElementText(Locator target) {
        String text = target.textContent();
        return text != null ? text.trim() : "";
    }

    private boolean evaluateComparison(
            String actual,
            String expected,
            ComparisonOperator op,
            boolean caseSensitive
    ) {
        return switch (op) {
            case EQUALS -> caseSensitive ? actual.equals(expected) : actual.equalsIgnoreCase(expected);
            case NOT_EQUALS -> !(caseSensitive ? actual.equals(expected) : actual.equalsIgnoreCase(expected));
            case CONTAINS -> caseSensitive ? actual.contains(expected) : actual.toLowerCase().contains(expected.toLowerCase());
            case NOT_CONTAINS -> !(caseSensitive ? actual.contains(expected) : actual.toLowerCase().contains(expected.toLowerCase()));
            case MATCHES_REGEX -> compileSafeRegex(expected, caseSensitive).matcher(actual).find();
            case GREATER_THAN, GREATER_THAN_OR_EQUAL, LESS_THAN, LESS_THAN_OR_EQUAL -> {
                BigDecimal a = parseNumber(actual, "actual");
                BigDecimal b = parseNumber(expected, "expected");
                int cmp = a.compareTo(b);
                yield switch (op) {
                    case GREATER_THAN -> cmp > 0;
                    case GREATER_THAN_OR_EQUAL -> cmp >= 0;
                    case LESS_THAN -> cmp < 0;
                    case LESS_THAN_OR_EQUAL -> cmp <= 0;
                    default -> false;
                };
            }
            case IS_EMPTY -> actual.isEmpty();
            case IS_NOT_EMPTY -> !actual.isEmpty();
        };
    }

    private BigDecimal parseNumber(String value, String role) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Cannot parse blank " + role + " value as number");
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid numeric " + role + " value: '" + value + "'");
        }
    }

    public static Pattern compileSafeRegex(String regex, boolean caseSensitive) {
        if (regex == null || regex.isEmpty()) {
            throw new IllegalArgumentException("Regex pattern cannot be empty");
        }
        if (regex.length() > MAX_REGEX_LENGTH) {
            throw new IllegalArgumentException(
                    "Regex pattern length " + regex.length() + " exceeds maximum allowed length of " + MAX_REGEX_LENGTH);
        }
        if (REDOS_NESTED_QUANTIFIER_PATTERN.matcher(regex).find()) {
            throw new IllegalArgumentException(
                    "Unsafe regex pattern rejected (nested quantifiers risk ReDoS): " + regex);
        }
        try {
            int flags = caseSensitive ? 0 : Pattern.CASE_INSENSITIVE;
            return Pattern.compile(regex, flags);
        } catch (PatternSyntaxException ex) {
            throw new IllegalArgumentException("Invalid regex syntax: " + ex.getDescription());
        }
    }

    private boolean containsSensitiveToken(String rawVal, ExecutionVariableStack stack) {
        if (rawVal == null || !rawVal.contains("{")) {
            return false;
        }
        for (String key : stack.getSensitiveKeys()) {
            if (rawVal.contains("${" + key + "}") || rawVal.contains("${data." + key + "}")) {
                return true;
            }
        }
        return false;
    }
}
