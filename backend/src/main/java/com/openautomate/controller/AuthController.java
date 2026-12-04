package com.openautomate.controller;

import com.openautomate.dto.auth.ChangePasswordRequestDto;
import com.openautomate.dto.auth.CsrfTokenResponseDto;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.UserResponseDto;
import com.openautomate.service.auth.AuthenticationService;
import com.openautomate.service.auth.DevAdminBootstrapService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationService authenticationService;
    private final DevAdminBootstrapService devAdminBootstrapService;
    private final com.openautomate.security.BrowserCookiePolicy browserCookiePolicy;

    public AuthController(AuthenticationService authenticationService) {
        this(authenticationService, null, null);
    }

    public AuthController(AuthenticationService authenticationService,
                          DevAdminBootstrapService devAdminBootstrapService) {
        this(authenticationService, devAdminBootstrapService, null);
    }

    @Autowired
    public AuthController(AuthenticationService authenticationService,
                          @Autowired(required = false) DevAdminBootstrapService devAdminBootstrapService,
                          @Autowired(required = false) com.openautomate.security.BrowserCookiePolicy browserCookiePolicy) {
        this.authenticationService = authenticationService;
        this.devAdminBootstrapService = devAdminBootstrapService;
        this.browserCookiePolicy = browserCookiePolicy != null
                ? browserCookiePolicy
                : new com.openautomate.security.BrowserCookiePolicy(false, "lax");
    }

    public record BootstrapDevAdminRequest(
            @NotBlank @Email String email,
            @NotBlank String password,
            String fullName
    ) {}

    /**
     * Initializes and returns the CSRF token for the client.
     * The token is also populated into the XSRF-TOKEN cookie.
     */
    @GetMapping("/csrf")
    public ResponseEntity<CsrfTokenResponseDto> getCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken == null) {
            csrfToken = (CsrfToken) request.getAttribute("_csrf");
        }
        String token = csrfToken != null ? csrfToken.getToken() : "";
        String param = csrfToken != null ? csrfToken.getParameterName() : "_csrf";

        // Explicitly write XSRF-TOKEN cookie using centralized Secure/SameSite/Path policy
        response.addHeader(org.springframework.http.HttpHeaders.SET_COOKIE,
                browserCookiePolicy.buildCsrfCookie(token).toString());

        return ResponseEntity.ok(new CsrfTokenResponseDto(token, "X-XSRF-TOKEN", param));
    }

    /**
     * Authenticates the user with email and password, establishing a stateful HTTP session.
     */
    @PostMapping("/login")
    public ResponseEntity<UserResponseDto> login(@Valid @RequestBody LoginRequestDto loginRequest,
                                                 HttpServletRequest request,
                                                 HttpServletResponse response) {
        UserResponseDto user = authenticationService.login(loginRequest, request, response);
        return ResponseEntity.ok(user);
    }

    /**
     * Invalidates the server-side HTTP session and clears authentication cookies.
     */
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest request, HttpServletResponse response) {
        authenticationService.logout(request, response);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    /**
     * Returns the safe profile and authentication status of the currently authenticated user.
     */
    @GetMapping("/me")
    public ResponseEntity<UserResponseDto> getCurrentUser() {
        UserResponseDto user = authenticationService.getCurrentUser();
        return ResponseEntity.ok(user);
    }

    /**
     * Allows an authenticated user to change their password or satisfy a mandatory initial password change.
     */
    @PostMapping("/change-password")
    public ResponseEntity<UserResponseDto> changePassword(@Valid @RequestBody ChangePasswordRequestDto requestDto,
                                                          HttpServletRequest request,
                                                          HttpServletResponse response) {
        UserResponseDto user = authenticationService.changePassword(requestDto, request, response);
        return ResponseEntity.ok(user);
    }

    /**
     * Secret-gated single-use initial ROLE_DEV_ADMIN bootstrap endpoint.
     * Permanently returns 409 Conflict after platform_bootstrap_state.is_bootstrapped = true
     * and returns 403 Forbidden unless OPENAUTOMATE_DEV_ADMIN_BOOTSTRAP_SECRET is configured and matches.
     */
    @PostMapping("/bootstrap-dev-admin")
    public ResponseEntity<UserResponseDto> bootstrapInitialDevAdmin(
            @RequestHeader(value = "X-OpenAutomate-Bootstrap-Secret", required = false) String bootstrapSecret,
            @Valid @RequestBody BootstrapDevAdminRequest requestBody,
            HttpServletRequest request) {
        if (devAdminBootstrapService == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bootstrap service unavailable");
        }
        try {
            UserResponseDto created = devAdminBootstrapService.bootstrapWithSecret(
                    bootstrapSecret,
                    requestBody.email(),
                    requestBody.password(),
                    requestBody.fullName(),
                    request != null ? request.getRemoteAddr() : "127.0.0.1",
                    request != null ? request.getHeader("User-Agent") : "Bootstrap-Client"
            );
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (org.springframework.security.access.AccessDeniedException ex) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, ex.getMessage(), ex);
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage(), ex);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    /**
     * Nginx internal subrequest endpoint for Grafana verification (§2.3 / Endpoint #20).
     * Emits X-Auth-User and X-Auth-Role: Editor headers for authenticated DEV_ADMIN.
     */
    @GetMapping("/verify-dev-admin")
    @org.springframework.security.access.prepost.PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
    public ResponseEntity<Void> verifyDevAdmin(java.security.Principal principal) {
        String username = principal != null ? principal.getName() : "dev_admin";
        String sanitizedUser = username.replaceAll("[^a-zA-Z0-9._-]", "");
        if (sanitizedUser.isEmpty()) {
            sanitizedUser = "dev_admin";
        }
        return ResponseEntity.ok()
                .header("X-Auth-User", sanitizedUser)
                .header("X-Auth-Role", "Editor")
                .build();
    }
}
