package com.openautomate.controller;

import com.openautomate.dto.localagent.*;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.localagent.LocalAgentAuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/local-agents")
public class LocalAgentController {

    private final LocalAgentAuthService localAgentAuthService;

    public LocalAgentController(LocalAgentAuthService localAgentAuthService) {
        this.localAgentAuthService = localAgentAuthService;
    }

    @PostMapping("/pairing-tokens")
    public ResponseEntity<PairingTokenResponse> createPairingToken(
            Authentication authentication,
            @Valid @RequestBody(required = false) CreatePairingTokenRequest request) {
        SecurityUser user = requireSecurityUser(authentication);
        PairingTokenResponse resp = localAgentAuthService.generatePairingToken(
                user.getId(), user.getEmail(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(resp);
    }

    @PostMapping("/register")
    public ResponseEntity<LocalAgentRegisterResponse> registerAgent(
            @Valid @RequestBody LocalAgentRegisterRequest request) {
        return ResponseEntity.ok(localAgentAuthService.registerAgent(request));
    }

    @PostMapping("/auth/session")
    public ResponseEntity<LocalAgentSessionResponse> establishSession(
            Authentication authentication,
            @Valid @RequestBody LocalAgentSessionRequest request) {
        if (authentication == null || !(authentication.getPrincipal() instanceof LocalAgentPrincipal principal)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Personal Agent credential required");
        }
        return ResponseEntity.ok(localAgentAuthService.establishSession(principal, request));
    }

    @GetMapping
    public ResponseEntity<List<LocalAgentSummaryDto>> listOwnedAgents(Authentication authentication) {
        SecurityUser user = requireSecurityUser(authentication);
        return ResponseEntity.ok(localAgentAuthService.listOwnedAgents(user.getId()));
    }

    @PatchMapping("/{workerId}")
    public ResponseEntity<LocalAgentSummaryDto> renameAgent(
            Authentication authentication,
            @PathVariable String workerId,
            @Valid @RequestBody RenameLocalAgentRequest request) {
        SecurityUser user = requireSecurityUser(authentication);
        return ResponseEntity.ok(localAgentAuthService.renameOwnedAgent(
                user.getId(), workerId, request.getDisplayName()));
    }

    @DeleteMapping("/{workerId}")
    public ResponseEntity<Void> revokeAgent(
            Authentication authentication,
            @PathVariable String workerId) {
        SecurityUser user = requireSecurityUser(authentication);
        localAgentAuthService.revokeAgent(user.getId(), user.getEmail(), workerId);
        return ResponseEntity.noContent().build();
    }

    private static SecurityUser requireSecurityUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (!(authentication.getPrincipal() instanceof SecurityUser user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Human user session required for Local Agent management");
        }
        return user;
    }
}
