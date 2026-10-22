package com.openautomate.service.spy;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Generates and validates prioritized locator candidates for an inspected element
 * using the live Playwright Page instance.
 */
@Component
public class LocatorCandidateGenerator {

    private static final Logger log = LoggerFactory.getLogger(LocatorCandidateGenerator.class);

    private final PlaywrightLocatorResolver locatorResolver;

    public LocatorCandidateGenerator(PlaywrightLocatorResolver locatorResolver) {
        this.locatorResolver = locatorResolver;
    }

    /**
     * Generates all applicable candidate locators for the given element metadata,
     * tests each candidate against the live page, and returns a prioritized list.
     */
    /**
     * Generates prioritized locator candidates purely from element metadata without blocking
     * live DOM queries. Ideal for fast interactive recording and avoiding navigation race conditions.
     */
    public List<LocatorCandidate> generateCandidatesFromMetadata(InspectedElementMetadata metadata) {
        List<LocatorCandidate> candidates = buildRawCandidates(metadata);
        candidates.sort(Comparator.comparing(this::getCandidateRankingTier));

        boolean hasStableId = metadata != null && (hasText(metadata.getTestId()) || hasText(metadata.getId()));

        for (int i = 0; i < candidates.size(); i++) {
            LocatorCandidate c = candidates.get(i);
            c.setPriority(i + 1);
            if (c.getStrategy() == LocatorStrategy.ROLE && !c.getValue().contains("[name=")) {
                c.setEnabled(false);
                c.setUnique(false);
            } else {
                c.setEnabled(true);
            }
            c.setValid(true);
        }
        return candidates;
    }

    /**
     * Generates all applicable candidate locators for the given element metadata,
     * tests each candidate against the live page, and returns a prioritized list.
     */
    public List<LocatorCandidate> generateAndValidateCandidates(Page page, InspectedElementMetadata metadata) {
        if (page == null) {
            return generateCandidatesFromMetadata(metadata);
        }

        List<LocatorCandidate> candidates = buildRawCandidates(metadata);

        // Live validation against the page
        validateCandidatesOnPage(page, candidates, metadata);

        // Sort candidates:
        // 1. Unique candidates first (matchCount == 1)
        // 2. Element-specific priority tiers (TEST_ID, ID CSS, ID XPATH, ROLE with name, etc.)
        // 3. Valid non-unique candidates (matchCount > 1)
        // 4. Invalid candidates (matchCount == 0)
        candidates.sort(Comparator
                .comparing((LocatorCandidate c) -> !c.isUnique())
                .thenComparing(c -> !c.isValid())
                .thenComparing(this::getCandidateRankingTier)
        );

        // Assign ascending priorities (1..N) and enable states
        boolean foundUnique = false;
        for (int i = 0; i < candidates.size(); i++) {
            LocatorCandidate c = candidates.get(i);
            c.setPriority(i + 1);
            if (c.isUnique() && c.isValid()) {
                c.setEnabled(true);
                foundUnique = true;
            } else if (!foundUnique && c.isValid() && i == 0) {
                c.setEnabled(true);
            } else {
                c.setEnabled(false);
            }
        }

        return candidates;
    }

