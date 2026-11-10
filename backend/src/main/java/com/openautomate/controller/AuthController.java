package com.openautomate.controller;

import com.openautomate.dto.auth.ChangePasswordRequestDto;
import com.openautomate.dto.auth.CsrfTokenResponseDto;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.UserResponseDto;
import com.openautomate.service.auth.AuthenticationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationService authenticationService;

    public AuthController(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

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

        // Explicitly write XSRF-TOKEN cookie so client gets cookie regardless of deferred loading
        jakarta.servlet.http.Cookie cookie = new jakarta.servlet.http.Cookie("XSRF-TOKEN", token);
        cookie.setPath("/");
        cookie.setHttpOnly(false);
        response.addCookie(cookie);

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
