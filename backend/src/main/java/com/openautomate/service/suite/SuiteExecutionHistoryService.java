package com.openautomate.service.suite;

import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.SuiteExecutionNotFoundException;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteTestCaseExecutionEntity;
import com.openautomate.service.execution.ExecutionReportExporter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service managing persistence and memory retrieval of suite execution results.
 * In Stage 8B, persists operational records and test case run summaries directly to PostgreSQL
 * in an atomic transaction, while exporting standalone report.json / report.html exports.
 */
@Service
public class SuiteExecutionHistoryService {

    private static final Logger log = LoggerFactory.getLogger(SuiteExecutionHistoryService.class);
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");
    private static final int MAX_HISTORY_PER_PROJECT = 50;

    private final ExecutionReportExporter reportExporter;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;
    private final ProjectJpaRepository projectRepository;

    private final com.fasterxml.jackson.databind.ObjectMapper yamlMapper = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());

    // Active or in-memory execution results: executionId -> SuiteExecutionResult
    private final ConcurrentHashMap<String, SuiteExecutionResult> inMemoryExecutions = new ConcurrentHashMap<>();

    public SuiteExecutionHistoryService() {
        this(new ExecutionReportExporter(), null, null);
    }

    public SuiteExecutionHistoryService(ExecutionReportExporter reportExporter) {
        this(reportExporter, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SuiteExecutionHistoryService(ExecutionReportExporter reportExporter,
                                        SuiteExecutionJpaRepository suiteExecutionRepository,
                                        ProjectJpaRepository projectRepository) {
        this.reportExporter = reportExporter != null ? reportExporter : new ExecutionReportExporter();
        this.suiteExecutionRepository = suiteExecutionRepository;
        this.projectRepository = projectRepository;
    }

    public ExecutionReportExporter getReportExporter() {
        return reportExporter;
    }

    public void clearCache() {
        inMemoryExecutions.clear();
    }

    public Path getReportsSuitesDirectory(Path projectPath) {
        Path reportsDir = projectPath.resolve("reports").resolve("suites").normalize();
        if (!reportsDir.startsWith(projectPath.normalize())) {
            throw new IllegalArgumentException("Path traversal attempt in project path: " + projectPath);
        }
        return reportsDir;
    }

    public Path resolveExecutionReportPath(Path projectPath, String executionId, String extension) {
        if (executionId == null || !SAFE_ID_PATTERN.matcher(executionId).matches()) {
            throw new IllegalArgumentException("Invalid execution ID format: " + executionId);
        }
        Path dir = getReportsSuitesDirectory(projectPath);
        Path target = dir.resolve(executionId + "." + extension).normalize();
        if (!target.startsWith(dir)) {
            throw new IllegalArgumentException("Path traversal attempt: " + executionId);
        }
        return target;
    }

    /**
     * Stores or updates an execution in memory (used during live execution).
     */
    public void recordExecutionState(SuiteExecutionResult result) {
        if (result != null && result.getSuiteExecutionId() != null) {
            inMemoryExecutions.put(result.getSuiteExecutionId(), result);
        }
    }

    /**
     * Persists a terminal execution result to PostgreSQL atomically, and exports JSON / HTML files.
     */
    @Transactional
    public void saveExecutionReport(Path projectPath, SuiteExecutionResult result) {
        if (result == null || result.getSuiteExecutionId() == null) {
            return;
        }
        recordExecutionState(result);

        String projectId = result.getProjectId();

        // Export report.json and report.html derivative files to persistent storage
        Path dir = getReportsSuitesDirectory(projectPath);
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            byte[] yamlBytes = yamlMapper.writeValueAsBytes(result);
            Path yamlTarget = resolveExecutionReportPath(projectPath, result.getSuiteExecutionId(), "yaml");
            Files.write(yamlTarget, yamlBytes);

            String jsonContent = reportExporter.exportSuiteToJson(result);
            Path jsonTarget = resolveExecutionReportPath(projectPath, result.getSuiteExecutionId(), "json");
            Files.writeString(jsonTarget, jsonContent, StandardCharsets.UTF_8);

            String htmlContent = reportExporter.exportSuiteToHtml(result);
            Path htmlTarget = resolveExecutionReportPath(projectPath, result.getSuiteExecutionId(), "html");
            Files.writeString(htmlTarget, htmlContent, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            log.error("Failed to export suite yaml/json/html reports for {}: {}", result.getSuiteExecutionId(), ex.getMessage(), ex);
        }

        // Persist to PostgreSQL if repository is available
        if (suiteExecutionRepository != null && projectRepository != null) {
            ProjectEntity project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new ProjectNotFoundException("Project not found in PostgreSQL: " + projectId));

            Optional<SuiteExecutionEntity> existingOpt = suiteExecutionRepository.findById(result.getSuiteExecutionId());
            SuiteExecutionEntity entity;
            if (existingOpt.isPresent()) {
                entity = existingOpt.get();
                if (result.getClaimGeneration() > 0 && entity.getClaimGeneration() > result.getClaimGeneration()) {
                    throw new com.openautomate.exception.StaleWorkerFencedException(
                            "Suite coordinator with generation " + result.getClaimGeneration() +
                            " is fenced out by generation " + entity.getClaimGeneration() + " for suite '" + result.getSuiteExecutionId() + "'"
                    );
                }
                entity.updateFromModel(result);
                entity.getTestCaseResults().clear();
            } else {
                entity = SuiteExecutionEntity.fromModel(result, project);
            }

            if (result.getTestCaseResults() != null) {
                for (TestCaseExecutionSummary summary : result.getTestCaseResults()) {
                    SuiteTestCaseExecutionEntity caseEntity = SuiteTestCaseExecutionEntity.fromModel(summary, entity);
                    entity.getTestCaseResults().add(caseEntity);
                }
            }

            suiteExecutionRepository.save(entity);
            log.info("Persisted suite execution '{}' to PostgreSQL", result.getSuiteExecutionId());
        }
    }

    /**
     * Retrieves an execution result by ID, checking memory first, then PostgreSQL.
     */
    @Transactional(readOnly = true)
    public SuiteExecutionResult getExecution(Path projectPath, String projectId, String executionId) {
        SuiteExecutionResult inMem = inMemoryExecutions.get(executionId);
        if (inMem != null && inMem.getProjectId().equals(projectId)) {
            return inMem;
        }

        if (suiteExecutionRepository != null) {
            return suiteExecutionRepository.findByIdWithDetails(executionId)
                    .filter(s -> projectId.equals(s.getProject().getId()))
                    .map(SuiteExecutionEntity::toModel)
                    .orElseThrow(() -> new SuiteExecutionNotFoundException(projectId, executionId));
        }

        throw new SuiteExecutionNotFoundException(projectId, executionId);
    }

    /**
     * Lists suite execution results for a project and specific suite ID, sorted newest first.
     */
    @Transactional(readOnly = true)
    public List<SuiteExecutionResult> listSuiteExecutions(Path projectPath, String projectId, String suiteId) {
        Map<String, SuiteExecutionResult> all = new HashMap<>();

        // 1. Fetch from PostgreSQL
        if (suiteExecutionRepository != null) {
            List<SuiteExecutionEntity> dbList = (suiteId != null && !suiteId.isBlank())
                    ? suiteExecutionRepository.findByProjectIdAndSuiteIdOrderByStartTimeDesc(projectId, suiteId)
                    : suiteExecutionRepository.findByProjectIdOrderByStartTimeDesc(projectId);
            for (SuiteExecutionEntity e : dbList) {
                all.put(e.getId(), e.toModel());
            }
        }

        // 2. Merge active in-memory runs
        for (SuiteExecutionResult inMem : inMemoryExecutions.values()) {
            if (projectId.equals(inMem.getProjectId()) && (suiteId == null || suiteId.isBlank() || suiteId.equals(inMem.getSuiteId()))) {
                all.put(inMem.getSuiteExecutionId(), inMem);
            }
        }

        return all.values().stream()
                .sorted(Comparator.comparing(SuiteExecutionResult::getStartTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_HISTORY_PER_PROJECT)
                .collect(Collectors.toList());
    }

    /**
     * Alias for listSuiteExecutions to support SuiteExecutionService.
     */
    @Transactional(readOnly = true)
    public List<SuiteExecutionResult> listExecutions(Path projectPath, String projectId, String suiteId) {
        return listSuiteExecutions(projectPath, projectId, suiteId);
    }

    /**
     * Lists all suite execution results for a project across all suites, sorted newest first.
     */
    @Transactional(readOnly = true)
    public List<SuiteExecutionResult> listAllProjectSuiteExecutions(Path projectPath, String projectId) {
        return listSuiteExecutions(projectPath, projectId, null);
    }
}
