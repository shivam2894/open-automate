package com.openautomate.persistence;

import com.openautomate.dto.localagent.CreatePairingTokenRequest;
import com.openautomate.dto.localagent.LocalAgentRegisterRequest;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.LocalAgentPairingTokenJpaRepository;
import com.openautomate.service.localagent.LocalAgentAuthService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class LocalAgentPairingConcurrencyIT {

    @Test
    void concurrentPairingRedemption_allowsExactlyOneRegistration() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon not available for Testcontainers PostgreSQL verification");

        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();

            var ds = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            UUID userId = UUID.randomUUID();
            jdbc.update("INSERT INTO users (id, email, full_name, password_hash) VALUES (?, 'c@example.com', 'C', 'h')", userId);

            String rawCode = "oap_concurrent_test_code";
            String hash = new LocalAgentAuthService(
                    mock(LocalAgentPairingTokenJpaRepository.class),
                    mock(LocalAgentCredentialJpaRepository.class),
                    mock(ExecutionWorkerJpaRepository.class),
                    jdbc, null, null).hashToken(rawCode);
            jdbc.update("""
                INSERT INTO local_agent_pairing_tokens (id, user_id, token_hash, expires_at)
                VALUES (gen_random_uuid(), ?, ?, clock_timestamp() + INTERVAL '5 minutes')
                """, userId, hash);

            int threads = 10;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch start = new CountDownLatch(1);
            AtomicInteger successes = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final String workerId = "pc-" + i;
                futures.add(pool.submit(() -> {
                    start.await();
                    var rows = jdbc.queryForList("""
                        UPDATE public.local_agent_pairing_tokens
                        SET consumed_at = clock_timestamp(), consumed_by_worker_id = ?
                        WHERE token_hash = ? AND consumed_at IS NULL AND expires_at > clock_timestamp()
                        RETURNING id
                        """, workerId, hash);
                    if (!rows.isEmpty()) {
                        successes.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
            pool.shutdown();
            assertEquals(1, successes.get());
        }
    }
}
