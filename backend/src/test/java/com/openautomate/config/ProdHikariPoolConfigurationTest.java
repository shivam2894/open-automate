package com.openautomate.config;

import com.zaxxer.hikari.HikariConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that the production Spring profile defines an explicit, bounded
 * HikariCP connection pool configuration aligned with PostgreSQL capacity
 * and leaves test/dev profiles unaffected.
 */
@DisplayName("Production HikariCP Pool Configuration Tests")
class ProdHikariPoolConfigurationTest {

    @Test
    @DisplayName("application-prod.properties binds explicit HikariCP pool size and lifecycle limits")
    void prodProfileBindsExplicitHikariPoolSettings() throws IOException {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(
                new ResourcePropertySource("application-prod", new ClassPathResource("application-prod.properties"))
        );
        ConfigurationPropertySources.attach(env);

        HikariConfig hikari = Binder.get(env)
                .bind("spring.datasource.hikari", HikariConfig.class)
                .orElseThrow(() -> new AssertionError("spring.datasource.hikari properties missing in application-prod.properties"));

        assertThat(hikari.getPoolName()).isEqualTo("OpenAutomateProdPool");
        assertThat(hikari.getMaximumPoolSize()).isEqualTo(20);
        assertThat(hikari.getMinimumIdle()).isEqualTo(5);
        assertThat(hikari.getConnectionTimeout()).isEqualTo(30_000L);
        assertThat(hikari.getIdleTimeout()).isEqualTo(600_000L);
        assertThat(hikari.getMaxLifetime()).isEqualTo(1_800_000L);
        assertThat(hikari.getLeakDetectionThreshold()).isEqualTo(60_000L);
    }

    @Test
    @DisplayName("application-test.properties retains its independent test pool size of 16")
    void testProfileRetainsIndependentPoolSize() throws IOException {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(
                new ResourcePropertySource("application-test", new ClassPathResource("application-test.properties"))
        );
        ConfigurationPropertySources.attach(env);

        HikariConfig hikari = Binder.get(env)
                .bind("spring.datasource.hikari", HikariConfig.class)
                .orElseThrow(() -> new AssertionError("spring.datasource.hikari properties missing in application-test.properties"));

        assertThat(hikari.getMaximumPoolSize()).isEqualTo(16);
        assertThat(hikari.getMinimumIdle()).isEqualTo(2);
    }
}
