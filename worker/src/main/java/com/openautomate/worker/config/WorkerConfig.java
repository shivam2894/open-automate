package com.openautomate.worker.config;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration providing beans for the standalone worker runtime.
 */
@Configuration
@EnableConfigurationProperties(WorkerProperties.class)
public class WorkerConfig {

    @Bean
    public ObjectMapper workerObjectMapper() {
        return JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .build();
    }

    @Bean
    public WorkerControlPlaneClient workerControlPlaneClient(WorkerProperties properties, ObjectMapper workerObjectMapper) {
        return new WorkerControlPlaneClient(properties, workerObjectMapper);
    }
}

