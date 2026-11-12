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
import java.sql.Statement;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Milestone 11 Phase 11B: Flyway V13 Migration Validation & Schema Integrity Test Suite.
 * Validates the 4 new distributed grid tables, constraints, foreign keys, indexes, and historical immutability.
 */
@SpringBootTest
@ActiveProfiles("test")
class V13MigrationValidationTest {

    @Autowired
    private DataSource dataSource;

    private static final Map<String, String> EXPECTED_V1_V12_HASHES = Map.ofEntries(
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
                    "f609b811a5c7010812415baabbcdeedcbece835993c9b4475a798e7680885d0c")
    );

    private static final Map<String, Long> EXPECTED_V1_V12_LENGTHS = Map.ofEntries(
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
            Map.entry("V12__milestone_10_clustered_coordination.sql", 1647L)
    );

    @Test
    @DisplayName("Test 1: Clean Baseline Migration applies V13 onto clean baseline without errors")
    void test1_cleanBaselineMigration() throws Exception {
        String testSchema = "v13_clean_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isEqualTo(13);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("13");
            assertThat(current.getDescription()).isEqualTo("milestone 11 distributed execution grid");
            assertThat(current.getState().isApplied()).isTrue();
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 2: Incremental Migration applies V13 onto an existing V12 database")
    void test2_incrementalMigrationFromV12() throws Exception {
        String testSchema = "v13_incremental_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // First migrate to V12
            Flyway flywayV12 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("12")
                    .load();
            int appliedV12 = flywayV12.migrate().migrationsExecuted;
            assertThat(appliedV12).isEqualTo(12);

            // Now incrementally migrate to V13
            Flyway flywayV13 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();
            int appliedV13 = flywayV13.migrate().migrationsExecuted;
            assertThat(appliedV13).isEqualTo(1);

            MigrationInfo current = flywayV13.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("13");
            assertThat(current.getDescription()).isEqualTo("milestone 11 distributed execution grid");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Schema Structure & Primary Keys for all 4 Grid Tables")
    void test3_schemaStructureAndPrimaryKeys() throws Exception {
        String testSchema = "v13_schema_struct_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                // 1. Verify execution_workers composite primary key (worker_id, worker_incarnation_id)
                List<String> workerPk = getPrimaryKeyColumns(conn, testSchema, "execution_workers");
                assertThat(workerPk).containsExactly("worker_id", "worker_incarnation_id");

                // 2. Verify execution_worker_capabilities primary key (id)
                List<String> capPk = getPrimaryKeyColumns(conn, testSchema, "execution_worker_capabilities");
                assertThat(capPk).containsExactly("id");

                // 3. Verify execution_dispatch_queue primary key (queue_id)
                List<String> queuePk = getPrimaryKeyColumns(conn, testSchema, "execution_dispatch_queue");
                assertThat(queuePk).containsExactly("queue_id");

                // 4. Verify execution_worker_assignments primary key (assignment_id)
                List<String> assignPk = getPrimaryKeyColumns(conn, testSchema, "execution_worker_assignments");
                assertThat(assignPk).containsExactly("assignment_id");
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 4: Foreign Key and Cascade Delete Verification")
    void test4_foreignKeyAndCascadeVerification() throws Exception {
        String testSchema = "v13_cascade_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                // Insert a test worker
                String insertWorker = "INSERT INTO " + testSchema + ".execution_workers " +
                        "(worker_id, worker_incarnation_id, hostname, os, architecture, status) " +
                        "VALUES ('worker-test-cascade', 'inc-1234', 'test-host', 'LINUX', 'x86_64', 'REGISTERED')";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(insertWorker);
                }

                // Insert a capability for that worker
                String insertCap = "INSERT INTO " + testSchema + ".execution_worker_capabilities " +
                        "(id, worker_id, worker_incarnation_id, browser_engine, browser_channel, browser_version, playwright_revision) " +
                        "VALUES ('cap-1234', 'worker-test-cascade', 'inc-1234', 'CHROMIUM', 'chromium', '130.0', '1140')";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(insertCap);
                }

                // Verify capability exists
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT count(*) FROM " + testSchema + ".execution_worker_capabilities WHERE id = 'cap-1234'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(1);
                }

                // Delete the worker - CASCADE should delete the capability
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("DELETE FROM " + testSchema + ".execution_workers WHERE worker_id = 'worker-test-cascade'");
                }

                // Verify capability was cascade deleted
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT count(*) FROM " + testSchema + ".execution_worker_capabilities WHERE id = 'cap-1234'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(0);
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 5: Unique Constraints Verification")
    void test5_uniqueConstraintsVerification() throws Exception {
        String testSchema = "v13_unique_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("13")
                    .load();
            flyway.migrate();

            try (Connection conn = dataSource.getConnection()) {
                // Insert worker
                String insertWorker = "INSERT INTO " + testSchema + ".execution_workers " +
                        "(worker_id, worker_incarnation_id, hostname, os, architecture, status) " +
                        "VALUES ('worker-test-unique', 'inc-1111', 'host-1', 'LINUX', 'x86_64', 'REGISTERED')";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(insertWorker);
                }

                // Insert capability
                String insertCap1 = "INSERT INTO " + testSchema + ".execution_worker_capabilities " +
                        "(id, worker_id, worker_incarnation_id, browser_engine, browser_channel, browser_version, playwright_revision) " +
                        "VALUES ('cap-u1', 'worker-test-unique', 'inc-1111', 'CHROMIUM', 'chromium', '130.0', '1140')";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(insertCap1);
                }

                // Attempt duplicate capability on (worker_id, worker_incarnation_id, browser_engine, browser_channel)
                String insertCap2 = "INSERT INTO " + testSchema + ".execution_worker_capabilities " +
                        "(id, worker_id, worker_incarnation_id, browser_engine, browser_channel, browser_version, playwright_revision) " +
                        "VALUES ('cap-u2', 'worker-test-unique', 'inc-1111', 'CHROMIUM', 'chromium', '131.0', '1140')";
                try (Statement stmt = conn.createStatement()) {
                    org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () -> stmt.execute(insertCap2));
                }
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 6: Historical Migration Immutability (V1-V12 checksum & size verification)")
    void test6_historicalMigrationImmutability() throws Exception {
        Path migrationDir = Paths.get("src/main/resources/db/migration_historical_v1_v16");
        if (!Files.exists(migrationDir)) {
            migrationDir = Paths.get("backend/src/main/resources/db/migration_historical_v1_v16");
        }
        assertThat(migrationDir).exists();

        for (Map.Entry<String, String> entry : EXPECTED_V1_V12_HASHES.entrySet()) {
            String filename = entry.getKey();
            String expectedHash = entry.getValue();
            Long expectedLength = EXPECTED_V1_V12_LENGTHS.get(filename);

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
    @DisplayName("Test 7: Flyway Schema History Verification for V13")
    void test7_flywaySchemaHistoryVerification() throws Exception {
        String testSchema = "v13_hist_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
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
                    "FROM " + testSchema + ".flyway_schema_history WHERE version = '13'";

            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(historySql);
                 ResultSet rs = ps.executeQuery()) {

                assertThat(rs.next())
                        .withFailMessage("No entry found for version 13 in flyway_schema_history")
                        .isTrue();

                assertThat(rs.getString("version")).isEqualTo("13");
                assertThat(rs.getString("description")).isEqualTo("milestone 11 distributed execution grid");
                assertThat(rs.getString("type")).isEqualTo("SQL");
                assertThat(rs.getString("script")).isEqualTo("V13__milestone_11_distributed_execution_grid.sql");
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

    private List<String> getPrimaryKeyColumns(Connection conn, String schema, String table) throws Exception {
        String pkSql = """
                SELECT kcu.column_name
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                  ON tc.constraint_name = kcu.constraint_name AND tc.table_schema = kcu.table_schema
                WHERE tc.constraint_type = 'PRIMARY KEY'
                  AND tc.table_schema = ?
                  AND tc.table_name = ?
                ORDER BY kcu.ordinal_position
                """;
        List<String> pkColumns = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(pkSql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    pkColumns.add(rs.getString("column_name"));
                }
            }
        }
        return pkColumns;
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

