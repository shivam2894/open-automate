package com.openautomate.service.execution;

import com.microsoft.playwright.Page;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

class PlaywrightLocatorResolverTest {

    private PlaywrightLocatorResolver resolver;
    private Page mockPage;

    @BeforeEach
    void setUp() {
        resolver = new PlaywrightLocatorResolver();
        mockPage = Mockito.mock(Page.class);
    }

    @Test
    void throwsWhenTestObjectHasNoEnabledLocators() {
        TestObject obj = new TestObject();
        obj.setId("obj-1");
        obj.setName("test_button");
        obj.setLocators(List.of(
                new TestObjectLocator("loc-1", LocatorStrategy.CSS, ".btn", 1, false, false)
        ));

        assertThrows(LocatorResolutionException.class, () -> resolver.resolve(mockPage, obj, true, 2000));
    }

    @Test
    void createsTestIdLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "item-4-title-link", 1, true, false);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).locator("[data-testid='item-4-title-link'], [data-test='item-4-title-link'], [data-test-id='item-4-title-link'], [data-automation-id='item-4-title-link'], [data-qa='item-4-title-link'], [data-cy='item-4-title-link']");
    }

    @Test
    void skipsAmbiguousGenericCandidateAndFallsBackToSpecificUniqueCandidate() {
        TestObject obj = new TestObject();
        obj.setId("obj-btn-fleece");
        obj.setName("btn_add_to_cart_sauce_labs_fleece_jacket");

        // Priority 1: Generic role matching 5 buttons on page
        TestObjectLocator genericRole = new TestObjectLocator("loc-1", LocatorStrategy.ROLE, "button[name='Add to cart']", 1, true, false);
        // Priority 2: Specific TEST_ID matching exactly 1 button
        TestObjectLocator specificTestId = new TestObjectLocator("loc-2", LocatorStrategy.TEST_ID, "add-to-cart-sauce-labs-fleece-jacket", 2, true, false);
        obj.setLocators(List.of(genericRole, specificTestId));

        com.microsoft.playwright.Locator mockGenericLoc = Mockito.mock(com.microsoft.playwright.Locator.class);
        com.microsoft.playwright.Locator mockGenericFirst = Mockito.mock(com.microsoft.playwright.Locator.class);
        Mockito.when(mockGenericLoc.first()).thenReturn(mockGenericFirst);
        Mockito.when(mockGenericLoc.count()).thenReturn(5);

        com.microsoft.playwright.Locator mockSpecificLoc = Mockito.mock(com.microsoft.playwright.Locator.class);
        com.microsoft.playwright.Locator mockSpecificFirst = Mockito.mock(com.microsoft.playwright.Locator.class);
        Mockito.when(mockSpecificLoc.first()).thenReturn(mockSpecificFirst);
        Mockito.when(mockSpecificLoc.count()).thenReturn(1);

        Mockito.when(mockPage.getByRole(any(), any())).thenReturn(mockGenericLoc);
        Mockito.when(mockPage.locator(Mockito.contains("add-to-cart-sauce-labs-fleece-jacket"))).thenReturn(mockSpecificLoc);

        // When requireUnique is true, generic candidate with 5 matches MUST be skipped, resolving via specific candidate
        ResolvedLocator resolved = resolver.resolve(mockPage, obj, true, 2000);
        assertNotNull(resolved);
        assertEquals("loc-2", resolved.getMatchedLocator().getId());
        assertEquals(LocatorStrategy.TEST_ID, resolved.getMatchedLocator().getStrategy());
    }

    @Test
    void createsPlaceholderLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-2", LocatorStrategy.PLACEHOLDER, "Enter email", 1, true, true);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).getByPlaceholder(eq("Enter email"), any(Page.GetByPlaceholderOptions.class));
    }

    @Test
    void createsTextLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-3", LocatorStrategy.TEXT, "Welcome", 1, true, false);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).getByText(eq("Welcome"), any(Page.GetByTextOptions.class));
    }

    @Test
    void createsAltTextLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-4", LocatorStrategy.ALT_TEXT, "Company Logo", 1, true, true);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).getByAltText(eq("Company Logo"), any(Page.GetByAltTextOptions.class));
    }

    @Test
    void createsCssLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-5", LocatorStrategy.CSS, "button.primary", 1, true, false);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).locator("button.primary");
    }

    @Test
    void createsXPathLocator() {
        TestObjectLocator loc = new TestObjectLocator("loc-6", LocatorStrategy.XPATH, "//button[@id='btn']", 1, true, false);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).locator("xpath=//button[@id='btn']");
    }

    @Test
    void fallsBackToSecondaryLocatorWhenPrimaryLocatorMatchesZeroElements() {
        TestObject obj = new TestObject();
        obj.setId("obj-fallback");
        obj.setName("Sauce Labs Backpack");

        TestObjectLocator primary = new TestObjectLocator("loc-1", LocatorStrategy.TEST_ID, "non-existent-id", 1, true, false);
        TestObjectLocator secondary = new TestObjectLocator("loc-2", LocatorStrategy.TEXT, "Sauce Labs Backpack", 2, true, false);
        obj.setLocators(List.of(primary, secondary));

        com.microsoft.playwright.Locator mockPrimaryLoc = Mockito.mock(com.microsoft.playwright.Locator.class);
        com.microsoft.playwright.Locator mockPrimaryFirst = Mockito.mock(com.microsoft.playwright.Locator.class);
        Mockito.when(mockPrimaryLoc.first()).thenReturn(mockPrimaryFirst);
        Mockito.when(mockPrimaryLoc.count()).thenReturn(0);

        com.microsoft.playwright.Locator mockSecondaryLoc = Mockito.mock(com.microsoft.playwright.Locator.class);
        com.microsoft.playwright.Locator mockSecondaryFirst = Mockito.mock(com.microsoft.playwright.Locator.class);
        Mockito.when(mockSecondaryLoc.first()).thenReturn(mockSecondaryFirst);
        Mockito.when(mockSecondaryLoc.count()).thenReturn(1);

        Mockito.when(mockPage.locator(Mockito.contains("non-existent-id"))).thenReturn(mockPrimaryLoc);
        Mockito.when(mockPage.getByText(eq("Sauce Labs Backpack"), any())).thenReturn(mockSecondaryLoc);

        ResolvedLocator resolved = resolver.resolve(mockPage, obj, true, 2000);
        assertNotNull(resolved);
        assertEquals("loc-2", resolved.getMatchedLocator().getId());
        assertEquals(LocatorStrategy.TEXT, resolved.getMatchedLocator().getStrategy());
    }

    @Test
    void rejectsEmptyTestId() {
        TestObjectLocator loc = new TestObjectLocator("loc-empty", LocatorStrategy.TEST_ID, "   ", 1, true, false);
        assertThrows(IllegalArgumentException.class, () -> resolver.createLocator(mockPage, loc));
    }

    @Test
    void escapesSpecialCharactersInRawTestId() {
        TestObjectLocator loc = new TestObjectLocator("loc-spec", LocatorStrategy.TEST_ID, "order:btn'1", 1, true, false);
        resolver.createLocator(mockPage, loc);
        verify(mockPage).locator(Mockito.contains("order:btn\\'1"));
    }

    @Test
    void rejectsInvalidHtmlTagUsedAsRoleWithoutSilentCssFallback() {
        TestObjectLocator spanRole = new TestObjectLocator("loc-span", LocatorStrategy.ROLE, "span[name='Text']", 1, true, false);
        assertThrows(IllegalArgumentException.class, () -> resolver.createLocator(mockPage, spanRole));

        TestObjectLocator badRole = new TestObjectLocator("loc-bad", LocatorStrategy.ROLE, "notarole", 1, true, false);
        assertThrows(IllegalArgumentException.class, () -> resolver.createLocator(mockPage, badRole));
    }

    @Test
    void formatsRoleToSelectorStringWithPlaywrightRoleEngine() {
        TestObjectLocator roleLoc = new TestObjectLocator("loc-role", LocatorStrategy.ROLE, "button[name=\"Submit\"]", 1, true, false);
        assertEquals("role=button[name=\"Submit\"]", PlaywrightLocatorResolver.toSelectorString(roleLoc));
    }
}
