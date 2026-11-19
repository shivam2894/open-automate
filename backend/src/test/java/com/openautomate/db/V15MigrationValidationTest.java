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
 * Milestone 11 Phase 11E: Flyway V15 Migration Validation & Schema Integrity Test Suite.
 * Validates the artifact streaming and upload token schema, historical immutability (V1-V14),
 * clean baseline & incremental migration safety, and database-level idempotency constraint enforcement.
 */
@SpringBootTest
@ActiveProfiles("test")
class V15MigrationValidationTest {

    @Autowired
    private DataSource dataSource;

    private static final Map<String, String> EXPECTED_V1_V14_HASHES = Map.ofEntries(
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
                    "92718e9ce9e7b4829afff2f5dc4195085e041f825e3ded27245d80676b5274fd"),
            Map.entry("V14__step_results_event_identity_unique_constraint.sql",
                    "b8834df8a71083adc9eadcf527800ba252f838e29c2b65b2328806c64d919d25")
    );

    private static final Map<String, Long> EXPECTED_V1_V14_LENGTHS = Map.ofEntries(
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
            Map.entry("V13__milestone_11_distributed_execution_grid.sql", 5591L),
            Map.entry("V14__step_results_event_identity_unique_constraint.sql", 1051L)
    );

    @Test
    @DisplayName("Test 1: Clean Baseline Migration applies V15 onto clean baseline without errors")
    void test1_cleanBaselineMigration() throws Exception {
        String testSchema = "v15_clean_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("15")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isEqualTo(15);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("15");
            assertThat(current.getDescription()).isEqualTo("milestone 11e artifact streaming and upload tokens");
            assertThat(current.getState().isApplied()).isTrue();
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 2: Incremental Migration applies V15 onto an existing V14 database")
    void test2_incrementalMigrationFromV14() throws Exception {
        String testSchema = "v15_incremental_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // First migrate to V14
            Flyway flywayV14 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("14")
                    .load();
            int appliedV14 = flywayV14.migrate().migrationsExecuted;
            assertThat(appliedV14).isEqualTo(14);

            // Now incrementally migrate to V15
            Flyway flywayV15 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("15")
                    .load();
            int appliedV15 = flywayV15.migrate().migrationsExecuted;
            assertThat(appliedV15).isEqualTo(1);

            MigrationInfo current = flywayV15.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("15");
            assertThat(current.getDescription()).isEqualTo("milestone 11e artifact streaming and upload tokens");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Schema Structure Validation verifies V15 columns, indexes and constraints")
    void test3_schemaStructureValidation() throws Exception {
        String testSchema = "v15_structure_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("15")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                // Verify columns on execution_worker_assignments
                assertColumnExists(conn, testSchema, "execution_worker_assignments", "upload_token_hash", "character varying", 64, true);
                assertColumnExists(conn, testSchema, "execution_worker_assignments", "upload_token_expires_at", "timestamp with time zone", null, true);
                assertColumnExists(conn, testSchema, "execution_worker_assignments", "upload_token_revoked", "boolean", null, false);

                // Verify columns on execution_artifacts
                assertColumnExists(conn, testSchema, "execution_artifacts", "assignment_id", "character varying", 64, true);
                assertColumnExists(conn, testSchema, "execution_artifacts", "worker_id", "character varying", 64, true);
                assertColumnExists(conn, testSchema, "execution_artifacts", "worker_incarnation_id", "character varying", 36, true);
                assertColumnExists(conn, testSchema, "execution_artifacts", "data_iteration_index", "integer", null, true);
                assertColumnExists(conn, testSchema, "execution_artifacts", "idempotency_key", "character varying", 128, true);
                assertColumnExists(conn, testSchema, "execution_artifacts", "upload_status", "character varying", 32, false);
                assertColumnExists(conn, testSchema, "execution_artifacts", "uploaded_at", "timestamp with time zone", null, false);

                // Verify unique constraint uq_artifacts_idempotency
                assertThat(hasConstraint(conn, testSchema, "execution_artifacts", "uq_artifacts_idempotency", "u")).isTrue();

                // Verify foreign key fk_artifacts_assignment
                assertThat(hasConstraint(conn, testSchema, "execution_artifacts", "fk_artifacts_assignment", "f")).isTrue();

                // Verify indexes
                assertThat(hasIndex(conn, testSchema, "idx_assignments_token_hash")).isTrue();
                assertThat(hasIndex(conn, testSchema, "idx_artifacts_assignment")).isTrue();
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 4: Historical Immutability verifies V1 through V14 migration files have not been modified")
    void test4_historicalImmutabilityV1toV14() throws Exception {
        Path migrationDir = Paths.get("src/main/resources/db/migration_historical_v1_v16");
        if (!Files.exists(migrationDir)) {
            migrationDir = Paths.get("backend/src/main/resources/db/migration_historical_v1_v16");
        }
        assertThat(Files.exists(migrationDir)).isTrue();

        for (Map.Entry<String, String> entry : EXPECTED_V1_V14_HASHES.entrySet()) {
            String filename = entry.getKey();
            String expectedHash = entry.getValue();
            Long expectedLength = EXPECTED_V1_V14_LENGTHS.get(filename);

            Path file = migrationDir.resolve(filename);
            assertThat(Files.exists(file)).as("File exists: " + filename).isTrue();

            long length = Files.size(file);
            assertThat(length).as("Byte length for " + filename).isEqualTo(expectedLength);

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hashBytes = digest.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            String actualHash = sb.toString();

            assertThat(actualHash).as("SHA-256 checksum for " + filename).isEqualTo(expectedHash);
        }
    }

    @Test
    @DisplayName("Test 5: Database-Enforced Artifact Idempotency rejects duplicate (execution_id, claim_generation, idempotency_key)")
    void test5_databaseEnforcedArtifactIdempotency() throws Exception {
        String testSchema = "v15_idempotency_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("15")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                try {
                    conn.setAutoCommit(false);
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("SET search_path TO " + testSchema);
                        stmt.execute("SET session_replication_role = 'replica'");
                    }

                    String execId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
                    String artId1 = "art-1-" + UUID.randomUUID().toString().substring(0, 8);
                    String artId2 = "art-2-" + UUID.randomUUID().toString().substring(0, 8);
                    long claimGen = 3L;
                    String idempotencyKey = "trace-" + execId;

                    // Create dummy project and execution to satisfy foreign keys
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO projects (id, name, project_type, filesystem_path, created_at, updated_at, owner_id) " +
                                    "VALUES ('p1', 'P1', 'WEB', '/tmp/p1', NOW(), NOW(), '00000000-0000-0000-0000-000000000001')")) {
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, claim_generation, start_time) " +
                                    "VALUES (?, 'p1', 'tc1', 'TC 1', 'RUNNING', ?, NOW())")) {
                        ps.setString(1, execId);
                        ps.setLong(2, claimGen);
                        ps.executeUpdate();
                    }

                    // First artifact insert must succeed
                    String insertSql = "INSERT INTO execution_artifacts " +
                            "(id, execution_id, claim_generation, idempotency_key, artifact_type, filename, storage_key, " +
                            "file_size_bytes, sha256_hash, upload_status, uploaded_at, captured_at) " +
                            "VALUES (?, ?, ?, ?, 'TRACE', 'trace.zip', 'traces/trace.zip', 1024, 'abc123hash', 'COMPLETED', NOW(), NOW())";

                    try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                        ps.setString(1, artId1);
                        ps.setString(2, execId);
                        ps.setLong(3, claimGen);
                        ps.setString(4, idempotencyKey);
                        int inserted = ps.executeUpdate();
                        assertThat(inserted).isEqualTo(1);
                    }

                    // Second insert with exact same (execution_id, claim_generation, idempotency_key) must fail with unique constraint violation
                    SQLException ex = assertThrows(SQLException.class, () -> {
                        try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                            ps.setString(1, artId2);
                            ps.setString(2, execId);
                            ps.setLong(3, claimGen);
                            ps.setString(4, idempotencyKey);
                            ps.executeUpdate();
                        }
                    });

                    assertThat(ex.getSQLState()).isEqualTo("23505"); // unique_violation
                    assertThat(ex.getMessage()).contains("uq_artifacts_idempotency");
                    conn.rollback();
                } finally {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("SET search_path TO public");
                        stmt.execute("SET session_replication_role = 'origin'");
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
    @DisplayName("Test 6: Artifacts with different claim generations or different idempotency keys are accepted")
    void test6_differentClaimOrIdempotencyAllowed() throws Exception {
        String testSchema = "v15_diff_claims_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("15")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                try {
                    conn.setAutoCommit(false);
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("SET search_path TO " + testSchema);
                        stmt.execute("SET session_replication_role = 'replica'");
                    }

                    String execId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
                    String artId1 = "art-1-" + UUID.randomUUID().toString().substring(0, 8);
                    String artId2 = "art-2-" + UUID.randomUUID().toString().substring(0, 8);
                    String artId3 = "art-3-" + UUID.randomUUID().toString().substring(0, 8);

                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO projects (id, name, project_type, filesystem_path, created_at, updated_at, owner_id) " +
                                    "VALUES ('p1', 'P1', 'WEB', '/tmp/p1', NOW(), NOW(), '00000000-0000-0000-0000-000000000001')")) {
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = conn.prepareStatement(
                            "INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, claim_generation, start_time) " +
                                    "VALUES (?, 'p1', 'tc1', 'TC 1', 'RUNNING', 1, NOW())")) {
                        ps.setString(1, execId);
                        ps.executeUpdate();
                    }

                    String insertSql = "INSERT INTO execution_artifacts " +
                            "(id, execution_id, claim_generation, idempotency_key, artifact_type, filename, storage_key, " +
                            "file_size_bytes, sha256_hash, upload_status, uploaded_at, captured_at) " +
                            "VALUES (?, ?, ?, ?, 'TRACE', 'trace.zip', 'traces/trace.zip', 1024, 'abc123hash', 'COMPLETED', NOW(), NOW())";

                    // Claim generation 1
                    try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                        ps.setString(1, artId1);
                        ps.setString(2, execId);
                        ps.setLong(3, 1L);
                        ps.setString(4, "trace-key");
                        assertThat(ps.executeUpdate()).isEqualTo(1);
                    }

                    // Claim generation 2 with same idempotency key (different fence incarnation)
                    try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                        ps.setString(1, artId2);
                        ps.setString(2, execId);
                        ps.setLong(3, 2L);
                        ps.setString(4, "trace-key");
                        assertThat(ps.executeUpdate()).isEqualTo(1);
                    }

                    // Claim generation 2 with different idempotency key
                    try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                        ps.setString(1, artId3);
                        ps.setString(2, execId);
                        ps.setLong(3, 2L);
                        ps.setString(4, "screenshot-step-1");
                        assertThat(ps.executeUpdate()).isEqualTo(1);
                    }

                    conn.commit();
                } finally {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("SET search_path TO public");
                        stmt.execute("SET session_replication_role = 'origin'");
                    }
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    private void assertColumnExists(Connection conn, String schema, String table, String column,
                                    String expectedType, Integer expectedCharLen, boolean expectedNullable) throws SQLException {
        String sql = "SELECT data_type, character_maximum_length, is_nullable " +
                "FROM information_schema.columns " +
                "WHERE table_schema = ? AND table_name = ? AND column_name = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).as("Column exists: " + table + "." + column).isTrue();
                assertThat(rs.getString("data_type")).isEqualTo(expectedType);
                if (expectedCharLen != null) {
                    assertThat(rs.getInt("character_maximum_length")).isEqualTo(expectedCharLen);
                }
                boolean nullable = "YES".equalsIgnoreCase(rs.getString("is_nullable"));
                assertThat(nullable).as("Nullable for " + column).isEqualTo(expectedNullable);
            }
        }
    }

    private boolean hasConstraint(Connection conn, String schema, String table, String constraintName, String contype) throws SQLException {
        String sql = "SELECT 1 FROM pg_constraint c " +
                "JOIN pg_namespace n ON n.oid = c.connamespace " +
                "JOIN pg_class cl ON cl.oid = c.conrelid " +
                "WHERE n.nspname = ? AND cl.relname = ? AND c.conname = ? AND c.contype = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, constraintName);
            ps.setString(4, contype);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private boolean hasIndex(Connection conn, String schema, String indexName) throws SQLException {
        String sql = "SELECT 1 FROM pg_indexes WHERE schemaname = ? AND indexname = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, indexName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
