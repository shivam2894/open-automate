package com.openautomate.service.admin;

import com.openautomate.dto.alertmanager.AlertmanagerAlert;
import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PostgreSQL-backed Integration Test for Section 2 (F-08-01 Incident Supersession Semantics).
 * Directly tests against live PostgreSQL 18 with Flyway schema and partial unique index.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.base-dir=target/test-logs",
        "openautomate.logging.dir=target/test-logs",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
public class AlertmanagerPostgresIntegrationTest {

    @Autowired
    private AlertmanagerIncidentWebhookService webhookService;

    @Autowired
    private InfrastructureIncidentJpaRepository incidentRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
    }

    private void cleanIncidentsForFingerprint(String fingerprint) {
        tx.executeWithoutResult(status -> {
            List<InfrastructureIncidentEntity> list = incidentRepository.findAllByOrderByFirstSeenAtDesc(org.springframework.data.domain.Pageable.unpaged()).getContent();
            for (InfrastructureIncidentEntity inc : list) {
                if (fingerprint.equals(inc.getFingerprint())) {
                    incidentRepository.delete(inc);
                }
            }
        });
    }

    @Test
    @DisplayName("1-4: New generation supersedes active older generation, preserves evidence, does not populate resolved_at")
    void testPostgresSupersessionLifecycle() {
        String fp = "fp_pg_supersede_" + UUID.randomUUID().toString().substring(0, 8);
        cleanIncidentsForFingerprint(fp);

        Instant startsAt1 = Instant.now().minus(20, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant startsAt2 = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        // 1. Initial alert firing -> OPEN
        AlertmanagerAlert alert1 = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "CpuExhaustion", "severity", "CRITICAL", "service", "grid"),
                Map.of("summary", "CPU at 99%"),
                startsAt1,
                null,
                "http://prom",
                fp
        );
        AlertmanagerWebhookPayload p1 = new AlertmanagerWebhookPayload();
        p1.setAlerts(List.of(alert1));
        webhookService.processWebhook(p1);

        // Operator acknowledges and investigates
        tx.executeWithoutResult(status -> {
            InfrastructureIncidentEntity inc1 = incidentRepository.findByFingerprintAndFirstSeenAt(fp, startsAt1).orElseThrow();
            inc1.setStatus("INVESTIGATING");
            inc1.setAcknowledgedAt(startsAt1.plusSeconds(30));
            inc1.setResolutionNotes("Operator inspecting thread dump.");
            incidentRepository.save(inc1);
        });

        // 2. Newer generation fires while older generation is still INVESTIGATING
        AlertmanagerAlert alert2 = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "CpuExhaustion", "severity", "CRITICAL", "service", "grid"),
                Map.of("summary", "CPU surge flare-up"),
                startsAt2,
                null,
                "http://prom",
                fp
        );
        AlertmanagerWebhookPayload p2 = new AlertmanagerWebhookPayload();
        p2.setAlerts(List.of(alert2));
        webhookService.processWebhook(p2);

        // Verify in PostgreSQL
        tx.executeWithoutResult(status -> {
            InfrastructureIncidentEntity gen1 = incidentRepository.findByFingerprintAndFirstSeenAt(fp, startsAt1).orElseThrow();
            InfrastructureIncidentEntity gen2 = incidentRepository.findByFingerprintAndFirstSeenAt(fp, startsAt2).orElseThrow();

            // Requirement 1 & 9: gen1 transitioned out of partial unique index to SUPERSEDED
            assertThat(gen1.getStatus()).isEqualTo("SUPERSEDED");
            assertThat(gen1.getSupersededAt()).isEqualTo(startsAt2);
            assertThat(gen1.getSupersededByIncidentId()).isEqualTo(gen2.getId());

            // Requirement 2: Supersession does NOT populate alertmanager_resolved_at
            assertThat(gen1.getAlertmanagerResolvedAt()).isNull();

            // Requirement 3: Supersession does NOT populate operator resolved_at
            assertThat(gen1.getResolvedAt()).isNull();

            // Requirement 4: Historical acknowledgement and investigation evidence remain intact
            assertThat(gen1.getAcknowledgedAt()).isEqualTo(startsAt1.plusSeconds(30));
            assertThat(gen1.getResolutionNotes()).contains("Operator inspecting thread dump.");
            assertThat(gen1.getResolutionNotes()).contains("[SUPERSEDED]");

            // gen2 is fresh OPEN generation
            assertThat(gen2.getStatus()).isEqualTo("OPEN");
            assertThat(gen2.getFirstSeenAt()).isEqualTo(startsAt2);
            assertThat(gen2.getAlertmanagerResolvedAt()).isNull();
            assertThat(gen2.getResolvedAt()).isNull();
        });
    }

    @Test
    @DisplayName("5-6: Exact matching Alertmanager resolution; delayed resolution cannot mutate newer generation")
    void testExactMatchingResolutionAndDelayedResolutionIsolation() {
        String fp = "fp_pg_resolv_" + UUID.randomUUID().toString().substring(0, 8);
        cleanIncidentsForFingerprint(fp);

        Instant startsAt1 = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant startsAt2 = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        Instant resolvedAt1 = startsAt1.plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

        // Seed gen1
        AlertmanagerAlert a1 = new AlertmanagerAlert(
                "firing", Map.of("alertname", "MemLeak"), Map.of("summary", "Mem 90%"), startsAt1, null, "http://prom", fp
        );
        AlertmanagerWebhookPayload p1 = new AlertmanagerWebhookPayload();
        p1.setAlerts(List.of(a1));
        webhookService.processWebhook(p1);

        // Seed gen2 (supersedes gen1)
        AlertmanagerAlert a2 = new AlertmanagerAlert(
                "firing", Map.of("alertname", "MemLeak"), Map.of("summary", "Mem 98%"), startsAt2, null, "http://prom", fp
        );
        AlertmanagerWebhookPayload p2 = new AlertmanagerWebhookPayload();
        p2.setAlerts(List.of(a2));
        webhookService.processWebhook(p2);

        // 3. Delayed resolution arrives for generation 1: startsAt=startsAt1
        AlertmanagerAlert resol1 = new AlertmanagerAlert(
                "resolved", Map.of("alertname", "MemLeak"), Map.of("summary", "Mem recovered"), startsAt1, resolvedAt1, "http://prom", fp
        );
        AlertmanagerWebhookPayload pResol = new AlertmanagerWebhookPayload();
        pResol.setAlerts(List.of(resol1));
        webhookService.processWebhook(pResol);

        tx.executeWithoutResult(status -> {
            InfrastructureIncidentEntity gen1 = incidentRepository.findByFingerprintAndFirstSeenAt(fp, startsAt1).orElseThrow();
            InfrastructureIncidentEntity gen2 = incidentRepository.findByFingerprintAndFirstSeenAt(fp, startsAt2).orElseThrow();

            // Requirement 5: Exact matching resolution recorded on gen1
            assertThat(gen1.getAlertmanagerResolvedAt()).isEqualTo(resolvedAt1);
            assertThat(gen1.getStatus()).isEqualTo("SUPERSEDED");

            // Requirement 6: Delayed resolution for gen1 did NOT mutate gen2!
            assertThat(gen2.getStatus()).isEqualTo("OPEN");
            assertThat(gen2.getAlertmanagerResolvedAt()).isNull();
        });
    }

    @Test
    @DisplayName("7: Duplicate generation delivery is idempotent")
    void testDuplicateGenerationDeliveryIsIdempotent() {
        String fp = "fp_pg_idemp_" + UUID.randomUUID().toString().substring(0, 8);
        cleanIncidentsForFingerprint(fp);

        Instant startsAt = Instant.now().minus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing", Map.of("alertname", "DiskIO"), Map.of("summary", "IO wait 90%"), startsAt, null, "http://prom", fp
        );
        AlertmanagerWebhookPayload p = new AlertmanagerWebhookPayload();
        p.setAlerts(List.of(alert));

        webhookService.processWebhook(p);
        webhookService.processWebhook(p); // duplicate delivery

        tx.executeWithoutResult(status -> {
            List<InfrastructureIncidentEntity> matches = incidentRepository.findAllByOrderByFirstSeenAtDesc(org.springframework.data.domain.Pageable.unpaged()).getContent()
                    .stream().filter(i -> fp.equals(i.getFingerprint())).toList();
            assertThat(matches).hasSize(1);
            assertThat(matches.get(0).getStatus()).isEqualTo("OPEN");
        });
    }

    @Test
    @DisplayName("8: Concurrent new-generation deliveries cannot violate partial unique index")
    void testConcurrentDeliveriesDoNotViolateUniqueConstraint() throws Exception {
        String fp = "fp_pg_concurr_" + UUID.randomUUID().toString().substring(0, 8);
        cleanIncidentsForFingerprint(fp);

        // Seed initial OPEN generation
        Instant startsAt1 = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);
        AlertmanagerAlert initAlert = new AlertmanagerAlert(
                "firing", Map.of("alertname", "PodCrash"), Map.of("summary", "Pod crash"), startsAt1, null, "http://prom", fp
        );
        AlertmanagerWebhookPayload pInit = new AlertmanagerWebhookPayload();
        pInit.setAlerts(List.of(initAlert));
        webhookService.processWebhook(pInit);

        // Concurrently dispatch 5 new firing generations with slightly different startsAt
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger errorCount = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            final int index = i;
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    Instant startsAtNew = startsAt1.plusSeconds(index + 1);
                    AlertmanagerAlert alert = new AlertmanagerAlert(
                            "firing", Map.of("alertname", "PodCrash"), Map.of("summary", "Pod crash " + index), startsAtNew, null, "http://prom", fp
                    );
                    AlertmanagerWebhookPayload p = new AlertmanagerWebhookPayload();
                    p.setAlerts(List.of(alert));
                    webhookService.processWebhook(p);
                    successCount.incrementAndGet();
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(15, TimeUnit.SECONDS);

        assertThat(errorCount.get()).isEqualTo(0);

        // Verify partial unique index constraint in PostgreSQL: exactly ONE active incident exists!
        tx.executeWithoutResult(status -> {
            List<InfrastructureIncidentEntity> allForFp = incidentRepository.findAllByOrderByFirstSeenAtDesc(org.springframework.data.domain.Pageable.unpaged()).getContent()
                    .stream().filter(i -> fp.equals(i.getFingerprint())).toList();

            long activeCount = allForFp.stream()
                    .filter(i -> List.of("OPEN", "ACKNOWLEDGED", "INVESTIGATING").contains(i.getStatus()))
                    .count();

            assertThat(activeCount).isLessThanOrEqualTo(1);
        });
    }
}

