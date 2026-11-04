package com.openautomate.worker;

import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.HandshakeResult;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.net.dto.WorkerRegistrationResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {
        "openautomate.worker.keep-alive=false",
        "openautomate.worker.bootstrap-token=owk_boot_test_context",
        "openautomate.worker.control-plane-url=http://localhost:8080"
})
class WorkerApplicationTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        @Primary
        public WorkerControlPlaneClient mockWorkerControlPlaneClient(WorkerProperties properties) {
            WorkerControlPlaneClient client = Mockito.mock(WorkerControlPlaneClient.class);
            when(client.validateBootstrap()).thenReturn(
                    HandshakeResult.success("0.1.0-SNAPSHOT", "test-worker", 5L, Map.of()));
            when(client.register(any())).thenReturn(
                    new WorkerRegistrationResponse("test-worker", "incarnation-1", "owk_sess_mock_token",
                            Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now()));
            return client;
        }
    }

    @Autowired
    private WorkerLifecycleManager lifecycleManager;

    @Autowired
    private WorkerProperties properties;

    @Test
    @DisplayName("Should successfully load worker Spring application context and lifecycle manager")
    void contextLoads() {
        assertThat(lifecycleManager).isNotNull();
        assertThat(lifecycleManager.isOnline()).isTrue();
        assertThat(properties.getBootstrapToken()).isEqualTo("owk_boot_test_context");
        assertThat(properties.isKeepAlive()).isFalse();
    }
}
