package com.openautomate.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Milestone 11 Phase 11D-S: Flyway V14 Migration Validation & Schema Integrity Test Suite.
 * Validates the step_execution_results event identity unique constraint, historical immutability,
 * incremental migration safety, and database-level duplicate rejection.
 */
@SpringBootTest
@ActiveProfiles("test")
class V14MigrationValidationTest {

    @Autowired
    private DataSource dataSource;

    private static final Map<String, String> EXPECTED_V1_V13_HASHES = Map.ofEntries(
            Map.entry("V1__baseline_openautomate_schema.sql",
                    "fc7528d8a51a326a8c0b6113b1864835ef84f3b6a14be13bd2f21e33712927a7"),
            Map.entry("V2__service_accounts_and_api_tokens.sql",
                    "91c01643e14534a608a1814ffb1c3bf2b232533713c63b40a24851889a5f9288"),
            Map.entry("V3__stage_9a_cancellation_and_lifecycle.sql",
                    "4e879d8831066326d09bc426e955728f8599b777d1a5e5776367ffb7f697c217"),
            Map.entry("V4__stage_9b_parallel_execution.sql",
                    "22f1c818b61272b3c22b0d2b29ab9177208c72d080f10bdc767a7d33edb6110d"),
            Map.entry("V5__stage_9c_heartbeats_and_lease_recovery.sql",
                    "4d8c8c15a6d20d915149762b070d0adbd9298c8c1b12fa13098ea9b700b6676b"),
            Map.entry("V6__stage_9d_data_driven_execution.sql",
                    "3386fab1f86fa9895fec56f91d64c93c3d2cea2c8b6f960570f00d5627d97534"),
            Map.entry("V7__stage_9e_persistent_suite_scheduling.sql",
                    "0f46ff1c29c4c86e621e481b4af2bfcd600b61d95de3a9cbe27b784b432fde8a"),
            Map.entry("V8__centralized_data_manager.sql",
                    "6fdfeb6386a074d0541c388726e309a58570f706636d921736a1fa2417299023"),
            Map.entry("V9__imported_playwright_traces.sql",
                    "56ab4f95724858df619b3459e205d4f287f23e508fb2edaf08d971abec8056db"),
            Map.entry("V10__security_audit_actor_index.sql",
                    "221b2e84c4d2576ebc09a3dab00ea2044a17f7046307609e92acaeb095697303"),
            Map.entry("V11__security_audit_lower_user_email_index.sql",
                    "0fc1c4feb5ed010a43d497dd9326be3e886371aa684e0d4180e694daec9cf7fd"),
            Map.entry("V12__milestone_10_clustered_coordination.sql",
                    "f609b811a5c7010812415baabbcdeedcbece835993c9b4475a798e7680885d0c"),
            Map.entry("V13__milestone_11_distributed_execution_grid.sql",
                    "92718e9ce9e7b4829afff2f5dc4195085e041f825e3ded27245d80676b5274fd")
    );

    private static final Map<String, Long> EXPECTED_V1_V13_LENGTHS = Map.ofEntries(
            Map.entry("V1__baseline_openautomate_schema.sql", 8632L),
            Map.entry("V2__service_accounts_and_api_tokens.sql", 10434L),
            Map.entry("V3__stage_9a_cancellation_and_lifecycle.sql", 1488L),
            Map.entry("V4__stage_9b_parallel_execution.sql", 511L),
            Map.entry("V5__stage_9c_heartbeats_and_lease_recovery.sql", 1446L),
            Map.entry("V6__stage_9d_data_driven_execution.sql", 1790L),
            Map.entry("V7__stage_9e_persistent_suite_scheduling.sql", 2380L),
            Map.entry("V8__centralized_data_manager.sql", 4633L),
            Map.entry("V9__imported_playwright_traces.sql", 1435L),
            Map.entry("V10__security_audit_actor_index.sql", 269L),
            Map.entry("V11__security_audit_lower_user_email_index.sql", 259L),
            Map.entry("V12__milestone_10_clustered_coordination.sql", 1647L),
            Map.entry("V13__milestone_11_distributed_execution_grid.sql", 5591L)
    );

