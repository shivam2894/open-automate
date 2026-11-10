package com.openautomate.config.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.java21.instrument.binder.jdk.VirtualThreadMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ForkJoinPool;

/**
 * Spring Boot configuration for Java 21 LTS Virtual Thread instrumentation
 * using Micrometer 1.14+ `VirtualThreadMetrics` and carrier pool metrics.
 */
@Configuration
@ConditionalOnClass(VirtualThreadMetrics.class)
public class VirtualThreadMetricsConfiguration {

    private static final Logger log = LoggerFactory.getLogger(VirtualThreadMetricsConfiguration.class);

    @Bean
    public VirtualThreadMetrics virtualThreadMetrics() {
        log.info("Registering Micrometer Java 21 VirtualThreadMetrics binder");
        return new VirtualThreadMetrics();
    }

    @Bean
    public MeterBinder virtualThreadCarrierPoolMetricsBinder() {
        return registry -> {
            try {
                // In Java 21, the default carrier pool is ForkJoinPool (or commonPool)
                ForkJoinPool carrierPool = ForkJoinPool.commonPool();

                Gauge.builder("jvm_threads_virtual_carrier_pool_size", carrierPool, ForkJoinPool::getPoolSize)
                        .description("Carrier ForkJoinPool pool size for virtual threads on Java 21 LTS")
                        .register(registry);

                Gauge.builder("jvm_threads_virtual_carrier_active", carrierPool, ForkJoinPool::getActiveThreadCount)
                        .description("Carrier ForkJoinPool active worker thread count")
                        .register(registry);

                Gauge.builder("jvm_threads_virtual_carrier_parallelism", carrierPool, ForkJoinPool::getParallelism)
                        .description("Configured carrier pool parallelism ceiling")
                        .register(registry);

                Gauge.builder("jvm_threads_virtual_carrier_queued", carrierPool, ForkJoinPool::getQueuedSubmissionCount)
                        .description("Carrier pool queued task submission count")
                        .register(registry);

                log.info("Registered Java 21 Virtual Thread carrier pool diagnostic gauges");
            } catch (Exception e) {
                log.warn("Could not bind carrier ForkJoinPool metrics: {}", e.getMessage());
            }
        };
    }
}

