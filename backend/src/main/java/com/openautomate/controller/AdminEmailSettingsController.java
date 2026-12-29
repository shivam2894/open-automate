package com.openautomate.controller;

import com.openautomate.dto.admin.EmailSettingsResponse;
import com.openautomate.dto.admin.TestEmailSettingsRequest;
import com.openautomate.dto.admin.TestEmailSettingsResponse;
import com.openautomate.dto.admin.UpdateEmailSettingsRequest;
import com.openautomate.service.admin.PlatformSmtpConfigService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/email-settings")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class AdminEmailSettingsController {

    private final PlatformSmtpConfigService smtpConfigService;

    public AdminEmailSettingsController(PlatformSmtpConfigService smtpConfigService) {
        this.smtpConfigService = smtpConfigService;
    }

    @GetMapping
    public ResponseEntity<EmailSettingsResponse> getEmailSettings() {
        return ResponseEntity.ok(smtpConfigService.getSettings());
    }

    @PutMapping
    public ResponseEntity<EmailSettingsResponse> updateEmailSettings(
            @Valid @RequestBody UpdateEmailSettingsRequest request) {
        return ResponseEntity.ok(smtpConfigService.updateSettings(request));
    }

    @PostMapping("/test")
    public ResponseEntity<TestEmailSettingsResponse> sendTestEmail(
            @Valid @RequestBody TestEmailSettingsRequest request) {
        return ResponseEntity.ok(smtpConfigService.sendTestEmail(request));
    }
}
