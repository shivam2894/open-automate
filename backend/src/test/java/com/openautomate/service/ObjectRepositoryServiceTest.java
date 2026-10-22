package com.openautomate.service;

import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.TestObjectSummaryResponse;
import com.openautomate.dto.UpdateTestObjectRequest;
import com.openautomate.exception.TestObjectConflictException;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.exception.TestObjectValidationException;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ObjectRepositoryServiceTest {

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @TempDir
    Path tempDir;

    private Project projectA;
    private Project projectB;
    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp() throws IOException {
        registryService.clear();
        userRepository.deleteAll();

        ownerUser = new com.openautomate.repository.entity.UserEntity("owner@or.test", "hash", "OR Owner");
        ownerUser = userRepository.saveAndFlush(ownerUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        ownerUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        Path dirA = tempDir.resolve("ws/ProjectA");
        Files.createDirectories(dirA.resolve("objects"));
        projectA = registryService.save(new Project("proj-a", "ProjectA", "desc", ProjectType.WEB, dirA.toString(), Instant.now(), Instant.now(), ownerUser.getId()));

        Path dirB = tempDir.resolve("ws/ProjectB");
        Files.createDirectories(dirB.resolve("objects"));
        projectB = registryService.save(new Project("proj-b", "ProjectB", "desc", ProjectType.WEB, dirB.toString(), Instant.now(), Instant.now(), ownerUser.getId()));
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void createAndGetObject_success() {
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "Username_Field",
                "Username input on login form",
                "Auth",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.LABEL, "Username", 1, true, true),
                        new TestObjectLocatorDto(null, LocatorStrategy.PLACEHOLDER, "Enter your username", 2, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#username", 3, true, null)
                )
        );

        TestObjectResponse created = objectRepositoryService.createObject(projectA.getId(), request);

        assertThat(created.getId()).isNotBlank();
        assertThat(created.getName()).isEqualTo("Username_Field");
        assertThat(created.getLocators()).hasSize(3);

        TestObjectResponse retrieved = objectRepositoryService.getObject(projectA.getId(), created.getId());
        assertThat(retrieved.getName()).isEqualTo("Username_Field");
        assertThat(retrieved.getLocators().get(0).getStrategy()).isEqualTo(LocatorStrategy.LABEL);
    }

    @Test
    void createObject_duplicateName_throwsConflict() {
        CreateTestObjectRequest req1 = new CreateTestObjectRequest(
                "SubmitBtn", "desc", "Auth",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "btn", 1, true, null))
        );
        objectRepositoryService.createObject(projectA.getId(), req1);

        CreateTestObjectRequest req2 = new CreateTestObjectRequest(
                "SubmitBtn", "different desc", "Auth",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "button", 1, true, null))
        );

        assertThatThrownBy(() -> objectRepositoryService.createObject(projectA.getId(), req2))
                .isInstanceOf(TestObjectConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void projectIsolation_projectBCannotAccessProjectAObjects() {
        CreateTestObjectRequest req = new CreateTestObjectRequest(
                "SecretObj", "desc", "Auth",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "secret", 1, true, null))
        );
        TestObjectResponse objA = objectRepositoryService.createObject(projectA.getId(), req);

        // Project B listing should be empty
        List<TestObjectSummaryResponse> bList = objectRepositoryService.listObjects(projectB.getId(), null);
        assertThat(bList).isEmpty();

        // Project B cannot retrieve Project A's object
        assertThatThrownBy(() -> objectRepositoryService.getObject(projectB.getId(), objA.getId()))
                .isInstanceOf(TestObjectNotFoundException.class);
    }

    @Test
    void updateObject_success() {
        CreateTestObjectRequest createReq = new CreateTestObjectRequest(
                "OldName", "desc", "Cat",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.TEXT, "Old Value", 1, true, null))
        );
        TestObjectResponse created = objectRepositoryService.createObject(projectA.getId(), createReq);

        UpdateTestObjectRequest updateReq = new UpdateTestObjectRequest(
                "NewName", "updated desc", "UpdatedCat",
                List.of(
                        new TestObjectLocatorDto("l1", LocatorStrategy.XPATH, "//div[@id='new']", 1, true, null),
                        new TestObjectLocatorDto("l2", LocatorStrategy.CSS, ".new-class", 2, false, null)
                )
        );

        TestObjectResponse updated = objectRepositoryService.updateObject(projectA.getId(), created.getId(), updateReq);
        assertThat(updated.getName()).isEqualTo("NewName");
        assertThat(updated.getCategory()).isEqualTo("UpdatedCat");
        assertThat(updated.getLocators()).hasSize(2);
        assertThat(updated.getLocators().get(1).isEnabled()).isFalse();
    }

    @Test
    void deleteObject_success() {
        CreateTestObjectRequest createReq = new CreateTestObjectRequest(
                "ToDelete", "desc", "Cat",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.ROLE, "button", 1, true, null))
        );
        TestObjectResponse created = objectRepositoryService.createObject(projectA.getId(), createReq);

        objectRepositoryService.deleteObject(projectA.getId(), created.getId());

        assertThatThrownBy(() -> objectRepositoryService.getObject(projectA.getId(), created.getId()))
                .isInstanceOf(TestObjectNotFoundException.class);
    }

    @Test
    void createObject_emptyLocators_throwsValidationException() {
        CreateTestObjectRequest req = new CreateTestObjectRequest("BadObj", "desc", "Cat", List.of());
        assertThatThrownBy(() -> objectRepositoryService.createObject(projectA.getId(), req))
                .isInstanceOf(TestObjectValidationException.class);
    }

    @Test
    void unauthenticatedUser_cannotAccessObjectRepository() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        CreateTestObjectRequest req = new CreateTestObjectRequest("UnauthObj", "desc", "Cat",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.ROLE, "button", 1, true, null)));
        assertThatThrownBy(() -> objectRepositoryService.createObject(projectA.getId(), req))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test
    void nonMemberUser_cannotAccessObjectRepository() {
        com.openautomate.repository.entity.UserEntity outsider = userRepository.saveAndFlush(
                new com.openautomate.repository.entity.UserEntity("outsider@or.test", "hash", "Outsider"));
        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        outsider.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        CreateTestObjectRequest req = new CreateTestObjectRequest("OutsiderObj", "desc", "Cat",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.ROLE, "button", 1, true, null)));
        assertThatThrownBy(() -> objectRepositoryService.createObject(projectA.getId(), req))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }
}
