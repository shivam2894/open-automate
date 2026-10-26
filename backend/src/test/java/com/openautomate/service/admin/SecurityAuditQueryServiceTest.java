package com.openautomate.service.admin;

import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.io.StringWriter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityAuditQueryServiceTest {

    @Test
    @DisplayName("escapeCsvCell: Handles null, empty, and benign strings")
    void testEscapeCsvCellBenign() {
        assertThat(SecurityAuditQueryService.escapeCsvCell(null)).isEqualTo("");
        assertThat(SecurityAuditQueryService.escapeCsvCell("")).isEqualTo("");
        assertThat(SecurityAuditQueryService.escapeCsvCell("benign_text")).isEqualTo("benign_text");
        assertThat(SecurityAuditQueryService.escapeCsvCell("admin@openautomate.local")).isEqualTo("admin@openautomate.local");
    }

    @Test
    @DisplayName("escapeCsvCell: Escapes embedded commas, double quotes, and newlines per RFC 4180")
    void testEscapeCsvCellRfc4180() {
        assertThat(SecurityAuditQueryService.escapeCsvCell("Hello, World")).isEqualTo("\"Hello, World\"");
        assertThat(SecurityAuditQueryService.escapeCsvCell("He said \"stop\"")).isEqualTo("\"He said \"\"stop\"\"\"");
        assertThat(SecurityAuditQueryService.escapeCsvCell("Line 1\nLine 2")).isEqualTo("\"Line 1\nLine 2\"");
        assertThat(SecurityAuditQueryService.escapeCsvCell("Line 1\r\nLine 2")).isEqualTo("\"Line 1\r\nLine 2\"");
    }

    @ParameterizedTest
    @ValueSource(chars = {'=', '+', '-', '@', '\t', '\r'})
    @DisplayName("escapeCsvCell: Neutralizes formula injection start characters with leading single apostrophe")
    void testEscapeCsvCellFormulaInjection(char prefix) {
        String payload = prefix + "cmd|'/C calc'!A0";
        String escaped = SecurityAuditQueryService.escapeCsvCell(payload);

        assertThat(escaped).startsWith("\"'");
        assertThat(escaped).endsWith("\"");
        assertThat(escaped).contains(prefix + "cmd|'/C calc'!A0");
    }

    @Test
    @DisplayName("escapeCsvCell: Correctly neutralizes formula injection combined with commas and quotes")
    void testEscapeCsvCellFormulaWithCommasAndQuotes() {
        String payload = "=SUM(1, 2, \"quoted\")";
        String escaped = SecurityAuditQueryService.escapeCsvCell(payload);

        assertThat(escaped).isEqualTo("\"'=SUM(1, 2, \"\"quoted\"\")\"");
    }

    @Test
    @DisplayName("validateDateRange: Rejects reversed date ranges")
    void testValidateDateRange() {
        SecurityAuditEventJpaRepository repo = mock(SecurityAuditEventJpaRepository.class);
        SecurityAuditQueryService service = new SecurityAuditQueryService(repo);

        Instant t0 = Instant.parse("2026-10-26T12:00:00Z");
        Instant t1 = Instant.parse("2026-10-26T10:00:00Z");

        assertThatThrownBy(() -> service.queryAuditEvents(t0, t1, null, null, null, 0, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid date range: 'from' must be before or equal to 'to'");

        assertThatThrownBy(() -> service.exportAuditEventsCsv(t0, t1, null, null, null, new StringWriter()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid date range: 'from' must be before or equal to 'to'");
    }

    @Test
    @DisplayName("exportAuditEventsCsv: Zero matching records produces only header row")
    void testExportZeroRecords() throws Exception {
        SecurityAuditEventJpaRepository repo = mock(SecurityAuditEventJpaRepository.class);
        Page<SecurityAuditEventEntity> emptyPage = new PageImpl<>(Collections.emptyList(), Pageable.ofSize(500), 0);
        when(repo.findAll(any(Specification.class), any(Pageable.class))).thenReturn(emptyPage);

        SecurityAuditQueryService service = new SecurityAuditQueryService(repo);
        StringWriter writer = new StringWriter();

        service.exportAuditEventsCsv(null, null, null, null, null, writer);

        String output = writer.toString();
        assertThat(output).isEqualTo("id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details\n");
    }

    @Test
    @DisplayName("exportAuditEventsCsv: Exporting fewer than cap produces header and rows without trailer")
    void testExportUnderCap() throws Exception {
        SecurityAuditEventJpaRepository repo = mock(SecurityAuditEventJpaRepository.class);

        SecurityAuditEventEntity ev = new SecurityAuditEventEntity("LOGIN", UUID.randomUUID(), "user@oa.local", "127.0.0.1", "curl", "proj", "{}");
        ev.setCreatedAt(Instant.now());

        Page<SecurityAuditEventEntity> page = new PageImpl<>(List.of(ev), Pageable.ofSize(500), 1);
        when(repo.findAll(any(Specification.class), any(Pageable.class))).thenReturn(page);

        SecurityAuditQueryService service = new SecurityAuditQueryService(repo);
        StringWriter writer = new StringWriter();

        service.exportAuditEventsCsv(null, null, null, null, null, writer);

        String output = writer.toString();
        assertThat(output).startsWith("id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details\n");
        assertThat(output).contains("LOGIN,user@oa.local");
        assertThat(output).doesNotContain("# EXPORT_CAPPED");
    }

    @Test
    @DisplayName("exportAuditEventsCsv: Exporting over 10,000 records stops at 10,000 and emits capped trailer notice")
    void testExportCappedAt10000() throws Exception {
        SecurityAuditEventJpaRepository repo = mock(SecurityAuditEventJpaRepository.class);

        long totalAvailable = 10050;
        int pageSize = SecurityAuditQueryService.EXPORT_CHUNK_SIZE; // 500

        when(repo.findAll(any(Specification.class), any(Pageable.class))).thenAnswer(invocation -> {
            Pageable p = invocation.getArgument(1);
            int pageNumber = p.getPageNumber();

            List<SecurityAuditEventEntity> chunk = new ArrayList<>();
            for (int i = 0; i < pageSize; i++) {
                SecurityAuditEventEntity ev = new SecurityAuditEventEntity("EVENT_" + (pageNumber * pageSize + i), null, "u@oa.local", null, null, null, "{}");
                ev.setCreatedAt(Instant.now());
                chunk.add(ev);
            }
            return new PageImpl<>(chunk, p, totalAvailable);
        });

        SecurityAuditQueryService service = new SecurityAuditQueryService(repo);
        StringWriter writer = new StringWriter();

        service.exportAuditEventsCsv(null, null, null, null, null, writer);

        String output = writer.toString();
        String[] lines = output.split("\n");

        // Header (1) + 10,000 rows + 1 trailer row = 10,002 lines
        assertThat(lines).hasSize(10002);
        assertThat(lines[0]).isEqualTo("id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details");

        // The last line must be the capped trailer notice
        assertThat(lines[10001]).isEqualTo("# EXPORT_CAPPED: Output capped at 10000 of 10050 total matching records. Refine filters for narrower query scope.,,,,,,,");
    }

    @Test
    @DisplayName("exportAuditEventsCsv: Exactly 10,000 records does NOT emit capped trailer notice")
    void testExportExactly10000() throws Exception {
        SecurityAuditEventJpaRepository repo = mock(SecurityAuditEventJpaRepository.class);

        long totalAvailable = 10000;
        int pageSize = SecurityAuditQueryService.EXPORT_CHUNK_SIZE; // 500

        when(repo.findAll(any(Specification.class), any(Pageable.class))).thenAnswer(invocation -> {
            Pageable p = invocation.getArgument(1);
            int pageNumber = p.getPageNumber();

            List<SecurityAuditEventEntity> chunk = new ArrayList<>();
            for (int i = 0; i < pageSize; i++) {
                SecurityAuditEventEntity ev = new SecurityAuditEventEntity("EVENT_" + (pageNumber * pageSize + i), null, "u@oa.local", null, null, null, "{}");
                ev.setCreatedAt(Instant.now());
                chunk.add(ev);
            }
            return new PageImpl<>(chunk, p, totalAvailable);
        });

        SecurityAuditQueryService service = new SecurityAuditQueryService(repo);
        StringWriter writer = new StringWriter();

        service.exportAuditEventsCsv(null, null, null, null, null, writer);

        String output = writer.toString();
        String[] lines = output.split("\n");

        // Header (1) + 10,000 rows = 10,001 lines (no trailer)
        assertThat(lines).hasSize(10001);
        assertThat(output).doesNotContain("# EXPORT_CAPPED");
    }
}
