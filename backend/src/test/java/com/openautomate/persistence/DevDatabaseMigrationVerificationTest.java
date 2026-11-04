package com.openautomate.persistence;

import com.openautomate.repository.UserJpaRepository;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that the consolidated baseline migration V1 executes successfully
 * against the isolated openautomate_test database and satisfies Hibernate validation.
 */
@SpringBootTest
@ActiveProfiles("test")
class DevDatabaseMigrationVerificationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserJpaRepository userRepository;

    @Test
    void shouldSuccessfullyMigrateAndValidateDevDatabase() {
        // Enforce strict isolation: guarantee that test environment never points to application DB
        String currentDb = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertThat(currentDb).isEqualTo("openautomate_test");

        MigrationInfo current = flyway.info().current();
        assertThat(current).isNotNull();
        assertThat(current.getVersion().getVersion()).isEqualTo("16");
        assertThat(current.getDescription()).isEqualTo("milestone 11f recovery and resilience indexes");
        assertThat(current.getState().isApplied()).isTrue();

        // Verify that all expected tables exist in the public schema
        List<String> tables = jdbcTemplate.query(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' ORDER BY table_name",
                (rs, rowNum) -> rs.getString("table_name")
        );

        assertThat(tables).contains(
                "flyway_schema_history",
                "users",
                "user_platform_roles",
                "projects",
                "project_memberships",
                "project_git_credentials",
                "executions",
                "step_execution_results",
                "step_locator_attempts",
                "suite_executions",
                "suite_test_case_executions",
                "execution_artifacts",
                "security_audit_events",
                "service_accounts",
                "api_tokens",
                "suite_schedules",
                "datasets",
                "dataset_variable_mappings",
                "dataset_execution_snapshots",
                "imported_traces",
                "cluster_nodes",
                "execution_workers",
                "execution_worker_capabilities",
                "execution_dispatch_queue",
                "execution_worker_assignments"
        );

        // Verify that uq_step_results_event_identity constraint exists on step_execution_results
        List<String> constraints = jdbcTemplate.query(
                "SELECT constraint_name FROM information_schema.table_constraints " +
                        "WHERE table_schema = 'public' AND table_name = 'step_execution_results' AND constraint_name = 'uq_step_results_event_identity'",
                (rs, rowNum) -> rs.getString("constraint_name")
        );
        assertThat(constraints).contains("uq_step_results_event_identity");

        // Verify that admin bootstrap initialized or has at least one user
        assertThat(userRepository.count()).isGreaterThanOrEqualTo(1);
    }
}
