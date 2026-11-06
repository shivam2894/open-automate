package com.openautomate.service.execution;

import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.LocatorAttempt;
import com.openautomate.model.execution.ScreenshotArtifact;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.TraceCaptureStatus;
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

    private final com.fasterxml.jackson.databind.ObjectMapper yamlMapper = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());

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

        // Export report.yaml, report.json and report.html derivative files to persistent storage
        if (storageService != null && reportExporter != null && projectPath != null) {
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
                entity.getStepResults().clear();
                entity.getArtifacts().clear();
            } else {
                entity = ExecutionEntity.fromModel(result, project);
            }

            // Step results and locator attempts
            if (result.getStepResults() != null) {
                for (StepExecutionResult step : result.getStepResults()) {
                    if (step.getClaimGeneration() <= 0 && result.getClaimGeneration() > 0) {
                        step.setClaimGeneration(result.getClaimGeneration());
                    }
                    StepExecutionResultEntity stepEntity = StepExecutionResultEntity.fromModel(step, entity);
                    entity.getStepResults().add(stepEntity);
                }
            }

            // Artifact metadata (Screenshots & Traces)
            if (result.getScreenshots() != null) {
                for (ScreenshotArtifact screenshot : result.getScreenshots()) {
                    if (screenshot.getStorageKey() != null && screenshot.getFileSizeBytes() > 0) {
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
                    }
                }
            }
            if (result.getTraceArtifact() != null && result.getTraceArtifact().getStatus() == TraceCaptureStatus.RECORDED) {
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

            // Report artifacts (JSON and HTML)
            if (jsonMeta != null) {
                entity.getArtifacts().add(ExecutionArtifactEntity.fromReport(
                        "REPORT_JSON", "report.json", "report.json", jsonMeta.getContentType(), jsonMeta.getFileSizeBytes(), jsonMeta.getSha256Hash(), entity));
            }
            if (htmlMeta != null) {
                entity.getArtifacts().add(ExecutionArtifactEntity.fromReport(
                        "REPORT_HTML", "report.html", "report.html", htmlMeta.getContentType(), htmlMeta.getFileSizeBytes(), htmlMeta.getSha256Hash(), entity));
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
                    return inMem;
                }

                return dbResult;
            }
        }

        ExecutionResult inMem = inMemoryExecutions.get(executionId);
        if (inMem != null && projectId.equals(inMem.getProjectId())) {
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
