package com.openautomate.db;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.LocatorAttempt;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.StepLocatorAttemptJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.repository.entity.StepLocatorAttemptEntity;
import com.openautomate.repository.entity.UserEntity;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 5 Stage B Database Migration Verification:
 * Validates Flyway V13 migration (V13__add_frame_path_to_step_locator_attempts.sql)
 * against live PostgreSQL 14+ database.
 *
 * Verifies:
 * 1. Fresh V1..V13 migration execution and column/index creation.
 * 2. Incremental V12 -> V13 migration on pre-existing data with default population.
 * 3. information_schema datatype and nullability invariants.
 * 4. pg_indexes index coverage on (step_result_id, frame_level).
 * 5. Hibernate ddl-auto=validate integrity with StepLocatorAttemptEntity.
 */
@SpringBootTest
@ActiveProfiles("test")
class V13FramePathMigrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private StepLocatorAttemptJpaRepository locatorAttemptRepository;

    @Test
    @DisplayName("Test 1: Fresh migration V1 through V13 executes cleanly and establishes frame tracking schema")
    void test1_freshMigrationV1ThroughV13() throws Exception {
        String testSchema = "v13_frame_fresh_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration")
                    .target("13")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isGreaterThanOrEqualTo(13);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("13");
            assertThat(current.getDescription()).isEqualTo("add frame path to step locator attempts");
            assertThat(current.getState().isApplied()).isTrue();

            // Verify column definitions in fresh schema
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                ResultSet rs = stmt.executeQuery(
                        "SELECT column_name, data_type, is_nullable, column_default " +
                        "FROM information_schema.columns " +
                        "WHERE table_schema = '" + testSchema + "' AND table_name = 'step_locator_attempts' " +
                        "AND column_name IN ('frame_level', 'frame_path') " +
                        "ORDER BY column_name"
                );

                Map<String, Map<String, String>> cols = new HashMap<>();
                while (rs.next()) {
                    cols.put(rs.getString("column_name"), Map.of(
                            "data_type", rs.getString("data_type"),
                            "is_nullable", rs.getString("is_nullable"),
                            "column_default", rs.getString("column_default") != null ? rs.getString("column_default") : ""
                    ));
                }

                assertThat(cols).containsKey("frame_level");
                assertThat(cols.get("frame_level").get("data_type")).isEqualTo("integer");
                assertThat(cols.get("frame_level").get("is_nullable")).isEqualTo("NO");
                assertThat(cols.get("frame_level").get("column_default")).contains("0");

                assertThat(cols).containsKey("frame_path");
                assertThat(cols.get("frame_path").get("data_type")).isEqualTo("text");
                assertThat(cols.get("frame_path").get("is_nullable")).isEqualTo("YES");
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 2: Incremental migration from V12 to V13 upgrades pre-existing rows with frame_level=0 and frame_path=NULL")
    void test2_incrementalMigrationFromV12() throws Exception {
        String testSchema = "v13_frame_upgrade_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // Step A: Migrate to V12
            Flyway flywayV12 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration")
                    .target("12")
                    .load();
            int appliedV12 = flywayV12.migrate().migrationsExecuted;
            assertThat(appliedV12).isGreaterThanOrEqualTo(12);

            // Step B: Insert pre-existing data under V12 schema
            String attemptId = "legacy-attempt-" + UUID.randomUUID();
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                // Ensure search path is set to our test schema
                stmt.execute("SET search_path TO " + testSchema + ", public");

                // Insert minimal valid chain: user -> project -> execution -> step_execution_result -> step_locator_attempts
                UUID userUuid = UUID.randomUUID();
                String userId = userUuid.toString();
                String projectId = "p-" + UUID.randomUUID();
                String execId = "e-" + UUID.randomUUID();
                String stepResultId = "sr-" + UUID.randomUUID();

                stmt.execute(String.format(
                        "INSERT INTO users (id, email, password_hash, full_name, status) VALUES ('%s', '%s@test.com', 'hash', 'Test User', 'ACTIVE')",
                        userId, userId
                ));
                stmt.execute(String.format(
                        "INSERT INTO projects (id, name, description, owner_id, created_by) VALUES ('%s', 'Test Project', 'Desc', '%s', '%s')",
                        projectId, userId, userId
                ));
                stmt.execute(String.format(
                        "INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, total_steps, triggered_by, start_time) " +
                        "VALUES ('%s', '%s', 'tc-1', 'TC1', 'RUNNING', 1, '%s', NOW())",
                        execId, projectId, userId
                ));
                stmt.execute(String.format(
                        "INSERT INTO step_execution_results (id, execution_id, step_index, step_name, action, status) " +
                        "VALUES ('%s', '%s', 1, 'Step 1', 'CLICK', 'COMPLETED')",
                        stepResultId, execId
                ));
                // Insert legacy locator attempt row (without frame_level and frame_path columns)
                stmt.execute(String.format(
                        "INSERT INTO step_locator_attempts (id, step_result_id, priority, strategy, locator_value, status, message) " +
                        "VALUES ('%s', '%s', 1, 'CSS', '#btn', 'PASSED', 'Matched')",
                        attemptId, stepResultId
                ));
            }

            // Step C: Incrementally apply V13
            Flyway flywayV13 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration")
                    .target("13")
                    .load();
            int appliedV13 = flywayV13.migrate().migrationsExecuted;
            assertThat(appliedV13).isEqualTo(1);

            // Step D: Verify legacy row has frame_level = 0 and frame_path IS NULL
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("SET search_path TO " + testSchema + ", public");
                ResultSet rs = stmt.executeQuery(
                        "SELECT frame_level, frame_path FROM step_locator_attempts WHERE id = '" + attemptId + "'"
                );
                assertThat(rs.next()).isTrue();
                int frameLevel = rs.getInt("frame_level");
                String framePath = rs.getString("frame_path");
                assertThat(frameLevel).isEqualTo(0);
                assertThat(framePath).isNull();
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Verify composite index idx_locator_attempts_frame_path on (step_result_id, frame_level)")
    void test3_indexVerification() throws Exception {
        String testSchema = "v13_frame_idx_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration")
                    .target("13")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                ResultSet rs = stmt.executeQuery(
                        "SELECT indexname, indexdef FROM pg_indexes " +
                        "WHERE schemaname = '" + testSchema + "' AND tablename = 'step_locator_attempts' " +
                        "AND indexname = 'idx_locator_attempts_frame_path'"
                );

                assertThat(rs.next()).isTrue();
                String indexDef = rs.getString("indexdef");
                assertThat(indexDef).contains("step_result_id");
                assertThat(indexDef).contains("frame_level");
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @Transactional
    @DisplayName("Test 4: Verify Hibernate validation and JPA entity persistence with frame tracking metadata")
    void test4_hibernateValidationAndEntityPersistence() {
        // Create user, project, execution, step result, and locator attempt using Spring Data JPA
        UserEntity user = new UserEntity("jpa-user-" + UUID.randomUUID() + "@openautomate.local", "hash", "JPA Test User");
        userRepository.save(user);

        ProjectEntity project = new ProjectEntity(
                "p-jpa-" + UUID.randomUUID(),
                "JPA Test Project",
                "JPA Project Description",
                com.openautomate.model.ProjectType.WEB,
                null,
                Instant.now(),
                Instant.now(),
                user.getId()
        );
        project.setCreatedBy(user.getId().toString());
        projectRepository.save(project);

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("e-jpa-" + UUID.randomUUID());
        exec.setProject(project);
        exec.setTestCaseId("tc-jpa-1");
        exec.setTestCaseName("JPA TC");
        exec.setStatus(com.openautomate.model.execution.ExecutionStatus.RUNNING);
        exec.setTotalSteps(1);
        exec.setTriggeredBy(user.getId().toString());
        exec.setStartTime(Instant.now());
        executionRepository.save(exec);

        StepExecutionResultEntity stepResult = new StepExecutionResultEntity();
        stepResult.setId("sr-jpa-" + UUID.randomUUID());
        stepResult.setExecution(exec);
        stepResult.setStepIndex(1);
        stepResult.setStepName("Nested Frame Click");
        stepResult.setAction(com.openautomate.model.ActionType.CLICK);
        stepResult.setStatus(com.openautomate.model.execution.StepExecutionStatus.PASSED);
        stepResultRepository.save(stepResult);

        // Create StepLocatorAttemptEntity with frame metadata
        LocatorAttempt modelAttempt = new LocatorAttempt(
                1, "CSS", "#deep-btn", "PASSED", "Found in level 2 frame",
                2, "outerFrame > innerFrame"
        );
        StepLocatorAttemptEntity entity = StepLocatorAttemptEntity.fromModel(modelAttempt, stepResult);
        locatorAttemptRepository.save(entity);

        // Read back and verify mapping
        StepLocatorAttemptEntity readBack = locatorAttemptRepository.findById(entity.getId()).orElse(null);
        assertThat(readBack).isNotNull();
        assertThat(readBack.getFrameLevel()).isEqualTo(2);
        assertThat(readBack.getFramePath()).isEqualTo("outerFrame > innerFrame");
        assertThat(readBack.getStrategy()).isEqualTo("CSS");
        assertThat(readBack.getLocatorValue()).isEqualTo("#deep-btn");

        LocatorAttempt modelBack = readBack.toModel();
        assertThat(modelBack.getFrameLevel()).isEqualTo(2);
        assertThat(modelBack.getFramePath()).isEqualTo("outerFrame > innerFrame");
    }
}
