package com.openautomate.service.schedule;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.service.cluster.ClusterSchedulerLeaderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Dynamic scheduler lifecycle manager and background scanner.
 * Enforces startup reload, misfire reconciliation, periodic due-schedule polling,
 * clustered scheduler leader fencing, and clean task scheduler teardown.
 */
@Component
public class SuiteSchedulerManager implements DisposableBean, ClusterSchedulerLeaderService.LeadershipListener {

    private static final Logger log = LoggerFactory.getLogger(SuiteSchedulerManager.class);

    private final SuiteScheduleService suiteScheduleService;
    private final OpenAutomateProperties properties;
    private final ThreadPoolTaskScheduler taskScheduler;
    private final ClusterSchedulerLeaderService leaderService;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public SuiteSchedulerManager(SuiteScheduleService suiteScheduleService,
                                 OpenAutomateProperties properties,
                                 @Autowired(required = false) ClusterSchedulerLeaderService leaderService) {
        this.suiteScheduleService = suiteScheduleService;
        this.properties = properties;
        this.leaderService = leaderService;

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

    public ClusterSchedulerLeaderService getLeaderService() {
        return leaderService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(40)
    public void onApplicationReady() {
        if (properties.getSchedule() != null && !properties.getSchedule().isEnabled()) {
            log.info("Suite scheduling engine is disabled by configuration (openautomate.schedule.enabled=false)");
            return;
        }

        if (leaderService != null && properties.getCluster() != null && properties.getCluster().isLeaderElectionEnabled()) {
            log.info("Registering SuiteSchedulerManager as LeadershipListener with ClusterSchedulerLeaderService...");
            leaderService.addLeadershipListener(this);
            if (leaderService.isLeader()) {
                reconcileMisfires();
            } else {
                log.info("SuiteSchedulerManager: Node is in STANDBY/FOLLOWER state; misfire reconciliation will execute upon leadership acquisition.");
            }
        } else {
            reconcileMisfires();
        }
    }

    @Override
    public void onLeadershipAcquired() {
        log.info("SuiteSchedulerManager: Clustered scheduler leadership acquired. Performing schedule reload and misfire reconciliation...");
        reconcileMisfires();
    }

    @Override
    public void onLeadershipLost() {
        log.warn("SuiteSchedulerManager: Clustered scheduler leadership lost. Halting schedule triggers.");
    }

    private void reconcileMisfires() {
        log.info("SuiteSchedulerManager: Performing startup schedule reload and misfire reconciliation...");
        try {
            suiteScheduleService.reconcileMisfiresOnStartup();
            log.info("SuiteSchedulerManager: Startup schedule reconciliation completed successfully.");
        } catch (Exception ex) {
            log.error("SuiteSchedulerManager: Error during startup schedule reconciliation: {}", ex.getMessage(), ex);
        }
    }

    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelayString = "${openautomate.schedule.poll-interval-ms:5000}", initialDelay = 10000)
    public void pollDueSchedules() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        if (properties.getSchedule() != null && !properties.getSchedule().isEnabled()) {
            return;
        }

        if (leaderService != null && !leaderService.isLeader()) {
            log.trace("Node is not the clustered scheduler leader; skipping pollDueSchedules sweep.");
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
