package com.openautomate.persistence;

import com.openautomate.repository.UserJpaRepository;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies that the consolidated baseline migration V1 executes successfully
 * against an isolated test database and satisfies Hibernate validation.
 */
@SpringBootTest
@ActiveProfiles("test")
class DevDatabaseMigrationVerificationTest {

    private static final Set<String> DEFAULT_ALLOWED_TEST_DBS = Set.of(
            "openautomate_test",
            "openautomate_p03_test",
            "openautomate_phase1_test"
    );
    private static final Pattern ISOLATED_TEST_DB_PATTERN = Pattern.compile("^openautomate_[a-z0-9_]+_test$");

    @Value("${openautomate.test.allowed-migration-db:}")
    private String configuredAllowedDb;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserJpaRepository userRepository;

    static void validateIsolatedTestDatabaseName(String currentDb, String configuredAllowedDb) {
        if (currentDb == null || currentDb.isBlank()) {
            throw new IllegalStateException("Refusing migration test: current_database() is null or blank");
        }
        String normalized = currentDb.trim();
        if (!normalized.endsWith("_test")) {
            throw new IllegalStateException(
                    "Refusing migration test against non-test database '" + normalized + "'. Must end with '_test'.");
        }
        if (DEFAULT_ALLOWED_TEST_DBS.contains(normalized) || ISOLATED_TEST_DB_PATTERN.matcher(normalized).matches()) {
            return;
        }
        if (configuredAllowedDb != null && !configuredAllowedDb.isBlank()) {
            String configured = configuredAllowedDb.trim();
            if (!configured.endsWith("_test")) {
                throw new IllegalStateException(
                        "Refusing unsafe configured allowed-migration-db '" + configured + "'. Must end with '_test'.");
            }
            if (normalized.equals(configured)) {
                return;
            }
        }
        throw new IllegalStateException(
                "Refusing migration test against unrecognized database '" + normalized + "'.");
    }

    @Test
    void shouldAllowLegitimateIsolatedTestDatabasesAndRejectUnsafeDatabases() {
        validateIsolatedTestDatabaseName("openautomate_test", "");
        validateIsolatedTestDatabaseName("openautomate_p03_test", "");
        validateIsolatedTestDatabaseName("openautomate_phase1_test", "");
        validateIsolatedTestDatabaseName("openautomate_audit_test", "");
        validateIsolatedTestDatabaseName("openautomate_closure_test", "");
        validateIsolatedTestDatabaseName("custom_ci_test", "custom_ci_test");

        for (String unsafe : List.of("openautomate", "openautomate_p03", "postgres", "production_db", "", "   ")) {
            assertThatThrownBy(() -> validateIsolatedTestDatabaseName(unsafe, ""))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> validateIsolatedTestDatabaseName(null, ""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> validateIsolatedTestDatabaseName("openautomate", "openautomate"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> validateIsolatedTestDatabaseName("other_custom_test", "custom_ci_test"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldSuccessfullyMigrateAndValidateDevDatabase() {
        // Enforce strict isolation: guarantee that test environment never points to application or production DB
        String currentDb = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        String allowedOverride = (configuredAllowedDb != null && !configuredAllowedDb.isBlank())
                ? configuredAllowedDb
                : System.getenv().getOrDefault("OPENAUTOMATE_TEST_ALLOWED_DB", "");
        validateIsolatedTestDatabaseName(currentDb, allowedOverride);

        MigrationInfo current = flyway.info().current();
        assertThat(current).isNotNull();
        assertThat(current.getVersion().getVersion()).isEqualTo("1");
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

        // Verify that uq_invocation_exec_seq constraint exists on step_execution_results
        List<String> constraints = jdbcTemplate.query(
                "SELECT constraint_name FROM information_schema.table_constraints " +
                        "WHERE table_schema = 'public' AND table_name = 'step_execution_results' AND constraint_name = 'uq_invocation_exec_seq'",
                (rs, rowNum) -> rs.getString("constraint_name")
        );
        assertThat(constraints).contains("uq_invocation_exec_seq");

        // Verify that admin bootstrap initialized or has at least one user
        assertThat(userRepository.count()).isGreaterThanOrEqualTo(1);
    }
}
