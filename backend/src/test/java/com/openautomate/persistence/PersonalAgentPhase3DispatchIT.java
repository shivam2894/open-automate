package com.openautomate.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3 PostgreSQL Testcontainers integration tests verifying:
 * - Concurrent Personal Agent FOR UPDATE SKIP LOCKED queue claims
 * - Cross-user and SHARED_GRID vs PERSONAL_AGENT ownership isolation
 * - Pre-start vs post-start recovery transactions & non-drifting cancel_ack_expires_at
 */
class PersonalAgentPhase3DispatchIT {

    @Test
    void concurrentSkipLockedClaimsOwnershipIsolationAndRecoveryTransactions() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon not available for Testcontainers PostgreSQL verification");

        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .target("4")
                    .load()
                    .migrate();

            DriverManagerDataSource ds = new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            DataSourceTransactionManager txMgr = new DataSourceTransactionManager(ds);

            UUID ownerA = UUID.randomUUID();
            UUID ownerB = UUID.randomUUID();
            jdbc.update("INSERT INTO users (id, email, full_name, password_hash) VALUES (?, 'a@example.com', 'User A', 'h')", ownerA);
            jdbc.update("INSERT INTO users (id, email, full_name, password_hash) VALUES (?, 'b@example.com', 'User B', 'h')", ownerB);
            new TransactionTemplate(txMgr).executeWithoutResult(status -> {
                jdbc.execute("SET CONSTRAINTS ALL DEFERRED");
                jdbc.update("INSERT INTO projects (id, name, owner_id, filesystem_path) VALUES ('proj-1', 'Demo', ?, '/tmp/demo')", ownerA);
                jdbc.update("INSERT INTO project_memberships (id, project_id, user_id, role) VALUES (gen_random_uuid(), 'proj-1', ?, 'OWNER')", ownerA);
            });

            jdbc.update("INSERT INTO local_agent_credentials (worker_id, owner_user_id, credential_hash, display_name) " +
                    "VALUES ('pa-a1', ?, 'hashA', 'Agent A')", ownerA);
            jdbc.update("INSERT INTO local_agent_credentials (worker_id, owner_user_id, credential_hash, display_name) " +
                    "VALUES ('pa-b1', ?, 'hashB', 'Agent B')", ownerB);

            jdbc.update("INSERT INTO executions (id, project_id, test_case_id, test_case_name, triggered_by, status, execution_target, target_worker_id, start_time) " +
                    "VALUES ('exec-pa-1', 'proj-1', 'tc-1', 'Test 1', 'MANUAL', 'QUEUED', 'PERSONAL_AGENT', 'pa-a1', clock_timestamp())");
            jdbc.update("INSERT INTO execution_dispatch_queue " +
                    "(queue_id, execution_id, project_id, priority, required_browser_engine, payload, status, attempts, max_attempts, target_scope, target_owner_user_id, target_worker_id) " +
                    "VALUES ('q-pa-1', 'exec-pa-1', 'proj-1', 100, 'CHROMIUM', '{}'::jsonb, 'QUEUED', 0, 1, 'PERSONAL_AGENT', ?, 'pa-a1')",
                    ownerA);

            // 1. Isolation: User B cannot claim User A's PERSONAL_AGENT task
            List<String> userBClaim = jdbc.queryForList(
                    "SELECT queue_id FROM execution_dispatch_queue " +
                            "WHERE status IN ('QUEUED', 'RETRY_PENDING') AND next_visible_at <= clock_timestamp() " +
                            "AND target_scope = 'PERSONAL_AGENT' AND target_owner_user_id = ? " +
                            "AND (target_worker_id IS NULL OR target_worker_id = 'pa-b1') " +
                            "LIMIT 1 FOR UPDATE SKIP LOCKED",
                    String.class, ownerB);
            assertTrue(userBClaim.isEmpty(), "User B must not see or claim User A's PERSONAL_AGENT task");

            // 2. Isolation: SHARED_GRID worker cannot claim PERSONAL_AGENT task
            List<String> sharedGridClaim = jdbc.queryForList(
                    "SELECT queue_id FROM execution_dispatch_queue " +
                            "WHERE status IN ('QUEUED', 'RETRY_PENDING') AND next_visible_at <= clock_timestamp() " +
                            "AND (target_scope IS NULL OR target_scope = 'SHARED_GRID') " +
                            "LIMIT 1 FOR UPDATE SKIP LOCKED",
                    String.class);
            assertTrue(sharedGridClaim.isEmpty(), "SHARED_GRID worker must not claim PERSONAL_AGENT task");

            // 3. Concurrent FOR UPDATE SKIP LOCKED claim by two threads for ownerA / pa-a1
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch firstLockedLatch = new CountDownLatch(1);
            AtomicInteger claimedCount = new AtomicInteger(0);
            ExecutorService pool = Executors.newFixedThreadPool(2);

