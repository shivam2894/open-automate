package com.openautomate.persistence;

import com.openautomate.OpenAutomateApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Independent verification test ensuring application startup fails fast and clearly
 * when PostgreSQL configuration or connectivity is invalid.
 */
class PostgreSqlConnectivityFailureTest {

    @Test
    @DisplayName("Application startup fails fast when PostgreSQL connectivity is unavailable")
    void shouldFailFastWhenDatabaseConnectivityIsInvalid() {
        SpringApplicationBuilder builder = new SpringApplicationBuilder(OpenAutomateApplication.class);

        assertThatThrownBy(() -> builder.run(
                "--spring.datasource.url=jdbc:postgresql://localhost:59999/nonexistent_db?sslmode=disable",
                "--spring.datasource.username=invalid_user",
                "--spring.datasource.password=invalid_pass",
                "--spring.datasource.hikari.connection-timeout=1000",
                "--spring.datasource.hikari.initialization-fail-timeout=1000",
                "--spring.flyway.connect-retries=0"
        ))
                .isNotNull()
                .satisfies(t -> assertThat(t.getMessage() != null && (
                        t.getMessage().contains("localhost:59999") ||
                        org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(t).contains("59999") ||
                        org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(t).contains("Connection to localhost:59999 refused") ||
                        org.apache.commons.lang3.exception.ExceptionUtils.getStackTrace(t).contains("PSQLException")
                )).isTrue());
    }
}
