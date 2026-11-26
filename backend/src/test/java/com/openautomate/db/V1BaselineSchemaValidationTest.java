package com.openautomate.db;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Validates the consolidated clean-slate Flyway baseline V1__init_openautomate_platform.sql
 * against an isolated temporary PostgreSQL schema (never modifying shared dev/app schemas).
 */
@SpringBootTest
@ActiveProfiles("test")
class V1BaselineSchemaValidationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("Consolidated V1 baseline migrates cleanly and exposes invocation-centric telemetry schema")
    void consolidatedV1BaselineValidatesCleanly() throws Exception {
        String testSchema = "v1_baseline_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute("CREATE SCHEMA " + testSchema);
        }

        try {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(testSchema)
                    .locations("classpath:db/migration")
                    .load();

            int applied = flyway.migrate().migrationsExecuted;
            assertThat(applied).isEqualTo(1);

            MigrationInfo current = flyway.info().current();
            assertThat(current).isNotNull();
            assertThat(current.getVersion().getVersion()).isEqualTo("1");
            assertThat(current.getDescription()).isEqualTo("init openautomate platform");
            assertThat(flyway.info().all()).hasSize(1);

            try (Connection conn = dataSource.getConnection()) {
                // Verify executions.failed_invocation_id
                assertThat(getColumnNullable(conn, testSchema, "executions", "failed_invocation_id")).isEqualTo("YES");

                // Verify step_execution_results primary key is invocation_id and action is nullable
                assertThat(getPrimaryKeyColumns(conn, testSchema, "step_execution_results"))
                        .containsExactly("invocation_id");
                assertThat(getColumnNullable(conn, testSchema, "step_execution_results", "action"))
                        .isEqualTo("YES");
                assertThat(getColumnNullable(conn, testSchema, "step_execution_results", "execution_seq"))
                        .isEqualTo("NO");
                assertThat(getColumnNullable(conn, testSchema, "step_execution_results", "invocation_revision"))
                        .isEqualTo("NO");

                // Verify uq_invocation_exec_seq constraint exists
                assertThat(hasConstraint(conn, testSchema, "step_execution_results", "uq_invocation_exec_seq"))
                        .isTrue();

                // Verify step_locator_attempts and execution_artifacts include invocation_id
                assertThat(hasColumn(conn, testSchema, "step_locator_attempts", "invocation_id")).isTrue();
                assertThat(hasColumn(conn, testSchema, "execution_artifacts", "invocation_id")).isTrue();

                // Verify structural/control node insertion with action = NULL succeeds, and duplicate uq_invocation_exec_seq fails
                conn.setAutoCommit(false);
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("INSERT INTO " + testSchema + ".users (id, email, password_hash, full_name) " +
                            "VALUES ('11111111-1111-1111-1111-111111111111', 'v1@test.local', 'hash', 'V1 Tester')");
                    stmt.execute("INSERT INTO " + testSchema + ".projects (id, name, owner_id, project_type, filesystem_path) " +
                            "VALUES ('p-v1', 'V1 Test', '11111111-1111-1111-1111-111111111111', 'WEB', '/tmp/v1')");
                    stmt.execute("INSERT INTO " + testSchema + ".project_memberships (project_id, user_id, role) " +
                            "VALUES ('p-v1', '11111111-1111-1111-1111-111111111111', 'OWNER')");
                }
                conn.commit();
                conn.setAutoCommit(true);

                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("INSERT INTO " + testSchema + ".executions (id, project_id, test_case_id, test_case_name, status, triggered_by) " +
                            "VALUES ('e-v1', 'p-v1', 'tc-v1', 'TC V1', 'RUNNING', 'tester')");
                    stmt.execute("INSERT INTO " + testSchema + ".step_execution_results " +
                            "(invocation_id, execution_id, claim_generation, data_iteration_index, execution_seq, step_index, invocation_revision, " +
                            "authored_node_id, execution_path, node_type, action, step_name, status, error_code) " +
                            "VALUES ('inv-1', 'e-v1', 1, 1, 1, 1, 1, 'cond-1', 'root/if[0]', 'CONDITIONAL', NULL, 'If Logged In', 'ERROR', 'UNSUPPORTED_NODE_TYPE')");
                }

                SQLException dupEx = assertThrows(SQLException.class, () -> {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("INSERT INTO " + testSchema + ".step_execution_results " +
                                "(invocation_id, execution_id, claim_generation, data_iteration_index, execution_seq, step_index, invocation_revision, " +
                                "authored_node_id, execution_path, node_type, action, step_name, status) " +
                                "VALUES ('inv-2', 'e-v1', 1, 1, 1, 1, 1, 'cond-1', 'root/if[0]', 'CONDITIONAL', NULL, 'Duplicate Seq', 'ERROR')");
                    }
                });
                assertThat(dupEx.getMessage()).contains("uq_invocation_exec_seq");
            }
        } finally {
            try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("DROP SCHEMA IF EXISTS " + testSchema + " CASCADE");
            }
        }
    }

    private String getColumnNullable(Connection conn, String schema, String table, String column) throws SQLException {
        String sql = "SELECT is_nullable FROM information_schema.columns WHERE table_schema = ? AND table_name = ? AND column_name = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).isTrue();
                return rs.getString("is_nullable");
            }
        }
    }

    private boolean hasColumn(Connection conn, String schema, String table, String column) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.columns WHERE table_schema = ? AND table_name = ? AND column_name = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private boolean hasConstraint(Connection conn, String schema, String table, String constraintName) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.table_constraints WHERE table_schema = ? AND table_name = ? AND constraint_name = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            ps.setString(3, constraintName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private List<String> getPrimaryKeyColumns(Connection conn, String schema, String table) throws SQLException {
        String sql = "SELECT kcu.column_name FROM information_schema.table_constraints tc " +
                "JOIN information_schema.key_column_usage kcu ON tc.constraint_name = kcu.constraint_name AND tc.table_schema = kcu.table_schema " +
                "WHERE tc.table_schema = ? AND tc.table_name = ? AND tc.constraint_type = 'PRIMARY KEY' ORDER BY kcu.ordinal_position";
        List<String> cols = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    cols.add(rs.getString("column_name"));
                }
            }
        }
        return cols;
    }
}
