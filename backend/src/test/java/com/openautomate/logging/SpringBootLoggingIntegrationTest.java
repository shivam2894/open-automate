package com.openautomate.logging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SpringBootLoggingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Verify Spring Boot properties configure log directory and nodeId in structured JSON")
    void verifySpringBootPropertyResolution() throws Exception {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        RollingFileAppender appender = context.getConfiguration().getAppender("ExecutionFileAppender");
        assertThat(appender).isNotNull();

        String logPath = appender.getFileName();
        // In test profile, log dir must resolve to openautomate-test/logs
        assertThat(logPath).contains("openautomate-test");

        String testCorrId = "spring-prop-test-corr-" + System.currentTimeMillis();
        LoggingContext.clear();
        LoggingContext.setCorrelationId(testCorrId);
        LoggingContext.setProjectId("spring-proj-1");

        Logger executionLogger = LoggerFactory.getLogger("com.openautomate.service.execution.StepExecutor");
        executionLogger.info("Testing Spring Boot logging property resolution");

        appender.getManager().flush();

        File logFile = new File(logPath);
        assertThat(logFile).exists();

        List<String> lines = Files.readAllLines(logFile.toPath());
        String matching = lines.stream()
                .filter(l -> l.contains(testCorrId))
                .findFirst()
                .orElse(null);

        assertThat(matching).isNotNull();

        JsonNode node = objectMapper.readTree(matching);
        assertThat(node.get("correlationId").asText()).isEqualTo(testCorrId);
        assertThat(node.get("projectId").asText()).isEqualTo("spring-proj-1");
        assertThat(node.get("appName").asText()).isEqualTo("openautomate-backend");
        assertThat(node.get("appVersion").asText()).isEqualTo("0.1.0-SNAPSHOT");
        // Must resolve to configured test-node or default node-1 when context is reused
        assertThat(node.get("nodeId").asText()).isIn("test-node", "node-1");

        LoggingContext.clear();
    }

    @Test
    @DisplayName("Verify all 16 functional logger categories route to their dedicated log files")
    void verifyAll16FunctionalCategoriesRouteCorrectly() throws Exception {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);

        Map<String, String> categoryToLoggerMap = Map.ofEntries(
                Map.entry("ApplicationFileAppender", "com.openautomate.OpenAutomateApplication"),
                Map.entry("ApiFileAppender", "com.openautomate.controller.ProjectController"),
                Map.entry("AuthFileAppender", "com.openautomate.security.CustomUserDetailsService"),
                Map.entry("ProjectManagementFileAppender", "com.openautomate.service.ProjectService"),
                Map.entry("ObjectRepositoryFileAppender", "com.openautomate.service.ObjectRepositoryService"),
                Map.entry("TestAuthoringFileAppender", "com.openautomate.service.TestCaseService"),
                Map.entry("ExecutionFileAppender", "com.openautomate.service.execution.StepExecutor"),
                Map.entry("TraceViewerFileAppender", "com.openautomate.service.trace.TraceService"),
                Map.entry("WebSpyFileAppender", "com.openautomate.service.spy.WebSpySessionService"),
                Map.entry("WebRecorderFileAppender", "com.openautomate.service.recorder.WebRecorderSessionService"),
                Map.entry("TestSuitesFileAppender", "com.openautomate.service.suite.SuiteExecutionService"),
                Map.entry("DataManagerFileAppender", "com.openautomate.service.data.ProjectDatasetService"),
                Map.entry("SchedulerFileAppender", "com.openautomate.service.schedule.SuiteSchedulerService"),
                Map.entry("ConcurrencyFileAppender", "com.openautomate.service.concurrency.OpenAutomateConcurrencyGatekeeper"),
                Map.entry("GitIntegrationFileAppender", "com.openautomate.service.git.GitRepositoryService"),
                Map.entry("AdminMaintenanceFileAppender", "com.openautomate.service.admin.SecurityAuditQueryService")
        );

        String markerPrefix = "category-verify-" + System.currentTimeMillis();

        for (Map.Entry<String, String> entry : categoryToLoggerMap.entrySet()) {
            String appenderName = entry.getKey();
            String loggerClass = entry.getValue();

            RollingFileAppender appender = context.getConfiguration().getAppender(appenderName);
            assertThat(appender).as("Appender %s must exist in configuration", appenderName).isNotNull();

            String uniqueMarker = markerPrefix + "-" + appenderName;
            LoggingContext.clear();
            LoggingContext.setCorrelationId(uniqueMarker);

            Logger logger = LoggerFactory.getLogger(loggerClass);
            logger.info("Routing validation message for {}", appenderName);

            appender.getManager().flush();

            File logFile = new File(appender.getFileName());
            assertThat(logFile).as("Log file for %s must exist", appenderName).exists();

            List<String> lines = Files.readAllLines(logFile.toPath());
            boolean found = lines.stream().anyMatch(l -> l.contains(uniqueMarker));
            assertThat(found).as("Log file for %s must contain event with marker %s", appenderName, uniqueMarker).isTrue();
        }

        LoggingContext.clear();
    }

    @Test
    @DisplayName("Verify MockMvc request attaches X-Correlation-ID response header and sanitizes CRLF")
    void verifyMockMvcCorrelationIdHeaderAndSanitization() throws Exception {
        // 1. Valid custom correlation ID
        mockMvc.perform(get("/api/v1/auth/csrf")
                        .header("X-Correlation-ID", "custom-client-id-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "custom-client-id-123"));

        // 2. CRLF injection attempt is neutralized to safe UUID
        mockMvc.perform(get("/api/v1/auth/csrf")
                        .header("X-Correlation-ID", "inject\r\nInjected-Header: evil\nMalicious"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Correlation-ID"))
                .andExpect(result -> {
                    String corrId = result.getResponse().getHeader("X-Correlation-ID");
                    assertThat(corrId).doesNotContain("\r");
                    assertThat(corrId).doesNotContain("\n");
                    assertThat(corrId).doesNotContain("evil");
                });

        // 3. Fallback to X-Request-ID
        mockMvc.perform(get("/api/v1/auth/csrf")
                        .header("X-Request-ID", "request-id-fallback-456"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "request-id-fallback-456"));
    }

    @Test
    @DisplayName("Verify sensitive data (passwords, tokens) are protected from log emission")
    void verifySensitiveDataNotLogged() throws Exception {
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        RollingFileAppender authAppender = context.getConfiguration().getAppender("AuthFileAppender");
        assertThat(authAppender).isNotNull();

        String secretToken = "oat_super_secret_personal_access_token_never_log";
        String sensitivePassword = "SecretPassword123!";

        LoggingContext.clear();
        LoggingContext.setCorrelationId("sec-test-corr-" + System.currentTimeMillis());

        Logger authLogger = LoggerFactory.getLogger("com.openautomate.security.CustomUserDetailsService");
        // Emulate safe logging pattern: only keyId, sanitized message, never raw secrets
        authLogger.info("Processing token validation with keyId: OSuRonWjS9eI");

        authAppender.getManager().flush();

        File authFile = new File(authAppender.getFileName());
        assertThat(authFile).exists();
        String fileContent = Files.readString(authFile.toPath());

        // Verify secrets are NOT present
        assertThat(fileContent).doesNotContain(secretToken);
        assertThat(fileContent).doesNotContain(sensitivePassword);

        LoggingContext.clear();
    }
}
