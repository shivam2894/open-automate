package com.openautomate.logging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingInfrastructureIntegrationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeAll
    static void initLog4j() {
        System.setProperty("log4j2.configurationFile", "classpath:log4j2-spring.xml");
        LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
        ctx.reconfigure();
    }

    @Test
    @DisplayName("Verify Logback is absent and Log4j 2 is the active SLF4J implementation")
    void verifyLog4j2IsActiveImplementation() {
        ILoggerFactory factory = LoggerFactory.getILoggerFactory();
        assertThat(factory).isNotNull();

        // Must be the Log4j 2 SLF4J adapter
        assertThat(factory.getClass().getName())
                .isEqualTo("org.apache.logging.slf4j.Log4jLoggerFactory");

        // Must NOT be Logback LoggerContext
        assertThat(factory.getClass().getName())
                .doesNotContain("ch.qos.logback");

        // Verify Log4j Core LoggerContext is accessible
        org.apache.logging.log4j.spi.LoggerContext ctx = LogManager.getContext(false);
        assertThat(ctx).isInstanceOf(LoggerContext.class);
    }

    @Test
    @DisplayName("Verify 16 functional RollingFile appenders are registered in Log4j configuration")
    void verifyFunctionalAppendersAreRegistered() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        org.apache.logging.log4j.core.config.Configuration config = context.getConfiguration();

        String[] expectedAppenders = {
                "ApplicationFileAppender",
                "ApiFileAppender",
                "AuthFileAppender",
                "ProjectManagementFileAppender",
                "ObjectRepositoryFileAppender",
                "TestAuthoringFileAppender",
                "ExecutionFileAppender",
                "TraceViewerFileAppender",
                "WebSpyFileAppender",
                "WebRecorderFileAppender",
                "TestSuitesFileAppender",
                "DataManagerFileAppender",
                "SchedulerFileAppender",
                "ConcurrencyFileAppender",
                "GitIntegrationFileAppender",
                "AdminMaintenanceFileAppender"
        };

        for (String appenderName : expectedAppenders) {
            assertThat(config.getAppenders()).containsKey(appenderName);
            assertThat(config.getAppenders().get(appenderName))
                    .isInstanceOf(RollingFileAppender.class);
        }

        // Verify Console Appender
        assertThat(config.getAppenders()).containsKey("ConsoleAppender");
    }

    @Test
    @DisplayName("Verify all 16 functional RollingFile appenders use canonical kebab-case filenames")
    void verifyCanonicalLogFilenames() {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        org.apache.logging.log4j.core.config.Configuration config = context.getConfiguration();

        java.util.Map<String, String> expectedFilenames = java.util.Map.ofEntries(
                java.util.Map.entry("ApplicationFileAppender", "application.log"),
                java.util.Map.entry("ApiFileAppender", "api.log"),
                java.util.Map.entry("AuthFileAppender", "auth.log"),
                java.util.Map.entry("ProjectManagementFileAppender", "project-management.log"),
                java.util.Map.entry("ObjectRepositoryFileAppender", "object-repository.log"),
                java.util.Map.entry("TestAuthoringFileAppender", "test-authoring.log"),
                java.util.Map.entry("ExecutionFileAppender", "execution.log"),
                java.util.Map.entry("TraceViewerFileAppender", "trace-viewer.log"),
                java.util.Map.entry("WebSpyFileAppender", "web-spy.log"),
                java.util.Map.entry("WebRecorderFileAppender", "web-recorder.log"),
                java.util.Map.entry("TestSuitesFileAppender", "test-suites.log"),
                java.util.Map.entry("DataManagerFileAppender", "data-manager.log"),
                java.util.Map.entry("SchedulerFileAppender", "scheduler.log"),
                java.util.Map.entry("ConcurrencyFileAppender", "concurrency.log"),
                java.util.Map.entry("GitIntegrationFileAppender", "git-integration.log"),
                java.util.Map.entry("AdminMaintenanceFileAppender", "admin-maintenance.log")
        );

        for (java.util.Map.Entry<String, String> entry : expectedFilenames.entrySet()) {
            RollingFileAppender appender = config.getAppender(entry.getKey());
            assertThat(appender).as("Appender " + entry.getKey() + " must exist").isNotNull();
            assertThat(appender.getFileName()).endsWith("/" + entry.getValue());
        }
    }

    @Test
    @DisplayName("Functional log routing writes structured JSON to category-specific files")
    void verifyFunctionalRoutingAndStructuredJson() throws Exception {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        RollingFileAppender executionAppender = context.getConfiguration().getAppender("ExecutionFileAppender");
        assertThat(executionAppender).isNotNull();

        String executionLogPath = executionAppender.getFileName();
        File executionFile = new File(executionLogPath);

        // Set diagnostic context
        LoggingContext.clear();
        LoggingContext.setCorrelationId("test-corr-json-1");
        LoggingContext.setProjectId("proj-demo-100");
        LoggingContext.setExecutionId("exec-999-xyz");

        // Emit via SLF4J logger matching the execution category
        org.slf4j.Logger executionLogger = LoggerFactory.getLogger("com.openautomate.service.execution.StepExecutor");
        executionLogger.info("Starting automated step verification for locator cascade");

        // Force flush appender
        executionAppender.getManager().flush();

        // Verify log file exists and contains valid JSON
        assertThat(executionFile).exists();
        List<String> lines = Files.readAllLines(executionFile.toPath());
        assertThat(lines).isNotEmpty();

        // Find our logged line
        String matchingLine = lines.stream()
                .filter(l -> l.contains("test-corr-json-1"))
                .findFirst()
                .orElse(null);

        assertThat(matchingLine).isNotNull();

        // Validate JSON structure and required fields
        JsonNode jsonNode = objectMapper.readTree(matchingLine);
        assertThat(jsonNode.get("timestamp")).isNotNull();
        assertThat(jsonNode.get("level").asText()).isEqualTo("INFO");
        assertThat(jsonNode.get("logger").asText()).isEqualTo("com.openautomate.service.execution.StepExecutor");
        assertThat(jsonNode.get("message").asText()).isEqualTo("Starting automated step verification for locator cascade");
        assertThat(jsonNode.get("appName").asText()).isEqualTo("openautomate-backend");
        assertThat(jsonNode.get("correlationId").asText()).isEqualTo("test-corr-json-1");
        assertThat(jsonNode.get("projectId").asText()).isEqualTo("proj-demo-100");
        assertThat(jsonNode.get("executionId").asText()).isEqualTo("exec-999-xyz");

        LoggingContext.clear();
    }

    @Test
    @DisplayName("Structured JSON logging captures exception class, message, and stack trace")
    void verifyExceptionLoggingInStructuredJson() throws Exception {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        RollingFileAppender authAppender = context.getConfiguration().getAppender("AuthFileAppender");
        assertThat(authAppender).isNotNull();

        String authLogPath = authAppender.getFileName();
        File authFile = new File(authLogPath);

        LoggingContext.clear();
        LoggingContext.setCorrelationId("test-auth-err-1");

        org.slf4j.Logger authLogger = LoggerFactory.getLogger("com.openautomate.security.CustomUserDetailsService");
        authLogger.error("Authentication evaluation failed unexpectedly", new IllegalStateException("Simulated auth failure"));

        authAppender.getManager().flush();

        assertThat(authFile).exists();
        List<String> lines = Files.readAllLines(authFile.toPath());
        String matchingLine = lines.stream()
                .filter(l -> l.contains("test-auth-err-1"))
                .findFirst()
                .orElse(null);

        assertThat(matchingLine).isNotNull();

        JsonNode jsonNode = objectMapper.readTree(matchingLine);
        assertThat(jsonNode.get("level").asText()).isEqualTo("ERROR");
        assertThat(jsonNode.get("exception").asText()).isEqualTo("java.lang.IllegalStateException");
        assertThat(jsonNode.get("exceptionMessage").asText()).isEqualTo("Simulated auth failure");
        assertThat(jsonNode.get("stackTrace").asText()).contains("IllegalStateException: Simulated auth failure");

        LoggingContext.clear();
    }
}
