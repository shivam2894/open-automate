package com.openautomate.service;

import com.openautomate.dto.token.*;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ApiTokenJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ServiceAccountJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ApiTokenEntity;
import com.openautomate.repository.entity.ServiceAccountEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.ApiTokenAuthenticationToken;
import com.openautomate.security.SecurityUser;
import com.openautomate.security.ServiceAccountPrincipal;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ApiTokenService {

    private static final Logger log = LoggerFactory.getLogger(ApiTokenService.class);
    private static final Pattern TOKEN_PATTERN = Pattern.compile("^oat_(s|p)_([0-9A-Za-z]{12})_([0-9A-Za-z_-]{43})$");
    private static final String BASE62_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ApiTokenJpaRepository tokenRepository;
    private final ServiceAccountJpaRepository serviceAccountRepository;
    private final ProjectJpaRepository projectRepository;
    private final UserJpaRepository userRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;

    public ApiTokenService(ApiTokenJpaRepository tokenRepository,
                           ServiceAccountJpaRepository serviceAccountRepository,
                           ProjectJpaRepository projectRepository,
                           UserJpaRepository userRepository,
                           ProjectSecurityService securityService,
                           SecurityAuditService auditService) {
        this.tokenRepository = tokenRepository;
        this.serviceAccountRepository = serviceAccountRepository;
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    @Transactional
    public CreateApiTokenResponse createServiceAccountToken(String projectId, UUID serviceAccountId, CreateApiTokenRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        if (!projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException("Project not found: " + projectId);
        }

        ServiceAccountEntity sa = serviceAccountRepository.findByIdAndProjectId(serviceAccountId, projectId)
                .orElseThrow(() -> new NoSuchElementException("Service account not found: " + serviceAccountId));

        if (!"ACTIVE".equalsIgnoreCase(sa.getStatus())) {
            throw new ProjectConflictException("Cannot create token for non-active service account: " + sa.getStatus());
        }

        UserEntity currentUser = securityService.getCurrentUser();
        int expiryDays = (request.expiresInDays() != null && request.expiresInDays() > 0) ? request.expiresInDays() : 90;
        Instant expiresAt = Instant.now().plus(expiryDays, ChronoUnit.DAYS);

        String keyId = generateKeyId();
        String secret = generateSecret();
        String rawToken = "oat_s_" + keyId + "_" + secret;
        String tokenHash = hashSecret(secret);

        ApiTokenEntity token = new ApiTokenEntity(
                keyId,
                tokenHash,
                request.name().trim(),
                "SERVICE_ACCOUNT",
                serviceAccountId,
                null,
                request.scopes(),
                expiresAt,
                currentUser.getId()
        );

        ApiTokenEntity saved = tokenRepository.save(token);

        auditService.recordProjectAuditEventTransactional(
                "API_TOKEN_CREATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "tokenId", saved.getId().toString(),
                        "keyId", saved.getKeyId(),
                        "name", saved.getName(),
                        "serviceAccountId", serviceAccountId.toString(),
                        "expiresAt", expiresAt.toString()
                )
        );

        log.info("Issued API token '{}' (key: {}) for service account '{}' in project '{}' expiring at {}",
                saved.getName(), saved.getKeyId(), sa.getName(), projectId, expiresAt);

        return new CreateApiTokenResponse(
                saved.getId(),
                saved.getKeyId(),
                saved.getName(),
                saved.getTokenType(),
                rawToken,
                saved.getScopes(),
                saved.getExpiresAt(),
                saved.getCreatedAt()
        );
    }

    @Transactional
    public CreateApiTokenResponse createPersonalAccessToken(CreatePersonalTokenRequest request) {
        UserEntity currentUser = securityService.getCurrentUser();
        int expiryDays = (request.expiresInDays() != null && request.expiresInDays() > 0) ? request.expiresInDays() : 90;
        Instant expiresAt = Instant.now().plus(expiryDays, ChronoUnit.DAYS);

        String keyId = generateKeyId();
        String secret = generateSecret();
        String rawToken = "oat_p_" + keyId + "_" + secret;
        String tokenHash = hashSecret(secret);

        ApiTokenEntity token = new ApiTokenEntity(
                keyId,
                tokenHash,
                request.name().trim(),
                "PERSONAL_ACCESS",
                null,
                currentUser.getId(),
                null,
                expiresAt,
                currentUser.getId()
        );

        ApiTokenEntity saved = tokenRepository.save(token);

        auditService.recordAuditEvent(
                "PERSONAL_TOKEN_CREATED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "tokenId", saved.getId().toString(),
                        "keyId", saved.getKeyId(),
                        "name", saved.getName(),
                        "expiresAt", expiresAt.toString()
                )
        );

        log.info("Issued personal access token '{}' (key: {}) for user '{}'",
                saved.getName(), saved.getKeyId(), currentUser.getEmail());

        return new CreateApiTokenResponse(
                saved.getId(),
                saved.getKeyId(),
                saved.getName(),
                saved.getTokenType(),
                rawToken,
                saved.getScopes(),
                saved.getExpiresAt(),
                saved.getCreatedAt()
        );
    }

    @Transactional
    public CreateApiTokenResponse rotateServiceAccountToken(String projectId, UUID serviceAccountId, UUID tokenId, RotateApiTokenRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ServiceAccountEntity sa = serviceAccountRepository.findByIdAndProjectId(serviceAccountId, projectId)
                .orElseThrow(() -> new NoSuchElementException("Service account not found: " + serviceAccountId));

        ApiTokenEntity predecessor = tokenRepository.findByIdAndServiceAccountId(tokenId, serviceAccountId)
                .orElseThrow(() -> new NoSuchElementException("API token not found: " + tokenId));

        if (predecessor.isRevoked()) {
            throw new ProjectConflictException("Cannot rotate an already revoked token");
        }
        if (predecessor.isExpired()) {
            throw new ProjectConflictException("Cannot rotate an expired token");
        }
        if (predecessor.getRotationSuccessorId() != null) {
            throw new ProjectConflictException("Token has already been rotated to successor: " + predecessor.getRotationSuccessorId());
        }

        UserEntity currentUser = securityService.getCurrentUser();

        // Deterministic 7-day predecessor expiration clamping
        Instant maxDeadline = Instant.now().plus(7, ChronoUnit.DAYS);
        if (predecessor.getExpiresAt() == null || predecessor.getExpiresAt().isAfter(maxDeadline)) {
            predecessor.setExpiresAt(maxDeadline);
        }

        int expiryDays = (request != null && request.expiresInDays() != null && request.expiresInDays() > 0)
                ? request.expiresInDays() : 90;
        Instant successorExpiresAt = Instant.now().plus(expiryDays, ChronoUnit.DAYS);

        String newKeyId = generateKeyId();
        String newSecret = generateSecret();
        String rawToken = "oat_s_" + newKeyId + "_" + newSecret;
        String tokenHash = hashSecret(newSecret);

        ApiTokenEntity successor = new ApiTokenEntity(
                newKeyId,
                tokenHash,
                predecessor.getName() + " (Rotated)",
                "SERVICE_ACCOUNT",
                serviceAccountId,
                null,
                predecessor.getScopes(),
                successorExpiresAt,
                currentUser.getId()
        );

        ApiTokenEntity savedSuccessor = tokenRepository.save(successor);

        predecessor.setRotationSuccessorId(savedSuccessor.getId());
        tokenRepository.save(predecessor);

        auditService.recordProjectAuditEventTransactional(
                "API_TOKEN_ROTATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "predecessorTokenId", predecessor.getId().toString(),
                        "successorTokenId", savedSuccessor.getId().toString(),
                        "successorKeyId", savedSuccessor.getKeyId(),
                        "predecessorExpiresAt", predecessor.getExpiresAt().toString()
                )
        );

        log.info("Rotated token '{}' (key: {}) in project '{}'; predecessor clamped to {}",
                predecessor.getName(), predecessor.getKeyId(), projectId, predecessor.getExpiresAt());

        return new CreateApiTokenResponse(
                savedSuccessor.getId(),
                savedSuccessor.getKeyId(),
                savedSuccessor.getName(),
                savedSuccessor.getTokenType(),
                rawToken,
                savedSuccessor.getScopes(),
                savedSuccessor.getExpiresAt(),
                savedSuccessor.getCreatedAt()
        );
    }

    @Transactional
    public void revokeServiceAccountToken(String projectId, UUID serviceAccountId, UUID tokenId) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ApiTokenEntity token = tokenRepository.findByIdAndServiceAccountId(tokenId, serviceAccountId)
                .orElseThrow(() -> new NoSuchElementException("API token not found: " + tokenId));

        if (token.getRevokedAt() != null) {
            return; // Already revoked
        }

        UserEntity currentUser = securityService.getCurrentUser();
        token.setRevokedAt(Instant.now());
        tokenRepository.save(token);

        auditService.recordProjectAuditEventTransactional(
                "API_TOKEN_REVOKED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "tokenId", tokenId.toString(),
                        "keyId", token.getKeyId(),
                        "serviceAccountId", serviceAccountId.toString()
                )
        );

        log.info("Revoked API token '{}' (key: {}) for service account '{}'",
                token.getName(), token.getKeyId(), serviceAccountId);
    }

    @Transactional
    public void revokePersonalAccessToken(UUID tokenId) {
        UserEntity currentUser = securityService.getCurrentUser();
        ApiTokenEntity token = tokenRepository.findByIdAndUserId(tokenId, currentUser.getId())
                .orElseThrow(() -> new NoSuchElementException("API token not found: " + tokenId));

        if (token.getRevokedAt() != null) {
            return;
        }

        token.setRevokedAt(Instant.now());
        tokenRepository.save(token);

        auditService.recordAuditEvent(
                "PERSONAL_TOKEN_REVOKED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "tokenId", tokenId.toString(),
                        "keyId", token.getKeyId()
                )
        );

        log.info("Revoked personal token '{}' (key: {}) for user '{}'",
                token.getName(), token.getKeyId(), currentUser.getEmail());
    }

    @Transactional(readOnly = true)
    public List<ApiTokenSummaryResponse> listServiceAccountTokens(String projectId, UUID serviceAccountId) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        return tokenRepository.findAllByServiceAccountId(serviceAccountId).stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ApiTokenSummaryResponse> listPersonalAccessTokens() {
        UserEntity currentUser = securityService.getCurrentUser();
        return tokenRepository.findAllByUserId(currentUser.getId()).stream()
                .map(this::toSummaryResponse)
                .toList();
    }

    /**
     * Authenticates a candidate raw Bearer token in constant time.
     * Returns an Authentication object or throws BadCredentialsException / AccessDeniedException.
     */
    @Transactional
    public Authentication authenticateRawToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadCredentialsException("API token is missing");
        }

        Matcher matcher = TOKEN_PATTERN.matcher(rawToken.trim());
        if (!matcher.matches()) {
            throw new BadCredentialsException("API token format is invalid");
        }

        String tokenTypeStr = matcher.group(1);
        String keyId = matcher.group(2);
        String secret = matcher.group(3);

        ApiTokenEntity token = tokenRepository.findByKeyId(keyId)
                .orElseThrow(() -> new BadCredentialsException("API token not found or invalid"));

        if (token.isRevoked()) {
            throw new BadCredentialsException("API token has been revoked");
        }
        if (token.isExpired()) {
            throw new BadCredentialsException("API token has expired");
        }

        // Constant-time SHA-256 verification
        byte[] candidateDigest = computeDigest(secret);
        byte[] storedDigest = HexFormat.of().parseHex(token.getTokenHash());

        if (!MessageDigest.isEqual(candidateDigest, storedDigest)) {
            throw new BadCredentialsException("API token verification failed");
        }

        token.setLastUsedAt(Instant.now());
        tokenRepository.save(token);

        if ("s".equalsIgnoreCase(tokenTypeStr) || "SERVICE_ACCOUNT".equalsIgnoreCase(token.getTokenType())) {
            if (token.getServiceAccountId() == null) {
                throw new BadCredentialsException("Malformed service account token");
            }
            ServiceAccountEntity sa = serviceAccountRepository.findById(token.getServiceAccountId())
                    .orElseThrow(() -> new BadCredentialsException("Associated service account no longer exists"));

            if (!"ACTIVE".equalsIgnoreCase(sa.getStatus())) {
                throw new AccessDeniedException("Service account is " + sa.getStatus());
            }

            ProjectRole projectRole = ProjectRole.valueOf(sa.getRole());
            Set<String> scopeSet = new HashSet<>();
            if (token.getScopes() != null && !token.getScopes().isBlank()) {
                Arrays.stream(token.getScopes().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .forEach(scopeSet::add);
            }

            ServiceAccountPrincipal principal = new ServiceAccountPrincipal(
                    sa.getId(),
                    sa.getName(),
                    sa.getProjectId(),
                    projectRole,
                    scopeSet
            );

            return new ApiTokenAuthenticationToken(
                    principal,
                    token.getId(),
                    "SERVICE_ACCOUNT",
                    principal.getAuthorities()
            );
        } else {
            if (token.getUserId() == null) {
                throw new BadCredentialsException("Malformed personal access token");
            }
            UserEntity user = userRepository.findById(token.getUserId())
                    .orElseThrow(() -> new BadCredentialsException("Associated user account no longer exists"));

            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new AccessDeniedException("User account is " + user.getStatus());
            }

            SecurityUser securityUser = new SecurityUser(user);
            // Personal Access Tokens must never acquire platform-administrator privileges
            Set<GrantedAuthority> safeAuthorities = securityUser.getAuthorities().stream()
                    .filter(auth -> !auth.getAuthority().equalsIgnoreCase("ROLE_ADMIN") && !auth.getAuthority().equalsIgnoreCase("ADMIN"))
                    .collect(Collectors.toSet());

            return new ApiTokenAuthenticationToken(
                    securityUser,
                    token.getId(),
                    "PERSONAL_ACCESS",
                    safeAuthorities
            );
        }
    }

    private String generateKeyId() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(BASE62_CHARS.charAt(SECURE_RANDOM.nextInt(BASE62_CHARS.length())));
        }
        return sb.toString();
    }

    private String generateSecret() {
        byte[] bytes = new byte[32]; // 256 bits of entropy
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); // exactly 43 characters
    }

    private String hashSecret(String secret) {
        byte[] digest = computeDigest(secret);
        return HexFormat.of().formatHex(digest);
    }

    private byte[] computeDigest(String secret) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(secret.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private ApiTokenSummaryResponse toSummaryResponse(ApiTokenEntity entity) {
        return new ApiTokenSummaryResponse(
                entity.getId(),
                entity.getKeyId(),
                entity.getName(),
                entity.getTokenType(),
                entity.getServiceAccountId(),
                entity.getUserId(),
                entity.getScopes(),
                entity.getExpiresAt(),
                entity.getLastUsedAt(),
                entity.getRevokedAt(),
                entity.isExpired(),
                entity.isRevoked(),
                entity.getCreatedAt()
        );
    }
}
