package com.openautomate.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/**
 * Server-side Portainer SSO session broker for verified ROLE_DEV_ADMIN users.
 * Exchanges the server-mounted Portainer admin password for an HttpOnly session
 * cookie scoped to /portainer/ so credentials are never shipped to the browser.
 */
@RestController
@RequestMapping("/api/v1/admin/portainer")
@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
public class AdminPortainerController {

    private static final Logger log = LoggerFactory.getLogger(AdminPortainerController.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String portainerUrl;
    private final String portainerUsername;
    private final String passwordFilePath;
    private final String configuredPassword;

    public AdminPortainerController(
            ObjectMapper objectMapper,
            @Value("${openautomate.portainer.url:http://openautomate-portainer:9000}") String portainerUrl,
            @Value("${openautomate.portainer.username:admin}") String portainerUsername,
            @Value("${openautomate.portainer.password-file:/etc/portainer/admin_pass}") String passwordFilePath,
            @Value("${openautomate.portainer.password:}") String configuredPassword) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.portainerUrl = portainerUrl.endsWith("/")
                ? portainerUrl.substring(0, portainerUrl.length() - 1)
                : portainerUrl;
        this.portainerUsername = portainerUsername;
        this.passwordFilePath = passwordFilePath;
        this.configuredPassword = configuredPassword;
    }

    @PostMapping("/session")
    public ResponseEntity<Void> establishPortainerSession(HttpServletRequest request) {
        String password = resolveAdminPassword();
        if (password == null || password.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Portainer SSO credentials are not configured on the Control Plane"
            );
        }

        try {
            String body = objectMapper.writeValueAsString(
                    Map.of("Username", portainerUsername, "Password", password)
            );
            HttpRequest authReq = HttpRequest.newBuilder()
                    .uri(URI.create(portainerUrl + "/api/auth"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> authResp = httpClient.send(
                    authReq,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (authResp.statusCode() < 200 || authResp.statusCode() >= 300) {
                log.warn("Portainer server-side auth returned HTTP {}", authResp.statusCode());
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Portainer authentication failed"
                );
            }

            JsonNode json = objectMapper.readTree(authResp.body());
            String jwt = json.path("jwt").asText("");
            if (jwt.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Portainer authentication response missing session token"
                );
            }

            ResponseCookie cookie = ResponseCookie.from("portainer_api_key", jwt)
                    .httpOnly(true)
                    .secure(request.isSecure())
                    .path("/portainer/")
                    .sameSite("Lax")
                    .maxAge(Duration.ofHours(8))
                    .build();

            return ResponseEntity.noContent()
                    .header(HttpHeaders.SET_COOKIE, cookie.toString())
                    .build();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Unable to establish Portainer SSO session: {}", ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "Unable to reach Portainer service"
            );
        }
    }

    private String resolveAdminPassword() {
        if (passwordFilePath != null && !passwordFilePath.isBlank()) {
            try {
                Path p = Path.of(passwordFilePath);
                if (Files.isReadable(p)) {
                    String fileVal = Files.readString(p, StandardCharsets.UTF_8).trim();
                    if (!fileVal.isEmpty()) {
                        return fileVal;
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed reading Portainer password file: {}", ex.getMessage());
            }
        }
        return configuredPassword != null ? configuredPassword.trim() : "";
    }
}
