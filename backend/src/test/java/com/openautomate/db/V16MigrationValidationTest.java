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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Milestone 11 Phase 11F: Flyway V16 Migration Validation & Schema Integrity Test Suite.
 * Validates the recovery and resilience indexes schema, historical immutability (V1-V15),
 * and clean baseline & incremental migration safety on PostgreSQL 18.
 */
@SpringBootTest
@ActiveProfiles("test")
class V16MigrationValidationTest {

    @Autowired
    private DataSource dataSource;

    private static final Map<String, String> EXPECTED_V1_V15_HASHES = Map.ofEntries(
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
                    "b8834df8a71083adc9eadcf527800ba252f838e29c2b65b2328806c64d919d25"),
            Map.entry("V15__milestone_11e_artifact_streaming_and_upload_tokens.sql",
                    "3712d49c9d6cec11930e17939a1cf54ea70187e395b8b2b9ebd15ae7050c272b")
    );

    private static final Map<String, Long> EXPECTED_V1_V15_LENGTHS = Map.ofEntries(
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
            Map.entry("V14__step_results_event_identity_unique_constraint.sql", 1051L),
            Map.entry("V15__milestone_11e_artifact_streaming_and_upload_tokens.sql", 2751L)
    );

    @Test
    @DisplayName("Test 1: Verify Immutability of Historical Migrations (V1 through V15)")
    void test1_historicalMigrationsImmutability() throws Exception {
        Path migrationsDir = Paths.get("src/main/resources/db/migration_historical_v1_v16");
        if (!Files.exists(migrationsDir)) {
            migrationsDir = Paths.get("backend/src/main/resources/db/migration_historical_v1_v16");
        }
        assertThat(Files.exists(migrationsDir))
                .withFailMessage("Migrations directory must exist at %s", migrationsDir)
                .isTrue();

        for (Map.Entry<String, String> entry : EXPECTED_V1_V15_HASHES.entrySet()) {
            String filename = entry.getKey();
            String expectedHash = entry.getValue();
            Path filePath = migrationsDir.resolve(filename);

            assertThat(Files.exists(filePath))
                    .withFailMessage("Historical migration file %s must exist", filename)
                    .isTrue();

            long expectedLength = EXPECTED_V1_V15_LENGTHS.get(filename);
            long actualLength = Files.size(filePath);
            assertThat(actualLength)
                    .withFailMessage("File length changed for %s: expected %d bytes, got %d",
                            filename, expectedLength, actualLength)
                    .isEqualTo(expectedLength);

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(filePath)) {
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

            assertThat(actualHash)
                    .withFailMessage("Historical migration %s has been modified! Expected SHA-256 %s, got %s",
                            filename, expectedHash, actualHash)
                    .isEqualTo(expectedHash);
        }
    }

    @Test
    @DisplayName("Test 2: Clean Baseline Migration — Applies V1 through V16 on empty schema")
    void test2_cleanBaselineMigration() throws SQLException {
        String testSchema = "v16_clean_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);

            try {
                Flyway flyway = Flyway.configure()
                        .dataSource(dataSource)
                        .schemas(testSchema)
                        .locations("classpath:db/migration_historical_v1_v16")
                        .load();

                flyway.migrate();

                MigrationInfo current = flyway.info().current();
                assertThat(current).isNotNull();
                assertThat(current.getVersion().getVersion()).isEqualTo("16");
                assertThat(current.getDescription()).isEqualTo("milestone 11f recovery and resilience indexes");
                assertThat(current.getState().isApplied()).isTrue();
            } finally {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 3: Incremental Migration — Upgrades existing V15 schema to V16")
    void test3_incrementalMigrationFromV15() throws SQLException {
        String testSchema = "v16_incremental_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);

            try {
                // 1. Migrate up to V15
                Flyway flywayV15 = Flyway.configure()
                        .dataSource(dataSource)
                        .schemas(testSchema)
                        .locations("classpath:db/migration_historical_v1_v16")
                        .target("15")
                        .load();

                flywayV15.migrate();

                MigrationInfo info15 = flywayV15.info().current();
                assertThat(info15).isNotNull();
                assertThat(info15.getVersion().getVersion()).isEqualTo("15");

                // 2. Incremental migration to V16
                Flyway flywayV16 = Flyway.configure()
                        .dataSource(dataSource)
                        .schemas(testSchema)
                        .locations("classpath:db/migration_historical_v1_v16")
                        .load();

                flywayV16.migrate();

                MigrationInfo info16 = flywayV16.info().current();
                assertThat(info16).isNotNull();
                assertThat(info16.getVersion().getVersion()).isEqualTo("16");
                assertThat(info16.getDescription()).isEqualTo("milestone 11f recovery and resilience indexes");
                assertThat(info16.getState().isApplied()).isTrue();
            } finally {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    @Test
    @DisplayName("Test 4: Verify V16 Recovery and Resilience Indexes Exist in PostgreSQL")
    void test4_verifyV16IndexesExist() throws SQLException {
        String testSchema = "v16_indexes_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);

            try {
                Flyway flyway = Flyway.configure()
                        .dataSource(dataSource)
                        .schemas(testSchema)
                        .locations("classpath:db/migration_historical_v1_v16")
                        .load();

                flyway.migrate();

                Set<String> expectedIndexes = Set.of(
                        "idx_dispatch_queue_status_worker",
                        "idx_dispatch_queue_pending_retry",
                        "idx_worker_assignments_exec_status",
                        "idx_worker_assignments_status_heartbeat"
                );

                Set<String> foundIndexes = new HashSet<>();
                try (ResultSet rs = stmt.executeQuery(
                        "SELECT indexname FROM pg_indexes WHERE schemaname = '" + testSchema + "'")) {
                    while (rs.next()) {
                        foundIndexes.add(rs.getString("indexname"));
                    }
                }

                for (String expectedIndex : expectedIndexes) {
                    assertThat(foundIndexes)
                            .withFailMessage("Expected index '%s' must exist in schema '%s'", expectedIndex, testSchema)
                            .contains(expectedIndex);
                }
            } finally {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }
}
