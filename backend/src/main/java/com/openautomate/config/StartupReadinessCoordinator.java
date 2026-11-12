package com.openautomate.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Coordinates startup sequencing across initial platform bootstrap, startup crash recovery,
 * and periodic background {@code @Scheduled} tasks.
 *
 * <p>Background scheduled pollers remain gated until all startup {@link ApplicationReadyEvent}
 * initialization listeners complete, and can be disabled cleanly in test profiles without
 * preventing direct service method invocations in tests.
 */
@Component
public class StartupReadinessCoordinator {

    private static final Logger log = LoggerFactory.getLogger(StartupReadinessCoordinator.class);

    @Value("${openautomate.scheduling.background-tasks-enabled:${OPENAUTOMATE_BACKGROUND_TASKS_ENABLED:true}}")
    private boolean backgroundTasksEnabled = true;

    private final AtomicBoolean applicationReady = new AtomicBoolean(false);

    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void onApplicationReady() {
        applicationReady.set(true);
        log.info("Startup bootstrap and recovery sequence completed; background schedulers active (enabled={}).",
                backgroundTasksEnabled);
    }

    /**
     * Returns {@code true} only after startup bootstrap/recovery has completed
     * and background scheduled task execution is enabled.
     */
    public boolean isBackgroundSchedulingAllowed() {
        return backgroundTasksEnabled && applicationReady.get();
    }

    public boolean isApplicationReady() {
        return applicationReady.get();
    }

    public boolean isBackgroundTasksEnabled() {
        return backgroundTasksEnabled;
    }
}

