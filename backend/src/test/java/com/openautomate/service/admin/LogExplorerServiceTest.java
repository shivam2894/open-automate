package com.openautomate.service.admin;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.log.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LogExplorerServiceTest {

        @TempDir
        Path tempLogDir;

        private OpenAutomateProperties properties;
        private ObjectMapper objectMapper;
        private LogExplorerService service;

        @BeforeEach
        void setUp() {
                properties = new OpenAutomateProperties();
                properties.getLogging().setDir(tempLogDir.toString());
                properties.getLogging().setNodeId("test-node-1");

                objectMapper = tools.jackson.databind.json.JsonMapper.builder().findAndAddModules().build();
                service = new LogExplorerService(properties, objectMapper);
        }

        @Test
        @DisplayName("listSources should discover all 16 canonical log sources with availability status")
        void testListSources() throws IOException {
                // Create 2 of the 16 files
                Path appLog = tempLogDir.resolve("application.log");
                Files.writeString(appLog, "{\"message\":\"hello\"}\n");

                List<LogSourceDto> sources = service.listSources();
                assertThat(sources).hasSize(16);

                LogSourceDto appSource = sources.stream()
                                .filter(s -> s.id().equals("application"))
                                .findFirst()
                                .orElseThrow();

                assertThat(appSource.available()).isTrue();
                assertThat(appSource.active()).isTrue();
                assertThat(appSource.sizeBytes()).isGreaterThan(0);
                assertThat(appSource.nodeId()).isEqualTo("test-node-1");

                LogSourceDto authSource = sources.stream()
                                .filter(s -> s.id().equals("auth"))
                                .findFirst()
                                .orElseThrow();
                assertThat(authSource.available()).isFalse(); // File doesn't exist yet
        }

        @Test
        @DisplayName("parseLine should correctly parse valid Log4j 2 JSON format")
        void testParseLine_valid() {
                String json = """
                                {
                                  "timestamp": "2026-10-26T20:00:00.000Z",
                                  "level": "ERROR",
                                  "logger": "com.openautomate.service.ProjectService",
                                  "threadName": "exec-1",
                                  "message": "Failed to create project",
                                  "appName": "openautomate-backend",
                                  "appVersion": "0.1.0-SNAPSHOT",
                                  "nodeId": "node-1",
                                  "correlationId": "corr-123",
                                  "projectId": "proj-abc",
                                  "testCaseId": "tc-1",
                                  "suiteId": "ts-1",
                                  "executionId": "exec-99",
                                  "exception": "java.lang.IllegalArgumentException",
                                  "exceptionMessage": "Invalid project name",
                                  "stackTrace": "java.lang.IllegalArgumentException: Invalid project name\\n\\tat com.openautomate..."
                                }
                                """;

                LogEntryDto entry = service.parseLine("project-management", json, 1);
                assertThat(entry).isNotNull();
                assertThat(entry.source()).isEqualTo("project-management");
                assertThat(entry.level()).isEqualTo("ERROR");
                assertThat(entry.logger()).isEqualTo("com.openautomate.service.ProjectService");
                assertThat(entry.message()).isEqualTo("Failed to create project");
                assertThat(entry.correlationId()).isEqualTo("corr-123");
                assertThat(entry.projectId()).isEqualTo("proj-abc");
                assertThat(entry.testCaseId()).isEqualTo("tc-1");
                assertThat(entry.suiteId()).isEqualTo("ts-1");
                assertThat(entry.executionId()).isEqualTo("exec-99");
                assertThat(entry.exception()).isEqualTo("java.lang.IllegalArgumentException");
                assertThat(entry.exceptionMessage()).isEqualTo("Invalid project name");
                assertThat(entry.stackTrace()).contains("Invalid project name");
        }

        @Test
        @DisplayName("parseLine should return null gracefully for malformed JSON lines")
        void testParseLine_malformed() {
                LogEntryDto entry = service.parseLine("application", "NOT_A_VALID_JSON_LINE{{{", 1);
                assertThat(entry).isNull();
        }

        @Test
        @DisplayName("queryLogs should filter by level, search keyword, correlationId, and time range")
        void testQueryLogs_filters() throws IOException {
                String todayStr = LocalDate.now(ZoneOffset.UTC).toString();
                Path logFile = tempLogDir.resolve("application.log");
                String lines = String.format(
                                """
                                                {"timestamp":"%sT10:00:00.000Z","level":"INFO","message":"Starting system","logger":"App"}
                                                {"timestamp":"%sT10:15:00.000Z","level":"WARN","message":"Memory usage high","logger":"Monitor"}
                                                {"timestamp":"%sT10:30:00.000Z","level":"ERROR","message":"Connection refused to DB","correlationId":"corr-xyz","logger":"Database"}
                                                {"timestamp":"%sT11:00:00.000Z","level":"DEBUG","message":"Cache hit","logger":"Cache"}
                                                """,
                                todayStr, todayStr, todayStr, todayStr);
                Files.writeString(logFile, lines);

                // Filter by level ERROR
                LogQueryCriteria criteria1 = LogQueryCriteria.builder()
                                .source("application")
                                .levels(Set.of("ERROR"))
                                .build();
                LogPageResponse res1 = service.queryLogs(criteria1);
                assertThat(res1.content()).hasSize(1);
                assertThat(res1.content().get(0).message()).isEqualTo("Connection refused to DB");
                assertThat(res1.summary().errorCount()).isEqualTo(1);
                assertThat(res1.summary().totalMatches()).isEqualTo(1);

                // Filter by search keyword "DB"
                LogQueryCriteria criteria2 = LogQueryCriteria.builder()
                                .source("application")
                                .search("db")
                                .build();
                LogPageResponse res2 = service.queryLogs(criteria2);
                assertThat(res2.content()).hasSize(1);
                assertThat(res2.content().get(0).logger()).isEqualTo("Database");

                // Filter by correlationId
                LogQueryCriteria criteria3 = LogQueryCriteria.builder()
                                .source("application")
                                .correlationId("corr-xyz")
                                .build();
                LogPageResponse res3 = service.queryLogs(criteria3);
                assertThat(res3.content()).hasSize(1);

                // Filter by time range
                LogQueryCriteria criteria4 = LogQueryCriteria.builder()
                                .source("application")
                                .from(Instant.parse(todayStr + "T10:10:00.000Z"))
                                .to(Instant.parse(todayStr + "T10:45:00.000Z"))
                                .build();
                LogPageResponse res4 = service.queryLogs(criteria4);
                assertThat(res4.content()).hasSize(2); // WARN and ERROR
        }

        @Test
        @DisplayName("queryLogs should paginate and calculate histogram buckets correctly")
        void testQueryLogs_paginationAndHistogram() throws IOException {
                Path logFile = tempLogDir.resolve("api.log");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 25; i++) {
                        String lvl = (i % 5 == 0) ? "ERROR" : "INFO";
                        sb.append(String.format(
                                        "{\"timestamp\":\"2026-10-26T12:%02d:00.000Z\",\"level\":\"%s\",\"message\":\"Request %d\"}\n",
                                        i, lvl, i));
                }
                Files.writeString(logFile, sb.toString());

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("api")
                                .page(0)
                                .size(10)
                                .sortOrder("DESC")
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(10);
                assertThat(response.totalMatches()).isEqualTo(25);
                assertThat(response.hasMore()).isTrue();
                assertThat(response.summary().totalMatches()).isEqualTo(25);
                assertThat(response.summary().errorCount()).isEqualTo(5);
                assertThat(response.summary().infoCount()).isEqualTo(20);
                assertThat(response.histogram()).hasSize(12);
        }

        @Test
        @DisplayName("getNearbyEntries should return surrounding records around a target timestamp")
        void testGetNearbyEntries() throws IOException {
                String todayStr = LocalDate.now(ZoneOffset.UTC).toString();
                Path logFile = tempLogDir.resolve("execution.log");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 10; i++) {
                        sb.append(String.format(
                                        "{\"timestamp\":\"%sT14:%02d:00.000Z\",\"level\":\"INFO\",\"message\":\"Step %d\"}\n",
                                        todayStr, i, i));
                }
                Files.writeString(logFile, sb.toString());

                Instant target = Instant.parse(todayStr + "T14:05:00.000Z");
                List<LogEntryDto> nearby = service.getNearbyEntries("execution", target, 2);

                assertThat(nearby).isNotEmpty();
                assertThat(nearby.stream().anyMatch(e -> e.message().equals("Step 5"))).isTrue();
                assertThat(nearby.size()).isLessThanOrEqualTo(5); // 2 before, target, 2 after
        }

        @Test
        @DisplayName("exportLogs CSV format should escape cells and prevent spreadsheet formula injection")
        void testExportLogs_csvFormulaInjectionDefense() throws IOException {
                Path logFile = tempLogDir.resolve("application.log");
                String lines = """
                                {"timestamp":"2026-10-26T15:00:00.000Z","level":"WARN","message":"=cmd|'/C calc'!A0","logger":"SafeLogger"}
                                {"timestamp":"2026-10-26T15:01:00.000Z","level":"INFO","message":"+100 items processed","logger":"SafeLogger"}
                                {"timestamp":"2026-10-26T15:02:00.000Z","level":"INFO","message":"@mention alert","logger":"SafeLogger"}
                                """;
                Files.writeString(logFile, lines);

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("application")
                                .build();

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                service.exportLogs(criteria, "csv", out);

                String csv = out.toString(StandardCharsets.UTF_8);
                assertThat(csv).contains("Timestamp,Level,Source,Logger,Thread,Message");
                // Formula injection prefixes must be prepended with single-quote
                assertThat(csv).contains("'=cmd|'/C calc'!A0");
                assertThat(csv).contains("'+100 items processed");
                assertThat(csv).contains("'@mention alert");
        }

        @Test
        @DisplayName("exportLogs JSON format should write valid JSON array")
        void testExportLogs_json() throws IOException {
                Path logFile = tempLogDir.resolve("auth.log");
                Files.writeString(logFile,
                                "{\"timestamp\":\"2026-10-26T16:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Login successful\"}\n");

                LogQueryCriteria criteria = LogQueryCriteria.builder().source("auth").build();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                service.exportLogs(criteria, "json", out);

                String json = out.toString(StandardCharsets.UTF_8);
                assertThat(json).startsWith("[");
                assertThat(json).contains("\"message\" : \"Login successful\"");
        }

        @Test
        @DisplayName("resolveSourcePath should throw SecurityException or IllegalArgumentException on invalid source or path traversal")
        void testResolveSourcePath_traversalDefense() {
                assertThatThrownBy(() -> service.resolveSourcePath("../../etc/passwd"))
                                .isInstanceOf(IllegalArgumentException.class);

                assertThatThrownBy(() -> service.resolveSourcePath("unknown-random-source"))
                                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("openLiveTail should establish active SSE emitter and send connected event")
        void testOpenLiveTail() {
                SseEmitter emitter = service.openLiveTail("application", Set.of("INFO"), null, null, null);
                assertThat(emitter).isNotNull();
        }

        private void writeGzipLines(Path gzPath, List<String> lines) throws IOException {
                try (OutputStream fos = Files.newOutputStream(gzPath);
                                GZIPOutputStream gzos = new GZIPOutputStream(fos);
                                Writer writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
                        for (String line : lines) {
                                writer.write(line);
                                writer.write("\n");
                        }
                        writer.flush();
                }
        }

        @Test
        @DisplayName("queryLogs should discover and read compressed .log.gz archives")
        void testQueryLogs_readsCompressedArchive() throws IOException {
                Path archive = tempLogDir.resolve("application-2026-10-25-1.log.gz");
                List<String> lines = List.of(
                                "{\"timestamp\":\"2026-10-25T14:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Archived event 1\",\"source\":\"application\"}",
                                "{\"timestamp\":\"2026-10-25T14:30:00.000Z\",\"level\":\"WARN\",\"message\":\"Archived warning\",\"source\":\"application\"}");
                writeGzipLines(archive, lines);

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("application")
                                .from(Instant.parse("2026-10-25T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-25T23:59:59.999Z"))
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(2);
                assertThat(response.totalMatches()).isEqualTo(2);
                assertThat(response.summary().warnCount()).isEqualTo(1);
                assertThat(response.summary().infoCount()).isEqualTo(1);
                assertThat(response.archivesSearched()).isGreaterThanOrEqualTo(1);
        }

        @Test
        @DisplayName("queryLogs should read historical uncompressed .log files")
        void testQueryLogs_readsHistoricalUncompressedFile() throws IOException {
                Path archive = tempLogDir.resolve("api-2026-10-24-1.log");
                Files.writeString(archive,
                                "{\"timestamp\":\"2026-10-24T09:00:00.000Z\",\"level\":\"ERROR\",\"message\":\"API fail uncompressed\"}\n");

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("api")
                                .from(Instant.parse("2026-10-24T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-24T23:59:59.999Z"))
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(1);
                assertThat(response.content().get(0).message()).isEqualTo("API fail uncompressed");
        }

        @Test
        @DisplayName("queryLogs should merge active file and multiple archives in strict chronological order")
        void testQueryLogs_mergesActiveAndMultipleArchivesChronological() throws IOException {
                // Archive 1: Day 1
                Path arc1 = tempLogDir.resolve("execution-2026-10-24-1.log.gz");
                writeGzipLines(arc1, List.of(
                                "{\"timestamp\":\"2026-10-24T12:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Step day 1\"}"));

                // Archive 2: Day 2
                Path arc2 = tempLogDir.resolve("execution-2026-10-25-1.log.gz");
                writeGzipLines(arc2, List.of(
                                "{\"timestamp\":\"2026-10-25T12:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Step day 2\"}"));

                // Active file: Day 3
                Path active = tempLogDir.resolve("execution.log");
                Files.writeString(active,
                                "{\"timestamp\":\"2026-10-26T12:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Step active\"}\n");

                // Query DESC: active -> day 2 -> day 1
                LogQueryCriteria descCriteria = LogQueryCriteria.builder()
                                .source("execution")
                                .sortOrder("DESC")
                                .build();
                LogPageResponse descRes = service.queryLogs(descCriteria);
                assertThat(descRes.content()).hasSize(3);
                assertThat(descRes.content().get(0).message()).isEqualTo("Step active");
                assertThat(descRes.content().get(1).message()).isEqualTo("Step day 2");
                assertThat(descRes.content().get(2).message()).isEqualTo("Step day 1");

                // Query ASC: day 1 -> day 2 -> active
                LogQueryCriteria ascCriteria = LogQueryCriteria.builder()
                                .source("execution")
                                .sortOrder("ASC")
                                .build();
                LogPageResponse ascRes = service.queryLogs(ascCriteria);
                assertThat(ascRes.content()).hasSize(3);
                assertThat(ascRes.content().get(0).message()).isEqualTo("Step day 1");
                assertThat(ascRes.content().get(1).message()).isEqualTo("Step day 2");
                assertThat(ascRes.content().get(2).message()).isEqualTo("Step active");
        }

        @Test
        @DisplayName("queryLogs should exclude archives and records outside requested timestamp range")
        void testQueryLogs_excludesOutOfRange() throws IOException {
                Path arcOld = tempLogDir.resolve("application-2026-10-20-1.log.gz");
                writeGzipLines(arcOld, List.of(
                                "{\"timestamp\":\"2026-10-20T10:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Old\"}"));

                Path arcTarget = tempLogDir.resolve("application-2026-10-23-1.log.gz");
                writeGzipLines(arcTarget, List.of(
                                "{\"timestamp\":\"2026-10-23T10:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Target\"}"));

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("application")
                                .from(Instant.parse("2026-10-23T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-23T23:59:59.999Z"))
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(1);
                assertThat(response.content().get(0).message()).isEqualTo("Target");
        }

        @Test
        @DisplayName("queryLogs should gracefully skip corrupt gzip archives without crashing")
        void testQueryLogs_corruptGzipSkipped() throws IOException {
                // Valid archive
                Path arcGood = tempLogDir.resolve("auth-2026-10-25-1.log.gz");
                writeGzipLines(arcGood, List.of(
                                "{\"timestamp\":\"2026-10-25T11:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Good login\"}"));

                // Corrupt archive (raw text instead of valid gzip)
                Path arcCorrupt = tempLogDir.resolve("auth-2026-10-25-2.log.gz");
                Files.writeString(arcCorrupt, "THIS IS CORRUPT GZIP DATA NOT GZIPPED");

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("auth")
                                .from(Instant.parse("2026-10-25T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-25T23:59:59.999Z"))
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(1);
                assertThat(response.content().get(0).message()).isEqualTo("Good login");
        }

        @Test
        @DisplayName("queryLogs should skip malformed JSON lines in archive while reading valid ones")
        void testQueryLogs_malformedJsonLinesInArchive() throws IOException {
                Path arc = tempLogDir.resolve("scheduler-2026-10-25-1.log.gz");
                List<String> lines = List.of(
                                "BROKEN JSON LINE 1",
                                "{\"timestamp\":\"2026-10-25T12:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Valid job triggered\"}",
                                "BROKEN JSON LINE 2");
                writeGzipLines(arc, lines);

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("scheduler")
                                .from(Instant.parse("2026-10-25T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-25T23:59:59.999Z"))
                                .build();

                LogPageResponse response = service.queryLogs(criteria);
                assertThat(response.content()).hasSize(1);
                assertThat(response.content().get(0).message()).isEqualTo("Valid job triggered");
        }

        @Test
        @DisplayName("getNearbyEntries should discover context from historical archives")
        void testGetNearbyEntries_fromHistoricalArchive() throws IOException {
                Path arc = tempLogDir.resolve("project-management-2026-10-22-1.log.gz");
                List<String> lines = List.of(
                                "{\"timestamp\":\"2026-10-22T08:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Init 1\"}",
                                "{\"timestamp\":\"2026-10-22T08:01:00.000Z\",\"level\":\"INFO\",\"message\":\"Init 2\"}",
                                "{\"timestamp\":\"2026-10-22T08:02:00.000Z\",\"level\":\"ERROR\",\"message\":\"Target Failure\"}",
                                "{\"timestamp\":\"2026-10-22T08:03:00.000Z\",\"level\":\"INFO\",\"message\":\"Recovery 1\"}");
                writeGzipLines(arc, lines);

                Instant target = Instant.parse("2026-10-22T08:02:00.000Z");
                List<LogEntryDto> nearby = service.getNearbyEntries("project-management", target, 1);

                assertThat(nearby).isNotEmpty();
                assertThat(nearby.stream().anyMatch(e -> e.message().equals("Target Failure"))).isTrue();
        }

        @Test
        @DisplayName("exportLogs CSV should export matching records from historical archives")
        void testExportLogs_historicalArchiveExport() throws IOException {
                Path arc = tempLogDir.resolve("auth-2026-10-21-1.log.gz");
                writeGzipLines(arc, List.of(
                                "{\"timestamp\":\"2026-10-21T10:00:00.000Z\",\"level\":\"INFO\",\"message\":\"Archived logout\",\"correlationId\":\"corr-hist\"}"));

                LogQueryCriteria criteria = LogQueryCriteria.builder()
                                .source("auth")
                                .from(Instant.parse("2026-10-21T00:00:00.000Z"))
                                .to(Instant.parse("2026-10-21T23:59:59.999Z"))
                                .build();

                ByteArrayOutputStream out = new ByteArrayOutputStream();
                service.exportLogs(criteria, "csv", out);

                String csv = out.toString(StandardCharsets.UTF_8);
                assertThat(csv).contains("Archived logout");
                assertThat(csv).contains("corr-hist");
        }
}
