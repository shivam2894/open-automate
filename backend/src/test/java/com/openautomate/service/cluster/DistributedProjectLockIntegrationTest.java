package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class DistributedProjectLockIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private OpenAutomateProperties properties;

    @Autowired
    private DistributedProjectLockService lockServiceNodeA;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Value("${spring.datasource.url}")
    private String dbUrl;

    @Value("${spring.datasource.username}")
    private String dbUser;

    @Value("${spring.datasource.password}")
    private String dbPass;

    @Test
    @DisplayName("Cross-connection lock test: Thread 1 on Node A acquires lock; Thread 2 on Node B blocks/fails until released")
    void testCrossConnectionLockMutualExclusion() throws Exception {
        // Simulate Node B as a second cluster node sharing the same PostgreSQL database
        DistributedProjectLockService lockServiceNodeB = new DistributedProjectLockService(dataSource, properties);
        String projectId = "test-project-cross-conn";

        // Node A acquires the lock
        var handleA = lockServiceNodeA.acquireProjectLock(projectId);
        assertThat(handleA).isNotNull();

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // Node B attempts to acquire the lock in another thread; must fail with timeout while Node A holds it
            Future<Optional<DistributedProjectLockService.ProjectLockHandle>> future = executor.submit(() ->
                    lockServiceNodeB.tryAcquireProjectLock(projectId, Duration.ofMillis(300))
            );

            Optional<DistributedProjectLockService.ProjectLockHandle> handleB = future.get(5, TimeUnit.SECONDS);
            assertThat(handleB).isEmpty();

            // Node A releases the lock
            handleA.close();

            // Node B now attempts to acquire and must succeed immediately on the worker thread
            Future<Boolean> secondFuture = executor.submit(() -> {
                Optional<DistributedProjectLockService.ProjectLockHandle> acquiredB =
                        lockServiceNodeB.tryAcquireProjectLock(projectId, Duration.ofSeconds(2));
                if (acquiredB.isPresent()) {
                    acquiredB.get().close();
                    return true;
                }
                return false;
            });

            assertThat(secondFuture.get(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Concurrent unrelated projects test: Unrelated project IDs acquire concurrently without blocking")
    void testConcurrentUnrelatedProjectsDoNotBlock() throws Exception {
        DistributedProjectLockService lockServiceNodeB = new DistributedProjectLockService(dataSource, properties);
        String project1 = "unrelated-proj-1";
        String project2 = "unrelated-proj-2";

        var handle1 = lockServiceNodeA.acquireProjectLock(project1);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // Node B acquires project 2 concurrently; must succeed without blocking
            Future<Boolean> future = executor.submit(() -> {
                Optional<DistributedProjectLockService.ProjectLockHandle> handle2 =
                        lockServiceNodeB.tryAcquireProjectLock(project2, Duration.ofMillis(500));
                if (handle2.isPresent()) {
                    handle2.get().close();
                    return true;
                }
                return false;
            });

            assertThat(future.get(3, TimeUnit.SECONDS)).isTrue();
        } finally {
            handle1.close();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Connection drop test: Severing connection releases PostgreSQL advisory lock immediately")
    void testConnectionDropReleasesAdvisoryLock() throws Exception {
        long key = ClusteredLockKeyGenerator.projectKey("proj-connection-drop");

        // Borrow an isolated unpooled standalone connection so termination does not poison the pool
        Connection rawConn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
        rawConn.setAutoCommit(true);
        int backendPid;
        try (Statement stmt = rawConn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
                rs.next();
                backendPid = rs.getInt(1);
            }
        }

        try (PreparedStatement stmt = rawConn.prepareStatement("SELECT pg_advisory_lock(?);")) {
            stmt.setLong(1, key);
            stmt.execute();
        }

        Connection checkConn = dataSource.getConnection();
        checkConn.setAutoCommit(true);
        try {
            // Verify lock is currently held on the database
            try (PreparedStatement checkStmt = checkConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                checkStmt.setLong(1, key);
                try (ResultSet rs = checkStmt.executeQuery()) {
                    assertThat(rs.next() && rs.getBoolean(1)).isFalse();
                }
            }

            // Sever the standalone connection backend process via pg_terminate_backend
            try (Statement killStmt = checkConn.createStatement()) {
                killStmt.execute("SELECT pg_terminate_backend(" + backendPid + ")");
            }

            // Wait briefly for Postgres process termination to complete
            Thread.sleep(100);

            // After connection severance, PostgreSQL releases the advisory lock immediately
            try (PreparedStatement checkStmt = checkConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                checkStmt.setLong(1, key);
                try (ResultSet rs = checkStmt.executeQuery()) {
                    assertThat(rs.next() && rs.getBoolean(1)).isTrue();
                }
            }

            // Clean up test lock
            try (PreparedStatement unlockStmt = checkConn.prepareStatement("SELECT pg_advisory_unlock(?);")) {
                unlockStmt.setLong(1, key);
                unlockStmt.execute();
            }
        } finally {
            checkConn.close();
            try { rawConn.close(); } catch (Exception ignored) {}
        }
    }

    @Test
    @DisplayName("Nested transaction isolation test: Proves inner @Transactional commits without releasing outer session advisory lock")
    void testNestedTransactionIsolation() throws Exception {
        DistributedProjectLockService lockServiceNodeB = new DistributedProjectLockService(dataSource, properties);
        String projectId = "nested-tx-project";

        // Outer dual-tier lock acquired
        try (var outerHandle = lockServiceNodeA.acquireProjectLock(projectId)) {

            // Execute an inner Spring @Transactional transaction that commits to DB
            transactionTemplate.execute(status -> {
                jdbcTemplate.execute("SELECT 1");
                return null;
            });

            // Prove that the inner transaction commit did NOT release the outer session advisory lock
            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<Optional<DistributedProjectLockService.ProjectLockHandle>> future = executor.submit(() ->
                        lockServiceNodeB.tryAcquireProjectLock(projectId, Duration.ofMillis(200))
                );

                Optional<DistributedProjectLockService.ProjectLockHandle> handleB = future.get(3, TimeUnit.SECONDS);
                assertThat(handleB).isEmpty(); // Still locked by outer session!
            } finally {
                executor.shutdownNow();
            }
        }

        // Now that outer lock is closed, Node B can acquire
        var handleAfterClose = lockServiceNodeB.tryAcquireProjectLock(projectId, Duration.ofSeconds(1));
        assertThat(handleAfterClose).isPresent();
        handleAfterClose.get().close();
    }
}

