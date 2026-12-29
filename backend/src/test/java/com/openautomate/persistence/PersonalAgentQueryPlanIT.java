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

class PersonalAgentQueryPlanIT {

    @Test
    void personalAgentPollIndex_isDefinedAndSelectedOnRepresentativeDataset() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon not available for Testcontainers PostgreSQL verification");

        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();

            Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();

            try (Connection conn = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 Statement st = conn.createStatement()) {
                st.execute("""
                    INSERT INTO users (id, email, full_name, password_hash)
                    VALUES ('00000000-0000-0000-0000-000000000001', 'u1@example.com', 'User 1', 'hash')
                """);
                st.execute("""
                    INSERT INTO projects (id, name, path, owner_id)
                    VALUES ('proj-1', 'Project 1', '/tmp/proj-1', '00000000-0000-0000-0000-000000000001')
                """);
                st.execute("""
                    INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, start_time, duration_ms, total_steps, execution_target)
                    SELECT 'exec-' || g, 'proj-1', 'tc-1', 'Test', 'QUEUED', clock_timestamp(), 0, 1, 'DISTRIBUTED_GRID'
                    FROM generate_series(1, 500) AS g
                """);
                st.execute("""
                    INSERT INTO execution_dispatch_queue (queue_id, execution_id, project_id, target_scope, status)
                    SELECT 'q-' || g, 'exec-' || g, 'proj-1', 'SHARED_GRID', 'QUEUED'
                    FROM generate_series(1, 500) AS g
                """);
                st.execute("""
                    INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, start_time, duration_ms, total_steps, execution_target)
                    VALUES ('exec-pa-1', 'proj-1', 'tc-1', 'PA Test', 'QUEUED', clock_timestamp(), 0, 1, 'PERSONAL_AGENT')
                """);
                st.execute("""
                    INSERT INTO execution_dispatch_queue (queue_id, execution_id, project_id, target_scope, target_owner_user_id, target_worker_id, status)
                    VALUES ('q-pa-1', 'exec-pa-1', 'proj-1', 'PERSONAL_AGENT', '00000000-0000-0000-0000-000000000001', 'agent-1', 'QUEUED')
                """);
                st.execute("ANALYZE execution_dispatch_queue");

                StringBuilder plan = new StringBuilder();
                try (ResultSet rs = st.executeQuery("""
                    EXPLAIN SELECT queue_id FROM execution_dispatch_queue
                    WHERE status = 'QUEUED' AND target_scope = 'PERSONAL_AGENT'
                      AND target_owner_user_id = '00000000-0000-0000-0000-000000000001'
                    ORDER BY priority ASC, next_visible_at ASC LIMIT 1
                """)) {
                    while (rs.next()) {
                        plan.append(rs.getString(1)).append('\n');
                    }
                }
                assertTrue(plan.toString().contains("idx_dispatch_queue_personal_poll"),
                        "Expected idx_dispatch_queue_personal_poll in plan:\n" + plan);
            }
        }
    }
}
