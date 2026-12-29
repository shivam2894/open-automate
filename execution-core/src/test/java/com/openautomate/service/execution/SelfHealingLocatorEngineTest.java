package com.openautomate.service.execution;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SelfHealingLocatorEngineTest {

    @Test
    void extractHintsParsesXpathAttributesTagAndText() {
        SelfHealingLocatorEngine engine = new SelfHealingLocatorEngine();
        TestObject obj = new TestObject("obj-1", "btn_submit_order", List.of(
                new TestObjectLocator("l1", LocatorStrategy.XPATH,
                        "//button[@id='old-submit-btn' and @data-testid='submit-order' and normalize-space(.)='Place Order']",
                        1, true, false)));

        SelfHealingLocatorEngine.HealingHints hints = engine.extractHints(obj);

        assertEquals("button", hints.tag());
        assertEquals("old-submit-btn", hints.id());
        assertEquals("submit-order", hints.testId());
        assertEquals("Place Order", hints.text());
        assertEquals("btn_submit_order", hints.objectName());
    }

    @Test
    void extractHintsParsesCssAndRoleStrategies() {
        SelfHealingLocatorEngine engine = new SelfHealingLocatorEngine();
        TestObject obj = new TestObject("obj-2", "inp_email", List.of(
                new TestObjectLocator("l1", LocatorStrategy.CSS,
                        "input#email-field.form-control[name='userEmail'][type='email']", 1, true, false),
                new TestObjectLocator("l2", LocatorStrategy.PLACEHOLDER, "Enter email", 2, true, false)));

        SelfHealingLocatorEngine.HealingHints hints = engine.extractHints(obj);

        assertEquals("input", hints.tag());
        assertEquals("email-field", hints.id());
        assertEquals("userEmail", hints.name());
        assertEquals("email", hints.inputType());
        assertEquals("Enter email", hints.placeholder());
        assertTrue(hints.classes().contains("form-control"));
    }
}
