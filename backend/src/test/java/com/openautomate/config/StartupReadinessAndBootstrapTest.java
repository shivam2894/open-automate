package com.openautomate.config;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.DevAdminBootstrapService;
import com.openautomate.service.persistence.PlatformBootstrapStateService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class StartupReadinessAndBootstrapTest {

    @Test
    void backgroundSchedulingBlockedUntilApplicationReadyWhenProductionEnabled() {
        StartupReadinessCoordinator coordinator = new StartupReadinessCoordinator();
        // Production default: backgroundTasksEnabled = true
        assertThat(coordinator.isApplicationReady()).isFalse();
        assertThat(coordinator.isBackgroundSchedulingAllowed()).isFalse();

        coordinator.onApplicationReady();

        assertThat(coordinator.isApplicationReady()).isTrue();
        assertThat(coordinator.isBackgroundSchedulingAllowed()).isTrue();
    }

    @Test
    void backgroundSchedulingRemainsDisabledInTestProfileAfterApplicationReady() {
        StartupReadinessCoordinator coordinator = new StartupReadinessCoordinator();
        ReflectionTestUtils.setField(coordinator, "backgroundTasksEnabled", false);

        coordinator.onApplicationReady();

        assertThat(coordinator.isApplicationReady()).isTrue();
        assertThat(coordinator.isBackgroundSchedulingAllowed()).isFalse();
    }

    @Test
    void devAdminBootstrapSkipsDbQueriesWhenStartupDisabledOrCredentialsUnset() {
        PlatformBootstrapStateService stateService = mock(PlatformBootstrapStateService.class);
        UserPlatformRoleJpaRepository roleRepo = mock(UserPlatformRoleJpaRepository.class);

        DevAdminBootstrapService service = new DevAdminBootstrapService(stateService, roleRepo);
        ReflectionTestUtils.setField(service, "startupBootstrapEnabled", false);
        ReflectionTestUtils.setField(service, "initialDevAdminEmail", "devadmin@cdac.in");
        ReflectionTestUtils.setField(service, "initialDevAdminPassword", "StrongPassword!123");

        service.tryStartupBootstrapFromEnvironment();
        verifyNoInteractions(stateService, roleRepo);

        ReflectionTestUtils.setField(service, "startupBootstrapEnabled", true);
        ReflectionTestUtils.setField(service, "initialDevAdminEmail", "");
        ReflectionTestUtils.setField(service, "initialDevAdminPassword", "");

        service.tryStartupBootstrapFromEnvironment();
        verifyNoInteractions(stateService, roleRepo);
    }

    @Test
    void devAdminBootstrapExecutesIdempotentlyWhenEnabledWithCredentials() {
        PlatformBootstrapStateService stateService = mock(PlatformBootstrapStateService.class);
        UserPlatformRoleJpaRepository roleRepo = mock(UserPlatformRoleJpaRepository.class);

        when(stateService.isBootstrapped()).thenReturn(false);
        when(roleRepo.existsByRole(PlatformRole.ROLE_DEV_ADMIN)).thenReturn(false);

        UserEntity created = new UserEntity();
        created.setId(UUID.randomUUID());
        created.setEmail("devadmin@cdac.in");
        when(stateService.bootstrapInitialDevAdminDirect(
                eq("devadmin@cdac.in"),
                eq("StrongPassword!123"),
                any(),
                eq("system:bootstrap"),
                eq("127.0.0.1"),
                eq("Startup-Env-Bootstrap")
        )).thenReturn(created);

        DevAdminBootstrapService service = new DevAdminBootstrapService(stateService, roleRepo);
        ReflectionTestUtils.setField(service, "startupBootstrapEnabled", true);
        ReflectionTestUtils.setField(service, "initialDevAdminEmail", "devadmin@cdac.in");
        ReflectionTestUtils.setField(service, "initialDevAdminPassword", "StrongPassword!123");
        ReflectionTestUtils.setField(service, "initialDevAdminFullName", "Platform Owner");

        service.tryStartupBootstrapFromEnvironment();

        verify(stateService).isBootstrapped();
        verify(roleRepo).existsByRole(PlatformRole.ROLE_DEV_ADMIN);
        verify(stateService).bootstrapInitialDevAdminDirect(
                "devadmin@cdac.in", "StrongPassword!123", "Platform Owner",
                "system:bootstrap", "127.0.0.1", "Startup-Env-Bootstrap");
    }
}

