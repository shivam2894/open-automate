package com.openautomate.service.healing;

import com.openautomate.dto.healing.ElementFingerprintResponse;
import com.openautomate.dto.healing.UpsertFingerprintRequest;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.repository.ElementFingerprintJpaRepository;
import com.openautomate.repository.entity.ElementFingerprintEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.execution.healing.FingerprintPrivacyFilter;
import com.openautomate.service.execution.healing.FingerprintSizeLimiter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ElementFingerprintService {

    private final ElementFingerprintJpaRepository fingerprintRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ElementFingerprintService(
            ElementFingerprintJpaRepository fingerprintRepository,
            ProjectSecurityService securityService,
            SecurityAuditService auditService
    ) {
        this.fingerprintRepository = fingerprintRepository;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    @Transactional
    public ElementFingerprintResponse upsertFingerprint(String projectId, UpsertFingerprintRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        UserEntity actor = securityService.getCurrentUser();

        ElementFingerprint sanitized = sanitizeAndValidate(request.getObjectId(), request.getFingerprint());
        String json = new String(FingerprintSizeLimiter.serialize(sanitized), StandardCharsets.UTF_8);

        Instant now = Instant.now();
        fingerprintRepository.supersedeActiveForObject(projectId, request.getObjectId().trim(), now);

        ElementFingerprintEntity entity = new ElementFingerprintEntity();
        entity.setProjectId(projectId);
        entity.setObjectId(request.getObjectId().trim());
        entity.setTestCaseId(trimToNull(request.getTestCaseId()));
        entity.setStepId(trimToNull(request.getStepId()));
        entity.setFingerprintVersion(sanitized.fingerprintVersion());
        entity.setFingerprintJson(json);
        entity.setStatus(ElementFingerprintEntity.STATUS_ACTIVE);
        entity.setCapturedAt(parseInstantOrNow(sanitized.capturedAt(), now));
        entity.setCreatedBy(actor.getId());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        ElementFingerprintEntity saved = fingerprintRepository.saveAndFlush(entity);
        auditService.recordAuditEvent(
                "ELEMENT_FINGERPRINT_UPSERTED",
                actor.getId(),
                actor.getEmail(),
                null,
                null,
                Map.of("projectId", projectId, "objectId", saved.getObjectId(), "fingerprintId", saved.getId().toString())
        );
        return toResponse(saved, sanitized);
    }

    @Transactional(readOnly = true)
    public ElementFingerprintResponse getActiveFingerprint(String projectId, String objectId) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        ElementFingerprintEntity entity = fingerprintRepository
                .findFirstByProjectIdAndObjectIdAndStatusOrderByCreatedAtDesc(
                        projectId, objectId, ElementFingerprintEntity.STATUS_ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No active fingerprint found for object '" + objectId + "'"));
        return toResponse(entity, deserialize(entity.getFingerprintJson()));
    }

    @Transactional(readOnly = true)
    public ElementFingerprintResponse getFingerprintById(String projectId, UUID fingerprintId) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        ElementFingerprintEntity entity = fingerprintRepository
                .findByIdAndProjectId(fingerprintId, projectId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Fingerprint '" + fingerprintId + "' not found"));
        return toResponse(entity, deserialize(entity.getFingerprintJson()));
    }

    @Transactional(readOnly = true)
    public Page<ElementFingerprintResponse> listFingerprintsForObject(String projectId, String objectId, Pageable pageable) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        return fingerprintRepository
                .findByProjectIdAndObjectIdOrderByCreatedAtDesc(projectId, objectId, pageable)
                .map(e -> toResponse(e, deserialize(e.getFingerprintJson())));
    }

    @Transactional
    public void supersedeActiveFingerprint(String projectId, String objectId) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        fingerprintRepository.supersedeActiveForObject(projectId, objectId, Instant.now());
    }

    /**
     * Reapplies schema validation, privacy redaction, and 4 KB size enforcement on untrusted client input.
     */
    public ElementFingerprint sanitizeAndValidate(String objectId, ElementFingerprint raw) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fingerprint payload is required");
        }
        try {
            raw.validate();
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage());
        }
        if (!ElementFingerprint.SCHEMA_VERSION_1_0.equals(raw.fingerprintVersion())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported fingerprintVersion '" + raw.fingerprintVersion() + "'");
        }

        boolean sensitive = raw.state().sensitive() || FingerprintPrivacyFilter.isSensitiveElement(
                raw.tagName(), raw.inputType(), null,
                raw.identity().name(), raw.identity().id(),
                raw.semantic().accessibleName(), raw.semantic().placeholder()
        );

        ElementFingerprint.IdentityAttributes cleanIdentity = new ElementFingerprint.IdentityAttributes(
                FingerprintPrivacyFilter.redactText(raw.identity().testId(), 80),
                raw.identity().testIdAttr(),
                FingerprintPrivacyFilter.redactText(raw.identity().id(), 80),
                FingerprintPrivacyFilter.redactText(raw.identity().name(), 80),
                FingerprintPrivacyFilter.sanitizeUrl(raw.identity().href()),
                FingerprintPrivacyFilter.filterApprovedAttributes(raw.identity().stableAttributes(), sensitive)
        );

        ElementFingerprint.SemanticAttributes cleanSemantic = new ElementFingerprint.SemanticAttributes(
                raw.semantic().role(),
                sensitive ? "[MASKED]" : FingerprintPrivacyFilter.redactText(raw.semantic().accessibleName()),
                sensitive ? "[MASKED]" : FingerprintPrivacyFilter.redactText(raw.semantic().labelText()),
                sensitive ? "[MASKED]" : FingerprintPrivacyFilter.redactText(raw.semantic().placeholder()),
                FingerprintPrivacyFilter.redactText(raw.semantic().alt()),
                sensitive ? "[MASKED]" : FingerprintPrivacyFilter.redactText(raw.semantic().title()),
                sensitive ? "[MASKED]" : FingerprintPrivacyFilter.redactText(raw.semantic().textPreview())
        );

        List<ElementFingerprint.AncestorNode> cleanAncestors = raw.structural().ancestorChain() != null
                ? raw.structural().ancestorChain().stream()
                .limit(12)
                .map(a -> new ElementFingerprint.AncestorNode(
                        a.tagName(),
                        FingerprintPrivacyFilter.redactText(a.id(), 80),
                        FingerprintPrivacyFilter.redactText(a.testId(), 80),
                        a.role(),
                        FingerprintPrivacyFilter.filterStableClasses(a.stableClasses(), 8),
                        FingerprintPrivacyFilter.filterApprovedAttributes(a.approvedAttributes(), false)
                ))
                .toList()
                : List.of();

        ElementFingerprint.StructuralContext cleanStructural = new ElementFingerprint.StructuralContext(
                FingerprintPrivacyFilter.filterStableClasses(raw.structural().stableClasses(), 8),
                raw.structural().domDepth(),
                raw.structural().siblingCount(),
                cleanAncestors
        );

        ElementFingerprint.FrameContext cleanFrame = new ElementFingerprint.FrameContext(
                raw.frameContext().inIframe(),
                raw.frameContext().frameDepth(),
                FingerprintPrivacyFilter.sanitizeUrl(raw.frameContext().sanitizedUrl()),
                raw.frameContext().frameIdentityAttributes() != null
                        ? raw.frameContext().frameIdentityAttributes()
                        : Collections.emptyList()
        );

        ElementFingerprint cleaned = new ElementFingerprint(
                ElementFingerprint.SCHEMA_VERSION_1_0,
                objectId != null ? objectId.trim() : raw.objectId(),
                raw.capturedAt() != null && !raw.capturedAt().isBlank() ? raw.capturedAt() : Instant.now().toString(),
                raw.tagName().trim().toLowerCase(),
                raw.inputType(),
                cleanIdentity,
                cleanSemantic,
                cleanStructural,
                new ElementFingerprint.ElementState(
                        raw.state().visible(),
                        raw.state().enabled(),
                        raw.state().interactive(),
                        raw.state().editable(),
                        sensitive
                ),
                cleanFrame,
                raw.shadowContext(),
                raw.truncated(),
                raw.truncationReason()
        );
        return FingerprintSizeLimiter.enforceLimit(cleaned);
    }

    private ElementFingerprint deserialize(String json) {
        try {
            return objectMapper.readValue(json, ElementFingerprint.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to deserialize fingerprint");
        }
    }

    private ElementFingerprintResponse toResponse(ElementFingerprintEntity entity, ElementFingerprint fp) {
        return new ElementFingerprintResponse(
                entity.getId(),
                entity.getProjectId(),
                entity.getObjectId(),
                entity.getTestCaseId(),
                entity.getStepId(),
                entity.getFingerprintVersion(),
                entity.getStatus(),
                fp,
                entity.getCapturedAt(),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    private static Instant parseInstantOrNow(String iso, Instant fallback) {
        if (iso == null || iso.isBlank()) return fallback;
        try {
            return Instant.parse(iso);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static String trimToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