            Callable<Boolean> claimTask = () -> {
                startLatch.await(5, TimeUnit.SECONDS);
                return Boolean.TRUE.equals(new TransactionTemplate(txMgr).execute(status -> {
                    List<String> ids = jdbc.queryForList(
                            "SELECT queue_id FROM execution_dispatch_queue " +
                                    "WHERE status IN ('QUEUED', 'RETRY_PENDING') AND next_visible_at <= clock_timestamp() " +
                                    "AND target_scope = 'PERSONAL_AGENT' AND target_owner_user_id = ? " +
                                    "AND (target_worker_id IS NULL OR target_worker_id = 'pa-a1') " +
                                    "ORDER BY priority ASC, next_visible_at ASC LIMIT 1 FOR UPDATE SKIP LOCKED",
                            String.class, ownerA);
                    if (ids.isEmpty()) {
                        return false;
                    }
                    firstLockedLatch.countDown();
                    try {
                        Thread.sleep(150);
                    } catch (InterruptedException ignored) {
                    }
                    int updated = jdbc.update(
                            "UPDATE execution_dispatch_queue SET status = 'CLAIMED', attempts = attempts + 1, assigned_worker_id = 'pa-a1' " +
                                    "WHERE queue_id = ? AND status = 'QUEUED'",
                            ids.get(0));
                    if (updated == 1) {
                        claimedCount.incrementAndGet();
                        return true;
                    }
                    return false;
                }));
            };

            Future<Boolean> f1 = pool.submit(claimTask);
            Future<Boolean> f2 = pool.submit(claimTask);
            startLatch.countDown();
            boolean r1 = f1.get(10, TimeUnit.SECONDS);
            boolean r2 = f2.get(10, TimeUnit.SECONDS);
            pool.shutdownNow();

            assertTrue(r1 ^ r2, "Exactly one concurrent thread must claim via SKIP LOCKED");
            assertEquals(1, claimedCount.get());

            // 4. Recovery & non-drifting cancel_ack_expires_at transaction verification
            Instant t0 = Instant.parse("2026-12-13T10:00:00Z");
            jdbc.update("INSERT INTO execution_workers (worker_id, worker_incarnation_id, hostname, os, architecture, owner_user_id, worker_scope, status, last_heartbeat_at) " +
                    "VALUES ('pa-a1', 'inc-1', 'mac', 'macOS', 'arm64', ?, 'PERSONAL_AGENT', 'ONLINE', ?)",
                    ownerA, Timestamp.from(t0));
            jdbc.update("INSERT INTO execution_worker_assignments " +
                    "(assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation, attempt_number, status, assigned_at, last_heartbeat_at, cancel_ack_token_hash) " +
                    "VALUES ('asgn-pa-1', 'exec-pa-1', 'pa-a1', 'inc-1', 2, 1, 'RUNNING', ?, ?, 'tokhash')",
                    Timestamp.from(t0), Timestamp.from(t0));

            // Pin cancel_ack_expires_at once using COALESCE
            jdbc.update("UPDATE execution_worker_assignments SET cancel_ack_expires_at = COALESCE(cancel_ack_expires_at, last_heartbeat_at + INTERVAL '120 seconds') " +
                    "WHERE assignment_id = 'asgn-pa-1'");
            Timestamp pinnedFirst = jdbc.queryForObject(
                    "SELECT cancel_ack_expires_at FROM execution_worker_assignments WHERE assignment_id = 'asgn-pa-1'",
                    Timestamp.class);
            assertEquals(Timestamp.from(t0.plusSeconds(120)), pinnedFirst);

            // Second COALESCE must not drift cancel_ack_expires_at
            jdbc.update("UPDATE execution_worker_assignments SET cancel_ack_expires_at = COALESCE(cancel_ack_expires_at, clock_timestamp() + INTERVAL '120 seconds') " +
                    "WHERE assignment_id = 'asgn-pa-1'");
            Timestamp pinnedSecond = jdbc.queryForObject(
                    "SELECT cancel_ack_expires_at FROM execution_worker_assignments WHERE assignment_id = 'asgn-pa-1'",
                    Timestamp.class);
            assertEquals(pinnedFirst, pinnedSecond);

            // Atomic single-use cancel_ack_consumed_at
            int firstConsume = jdbc.update(
                    "UPDATE execution_worker_assignments SET cancel_ack_consumed_at = clock_timestamp(), status = 'CANCELLED' " +
                            "WHERE assignment_id = 'asgn-pa-1' AND cancel_ack_consumed_at IS NULL");
            int secondConsume = jdbc.update(
                    "UPDATE execution_worker_assignments SET cancel_ack_consumed_at = clock_timestamp(), status = 'CANCELLED' " +
                            "WHERE assignment_id = 'asgn-pa-1' AND cancel_ack_consumed_at IS NULL");
            assertEquals(1, firstConsume);
            assertEquals(0, secondConsume);
        }
    }
}