    private List<LocatorCandidate> buildRawCandidates(InspectedElementMetadata metadata) {
        if (metadata == null) {
            return Collections.emptyList();
        }

        List<LocatorCandidate> candidates = new ArrayList<>();
        String tag = metadata.getTagName() != null ? metadata.getTagName().toLowerCase().trim() : "element";

        // 1. TEST_ID
        if (hasText(metadata.getTestId())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.TEST_ID,
                    metadata.getTestId().trim(),
                    false,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Semantic Test ID attribute"
            ));
        }

        // 2. Element ID via CSS selector (#id)
        if (hasText(metadata.getId())) {
            String id = metadata.getId().trim();
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.CSS,
                    "#" + escapeCssId(id),
                    false,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Element ID CSS selector"
            ));
        }

        // 3. Element ID via XPath (//tag[@id='...'])
        if (hasText(metadata.getId())) {
            String id = metadata.getId().trim();
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.XPATH,
                    "//" + tag + "[@id=" + escapeXPathAttr(id) + "]",
                    false,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "ID-based XPath expression"
            ));
        }

        // 4. ROLE with accessible name
        if (hasText(metadata.getRole())) {
            String roleName = metadata.getRole().trim().toLowerCase();
            String accName = getAccessibleName(metadata);
            if (hasText(accName) && accName.length() <= 80) {
                String roleExpr = roleName + "[name='" + escapeSingleQuotes(accName) + "']";
                candidates.add(new LocatorCandidate(
                        LocatorStrategy.ROLE,
                        roleExpr,
                        true,
                        0,
                        true,
                        0,
                        false,
                        false,
                        "ARIA role with accessible name"
                ));
            } else {
                candidates.add(new LocatorCandidate(
                        LocatorStrategy.ROLE,
                        roleName,
                        false,
                        0,
                        false,
                        0,
                        false,
                        false,
                        "ARIA role"
                ));
            }
        }

        // 5. LABEL
        if (hasText(metadata.getLabelText())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.LABEL,
                    metadata.getLabelText().trim(),
                    true,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Associated label text"
            ));
        } else if (hasText(metadata.getAriaLabel())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.LABEL,
                    metadata.getAriaLabel().trim(),
                    true,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Element aria-label text"
            ));
        }

        // 6. PLACEHOLDER
        if (hasText(metadata.getPlaceholder())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.PLACEHOLDER,
                    metadata.getPlaceholder().trim(),
                    true,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Input placeholder"
            ));
        }

        // 7. Specific attribute CSS (e.g. tag[name='...'])
        if (hasText(metadata.getName())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.CSS,
                    tag + "[name=" + escapeCssAttr(metadata.getName().trim()) + "]",
                    false,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Name attribute CSS selector"
            ));
        }

        // 8. TEXT (applicable for interactive elements or text nodes, <= 80 chars)
        if (hasText(metadata.getInnerText())) {
            String text = metadata.getInnerText().trim();
            if (text.length() <= 80 && !text.contains("\n")) {
                candidates.add(new LocatorCandidate(
                        LocatorStrategy.TEXT,
                        text,
                        true,
                        0,
                        true,
                        0,
                        false,
                        false,
                        "Visible element text"
                ));
            }
        }

        // 9. ALT_TEXT
        if (hasText(metadata.getAlt())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.ALT_TEXT,
                    metadata.getAlt().trim(),
                    true,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Image alternative text"
            ));
        }

        // 10. Specific attribute XPath (e.g. //tag[@name='...'])
        if (hasText(metadata.getName())) {
            candidates.add(new LocatorCandidate(
                    LocatorStrategy.XPATH,
                    "//" + tag + "[@name=" + escapeXPathAttr(metadata.getName().trim()) + "]",
                    false,
                    0,
                    true,
                    0,
                    false,
                    false,
                    "Name-based XPath expression"
            ));
        }

        // 11. Structural CSS Selectors
        if (hasText(metadata.getCssSelector())) {
            String domCss = metadata.getCssSelector().trim();
            String idSelector = hasText(metadata.getId()) ? "#" + escapeCssId(metadata.getId().trim()) : "";
            if (!domCss.equals(idSelector) && !domCss.equals("#" + metadata.getId())) {
                candidates.add(new LocatorCandidate(
                        LocatorStrategy.CSS,
                        domCss,
                        false,
                        0,
                        true,
                        0,
                        false,
                        false,
                        "Structural CSS selector"
                ));
            }
        }

        // 12. Structural XPath Expressions
        if (hasText(metadata.getXpath())) {
            String domXpath = metadata.getXpath().trim();
            String idXpath = hasText(metadata.getId()) ? "//" + tag + "[@id=" + escapeXPathAttr(metadata.getId().trim()) + "]" : "";
            if (!domXpath.equals(idXpath)) {
                candidates.add(new LocatorCandidate(
                        LocatorStrategy.XPATH,
                        domXpath,
                        false,
                        0,
                        true,
                        0,
                        false,
                        false,
                        "Hierarchical XPath expression"
                ));
            }
        }

        return candidates;
    }

    /**
     * Validates an individual candidate or custom locator against the active page.
     */
    public void validateCandidate(Page page, LocatorCandidate candidate) {
        validateCandidate(page, candidate, null);
    }

    public void validateCandidate(Page page, LocatorCandidate candidate, InspectedElementMetadata metadata) {
        if (page == null || candidate == null) return;
        try {
            TestObjectLocator testLoc = new TestObjectLocator(
                    null,
                    candidate.getStrategy(),
                    candidate.getValue(),
                    candidate.getPriority(),
                    candidate.isEnabled(),
                    candidate.getExact()
            );
            Locator pl = locatorResolver.createLocator(page, testLoc);
            if (pl != null) {
                int count = pl.count();
                candidate.setMatchCount(count);
                candidate.setValid(count > 0);

                if (count == 1) {
                    // Check if matched element actually matches metadata attributes when metadata is available
                    boolean matchesMetadata = true;
                    if (metadata != null) {
                        matchesMetadata = verifyMatchedElement(pl.first(), metadata);
                    }
                    candidate.setUnique(matchesMetadata);
                    if (!matchesMetadata) {
                        candidate.setValid(false);
                    }
                } else {
                    candidate.setUnique(false);
                }
            } else {
                candidate.setMatchCount(0);
                candidate.setValid(false);
                candidate.setUnique(false);
            }
        } catch (Exception ex) {
            log.debug("Locator validation failed for {}: {}", candidate.getValue(), ex.getMessage());
            candidate.setMatchCount(0);
            candidate.setValid(false);
            candidate.setUnique(false);
        }
    }

    private boolean verifyMatchedElement(Locator locator, InspectedElementMetadata metadata) {
        try {
            if (hasText(metadata.getTestId())) {
                String testId = locator.getAttribute("data-test");
                if (testId == null) testId = locator.getAttribute("data-testid");
                if (testId == null) testId = locator.getAttribute("data-test-id");
                if (testId == null) testId = locator.getAttribute("data-automation-id");
                if (testId == null) testId = locator.getAttribute("data-qa");
                if (testId == null) testId = locator.getAttribute("data-cy");
                if (testId != null && !testId.equalsIgnoreCase(metadata.getTestId().trim())) {
                    return false;
                }
            }
            if (hasText(metadata.getId())) {
                String id = locator.getAttribute("id");
                if (id != null && !id.equalsIgnoreCase(metadata.getId().trim())) {
                    return false;
                }
            }
            if (hasText(metadata.getName())) {
                String name = locator.getAttribute("name");
                if (name != null && !name.equalsIgnoreCase(metadata.getName().trim())) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return true; // Default to true if unable to evaluate attributes
        }
    }

    private void validateCandidatesOnPage(Page page, List<LocatorCandidate> candidates, InspectedElementMetadata metadata) {
        if (page == null) return;
        for (LocatorCandidate candidate : candidates) {
            validateCandidate(page, candidate, metadata);
        }
    }

    private int getCandidateRankingTier(LocatorCandidate candidate) {
        if (candidate == null || candidate.getStrategy() == null) return 99;
        switch (candidate.getStrategy()) {
            case TEST_ID:
                return 1;
            case CSS:
                if (candidate.getValue() != null && candidate.getValue().startsWith("#")) {
                    return 2; // ID CSS selector (#id)
                }
                if (candidate.getValue() != null && candidate.getValue().contains("[name=")) {
                    return 7; // Name attribute CSS selector
                }
                return 11; // Structural CSS selector
            case XPATH:
                if (candidate.getValue() != null && candidate.getValue().contains("@id=")) {
                    return 3; // ID XPath selector
                }
                if (candidate.getValue() != null && candidate.getValue().contains("@name=")) {
                    return 10; // Name attribute XPath selector
                }
                return 12; // Structural XPath selector
            case ROLE:
                if (candidate.getValue() != null && candidate.getValue().contains("[name=")) {
                    return 4; // Accessible role with name
                }
                return 20; // Bare role (least preferred)
            case LABEL:
                return 5;
            case PLACEHOLDER:
                return 6;
            case TEXT:
                return 8;
            case ALT_TEXT:
                return 9;
            default:
                return 15;
        }
    }

    public String getAccessibleName(InspectedElementMetadata m) {
        if (m == null) return null;
        if (hasText(m.getAriaLabel())) return m.getAriaLabel().trim();
        if (hasText(m.getLabelText())) return m.getLabelText().trim();
        if (hasText(m.getTitle())) return m.getTitle().trim();
        if (hasText(m.getInnerText())) return m.getInnerText().trim();
        if (hasText(m.getAlt())) return m.getAlt().trim();
        if (hasText(m.getValue()) && ("button".equalsIgnoreCase(m.getRole()) || "input".equalsIgnoreCase(m.getTagName()))) {
            return m.getValue().trim();
        }
        return null;
    }

    private boolean hasText(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private String escapeSingleQuotes(String s) {
        return s.replace("'", "\\'");
    }

    private String escapeCssId(String id) {
        return id.replaceAll("([:.\\[\\]#,>+~*\"'\\s])", "\\\\$1");
    }

    private String escapeCssAttr(String val) {
        return "'" + val.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private String escapeXPathAttr(String value) {
        if (value == null) return "''";
        if (!value.contains("'")) return "'" + value + "'";
        if (!value.contains("\"")) return "\"" + value + "\"";
        String[] parts = value.split("'");
        StringBuilder sb = new StringBuilder("concat(");
        for (int i = 0; i < parts.length; i++) {
            sb.append("'").append(parts[i]).append("'");
            if (i < parts.length - 1) {
                sb.append(", \"'\", ");
            }
        }
        sb.append(")");
        return sb.toString();
    }
}
