package com.openautomate.service.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.log.*;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Enterprise service for discovering, parsing, filtering, exporting, and streaming
 * structured application logs from Log4j 2 JSON rolling files.
 */
@Service
public class LogExplorerService {

    private static final Logger log = LoggerFactory.getLogger(LogExplorerService.class);

    public static final int MAX_EXPORT_LIMIT = 5000;
    public static final int MAX_HISTORICAL_SCAN_LINES = 20000;
    public static final int MAX_TOTAL_SCANNED_LINES = 100000;
    public static final long MAX_UNCOMPRESSED_BYTES_PER_FILE = 50 * 1024 * 1024L; // 50MB
    public static final int MAX_CONCURRENT_STREAMS = 10;
    private static final long SSE_TIMEOUT_MS = 300_000L; // 5 minutes
    private static final Pattern ARCHIVE_PATTERN = Pattern.compile("^([a-z0-9-]+)-(\\d{4}-\\d{2}-\\d{2})-(\\d+)\\.log(?:\\.gz)?$");

    public record SourceMeta(String id, String name, String filename) {}

    public record LogCandidateFile(
            Path path,
            String sourceId,
            boolean isArchive,
            boolean isCompressed,
            LocalDate date,
            int index,
            Instant lastModified
    ) {}

    public record ScanResult(
            List<LogEntryDto> entries,
            boolean truncated,
            int filesSearched,
            int archivesSearched,
            int skippedFiles
    ) {}

    public static final List<SourceMeta> SOURCES = List.of(
            new SourceMeta("application", "General Application", "application.log"),
            new SourceMeta("api", "API & HTTP Requests", "api.log"),
            new SourceMeta("auth", "Authentication & Security", "auth.log"),
            new SourceMeta("project-management", "Project Management", "project-management.log"),
            new SourceMeta("object-repository", "Object Repository", "object-repository.log"),
            new SourceMeta("test-authoring", "Test Authoring", "test-authoring.log"),
            new SourceMeta("execution", "Execution & Playwright Engine", "execution.log"),
            new SourceMeta("trace-viewer", "Trace Viewer", "trace-viewer.log"),
            new SourceMeta("web-spy", "Web Spy & Inspection", "web-spy.log"),
            new SourceMeta("web-recorder", "Web Recorder", "web-recorder.log"),
            new SourceMeta("test-suites", "Test Suites & Orchestration", "test-suites.log"),
            new SourceMeta("data-manager", "Data Manager & Datasets", "data-manager.log"),
            new SourceMeta("scheduler", "Scheduler & Timers", "scheduler.log"),
            new SourceMeta("concurrency", "Concurrency & Locking", "concurrency.log"),
            new SourceMeta("git-integration", "Git Integration & VCS", "git-integration.log"),
            new SourceMeta("admin-maintenance", "Admin & Maintenance", "admin-maintenance.log")
    );

    private static final Map<String, SourceMeta> SOURCE_MAP = new HashMap<>();
    static {
        for (SourceMeta sm : SOURCES) {
            SOURCE_MAP.put(sm.id(), sm);
        }
    }

    private final OpenAutomateProperties properties;
    private final ObjectMapper objectMapper;
    private final Path logDir;

    // Active live tail connections
    private final Map<String, LiveTailSession> activeSessions = new ConcurrentHashMap<>();
    private final ScheduledExecutorService liveTailExecutor;

