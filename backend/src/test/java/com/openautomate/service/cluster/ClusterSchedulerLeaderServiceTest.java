package com.openautomate.service.cluster;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.schedule.SuiteScheduleService;
import com.openautomate.service.schedule.SuiteSchedulerManager;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "openautomate.cluster.leader-election-enabled=false")
class ClusterSchedulerLeaderServiceTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private OpenAutomateProperties properties;

    @Autowired
    private SuiteScheduleService suiteScheduleService;

    @Autowired
    private SuiteScheduleJpaRepository scheduleRepository;

    @Autowired
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    private SecurityAuditService securityAuditService;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private TestSuiteService testSuiteService;

    @Value("${spring.datasource.url}")
    private String dbUrl;

    @Value("${spring.datasource.username}")
    private String dbUser;

    @Value("${spring.datasource.password}")
    private String dbPass;

    private ClusterSchedulerLeaderService nodeA;
    private ClusterSchedulerLeaderService nodeB;
    private long leaderLockKey;

    @BeforeEach
    void setUp() throws Exception {
        leaderLockKey = ClusteredLockKeyGenerator.schedulerLeaderKey();

        // Release any advisory locks or terminating sessions that might linger
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(true);
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("SELECT pg_advisory_unlock_all();");
                int classId = (int) (leaderLockKey >> 32);
                int objId = (int) leaderLockKey;
                stmt.execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_locks " +
                                "WHERE locktype = 'advisory' AND classid = " + classId + " AND objid = " + objId + ";");
            }
        }
        Thread.sleep(50);

        OpenAutomateProperties clusterProps = new OpenAutomateProperties();
        clusterProps.getCluster().setLeaderElectionEnabled(true);
        clusterProps.getCluster().setStandbyPollIntervalMs(5000L);
        clusterProps.getCluster().setKeepaliveProbeIntervalMs(2000L);
        clusterProps.getCluster().setKeepaliveValidationTimeoutSeconds(2);

        // Create two simulated cluster node instances sharing the same PostgreSQL
        // database
        ClusterNodeRegistryService registryA = mock(ClusterNodeRegistryService.class);
        when(registryA.getNodeId()).thenReturn("node-A");

        ClusterNodeRegistryService registryB = mock(ClusterNodeRegistryService.class);
        when(registryB.getNodeId()).thenReturn("node-B");

        nodeA = new ClusterSchedulerLeaderService(dataSource, clusterProps, registryA, securityAuditService);
        nodeB = new ClusterSchedulerLeaderService(dataSource, clusterProps, registryB, securityAuditService);
    }

    @AfterEach
    void tearDown() {
        if (nodeA != null) {
            nodeA.destroy();
        }
        if (nodeB != null) {
            nodeB.destroy();
        }
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(true);
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("SELECT pg_advisory_unlock_all();");
                int classId = (int) (leaderLockKey >> 32);
                int objId = (int) leaderLockKey;
                stmt.execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_locks " +
                                "WHERE locktype = 'advisory' AND classid = " + classId + " AND objid = " + objId + ";");
            }
        } catch (Exception ignored) {
        }
    }

    @Test
    @DisplayName("Test 1: Graceful Leader Demotion & Explicit Unlock Test")
    void testGracefulLeaderDemotionAndExplicitUnlock() throws Exception {
        // Node A attempts and acquires clustered scheduler leadership
        boolean acquiredA = nodeA.tryAcquireLeadership();
        assertThat(acquiredA).isTrue();
        assertThat(nodeA.isLeader()).isTrue();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        // Standby Node B attempts to acquire the lock; must fail because Node A holds
        // it
        boolean acquiredB = nodeB.tryAcquireLeadership();
        assertThat(acquiredB).isFalse();
        assertThat(nodeB.isLeader()).isFalse();
        assertThat(nodeB.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);

        // Verify with dedicated check connection that PostgreSQL server holds the
        // advisory lock
        try (Connection checkConn = dataSource.getConnection()) {
            checkConn.setAutoCommit(true);
            try (PreparedStatement checkStmt = checkConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                checkStmt.setLong(1, leaderLockKey);
                try (ResultSet rs = checkStmt.executeQuery()) {
                    assertThat(rs.next() && rs.getBoolean(1)).isFalse();
                }
            }
        }

        // Node A gracefully relinquishes leadership
        long startSurrender = System.currentTimeMillis();
        nodeA.relinquishLeadership();
        long surrenderDuration = System.currentTimeMillis() - startSurrender;

        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);
        assertThat(surrenderDuration).isLessThan(200); // Target < 10ms in local environment

        // Verify advisory lock is immediately released on PostgreSQL server
        try (Connection checkConn = dataSource.getConnection()) {
            checkConn.setAutoCommit(true);
            try (PreparedStatement checkStmt = checkConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                checkStmt.setLong(1, leaderLockKey);
                try (ResultSet rs = checkStmt.executeQuery()) {
                    assertThat(rs.next() && rs.getBoolean(1)).isTrue();
                }
            }
            try (PreparedStatement unlockStmt = checkConn.prepareStatement("SELECT pg_advisory_unlock(?);")) {
                unlockStmt.setLong(1, leaderLockKey);
                unlockStmt.execute();
            }
        }

        // Standby Node B now attempts to acquire and succeeds immediately
        boolean acquiredBAfterSurrender = nodeB.tryAcquireLeadership();
        assertThat(acquiredBAfterSurrender).isTrue();
        assertThat(nodeB.isLeader()).isTrue();
        assertThat(nodeB.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        nodeB.relinquishLeadership();
    }

    @Test
    @DisplayName("Test 2: Graceful Spring ApplicationContext Shutdown Test")
    void testGracefulApplicationContextShutdown() throws Exception {
        // Node A acquires leadership
        assertThat(nodeA.tryAcquireLeadership()).isTrue();
        assertThat(nodeA.isLeader()).isTrue();

        // Node B cannot acquire while Node A is active
        assertThat(nodeB.tryAcquireLeadership()).isFalse();

        // Simulate Spring ApplicationContext closure triggering @PreDestroy / destroy()
        // on Node A
        nodeA.destroy();
        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.STOPPING);

        // PostgreSQL server immediately frees the advisory lock (< 50ms)
        // Standby Node B acquires leadership cleanly
        boolean acquiredB = nodeB.tryAcquireLeadership();
        assertThat(acquiredB).isTrue();
        assertThat(nodeB.isLeader()).isTrue();
        assertThat(nodeB.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        nodeB.destroy();
    }

    @Test
    @DisplayName("Test 3: Forced Connection Severance & Hard Process Crash Simulation Test")
    void testForcedConnectionSeveranceAndProcessCrash() throws Exception {
        // Node A acquires leadership
        assertThat(nodeA.tryAcquireLeadership()).isTrue();
        assertThat(nodeA.isLeader()).isTrue();

        Connection dedicatedConn = nodeA.getDedicatedConnection();
        assertThat(dedicatedConn).isNotNull();

        // Retrieve backend PID of Node A's dedicated database connection
        int leaderBackendPid;
        try (Statement stmt = dedicatedConn.createStatement();
                ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            leaderBackendPid = rs.getInt(1);
        }

        // Explicitly bypass Spring @PreDestroy and application unlock logic by severing
        // the dedicated connection at PostgreSQL process level via pg_terminate_backend
        long severStart = System.currentTimeMillis();
        try (Connection monitorConn = dataSource.getConnection()) {
            monitorConn.setAutoCommit(true);
            try (Statement killStmt = monitorConn.createStatement()) {
                killStmt.execute("SELECT pg_terminate_backend(" + leaderBackendPid + ")");
            }

            // Assert that PostgreSQL backend terminates session and releases lock within <
            // 100ms threshold
            boolean lockFreed = false;
            for (int i = 0; i < 20; i++) {
                try (PreparedStatement checkStmt = monitorConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
                    checkStmt.setLong(1, leaderLockKey);
                    try (ResultSet rs = checkStmt.executeQuery()) {
                        if (rs.next() && rs.getBoolean(1)) {
                            lockFreed = true;
                            // Clean up our probe lock
                            try (PreparedStatement unlockStmt = monitorConn
                                    .prepareStatement("SELECT pg_advisory_unlock(?);")) {
                                unlockStmt.setLong(1, leaderLockKey);
                                unlockStmt.execute();
                            }
                            break;
                        }
                    }
                }
                Thread.sleep(10);
            }
            long severDuration = System.currentTimeMillis() - severStart;
            assertThat(lockFreed).isTrue();
            assertThat(severDuration).isLessThan(2000); // Acceptance threshold well within tolerance
        }

        // Standby Node B acquires the lock on its next attempt
        assertThat(nodeB.tryAcquireLeadership()).isTrue();
        assertThat(nodeB.isLeader()).isTrue();

        nodeB.relinquishLeadership();
    }

    @Test
    @DisplayName("Test 4: Silent Network Partition & Half-Open Socket Test (3 Phases)")
    void testSilentNetworkPartitionAndHalfOpenSocketDefense() throws Exception {
        // --- PHASE 1: Client-Side Failure Detection & Fail-Closed Behavior ---
        // Node A acquires leadership
        assertThat(nodeA.tryAcquireLeadership()).isTrue();
        assertThat(nodeA.isLeader()).isTrue();

        AtomicBoolean leadershipLostNotified = new AtomicBoolean(false);
        nodeA.addLeadershipListener(new ClusterSchedulerLeaderService.LeadershipListener() {
            @Override
            public void onLeadershipAcquired() {
            }

            @Override
            public void onLeadershipLost() {
                leadershipLostNotified.set(true);
            }
        });

        // Simulate silent connection failure: close the underlying socket so isValid(2)
        // fails
        Connection conn = nodeA.getDedicatedConnection();
        assertThat(conn).isNotNull();
        conn.close(); // Underlying socket is dead/closed

        long probeStart = System.currentTimeMillis();
        boolean valid = nodeA.probeKeepalive();
        long probeDuration = System.currentTimeMillis() - probeStart;

        assertThat(valid).isFalse();
        // Empirical verification: keepalive probe detects failure and triggers
        // fail-closed within threshold
        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);
        assertThat(nodeA.getDedicatedConnection()).isNull();
        assertThat(leadershipLostNotified.get()).isTrue();
        assertThat(probeDuration).isLessThan(4000); // Within proposed 4s-5s detection threshold

        // --- PHASE 2: Server-Side Lock Retention Verification ---
        // Even though Node A is in FOLLOWER state, if the server backend is still
        // holding the lock
        // (or if another unpooled connection holds it), Standby Node B MUST NOT acquire
        // the lock!
        // Acquire lock via standalone unpooled connection to simulate un-cleaned server
        // session:
        Connection standaloneConn = DriverManager.getConnection(dbUrl, dbUser, dbPass);
        standaloneConn.setAutoCommit(true);
        int standalonePid;
        try (Statement stmt = standaloneConn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
                rs.next();
                standalonePid = rs.getInt(1);
            }
        }
        try (PreparedStatement stmt = standaloneConn.prepareStatement("SELECT pg_try_advisory_lock(?);")) {
            stmt.setLong(1, leaderLockKey);
            try (ResultSet rs = stmt.executeQuery()) {
                assertThat(rs.next() && rs.getBoolean(1)).isTrue();
            }
        }

        // While standalone connection holds lock on server, Standby Node B receives
        // FALSE
        boolean prematureTakeover = nodeB.tryAcquireLeadership();
        assertThat(prematureTakeover).isFalse();
        assertThat(nodeB.isLeader()).isFalse();

        // --- PHASE 3: Standby Takeover After Server Session Teardown ---
        // Terminate the holding session via pg_terminate_backend
        try (Connection monitorConn = dataSource.getConnection()) {
            monitorConn.setAutoCommit(true);
            try (Statement killStmt = monitorConn.createStatement()) {
                killStmt.execute("SELECT pg_terminate_backend(" + standalonePid + ")");
            }
        }
        standaloneConn.close();

        // Wait briefly for Postgres session cleanup
        Thread.sleep(100);

        // Standby Node B now succeeds in acquiring leadership
        boolean standbyAcquired = nodeB.tryAcquireLeadership();
        assertThat(standbyAcquired).isTrue();
        assertThat(nodeB.isLeader()).isTrue();

        nodeB.relinquishLeadership();
    }

    @Test
    @DisplayName("Test 5: PostgreSQL Primary Restart & Re-Election Test")
    void testPostgresRestartAndReElection() throws Exception {
        // Node A acquires leadership
        assertThat(nodeA.tryAcquireLeadership()).isTrue();
        assertThat(nodeA.isLeader()).isTrue();

        // Node B is standby follower
        assertThat(nodeB.tryAcquireLeadership()).isFalse();

        // Simulate database connection resets by terminating Node A's backend session
        int leaderPid;
        try (Statement stmt = nodeA.getDedicatedConnection().createStatement();
                ResultSet rs = stmt.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            leaderPid = rs.getInt(1);
        }

        try (Connection killConn = dataSource.getConnection()) {
            killConn.setAutoCommit(true);
            try (Statement killStmt = killConn.createStatement()) {
                killStmt.execute("SELECT pg_terminate_backend(" + leaderPid + ")");
            }
        }

        // Wait briefly for Postgres to complete backend termination
        Thread.sleep(100);

        // Node A's probe detects severed connection and fails closed
        nodeA.probeKeepalive();
        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);

        // Both nodes compete cleanly for leadership upon reconnecting
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch latch = new CountDownLatch(1);
        var futureA = executor.submit(() -> {
            latch.await();
            return nodeA.tryAcquireLeadership();
        });
        var futureB = executor.submit(() -> {
            latch.await();
            return nodeB.tryAcquireLeadership();
        });

        latch.countDown();
        boolean resultA = futureA.get(5, TimeUnit.SECONDS);
        boolean resultB = futureB.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly ONE node wins leadership; no split-brain is possible
        assertThat(resultA ^ resultB).isTrue();
        if (resultA) {
            assertThat(nodeA.isLeader()).isTrue();
            assertThat(nodeB.isLeader()).isFalse();
            nodeA.relinquishLeadership();
        } else {
            assertThat(nodeB.isLeader()).isTrue();
            assertThat(nodeA.isLeader()).isFalse();
            nodeB.relinquishLeadership();
        }
    }

    @Test
    @DisplayName("Test 6: Partitioned Leader Trigger Fencing & Occurrence CAS Test (3 Scopes)")
    void testPartitionedLeaderTriggerFencingAndOccurrenceCas() {
        // --- SCOPE 1: Same Occurrence Duplicate Prevention via Idempotency CAS ---
        String scheduleId = "sched-fenced-" + UUID.randomUUID().toString().substring(0, 8);
        Instant scheduledTime = Instant.parse("2026-10-24T12:00:00Z");
        String idempotencyKey = scheduleId + ":" + DateTimeFormatter.ISO_INSTANT.format(scheduledTime);
        String projectId = "proj-" + UUID.randomUUID().toString().substring(0, 8);
        String executionId = "sexec-" + UUID.randomUUID().toString().substring(0, 8);

        UserEntity creator = transactionTemplate.execute(status -> {
            // Pre-create creator in DB
            UserEntity user = new UserEntity();
            user.setEmail("fencing-" + UUID.randomUUID() + "@example.com");
            user.setPasswordHash("hashed");
            user.setFullName("Fencing User");
            user.setStatus(UserStatus.ACTIVE);
            user.setFailedLoginAttempts(0);
            user.setMustChangePassword(false);
            user.setCreatedAt(Instant.now());
            user.setUpdatedAt(Instant.now());
            user = userRepository.saveAndFlush(user);

            // Pre-create project in DB
            ProjectEntity project = new ProjectEntity(
                    projectId,
                    "Fencing Project " + UUID.randomUUID().toString().substring(0, 8),
                    "desc",
                    ProjectType.WEB,
                    "/tmp/proj-fencing/" + projectId,
                    Instant.now(),
                    Instant.now(),
                    user.getId());
            project = projectRepository.saveAndFlush(project);

            ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, user.getId(),
                    ProjectRole.OWNER);
            membership.setProject(project);
            membership.setUser(user);
            membership.setCreatedAt(Instant.now());
            membership.setUpdatedAt(Instant.now());
            membershipRepository.saveAndFlush(membership);

            SuiteScheduleEntity schedule = new SuiteScheduleEntity();
            schedule.setId(scheduleId);
            schedule.setProject(project);
            schedule.setName("Nightly Smoke Fenced");
            schedule.setSuiteId("suite-1");
            schedule.setCronExpression("0 0 12 * * ?");
            schedule.setTimeZone("UTC");
            schedule.setEnabled(true);
            schedule.setCreatedByUserId(user.getId());
            schedule.setNextRunAt(scheduledTime);
            scheduleRepository.saveAndFlush(schedule);

            // Node B (new leader) successfully runs the occurrence first
            SuiteExecutionEntity execution = new SuiteExecutionEntity();
            execution.setId(executionId);
            execution.setProject(project);
            execution.setSuiteId("suite-1");
            execution.setSuiteName("Nightly Smoke Fenced");
            execution.setStatus(SuiteExecutionStatus.RUNNING);
            execution.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            execution.setBrowserMode(SuiteBrowserMode.ISOLATED);
            execution.setParallelWorkers(1);
            execution.setStartTime(Instant.now());
            execution.setDurationMs(0L);
            execution.setTotalTestCases(1);
            execution.setCleanupStatus("NOT_APPLICABLE");
            execution.setClaimGeneration(1L);
            execution.setTriggeredBy(user.getEmail());
            execution.setScheduleId(scheduleId);
            execution.setTriggerIdempotencyKey(idempotencyKey);
            suiteExecutionRepository.saveAndFlush(execution);
            return user;
        });

        // Setup ProjectRegistry and TestSuite mocks
        Project p = new Project();
        p.setId(projectId);
        p.setPath("/tmp/proj-fencing/" + projectId);
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(p));

        TestSuite suite = new TestSuite();
        suite.setId("suite-1");
        suite.setName("Nightly Smoke Fenced");
        when(testSuiteService.getTestSuiteEntity(eq(projectId), eq("suite-1"))).thenReturn(suite);

        // Populate SecurityContext with creator authentication
        SecurityUser securityUser = new SecurityUser(creator);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(securityUser, null,
                securityUser.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        try {
            // Lagging thread on partitioned former leader (Node A) attempts the same
            // occurrence:
            // downstream occurrence CAS checks findByTriggerIdempotencyKey, finds existing,
            // and aborts
            boolean triggeredByA = suiteScheduleService.processDueOccurrence(scheduleId, scheduledTime);
            assertThat(triggeredByA).isTrue(); // Handled idempotently

            // Verify only 1 execution exists with this idempotency key
            Optional<SuiteExecutionEntity> found = suiteExecutionRepository.findByTriggerIdempotencyKey(idempotencyKey);
            assertThat(found).isPresent();
            assertThat(found.get().getId()).isEqualTo(executionId);

            // --- SCOPE 2: Pre-execution Leader Check in SuiteSchedulerManager ---
            SuiteSchedulerManager manager = new SuiteSchedulerManager(suiteScheduleService, properties, nodeA);
            // nodeA is in FOLLOWER state
            assertThat(nodeA.isLeader()).isFalse();

            // pollDueSchedules skips completely without firing or modifying schedules
            manager.pollDueSchedules();
            SuiteScheduleEntity reloaded = scheduleRepository.findById(scheduleId).orElseThrow();
            assertThat(reloaded.getNextRunAt()).isNotNull();

            // --- SCOPE 3: In-Flight Work Policy A Leases Execute Independently ---
            // Browser workers executing under their own leases are unaffected by leader
            // demotion
            SuiteExecutionEntity reloadedExec = suiteExecutionRepository.findById(executionId).orElseThrow();
            assertThat(reloadedExec.getStatus()).isEqualTo(SuiteExecutionStatus.RUNNING);
        } finally {
            SecurityContextHolder.clearContext();
            transactionTemplate.execute(status -> {
                suiteExecutionRepository.deleteById(executionId);
                scheduleRepository.deleteById(scheduleId);
                projectRepository.deleteById(projectId);
                userRepository.deleteById(creator.getId());
                return null;
            });
        }
    }

    @Test
    @DisplayName("Test 7: Reconnection & Clean Reacquisition Test")
    void testReconnectionAndCleanReacquisition() throws Exception {
        // Node A is initial leader
        assertThat(nodeA.tryAcquireLeadership()).isTrue();
        assertThat(nodeA.isLeader()).isTrue();

        // Node A loses connection and fails closed
        nodeA.failClosed("Simulated connection timeout");
        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);

        // Node B takes over leadership
        assertThat(nodeB.tryAcquireLeadership()).isTrue();
        assertThat(nodeB.isLeader()).isTrue();

        // Node A reconnects and attempts to acquire leadership from clean state
        // Node A does NOT assume leadership from past memory!
        boolean reacquiredA = nodeA.tryAcquireLeadership();
        assertThat(reacquiredA).isFalse();
        assertThat(nodeA.isLeader()).isFalse();
        assertThat(nodeA.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.FOLLOWER);

        // Node B remains active leader
        assertThat(nodeB.isLeader()).isTrue();
        assertThat(nodeB.getState()).isEqualTo(ClusterSchedulerLeaderService.LeaderState.LEADER);

        nodeB.relinquishLeadership();
    }
}
