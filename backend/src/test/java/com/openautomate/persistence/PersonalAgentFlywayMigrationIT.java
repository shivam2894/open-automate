package com.openautomate.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class PersonalAgentFlywayMigrationIT {

    @Test
    void v4AndV5Migrations_preserveHistoricalRowsAndRecoverInvalidConcurrentIndex() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon not available for Testcontainers PostgreSQL verification");

        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();

            Flyway upToV3 = Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .target("3")
                    .load();
            upToV3.migrate();

            try (Connection conn = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 Statement st = conn.createStatement()) {
                st.execute("""
                    INSERT INTO users (id, email, full_name, password_hash)
                    VALUES ('00000000-0000-0000-0000-000000000001', 'hist@example.com', 'Hist User', 'hash')
                """);
                st.execute("""
                    INSERT INTO projects (id, name, path, owner_id)
                    VALUES ('proj-hist', 'Hist Project', '/tmp/proj-hist', '00000000-0000-0000-0000-000000000001')
                """);
                st.execute("""
                    INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, start_time, duration_ms, total_steps)
                    VALUES ('exec-hist-1', 'proj-hist', 'tc-1', 'Historical Test', 'PASSED', clock_timestamp(), 100, 1)
                """);
            }

            Flyway fullFlyway = Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .load();
            fullFlyway.migrate();

            try (Connection conn = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 Statement st = conn.createStatement()) {
                try (ResultSet rs = st.executeQuery(
                        "SELECT execution_target FROM executions WHERE id = 'exec-hist-1'")) {
                    assertTrue(rs.next());
                    assertNull(rs.getString("execution_target"));
                }

                try (ResultSet rs = st.executeQuery("""
                    SELECT c.relname, i.indisvalid, i.indisready
                    FROM pg_index i
                    JOIN pg_class c ON c.oid = i.indexrelid
                    WHERE c.relname IN ('idx_dispatch_queue_personal_poll', 'idx_executions_target_owner')
                    ORDER BY c.relname
                """)) {
                    int count = 0;
                    while (rs.next()) {
                        count++;
                        assertTrue(rs.getBoolean("indisvalid"));
                        assertTrue(rs.getBoolean("indisready"));
                    }
                    assertEquals(2, count);
                }

                // Simulate invalid index recovery
                st.execute("DROP INDEX CONCURRENTLY IF EXISTS idx_dispatch_queue_personal_poll");
                fullFlyway.repair();
                fullFlyway.migrate();
            }
        }
    }
}
