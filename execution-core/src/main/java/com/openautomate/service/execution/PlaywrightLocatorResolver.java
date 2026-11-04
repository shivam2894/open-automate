package com.openautomate.service.execution;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Resolves a declarative TestObject into a concrete Playwright Locator by executing
 * the configured locators in ascending priority order with bounded timeouts and fallback diagnostics.
 */
@Component
public class PlaywrightLocatorResolver {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightLocatorResolver.class);

    // Regex to parse ROLE expressions like "button[name='Submit']" or "heading[name=\"Title\"]" or "button"
    private static final Pattern ROLE_PATTERN = Pattern.compile("^([a-zA-Z0-9_-]+)(?:\\[name=['\"](.*)['\"]\\])?$");

    /**
     * Resolves an element on the given page using the enabled locators of the TestObject in priority order.
     *
     * @param page             the active Playwright page
     * @param testObject       the object definition to resolve
     * @param requireUnique    whether the operation requires exactly one element (e.g. click, fill)
     * @param overallTimeoutMs maximum timeout budget for locator attempts
     * @return ResolvedLocator containing the matched locator and metadata
     * @throws LocatorResolutionException if no enabled locator resolves a usable element
     */
    public ResolvedLocator resolve(Page page, TestObject testObject, boolean requireUnique, int overallTimeoutMs) {
        if (testObject == null) {
            throw new IllegalArgumentException("TestObject cannot be null.");
        }

        List<TestObjectLocator> enabledLocators = testObject.getLocators() != null
                ? testObject.getLocators().stream()
                .filter(TestObjectLocator::isEnabled)
                .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                .collect(Collectors.toList())
                : List.of();

        if (enabledLocators.isEmpty()) {
            throw new LocatorResolutionException(
                    testObject.getId(),
                    testObject.getName(),
                    "Object '" + testObject.getName() + "' has no enabled locators configured.",
                    List.of()
            );
        }

        // Bounded per-locator resolution timeout: divide overall timeout across enabled locators, minimum 1000ms, max 4000ms
        int perLocatorTimeoutMs = Math.max(1000, Math.min(4000, overallTimeoutMs / enabledLocators.size()));
        List<String> diagnostics = new ArrayList<>();
        List<com.openautomate.model.execution.LocatorAttempt> locatorAttempts = new ArrayList<>();

        for (TestObjectLocator loc : enabledLocators) {
            String strategyLabel = String.format("[Priority %d] %s: \"%s\"", loc.getPriority(), loc.getStrategy(), loc.getValue());
            try {
                Locator playwrightLocator = createLocator(page, loc);
                if (playwrightLocator == null) {
                    log.debug("Locator strategy returned null for object '{}' ({}): {}", testObject.getName(), testObject.getId(), strategyLabel);
                    diagnostics.add(strategyLabel + " -> Strategy returned null locator");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "ERROR", "Strategy returned null locator"));
                    continue;
                }

                // Wait for element to attach within bounded timeout
                playwrightLocator.first().waitFor(new Locator.WaitForOptions()
                        .setTimeout(perLocatorTimeoutMs)
                        .setState(WaitForSelectorState.ATTACHED));

                int count = playwrightLocator.count();
                if (count == 0) {
                    log.debug("Locator attempt found 0 elements for object '{}' ({}): {}", testObject.getName(), testObject.getId(), strategyLabel);
                    diagnostics.add(strategyLabel + " -> 0 elements found on page");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "NOT_FOUND", "0 elements found on page"));
                    continue;
                }

                if (requireUnique && count > 1) {
                    log.debug("Locator attempt matched {} elements (ambiguous, uniqueness required) for object '{}' ({}): {}", count, testObject.getName(), testObject.getId(), strategyLabel);
                    diagnostics.add(strategyLabel + " -> Ambiguous (" + count + " elements matched, uniqueness required)");
                    locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                            loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                            loc.getValue(), "AMBIGUOUS", count + " elements matched on page (uniqueness required)"));
                    // If multiple elements match and uniqueness is required, proceed to next priority locator
                    continue;
                }

                log.debug("Successfully resolved object '{}' ({}) via {}", testObject.getName(), testObject.getId(), strategyLabel);
                return new ResolvedLocator(playwrightLocator, loc, testObject);

            } catch (TimeoutError te) {
                String timeoutMsg = "Timed out after " + perLocatorTimeoutMs + "ms (element not found in DOM)";
                log.debug("Locator attempt timed out for object '{}' ({}): {} ({})", testObject.getName(), testObject.getId(), strategyLabel, timeoutMsg);
                diagnostics.add(strategyLabel + " -> " + timeoutMsg);
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "TIMEOUT", timeoutMsg));
            } catch (Exception ex) {
                log.debug("Locator attempt error for object '{}' ({}): {} ({})", testObject.getName(), testObject.getId(), strategyLabel, ex.getMessage());
                diagnostics.add(strategyLabel + " -> Error: " + ex.getMessage());
                locatorAttempts.add(new com.openautomate.model.execution.LocatorAttempt(
                        loc.getPriority(), loc.getStrategy() != null ? loc.getStrategy().name() : "UNKNOWN",
                        loc.getValue(), "ERROR", ex.getMessage()));
            }
        }

        String diagnosticSummary = String.join("; ", diagnostics);
        log.warn("Failed to resolve object '{}' ({}) using {} enabled locator(s): {}",
                testObject.getName(), testObject.getId(), enabledLocators.size(), diagnosticSummary);
        String message = String.format("Failed to resolve object '%s' (%s) using %d enabled locator(s): %s",
                testObject.getName(), testObject.getId(), enabledLocators.size(), diagnosticSummary);

        throw new LocatorResolutionException(testObject.getId(), testObject.getName(), message, diagnostics, locatorAttempts);
    }

    /**
     * Constructs the Playwright Locator corresponding to the given TestObjectLocator.
     */
    public Locator createLocator(Page page, TestObjectLocator locatorDef) {
        if (locatorDef == null || locatorDef.getStrategy() == null || locatorDef.getValue() == null) {
            return null;
        }

        String value = locatorDef.getValue().trim();
        boolean exact = Boolean.TRUE.equals(locatorDef.getExact());
        LocatorStrategy strategy = locatorDef.getStrategy();

        switch (strategy) {
            case TEST_ID:
                String escapedVal = escapeCssValue(value);
                return page.locator(String.format(
                        "[data-testid='%s'], [data-test='%s'], [data-test-id='%s'], [data-automation-id='%s'], [data-qa='%s'], [data-cy='%s']",
                        escapedVal, escapedVal, escapedVal, escapedVal, escapedVal, escapedVal
                ));

            case ROLE:
                return createRoleLocator(page, value, exact);

            case LABEL:
                return page.getByLabel(value, new Page.GetByLabelOptions().setExact(exact));

            case PLACEHOLDER:
                return page.getByPlaceholder(value, new Page.GetByPlaceholderOptions().setExact(exact));

            case TEXT:
                return page.getByText(value, new Page.GetByTextOptions().setExact(exact));

            case ALT_TEXT:
                return page.getByAltText(value, new Page.GetByAltTextOptions().setExact(exact));

            case CSS:
                return page.locator(value);

            case XPATH:
                if (value.startsWith("xpath=")) {
                    return page.locator(value);
                }
                return page.locator("xpath=" + value);

            default:
                throw new UnsupportedOperationException("Unsupported locator strategy: " + strategy);
        }
    }

    private Locator createRoleLocator(Page page, String roleExpression, boolean exact) {
        Matcher matcher = ROLE_PATTERN.matcher(roleExpression);
        if (matcher.matches()) {
            String roleName = matcher.group(1);
            String accessibleName = matcher.group(2);

            try {
                AriaRole ariaRole = AriaRole.valueOf(roleName.toUpperCase());
                Page.GetByRoleOptions options = new Page.GetByRoleOptions().setExact(exact);
                if (accessibleName != null && !accessibleName.isEmpty()) {
                    options.setName(accessibleName);
                }
                return page.getByRole(ariaRole, options);
            } catch (IllegalArgumentException iae) {
                log.warn("Unrecognized AriaRole name: '{}'. Falling back to attribute selector [role='{}']", roleName, roleName);
                return page.locator("[role='" + roleName + "']");
            }
        }

        // Fallback for custom or raw role strings
        return page.locator("[role='" + roleExpression + "']");
    }

    private String escapeCssValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("'", "\\'");
    }
}
