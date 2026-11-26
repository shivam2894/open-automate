package com.openautomate.service.execution;

import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.LocatorAttempt;
import com.openautomate.model.execution.ScreenshotArtifact;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.TraceCaptureStatus;
import com.openautomate.model.execution.VideoArtifact;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.*;
import com.openautomate.service.storage.ArtifactStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service managing persistent storage and retrieval of individual test execution reports.
 * Persists operational records, step results, locator evaluation attempts, and artifact metadata
 * directly to PostgreSQL in Stage 8B, while generating derivative JSON and HTML exports.
 */
@Service
public class ExecutionReportFilesystemService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionReportFilesystemService.class);
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private static final int MAX_DISCOVERED_HISTORY = 100;

    private final ArtifactStorageService storageService;
    private final ExecutionReportExporter reportExporter;
    private final ExecutionJpaRepository executionRepository;
    private final ProjectJpaRepository projectRepository;

    private final tools.jackson.databind.ObjectMapper yamlMapper = tools.jackson.dataformat.yaml.YAMLMapper.builder()
            .disable(tools.jackson.databind.cfg.DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    // In-memory cache of active or recent execution results: executionId -> ExecutionResult
    private final ConcurrentHashMap<String, ExecutionResult> inMemoryExecutions = new ConcurrentHashMap<>();

    public ExecutionReportFilesystemService(ArtifactStorageService storageService,
                                            ExecutionReportExporter reportExporter) {
        this(storageService, reportExporter, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ExecutionReportFilesystemService(ArtifactStorageService storageService,
                                            ExecutionReportExporter reportExporter,
                                            ExecutionJpaRepository executionRepository,
                                            ProjectJpaRepository projectRepository) {
        this.storageService = storageService;
        this.reportExporter = reportExporter;
        this.executionRepository = executionRepository;
        this.projectRepository = projectRepository;
    }

    /**
     * Records or updates live execution state in memory during test run.
     */
    public void recordExecutionState(ExecutionResult result) {
        if (result != null && result.getExecutionId() != null) {
            inMemoryExecutions.put(result.getExecutionId(), result);
        }
    }

    public void clearCache() {
        inMemoryExecutions.clear();
    }

    /**
     * Persists terminal execution result and all child records (steps, locator attempts, artifacts)
     * directly into PostgreSQL in an atomic transaction, and exports report.yaml / report.json / report.html.
     */
    @Transactional
    public void saveExecutionReport(Path projectPath, ExecutionResult result) {
        if (result == null || result.getExecutionId() == null) {
            return;
        }
        recordExecutionState(result);
        String executionId = result.getExecutionId();
        String projectId = result.getProjectId();

        StoredArtifactMetadata jsonMeta = null;
        StoredArtifactMetadata htmlMeta = null;

        // Export report.yaml, report.json and report.html derivative files to persistent storage (skip during QUEUED state)
        if (storageService != null && reportExporter != null && projectPath != null && result.getStatus() != ExecutionStatus.QUEUED) {
            try {
                byte[] yamlBytes = yamlMapper.writeValueAsBytes(result);
                storageService.storeArtifact(projectPath, projectId, executionId, "report.yaml", yamlBytes);

                String jsonContent = reportExporter.exportExecutionToJson(result);
                byte[] jsonBytes = jsonContent.getBytes(StandardCharsets.UTF_8);
                jsonMeta = storageService.storeArtifact(projectPath, projectId, executionId, "report.json", jsonBytes);
                result.setJsonReportPath("report.json");

                String htmlContent = reportExporter.exportExecutionToHtml(result);
                byte[] htmlBytes = htmlContent.getBytes(StandardCharsets.UTF_8);
                htmlMeta = storageService.storeArtifact(projectPath, projectId, executionId, "report.html", htmlBytes);
                result.setHtmlReportPath("report.html");
            } catch (Exception ex) {
                log.error("Failed to generate report export files for execution {}: {}", executionId, ex.getMessage(), ex);
            }
        }

        // Build and save PostgreSQL entity hierarchy if repositories are available
        if (executionRepository != null && projectRepository != null && projectId != null) {
            ProjectEntity project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new ProjectNotFoundException("Project not found in PostgreSQL: " + projectId));

            Optional<ExecutionEntity> existingOpt = executionRepository.findByIdForShare(executionId);
            ExecutionEntity entity;
            if (existingOpt.isPresent()) {
                entity = existingOpt.get();
                if (result.getClaimGeneration() > 0 && entity.getClaimGeneration() > result.getClaimGeneration()) {
                    throw new StaleWorkerFencedException(executionId, result.getClaimGeneration(), entity.getClaimGeneration());
                }
                entity.updateFromModel(result);
            } else {
                entity = ExecutionEntity.fromModel(result, project);
            }

            // Step results and locator attempts: upsert cleanly by invocationId or executionSeq
            if (result.getStepResults() != null) {
                Map<Integer, StepExecutionResultEntity> existingBySeq = entity.getStepResults() != null
                        ? entity.getStepResults().stream()
                                .collect(Collectors.toMap(
                                        s -> s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex(),
                                        s -> s,
                                        (a, b) -> b))
                        : new HashMap<>();
                List<StepExecutionResult> orderedSteps = new ArrayList<>(result.getStepResults());
                orderedSteps.sort(Comparator.comparingInt(s -> s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex()));
                for (StepExecutionResult step : orderedSteps) {
                    int seq = step.getExecutionSeq() > 0 ? step.getExecutionSeq() : step.getStepIndex();
                    if (!existingBySeq.containsKey(seq)) {
                        if (step.getClaimGeneration() <= 0 && result.getClaimGeneration() > 0) {
                            step.setClaimGeneration(result.getClaimGeneration());
                        }
                        StepExecutionResultEntity stepEntity = StepExecutionResultEntity.fromModel(step, entity);
                        entity.getStepResults().add(stepEntity);
                        existingBySeq.put(seq, stepEntity);
                    }
                }
            }
            executionRepository.saveAndFlush(entity);

            // Artifact metadata (Screenshots & Traces): add only if not already attached
            if (result.getScreenshots() != null && entity.getArtifacts() != null) {
                Set<String> existingFilenames = entity.getArtifacts().stream()
                        .map(ExecutionArtifactEntity::getFilename)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                for (ScreenshotArtifact screenshot : result.getScreenshots()) {
                    if (screenshot.getStorageKey() != null && screenshot.getFileSizeBytes() > 0
                            && !existingFilenames.contains(screenshot.getFilename())) {
                        if (screenshot.getSha256Hash() == null && projectPath != null && storageService != null) {
                            try {
                                Path p = storageService.resolveExecutionArtifactPath(projectPath, projectId, executionId, screenshot.getStorageKey());
                                if (Files.exists(p)) {
                                    screenshot.setSha256Hash(storageService.computeSha256(p));
                                }
                            } catch (Exception ignored) {}
                        }
                        ExecutionArtifactEntity artifactEntity = ExecutionArtifactEntity.fromScreenshot(screenshot, entity);
                        entity.getArtifacts().add(artifactEntity);
                        existingFilenames.add(screenshot.getFilename());
                    }
                }
            }
            if (result.getTraceArtifact() != null && result.getTraceArtifact().getStatus() == TraceCaptureStatus.RECORDED
                    && entity.getArtifacts() != null) {
                boolean hasTrace = entity.getArtifacts().stream()
                        .anyMatch(a -> "TRACE".equalsIgnoreCase(a.getArtifactType()));
                if (!hasTrace) {
                    if (result.getTraceArtifact().getSha256Hash() == null && projectPath != null && storageService != null) {
                        try {
                            Path p = storageService.resolveExecutionArtifactPath(projectPath, projectId, executionId, result.getTraceArtifact().getStorageKey());
                            if (Files.exists(p)) {
                                result.getTraceArtifact().setSha256Hash(storageService.computeSha256(p));
                            }
                        } catch (Exception ignored) {}
                    }
                    ExecutionArtifactEntity traceEntity = ExecutionArtifactEntity.fromTrace(result.getTraceArtifact(), entity);
                    if (traceEntity != null) {
                        entity.getArtifacts().add(traceEntity);
                    }
                }
            }

            // Video artifacts: add if not already attached and file exists locally
            if (result.getVideoArtifacts() != null && entity.getArtifacts() != null) {
                Set<String> existingFilenames = entity.getArtifacts().stream()
                        .map(ExecutionArtifactEntity::getFilename)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                for (VideoArtifact video : result.getVideoArtifacts()) {
                    if (video.getFilename() != null && !existingFilenames.contains(video.getFilename())) {
                        if (projectPath != null && storageService != null && video.getStorageKey() != null) {
                            try {
                                Path videoFilePath = storageService.resolveExecutionArtifactPath(projectPath, projectId, executionId, video.getStorageKey());
                                if (!Files.exists(videoFilePath) || Files.size(videoFilePath) == 0) {
                                    log.warn("Video artifact file missing or empty at {}. Skipping registration.", videoFilePath);
                                    if (Boolean.TRUE.equals(result.getRecordVideo()) && BrowserVideoManager.PRIMARY_VIDEO_FILENAME.equals(video.getFilename())) {
                                        throw new IllegalStateException("Mandatory video artifact file is missing or empty on disk: " + videoFilePath);
                                    }
                                    continue;
                                }
                            } catch (Exception ex) {
                                if (Boolean.TRUE.equals(result.getRecordVideo()) && BrowserVideoManager.PRIMARY_VIDEO_FILENAME.equals(video.getFilename())) {
                                    throw ex instanceof RuntimeException rex ? rex : new IllegalStateException(ex);
                                }
                                log.warn("Failed to verify video artifact file existence at {}: {}", video.getStorageKey(), ex.getMessage());
                                continue;
                            }
                        }
                        ExecutionArtifactEntity videoEntity = ExecutionArtifactEntity.fromVideo(video, entity);
                        if (videoEntity != null) {
                            entity.getArtifacts().add(videoEntity);
                            existingFilenames.add(video.getFilename());
                        }
                    }
                }
            }

            // Report artifacts (JSON and HTML)
            if (entity.getArtifacts() != null) {
                Set<String> existingTypes = entity.getArtifacts().stream()
                        .map(ExecutionArtifactEntity::getArtifactType)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                if (jsonMeta != null && !existingTypes.contains("REPORT_JSON")) {
                    entity.getArtifacts().add(ExecutionArtifactEntity.fromReport(
                            "REPORT_JSON", "report.json", "report.json", jsonMeta.getContentType(), jsonMeta.getFileSizeBytes(), jsonMeta.getSha256Hash(), entity));
                }
                if (htmlMeta != null && !existingTypes.contains("REPORT_HTML")) {
                    entity.getArtifacts().add(ExecutionArtifactEntity.fromReport(
                            "REPORT_HTML", "report.html", "report.html", htmlMeta.getContentType(), htmlMeta.getFileSizeBytes(), htmlMeta.getSha256Hash(), entity));
                }
            }

            executionRepository.save(entity);
            log.info("Persisted execution '{}' (status: {}) with {} artifacts to PostgreSQL",
                    executionId, result.getStatus(), entity.getArtifacts().size());
        }
    }

    /**
     * Retrieves an execution result by ID, checking in-memory state first, then PostgreSQL.
     */
    @Transactional(readOnly = true)
    public ExecutionResult getExecution(Path projectPath, String projectId, String executionId) {
        validateExecutionId(executionId);

        if (executionRepository != null) {
            Optional<ExecutionEntity> dbOpt = executionRepository.findByIdWithDetails(executionId)
                    .filter(e -> projectId.equals(e.getProject().getId()));
            if (dbOpt.isPresent()) {
                ExecutionResult dbResult = dbOpt.get().toModel();
                ExecutionResult inMem = inMemoryExecutions.get(executionId);
                boolean isDistributed = dbResult.isDistributed()
                        || (inMem != null && inMem.isDistributed())
                        || (dbOpt.get().getClaimedByWorker() != null
                                && !dbOpt.get().getClaimedByWorker().startsWith("pool-")
                                && !dbOpt.get().getClaimedByWorker().startsWith("main")
                                && !dbOpt.get().getClaimedByWorker().startsWith("http-nio-"));

                if (isDistributed) {
                    dbResult.setDistributed(true);
                }

                // If inMem has more recent local step execution results, prefer inMem
                int inMemSteps = (inMem != null && inMem.getStepResults() != null) ? inMem.getStepResults().size() : 0;
                int dbSteps = (dbResult.getStepResults() != null) ? dbResult.getStepResults().size() : 0;

                if (inMem != null && !isDistributed && inMemSteps > dbSteps && inMem.getStatus() != null && !inMem.getStatus().isTerminal()) {
                    if (inMem.getTotalIterations() != null && inMem.getTotalIterations() > 0
                            && inMem.getDataIterationIndex() == null
                            && (inMem.getChildIterations() == null || inMem.getChildIterations().isEmpty())) {
                        List<ExecutionResult> memChildren = inMemoryExecutions.values().stream()
                                .filter(r -> executionId.equals(r.getParentExecutionId()))
                                .sorted(Comparator.comparingInt(r -> r.getDataIterationIndex() != null ? r.getDataIterationIndex() : 0))
                                .collect(Collectors.toList());
                        if (!memChildren.isEmpty()) {
                            inMem.setChildIterations(memChildren);
                        } else if (executionRepository != null) {
                            try {
                                List<ExecutionEntity> children = executionRepository
                                        .findByParentExecutionIdOrderByDataIterationIndexAsc(executionId);
                                if (children != null && !children.isEmpty()) {
                                    inMem.setChildIterations(children.stream().map(ExecutionEntity::toModel).collect(Collectors.toList()));
                                }
                            } catch (Exception ex) {
                                log.warn("Could not load child iterations for execution {}: {}", executionId, ex.getMessage());
                            }
                        }
                    }
                    return inMem;
                }

                if (dbResult.getTotalIterations() != null && dbResult.getTotalIterations() > 0
                        && dbResult.getDataIterationIndex() == null) {
                    List<ExecutionResult> memChildren = inMemoryExecutions.values().stream()
                            .filter(r -> executionId.equals(r.getParentExecutionId()))
                            .sorted(Comparator.comparingInt(r -> r.getDataIterationIndex() != null ? r.getDataIterationIndex() : 0))
                            .collect(Collectors.toList());
                    if (!memChildren.isEmpty()) {
                        dbResult.setChildIterations(memChildren);
                    } else if (executionRepository != null) {
                        try {
                            List<ExecutionEntity> children = executionRepository
                                    .findByParentExecutionIdOrderByDataIterationIndexAsc(executionId);
                            if (children != null && !children.isEmpty()) {
                                dbResult.setChildIterations(children.stream().map(ExecutionEntity::toModel).collect(Collectors.toList()));
                            }
                        } catch (Exception ex) {
                            log.warn("Could not load child iterations for execution {}: {}", executionId, ex.getMessage());
                        }
                    }
                }

                return dbResult;
            }
        }

        ExecutionResult inMem = inMemoryExecutions.get(executionId);
        if (inMem != null && projectId.equals(inMem.getProjectId())) {
            if (inMem.getTotalIterations() != null && inMem.getTotalIterations() > 0
                    && inMem.getDataIterationIndex() == null
                    && (inMem.getChildIterations() == null || inMem.getChildIterations().isEmpty())) {
                List<ExecutionResult> memChildren = inMemoryExecutions.values().stream()
                        .filter(r -> executionId.equals(r.getParentExecutionId()))
                        .sorted(Comparator.comparingInt(r -> r.getDataIterationIndex() != null ? r.getDataIterationIndex() : 0))
                        .collect(Collectors.toList());
                if (!memChildren.isEmpty()) {
                    inMem.setChildIterations(memChildren);
                } else if (executionRepository != null) {
                    try {
                        List<ExecutionEntity> children = executionRepository
                                .findByParentExecutionIdOrderByDataIterationIndexAsc(executionId);
                        if (children != null && !children.isEmpty()) {
                            inMem.setChildIterations(children.stream().map(ExecutionEntity::toModel).collect(Collectors.toList()));
                        }
                    } catch (Exception ex) {
                        log.warn("Could not load child iterations for execution {}: {}", executionId, ex.getMessage());
                    }
                }
            }
            return inMem;
        }

        if (executionRepository != null) {
            return executionRepository.findByIdWithDetails(executionId)
                    .filter(e -> projectId.equals(e.getProject().getId()))
                    .map(ExecutionEntity::toModel)
                    .orElseThrow(() -> new ExecutionNotFoundException(projectId, executionId));
        }

        throw new ExecutionNotFoundException(projectId, executionId);
    }

    /**
     * Lists execution results for a project, reading PostgreSQL and active in-memory runs,
     * sorted newest first. Survives backend restarts.
     */
    @Transactional(readOnly = true)
    public List<ExecutionResult> listExecutions(Path projectPath, String projectId) {
        Map<String, ExecutionResult> all = new HashMap<>();

        // 1. Fetch from PostgreSQL
        if (executionRepository != null) {
            List<ExecutionEntity> dbExecutions = executionRepository.findByProjectIdOrderByStartTimeDesc(projectId);
            for (ExecutionEntity e : dbExecutions) {
                all.put(e.getId(), e.toModel());
            }
        }

        // 2. Merge any currently running in-memory executions
        for (ExecutionResult inMem : inMemoryExecutions.values()) {
            if (projectId.equals(inMem.getProjectId()) && !all.containsKey(inMem.getExecutionId())) {
                all.put(inMem.getExecutionId(), inMem);
            }
        }

        return all.values().stream()
                .sorted(Comparator.comparing(ExecutionResult::getStartTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_DISCOVERED_HISTORY)
                .collect(Collectors.toList());
    }

    private void validateExecutionId(String executionId) {
        if (executionId == null || !SAFE_ID_PATTERN.matcher(executionId).matches()) {
            throw new IllegalArgumentException("Invalid execution ID format: " + executionId);
        }
    }
}
