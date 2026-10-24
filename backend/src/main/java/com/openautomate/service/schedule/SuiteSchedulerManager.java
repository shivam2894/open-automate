package com.openautomate.service.schedule;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Dynamic scheduler lifecycle manager and background scanner.
 * Enforces startup reload, misfire reconciliation, periodic due-schedule polling,
 * and clean task scheduler teardown.
 */
@Component
public class SuiteSchedulerManager implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SuiteSchedulerManager.class);

    private final SuiteScheduleService suiteScheduleService;
    private final OpenAutomateProperties properties;
    private final ThreadPoolTaskScheduler taskScheduler;

    public SuiteSchedulerManager(SuiteScheduleService suiteScheduleService,
                                 OpenAutomateProperties properties) {
        this.suiteScheduleService = suiteScheduleService;
        this.properties = properties;

        this.taskScheduler = new ThreadPoolTaskScheduler();
        int poolSize = properties.getSchedule() != null ? properties.getSchedule().getThreadPoolSize() : 4;
        this.taskScheduler.setPoolSize(poolSize);
        this.taskScheduler.setThreadNamePrefix("suite-scheduler-");
        this.taskScheduler.setErrorHandler(t -> log.error("Unhandled error in scheduled task: {}", t.getMessage(), t));
        this.taskScheduler.initialize();
        log.info("Initialized ThreadPoolTaskScheduler with poolSize={}", poolSize);
    }

    public ThreadPoolTaskScheduler getTaskScheduler() {
        return taskScheduler;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (properties.getSchedule() != null && !properties.getSchedule().isEnabled()) {
            log.info("Suite scheduling engine is disabled by configuration (openautomate.schedule.enabled=false)");
            return;
        }
        log.info("SuiteSchedulerManager: Performing startup schedule reload and misfire reconciliation...");
        try {
            suiteScheduleService.reconcileMisfiresOnStartup();
            log.info("SuiteSchedulerManager: Startup schedule reconciliation completed successfully.");
        } catch (Exception ex) {
            log.error("SuiteSchedulerManager: Error during startup schedule reconciliation: {}", ex.getMessage(), ex);
        }
    }

    @Scheduled(fixedDelayString = "${openautomate.schedule.poll-interval-ms:5000}", initialDelay = 10000)
    public void pollDueSchedules() {
        if (properties.getSchedule() != null && !properties.getSchedule().isEnabled()) {
            return;
        }

        try {
            Instant now = Instant.now();
            List<SuiteScheduleEntity> dueList = suiteScheduleService.findDueSchedules(now, 10);
            if (!dueList.isEmpty()) {
                log.debug("Found {} due suite schedules to process", dueList.size());
            }

            for (SuiteScheduleEntity schedule : dueList) {
                if (schedule.getNextRunAt() != null) {
                    suiteScheduleService.processDueOccurrence(schedule.getId(), schedule.getNextRunAt());
                }
            }
        } catch (Exception ex) {
            log.error("SuiteSchedulerManager: Error during due schedules polling sweep: {}", ex.getMessage(), ex);
        }
    }

    @Override
    public void destroy() {
        log.info("Shutting down ThreadPoolTaskScheduler...");
        taskScheduler.shutdown();
    }
}
