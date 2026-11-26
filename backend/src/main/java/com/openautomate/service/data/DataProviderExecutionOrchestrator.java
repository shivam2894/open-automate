package com.openautomate.service.data;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.TestCase;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.data.TabularDataset;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.DatasetVariableMappingJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.DatasetVariableMappingEntity;
import com.openautomate.service.data.format.DatasetFormatHandler;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.git.GitRepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Unified execution orchestrator for Data Provider multi-iteration expansion,
 * 4-tier variable mapping resolution, atomic snapshot binding, and parent
 * outcome aggregation.
 */
@Service
public class DataProviderExecutionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(DataProviderExecutionOrchestrator.class);

    private final DatasetJpaRepository datasetRepository;
    private final DatasetVariableMappingJpaRepository mappingRepository;
    private final DatasetExecutionSnapshotJpaRepository snapshotRepository;
    private final DatasetFormatRegistry datasetFormatRegistry;
    private final VariableInterpolator variableInterpolator;
    private final GitRepositoryService gitRepositoryService;
    private final ObjectMapper objectMapper;

    @Autowired
    public DataProviderExecutionOrchestrator(
            @Autowired(required = false) DatasetJpaRepository datasetRepository,
            @Autowired(required = false) DatasetVariableMappingJpaRepository mappingRepository,
            @Autowired(required = false) DatasetExecutionSnapshotJpaRepository snapshotRepository,
            @Autowired(required = false) DatasetFormatRegistry datasetFormatRegistry,
            @Autowired(required = false) VariableInterpolator variableInterpolator,
            @Autowired(required = false) GitRepositoryService gitRepositoryService) {
        this.datasetRepository = datasetRepository;
        this.mappingRepository = mappingRepository;
        this.snapshotRepository = snapshotRepository;
        this.datasetFormatRegistry = datasetFormatRegistry != null ? datasetFormatRegistry
                : new DatasetFormatRegistry();
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
        this.gitRepositoryService = gitRepositoryService;
        this.objectMapper = new ObjectMapper();
    }

    /**
     * Determines whether execution should be expanded into multiple data provider
     * iterations. Enforces single-expansion guarantee by validating that the request
     * is a new standalone execution and NOT an already-expanded child iteration or
     * suite-owned task.
     */
    public boolean shouldExpand(TestCase testCase, ExecutionRequest request) {
        if (request == null) {
            DataProviderConfig config = resolveConfig(testCase, null);
            return config != null && config.getDatasetId() != null && !config.getDatasetId().isBlank();
        }
        // 1. If it belongs to a suite execution, expansion is owned by SuiteExecutionService
        if (request.getSuiteExecutionId() != null && !request.getSuiteExecutionId().isBlank()) {
            return false;
        }
        // 2. If it is already a child iteration (has parentExecutionId or dataIterationIndex), do not expand again
        if (request.getParentExecutionId() != null && !request.getParentExecutionId().isBlank()) {
            return false;
        }
        if (request.getDataIterationIndex() != null) {
            return false;
        }
        // 3. Resolve active DataProviderConfig
        DataProviderConfig config = resolveConfig(testCase, request);
        return config != null && config.getDatasetId() != null && !config.getDatasetId().isBlank();
    }

    /**
     * Resolves the active DataProviderConfig from the execution request overrides
     * or test case YAML definition.
     */
    public DataProviderConfig resolveConfig(TestCase testCase, ExecutionRequest request) {
        if (request != null && request.getDataProvider() != null
                && request.getDataProvider().getDatasetId() != null
                && !request.getDataProvider().getDatasetId().isBlank()) {
            return request.getDataProvider();
        }
        if (testCase != null && testCase.getDataProvider() != null
                && testCase.getDataProvider().getDatasetId() != null
                && !testCase.getDataProvider().getDatasetId().isBlank()) {
            return testCase.getDataProvider();
        }
        return null;
    }

    /**
     * Expands a test case and DataProviderConfig into tabular iterations,
     * captures/reuses the snapshot,
     * resolves variable mappings via 4-tier hierarchy, and returns the expansion
     * result.
     */
    public DataExpansionResult expand(String projectId, Path projectPath, TestCase testCase,
            DataProviderConfig config, String ownerId, boolean isSuite) {
        if (config == null || config.getDatasetId() == null || config.getDatasetId().isBlank()) {
            throw new IllegalArgumentException("DataProviderConfig and dataset ID must not be null or blank");
        }
        String datasetId = config.getDatasetId().trim();

        if (datasetRepository == null) {
            throw new IllegalStateException("DatasetJpaRepository is not configured");
        }

        DatasetEntity dataset = datasetRepository.findById(datasetId)
                .orElseGet(() -> datasetRepository.findByProjectIdAndName(projectId, datasetId).orElse(null));

        if (dataset == null) {
            String msg = "Dataset not found: " + datasetId + " in project " + projectId;
            if (isSuite) {
                throw new TestSuiteValidationException(msg);
            } else {
                throw new TestCaseValidationException(msg);
            }
        }

        // Lock workspace during file read
        ReentrantLock projLock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
        if (projLock != null) {
            projLock.lock();
        }

        TabularDataset parsed;
        Path datasetFile = projectPath.resolve(dataset.getStoragePath());
        try {
            if (!Files.exists(datasetFile)) {
                throw new IllegalArgumentException("Dataset storage file does not exist: " + datasetFile);
            }
            try (InputStream in = Files.newInputStream(datasetFile)) {
                DatasetFormatHandler handler = datasetFormatRegistry.resolveHandler(dataset.getFormat());
                parsed = handler.parse(in, dataset.getName());
            }
        } catch (Exception ex) {
            String msg = "Failed to read or parse dataset '" + dataset.getName() + "': " + ex.getMessage();
            if (isSuite) {
                throw new TestSuiteValidationException(msg);
            } else {
                throw new TestCaseValidationException(msg);
            }
        } finally {
            if (projLock != null) {
                projLock.unlock();
            }
        }

        // Zero-row dataset validation
        if (parsed.getRows().isEmpty()) {
            log.warn("Dataset '{}' (id={}) contains 0 rows.", dataset.getName(), dataset.getId());
            return DataExpansionResult.emptyDataset(dataset.getId(), dataset.getName(), dataset.getStoragePath(),
                    dataset.getSha256Hash());
        }

        // Capture or reuse snapshot
        String snapshotId = captureSnapshotAtomic(dataset, parsed, ownerId, isSuite);

        // Resolve 4-tier variable mapping hierarchy
        List<com.openautomate.model.flow.TestNode> nodes = testCase != null && testCase.getNodes() != null
                ? testCase.getNodes()
                : Collections.emptyList();
        Set<String> requiredVars = VariableInterpolator.extractRequiredDatasetVariableNamesFromNodes(nodes);
        Map<String, String> resolvedMapping = resolveMappingHierarchy(dataset, config, requiredVars,
                parsed.getColumns(), isSuite);

        String resolvedMappingJson = null;
        try {
            resolvedMappingJson = objectMapper.writeValueAsString(resolvedMapping);
        } catch (Exception ignored) {
        }

        // Generate bounded iterations
        List<Map<String, String>> rows = parsed.getRows();
        int totalRows = rows.size();
        if (config.getMaxIterations() != null && config.getMaxIterations() > 0) {
            totalRows = Math.min(totalRows, config.getMaxIterations());
        }

        List<IterationPayload> iterations = new ArrayList<>(totalRows);
        for (int r = 0; r < totalRows; r++) {
            int iterIndex = r + 1;
            Map<String, String> rowData = rows.get(r);
            Map<String, String> mappedVars = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : resolvedMapping.entrySet()) {
                mappedVars.put(entry.getKey(), rowData.getOrDefault(entry.getValue(), ""));
            }
            String maskedSummary = variableInterpolator.buildMaskedDataSummary(mappedVars);
            iterations.add(new IterationPayload(iterIndex, totalRows, mappedVars, maskedSummary));
        }

        return new DataExpansionResult(
                dataset.getId(),
                dataset.getName(),
                dataset.getStoragePath(),
                dataset.getSha256Hash(),
                snapshotId,
                config.getMappingId(),
                resolvedMapping,
                resolvedMappingJson,
                iterations,
                config.getIterationFailurePolicy());
    }

    /**
     * Captures or reuses snapshot atomically in PostgreSQL.
     */
    public String captureSnapshotAtomic(DatasetEntity dataset, TabularDataset parsed, String ownerId, boolean isSuite) {
        if (snapshotRepository == null) {
            return null;
        }
        try {
            String columnsJson = objectMapper.writeValueAsString(parsed.getColumns());
            String rowsJson = objectMapper.writeValueAsString(parsed.getRows());
            String snapshotId;
            if (isSuite) {
                snapshotId = snapshotRepository.insertOrReuseSnapshot(
                        UUID.randomUUID().toString(),
                        ownerId,
                        dataset.getId(),
                        dataset.getName(),
                        dataset.getVersion(),
                        dataset.getSha256Hash(),
                        dataset.getFormat(),
                        parsed.getRows().size(),
                        columnsJson,
                        rowsJson);
            } else {
                snapshotId = snapshotRepository.insertOrReuseExecutionSnapshot(
                        UUID.randomUUID().toString(),
                        ownerId,
                        dataset.getId(),
                        dataset.getName(),
                        dataset.getVersion(),
                        dataset.getSha256Hash(),
                        dataset.getFormat(),
                        parsed.getRows().size(),
                        columnsJson,
                        rowsJson);
            }
            log.info("Created or reused snapshot '{}' for dataset '{}' (ownerId={}, isSuite={}, rows={})",
                    snapshotId, dataset.getName(), ownerId, isSuite, parsed.getRows().size());
            return snapshotId;
        } catch (Exception ex) {
            log.error("Failed to insert or reuse snapshot for dataset {}: {}", dataset.getId(), ex.getMessage(), ex);
            String msg = "Snapshot creation failed: " + ex.getMessage();
            if (isSuite) {
                throw new TestSuiteValidationException(msg);
            } else {
                throw new TestCaseValidationException(msg);
            }
        }
    }

    /**
     * Resolves parameter mapping using the canonical 4-tier hierarchy:
     * Tier 1: Explicit test-case / link overrides
     * Tier 2: Named mapping profile
     * Tier 3: Default mapping profile for dataset
     * Tier 4: Direct, exact case-sensitive column header match
     */
    public Map<String, String> resolveMappingHierarchy(DatasetEntity dataset, DataProviderConfig config,
            Set<String> requiredVars, List<String> availableColumnsList,
            boolean isSuite) {
        Set<String> availableColumns = new HashSet<>(
                availableColumnsList != null ? availableColumnsList : Collections.emptyList());

        // Tier 1: Link/Test overrides
        Map<String, String> linkOverrides = config.getMappingOverrides() != null
                ? config.getMappingOverrides()
                : Collections.emptyMap();

        // Tier 2: Named profile
        Map<String, String> namedRules = Collections.emptyMap();
        String mappingIdStr = config.getMappingId();
        if (mappingIdStr != null && !mappingIdStr.isBlank() && mappingRepository != null) {
            DatasetVariableMappingEntity profile = mappingRepository.findById(mappingIdStr.trim())
                    .orElseThrow(() -> {
                        String msg = "Mapping profile not found: " + mappingIdStr;
                        return isSuite ? new TestSuiteValidationException(msg) : new TestCaseValidationException(msg);
                    });
            if (!dataset.getId().equals(profile.getDatasetId())) {
                String msg = "Mapping profile '" + profile.getName() + "' does not belong to dataset "
                        + dataset.getName();
                throw isSuite ? new TestSuiteValidationException(msg) : new TestCaseValidationException(msg);
            }
            if (profile.getMappingRules() != null && !profile.getMappingRules().isBlank()) {
                try {
                    namedRules = objectMapper.readValue(profile.getMappingRules(),
                            new TypeReference<Map<String, String>>() {
                            });
                } catch (Exception ignored) {
                }
            }
        }

        // Tier 3: Default profile
        Map<String, String> defaultRules = Collections.emptyMap();
        if (mappingRepository != null) {
            Optional<DatasetVariableMappingEntity> defaultProfile = mappingRepository
                    .findByDatasetIdAndIsDefaultTrue(dataset.getId());
            if (defaultProfile.isPresent() && defaultProfile.get().getMappingRules() != null
                    && !defaultProfile.get().getMappingRules().isBlank()) {
                try {
                    defaultRules = objectMapper.readValue(defaultProfile.get().getMappingRules(),
                            new TypeReference<Map<String, String>>() {
                            });
                } catch (Exception ignored) {
                }
            }
        }

        Map<String, String> resolvedMapping = new LinkedHashMap<>();
        if (requiredVars == null || requiredVars.isEmpty()) {
            if (availableColumnsList != null) {
                for (String col : availableColumnsList) {
                    resolvedMapping.put(col, col);
                }
            }
        } else {
            for (String varName : requiredVars) {
                String matchedCol = null;
                if (linkOverrides.containsKey(varName)) {
                    matchedCol = linkOverrides.get(varName);
                } else if (namedRules.containsKey(varName)) {
                    matchedCol = namedRules.get(varName);
                } else if (defaultRules.containsKey(varName)) {
                    matchedCol = defaultRules.get(varName);
                } else if (availableColumns.contains(varName)) {
                    // Tier 4 (Fallback): Exact direct column header match
                    matchedCol = varName;
                }

                if (matchedCol == null || !availableColumns.contains(matchedCol)) {
                    String msg = "Dataset mapping validation failed: Required variable '" + varName
                            + "' cannot be satisfied (matched column: '" + matchedCol + "') in dataset '"
                            + dataset.getName() + "'";
                    throw isSuite ? new TestSuiteValidationException(msg) : new TestCaseValidationException(msg);
                }
                resolvedMapping.put(varName, matchedCol);
            }
        }

        return resolvedMapping;
    }

    /**
     * Canonical Parent Aggregation Function:
     * DATASET_EMPTY > ERROR > FAILED > CANCELLED > SKIPPED > PASSED
     *
     * Precedence Hierarchy:
     * 1. Pre-execution / diagnostic rejection (DATASET_EMPTY -> ERROR)
     * 2. In-flight status settlement (any QUEUED/RUNNING/DISPATCHED -> CANCEL_PENDING if cancellation requested, else RUNNING)
     * 3. Terminal precedence:
     *    - At least one ERROR -> ERROR
     *    - At least one FAILED -> FAILED (authoritative failure cannot be overwritten by cancellation)
     *    - Cancellation (parent requested or cancelled child) without preceding error/failure -> CANCELLED
     *    - Mixed PASSED and SKIPPED, or all PASSED -> PASSED
     *    - All SKIPPED -> SKIPPED
     */
    public ExecutionStatus aggregateParentStatus(
            List<ExecutionStatus> childStatuses,
            boolean parentCancellationRequested,
            boolean hasDatasetEmptyError) {
        if (hasDatasetEmptyError) {
            return ExecutionStatus.ERROR;
        }
        if (childStatuses == null || childStatuses.isEmpty()) {
            return parentCancellationRequested ? ExecutionStatus.CANCELLED : ExecutionStatus.PASSED;
        }

        // 1. In-flight status checks: Parent status cannot settle to terminal state while children are active
        boolean anyQueuedOrRunning = childStatuses.stream().anyMatch(
                s -> s == ExecutionStatus.QUEUED || s == ExecutionStatus.RUNNING || s == ExecutionStatus.DISPATCHED);
        boolean anyCancelPending = childStatuses.stream().anyMatch(s -> s == ExecutionStatus.CANCEL_PENDING);

        if (anyCancelPending || (parentCancellationRequested && anyQueuedOrRunning)) {
            return ExecutionStatus.CANCEL_PENDING;
        }
        if (anyQueuedOrRunning) {
            return ExecutionStatus.RUNNING;
        }

        // 2. Authoritative Terminal Outcome Resolution (Strict Canonical Hierarchy)
        long errorCount = childStatuses.stream().filter(s -> s == ExecutionStatus.ERROR).count();
        if (errorCount > 0) {
            return ExecutionStatus.ERROR;
        }

        long failedCount = childStatuses.stream().filter(s -> s == ExecutionStatus.FAILED).count();
        if (failedCount > 0) {
            // Authoritative failure takes precedence over subsequent cancellation
            return ExecutionStatus.FAILED;
        }

        long cancelledCount = childStatuses.stream().filter(s -> s == ExecutionStatus.CANCELLED).count();
        if (parentCancellationRequested || cancelledCount > 0) {
            return ExecutionStatus.CANCELLED;
        }

        long passedCount = childStatuses.stream().filter(s -> s == ExecutionStatus.PASSED).count();
        long skippedCount = childStatuses.stream().filter(s -> s == ExecutionStatus.SKIPPED).count();

        // Mixed PASSED and SKIPPED, or all PASSED
        if (passedCount > 0) {
            return ExecutionStatus.PASSED;
        }

        // All iterations SKIPPED
        if (skippedCount > 0) {
            return ExecutionStatus.SKIPPED;
        }

        return ExecutionStatus.PASSED;
    }

    public ExecutionStatus aggregateParentStatus(List<ExecutionStatus> childStatuses, boolean hasDatasetEmptyError) {
        return aggregateParentStatus(childStatuses, false, hasDatasetEmptyError);
    }

    // --- DTOs ---

    public static class DataExpansionResult {
        private final String datasetId;
        private final String datasetName;
        private final String datasetPath;
        private final String datasetSha256;
        private final String snapshotId;
        private final String mappingId;
        private final Map<String, String> resolvedMapping;
        private final String resolvedMappingJson;
        private final List<IterationPayload> iterations;
        private final DataProviderConfig.IterationFailurePolicy iterationFailurePolicy;
        private final boolean datasetEmpty;

        public DataExpansionResult(String datasetId, String datasetName, String datasetPath, String datasetSha256,
                String snapshotId, String mappingId, Map<String, String> resolvedMapping,
                String resolvedMappingJson, List<IterationPayload> iterations,
                DataProviderConfig.IterationFailurePolicy iterationFailurePolicy) {
            this.datasetId = datasetId;
            this.datasetName = datasetName;
            this.datasetPath = datasetPath;
            this.datasetSha256 = datasetSha256;
            this.snapshotId = snapshotId;
            this.mappingId = mappingId;
            this.resolvedMapping = resolvedMapping != null ? Collections.unmodifiableMap(resolvedMapping)
                    : Collections.emptyMap();
            this.resolvedMappingJson = resolvedMappingJson;
            this.iterations = iterations != null ? Collections.unmodifiableList(iterations) : Collections.emptyList();
            this.iterationFailurePolicy = iterationFailurePolicy != null ? iterationFailurePolicy
                    : DataProviderConfig.IterationFailurePolicy.CONTINUE_ON_FAILURE;
            this.datasetEmpty = false;
        }

        private DataExpansionResult(String datasetId, String datasetName, String datasetPath, String datasetSha256) {
            this.datasetId = datasetId;
            this.datasetName = datasetName;
            this.datasetPath = datasetPath;
            this.datasetSha256 = datasetSha256;
            this.snapshotId = null;
            this.mappingId = null;
            this.resolvedMapping = Collections.emptyMap();
            this.resolvedMappingJson = null;
            this.iterations = Collections.emptyList();
            this.iterationFailurePolicy = DataProviderConfig.IterationFailurePolicy.CONTINUE_ON_FAILURE;
            this.datasetEmpty = true;
        }

        public static DataExpansionResult emptyDataset(String datasetId, String datasetName, String datasetPath,
                String datasetSha256) {
            return new DataExpansionResult(datasetId, datasetName, datasetPath, datasetSha256);
        }

        public boolean isDatasetEmpty() {
            return datasetEmpty;
        }

        public String getDatasetId() {
            return datasetId;
        }

        public String getDatasetName() {
            return datasetName;
        }

        public String getDatasetPath() {
            return datasetPath;
        }

        public String getDatasetSha256() {
            return datasetSha256;
        }

        public String getSnapshotId() {
            return snapshotId;
        }

        public String getMappingId() {
            return mappingId;
        }

        public Map<String, String> getResolvedMapping() {
            return resolvedMapping;
        }

        public String getResolvedMappingJson() {
            return resolvedMappingJson;
        }

        public List<IterationPayload> getIterations() {
            return iterations;
        }

        public DataProviderConfig.IterationFailurePolicy getIterationFailurePolicy() {
            return iterationFailurePolicy;
        }
    }

    public static class IterationPayload {
        private final int iterationIndex;
        private final int totalIterations;
        private final Map<String, String> variables;
        private final String dataSummary;

        public IterationPayload(int iterationIndex, int totalIterations, Map<String, String> variables,
                String dataSummary) {
            this.iterationIndex = iterationIndex;
            this.totalIterations = totalIterations;
            this.variables = variables != null ? Collections.unmodifiableMap(variables) : Collections.emptyMap();
            this.dataSummary = dataSummary;
        }

        public int getIterationIndex() {
            return iterationIndex;
        }

        public int getTotalIterations() {
            return totalIterations;
        }

        public Map<String, String> getVariables() {
            return variables;
        }

        public String getDataSummary() {
            return dataSummary;
        }
    }
}
