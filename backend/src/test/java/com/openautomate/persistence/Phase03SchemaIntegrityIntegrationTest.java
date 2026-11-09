package com.openautomate.persistence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class Phase03SchemaIntegrityIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final List<String> CANONICAL_TABLES = List.of(
            "users",
            "user_platform_roles",
            "platform_bootstrap_state",
            "dev_admin_transfer_history",
            "projects",
            "project_memberships",
            "project_git_credentials",
            "service_accounts",
            "api_tokens",
            "security_audit_events",
            "suite_executions",
            "suite_test_case_executions",
            "suite_schedules",
            "executions",
            "step_execution_results",
            "step_locator_attempts",
            "datasets",
            "dataset_variable_mappings",
            "dataset_execution_snapshots",
            "execution_artifacts",
            "imported_traces",
            "execution_workers",
            "execution_worker_capabilities",
            "execution_worker_assignments",
            "project_concurrency_quotas",
            "concurrency_reservations",
            "cluster_nodes",
            "scheduler_leases",
            "transactional_outbox",
            "inbox_consumed_events",
            "dlq_archive_records",
            "infrastructure_incidents",
            "worker_session_leases"
    );

    @Test
    @DisplayName("Verify all 33 canonical Phase 03 tables exist in public schema")
    void testAllCanonicalTablesExist() {
        List<String> existingTables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE'",
                String.class
        );

        for (String expectedTable : CANONICAL_TABLES) {
            assertThat(existingTables)
                    .as("Canonical table '%s' must exist in public schema", expectedTable)
                    .contains(expectedTable);
        }
    }

    @Test
    @DisplayName("Verify openautomate_system schema and required routines exist")
    void testSystemSchemaAndRoutinesExist() {
        Integer schemaCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'openautomate_system'",
                Integer.class
        );
        assertThat(schemaCount).isEqualTo(1);

        List<String> routines = jdbcTemplate.queryForList(
                "SELECT routine_name FROM information_schema.routines WHERE routine_schema = 'openautomate_system'",
                String.class
        );

        assertThat(routines).contains(
                "allocate_concurrency_reservation",
                "release_concurrency_reservation",
                "emergency_transfer_dev_admin",
                "serialize_dev_admin_mutations",
                "protect_dlq_original_evidence",
                "prevent_dlq_deletion",
                "prevent_audit_tampering"
        );

        List<String> publicRoutines = jdbcTemplate.queryForList(
                "SELECT routine_name FROM information_schema.routines WHERE routine_schema = 'public'",
                String.class
        );
        assertThat(publicRoutines).contains("check_dev_admin_invariants");
    }

    @Test
    @DisplayName("Verify partial index uk_single_active_dev_admin exists")
    void testPartialUniqueIndexDevAdmin() {
        Integer indexCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE schemaname = 'public' " +
                        "AND tablename = 'user_platform_roles' AND indexname = 'uk_single_active_dev_admin'",
                Integer.class
        );
        assertThat(indexCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Verify check constraints on platform governance and concurrency tables")
    void testCheckConstraints() {
        List<String> constraints = jdbcTemplate.queryForList(
                "SELECT constraint_name FROM information_schema.check_constraints",
                String.class
        );

        assertThat(constraints).contains(
                "ck_platform_bootstrap_singleton",
                "ck_platform_bootstrap_token_status",
                "ck_dev_admin_transfer_type",
                "ck_dev_admin_transfer_initiator",
                "ck_quota_allocation_limit",
                "ck_concurrency_reservations_status",
                "ck_cluster_nodes_status",
                "ck_dlq_archive_records_status",
                "ck_security_audit_client_ip"
        );
    }
}

