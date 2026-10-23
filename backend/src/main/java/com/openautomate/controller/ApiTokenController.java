package com.openautomate.controller;

import com.openautomate.dto.token.ApiTokenSummaryResponse;
import com.openautomate.dto.token.CreateApiTokenResponse;
import com.openautomate.dto.token.CreatePersonalTokenRequest;
import com.openautomate.service.ApiTokenService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller for managing Personal Access Tokens (PATs) for human users.
 * Endpoints:
 * - GET /api/v1/auth/tokens: List active personal tokens for current authenticated user
 * - POST /api/v1/auth/tokens: Create a new personal token for current authenticated user
 * - DELETE /api/v1/auth/tokens/{tokenId}: Revoke a personal token belonging to current authenticated user
 */
@RestController
@RequestMapping("/api/v1/auth/tokens")
public class ApiTokenController {

    private final ApiTokenService apiTokenService;

    public ApiTokenController(ApiTokenService apiTokenService) {
        this.apiTokenService = apiTokenService;
    }

    @GetMapping
    public ResponseEntity<List<ApiTokenSummaryResponse>> listPersonalTokens() {
        List<ApiTokenSummaryResponse> tokens = apiTokenService.listPersonalAccessTokens();
        return ResponseEntity.ok(tokens);
    }

    @PostMapping
    public ResponseEntity<CreateApiTokenResponse> createPersonalToken(@Valid @RequestBody CreatePersonalTokenRequest request) {
        CreateApiTokenResponse response = apiTokenService.createPersonalAccessToken(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{tokenId}")
    public ResponseEntity<Void> revokePersonalToken(@PathVariable UUID tokenId) {
        apiTokenService.revokePersonalAccessToken(tokenId);
        return ResponseEntity.noContent().build();
    }
}
