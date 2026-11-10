package com.openautomate.service.deployment;

import com.openautomate.model.deployment.DeploymentLifecycleState;
import com.openautomate.repository.SystemDeploymentConfigurationJpaRepository;
import com.openautomate.repository.entity.SystemDeploymentConfigurationEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DeploymentLifecycleServiceTest {

    @Mock
    private SystemDeploymentConfigurationJpaRepository repository;

    private DeploymentLifecycleService service;

    @BeforeEach
    void setUp() {
        service = new DeploymentLifecycleService(repository);
    }

    @Test
    @DisplayName("Should return default configuration if table is empty")
    void shouldReturnDefaultIfEmpty() {
        when(repository.findAuthoritativeConfiguration()).thenReturn(Optional.empty());

        SystemDeploymentConfigurationEntity config = service.getCurrentConfiguration();

        assertThat(config).isNotNull();
        assertThat(config.getLifecycleState()).isEqualTo(DeploymentLifecycleState.UNPROVISIONED);
        assertThat(config.getDesiredWorkers()).isEqualTo(0);
        assertThat(config.getUpdatedBy()).isEqualTo("SYSTEM");
    }

    @Test
    @DisplayName("Should allow valid transitions: UNPROVISIONED -> ACTIVE -> DRAINING -> DECOMMISSIONED")
    void shouldAllowValidLifecycleTransitions() {
        SystemDeploymentConfigurationEntity entity = new SystemDeploymentConfigurationEntity(
                DeploymentLifecycleState.UNPROVISIONED, 0, "SYSTEM"
        );
        when(repository.findAuthoritativeConfiguration()).thenReturn(Optional.of(entity));
        when(repository.saveAndFlush(any(SystemDeploymentConfigurationEntity.class))).thenAnswer(i -> i.getArgument(0));

        // 1. UNPROVISIONED -> ACTIVE
        SystemDeploymentConfigurationEntity s1 = service.transitionLifecycleState(DeploymentLifecycleState.ACTIVE, "admin@cdac.in");
        assertThat(s1.getLifecycleState()).isEqualTo(DeploymentLifecycleState.ACTIVE);
        assertThat(s1.getUpdatedBy()).isEqualTo("admin@cdac.in");

        // 2. ACTIVE -> DRAINING
        SystemDeploymentConfigurationEntity s2 = service.transitionLifecycleState(DeploymentLifecycleState.DRAINING, "admin@cdac.in");
        assertThat(s2.getLifecycleState()).isEqualTo(DeploymentLifecycleState.DRAINING);

        // 3. DRAINING -> DECOMMISSIONED
        SystemDeploymentConfigurationEntity s3 = service.transitionLifecycleState(DeploymentLifecycleState.DECOMMISSIONED, "ops@cdac.in");
        assertThat(s3.getLifecycleState()).isEqualTo(DeploymentLifecycleState.DECOMMISSIONED);
        assertThat(s3.getUpdatedBy()).isEqualTo("ops@cdac.in");
    }

    @Test
    @DisplayName("Should reject invalid lifecycle transitions: DECOMMISSIONED -> DRAINING")
    void shouldRejectInvalidTransitions() {
        SystemDeploymentConfigurationEntity entity = new SystemDeploymentConfigurationEntity(
                DeploymentLifecycleState.DECOMMISSIONED, 0, "SYSTEM"
        );
        when(repository.findAuthoritativeConfiguration()).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> service.transitionLifecycleState(DeploymentLifecycleState.DRAINING, "admin@cdac.in"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Illegal capacity lifecycle state transition");
    }

    @Test
    @DisplayName("Should update desired workers pool count")
    void shouldUpdateDesiredWorkers() {
        SystemDeploymentConfigurationEntity entity = new SystemDeploymentConfigurationEntity(
                DeploymentLifecycleState.ACTIVE, 2, "SYSTEM"
        );
        when(repository.findAuthoritativeConfiguration()).thenReturn(Optional.of(entity));
        when(repository.saveAndFlush(any(SystemDeploymentConfigurationEntity.class))).thenAnswer(i -> i.getArgument(0));

        SystemDeploymentConfigurationEntity updated = service.setDesiredWorkers(5, "admin@cdac.in");

        assertThat(updated.getDesiredWorkers()).isEqualTo(5);
        assertThat(updated.getUpdatedBy()).isEqualTo("admin@cdac.in");
    }

    @Test
    @DisplayName("Should reject negative desired workers pool count")
    void shouldRejectNegativeDesiredWorkers() {
        assertThatThrownBy(() -> service.setDesiredWorkers(-1, "admin@cdac.in"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("desiredWorkers cannot be negative");
    }
}

