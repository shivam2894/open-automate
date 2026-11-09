package com.openautomate.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Authoritative OpenAutomate TaskScheduler Configuration.
 *
 * Explicitly defines all three scheduler beans to eliminate unsafe assumptions
 * regarding Spring Boot TaskSchedulingAutoConfiguration back-off when custom
 * TaskScheduler beans are registered.
 */
@Configuration
@EnableScheduling
public class OpenAutomateSchedulerConfiguration {

    /**
     * Primary Default TaskScheduler (Virtual Threads).
     *
     * Explicitly registered as @Primary under both "defaultSimpleAsyncTaskScheduler"
     * and "taskScheduler" aliases. Handles lightweight polling loops, cluster heartbeats,
     * and virtual-thread-dispatched cron/fixedRate tasks.
     *
     * Invariant: Fixed-delay operations on this scheduler run directly on the single
     * coordination thread and must remain strictly bounded and short-running.
     */
    @Bean(name = {"defaultSimpleAsyncTaskScheduler", "taskScheduler"})
    @Primary
    public SimpleAsyncTaskScheduler defaultSimpleAsyncTaskScheduler() {
        SimpleAsyncTaskScheduler scheduler = new SimpleAsyncTaskScheduler();
        scheduler.setVirtualThreads(true);
        scheduler.setThreadNamePrefix("default-sched-virt-");
        scheduler.setTaskTerminationTimeout(30000); // 30s graceful shutdown window
        return scheduler;
    }

    /**
     * Dedicated Recovery Task Scheduler (Platform Threads).
     *
     * Bounded thread pool dedicated exclusively to cluster and execution recovery tasks.
     * Insulates the default scheduler from database query latency, row lock contention,
     * and multi-table transactional recovery sweeps.
     */
    @Bean(name = "recoveryTaskScheduler")
    public ThreadPoolTaskScheduler recoveryTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("recovery-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }

    /**
     * Dedicated Maintenance Task Scheduler (Platform Threads).
     *
     * Bounded thread pool dedicated exclusively to shared storage and filesystem cleanup.
     * Insulates database recovery and schedule polling from disk I/O and directory scanning latency.
     */
    @Bean(name = "maintenanceTaskScheduler")
    public ThreadPoolTaskScheduler maintenanceTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("maint-sched-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        return scheduler;
    }
}

