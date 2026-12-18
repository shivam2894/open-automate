package com.openautomate.localagent;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.localagent.execution.LocalExecutionRunner;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.TestObjectResolver;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LocalExecutionLocatorPreservationTest {

    @Test
    void buildObjectResolverPreservesTargetScopeFrameAncestryAndAllEightStrategies() {
        LocalExecutionRunner runner = new LocalExecutionRunner(null, null, null, null, null, null);

        ExecutionAssignmentPackage.LocatorPayloadDto frameLoc = new ExecutionAssignmentPackage.LocatorPayloadDto(
                "CSS", "#checkout-iframe", 1, true, false
        );
        ExecutionAssignmentPackage.FrameAncestryPayloadDto anc = new ExecutionAssignmentPackage.FrameAncestryPayloadDto(
                1, "checkout-frame", "https://pay.example/*", List.of(frameLoc)
        );

        List<ExecutionAssignmentPackage.LocatorPayloadDto> objLocs = List.of(
                new ExecutionAssignmentPackage.LocatorPayloadDto("TEST_ID", "pay-now-btn", 1, true, true),
                new ExecutionAssignmentPackage.LocatorPayloadDto("ROLE", "button[name=\"Pay Now\"]", 2, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("LABEL", "Pay Label", 3, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("PLACEHOLDER", "Pay Placeholder", 4, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("TEXT", "Pay Now", 5, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("ALT_TEXT", "Pay Icon", 6, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#pay-btn", 7, true, false),
                new ExecutionAssignmentPackage.LocatorPayloadDto("XPATH", "//*[@id=\"pay-btn\"]", 8, true, false)
        );

        ExecutionAssignmentPackage.TestObjectPayloadDto objDto = new ExecutionAssignmentPackage.TestObjectPayloadDto(
                "obj-pay",
                "btn_pay_now",
                "2.0",
                "EXPLICIT_FRAME_ANCESTRY",
                false,
                List.of(anc),
                objLocs
        );

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setTestObjects(Map.of("obj-pay", objDto));

        TestObjectResolver resolver = runner.buildObjectResolver(pkg);
        TestObject resolved = resolver.resolveObject("obj-pay");

        assertNotNull(resolved);
        assertEquals("2.0", resolved.getSchemaVersion());
        assertEquals(TargetScope.EXPLICIT_FRAME_ANCESTRY, resolved.getTargetScope());
        assertFalse(resolved.isIframeContainer());
        assertEquals(1, resolved.getFrameAncestry().size());
        assertEquals("checkout-frame", resolved.getFrameAncestry().get(0).getFrameName());
        assertEquals("#checkout-iframe", resolved.getFrameAncestry().get(0).getLocators().get(0).getValue());

        assertEquals(8, resolved.getLocators().size());
        assertEquals(LocatorStrategy.TEST_ID, resolved.getLocators().get(0).getStrategy());
        assertEquals("pay-now-btn", resolved.getLocators().get(0).getValue());
        assertEquals(LocatorStrategy.XPATH, resolved.getLocators().get(7).getStrategy());
        assertEquals(8, resolved.getLocators().get(7).getPriority());
    }
}
