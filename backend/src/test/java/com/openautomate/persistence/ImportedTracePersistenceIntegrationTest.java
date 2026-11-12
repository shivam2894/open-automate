package com.openautomate.persistence;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ImportedTraceJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ImportedTraceEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ImportedTracePersistenceIntegrationTest {

    @Autowired
    private ImportedTraceJpaRepository traceRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private UserJpaRepository userRepository;

    private ProjectEntity project;
    private UserEntity user;

    @BeforeEach
    void setUp() {
        user = new UserEntity("traceuser@example.com", "HashPass123!", "Trace Tester");
        user = userRepository.save(user);

        project = new ProjectEntity(
                "trace-test-proj-" + UUID.randomUUID().toString().substring(0, 8),
                "Trace Project",
                "Project for testing trace persistence",
                ProjectType.WEB,
                "/tmp/test-project",
                Instant.now(),
                Instant.now(),
                user.getId()
        );
        project = projectRepository.save(project);
        membershipRepository.save(new com.openautomate.repository.entity.ProjectMembershipEntity(
                project.getId(), user.getId(), com.openautomate.model.auth.ProjectRole.OWNER
        ));
    }

    @Test
    @DisplayName("Should successfully insert and retrieve ImportedTraceEntity with jsonb metadata in PostgreSQL")
    void testInsertAndQueryImportedTraceWithJsonb() {
        ImportedTraceEntity entity = new ImportedTraceEntity();
        entity.setId("trace-" + UUID.randomUUID().toString().substring(0, 10));
        entity.setProject(project);
        entity.setName("Checkout Flow Trace");
        entity.setOriginalFilename("checkout.zip");
        entity.setStoragePath("traces/imported/" + entity.getId() + "/checkout.zip");
        entity.setSizeBytes(1024000L);
        entity.setSha256Hash("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        entity.setValidationStatus("READY");
        entity.setBrowserName("chromium");
        entity.setBrowserVersion("119.0");
        entity.setTraceDurationMs(3400L);
        entity.setMetadata("{\"actionCount\": 12, \"hasTraceEvents\": true}");
        entity.setCreatedByUserId(user.getId());
        entity.setUpdatedByUserId(user.getId());

        ImportedTraceEntity saved = traceRepository.saveAndFlush(entity);

        assertThat(saved).isNotNull();
        assertThat(saved.getId()).isEqualTo(entity.getId());

        Optional<ImportedTraceEntity> found = traceRepository.findByIdAndProjectId(saved.getId(), project.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getMetadata()).contains("actionCount");
        assertThat(found.get().getBrowserName()).isEqualTo("chromium");
        assertThat(found.get().getValidationStatus()).isEqualTo("READY");
    }
}
