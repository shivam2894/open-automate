package com.openautomate.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Milestone 10 Phase 10A: Flyway V12 Migration Validation & Drift Detection
 * Test Suite.
 * Enforces the 7 Enumerated Migration Acceptance Tests under the fail-fast DDL
 * policy.
 */
@SpringBootTest
@ActiveProfiles("test")
class V12MigrationValidationTest {

    @Autowired
    private DataSource dataSource;

    private static final Map<String, String> EXPECTED_V1_V11_HASHES = Map.ofEntries(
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
                    "0fc1c4feb5ed010a43d497dd9326be3e886371aa684e0d4180e694daec9cf7fd"));

    private static final Map<String, Long> EXPECTED_V1_V11_LENGTHS = Map.ofEntries(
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
            Map.entry("V11__security_audit_lower_user_email_index.sql", 259L));

    @Test
    @DisplayName("Test 1: Clean Baseline Migration applies V12 onto clean V1-V11 baseline without errors")
    void test1_cleanBaselineMigration() throws Exception {
        String testSchema = "v12_clean_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("12")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isEqualTo(12);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("12");
            assertThat(current.getDescription()).isEqualTo("milestone 10 clustered coordination");
            assertThat(current.getState().isApplied()).isTrue();
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 2: Schema Structure & Nullability Verification verifies catalog definitions")
    void test2_schemaStructureAndNullability() throws Exception {
        String testSchema = "v12_schema_struct_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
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

            try (Connection conn = dataSource.getConnection()) {
                // 1. Verify cluster_nodes primary key
                String pkSql = """
                        SELECT kcu.column_name
                        FROM information_schema.table_constraints tc
                        JOIN information_schema.key_column_usage kcu
                          ON tc.constraint_name = kcu.constraint_name AND tc.table_schema = kcu.table_schema
                        WHERE tc.constraint_type = 'PRIMARY KEY'
                          AND tc.table_schema = ?
                          AND tc.table_name = 'cluster_nodes'
                        ORDER BY kcu.ordinal_position
                        """;
                List<String> pkColumns = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement(pkSql)) {
                    ps.setString(1, testSchema);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            pkColumns.add(rs.getString("column_name"));
                        }
                    }
                }
                assertThat(pkColumns).containsExactly("node_id", "incarnation_id");

                // 2. Verify cluster_nodes columns & nullability
                Map<String, String[]> clusterNodeCols = getColumns(conn, testSchema, "cluster_nodes");
                assertThat(clusterNodeCols).containsKey("status");
                assertThat(clusterNodeCols.get("status")[0]).isEqualTo("character varying");
                assertThat(clusterNodeCols.get("status")[1]).isEqualTo("NO"); // NOT NULL

                // 3. Verify suite_executions added columns & nullability
                Map<String, String[]> suiteExecCols = getColumns(conn, testSchema, "suite_executions");
                assertThat(suiteExecCols).containsKey("claimed_by_worker");
                assertThat(suiteExecCols.get("claimed_by_worker")[0]).isEqualTo("character varying");
                assertThat(suiteExecCols.get("claimed_by_worker")[1]).isEqualTo("YES"); // NULL

                assertThat(suiteExecCols).containsKey("claim_expires_at");
                assertThat(suiteExecCols.get("claim_expires_at")[0]).isEqualTo("timestamp with time zone");
                assertThat(suiteExecCols.get("claim_expires_at")[1]).isEqualTo("YES"); // NULL

                assertThat(suiteExecCols).containsKey("claim_generation");
                assertThat(suiteExecCols.get("claim_generation")[0]).isEqualTo("bigint");
                assertThat(suiteExecCols.get("claim_generation")[1]).isEqualTo("NO"); // NOT NULL

                assertThat(suiteExecCols).containsKey("last_heartbeat_at");
                assertThat(suiteExecCols.get("last_heartbeat_at")[0]).isEqualTo("timestamp with time zone");
                assertThat(suiteExecCols.get("last_heartbeat_at")[1]).isEqualTo("YES"); // NULL

                // 4. Verify partial index predicate on idx_suite_executions_active_lease
                String idxSql = """
                        SELECT pg_get_expr(i.indpred, i.indrelid) AS predicate
                        FROM pg_index i
                        JOIN pg_class c ON c.oid = i.indexrelid
                        JOIN pg_namespace n ON n.oid = c.relnamespace
                        WHERE n.nspname = ? AND c.relname = 'idx_suite_executions_active_lease'
                        """;
                String indexPredicate = null;
                try (PreparedStatement ps = conn.prepareStatement(idxSql)) {
                    ps.setString(1, testSchema);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            indexPredicate = rs.getString("predicate");
                        }
                    }
                }
                assertThat(indexPredicate).isNotNull();
                assertThat(indexPredicate).contains("RUNNING");
                assertThat(indexPredicate).contains("CANCEL_PENDING");
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Schema Drift Table Detection aborts migration on conflicting cluster_nodes table (42P07)")
    void test3_schemaDriftTableDetection() throws Exception {
        String testSchema = "v12_drift_tbl_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // Apply V1-V11 first
            Flyway flywayV11 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("11")
                    .load();
            flywayV11.migrate();

            // Inject conflicting cluster_nodes table
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE " + testSchema + ".cluster_nodes (legacy_id INTEGER PRIMARY KEY)");
            }

            // Attempt to apply V12
            Flyway flywayV12 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("12")
                    .load();

            assertThatThrownBy(flywayV12::migrate)
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("42P07")
                    .hasMessageContaining("cluster_nodes");

            // Verify Flyway baseline remains at V11 without partial schema modification
            MigrationInfo current = flywayV12.info().current();
            assertThat(current.getVersion().getVersion()).isEqualTo("11");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 4: Schema Drift Column Detection aborts migration on conflicting claimed_by_worker column (42701)")
    void test4_schemaDriftColumnDetection() throws Exception {
        String testSchema = "v12_drift_col_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // Apply V1-V11 first
            Flyway flywayV11 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("11")
                    .load();
            flywayV11.migrate();

            // Inject conflicting column with wrong type (VARCHAR(32))
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute(
                        "ALTER TABLE " + testSchema + ".suite_executions ADD COLUMN claimed_by_worker VARCHAR(32)");
            }

            // Attempt to apply V12
            Flyway flywayV12 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("12")
                    .load();

            assertThatThrownBy(flywayV12::migrate)
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("42701")
                    .hasMessageContaining("claimed_by_worker");

            // Verify Flyway baseline remains at V11
            MigrationInfo current = flywayV12.info().current();
            assertThat(current.getVersion().getVersion()).isEqualTo("11");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 5: Schema Drift Index Detection aborts migration on conflicting index (42P07)")
    void test5_schemaDriftIndexDetection() throws Exception {
        String testSchema = "v12_drift_idx_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            // Apply V1-V11 first
            Flyway flywayV11 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("11")
                    .load();
            flywayV11.migrate();

            // Inject conflicting index with incompatible definition
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE INDEX idx_suite_executions_active_lease ON " + testSchema
                        + ".suite_executions (status)");
            }

            // Attempt to apply V12
            Flyway flywayV12 = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration_historical_v1_v16")
                    .target("12")
                    .load();

            assertThatThrownBy(flywayV12::migrate)
                    .isInstanceOf(FlywayException.class)
                    .hasMessageContaining("42P07")
                    .hasMessageContaining("idx_suite_executions_active_lease");

            // Verify Flyway baseline remains at V11
            MigrationInfo current = flywayV12.info().current();
            assertThat(current.getVersion().getVersion()).isEqualTo("11");
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 6: Historical Migration Immutability verifies V1 through V11 checksums and lengths")
    void test6_historicalMigrationImmutability() throws Exception {
        Path migrationDir = Paths.get("src/main/resources/db/migration_historical_v1_v16");
        if (!Files.exists(migrationDir)) {
            migrationDir = Paths.get("backend/src/main/resources/db/migration_historical_v1_v16");
        }
        assertThat(migrationDir).exists();

        for (Map.Entry<String, String> entry : EXPECTED_V1_V11_HASHES.entrySet()) {
            String filename = entry.getKey();
            String expectedHash = entry.getValue();
            Long expectedLength = EXPECTED_V1_V11_LENGTHS.get(filename);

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
    @DisplayName("Test 7: Flyway Schema History Verification verifies V12 recorded in flyway_schema_history")
    void test7_flywaySchemaHistoryVerification() throws Exception {
        String testSchema = "v12_hist_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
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

            String historySql = "SELECT version, description, type, script, checksum, installed_by, execution_time, success "
                    +
                    "FROM " + testSchema + ".flyway_schema_history WHERE version = '12'";

            try (Connection conn = dataSource.getConnection();
                    PreparedStatement ps = conn.prepareStatement(historySql);
                    ResultSet rs = ps.executeQuery()) {

                assertThat(rs.next())
                        .withFailMessage("No entry found for version 12 in flyway_schema_history")
                        .isTrue();

                assertThat(rs.getString("version")).isEqualTo("12");
                assertThat(rs.getString("description")).isEqualTo("milestone 10 clustered coordination");
                assertThat(rs.getString("type")).isEqualTo("SQL");
                assertThat(rs.getString("script")).isEqualTo("V12__milestone_10_clustered_coordination.sql");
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

    private Map<String, String[]> getColumns(Connection conn, String schema, String table) throws Exception {
        String sql = "SELECT column_name, data_type, is_nullable FROM information_schema.columns WHERE table_schema = ? AND table_name = ?";
        Map<String, String[]> map = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("column_name"), new String[] {
                            rs.getString("data_type"),
                            rs.getString("is_nullable")
                    });
                }
            }
        }
        return map;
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