    @Test
    @DisplayName("Test 1: Clean Baseline Migration applies V14 onto clean baseline without errors")
    void test1_cleanBaselineMigration() throws Exception {
        String testSchema = "v14_clean_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isEqualTo(14);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("14");
            assertThat(current.getDescription()).isEqualTo("step results event identity unique constraint");
            assertThat(current.getState().isApplied()).isTrue();
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 2: Incremental Migration applies V14 onto an existing V13 database")
    void test2_incrementalMigrationFromV13() throws Exception {
        String testSchema = "v14_incremental_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // First migrate to V13
            Flyway flywayV13 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();
            int appliedV13 = flywayV13.migrate().migrationsExecuted;
            assertThat(appliedV13).isEqualTo(13);

            // Now incrementally migrate to V14
            Flyway flywayV14 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();
            int appliedV14 = flywayV14.migrate().migrationsExecuted;
            assertThat(appliedV14).isEqualTo(1);

            MigrationInfo current = flywayV14.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("14");
            assertThat(current.getDescription()).isEqualTo("step results event identity unique constraint");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Schema Structure & Unique Constraint Verification for uq_step_results_event_identity")
    void test3_uniqueConstraintAndIndexMetadataVerification() throws Exception {
        String testSchema = "v14_schema_struct_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                // Verify unique index exists in pg_indexes
                String indexSql = """
                        SELECT indexname, indexdef
                        FROM pg_indexes
                        WHERE schemaname = ? AND tablename = 'step_execution_results'
                          AND indexname = 'uq_step_results_event_identity'
                        """;
                try (PreparedStatement ps = conn.prepareStatement(indexSql)) {
                    ps.setString(1, testSchema);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertThat(rs.next()).isTrue();
                        String indexDef = rs.getString("indexdef");
                        assertThat(indexDef).contains("execution_id", "claim_generation", "data_iteration_index", "step_index");
                    }
                }

                // Verify unique constraint exists in pg_constraint for step_execution_results in testSchema
                String constraintSql = """
                        SELECT c.conname, c.contype
                        FROM pg_constraint c
                        JOIN pg_namespace n ON n.oid = c.connamespace
                        WHERE n.nspname = ?
                          AND c.conname = 'uq_step_results_event_identity'
                          AND c.contype = 'u'
                        """;
                try (PreparedStatement ps = conn.prepareStatement(constraintSql)) {
                    ps.setString(1, testSchema);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getString("conname")).isEqualTo("uq_step_results_event_identity");
                        assertThat(rs.getString("contype")).isEqualTo("u");
                    }
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 4: Historical Migration Immutability (V1-V13 checksum & size verification)")
    void test4_historicalMigrationImmutability() throws Exception {
        Path migrationDir = Paths.get("src/main/resources/db/migration_historical_v1_v16");
        if (!Files.exists(migrationDir)) {
            migrationDir = Paths.get("backend/src/main/resources/db/migration_historical_v1_v16");
        }
        assertThat(migrationDir).exists();

        for (Map.Entry<String, String> entry : EXPECTED_V1_V13_HASHES.entrySet()) {
            String filename = entry.getKey();
            String expectedHash = entry.getValue();
            Long expectedLength = EXPECTED_V1_V13_LENGTHS.get(filename);

            Path filePath = migrationDir.resolve(filename);
            assertThat(filePath)
                    .withFailMessage("Historical migration file missing: %s", filename)
                    .exists();

            long actualLength = Files.size(filePath);
            assertThat(actualLength)
                    .withFailMessage("Byte length mismatch for historical migration %s: expected %d but got %d",
                            filename, expectedLength, actualLength)
                    .isEqualTo(expectedLength);

            String actualHash = computeSha256(filePath);
            assertThat(actualHash)
                    .withFailMessage("SHA-256 hash mismatch for historical migration %s: expected %s but got %s",
                            filename, expectedHash, actualHash)
                    .isEqualTo(expectedHash);
        }
    }

    @Test
    @DisplayName("Test 5: Flyway Schema History Verification for V14")
    void test5_flywaySchemaHistoryVerification() throws Exception {
        String testSchema = "v14_hist_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .load();
            flyway.migrate();

            String historySql = "SELECT version, description, type, script, checksum, installed_by, execution_time, success " +
                    "FROM " + testSchema + ".flyway_schema_history WHERE version = '14'";

            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(historySql);
                 ResultSet rs = ps.executeQuery()) {

                assertThat(rs.next())
                        .withFailMessage("No entry found for version 14 in flyway_schema_history")
                        .isTrue();

                assertThat(rs.getString("version")).isEqualTo("14");
                assertThat(rs.getString("description")).isEqualTo("step results event identity unique constraint");
                assertThat(rs.getString("type")).isEqualTo("SQL");
                assertThat(rs.getString("script")).isEqualTo("V14__step_results_event_identity_unique_constraint.sql");
                assertThat(rs.getObject("checksum")).isNotNull();
                assertThat(rs.getBoolean("success")).isTrue();
                assertThat(rs.getInt("execution_time")).isGreaterThanOrEqualTo(0);
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 6: Direct Database Constraint Enforcement Rejects Duplicate Insert")
    void test6_directDatabaseConstraintEnforcementRejectsDuplicate() throws Exception {
        String testSchema = "v14_direct_dup_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("SET session_replication_role = 'replica'");
                }

                // Insert first step execution result (step 1, gen 1, iteration 1)
                String insertStep1 = "INSERT INTO " + testSchema + ".step_execution_results " +
                        "(id, execution_id, claim_generation, data_iteration_index, step_index, step_name, action, status) " +
                        "VALUES ('step-res-1', 'exec-v14', 1, 1, 1, 'Click Login', 'CLICK', 'PASSED')";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(insertStep1);
                }

                // Insert duplicate step execution result (different id, but identical execution_id, claim_generation, data_iteration_index, step_index)
                String insertStepDuplicate = "INSERT INTO " + testSchema + ".step_execution_results " +
                        "(id, execution_id, claim_generation, data_iteration_index, step_index, step_name, action, status) " +
                        "VALUES ('step-res-2', 'exec-v14', 1, 1, 1, 'Click Login Retry', 'CLICK', 'PASSED')";

                SQLException ex = assertThrows(SQLException.class, () -> {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute(insertStepDuplicate);
                    }
                });

