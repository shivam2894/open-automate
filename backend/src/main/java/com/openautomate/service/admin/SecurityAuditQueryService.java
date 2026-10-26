package com.openautomate.service.admin;

import com.openautomate.dto.audit.AuditPageResponse;
import com.openautomate.dto.audit.SecurityAuditEventResponse;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class SecurityAuditQueryService {

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditQueryService.class);
    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    public static final int MAX_EXPORT_LIMIT = 10000;
    public static final int EXPORT_CHUNK_SIZE = 500;

    private final SecurityAuditEventJpaRepository auditRepository;

    public SecurityAuditQueryService(SecurityAuditEventJpaRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    @Transactional(readOnly = true)
    public AuditPageResponse queryAuditEvents(Instant from, Instant to, String actor, String eventType, String projectId, int page, int size) {
        validateDateRange(from, to);

        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

        Specification<SecurityAuditEventEntity> spec = buildSpecification(from, to, actor, eventType, projectId);
        Page<SecurityAuditEventEntity> eventPage = auditRepository.findAll(spec, pageable);

        List<SecurityAuditEventResponse> dtos = eventPage.getContent().stream()
                .map(SecurityAuditEventResponse::fromEntity)
                .toList();

        return new AuditPageResponse(
                dtos,
                eventPage.getNumber(),
                eventPage.getSize(),
                eventPage.getTotalElements(),
                eventPage.getTotalPages(),
                eventPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public void exportAuditEventsCsv(Instant from, Instant to, String actor, String eventType, String projectId, Writer writer) throws IOException {
        validateDateRange(from, to);

        Specification<SecurityAuditEventEntity> spec = buildSpecification(from, to, actor, eventType, projectId);

        // Header row
        writer.write("id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details\n");

        int currentChunk = 0;
        int totalExported = 0;
        long totalAvailable = -1;
        boolean hasMore = true;

        while (hasMore && totalExported < MAX_EXPORT_LIMIT) {
            int fetchSize = Math.min(EXPORT_CHUNK_SIZE, MAX_EXPORT_LIMIT - totalExported);
            Pageable chunkPageable = PageRequest.of(currentChunk, fetchSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));

            Page<SecurityAuditEventEntity> page = auditRepository.findAll(spec, chunkPageable);
            if (totalAvailable < 0) {
                totalAvailable = page.getTotalElements();
            }
            List<SecurityAuditEventEntity> content = page.getContent();

            for (SecurityAuditEventEntity entity : content) {
                writeCsvRow(writer, entity);
                totalExported++;
                if (totalExported >= MAX_EXPORT_LIMIT) {
                    break;
                }
            }

            if (page.isLast() || content.isEmpty()) {
                hasMore = false;
            } else {
                currentChunk++;
            }
        }

        if (totalAvailable > MAX_EXPORT_LIMIT) {
            writer.write(String.format("# EXPORT_CAPPED: Output capped at %d of %d total matching records. Refine filters for narrower query scope.,,,,,,,\n", totalExported, totalAvailable));
            log.warn("Security audit CSV export capped at {} of {} total matching records", totalExported, totalAvailable);
        }

        writer.flush();
        log.info("Exported {} security audit records to CSV (filters: from={}, to={}, actor={}, eventType={}, project={})",
                totalExported, from, to, actor, eventType, projectId);
    }

    private void writeCsvRow(Writer writer, SecurityAuditEventEntity entity) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(escapeCsvCell(entity.getId() != null ? entity.getId().toString() : "")).append(",");
        sb.append(escapeCsvCell(entity.getCreatedAt() != null ? entity.getCreatedAt().toString() : "")).append(",");
        sb.append(escapeCsvCell(entity.getEventType())).append(",");
        sb.append(escapeCsvCell(entity.getUserEmail())).append(",");
        sb.append(escapeCsvCell(entity.getUserId() != null ? entity.getUserId().toString() : "")).append(",");
        sb.append(escapeCsvCell(entity.getIpAddress())).append(",");
        sb.append(escapeCsvCell(entity.getProjectId())).append(",");
        sb.append(escapeCsvCell(entity.getDetails()));
        sb.append("\n");
        writer.write(sb.toString());
    }

    public static String escapeCsvCell(String value) {
        if (value == null) {
            return "";
        }
        String s = value;
        if (s.isEmpty()) {
            return "";
        }
        // Formula injection defense (sanitize =, +, -, @, \t, \r at start of cell)
        char first = s.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            s = "'" + s;
        }

        boolean mustQuote = s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'");
        if (mustQuote) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private void validateDateRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Invalid date range: 'from' must be before or equal to 'to'");
        }
    }

    private Specification<SecurityAuditEventEntity> buildSpecification(Instant from, Instant to, String actor, String eventType, String projectId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // Half-open interval: createdAt >= from AND createdAt < to
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), to));
            }

            // Actor search: if UUID, match userId OR prefix userEmail; otherwise prefix userEmail
            if (actor != null && !actor.trim().isEmpty()) {
                String cleanActor = actor.trim();
                if (UUID_PATTERN.matcher(cleanActor).matches()) {
                    UUID actorUuid = UUID.fromString(cleanActor);
                    String escapedPrefix = escapeLikePattern(cleanActor.toLowerCase()) + "%";
                    predicates.add(cb.or(
                            cb.equal(root.get("userId"), actorUuid),
                            cb.like(cb.lower(root.get("userEmail")), escapedPrefix, '\\')
                    ));
                } else {
                    String escapedPrefix = escapeLikePattern(cleanActor.toLowerCase()) + "%";
                    predicates.add(cb.like(cb.lower(root.get("userEmail")), escapedPrefix, '\\'));
                }
            }

            // Event type: exact match
            if (eventType != null && !eventType.trim().isEmpty()) {
                predicates.add(cb.equal(root.get("eventType"), eventType.trim()));
            }

            // Project ID: exact match
            if (projectId != null && !projectId.trim().isEmpty()) {
                predicates.add(cb.equal(root.get("projectId"), projectId.trim()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private String escapeLikePattern(String text) {
        return text.replace("\\", "\\\\")
                   .replace("%", "\\%")
                   .replace("_", "\\_");
    }
}
