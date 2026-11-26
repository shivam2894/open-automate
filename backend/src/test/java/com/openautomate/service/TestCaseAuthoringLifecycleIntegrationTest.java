package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.model.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class TestCaseAuthoringLifecycleIntegrationTest {

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private ObjectRepositoryFilesystemService objFilesystemService;

    @Autowired
    private TestCaseService testCaseService;

    private Project project;
    private Path objectsDir;
    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        registryService.clear();
        userRepository.deleteAll();

        ownerUser = new com.openautomate.repository.entity.UserEntity("author@openautomate.test", "hash", "Author");
        ownerUser = userRepository.saveAndFlush(ownerUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        ownerUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        Path projectPath = tempDir.resolve("ws").resolve("AuthoringProject");
        objectsDir = projectPath.resolve("objects");
        Files.createDirectories(objectsDir);
        Files.createDirectories(projectPath.resolve("tests"));

        project = registryService.save(new Project(
                "p-auth", "Authoring Project", "desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now(), ownerUser.getId()));

        // Create sample TestObjects for Phase 9 actions
        createTestObject("obj-editor", "Editor Object", "div.ql-editor");
        createTestObject("obj-combobox", "Combobox Object", "div[role='combobox']");
        createTestObject("obj-calendar", "Calendar Object", "div.datepicker");
        createTestObject("obj-slider", "Slider Object", "div[role='slider']");
        createTestObject("obj-grid", "DataGrid Object", "table.data-grid");
        createTestObject("obj-tree", "Tree Object", "ul[role='tree']");
        createTestObject("obj-vscroll", "Virtual Scroll Object", "div.virtual-viewport");
    }

    private void createTestObject(String id, String name, String cssSelector) {
        TestObject obj = new TestObject(
                id,
                name,
                List.of(new TestObjectLocator("loc-" + id, LocatorStrategy.CSS, cssSelector, 1, true, false))
        );
        objFilesystemService.saveObject(objectsDir, obj);
    }

    @AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Complete Authoring Lifecycle: Create, Persist, Validate, Reload and Mutate all 9 Phase 9 actions")
    void shouldPersistAndReloadAllNinePhase9ActionsWithFullParameterFidelity() {
        List<TestNode> steps = List.of(
                new ActionNode("s-1", "Set Contenteditable", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-editor", Map.of(
                        "text", "Canonical content editable text",
                        "clearFirst", true,
                        "useInputEvents", true,
                        "timeoutMs", 3500
                )),
                new ActionNode("s-2", "Format Rich Text", ActionType.FORMAT_RICH_TEXT, "obj-editor", Map.of(
                        "command", "BOLD",
                        "selectAll", true,
                        "timeoutMs", 3000
                )),
                new ActionNode("s-3", "Select Combobox", ActionType.SELECT_COMBOBOX_OPTION, "obj-combobox", Map.of(
                        "optionText", "United States",
                        "optionValue", "US",
                        "optionIndex", 0,
                        "selectionMode", "SINGLE",
                        "closeAfterSelect", true,
                        "timeoutMs", 4000
                )),
                new ActionNode("s-4", "Select Calendar Date", ActionType.SELECT_CALENDAR_DATE, "obj-calendar", Map.of(
                        "date", "2026-11-25",
                        "selectionMode", "SINGLE",
                        "format", "yyyy-MM-dd",
                        "timeoutMs", 3000
                )),
                new ActionNode("s-5", "Set Slider Value", ActionType.SET_SLIDER_VALUE, "obj-slider", Map.of(
                        "value", 82.5,
                        "handle", "PRIMARY",
                        "interactionMode", "DRAG",
                        "tolerance", 0.5,
                        "relative", false,
                        "timeoutMs", 4500
                )),
                new ActionNode("s-6", "Interact Table Cell", ActionType.INTERACT_TABLE_CELL, "obj-grid", Map.of(
                        "operation", "SET_VALUE",
                        "rowIndex", 3,
                        "columnIndex", 2,
                        "columnHeader", "Status",
                        "cellValue", "Active",
                        "commitMode", "ENTER",
                        "timeoutMs", 5000
                )),
                new ActionNode("s-7", "Expand Tree Node", ActionType.EXPAND_TREE_NODE, "obj-tree", Map.of(
                        "nodePath", List.of("Company", "Departments", "QA"),
                        "desiredState", "EXPAND",
                        "lazyLoadTimeoutMs", 6000,
                        "timeoutMs", 4000
                )),
                new ActionNode("s-8", "Select Tree Node", ActionType.SELECT_TREE_NODE, "obj-tree", Map.of(
                        "nodePath", List.of("Company", "Departments", "QA", "Automation"),
                        "selectionMode", "CHECK",
                        "timeoutMs", 3500
                )),
                new ActionNode("s-9", "Scroll to Virtual Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "obj-vscroll", Map.of(
                        "targetText", "Account #1500",
                        "direction", "DOWN",
                        "scrollDelta", 350,
                        "maxScrollIterations", 40,
                        "alignment", "CENTER",
                        "timeoutMs", 8000
                ))
        );

        CreateTestCaseRequest createRequest = new CreateTestCaseRequest(
                "Phase 9 Complete Lifecycle Test",
                "Full persistence and roundtrip test for 9 Phase 9 actions",
                List.of("phase9", "canonical", "authoring"),
                steps
        );

        // 1. In-flight draft validation
        UpdateTestCaseRequest draftRequest = new UpdateTestCaseRequest(
                createRequest.getName(),
                createRequest.getDescription(),
                createRequest.getTags(),
                createRequest.getNodes()
        );
        TestCaseValidationResult draftValidation = testCaseService.validateDraft("p-auth", draftRequest);
        assertThat(draftValidation.isValid()).isTrue();
        assertThat(draftValidation.getErrorCount()).isZero();

        // 2. Creation & persistence
        TestCaseResponse created = testCaseService.createTestCase("p-auth", createRequest);
        assertThat(created.getId()).isNotBlank();
        assertThat(created.getNodes()).hasSize(9);

        // 3. Retrieval & exact parameter fidelity
        TestCaseResponse loaded = testCaseService.getTestCase("p-auth", created.getId());
        assertThat(loaded.getName()).isEqualTo("Phase 9 Complete Lifecycle Test");
        assertThat(loaded.getTags()).containsExactly("phase9", "canonical", "authoring");
        assertThat(loaded.getNodes()).hasSize(9);

        // Validate individual step fidelity
        ActionNode s1 = (ActionNode) loaded.getNodes().get(0);
        assertThat(s1.getAction()).isEqualTo(ActionType.SET_CONTENTEDITABLE_TEXT);
        assertThat(s1.getObjectId()).isEqualTo("obj-editor");
        assertThat(s1.getParameters()).containsEntry("text", "Canonical content editable text");
        assertThat(s1.getParameters()).containsEntry("clearFirst", true);

        ActionNode s5 = (ActionNode) loaded.getNodes().get(4);
        assertThat(s5.getAction()).isEqualTo(ActionType.SET_SLIDER_VALUE);
        assertThat(s5.getObjectId()).isEqualTo("obj-slider");
        assertThat(s5.getParameters().get("value")).isEqualTo(82.5);
        assertThat(s5.getParameters().get("handle")).isEqualTo("PRIMARY");

        ActionNode s6 = (ActionNode) loaded.getNodes().get(5);
        assertThat(s6.getAction()).isEqualTo(ActionType.INTERACT_TABLE_CELL);
        assertThat(s6.getParameters().get("commitMode")).isEqualTo("ENTER");
        assertThat(s6.getParameters().get("cellValue")).isEqualTo("Active");

        ActionNode s7 = (ActionNode) loaded.getNodes().get(6);
        assertThat(s7.getAction()).isEqualTo(ActionType.EXPAND_TREE_NODE);
        assertThat(s7.getParameters().get("nodePath")).isEqualTo(List.of("Company", "Departments", "QA"));

        ActionNode s9 = (ActionNode) loaded.getNodes().get(8);
        assertThat(s9.getAction()).isEqualTo(ActionType.SCROLL_TO_VIRTUAL_ITEM);
        assertThat(s9.getParameters().get("direction")).isEqualTo("DOWN");
        assertThat(s9.getParameters().get("targetText")).isEqualTo("Account #1500");

        // 4. Saved test case validation against Object Repository
        TestCaseValidationResult savedValidation = testCaseService.validateTestCase("p-auth", created.getId());
        assertThat(savedValidation.isValid()).isTrue();
        assertThat(savedValidation.getErrorCount()).isZero();

        // 5. Update / Mutate step parameters and verify roundtrip fidelity
        List<TestNode> updatedSteps = List.of(
                new ActionNode("s-2", "Format Rich Text as Link", ActionType.FORMAT_RICH_TEXT, "obj-editor", Map.of(
                        "command", "LINK",
                        "linkUrl", "https://example.com/spec",
                        "selectAll", false,
                        "timeoutMs", 2500
                )),
                new ActionNode("s-6", "Interact Cell via RowKey", ActionType.INTERACT_TABLE_CELL, "obj-grid", Map.of(
                        "operation", "CLICK",
                        "rowKey", "row-uuid-99",
                        "columnHeader", "Actions",
                        "commitMode", "NONE"
                ))
        );
        UpdateTestCaseRequest updateReq = new UpdateTestCaseRequest(
                "Phase 9 Updated Lifecycle Test",
                "Updated description",
                List.of("phase9", "updated"),
                updatedSteps
        );
        TestCaseResponse updated = testCaseService.updateTestCase("p-auth", created.getId(), updateReq);
        assertThat(updated.getNodes()).hasSize(2);
        assertThat(((ActionNode) updated.getNodes().get(0)).getParameters().get("linkUrl")).isEqualTo("https://example.com/spec");
        assertThat(((ActionNode) updated.getNodes().get(1)).getParameters().get("rowKey")).isEqualTo("row-uuid-99");
    }

    @Test
    @DisplayName("Validation must reject Phase 9 actions referencing nonexistent or missing objects")
    void shouldRejectDraftWhenPhase9ActionReferencesMissingObject() {
        for (ActionType action : List.of(
                ActionType.SET_CONTENTEDITABLE_TEXT,
                ActionType.FORMAT_RICH_TEXT,
                ActionType.SELECT_COMBOBOX_OPTION,
                ActionType.SELECT_CALENDAR_DATE,
                ActionType.SET_SLIDER_VALUE,
                ActionType.INTERACT_TABLE_CELL,
                ActionType.EXPAND_TREE_NODE,
                ActionType.SELECT_TREE_NODE,
                ActionType.SCROLL_TO_VIRTUAL_ITEM)) {

            UpdateTestCaseRequest missingObjectDraft = new UpdateTestCaseRequest(
                    "Missing Object Test",
                    null,
                    null,
                    List.of(new ActionNode("s-1", "Step", action, "non-existent-obj-id", Map.of()))
            );

            TestCaseValidationResult result = testCaseService.validateDraft("p-auth", missingObjectDraft);
            assertThat(result.isValid()).isFalse();
            assertThat(result.getIssues()).anyMatch(err ->
                    err.getMessage().contains("non-existent-obj-id") || err.getMessage().contains("does not exist in the Object Repository"));
        }
    }

    @Test
    @DisplayName("Validation must reject boundary violations in Phase 9 action parameters")
    void shouldRejectDraftWhenPhase9ActionHasInvalidParameters() {
        // Test invalid calendar date (Feb 31)
        UpdateTestCaseRequest invalidDateDraft = new UpdateTestCaseRequest(
                "Invalid Date Draft",
                null,
                null,
                List.of(new ActionNode("s-1", "Invalid Date", ActionType.SELECT_CALENDAR_DATE, "obj-calendar", Map.of(
                        "date", "2026-02-31"
                )))
        );
        TestCaseValidationResult dateResult = testCaseService.validateDraft("p-auth", invalidDateDraft);
        assertThat(dateResult.isValid()).isFalse();
        assertThat(dateResult.getIssues()).anyMatch(err -> err.getMessage().toLowerCase().contains("valid calendar date"));

        // Test invalid commitMode in INTERACT_TABLE_CELL
        UpdateTestCaseRequest invalidCommitDraft = new UpdateTestCaseRequest(
                "Invalid Commit Draft",
                null,
                null,
                List.of(new ActionNode("s-1", "Invalid Commit", ActionType.INTERACT_TABLE_CELL, "obj-grid", Map.of(
                        "rowIndex", 0,
                        "columnHeader", "Col",
                        "commitMode", "INVALID_MODE"
                )))
        );
        TestCaseValidationResult commitResult = testCaseService.validateDraft("p-auth", invalidCommitDraft);
        assertThat(commitResult.isValid()).isFalse();
        assertThat(commitResult.getIssues()).anyMatch(err -> err.getMessage().contains("commitMode"));

        // Test negative rowIndex in INTERACT_TABLE_CELL
        UpdateTestCaseRequest negativeRowDraft = new UpdateTestCaseRequest(
                "Negative Row Draft",
                null,
                null,
                List.of(new ActionNode("s-1", "Negative Row", ActionType.INTERACT_TABLE_CELL, "obj-grid", Map.of(
                        "rowIndex", -1,
                        "columnHeader", "Col"
                )))
        );
        TestCaseValidationResult negativeRowResult = testCaseService.validateDraft("p-auth", negativeRowDraft);
        assertThat(negativeRowResult.isValid()).isFalse();
        assertThat(negativeRowResult.getIssues()).anyMatch(err -> err.getMessage().contains("rowIndex"));
    }
}
