package com.openautomate.logging;

import com.openautomate.config.OpenAutomateProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Ensures the configured log root directory exists and is writable upon application startup (Phase 1).
 */
@Component
public class LoggingDirectoryInitializer {

    private static final Logger log = LoggerFactory.getLogger(LoggingDirectoryInitializer.class);

    private final OpenAutomateProperties properties;

    public LoggingDirectoryInitializer(OpenAutomateProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    public void initializeLogDirectory() {
        try {
            Path logDir = properties.getLogging().getLogDirPath(properties.getDataDir());
            if (!Files.exists(logDir)) {
                Files.createDirectories(logDir);
                log.info("Initialized OpenAutomate log directory: {}", logDir);
            }
        } catch (IOException e) {
            log.error("Failed to initialize OpenAutomate log directory: {}", e.getMessage(), e);
        }
    }
}
