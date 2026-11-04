package com.openautomate.worker.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerPropertiesTest {

    @Test
    @DisplayName("Should initialize with sensible default values and auto-generated workerId")
    void testDefaults() {
        WorkerProperties props = new WorkerProperties();

        assertThat(props.getWorkerId()).isNotBlank().startsWith("worker-");
        assertThat(props.getControlPlaneUrl()).isEqualTo("http://localhost:8080");
        assertThat(props.getBootstrapToken()).isNull();
        assertThat(props.getMaxConcurrency()).isEqualTo(2);
        assertThat(props.isKeepAlive()).isTrue();
        assertThat(props.getHttp().getConnectTimeoutSeconds()).isEqualTo(10);
        assertThat(props.getHttp().getReadTimeoutSeconds()).isEqualTo(30);
        assertThat(props.getRetry().getMaxAttempts()).isEqualTo(5);
        assertThat(props.getRetry().getInitialIntervalMs()).isEqualTo(1000L);
        assertThat(props.getRetry().getMaxIntervalMs()).isEqualTo(10000L);
        assertThat(props.getTls().isTrustAllCertificates()).isFalse();
    }

    @Test
    @DisplayName("Should trim and normalize controlPlaneUrl by stripping trailing slashes")
    void testUrlNormalization() {
        WorkerProperties props = new WorkerProperties();
        props.setControlPlaneUrl("https://egov-oam.pune.cdac.in///");

        assertThat(props.getControlPlaneUrl()).isEqualTo("https://egov-oam.pune.cdac.in");
    }

    @Test
    @DisplayName("Should mask bootstrap token safely and never leak secret in toString")
    void testSecretMasking() {
        WorkerProperties props = new WorkerProperties();
        props.setBootstrapToken("owk_boot_super_secret_production_token_12345");
        props.getTls().setTrustStorePassword("super_secret_password");

        String masked = props.getMaskedBootstrapToken();
        assertThat(masked).contains("owk_boot_");
        assertThat(masked).contains("2345");
        assertThat(masked).doesNotContain("super_secret_production_token");

        String toString = props.toString();
        assertThat(toString).doesNotContain("super_secret_production_token");
        assertThat(toString).doesNotContain("super_secret_password");
        assertThat(toString).contains("********");
    }

    @Test
    @DisplayName("Should handle edge cases for secret masking")
    void testMaskSecretEdgeCases() {
        assertThat(WorkerProperties.maskSecret(null)).isEqualTo("[NOT SET]");
        assertThat(WorkerProperties.maskSecret("")).isEqualTo("[NOT SET]");
        assertThat(WorkerProperties.maskSecret("   ")).isEqualTo("[NOT SET]");
        assertThat(WorkerProperties.maskSecret("short")).isEqualTo("********");
        assertThat(WorkerProperties.maskSecret("12345678")).isEqualTo("********");
    }
}

