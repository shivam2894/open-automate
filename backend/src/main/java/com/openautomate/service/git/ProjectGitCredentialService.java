package com.openautomate.service.git;

import com.openautomate.dto.git.DecryptedGitCredentials;
import com.openautomate.dto.git.GitCredentialsPreviewResponse;
import com.openautomate.dto.git.SaveGitCredentialsRequest;
import com.openautomate.repository.ProjectGitCredentialJpaRepository;
import com.openautomate.repository.entity.ProjectGitCredentialEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
public class ProjectGitCredentialService {

    private static final Logger log = LoggerFactory.getLogger(ProjectGitCredentialService.class);

    private final ProjectGitCredentialJpaRepository credentialRepository;
    private final GitCredentialEncryptionService encryptionService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectGitCredentialService(ProjectGitCredentialJpaRepository credentialRepository,
                                       GitCredentialEncryptionService encryptionService,
                                       com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.credentialRepository = java.util.Objects.requireNonNull(credentialRepository, "ProjectGitCredentialJpaRepository must not be null");
        this.encryptionService = java.util.Objects.requireNonNull(encryptionService, "GitCredentialEncryptionService must not be null");
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    @Transactional
    public GitCredentialsPreviewResponse saveCredentials(String projectId, SaveGitCredentialsRequest request) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("Project ID cannot be blank");
        }
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        if (request.getToken() == null || request.getToken().isBlank()) {
            throw new IllegalArgumentException("Token cannot be blank");
        }

        String authType = request.getAuthType() != null && !request.getAuthType().isBlank() ? request.getAuthType() : "TOKEN";
        String encryptedUsername = request.getUsername() != null && !request.getUsername().isBlank()
                ? encryptionService.encrypt(request.getUsername().trim())
                : null;
        String encryptedToken = encryptionService.encrypt(request.getToken().trim());

        String usernamePreview = encryptionService.createUsernamePreview(request.getUsername());
        String tokenPreview = encryptionService.createTokenPreview(request.getToken());

        Instant now = Instant.now();
        ProjectGitCredentialEntity entity = credentialRepository.findByProjectId(projectId)
                .orElse(new ProjectGitCredentialEntity());

        entity.setProjectId(projectId);
        entity.setAuthType(authType);
        entity.setEncryptedUsername(encryptedUsername);
        entity.setEncryptedToken(encryptedToken);
        entity.setUsernamePreview(usernamePreview);
        entity.setTokenPreview(tokenPreview);
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(now);
        }
        entity.setUpdatedAt(now);

        credentialRepository.save(entity);
        log.info("Saved encrypted Git credentials for project '{}' (authType: {})", projectId, authType);

        return new GitCredentialsPreviewResponse(true, authType, usernamePreview, tokenPreview);
    }

    @Transactional(readOnly = true)
    public GitCredentialsPreviewResponse getCredentialsPreview(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return GitCredentialsPreviewResponse.none();
        }
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        return credentialRepository.findByProjectId(projectId)
                .map(entity -> new GitCredentialsPreviewResponse(
                        true,
                        entity.getAuthType(),
                        entity.getUsernamePreview(),
                        entity.getTokenPreview()
                ))
                .orElse(GitCredentialsPreviewResponse.none());
    }

    /**
     * Resolves decrypted credentials strictly in-memory for JGit network operations.
     * This method must NEVER expose decrypted values outside of Git execution contexts.
     */
    @Transactional(readOnly = true)
    public Optional<DecryptedGitCredentials> getDecryptedCredentials(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return Optional.empty();
        }
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        return credentialRepository.findByProjectId(projectId)
                .map(entity -> {
                    String decryptedUsername = entity.getEncryptedUsername() != null
                            ? encryptionService.decrypt(entity.getEncryptedUsername())
                            : null;
                    String decryptedToken = encryptionService.decrypt(entity.getEncryptedToken());
                    return new DecryptedGitCredentials(decryptedUsername, decryptedToken, entity.getAuthType());
                });
    }

    @Transactional
    public void deleteCredentials(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return;
        }
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        credentialRepository.deleteByProjectId(projectId);
        log.info("Deleted Git credentials for project '{}'", projectId);
    }
}
