package com.openautomate.service.spy;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocatorCandidateGeneratorTest {

    private PlaywrightLocatorResolver locatorResolver;
    private LocatorCandidateGenerator candidateGenerator;
    private Page mockPage;
    private Locator mockLocator;

    @BeforeEach
    void setUp() {
        locatorResolver = mock(PlaywrightLocatorResolver.class);
        candidateGenerator = new LocatorCandidateGenerator(locatorResolver);
        mockPage = mock(Page.class);
        mockLocator = mock(Locator.class);

        // Default mock locator: returns 1 element (unique)
        when(locatorResolver.createLocator(any(), any())).thenReturn(mockLocator);
        when(mockLocator.count()).thenReturn(1);
    }

    @Test
    void generatesTestIdRoleCssAndXpathForButtonWithTestId() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("button");
        metadata.setId("submit-btn");
        metadata.setName("submit");
        metadata.setRole("button");
        metadata.setTestId("submit-action");
        metadata.setInnerText("Submit Order");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(mockPage, metadata);

        assertNotNull(candidates);
        assertFalse(candidates.isEmpty());

        // Check TEST_ID candidate
        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.TEST_ID && c.getValue().equals("submit-action")));

        // Check ROLE candidate with accessible name
        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.ROLE && c.getValue().contains("button")));

        // Check CSS candidates
        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.CSS && c.getValue().contains("#submit-btn")));

        // Check XPATH candidate
        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.XPATH && c.getValue().contains("submit-btn")));

        // Verify priorities are assigned 1..N
        for (int i = 0; i < candidates.size(); i++) {
            assertEquals(i + 1, candidates.get(i).getPriority());
            assertTrue(candidates.get(i).isValid());
        }
    }

    @Test
    void generatesPlaceholderAndLabelForInputField() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("input");
        metadata.setType("text");
        metadata.setName("email");
        metadata.setPlaceholder("Enter your email address");
        metadata.setLabelText("Email Address");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(mockPage, metadata);

        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.LABEL && c.getValue().equals("Email Address")));
        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.PLACEHOLDER && c.getValue().equals("Enter your email address")));
    }

    @Test
    void generatesAltTextForImageElement() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("img");
        metadata.setAlt("Company Brand Logo");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(mockPage, metadata);

        assertTrue(candidates.stream().anyMatch(c -> c.getStrategy() == LocatorStrategy.ALT_TEXT && c.getValue().equals("Company Brand Logo")));
    }

    @Test
    void marksAmbiguousCandidatesWhenCountIsGreaterThanOne() {
        // Return 3 matches for CSS selector
        Locator multiLocator = mock(Locator.class);
        when(multiLocator.count()).thenReturn(3);

        when(locatorResolver.createLocator(any(), Mockito.argThat(arg -> arg != null && arg.getStrategy() == LocatorStrategy.CSS)))
                .thenReturn(multiLocator);

        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("div");
        metadata.setCssSelector("div.card");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(mockPage, metadata);

        LocatorCandidate cssCandidate = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.CSS)
                .findFirst()
                .orElse(null);

        assertNotNull(cssCandidate);
        assertEquals(3, cssCandidate.getMatchCount());
        assertFalse(cssCandidate.isUnique());
        assertTrue(cssCandidate.isValid());
    }

    @Test
    void generatesCandidatesFromMetadataWithAllCandidatesEnabledByDefault() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("a");
        metadata.setId("item_4_title_link");
        metadata.setTestId("item-4-title-link");
        metadata.setRole("button");
        metadata.setAriaLabel("View details for Sauce Labs Backpack");
        metadata.setInnerText("Sauce Labs Backpack");
        metadata.setCssSelector("#item_4_title_link");
        metadata.setXpath("//a[@id='item_4_title_link']");

        List<LocatorCandidate> candidates = candidateGenerator.generateCandidatesFromMetadata(metadata);
        assertNotNull(candidates);
        assertTrue(candidates.size() >= 5);

        // Every generated candidate MUST be enabled so the execution engine can fallback
        for (LocatorCandidate candidate : candidates) {
            assertTrue(candidate.isEnabled(), "Candidate " + candidate.getStrategy() + " should be enabled by default");
            assertTrue(candidate.isValid());
        }
    }

    @Test
    void generatesSauceDemoFleeceJacketButtonPrioritiesCorrectly() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("button");
        metadata.setId("add-to-cart-sauce-labs-fleece-jacket");
        metadata.setName("add-to-cart-sauce-labs-fleece-jacket");
        metadata.setTestId("add-to-cart-sauce-labs-fleece-jacket");
        metadata.setRole("button");
        metadata.setInnerText("Add to cart");
        metadata.setCssSelector("#add-to-cart-sauce-labs-fleece-jacket");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateCandidatesFromMetadata(metadata);
        assertNotNull(candidates);
        assertFalse(candidates.isEmpty());

        // 1. First priority candidate MUST be TEST_ID with exact value
        LocatorCandidate first = candidates.get(0);
        assertEquals(LocatorStrategy.TEST_ID, first.getStrategy());
        assertEquals("add-to-cart-sauce-labs-fleece-jacket", first.getValue());
        assertEquals(1, first.getPriority());

        // 2. Second priority candidate MUST be CSS #id
        LocatorCandidate second = candidates.get(1);
        assertEquals(LocatorStrategy.CSS, second.getStrategy());
        assertEquals("#add-to-cart-sauce-labs-fleece-jacket", second.getValue());

        // 3. Third priority candidate MUST be XPATH @id
        LocatorCandidate third = candidates.get(2);
        assertEquals(LocatorStrategy.XPATH, third.getStrategy());
        assertTrue(third.getValue().contains("@id='add-to-cart-sauce-labs-fleece-jacket'"));

        // Generic role button[name='Add to cart'] must rank below element-specific ID selectors
        LocatorCandidate roleCandidate = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.ROLE)
                .findFirst()
                .orElse(null);
        assertNotNull(roleCandidate);
        assertTrue(roleCandidate.getPriority() > second.getPriority());
    }

    @Test
    void disablesAmbiguousGenericButtonWhenMultipleButtonsMatchLiveDom() {
        // Mock Page where TEST_ID matches 1 element, but ROLE and TEXT match 5 elements
        Locator testIdLocator = mock(Locator.class);
        when(testIdLocator.count()).thenReturn(1);
        when(testIdLocator.first()).thenReturn(testIdLocator);
        when(testIdLocator.getAttribute("data-test")).thenReturn("add-to-cart-sauce-labs-fleece-jacket");

        Locator multiRoleLocator = mock(Locator.class);
        when(multiRoleLocator.count()).thenReturn(5);

        when(locatorResolver.createLocator(any(), Mockito.argThat(arg ->
                arg != null && arg.getStrategy() == LocatorStrategy.TEST_ID))).thenReturn(testIdLocator);
        when(locatorResolver.createLocator(any(), Mockito.argThat(arg ->
                arg != null && (arg.getStrategy() == LocatorStrategy.ROLE || arg.getStrategy() == LocatorStrategy.TEXT))))
                .thenReturn(multiRoleLocator);

        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("button");
        metadata.setTestId("add-to-cart-sauce-labs-fleece-jacket");
        metadata.setRole("button");
        metadata.setInnerText("Add to cart");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateAndValidateCandidates(mockPage, metadata);

        // TEST_ID is unique and enabled
        LocatorCandidate testIdCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.TEST_ID)
                .findFirst().orElseThrow();
        assertTrue(testIdCand.isUnique());
        assertTrue(testIdCand.isEnabled());

        // ROLE and TEXT match 5 buttons -> isUnique is false, enabled is false
        LocatorCandidate roleCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.ROLE)
                .findFirst().orElseThrow();
        assertEquals(5, roleCand.getMatchCount());
        assertFalse(roleCand.isUnique());
        assertFalse(roleCand.isEnabled(), "Ambiguous ROLE candidate matching 5 buttons must NOT be enabled");

        LocatorCandidate textCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.TEXT)
                .findFirst().orElseThrow();
        assertEquals(5, textCand.getMatchCount());
        assertFalse(textCand.isUnique());
        assertFalse(textCand.isEnabled(), "Ambiguous TEXT candidate matching 5 buttons must NOT be enabled");
    }

    @Test
    void escapesSpecialCharactersInCssAndXPathSelectors() {
        InspectedElementMetadata metadata = new InspectedElementMetadata();
        metadata.setTagName("button");
        metadata.setId("product:item.4[test]");
        metadata.setName("item's_product");
        metadata.setVisible(true);
        metadata.setEnabled(true);

        List<LocatorCandidate> candidates = candidateGenerator.generateCandidatesFromMetadata(metadata);

        LocatorCandidate cssIdCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.CSS && c.getValue().startsWith("#"))
                .findFirst().orElseThrow();
        // Colon, dot, brackets must be escaped with backslash
        assertTrue(cssIdCand.getValue().contains("\\:"));
        assertTrue(cssIdCand.getValue().contains("\\."));
        assertTrue(cssIdCand.getValue().contains("\\["));

        LocatorCandidate xpathNameCand = candidates.stream()
                .filter(c -> c.getStrategy() == LocatorStrategy.XPATH && c.getValue().contains("@name"))
                .findFirst().orElseThrow();
        // XPath with single quotes must use concat or safe quote
        assertTrue(xpathNameCand.getValue().contains("concat(") || xpathNameCand.getValue().contains("\"item's_product\""));
    }
}
