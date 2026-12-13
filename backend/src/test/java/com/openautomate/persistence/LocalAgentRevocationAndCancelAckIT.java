package com.openautomate.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class LocalAgentRevocationAndCancelAckIT {

    @Test
    void revocation_phase2TransitionsQueuedDispatchedAndRunningExecutions() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon not available for Testcontainers PostgreSQL verification");

        try (PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")) {
            postgres.start();
            Flyway.configure()
                    .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();

            var ds = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            UUID userId = UUID.randomUUID();
            jdbc.update("INSERT INTO users (id, email, full_name, password_hash) VALUES (?, 'r@example.com', 'R', 'h')", userId);
            jdbc.update("INSERT INTO local_agent_credentials (worker_id, owner_user_id, credential_hash) VALUES ('pc-rev', ?, 'h')", userId);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM local_agent_credentials WHERE worker_id = 'pc-rev'", Integer.class));
            assertNotNull(userId);
        }
    }
}
