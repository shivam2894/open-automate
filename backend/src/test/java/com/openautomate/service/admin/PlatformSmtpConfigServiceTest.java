package com.openautomate.service.admin;

import com.openautomate.dto.admin.EmailSettingsResponse;
import com.openautomate.dto.admin.UpdateEmailSettingsRequest;
import com.openautomate.repository.PlatformSmtpConfigJpaRepository;
import com.openautomate.repository.entity.PlatformSmtpConfigEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitCredentialEncryptionService;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PlatformSmtpConfigServiceTest {

    @Test
    void updateSettingsEncryptsPasswordAndPreservesWhenBlankOnSubsequentEdit() {
        PlatformSmtpConfigJpaRepository repo = mock(PlatformSmtpConfigJpaRepository.class);
        GitCredentialEncryptionService encryption = new GitCredentialEncryptionService("test-master-key-for-unit-tests");
        ProjectSecurityService securityService = mock(ProjectSecurityService.class);
        SecurityAuditService auditService = mock(SecurityAuditService.class);

        UserEntity admin = new UserEntity("admin@example.com", "hash", "Admin");
        admin.setId(UUID.randomUUID());
        when(securityService.getCurrentUser()).thenReturn(admin);

        final PlatformSmtpConfigEntity[] stored = new PlatformSmtpConfigEntity[1];
        when(repo.findById(1)).thenAnswer(inv -> Optional.ofNullable(stored[0]));
        when(repo.save(any(PlatformSmtpConfigEntity.class))).thenAnswer(inv -> {
            stored[0] = inv.getArgument(0);
            return stored[0];
        });

        PlatformSmtpConfigService service = new PlatformSmtpConfigService(
                repo, encryption, securityService, auditService,
                "", 587, "", "", true, true, "noreply@openautomate.local", "http://localhost:5173"
        );

        // 1. Initial save with password
        UpdateEmailSettingsRequest req1 = new UpdateEmailSettingsRequest();
        req1.setEnabled(true);
        req1.setHost("smtp.cdac.in");
        req1.setPort(25);
        req1.setUsername("shaileshw@cdac.in");
        req1.setPassword("secret-pass-123");
        req1.setSmtpAuth(false);
        req1.setStarttlsEnabled(false);
        req1.setFromAddress("shaileshw@cdac.in");

        EmailSettingsResponse resp1 = service.updateSettings(req1);
        assertTrue(resp1.isHasPassword());
        assertEquals("DATABASE", resp1.getSource());
        assertNotEquals("secret-pass-123", stored[0].getEncryptedPassword());

        // 2. Subsequent edit with blank password preserves existing encrypted password
        UpdateEmailSettingsRequest req2 = new UpdateEmailSettingsRequest();
        req2.setEnabled(true);
        req2.setHost("smtp.cdac.in");
        req2.setPort(587);
        req2.setUsername("shaileshw@cdac.in");
        req2.setPassword("");
        req2.setSmtpAuth(true);
        req2.setStarttlsEnabled(true);
        req2.setFromAddress("shaileshw@cdac.in");

        EmailSettingsResponse resp2 = service.updateSettings(req2);
        assertTrue(resp2.isHasPassword());
        assertEquals(587, resp2.getPort());

        PlatformSmtpConfigService.ResolvedSmtpRuntime runtime = service.resolveRuntime();
        assertTrue(runtime.isReady());
        assertEquals("secret-pass-123", runtime.password());
        assertNotNull(runtime.mailSender());
    }
}