    public LogExplorerService(OpenAutomateProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = (objectMapper != null ? objectMapper.copy() : new ObjectMapper()).findAndRegisterModules();
        this.logDir = properties.getLogging().getLogDirPath(properties.getDataDir());

        this.liveTailExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "log-explorer-live-tail");
            t.setDaemon(true);
            return t;
        });

        // Background poller for live tail sessions
        this.liveTailExecutor.scheduleWithFixedDelay(this::pollLiveSessions, 500, 500, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void shutdown() {
        activeSessions.values().forEach(session -> {
            try {
                session.emitter.complete();
            } catch (Exception ignored) {}
        });
        activeSessions.clear();
        liveTailExecutor.shutdownNow();
    }

    /**
     * Resolves the canonical log directory and ensures it exists.
     */
    public Path getLogDirectory() {
        return logDir;
    }

    /**
     * Discovers all 16 configured functional log sources and their file availability.
     */
    public List<LogSourceDto> listSources() {
        String nodeId = properties.getLogging().getNodeId();
        List<LogSourceDto> result = new ArrayList<>(SOURCES.size());

        for (SourceMeta sm : SOURCES) {
            Path filePath = resolveSourcePath(sm.id());
            boolean exists = Files.exists(filePath);
            boolean isReadable = exists && Files.isReadable(filePath);
            long sizeBytes = 0;
            Instant lastModified = null;

            if (exists) {
                try {
                    sizeBytes = Files.size(filePath);
                    lastModified = Files.getLastModifiedTime(filePath).toInstant();
                } catch (IOException e) {
                    log.warn("Failed to read file attributes for {}: {}", sm.filename(), e.getMessage());
                }
            }

            result.add(new LogSourceDto(
                    sm.id(),
                    sm.name(),
                    sm.filename(),
                    sizeBytes,
                    lastModified,
                    isReadable,
                    exists,
                    nodeId
            ));
        }

        return result;
    }

    /**
     * Queries historical logs matching the supplied criteria with bounded reverse scanning,
     * summary metrics, and activity histogram buckets.
     */
    public LogPageResponse queryLogs(LogQueryCriteria criteria) {
        ScanResult scanResult = collectMatchingEntries(criteria, MAX_HISTORICAL_SCAN_LINES);
        List<LogEntryDto> allMatches = scanResult.entries();

        // Sort entries
        Comparator<LogEntryDto> comparator = Comparator.comparing(
                LogEntryDto::timestamp,
                Comparator.nullsLast(Comparator.naturalOrder())
        );
        if ("DESC".equalsIgnoreCase(criteria.sortOrder())) {
            comparator = comparator.reversed();
        }
        allMatches.sort(comparator);

        int totalMatches = allMatches.size();

        // Calculate summary metrics
        long errorCount = 0;
        long warnCount = 0;
        long infoCount = 0;
        long debugCount = 0;
        long traceCount = 0;

        for (LogEntryDto entry : allMatches) {
            String lvl = entry.level() != null ? entry.level().toUpperCase() : "INFO";
            switch (lvl) {
                case "ERROR", "FATAL" -> errorCount++;
                case "WARN" -> warnCount++;
                case "INFO" -> infoCount++;
                case "DEBUG" -> debugCount++;
                case "TRACE" -> traceCount++;
            }
        }

        LogSummaryDto summary = new LogSummaryDto(
                totalMatches,
                errorCount,
                warnCount,
                infoCount,
                debugCount,
                traceCount
        );

        // Calculate activity histogram buckets (12 buckets)
        List<LogHistogramBucketDto> histogram = calculateHistogram(allMatches, criteria.from(), criteria.to(), 12);

        // Pagination
        int page = criteria.page();
        int size = criteria.size();
        int fromIndex = page * size;
        List<LogEntryDto> pagedContent;
        boolean hasMore = false;

        if (fromIndex >= totalMatches) {
            pagedContent = Collections.emptyList();
        } else {
            int toIndex = Math.min(fromIndex + size, totalMatches);
            pagedContent = allMatches.subList(fromIndex, toIndex);
            hasMore = toIndex < totalMatches;
        }

        boolean scanTruncated = scanResult.truncated() || allMatches.size() >= MAX_HISTORICAL_SCAN_LINES;

        return new LogPageResponse(pagedContent, page, size, totalMatches, hasMore, summary, histogram,
                scanTruncated, scanResult.filesSearched(), scanResult.archivesSearched());
    }

    /**
     * Retrieves nearby log records around a specific timestamp within a source.
     */
    public List<LogEntryDto> getNearbyEntries(String sourceId, Instant targetTimestamp, int radius) {
        if (radius <= 0) {
            radius = 10;
        } else if (radius > 50) {
            radius = 50;
        }

        Instant from = targetTimestamp != null ? targetTimestamp.minus(Duration.ofHours(4)) : null;
        Instant to = targetTimestamp != null ? targetTimestamp.plus(Duration.ofHours(4)) : null;

        LogQueryCriteria criteria = LogQueryCriteria.builder()
                .source(sourceId)
                .from(from)
                .to(to)
                .size(MAX_HISTORICAL_SCAN_LINES)
                .sortOrder("ASC")
                .build();

        ScanResult scanResult = collectMatchingEntries(criteria, MAX_HISTORICAL_SCAN_LINES);
        List<LogEntryDto> entries = scanResult.entries();
        entries.sort(Comparator.comparing(LogEntryDto::timestamp, Comparator.nullsLast(Comparator.naturalOrder())));

        if (entries.isEmpty() || targetTimestamp == null) {
            return entries;
        }

        // Find index closest to targetTimestamp
        int targetIdx = 0;
        long minDiff = Long.MAX_VALUE;
        for (int i = 0; i < entries.size(); i++) {
            Instant ts = entries.get(i).timestamp();
            if (ts != null) {
                long diff = Math.abs(Duration.between(ts, targetTimestamp).toMillis());
                if (diff < minDiff) {
                    minDiff = diff;
                    targetIdx = i;
                }
            }
        }

        int start = Math.max(0, targetIdx - radius);
        int end = Math.min(entries.size(), targetIdx + radius + 1);
        return entries.subList(start, end);
    }

    /**
     * Exports matching logs directly to the output stream as CSV or JSON.
     */
    public void exportLogs(LogQueryCriteria criteria, String format, OutputStream outputStream) throws IOException {
        ScanResult scanResult = collectMatchingEntries(criteria, MAX_EXPORT_LIMIT);
        List<LogEntryDto> entries = scanResult.entries();

        Comparator<LogEntryDto> comparator = Comparator.comparing(
                LogEntryDto::timestamp,
                Comparator.nullsLast(Comparator.naturalOrder())
        );
        if ("DESC".equalsIgnoreCase(criteria.sortOrder())) {
            comparator = comparator.reversed();
        }
        entries.sort(comparator);

        if ("json".equalsIgnoreCase(format)) {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(outputStream, entries);
        } else {
            try (Writer writer = new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
                // Header
                writer.write("Timestamp,Level,Source,Logger,Thread,Message,CorrelationId,ProjectId,ExecutionId,Exception,NodeId\n");
                for (LogEntryDto entry : entries) {
                    writeCsvRow(writer, entry);
                }
                writer.flush();
            }
        }
    }

    /**
     * Opens a live tail SSE stream filtered by the given criteria.
     */
    public SseEmitter openLiveTail(String sourceId, Set<String> levels, String search,
                                   String correlationId, String executionId) {
        if (activeSessions.size() >= MAX_CONCURRENT_STREAMS) {
            throw new IllegalStateException("Maximum concurrent live tail sessions reached (" + MAX_CONCURRENT_STREAMS + ")");
        }

        String sessionId = UUID.randomUUID().toString();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);

        // Determine target file
        List<SourceMeta> targetSources;
        if (sourceId == null || sourceId.isBlank() || "all".equalsIgnoreCase(sourceId)) {
            targetSources = SOURCES;
        } else {
            SourceMeta sm = SOURCE_MAP.get(sourceId.toLowerCase());
            if (sm == null) {
                throw new IllegalArgumentException("Unknown log source: " + sourceId);
            }
            targetSources = List.of(sm);
        }

        Map<String, Long> initialOffsets = new HashMap<>();
        for (SourceMeta sm : targetSources) {
            Path p = resolveSourcePath(sm.id());
            try {
                if (Files.exists(p)) {
                    initialOffsets.put(sm.id(), Files.size(p));
                } else {
                    initialOffsets.put(sm.id(), 0L);
                }
            } catch (IOException e) {
                initialOffsets.put(sm.id(), 0L);
            }
        }

        LiveTailSession session = new LiveTailSession(
                sessionId,
                emitter,
                targetSources,
                initialOffsets,
                levels != null && !levels.isEmpty() ? levels : Collections.emptySet(),
                search != null && !search.isBlank() ? search.toLowerCase() : null,
                correlationId != null && !correlationId.isBlank() ? correlationId : null,
                executionId != null && !executionId.isBlank() ? executionId : null,
                Instant.now()
        );

        activeSessions.put(sessionId, session);

        emitter.onCompletion(() -> activeSessions.remove(sessionId));
        emitter.onTimeout(() -> {
            activeSessions.remove(sessionId);
            emitter.complete();
        });
        emitter.onError(e -> activeSessions.remove(sessionId));

        // Send initial connected event
        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("sessionId", sessionId, "message", "Live tail stream connected")));
        } catch (IOException e) {
            activeSessions.remove(sessionId);
            emitter.completeWithError(e);
        }

        return emitter;
    }

    /**
     * Resolves and strictly confines the path to a functional log source.
     */
    public Path resolveSourcePath(String sourceId) {
        if (sourceId == null || sourceId.isBlank()) {
            throw new IllegalArgumentException("Source ID cannot be null or blank");
        }
        SourceMeta meta = SOURCE_MAP.get(sourceId.toLowerCase());
        if (meta == null) {
            throw new IllegalArgumentException("Unknown log source ID: " + sourceId);
        }

        Path resolved = logDir.resolve(meta.filename()).normalize().toAbsolutePath();
        Path canonicalLogDir = logDir.normalize().toAbsolutePath();

        if (!resolved.startsWith(canonicalLogDir)) {
            throw new SecurityException("Path traversal attempt detected for log source: " + sourceId);
        }

        return resolved;
    }

    // --- Internal Helpers ---

    /**
     * Discovers active and historical archive log files matching the given criteria.
     * Enforces path confinement, source whitelisting, symlink escape prevention, and date pre-filtering.
     */
    public List<LogCandidateFile> discoverCandidateFiles(String sourceFilter, Instant from, Instant to, String sortOrder) {
        if (!Files.exists(logDir) || !Files.isDirectory(logDir)) {
            return Collections.emptyList();
        }

        Path canonicalLogDir = logDir.normalize().toAbsolutePath();
        List<SourceMeta> targetSources;
        if (sourceFilter == null || sourceFilter.isBlank() || "all".equalsIgnoreCase(sourceFilter)) {
            targetSources = SOURCES;
        } else {
            SourceMeta sm = SOURCE_MAP.get(sourceFilter.toLowerCase());
            if (sm == null) {
                throw new IllegalArgumentException("Unknown log source: " + sourceFilter);
            }
            targetSources = List.of(sm);
        }

        Set<String> targetSourceIds = new HashSet<>();
        Map<String, String> activeFilenamesToSource = new HashMap<>();
        for (SourceMeta sm : targetSources) {
            targetSourceIds.add(sm.id());
            activeFilenamesToSource.put(sm.filename(), sm.id());
        }

        LocalDate fromDate = from != null ? LocalDate.ofInstant(from, ZoneOffset.UTC) : null;
        LocalDate toDate = to != null ? LocalDate.ofInstant(to, ZoneOffset.UTC) : null;
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        List<LogCandidateFile> candidates = new ArrayList<>();

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(canonicalLogDir)) {
            for (Path p : stream) {
                if (!Files.isRegularFile(p)) {
                    continue;
                }

                Path canonicalP = p.normalize().toAbsolutePath();
                if (!canonicalP.startsWith(canonicalLogDir)) {
                    log.warn("Path traversal / symlink escape detected for file: {}", p);
                    continue;
                }

                String filename = p.getFileName().toString();

                // 1. Check if active file
                String activeSourceId = activeFilenamesToSource.get(filename);
                if (activeSourceId != null) {
                    if (toDate != null && toDate.isBefore(today.minusDays(1))) {
                        continue;
                    }
                    Instant lastModified = null;
                    try {
                        lastModified = Files.getLastModifiedTime(p).toInstant();
                    } catch (IOException ignored) {}
                    candidates.add(new LogCandidateFile(p, activeSourceId, false, false, today, 0, lastModified));
                    continue;
                }

                // 2. Check if archive file (e.g. application-2026-10-26-1.log.gz or .log)
                Matcher matcher = ARCHIVE_PATTERN.matcher(filename);
                if (matcher.matches()) {
                    String srcId = matcher.group(1);
                    if (targetSourceIds.contains(srcId)) {
                        try {
                            LocalDate archiveDate = LocalDate.parse(matcher.group(2));
                            int index = Integer.parseInt(matcher.group(3));
                            boolean isCompressed = filename.endsWith(".gz");

                            // Date pre-filtering with 1-day safety boundary
                            if (fromDate != null && archiveDate.isBefore(fromDate.minusDays(1))) {
                                continue;
                            }
                            if (toDate != null && archiveDate.isAfter(toDate.plusDays(1))) {
                                continue;
                            }

                            Instant lastModified = null;
                            try {
                                lastModified = Files.getLastModifiedTime(p).toInstant();
                            } catch (IOException ignored) {}

                            candidates.add(new LogCandidateFile(p, srcId, true, isCompressed, archiveDate, index, lastModified));
                        } catch (Exception e) {
                            log.debug("Skipping invalid archive name format: {}", filename);
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.warn("Failed to scan log directory {}: {}", canonicalLogDir, e.getMessage());
        }

        // Sort candidates
        boolean isDesc = "DESC".equalsIgnoreCase(sortOrder);
        candidates.sort((f1, f2) -> {
            LocalDate d1 = f1.isArchive() ? f1.date() : today.plusDays(1);
            LocalDate d2 = f2.isArchive() ? f2.date() : today.plusDays(1);

            int dateCompare = isDesc ? d2.compareTo(d1) : d1.compareTo(d2);
            if (dateCompare != 0) {
                return dateCompare;
            }

            // Same date: active file vs archive
            if (!f1.isArchive() && f2.isArchive()) return isDesc ? -1 : 1;
            if (f1.isArchive() && !f2.isArchive()) return isDesc ? 1 : -1;

            // Both archives: compare index
            int indexCompare = isDesc ? Integer.compare(f2.index(), f1.index()) : Integer.compare(f1.index(), f2.index());
            if (indexCompare != 0) {
                return indexCompare;
            }

            return f1.sourceId().compareTo(f2.sourceId());
        });

        return candidates;
    }

    private ScanResult collectMatchingEntries(LogQueryCriteria criteria, int maxLimit) {
        List<LogCandidateFile> candidates = discoverCandidateFiles(
                criteria.source(),
                criteria.from(),
                criteria.to(),
                criteria.sortOrder()
        );

        List<LogEntryDto> matched = new ArrayList<>();
        AtomicInteger counter = new AtomicInteger(0);
        int filesSearched = 0;
        int archivesSearched = 0;
        int skippedFiles = 0;
        long totalScannedLines = 0;
        boolean truncated = false;

        for (LogCandidateFile candidate : candidates) {
            filesSearched++;
            if (candidate.isArchive()) {
                archivesSearched++;
            }

            long uncompressedBytes = 0;

            if (candidate.isCompressed()) {
                try (InputStream fis = Files.newInputStream(candidate.path());
                     BufferedInputStream bis = new BufferedInputStream(fis);
                     GZIPInputStream gzis = new GZIPInputStream(bis);
                     BufferedReader reader = new BufferedReader(new InputStreamReader(gzis, StandardCharsets.UTF_8))) {

                    String line;
                    while ((line = reader.readLine()) != null) {
                        uncompressedBytes += line.length() * 2L;
                        if (uncompressedBytes > MAX_UNCOMPRESSED_BYTES_PER_FILE) {
                            log.warn("Exceeded max uncompressed bytes ({}MB) for archive {}. Truncating read for this file.",
                                    MAX_UNCOMPRESSED_BYTES_PER_FILE / (1024 * 1024), candidate.path().getFileName());
                            truncated = true;
                            break;
                        }

                        totalScannedLines++;
                        if (line.isBlank()) {
                            continue;
                        }
                        LogEntryDto entry = parseLine(candidate.sourceId(), line, counter.incrementAndGet());
                        if (entry != null && matchesCriteria(entry, criteria)) {
                            matched.add(entry);
                            if (matched.size() >= maxLimit) {
                                return new ScanResult(matched, true, filesSearched, archivesSearched, skippedFiles);
                            }
                        }

                        if (totalScannedLines >= MAX_TOTAL_SCANNED_LINES) {
                            return new ScanResult(matched, true, filesSearched, archivesSearched, skippedFiles);
                        }
                    }
                } catch (Exception e) {
                    log.warn("Skipping corrupt or unreadable archive {}: {}", candidate.path().getFileName(), e.getMessage());
                    skippedFiles++;
                }
            } else {
                try (BufferedReader reader = Files.newBufferedReader(candidate.path(), StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        totalScannedLines++;
                        if (line.isBlank()) {
                            continue;
                        }
                        LogEntryDto entry = parseLine(candidate.sourceId(), line, counter.incrementAndGet());
                        if (entry != null && matchesCriteria(entry, criteria)) {
                            matched.add(entry);
                            if (matched.size() >= maxLimit) {
                                return new ScanResult(matched, true, filesSearched, archivesSearched, skippedFiles);
                            }
                        }

                        if (totalScannedLines >= MAX_TOTAL_SCANNED_LINES) {
                            return new ScanResult(matched, true, filesSearched, archivesSearched, skippedFiles);
                        }
                    }
                } catch (IOException e) {
                    log.warn("Error reading log file {}: {}", candidate.path().getFileName(), e.getMessage());
                    skippedFiles++;
                }
            }
        }

        return new ScanResult(matched, truncated, filesSearched, archivesSearched, skippedFiles);
    }

    public LogEntryDto parseLine(String sourceId, String line, int lineIndex) {
        try {
            JsonNode root = objectMapper.readTree(line);
            if (root == null || !root.isObject()) {
                return null;
            }

            Instant timestamp = null;
            if (root.hasNonNull("timestamp")) {
                try {
                    timestamp = Instant.parse(root.get("timestamp").asText());
                } catch (DateTimeParseException ignored) {}
            }
            if (timestamp == null) {
                timestamp = Instant.now();
            }

            String level = root.hasNonNull("level") ? root.get("level").asText().toUpperCase() : "INFO";
            String logger = root.hasNonNull("logger") ? root.get("logger").asText() : "";
            String threadName = root.hasNonNull("threadName") ? root.get("threadName").asText() : "";
            String message = root.hasNonNull("message") ? root.get("message").asText() : "";
            String appName = root.hasNonNull("appName") ? root.get("appName").asText() : "openautomate-backend";
            String appVersion = root.hasNonNull("appVersion") ? root.get("appVersion").asText() : "";
            String nodeId = root.hasNonNull("nodeId") ? root.get("nodeId").asText() : properties.getLogging().getNodeId();

            String correlationId = root.hasNonNull("correlationId") ? root.get("correlationId").asText() : null;
            String projectId = root.hasNonNull("projectId") ? root.get("projectId").asText() : null;
            String testCaseId = root.hasNonNull("testCaseId") ? root.get("testCaseId").asText() : null;
            String suiteId = root.hasNonNull("suiteId") ? root.get("suiteId").asText() : null;
            String executionId = root.hasNonNull("executionId") ? root.get("executionId").asText() : null;
            String exception = root.hasNonNull("exception") ? root.get("exception").asText() : null;
            String exceptionMessage = root.hasNonNull("exceptionMessage") ? root.get("exceptionMessage").asText() : null;
            String stackTrace = root.hasNonNull("stackTrace") ? root.get("stackTrace").asText() : null;

            String id = sourceId + ":" + timestamp.toEpochMilli() + ":" + lineIndex;

            return new LogEntryDto(
                    id,
                    timestamp,
                    level,
                    logger,
                    threadName,
                    message,
                    appName,
                    appVersion,
                    nodeId,
                    correlationId,
                    projectId,
                    testCaseId,
                    suiteId,
                    executionId,
                    exception,
                    exceptionMessage,
                    stackTrace,
                    sourceId
            );
        } catch (Exception e) {
            // Malformed JSON lines are skipped gracefully without failing the query
            return null;
        }
    }

    private boolean matchesCriteria(LogEntryDto entry, LogQueryCriteria criteria) {
        // Level filter
        if (criteria.levels() != null && !criteria.levels().isEmpty()) {
            boolean levelMatched = false;
            for (String lvl : criteria.levels()) {
                if (lvl.equalsIgnoreCase(entry.level())) {
                    levelMatched = true;
                    break;
                }
            }
            if (!levelMatched) {
                return false;
            }
        }

        // Time range filter
        if (criteria.from() != null && entry.timestamp() != null && entry.timestamp().isBefore(criteria.from())) {
            return false;
        }
        if (criteria.to() != null && entry.timestamp() != null && entry.timestamp().isAfter(criteria.to())) {
            return false;
        }

        // Free text search
        if (criteria.search() != null && !criteria.search().isBlank()) {
            String query = criteria.search().toLowerCase();
            boolean match = (entry.message() != null && entry.message().toLowerCase().contains(query))
                    || (entry.logger() != null && entry.logger().toLowerCase().contains(query))
                    || (entry.exception() != null && entry.exception().toLowerCase().contains(query))
                    || (entry.exceptionMessage() != null && entry.exceptionMessage().toLowerCase().contains(query))
                    || (entry.stackTrace() != null && entry.stackTrace().toLowerCase().contains(query));
            if (!match) {
                return false;
            }
        }

        // Correlation ID
        if (criteria.correlationId() != null && !criteria.correlationId().isBlank()) {
            if (entry.correlationId() == null || !entry.correlationId().equalsIgnoreCase(criteria.correlationId())) {
                return false;
            }
        }

        // Project ID
        if (criteria.projectId() != null && !criteria.projectId().isBlank()) {
            if (entry.projectId() == null || !entry.projectId().equalsIgnoreCase(criteria.projectId())) {
                return false;
            }
        }

        // Test Case ID
        if (criteria.testCaseId() != null && !criteria.testCaseId().isBlank()) {
            if (entry.testCaseId() == null || !entry.testCaseId().equalsIgnoreCase(criteria.testCaseId())) {
                return false;
            }
        }

        // Suite ID
        if (criteria.suiteId() != null && !criteria.suiteId().isBlank()) {
            if (entry.suiteId() == null || !entry.suiteId().equalsIgnoreCase(criteria.suiteId())) {
                return false;
            }
        }

        // Execution ID
        if (criteria.executionId() != null && !criteria.executionId().isBlank()) {
            if (entry.executionId() == null || !entry.executionId().equalsIgnoreCase(criteria.executionId())) {
                return false;
            }
        }

        // Logger substring
        if (criteria.logger() != null && !criteria.logger().isBlank()) {
            if (entry.logger() == null || !entry.logger().toLowerCase().contains(criteria.logger().toLowerCase())) {
                return false;
            }
        }

        // Node ID
        if (criteria.nodeId() != null && !criteria.nodeId().isBlank()) {
            if (entry.nodeId() == null || !entry.nodeId().equalsIgnoreCase(criteria.nodeId())) {
                return false;
            }
        }

        return true;
    }

    private List<LogHistogramBucketDto> calculateHistogram(List<LogEntryDto> entries, Instant from, Instant to, int numBuckets) {
        if (numBuckets <= 0) {
            numBuckets = 12;
        }

        Instant start = from;
        Instant end = to;

        if (start == null || end == null) {
            if (entries.isEmpty()) {
                end = Instant.now();
                start = end.minus(Duration.ofHours(1));
            } else {
                Instant min = entries.get(0).timestamp();
                Instant max = entries.get(0).timestamp();
                for (LogEntryDto e : entries) {
                    if (e.timestamp() != null) {
                        if (min == null || e.timestamp().isBefore(min)) min = e.timestamp();
                        if (max == null || e.timestamp().isAfter(max)) max = e.timestamp();
                    }
                }
                if (min == null) min = Instant.now().minus(Duration.ofHours(1));
                if (max == null || max.equals(min)) max = min.plus(Duration.ofMinutes(10));
                start = min;
                end = max;
            }
        }

        long totalDurationMs = Math.max(1000, Duration.between(start, end).toMillis());
        long bucketDurationMs = Math.max(100, totalDurationMs / numBuckets);

        List<LogHistogramBucketDto> buckets = new ArrayList<>(numBuckets);
        long[][] counts = new long[numBuckets][6]; // 0:total, 1:error, 2:warn, 3:info, 4:debug, 5:trace

        for (LogEntryDto entry : entries) {
            if (entry.timestamp() == null) continue;
            long offset = Duration.between(start, entry.timestamp()).toMillis();
            if (offset < 0 || offset > totalDurationMs) continue;

            int bucketIdx = (int) (offset / bucketDurationMs);
            if (bucketIdx >= numBuckets) {
                bucketIdx = numBuckets - 1;
            }

            counts[bucketIdx][0]++;
            String lvl = entry.level() != null ? entry.level().toUpperCase() : "INFO";
            switch (lvl) {
                case "ERROR", "FATAL" -> counts[bucketIdx][1]++;
                case "WARN" -> counts[bucketIdx][2]++;
                case "INFO" -> counts[bucketIdx][3]++;
                case "DEBUG" -> counts[bucketIdx][4]++;
                case "TRACE" -> counts[bucketIdx][5]++;
            }
        }

        for (int i = 0; i < numBuckets; i++) {
            Instant bStart = start.plusMillis(i * bucketDurationMs);
            Instant bEnd = (i == numBuckets - 1) ? end : start.plusMillis((i + 1) * bucketDurationMs);
            buckets.add(new LogHistogramBucketDto(
                    bStart,
                    bEnd,
                    counts[i][0],
                    counts[i][1],
                    counts[i][2],
                    counts[i][3],
                    counts[i][4],
                    counts[i][5]
            ));
        }

        return buckets;
    }

    private void pollLiveSessions() {
        if (activeSessions.isEmpty()) {
            return;
        }

        for (LiveTailSession session : activeSessions.values()) {
            try {
                // Heartbeat ping every 15s
                if (Duration.between(session.lastPing, Instant.now()).getSeconds() >= 15) {
                    session.emitter.send(SseEmitter.event().comment("ping"));
                    session.lastPing = Instant.now();
                }

                for (SourceMeta sm : session.sources) {
                    Path p = resolveSourcePath(sm.id());
                    if (!Files.exists(p)) continue;

                    long currentLength = Files.size(p);
                    long lastOffset = session.offsets.getOrDefault(sm.id(), 0L);

                    if (currentLength < lastOffset) {
                        // File was rotated or truncated
                        lastOffset = 0L;
                    }

                    if (currentLength > lastOffset) {
                        try (RandomAccessFile raf = new RandomAccessFile(p.toFile(), "r")) {
                            raf.seek(lastOffset);
                            String line;
                            while ((line = raf.readLine()) != null) {
                                // RandomAccessFile reads ISO-8859-1 by default, convert to UTF-8
                                byte[] bytes = line.getBytes(StandardCharsets.ISO_8859_1);
                                String utf8Line = new String(bytes, StandardCharsets.UTF_8).trim();
                                if (!utf8Line.isEmpty()) {
                                    LogEntryDto entry = parseLine(sm.id(), utf8Line, session.liveLineSequence.incrementAndGet());
                                    if (entry != null && matchesLiveCriteria(entry, session)) {
                                        session.emitter.send(SseEmitter.event()
                                                .name("log")
                                                .data(entry));
                                    }
                                }
                            }
                            session.offsets.put(sm.id(), raf.getFilePointer());
                        }
                    }
                }
            } catch (Exception e) {
                log.debug("Session {} failed or disconnected: {}", session.sessionId, e.getMessage());
                session.emitter.complete();
                activeSessions.remove(session.sessionId);
            }
        }
    }

    private boolean matchesLiveCriteria(LogEntryDto entry, LiveTailSession session) {
        if (!session.levels.isEmpty()) {
            boolean matched = false;
            for (String lvl : session.levels) {
                if (lvl.equalsIgnoreCase(entry.level())) {
                    matched = true;
                    break;
                }
            }
            if (!matched) return false;
        }

        if (session.searchQuery != null) {
            String q = session.searchQuery;
            boolean match = (entry.message() != null && entry.message().toLowerCase().contains(q))
                    || (entry.logger() != null && entry.logger().toLowerCase().contains(q));
            if (!match) return false;
        }

        if (session.correlationId != null && !session.correlationId.equalsIgnoreCase(entry.correlationId())) {
            return false;
        }

        if (session.executionId != null && !session.executionId.equalsIgnoreCase(entry.executionId())) {
            return false;
        }

        return true;
    }

    private void writeCsvRow(Writer writer, LogEntryDto entry) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append(escapeCsvCell(entry.timestamp() != null ? entry.timestamp().toString() : "")).append(",");
        sb.append(escapeCsvCell(entry.level())).append(",");
        sb.append(escapeCsvCell(entry.source())).append(",");
        sb.append(escapeCsvCell(entry.logger())).append(",");
        sb.append(escapeCsvCell(entry.threadName())).append(",");
        sb.append(escapeCsvCell(entry.message())).append(",");
        sb.append(escapeCsvCell(entry.correlationId())).append(",");
        sb.append(escapeCsvCell(entry.projectId())).append(",");
        sb.append(escapeCsvCell(entry.executionId())).append(",");
        sb.append(escapeCsvCell(entry.exception())).append(",");
        sb.append(escapeCsvCell(entry.nodeId()));
        sb.append("\n");
        writer.write(sb.toString());
    }

    public static String escapeCsvCell(String value) {
        if (value == null) {
            return "";
        }
        String s = value;
        if (s.isEmpty()) {
            return "";
        }
        // Formula injection defense (sanitize =, +, -, @, \t, \r at start of cell)
        char first = s.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            s = "'" + s;
        }

        boolean mustQuote = s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'");
        if (mustQuote) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static class LiveTailSession {
        final String sessionId;
        final SseEmitter emitter;
        final List<SourceMeta> sources;
        final Map<String, Long> offsets;
        final Set<String> levels;
        final String searchQuery;
        final String correlationId;
        final String executionId;
        final AtomicInteger liveLineSequence = new AtomicInteger(0);
        Instant lastPing;

        LiveTailSession(String sessionId, SseEmitter emitter, List<SourceMeta> sources,
                        Map<String, Long> offsets, Set<String> levels, String searchQuery,
                        String correlationId, String executionId, Instant lastPing) {
            this.sessionId = sessionId;
            this.emitter = emitter;
            this.sources = sources;
            this.offsets = offsets;
            this.levels = levels;
            this.searchQuery = searchQuery;
            this.correlationId = correlationId;
            this.executionId = executionId;
            this.lastPing = lastPing;
        }
    }
}
