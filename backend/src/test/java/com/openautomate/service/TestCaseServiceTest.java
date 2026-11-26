package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.exception.TestCaseConflictException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.model.*;
import com.openautomate.model.flow.ActionNode;
import org.junit.jupiter.api.BeforeEach;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class TestCaseServiceTest {

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private ObjectRepositoryFilesystemService objFilesystemService;

    @Autowired
    private TestCaseService testCaseService;

    private Project project1;
    private Project project2;
    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        registryService.clear();
        userRepository.deleteAll();

        ownerUser = new com.openautomate.repository.entity.UserEntity("owner@tc.test", "hash", "TC Owner");
        ownerUser = userRepository.saveAndFlush(ownerUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        ownerUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        Path p1Path = tempDir.resolve("ws").resolve("Project1");
        Path p2Path = tempDir.resolve("ws").resolve("Project2");
        Files.createDirectories(p1Path.resolve("objects"));
        Files.createDirectories(p1Path.resolve("tests"));
        Files.createDirectories(p2Path.resolve("objects"));
        Files.createDirectories(p2Path.resolve("tests"));

        project1 = registryService.save(new Project("p1", "Project1", "desc", ProjectType.WEB, p1Path.toString(), Instant.now(), Instant.now(), ownerUser.getId()));
        project2 = registryService.save(new Project("p2", "Project2", "desc", ProjectType.WEB, p2Path.toString(), Instant.now(), Instant.now(), ownerUser.getId()));
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void shouldCreateAndRetrieveTestCase() {
        CreateTestCaseRequest request = new CreateTestCaseRequest(
                "Verify Checkout",
                "Checkout smoke test",
                List.of("checkout", "e2e"),
                List.of(
                        new ActionNode("s-1", "Open Store", ActionType.OPEN_URL, null, Map.of("url", "https://shop.example.com"))
                )
        );

        TestCaseResponse created = testCaseService.createTestCase("p1", request);
        assertThat(created.getId()).isNotBlank();
        assertThat(created.getName()).isEqualTo("Verify Checkout");
        assertThat(created.getNodes()).hasSize(1);
        assertThat(created.getTags()).containsExactly("checkout", "e2e");

        TestCaseResponse fetched = testCaseService.getTestCase("p1", created.getId());
        assertThat(fetched.getName()).isEqualTo("Verify Checkout");
    }

    @Test
    void shouldEnforceUniqueNameWithinProject() {
        CreateTestCaseRequest req1 = new CreateTestCaseRequest("Unique Test", null, null, null);
        testCaseService.createTestCase("p1", req1);

        CreateTestCaseRequest req2 = new CreateTestCaseRequest("unique test", null, null, null);
        assertThatThrownBy(() -> testCaseService.createTestCase("p1", req2))
                .isInstanceOf(TestCaseConflictException.class)
                .hasMessageContaining("unique test");
    }

    @Test
    void shouldAllowSameNameInDifferentProjects() {
        CreateTestCaseRequest req = new CreateTestCaseRequest("Shared Name Test", null, null, null);

        TestCaseResponse tc1 = testCaseService.createTestCase("p1", req);
        TestCaseResponse tc2 = testCaseService.createTestCase("p2", req);

        assertThat(tc1.getName()).isEqualTo("Shared Name Test");
        assertThat(tc2.getName()).isEqualTo("Shared Name Test");
        assertThat(tc1.getId()).isNotEqualTo(tc2.getId());
    }

    @Test
    void shouldUpdateTestCase() {
        CreateTestCaseRequest createReq = new CreateTestCaseRequest("Original Name", "Desc 1", List.of("v1"), null);
        TestCaseResponse created = testCaseService.createTestCase("p1", createReq);

        UpdateTestCaseRequest updateReq = new UpdateTestCaseRequest(
                "Updated Name",
                "Desc 2",
                List.of("v2"),
                List.of(new ActionNode("step-new", "Open", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")))
        );

        TestCaseResponse updated = testCaseService.updateTestCase("p1", created.getId(), updateReq);
        assertThat(updated.getName()).isEqualTo("Updated Name");
        assertThat(updated.getDescription()).isEqualTo("Desc 2");
        assertThat(updated.getTags()).containsExactly("v2");
        assertThat(updated.getNodes()).hasSize(1);
    }

    @Test
    void shouldDeleteTestCase() {
        CreateTestCaseRequest req = new CreateTestCaseRequest("To Delete", null, null, null);
        TestCaseResponse created = testCaseService.createTestCase("p1", req);

        testCaseService.deleteTestCase("p1", created.getId());

        assertThatThrownBy(() -> testCaseService.getTestCase("p1", created.getId()))
                .isInstanceOf(TestCaseNotFoundException.class);
    }

    @Test
    void shouldDuplicateTestCaseWithUniqueName() {
        CreateTestCaseRequest req = new CreateTestCaseRequest(
                "Order Flow",
                "Description",
                List.of("sales"),
                List.of(new ActionNode("s-1", "Step 1", ActionType.OPEN_URL, null, Map.of("url", "https://shop.com")))
        );
        TestCaseResponse original = testCaseService.createTestCase("p1", req);

        // First duplicate without name param -> generates "Copy of Order Flow"
        TestCaseResponse dup1 = testCaseService.duplicateTestCase("p1", original.getId(), null);
        assertThat(dup1.getName()).isEqualTo("Copy of Order Flow");
        assertThat(dup1.getId()).isNotEqualTo(original.getId());
        assertThat(dup1.getNodes()).hasSize(1);
        assertThat(dup1.getNodes().get(0).getId()).isEqualTo("s-1");

        // Second duplicate -> generates "Copy of Order Flow (1)"
        TestCaseResponse dup2 = testCaseService.duplicateTestCase("p1", original.getId(), null);
        assertThat(dup2.getName()).isEqualTo("Copy of Order Flow (1)");
    }

    @Test
    void shouldValidateSavedTestCaseAgainstObjectRepository() {
        // Create an object in p1
        TestObject testObject = new TestObject(
                "2.0",
                "obj-btn",
                "SubmitButton",
                null,
                "Checkout",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                List.of(),
                List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "button.submit", 1, true, false)),
                Instant.now().toString(),
                Instant.now().toString()
        );
        Path objectsDir = objFilesystemService.getObjectsDirectory(Path.of(project1.getPath()));
        objFilesystemService.saveObject(objectsDir, testObject);

        // Create testcase referencing this object and one non-existent object
        CreateTestCaseRequest req = new CreateTestCaseRequest(
                "Validation Test",
                null,
                null,
                List.of(
                        new ActionNode("s-1", "Click existing", ActionType.CLICK, "obj-btn", Map.of()),
                        new ActionNode("s-2", "Click missing", ActionType.CLICK, "obj-missing-id", Map.of())
                )
        );
        TestCaseResponse created = testCaseService.createTestCase("p1", req);

        TestCaseValidationResult result = testCaseService.validateTestCase("p1", created.getId());
        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorCount()).isEqualTo(1);
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("obj-missing-id"));
    }

    @Test
    void shouldRejectUnauthenticatedUser() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        CreateTestCaseRequest req = new CreateTestCaseRequest("Unauth Test", null, null, null);
        assertThatThrownBy(() -> testCaseService.createTestCase("p1", req))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void shouldRejectNonMemberUser() {
        com.openautomate.repository.entity.UserEntity outsider = userRepository.saveAndFlush(
                new com.openautomate.repository.entity.UserEntity("outsider@tc.test", "hash", "Outsider"));
        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        outsider.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        CreateTestCaseRequest req = new CreateTestCaseRequest("Outsider Test", null, null, null);
        assertThatThrownBy(() -> testCaseService.createTestCase("p1", req))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
}
