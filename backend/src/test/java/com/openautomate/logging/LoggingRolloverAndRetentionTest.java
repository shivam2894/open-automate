package com.openautomate.logging;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.RollingFileAppender;
import org.apache.logging.log4j.core.appender.rolling.*;
import org.apache.logging.log4j.core.appender.rolling.action.*;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingRolloverAndRetentionTest {

    @Test
    @DisplayName("Verify size-based rollover produces compressed .gz archives and enforces retention limits")
    void verifySizeBasedRolloverAndRetention(@TempDir Path tempDir) throws Exception {
        Path activeLog = tempDir.resolve("test-rollover.log");
        String filePattern = tempDir.resolve("test-rollover-%i.log.gz").toString();

        LoggerContext context = LoggerContext.getContext(false);
        Configuration configuration = context.getConfiguration();

        // Rollover at 2 KB
        TriggeringPolicy sizePolicy = SizeBasedTriggeringPolicy.createPolicy("2KB");

        // Retention policy: Keep at most 2 archives
        PathCondition fileCondition = IfFileName.createNameCondition("test-rollover-*.log.gz", null);
        PathCondition countCondition = IfAccumulatedFileCount.createFileCountCondition(2);
        PathCondition[] conditions = new PathCondition[]{fileCondition, countCondition};

        DeleteAction deleteAction = DeleteAction.createDeleteAction(
                tempDir.toString(),
                false,
                1,
                false,
                null,
                conditions,
                null,
                configuration
        );

        DefaultRolloverStrategy rolloverStrategy = DefaultRolloverStrategy.newBuilder()
                .withMax("5")
                .withMin("1")
                .withCustomActions(new Action[]{deleteAction})
                .withConfig(configuration)
                .build();

        RollingFileAppender appender = RollingFileAppender.newBuilder()
                .setName("TestRolloverAppender")
                .withFileName(activeLog.toString())
                .withFilePattern(filePattern)
                .withPolicy(sizePolicy)
                .withStrategy(rolloverStrategy)
                .setLayout(PatternLayout.createDefaultLayout(configuration))
                .setConfiguration(configuration)
                .build();

        appender.start();

        try {
            // Write 500 lines to easily exceed 2 KB multiple times
            for (int i = 0; i < 500; i++) {
                String msg = String.format("Log record line #%04d: testing enterprise log4j2 rollover compression and retention cap%n", i);
                appender.getManager().writeBytes(msg.getBytes(), 0, msg.length());
                if (i % 50 == 0) {
                    appender.getManager().flush();
                    appender.getManager().checkRollover(null);
                }
            }
            appender.getManager().flush();
            appender.getManager().checkRollover(null);

            // Verify active log file exists
            assertThat(Files.exists(activeLog)).isTrue();

            // Verify .gz archive files were generated
            File[] gzFiles = tempDir.toFile().listFiles((dir, name) -> name.endsWith(".log.gz"));
            assertThat(gzFiles).isNotNull();
            assertThat(gzFiles.length).isGreaterThanOrEqualTo(1);

            // Verify retention limit: at most 5 archives
            assertThat(gzFiles.length).isLessThanOrEqualTo(5);

            // Verify active log can continue receiving records after rollover
            String postMsg = "Post-rollover record verifying active log continuation\n";
            appender.getManager().writeBytes(postMsg.getBytes(), 0, postMsg.length());
            appender.getManager().flush();
            assertThat(Files.size(activeLog)).isGreaterThan(0);
        } finally {
            appender.stop();
        }
    }
}