                // PostgreSQL unique violation SQLState is 23505
                assertThat(ex.getSQLState()).isEqualTo("23505");
                assertThat(ex.getMessage()).contains("uq_step_results_event_identity");
            } finally {
                try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                    stmt.execute("SET session_replication_role = 'origin'");
                } catch (Exception ignored) {
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 7: Direct Database Constraint Allows Same Step for Different Generation or Iteration")
    void test7_directDatabaseConstraintAllowsDifferentGenerationsAndIterations() throws Exception {
        String testSchema = "v14_multi_gen_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("SET session_replication_role = 'replica'");
                }

                // Gen 1, Iteration 1, Step 1
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("INSERT INTO " + testSchema + ".step_execution_results " +
                            "(id, execution_id, claim_generation, data_iteration_index, step_index, step_name, action, status) " +
                            "VALUES ('step-g1-i1-s1', 'exec-v14-m', 1, 1, 1, 'Step 1 Gen 1', 'CLICK', 'PASSED')");
                }

                // Gen 2, Iteration 1, Step 1 (different generation)
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("INSERT INTO " + testSchema + ".step_execution_results " +
                            "(id, execution_id, claim_generation, data_iteration_index, step_index, step_name, action, status) " +
                            "VALUES ('step-g2-i1-s1', 'exec-v14-m', 2, 1, 1, 'Step 1 Gen 2', 'CLICK', 'PASSED')");
                }

                // Gen 2, Iteration 2, Step 1 (different iteration)
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("INSERT INTO " + testSchema + ".step_execution_results " +
                            "(id, execution_id, claim_generation, data_iteration_index, step_index, step_name, action, status) " +
                            "VALUES ('step-g2-i2-s1', 'exec-v14-m', 2, 2, 1, 'Step 1 Gen 2 Iter 2', 'CLICK', 'PASSED')");
                }

                // Verify 3 distinct rows exist
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT count(*) FROM " + testSchema + ".step_execution_results WHERE execution_id = 'exec-v14-m'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(3);
                }
            } finally {
                try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                    stmt.execute("SET session_replication_role = 'origin'");
                } catch (Exception ignored) {
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    private String computeSha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream is = Files.newInputStream(file)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) {
                digest.update(buf, 0, n);
            }
        }
        byte[] hash = digest.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
