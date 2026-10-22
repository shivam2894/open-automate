package com.openautomate.service;

import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.repository.ProjectJpaRepository;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ProjectRegistryServiceTest {

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private ProjectRegistryService registryService;

    @TempDir
    Path tempDir;

    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp() {
        registryService.clear();
        userRepository.deleteAll();
        ownerUser = new com.openautomate.repository.entity.UserEntity("owner@registry.test", "hash", "Registry Owner");
        ownerUser = userRepository.saveAndFlush(ownerUser);
    }

    @Test
    void saveAndFindById_persistsAndRetrievesProject() {
        Project project = new Project(
                "p-100",
                "EcommerceTests",
                "E-Commerce Web Suite",
                ProjectType.WEB,
                "/path/to/EcommerceTests",
                Instant.now(),
                Instant.now(),
                ownerUser.getId()
        );

        Project saved = registryService.save(project);
        assertThat(saved.getId()).isEqualTo("p-100");
        assertThat(saved.getOwnerId()).isEqualTo(ownerUser.getId());

        Optional<Project> retrieved = registryService.findById("p-100");
        assertThat(retrieved).isPresent();
        assertThat(retrieved.get().getName()).isEqualTo("EcommerceTests");
        assertThat(retrieved.get().getProjectType()).isEqualTo(ProjectType.WEB);
        assertThat(retrieved.get().getOwnerId()).isEqualTo(ownerUser.getId());

        // Verify that matching OWNER membership was created in membershipRepository
        assertThat(membershipRepository.existsByProjectIdAndUserId("p-100", ownerUser.getId())).isTrue();
    }

    @Test
    void persistenceAcrossServiceRestarts() {
        Project project = new Project(
                "p-200",
                "BillingTests",
                "Billing Suite",
                ProjectType.WEB,
                "/path/to/BillingTests",
                Instant.now(),
                Instant.now(),
                ownerUser.getId()
        );
        registryService.save(project);

        // Create new service instance pointing to same PostgreSQL repository
        ProjectRegistryService newInstance = new ProjectRegistryService(projectRepository, membershipRepository);

        List<Project> all = newInstance.findAll();
        assertThat(all).hasSize(1);
        assertThat(all.get(0).getName()).isEqualTo("BillingTests");
        assertThat(all.get(0).getOwnerId()).isEqualTo(ownerUser.getId());
    }

    @Test
    void deleteById_removesFromRegistry_doesNotTouchDisk() throws IOException {
        Path fakeProjectPath = tempDir.resolve("ws/DummyProject");
        Files.createDirectories(fakeProjectPath);
        Files.writeString(fakeProjectPath.resolve("dummy.txt"), "important data");

        Project project = new Project(
                "p-300",
                "DummyProject",
                "Dummy",
                ProjectType.WEB,
                fakeProjectPath.toString(),
                Instant.now(),
                Instant.now(),
                ownerUser.getId()
        );
        registryService.save(project);

        boolean removed = registryService.deleteById("p-300");
        assertThat(removed).isTrue();
        assertThat(registryService.findById("p-300")).isEmpty();

        // Verify that the files on disk were NOT deleted!
        assertThat(Files.exists(fakeProjectPath)).isTrue();
        assertThat(Files.exists(fakeProjectPath.resolve("dummy.txt"))).isTrue();
    }

    @Test
    void save_withoutOwnerId_throwsIllegalStateException() {
        Project project = new Project(
                "p-no-owner",
                "NoOwnerProject",
                "No Owner Description",
                ProjectType.WEB,
                "/path/to/NoOwner",
                Instant.now(),
                Instant.now(),
                null
        );

        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> {
            registryService.save(project);
        });
    }

    @Test
    void nonExistentProjectQuery_returnsEmptyCleanly() {
        Optional<Project> missing = registryService.findById("non-existent-id");
        assertThat(missing).isEmpty();

        Optional<Project> missingByName = registryService.findByName("NonExistentName");
        assertThat(missingByName).isEmpty();

        Optional<Project> nullId = registryService.findById(null);
        assertThat(nullId).isEmpty();
    }
}
