package com.openautomate.service.recorder;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.TestObjectSummaryResponse;
import com.openautomate.dto.recorder.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.exception.GitConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseConflictException;
import com.openautomate.exception.UnprocessableEntityException;
import com.openautomate.model.*;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectChangeService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Service managing atomic, crash-consistent, and durably idempotent recorded
 * test case imports.
 *
 * Enforces the core invariants:
 * 1. Git HEAD commit trees are the sole authority for completed import replay.
 * 2. Uncommitted remnants on disk are purged under project lock and re-executed
 * cleanly.
 * 3. Reused objects left untracked on disk by a prior crash are staged and
 * committed.
 * 4. Staging index isolation guard aborts if unrelated files were already
 * staged.
 * 5. Deterministic server-side canonical payload hashing.
 * 6. Non-fabricating event normalization (clicks, Enter submits, select
 * options).
 */
@Service
public class RecordedTestCaseImportService {

    private static final Logger log = LoggerFactory.getLogger(RecordedTestCaseImportService.class);
    private static final Duration L1_CACHE_TTL = Duration.ofMinutes(5);

    private final ProjectRegistryService projectRegistryService;
    private final TestCaseFilesystemService testCaseFilesystemService;
    private final ObjectRepositoryFilesystemService objectRepositoryFilesystemService;
    private final GitRepositoryService gitRepositoryService;
    private final ProjectChangeService projectChangeService;
    private final ProjectSecurityService securityService;
    private final TestCaseValidationService validationService;

    private final ObjectMapper yamlMapper;
    private final Map<String, CacheEntry> l1Cache = new ConcurrentHashMap<>();

    public record CacheEntry(String payloadSha256, ImportRecordedTestCaseResponse response, Instant createdAt) {
        public boolean isExpired() {
            return Duration.between(createdAt, Instant.now()).compareTo(L1_CACHE_TTL) > 0;
        }
    }

    public record ImportExecutionOutcome(ImportRecordedTestCaseResponse response, boolean isReplay) {
    }

    public RecordedTestCaseImportService(ProjectRegistryService projectRegistryService,
            TestCaseFilesystemService testCaseFilesystemService,
            ObjectRepositoryFilesystemService objectRepositoryFilesystemService,
            GitRepositoryService gitRepositoryService,
            ProjectChangeService projectChangeService,
            ProjectSecurityService securityService,
            TestCaseValidationService validationService) {
        this.projectRegistryService = projectRegistryService;
        this.testCaseFilesystemService = testCaseFilesystemService;
        this.objectRepositoryFilesystemService = objectRepositoryFilesystemService;
        this.gitRepositoryService = gitRepositoryService;
        this.projectChangeService = projectChangeService;
        this.securityService = securityService;
        this.validationService = validationService;

        this.yamlMapper = YAMLMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .build();
    }

    public void clearL1Cache() {
        this.l1Cache.clear();
    }

    /**
     * Imports a recorded session as a persistent TestCase with Object Repository
     * entries.
     */
    public ImportExecutionOutcome importRecording(String projectId, ImportRecordedTestCaseRequest request) {
        // 1. Authorize
        securityService.requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

        Path projectPath = resolveProjectPath(projectId);

        // 2. Authoritative Server-Side Canonical Hashing
        String serverHash = computeCanonicalPayloadHash(request);
        if (request.getPayloadSha256() != null && !request.getPayloadSha256().isBlank()) {
            if (!request.getPayloadSha256().equalsIgnoreCase(serverHash)) {
                throw new IllegalArgumentException(
                        "Client-computed payloadSha256 does not match authoritative server canonical hash.");
            }
        }

        // 3. Fast-Path Layer 1 In-Memory Cache
        String cacheKey = projectId + ":" + request.getImportOperationId();
        CacheEntry cached = l1Cache.get(cacheKey);
        if (cached != null && !cached.isExpired()) {
            if (!cached.payloadSha256().equals(serverHash)) {
                throw new UnprocessableEntityException(
                        "Conflicting payload submitted for existing importOperationId: "
                                + request.getImportOperationId());
            }
            return new ImportExecutionOutcome(cached.response(), true);
        }

        // 4. Acquire Project ReentrantLock
        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        try {
            gitRepositoryService.ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());

            // 5. Authoritative Layer 2 Git HEAD Replay Check
            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                ObjectId headId = repo.resolve(Constants.HEAD);
                if (headId != null) {
                    try (RevWalk revWalk = new RevWalk(repo)) {
                        RevCommit headCommit = revWalk.parseCommit(headId);
                        RevTree headTree = headCommit.getTree();

                        TestCase committedMatch = findCommittedTestCaseByOperationId(repo, headTree,
                                request.getImportOperationId());
                        if (committedMatch != null) {
                            ImportReceipt receipt = committedMatch.getImportReceipt();
                            if (receipt != null && !receipt.payloadSha256().equals(serverHash)) {
                                throw new UnprocessableEntityException(
                                        "Conflicting payload submitted for existing operation ID: "
                                                + request.getImportOperationId());
                            }
                            ImportRecordedTestCaseResponse replayRes = reconstructReplayResponse(projectPath, repo,
                                    headTree, committedMatch);
                            l1Cache.put(cacheKey, new CacheEntry(serverHash, replayRes, Instant.now()));
                            return new ImportExecutionOutcome(replayRes, true);
                        }
                    }
                }

                // 6. Incomplete Import Auto-Recovery: check for uncommitted disk remnants
                List<TestCase> diskCases = testCaseFilesystemService.listAllTestCases(projectPath);
                for (TestCase diskCase : diskCases) {
                    if (diskCase.getImportReceipt() != null &&
                            request.getImportOperationId().equals(diskCase.getImportReceipt().operationId())) {
                        log.info(
                                "Detected uncommitted import remnants for operation '{}' on disk. Purging crash remnants.",
                                request.getImportOperationId());
                        purgeUncommittedRemnants(projectPath, repo, diskCase);
                        break;
                    }
                }
                cleanStagingRemnantsForOperation(projectPath, repo, request.getImportOperationId());

                // 7. Staging Index Isolation Guard
                Status status = git.status().call();
                boolean hasPreStaged = !status.getAdded().isEmpty() || !status.getChanged().isEmpty()
                        || !status.getRemoved().isEmpty();
                if (hasPreStaged) {
                    throw new GitConflictException(
                            "Cannot import recording: repository has pre-existing uncommitted staged changes. Please commit or reset them before importing.");
                }

                // 7b. Test Case Name Uniqueness Guard (Option A)
                String trimmedName = request.getName().trim();
                List<TestCase> currentCases = testCaseFilesystemService.listAllTestCases(projectPath);
                boolean nameExists = currentCases.stream()
                        .anyMatch(tc -> tc.getName().equalsIgnoreCase(trimmedName));
                if (nameExists) {
                    throw new TestCaseConflictException(projectId, trimmedName, true);
                }
            }

            // 8. Execute Composite Import in ProjectChangeSession
            String commitMsg = "Import recorded test case: " + request.getName().trim() + " (importOperationId: "
                    + request.getImportOperationId() + ")";
            ImportRecordedTestCaseResponse response = projectChangeService.executeChange(
                    projectPath,
                    commitMsg,
                    () -> doImport(projectPath, projectId, request, serverHash));

            l1Cache.put(cacheKey, new CacheEntry(serverHash, response, Instant.now()));
            return new ImportExecutionOutcome(response, false);

        } catch (IOException e) {
            throw new RuntimeException(
                    "Failed to access Git repository for project " + projectId + ": " + e.getMessage(), e);
        } catch (Exception e) {
            if (e instanceof RuntimeException) {
                throw (RuntimeException) e;
            }
            throw new RuntimeException("Failed to import recorded test case: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Executes the internal steps of object deduplication, creation, step mapping,
     * and test case construction.
     */
    private ImportRecordedTestCaseResponse doImport(Path projectPath, String projectId,
            ImportRecordedTestCaseRequest request, String serverHash) {
        Path objectsDir = objectRepositoryFilesystemService.getObjectsDirectory(projectPath);
        List<TestObject> existingObjects = new ArrayList<>(
                objectRepositoryFilesystemService.readAllObjects(objectsDir));

        List<TestObjectSummaryResponse> createdSummaries = new ArrayList<>();
        List<TestObjectSummaryResponse> reusedSummaries = new ArrayList<>();
        List<String> createdObjectIds = new ArrayList<>();
        List<String> reusedObjectIds = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        Set<String> usedNames = new HashSet<>();
        for (TestObject obj : existingObjects) {
            if (obj.getName() != null) {
                usedNames.add(obj.getName().toLowerCase());
            }
        }

        // Open repo to check Git tracking status for reused objects
        RevTree headTree = null;
        Repository repo = null;
        try {
            Git git = Git.open(projectPath.toFile());
            repo = git.getRepository();
            ObjectId headId = repo.resolve(Constants.HEAD);
            if (headId != null) {
                headTree = new RevWalk(repo).parseCommit(headId).getTree();
            }
        } catch (Exception ex) {
            log.warn("Could not inspect HEAD tree for untracked object check: {}", ex.getMessage());
        }

        // 1. Normalize Event Stream (Disambiguate submit vs click vs Enter keypress)
        List<ImportRecordedTestStepDto> normalizedSteps = normalizeStepStream(request.getSteps(), warnings);

        List<TestNode> testNodes = new ArrayList<>();
        int importedStepCount = 0;
        int omittedStepCount = request.getSteps().size() - normalizedSteps.size();

        for (int i = 0; i < normalizedSteps.size(); i++) {
            ImportRecordedTestStepDto stepDto = normalizedSteps.get(i);
            String rawAction = stepDto.getAction() != null ? stepDto.getAction().toUpperCase().trim() : "";
            ActionType action;
            try {
                action = ActionType.valueOf(rawAction);
            } catch (IllegalArgumentException e) {
                warnings.add("Step #" + (i + 1) + " with unknown action '" + rawAction + "' was omitted.");
                omittedStepCount++;
                continue;
            }

            String targetObjectId = null;

            if (action.requiresObject()) {
                targetObjectId = resolveOrCreateTestObject(stepDto, projectPath, repo, headTree, objectsDir,
                        request.getImportOperationId(), existingObjects, usedNames, createdObjectIds, reusedObjectIds,
                        createdSummaries, reusedSummaries);
            } else if (action == ActionType.SELECT_CUSTOM_OPTION) {
                // For SELECT_CUSTOM_OPTION, trigger locators are in stepDto
                if (stepDto.getLocators() != null && !stepDto.getLocators().isEmpty()) {
                    String triggerId = resolveOrCreateTestObject(stepDto, projectPath, repo, headTree, objectsDir,
                            request.getImportOperationId(), existingObjects, usedNames, createdObjectIds,
                            reusedObjectIds,
                            createdSummaries, reusedSummaries);
                    Map<String, Object> modifiableParams = stepDto.getParameters() != null
                            ? new LinkedHashMap<>(stepDto.getParameters())
                            : new LinkedHashMap<>();
                    modifiableParams.put("triggerObjectId", triggerId);
                    stepDto.setParameters(modifiableParams);
                }
            } else if (action == ActionType.PRESS_KEY || action == ActionType.SCROLL_PAGE
                    || action == ActionType.HANDLE_DIALOG) {
                if (stepDto.getLocators() != null && !stepDto.getLocators().isEmpty()) {
                    targetObjectId = resolveOrCreateTestObject(stepDto, projectPath, repo, headTree, objectsDir,
                            request.getImportOperationId(), existingObjects, usedNames, createdObjectIds,
                            reusedObjectIds,
                            createdSummaries, reusedSummaries);
                }
            }

            if (action == ActionType.DRAG_TO) {
                if (stepDto.getDestinationLocators() != null && !stepDto.getDestinationLocators().isEmpty()) {
                    ImportRecordedTestStepDto destStep = new ImportRecordedTestStepDto();
                    destStep.setLocators(stepDto.getDestinationLocators());
                    destStep.setSuggestedObjectName(stepDto.getDestinationSuggestedObjectName() != null
                            ? stepDto.getDestinationSuggestedObjectName()
                            : (stepDto.getDestinationTargetDescription() != null
                                    ? sanitizeObjectName(stepDto.getDestinationTargetDescription())
                                    : "destination_target"));
                    destStep.setTargetDescription(stepDto.getDestinationTargetDescription() != null
                            ? stepDto.getDestinationTargetDescription()
                            : "Recorded drag destination");
                    destStep.setAction("DRAG_TO");

                    String destId = resolveOrCreateTestObject(destStep, projectPath, repo, headTree, objectsDir,
                            request.getImportOperationId(), existingObjects, usedNames, createdObjectIds,
                            reusedObjectIds,
                            createdSummaries, reusedSummaries);
                    Map<String, Object> modifiableParams = stepDto.getParameters() != null
                            ? new LinkedHashMap<>(stepDto.getParameters())
                            : new LinkedHashMap<>();
                    modifiableParams.put("destinationObjectId", destId);
                    stepDto.setParameters(modifiableParams);
                }
            }

            // Build canonical ActionNode
            String stepId = UUID.randomUUID().toString();
            String stepName = buildStepName(action, stepDto, targetObjectId, existingObjects);
            Map<String, Object> params = buildStepParameters(action, stepDto);

            ActionNode node = new ActionNode(stepId, stepName, action, targetObjectId, params);
            testNodes.add(node);
            importedStepCount++;
        }

        // Clean up any uncommitted orphan objects left by a prior crashed attempt of
        // this same operation
        Set<String> activeObjectIds = new HashSet<>(createdObjectIds);
        activeObjectIds.addAll(reusedObjectIds);
        purgeUncommittedOperationRemnants(projectPath, repo, request.getImportOperationId(), activeObjectIds);

        // 2. Construct TestCase Domain Model
        String testCaseId = UUID.randomUUID().toString();
        String now = Instant.now().toString();

        ImportReceipt receipt = new ImportReceipt(
                request.getImportOperationId(),
                serverHash,
                now,
                createdObjectIds,
                reusedObjectIds,
                importedStepCount,
                omittedStepCount,
                warnings);

        TestCase testCase = new TestCase();
        testCase.setSchemaVersion("2.0");
        testCase.setId(testCaseId);
        testCase.setName(request.getName().trim());
        testCase.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        testCase.setTags(request.getTags() != null ? cleanTags(request.getTags()) : new ArrayList<>());
        testCase.setNodes(testNodes);
        testCase.setCreatedAt(now);
        testCase.setUpdatedAt(now);
        testCase.setImportReceipt(receipt);

        // 3. Validate TestCase
        Set<String> existingObjectIds = objectRepositoryFilesystemService.readAllObjects(objectsDir).stream()
                .map(TestObject::getId)
                .collect(Collectors.toSet());
        TestCaseValidationResult valResult = validationService.validate(testCase, existingObjectIds);
        if (!valResult.isValid()) {
            boolean onlyUnassociatedFileUpload = valResult.getIssues().stream()
                    .filter(i -> i.getSeverity() == ValidationSeverity.ERROR)
                    .allMatch(i -> (i.getField() != null && i.getField().startsWith("parameters.filePath"))
                            || (i.getMessage() != null && (i.getMessage().contains("File upload step requires") || i.getMessage().contains("Action UPLOAD_FILE requires"))));
            if (!onlyUnassociatedFileUpload) {
                String errorMsg = valResult.getIssues().stream()
                        .filter(i -> i.getSeverity() == ValidationSeverity.ERROR)
                        .map(ValidationIssue::getMessage)
                        .collect(Collectors.joining("; "));
                throw new IllegalArgumentException("Test case validation failed: " + errorMsg);
            }
            for (ValidationIssue issue : valResult.getIssues()) {
                warnings.add(issue.getMessage());
            }
        }

        // 4. Persist TestCase YAML
        gitRepositoryService.executeGuardedMutation(
                projectPath,
                "tests/" + testCaseId + ".yaml",
                "Create test case: " + testCase.getName(),
                null,
                () -> {
                    testCaseFilesystemService.saveTestCase(projectPath, testCase);
                    return null;
                });

        // 5. Build Response
        TestCaseResponse testCaseResponse = toResponse(testCase);
        return new ImportRecordedTestCaseResponse(
                testCaseResponse,
                createdSummaries,
                reusedSummaries,
                importedStepCount,
                omittedStepCount,
                warnings,
                receipt);
    }

    /**
     * Normalizes recorded steps, resolving redundant submits and correlating Enter
     * keypresses.
     */
    private List<ImportRecordedTestStepDto> normalizeStepStream(List<ImportRecordedTestStepDto> rawSteps,
            List<String> warnings) {
        if (rawSteps == null || rawSteps.isEmpty())
            return Collections.emptyList();

        List<ImportRecordedTestStepDto> sorted = rawSteps.stream()
                .sorted(Comparator.comparingInt(ImportRecordedTestStepDto::getClientSequence))
                .collect(Collectors.toList());

        List<ImportRecordedTestStepDto> normalized = new ArrayList<>();

        for (int i = 0; i < sorted.size(); i++) {
            ImportRecordedTestStepDto curr = sorted.get(i);
            String action = curr.getAction() != null ? curr.getAction().toUpperCase().trim() : "";

            // Bug A Defense-in-depth: Normalize sensitive fields to SET_TEXT with
            // redacted/empty text
            if (curr.isSensitive()) {
                if ("CLEAR_TEXT".equals(action)) {
                    log.info("Normalizing sensitive CLEAR_TEXT step #{} to SET_TEXT with redacted/empty value.",
                            curr.getClientSequence());
                    curr.setAction("SET_TEXT");
                    action = "SET_TEXT";
                }
                Map<String, Object> params = curr.getParameters() != null ? new LinkedHashMap<>(curr.getParameters())
                        : new LinkedHashMap<>();
                params.put("text", "");
                curr.setParameters(params);
            }

            if ("SUBMIT".equals(action)) {
                // Rule 1: Check if immediately preceding step was a CLICK on the submit button
                if (!normalized.isEmpty()) {
                    ImportRecordedTestStepDto prev = normalized.get(normalized.size() - 1);
                    if ("CLICK".equalsIgnoreCase(prev.getAction())) {
                        if (isSameTarget(prev, curr.getSubmitter())) {
                            log.debug("Discarding redundant SUBMIT event matching preceding CLICK on submit button.");
                            continue; // Discard duplicate submit
                        }
                    }
                    // Rule 2: Check if immediately preceding step was PRESS_KEY(Enter) on an input
                    if ("PRESS_KEY".equalsIgnoreCase(prev.getAction())) {
                        log.debug("Discarding redundant SUBMIT event following PRESS_KEY(Enter).");
                        continue; // Discard duplicate submit
                    }
                }

                // Rule 3: Submitter present without click: synthesize CLICK on submitter
                if (curr.getSubmitter() != null && curr.getSubmitter().getLocators() != null
                        && !curr.getSubmitter().getLocators().isEmpty()) {
                    ImportRecordedTestStepDto clickStep = new ImportRecordedTestStepDto();
                    clickStep.setClientSequence(curr.getClientSequence());
                    clickStep.setAction("CLICK");
                    clickStep.setTargetDescription(
                            "Submit: " + (curr.getSubmitter().getText() != null ? curr.getSubmitter().getText()
                                    : curr.getSubmitter().getTagName()));
                    clickStep.setSuggestedObjectName("btn_submit");
                    clickStep.setLocators(curr.getSubmitter().getLocators());
                    normalized.add(clickStep);
                    continue;
                }

                // Rule 5: Programmatic or ambiguous submit without submitter locators: discard
                // or warn
                warnings.add("Step #" + curr.getClientSequence() + " (SUBMIT) lacked identifiable submitter; omitted.");
                continue;
            }

            // Bug B/C Defense-in-depth: Discard redundant OPEN_URL step immediately
            // following an interaction that navigated
            if ("OPEN_URL".equals(action) && !normalized.isEmpty()) {
                ImportRecordedTestStepDto prev = normalized.get(normalized.size() - 1);
                String prevAction = prev.getAction() != null ? prev.getAction().toUpperCase().trim() : "";
                if ("CLICK".equals(prevAction) || "SUBMIT".equals(prevAction)) {
                    Object navigatedTo = prev.getNavigatedTo() != null
                            ? prev.getNavigatedTo()
                            : (prev.getParameters() != null ? prev.getParameters().get("navigatedTo") : null);
                    String targetUrl = curr.getTargetUrl();
                    if (targetUrl == null && curr.getParameters() != null && curr.getParameters().containsKey("url")) {
                        targetUrl = String.valueOf(curr.getParameters().get("url"));
                    }
                    if (navigatedTo != null && targetUrl != null
                            && navigatedTo.toString().trim().equalsIgnoreCase(targetUrl.trim())) {
                        log.info(
                                "Discarding redundant OPEN_URL step ({}) matching prior {} step's navigatedTo attribute.",
                                targetUrl, prevAction);
                        continue;
                    }
                }
            }

            // Deduplicate redundant generic CLICK steps generated during a physical
            // double-click (up to 2 clicks on same target)
            if ("DOUBLE_CLICK".equals(action) && !normalized.isEmpty()) {
                int removed = 0;
                while (!normalized.isEmpty() && removed < 2
                        && "CLICK".equalsIgnoreCase(normalized.get(normalized.size() - 1).getAction())
                        && isSameStepTarget(normalized.get(normalized.size() - 1), curr)) {
                    log.info("Removing redundant generic CLICK step preceding DOUBLE_CLICK on same target.");
                    normalized.remove(normalized.size() - 1);
                    removed++;
                }
            }

            // Deduplicate redundant CLICK when semantic action exists (CHECK, UNCHECK,
            // SELECT_RADIO, SELECT_OPTION, SET_RANGE_VALUE, SET_COLOR, SET_DATE_TIME, Phase
            // 9 actions)
            boolean isSemanticFormAction = "CHECK".equals(action) || "UNCHECK".equals(action) ||
                    "SELECT_RADIO".equals(action) || "SELECT_OPTION".equals(action) ||
                    "SET_RANGE_VALUE".equals(action) || "SET_COLOR".equals(action) || "SET_DATE_TIME".equals(action) ||
                    "SELECT_COMBOBOX_OPTION".equals(action) || "SELECT_CALENDAR_DATE".equals(action) ||
                    "SET_SLIDER_VALUE".equals(action) || "INTERACT_TABLE_CELL".equals(action) ||
                    "EXPAND_TREE_NODE".equals(action) || "SELECT_TREE_NODE".equals(action);

            if (isSemanticFormAction && !normalized.isEmpty()) {
                ImportRecordedTestStepDto prev = normalized.get(normalized.size() - 1);
                if ("CLICK".equalsIgnoreCase(prev.getAction()) && isSameStepTarget(prev, curr)) {
                    log.info("Removing redundant generic CLICK step preceding semantic {} on same target.", action);
                    normalized.remove(normalized.size() - 1);
                }
            } else if ("CLICK".equals(action) && !normalized.isEmpty()) {
                ImportRecordedTestStepDto prev = normalized.get(normalized.size() - 1);
                String prevAct = prev.getAction() != null ? prev.getAction().toUpperCase().trim() : "";
                boolean prevIsSemantic = "CHECK".equals(prevAct) || "UNCHECK".equals(prevAct) ||
                        "SELECT_RADIO".equals(prevAct) || "SELECT_OPTION".equals(prevAct) ||
                        "SET_RANGE_VALUE".equals(prevAct) || "SET_COLOR".equals(prevAct)
                        || "SET_DATE_TIME".equals(prevAct) ||
                        "SELECT_COMBOBOX_OPTION".equals(prevAct) || "SELECT_CALENDAR_DATE".equals(prevAct) ||
                        "SET_SLIDER_VALUE".equals(prevAct) || "INTERACT_TABLE_CELL".equals(prevAct) ||
                        "EXPAND_TREE_NODE".equals(prevAct) || "SELECT_TREE_NODE".equals(prevAct);
                if (prevIsSemantic && isSameStepTarget(prev, curr)) {
                    log.info("Discarding redundant generic CLICK step following semantic {} on same target.", prevAct);
                    continue;
                }

                // Coalesce custom dropdown trigger click + option selection click
                if ("CLICK".equalsIgnoreCase(prev.getAction()) && isDropdownTrigger(prev) && isDropdownOption(curr)) {
                    log.info("Coalescing custom dropdown trigger CLICK and option CLICK into SELECT_CUSTOM_OPTION");
                    normalized.remove(normalized.size() - 1); // remove trigger click
                    ImportRecordedTestStepDto customStep = new ImportRecordedTestStepDto();
                    customStep.setClientSequence(prev.getClientSequence());
                    customStep.setAction("SELECT_CUSTOM_OPTION");
                    customStep.setTargetDescription("Custom Dropdown: "
                            + (curr.getTargetDescription() != null ? curr.getTargetDescription() : "option"));
                    customStep.setSuggestedObjectName(
                            prev.getSuggestedObjectName() != null ? prev.getSuggestedObjectName() : "dropdown_trigger");
                    customStep.setLocators(prev.getLocators());
                    Map<String, Object> customParams = new LinkedHashMap<>();
                    String optText = extractOptionText(curr);
                    if (optText != null && !optText.isBlank()) {
                        customParams.put("optionText", optText);
                    }
                    customStep.setParameters(customParams);
                    normalized.add(customStep);
                    continue;
                }
            }

            normalized.add(curr);
        }

        return normalized;
    }

    private boolean isSameStepTarget(ImportRecordedTestStepDto s1, ImportRecordedTestStepDto s2) {
        if (s1 == null || s2 == null)
            return false;
        if (s1.getLocators() == null || s2.getLocators() == null)
            return false;
        for (ImportLocatorCandidateDto l1 : s1.getLocators()) {
            for (ImportLocatorCandidateDto l2 : s2.getLocators()) {
                if (l1.getStrategy() != null && l1.getStrategy().equalsIgnoreCase(l2.getStrategy())) {
                    if (l1.getValue() != null && l1.getValue().equalsIgnoreCase(l2.getValue())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isDropdownTrigger(ImportRecordedTestStepDto step) {
        if (step == null)
            return false;
        String desc = step.getTargetDescription() != null ? step.getTargetDescription().toLowerCase() : "";
        String objName = step.getSuggestedObjectName() != null ? step.getSuggestedObjectName().toLowerCase() : "";
        if (desc.contains("combobox") || desc.contains("dropdown") || desc.contains("select") ||
                objName.contains("dropdown") || objName.contains("select") || objName.contains("combobox")) {
            return true;
        }
        if (step.getLocators() != null) {
            for (ImportLocatorCandidateDto loc : step.getLocators()) {
                String val = loc.getValue() != null ? loc.getValue().toLowerCase() : "";
                if (val.contains("ant-select") || val.contains("mui-select") || val.contains("dropdown") ||
                        val.contains("select-selection") || val.contains("combobox")) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isDropdownOption(ImportRecordedTestStepDto step) {
        if (step == null)
            return false;
        String desc = step.getTargetDescription() != null ? step.getTargetDescription().toLowerCase() : "";
        if (desc.contains("option") || desc.contains("listbox")) {
            return true;
        }
        if (step.getLocators() != null) {
            for (ImportLocatorCandidateDto loc : step.getLocators()) {
                String val = loc.getValue() != null ? loc.getValue().toLowerCase() : "";
                if (val.contains("role='option'") || val.contains("role=\"option\"") ||
                        val.contains("ant-select-item-option") || val.contains("muiautocomplete-option") ||
                        val.contains("option")) {
                    return true;
                }
            }
        }
        return false;
    }

    private String extractOptionText(ImportRecordedTestStepDto step) {
        if (step == null)
            return null;
        if (step.getParameters() != null && step.getParameters().get("text") != null) {
            return String.valueOf(step.getParameters().get("text")).trim();
        }
        String desc = step.getTargetDescription();
        if (desc != null && !desc.isBlank()) {
            return desc.replace("Option: ", "").replace("Click ", "").trim();
        }
        return null;
    }

    private boolean isSameTarget(ImportRecordedTestStepDto clickStep, ImportSubmitterMetadataDto submitter) {
        if (submitter == null)
            return false;
        if (clickStep.getLocators() == null || submitter.getLocators() == null)
            return false;

        // Check if any test ID or CSS match
        for (ImportLocatorCandidateDto l1 : clickStep.getLocators()) {
            for (ImportLocatorCandidateDto l2 : submitter.getLocators()) {
                if (l1.getStrategy() != null && l1.getStrategy().equalsIgnoreCase(l2.getStrategy())) {
                    if (l1.getValue() != null && l1.getValue().equalsIgnoreCase(l2.getValue())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private String resolveOrCreateTestObject(
            ImportRecordedTestStepDto candidateDto,
            Path projectPath,
            Repository repo,
            RevTree headTree,
            Path objectsDir,
            String importOperationId,
            List<TestObject> existingObjects,
            Set<String> usedNames,
            List<String> createdObjectIds,
            List<String> reusedObjectIds,
            List<TestObjectSummaryResponse> createdSummaries,
            List<TestObjectSummaryResponse> reusedSummaries) {

        TestObject candidate = buildCandidateObject(candidateDto);
        Optional<TestObject> matching = existingObjects.stream()
                .filter(existing -> hasMatchingLocators(existing, candidate))
                .findFirst();

        if (matching.isPresent()) {
            TestObject reused = matching.get();
            String objId = reused.getId();
            if (!reusedObjectIds.contains(objId)) {
                reusedObjectIds.add(objId);
                reusedSummaries.add(TestObjectSummaryResponse.from(reused));
            }
            if (repo != null && headTree != null) {
                try (TreeWalk tw = TreeWalk.forPath(repo, "objects/" + objId + ".yaml", headTree)) {
                    if (tw == null) {
                        log.info("Reused object '{}' is untracked in Git HEAD; registering for staging.", objId);
                        gitRepositoryService.executeGuardedMutation(
                                projectPath,
                                "objects/" + objId + ".yaml",
                                "Stage uncommitted reused object: " + reused.getName(),
                                null,
                                () -> null);
                    }
                } catch (Exception ex) {
                    log.warn("Failed to check Git status for reused object {}: {}", objId, ex.getMessage());
                }
            }
            return objId;
        } else {
            String uniqueName = generateUniqueObjectName(candidate.getName(), usedNames);
            usedNames.add(uniqueName.toLowerCase());
            candidate.setName(uniqueName);
            candidate.setOriginOperationId(importOperationId);

            gitRepositoryService.executeGuardedMutation(
                    projectPath,
                    "objects/" + candidate.getId() + ".yaml",
                    "Create object: " + candidate.getName(),
                    null,
                    () -> {
                        objectRepositoryFilesystemService.saveObject(objectsDir, candidate);
                        return null;
                    });

            String objId = candidate.getId();
            createdObjectIds.add(objId);
            createdSummaries.add(TestObjectSummaryResponse.from(candidate));
            existingObjects.add(candidate);
            return objId;
        }
    }

    private TestObject buildCandidateObject(ImportRecordedTestStepDto stepDto) {
        TestObject candidate = new TestObject();
        candidate.setId(UUID.randomUUID().toString());
        String name = stepDto.getSuggestedObjectName();
        if (name == null || name.isBlank()) {
            name = (stepDto.getTargetDescription() != null && !stepDto.getTargetDescription().isBlank())
                    ? sanitizeObjectName(stepDto.getTargetDescription())
                    : "obj_" + stepDto.getAction().toLowerCase();
        }
        candidate.setName(name);
        candidate.setDescription(stepDto.getTargetDescription() != null ? stepDto.getTargetDescription()
                : "Recorded from browser extension");
        candidate.setCategory("Recorded");

        List<TestObjectLocator> locators = new ArrayList<>();
        if (stepDto.getLocators() != null) {
            for (int i = 0; i < stepDto.getLocators().size(); i++) {
                ImportLocatorCandidateDto dto = stepDto.getLocators().get(i);
                TestObjectLocator loc = new TestObjectLocator(
                        UUID.randomUUID().toString(),
                        dto.toLocatorStrategy(),
                        dto.getValue(),
                        dto.getPriority() > 0 ? dto.getPriority() : (i + 1),
                        true,
                        false);
                locators.add(loc);
            }
        }
        candidate.setLocators(locators);
        String nowIso = java.time.format.DateTimeFormatter.ISO_INSTANT.format(java.time.Instant.now());
        candidate.setCreatedAt(nowIso);
        candidate.setUpdatedAt(nowIso);
        return candidate;
    }

    private String buildStepName(ActionType action, ImportRecordedTestStepDto stepDto, String targetObjectId,
            List<TestObject> objects) {
        String objName = "element";
        if (targetObjectId != null) {
            objName = objects.stream()
                    .filter(o -> o.getId().equals(targetObjectId))
                    .map(TestObject::getName)
                    .findFirst()
                    .orElse(targetObjectId);
        }

        switch (action) {
            case OPEN_URL:
                return "Open " + (stepDto.getTargetUrl() != null ? stepDto.getTargetUrl() : "URL");
            case CLICK:
                return "Click " + objName;
            case SET_TEXT:
                return "Set text in " + objName;
            case CLEAR_TEXT:
                return "Clear text in " + objName;
            case SELECT_OPTION:
                String val = stepDto.getParameters() != null && stepDto.getParameters().get("optionValue") != null
                        ? String.valueOf(stepDto.getParameters().get("optionValue"))
                        : (stepDto.getParameters() != null ? String.valueOf(stepDto.getParameters().get("optionLabel"))
                                : "option");
                return "Select option '" + val + "' in " + objName;
            case SELECT_CUSTOM_OPTION:
                String custVal = stepDto.getParameters() != null && stepDto.getParameters().get("optionText") != null
                        ? String.valueOf(stepDto.getParameters().get("optionText"))
                        : "custom option";
                return "Select custom option '" + custVal + "' in " + objName;
            case CHECK:
                return "Check " + objName;
            case UNCHECK:
                return "Uncheck " + objName;
            case SET_CHECKED:
                boolean chk = stepDto.getParameters() != null
                        && Boolean.parseBoolean(String.valueOf(stepDto.getParameters().get("checked")));
                return (chk ? "Check " : "Uncheck ") + objName;
            case SELECT_RADIO:
                return "Select radio " + objName;
            case SET_RANGE_VALUE:
                Object rVal = stepDto.getParameters() != null ? stepDto.getParameters().get("value") : "";
                return "Set range value to " + rVal + " on " + objName;
            case SET_COLOR:
                Object cVal = stepDto.getParameters() != null ? stepDto.getParameters().get("value") : "";
                return "Set color to " + cVal + " on " + objName;
            case SET_DATE_TIME:
                Object dtVal = stepDto.getParameters() != null ? stepDto.getParameters().get("value") : "";
                return "Set date/time to " + dtVal + " on " + objName;
            case VERIFY_CHECKED:
                return "Verify " + objName + " is checked";
            case VERIFY_NOT_CHECKED:
                return "Verify " + objName + " is not checked";
            case VERIFY_RADIO_SELECTED:
                return "Verify radio " + objName + " is selected";
            case VERIFY_RADIO_NOT_SELECTED:
                return "Verify radio " + objName + " is not selected";
            case VERIFY_SELECTED_OPTION:
                return "Verify selected option on " + objName;
            case PRESS_KEY:
                String pKey = stepDto.getParameters() != null && stepDto.getParameters().get("key") != null
                        ? String.valueOf(stepDto.getParameters().get("key"))
                        : "key";
                return targetObjectId != null ? "Press " + pKey + " on " + objName : "Press " + pKey;
            case DOUBLE_CLICK:
                return "Double click " + objName;
            case RIGHT_CLICK:
                return "Right click " + objName;
            case HOVER:
                return "Hover over " + objName;
            case DRAG_TO:
                String destObjId = stepDto.getParameters() != null
                        ? (String) stepDto.getParameters().get("destinationObjectId")
                        : null;
                String destName = "destination";
                if (destObjId != null) {
                    destName = objects.stream().filter(o -> o.getId().equals(destObjId)).map(TestObject::getName)
                            .findFirst().orElse(destObjId);
                }
                return "Drag " + objName + " to " + destName;
            case SCROLL_PAGE:
                String dir = stepDto.getParameters() != null && stepDto.getParameters().get("direction") != null
                        ? String.valueOf(stepDto.getParameters().get("direction"))
                        : "down";
                return targetObjectId != null ? "Scroll container " + objName : "Scroll page " + dir;
            case UPLOAD_FILE:
                Map<String, Object> uParams = stepDto.getParameters() != null ? stepDto.getParameters()
                        : Collections.emptyMap();
                if (Boolean.TRUE.equals(uParams.get("clear"))
                        || "true".equalsIgnoreCase(String.valueOf(uParams.get("clear")))) {
                    return "Clear file selection on " + objName;
                }
                String recName = (String) uParams.get("recordedFileName");
                if (recName != null && !recName.isBlank()) {
                    return "Upload file (" + recName + ") to " + objName;
                }
                return "Upload file to " + objName;
            case HANDLE_DIALOG:
                String dOp = stepDto.getParameters() != null && stepDto.getParameters().get("operation") != null
                        ? String.valueOf(stepDto.getParameters().get("operation"))
                        : "accept";
                return "Handle dialog (" + dOp + ")";
            case SELECT_FILE_CHOOSER:
                return "Select file via chooser on " + objName;
            case SWITCH_TAB:
                String sTitle = stepDto.getParameters() != null && stepDto.getParameters().get("title") != null
                        ? String.valueOf(stepDto.getParameters().get("title"))
                        : null;
                return sTitle != null ? "Switch to tab '" + sTitle + "'" : "Switch tab";
            case CLOSE_TAB:
                return "Close tab";
            case SWITCH_TO_MAIN_TAB:
                return "Switch to main tab";
            case DOWNLOAD_FILE:
                return "Download file via " + objName;
            case SET_CONTENTEDITABLE_TEXT:
                return "Set rich text on " + objName;
            case FORMAT_RICH_TEXT:
                String fCmd = stepDto.getParameters() != null && stepDto.getParameters().get("command") != null
                        ? String.valueOf(stepDto.getParameters().get("command"))
                        : "format";
                return "Format rich text (" + fCmd + ") on " + objName;
            case SELECT_COMBOBOX_OPTION:
                String cboQuery = stepDto.getParameters() != null && stepDto.getParameters().get("searchQuery") != null
                        ? String.valueOf(stepDto.getParameters().get("searchQuery"))
                        : (stepDto.getParameters() != null && stepDto.getParameters().get("optionText") != null
                                ? String.valueOf(stepDto.getParameters().get("optionText"))
                                : "");
                return !cboQuery.isBlank() ? "Select combobox option '" + cboQuery + "' on " + objName
                        : "Select combobox option on " + objName;
            case SELECT_CALENDAR_DATE:
                String calDate = stepDto.getParameters() != null && stepDto.getParameters().get("date") != null
                        ? String.valueOf(stepDto.getParameters().get("date"))
                        : "date";
                return "Select calendar date (" + calDate + ") on " + objName;
            case SET_SLIDER_VALUE:
                Object sVal = stepDto.getParameters() != null ? stepDto.getParameters().get("targetValue") : "";
                return "Set slider value to " + sVal + " on " + objName;
            case INTERACT_TABLE_CELL:
                String cellOp = stepDto.getParameters() != null && stepDto.getParameters().get("operation") != null
                        ? String.valueOf(stepDto.getParameters().get("operation"))
                        : "CLICK";
                return "Interact with table cell (" + cellOp + ") on " + objName;
            case EXPAND_TREE_NODE:
                return "Expand tree node on " + objName;
            case SELECT_TREE_NODE:
                return "Select tree node on " + objName;
            case SCROLL_TO_VIRTUAL_ITEM:
                return "Scroll to virtual item on " + objName;
            default:
                return action.name() + " on " + objName;
        }
    }

    private Map<String, Object> buildStepParameters(ActionType action, ImportRecordedTestStepDto stepDto) {
        Map<String, Object> params = new LinkedHashMap<>();
        Map<String, Object> source = stepDto.getParameters() != null ? stepDto.getParameters() : Collections.emptyMap();

        switch (action) {
            case OPEN_URL:
                String url = stepDto.getTargetUrl();
                if (url == null && source.containsKey("url")) {
                    url = String.valueOf(source.get("url"));
                }
                params.put("url", url != null ? url.trim() : "");
                break;

            case SET_TEXT:
                // Strict sensitive field scrubbing
                if (stepDto.isSensitive()) {
                    params.put("text", "");
                } else if (source.containsKey("text")) {
                    params.put("text", String.valueOf(source.get("text")));
                } else {
                    params.put("text", "");
                }
                if (source.containsKey("append")) {
                    params.put("append", Boolean.parseBoolean(String.valueOf(source.get("append"))));
                }
                if (source.containsKey("typingDelayMs")) {
                    try {
                        params.put("typingDelayMs", Integer.parseInt(String.valueOf(source.get("typingDelayMs"))));
                    } catch (NumberFormatException ignored) {
                    }
                }
                break;

            case SELECT_OPTION:
                if (source.containsKey("optionValue")) {
                    params.put("optionValue", String.valueOf(source.get("optionValue")));
                }
                if (source.containsKey("optionLabel")) {
                    params.put("optionLabel", String.valueOf(source.get("optionLabel")).trim());
                }
                if (source.containsKey("optionIndex")) {
                    params.put("optionIndex", source.get("optionIndex"));
                }
                if (source.containsKey("optionValues")) {
                    params.put("optionValues", source.get("optionValues"));
                }
                if (source.containsKey("optionLabels")) {
                    params.put("optionLabels", source.get("optionLabels"));
                }
                if (source.containsKey("optionIndexes")) {
                    params.put("optionIndexes", source.get("optionIndexes"));
                }
                break;

            case SELECT_CUSTOM_OPTION:
                params.putAll(source);
                break;

            case SET_CHECKED:
                if (source.containsKey("checked")) {
                    params.put("checked", Boolean.parseBoolean(String.valueOf(source.get("checked"))));
                }
                break;

            case SET_RANGE_VALUE:
            case SET_COLOR:
            case SET_DATE_TIME:
                if (source.containsKey("value")) {
                    params.put("value", source.get("value"));
                }
                break;

            case VERIFY_SELECTED_OPTION:
                params.putAll(source);
                break;

            case PRESS_KEY:
                params.put("key", source.getOrDefault("key", "Enter"));
                break;

            case DRAG_TO:
                if (source.containsKey("destinationObjectId")) {
                    params.put("destinationObjectId", String.valueOf(source.get("destinationObjectId")));
                }
                if (source.containsKey("force")) {
                    params.put("force", Boolean.parseBoolean(String.valueOf(source.get("force"))));
                }
                break;

            case SCROLL_PAGE:
                if (source.containsKey("direction")) {
                    params.put("direction", String.valueOf(source.get("direction")).toUpperCase(Locale.ROOT));
                }
                if (source.containsKey("amount")) {
                    params.put("amount", source.get("amount"));
                }
                if (source.containsKey("deltaX")) {
                    params.put("deltaX", source.get("deltaX"));
                }
                if (source.containsKey("deltaY")) {
                    params.put("deltaY", source.get("deltaY"));
                }
                break;

            case UPLOAD_FILE:
                if (source.containsKey("clear")) {
                    params.put("clear", Boolean.parseBoolean(String.valueOf(source.get("clear"))));
                }
                if (source.containsKey("filePath")) {
                    params.put("filePath", String.valueOf(source.get("filePath")));
                }
                if (source.containsKey("filePaths")) {
                    params.put("filePaths", source.get("filePaths"));
                }
                if (source.containsKey("recordedFileName")) {
                    params.put("recordedFileName", String.valueOf(source.get("recordedFileName")));
                }
                if (source.containsKey("recordedFileNames")) {
                    params.put("recordedFileNames", source.get("recordedFileNames"));
                }
                if (source.containsKey("unassociated")) {
                    params.put("unassociated", Boolean.parseBoolean(String.valueOf(source.get("unassociated"))));
                }
                boolean hasFp = params.containsKey("filePath") && !String.valueOf(params.get("filePath")).isBlank();
                boolean hasFps = params.containsKey("filePaths") && params.get("filePaths") instanceof List<?> fl && !fl.isEmpty();
                boolean isClr = Boolean.TRUE.equals(params.get("clear"));
                if (!hasFp && !hasFps && !isClr) {
                    params.put("unassociated", true);
                    if (!params.containsKey("filePath")) {
                        params.put("filePath", "");
                    }
                }
                break;

            case SELECT_COMBOBOX_OPTION:
                params.putAll(source);
                if (!params.containsKey("optionText") && params.containsKey("searchQuery")) {
                    params.put("optionText", params.get("searchQuery"));
                }
                if (!params.containsKey("optionText") && params.containsKey("targetText")) {
                    params.put("optionText", params.get("targetText"));
                }
                break;

            case SET_SLIDER_VALUE:
                params.putAll(source);
                if (!params.containsKey("value") && params.containsKey("targetValue")) {
                    params.put("value", params.get("targetValue"));
                }
                break;

            case EXPAND_TREE_NODE:
                params.putAll(source);
                if (params.containsKey("desiredState") && params.get("desiredState") != null) {
                    String ds = String.valueOf(params.get("desiredState")).trim().toUpperCase(Locale.ROOT);
                    if ("EXPANDED".equals(ds))
                        ds = "EXPAND";
                    if ("COLLAPSED".equals(ds))
                        ds = "COLLAPSE";
                    params.put("desiredState", ds);
                }
                break;

            default:
                params.putAll(source);
                break;
        }

        return params;
    }

    private String sanitizeObjectName(String description) {
        String cleaned = description.replaceAll("[^a-zA-Z0-9_ -]", "").trim();
        if (cleaned.length() > 30) {
            cleaned = cleaned.substring(0, 30).trim();
        }
        if (cleaned.isBlank() || !Character.isLetterOrDigit(cleaned.charAt(0))) {
            cleaned = "obj_" + cleaned;
        }
        return cleaned.replaceAll("\\s+", "_");
    }

    private String generateUniqueObjectName(String baseName, Set<String> usedNames) {
        String candidate = baseName;
        int suffix = 1;
        while (usedNames.contains(candidate.toLowerCase())) {
            candidate = baseName + "_" + (++suffix);
        }
        return candidate;
    }

    private boolean hasMatchingLocators(TestObject existing, TestObject candidate) {
        if (existing == null || candidate == null)
            return false;
        if (existing.getLocators() == null || candidate.getLocators() == null)
            return false;

        // 1. Strict TEST_ID matching
        String existingTestId = getFirstLocatorValue(existing, LocatorStrategy.TEST_ID);
        String candidateTestId = getFirstLocatorValue(candidate, LocatorStrategy.TEST_ID);
        if (existingTestId != null || candidateTestId != null) {
            if (existingTestId != null && candidateTestId != null) {
                return existingTestId.equalsIgnoreCase(candidateTestId);
            }
            return false;
        }

        // 2. Strict ID matching (#id)
        String existingId = getCssIdValue(existing);
        String candidateId = getCssIdValue(candidate);
        if (existingId != null || candidateId != null) {
            if (existingId != null && candidateId != null) {
                return existingId.equalsIgnoreCase(candidateId);
            }
            return false;
        }

        // 3. Fallback matching (excluding generic ROLE and TEXT)
        for (TestObjectLocator l1 : existing.getLocators()) {
            if (!l1.isEnabled() || l1.getValue() == null || l1.getValue().isBlank())
                continue;
            if (l1.getStrategy() == LocatorStrategy.ROLE || l1.getStrategy() == LocatorStrategy.TEXT)
                continue;

            for (TestObjectLocator l2 : candidate.getLocators()) {
                if (!l2.isEnabled() || l2.getValue() == null || l2.getValue().isBlank())
                    continue;
                if (l2.getStrategy() == LocatorStrategy.ROLE || l2.getStrategy() == LocatorStrategy.TEXT)
                    continue;

                if (l1.getStrategy() == l2.getStrategy() &&
                        l1.getValue().trim().equalsIgnoreCase(l2.getValue().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    private String getFirstLocatorValue(TestObject obj, LocatorStrategy strategy) {
        if (obj == null || obj.getLocators() == null)
            return null;
        for (TestObjectLocator loc : obj.getLocators()) {
            if (loc.isEnabled() && loc.getStrategy() == strategy && loc.getValue() != null
                    && !loc.getValue().isBlank()) {
                return loc.getValue().trim();
            }
        }
        return null;
    }

    private String getCssIdValue(TestObject obj) {
        if (obj == null || obj.getLocators() == null)
            return null;
        for (TestObjectLocator loc : obj.getLocators()) {
            if (loc.isEnabled() && loc.getStrategy() == LocatorStrategy.CSS && loc.getValue() != null) {
                String val = loc.getValue().trim();
                if (val.startsWith("#") && !val.contains(" ") && !val.contains(">")) {
                    return val.substring(1);
                }
            }
        }
        return null;
    }

    /**
     * Reconstructs an idempotent replay response from committed Git HEAD
     * definitions.
     */
    private ImportRecordedTestCaseResponse reconstructReplayResponse(Path projectPath, Repository repo,
            RevTree headTree, TestCase committedCase) {
        TestCaseResponse testCaseResponse = toResponse(committedCase);
        ImportReceipt receipt = committedCase.getImportReceipt();

        List<TestObjectSummaryResponse> createdObjects = new ArrayList<>();
        List<TestObjectSummaryResponse> reusedObjects = new ArrayList<>();
        List<String> warnings = new ArrayList<>(receipt.warnings());

        // Check if test case was modified after import
        if (committedCase.getUpdatedAt() != null && receipt.importedAt() != null) {
            if (committedCase.getUpdatedAt().compareTo(receipt.importedAt()) > 0) {
                warnings.add("Test case has been modified since initial import; current definition returned.");
            }
        }

        // Load objects from Git HEAD
        for (String id : receipt.createdObjectIds()) {
            TestObject obj = readObjectFromTree(repo, headTree, id);
            if (obj != null) {
                createdObjects.add(TestObjectSummaryResponse.from(obj));
            } else {
                warnings.add("Referenced created object '" + id + "' was deleted since initial import.");
            }
        }

        for (String id : receipt.reusedObjectIds()) {
            TestObject obj = readObjectFromTree(repo, headTree, id);
            if (obj != null) {
                reusedObjects.add(TestObjectSummaryResponse.from(obj));
            } else {
                warnings.add("Referenced reused object '" + id + "' was deleted since initial import.");
            }
        }

        return new ImportRecordedTestCaseResponse(
                testCaseResponse,
                createdObjects,
                reusedObjects,
                receipt.importedStepCount(),
                receipt.omittedStepCount(),
                warnings,
                receipt);
    }

    private TestObject readObjectFromTree(Repository repo, RevTree tree, String objectId) {
        String path = "objects/" + objectId + ".yaml";
        try (TreeWalk treeWalk = TreeWalk.forPath(repo, path, tree)) {
            if (treeWalk != null) {
                ObjectId blobId = treeWalk.getObjectId(0);
                ObjectLoader loader = repo.open(blobId);
                return yamlMapper.readValue(loader.getBytes(), TestObject.class);
            }
        } catch (Exception ex) {
            log.warn("Failed to read object '{}' from Git tree: {}", objectId, ex.getMessage());
        }
        return null;
    }

    private TestCase findCommittedTestCaseByOperationId(Repository repo, RevTree headTree, String operationId) {
        try (TreeWalk treeWalk = new TreeWalk(repo)) {
            treeWalk.addTree(headTree);
            treeWalk.setRecursive(true);
            while (treeWalk.next()) {
                String path = treeWalk.getPathString();
                if (path.startsWith("tests/") && path.endsWith(".yaml")) {
                    ObjectId blobId = treeWalk.getObjectId(0);
                    ObjectLoader loader = repo.open(blobId);
                    try {
                        TestCase tc = yamlMapper.readValue(loader.getBytes(), TestCase.class);
                        if (tc.getImportReceipt() != null && operationId.equals(tc.getImportReceipt().operationId())) {
                            return tc;
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (IOException e) {
            log.warn("Failed to scan Git HEAD tree for test cases: {}", e.getMessage());
        }
        return null;
    }

    private void purgeUncommittedRemnants(Path projectPath, Repository repo, TestCase uncommittedCase) {
        try {
            // Delete tests/<id>.yaml
            Path tcPath = testCaseFilesystemService.resolveTestCasePath(projectPath, uncommittedCase.getId());
            Files.deleteIfExists(tcPath);

            // Delete untracked objects
            ImportReceipt receipt = uncommittedCase.getImportReceipt();
            if (receipt != null && receipt.createdObjectIds() != null) {
                ObjectId headId = repo.resolve(Constants.HEAD);
                RevTree headTree = headId != null ? new RevWalk(repo).parseCommit(headId).getTree() : null;

                for (String objId : receipt.createdObjectIds()) {
                    String relPath = "objects/" + objId + ".yaml";
                    boolean inHead = false;
                    if (headTree != null) {
                        try (TreeWalk tw = TreeWalk.forPath(repo, relPath, headTree)) {
                            inHead = (tw != null);
                        }
                    }
                    if (!inHead) {
                        Path objPath = projectPath.resolve(relPath);
                        Files.deleteIfExists(objPath);
                        try (Git git = new Git(repo)) {
                            git.reset().addPath(relPath).call();
                        } catch (Exception ignored) {
                        }
                    }
                }
                try (Git git = new Git(repo)) {
                    git.reset().addPath("tests/" + uncommittedCase.getId() + ".yaml").call();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to purge uncommitted remnants for {}: {}", uncommittedCase.getId(), ex.getMessage());
        }
    }

    private void cleanStagingRemnantsForOperation(Path projectPath, Repository repo, String operationId) {
        try (Git git = new Git(repo)) {
            Status status = git.status().call();
            Set<String> stagedPaths = new HashSet<>(status.getAdded());
            stagedPaths.addAll(status.getChanged());
            Path objectsDir = objectRepositoryFilesystemService.getObjectsDirectory(projectPath);

            ObjectId headId = repo.resolve(Constants.HEAD);
            RevTree headTree = headId != null ? new RevWalk(repo).parseCommit(headId).getTree() : null;

            for (String relPath : stagedPaths) {
                if (relPath.startsWith("objects/") && relPath.endsWith(".yaml")) {
                    String objId = relPath.substring("objects/".length(), relPath.length() - ".yaml".length());
                    Path objFile = objectsDir.resolve(objId + ".yaml");
                    if (Files.exists(objFile)) {
                        try {
                            TestObject obj = yamlMapper.readValue(Files.readAllBytes(objFile), TestObject.class);
                            if (obj.getOriginOperationId() != null && obj.getOriginOperationId().equals(operationId)) {
                                boolean inHead = false;
                                if (headTree != null) {
                                    try (TreeWalk tw = TreeWalk.forPath(repo, relPath, headTree)) {
                                        inHead = (tw != null);
                                    }
                                }
                                if (!inHead) {
                                    log.debug("Unstaging remnant path '{}' from prior attempt of operation '{}'",
                                            relPath, operationId);
                                    git.reset().addPath(relPath).call();
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } else if (relPath.startsWith("tests/") && relPath.endsWith(".yaml")) {
                    Path tcFile = projectPath.resolve(relPath);
                    if (Files.exists(tcFile)) {
                        try {
                            TestCase tc = yamlMapper.readValue(Files.readAllBytes(tcFile), TestCase.class);
                            if (tc.getImportReceipt() != null
                                    && operationId.equals(tc.getImportReceipt().operationId())) {
                                boolean inHead = false;
                                if (headTree != null) {
                                    try (TreeWalk tw = TreeWalk.forPath(repo, relPath, headTree)) {
                                        inHead = (tw != null);
                                    }
                                }
                                if (!inHead) {
                                    git.reset().addPath(relPath).call();
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to clean staging remnants for operation {}: {}", operationId, ex.getMessage());
        }
    }

    private void purgeUncommittedOperationRemnants(Path projectPath, Repository repo, String operationId,
            Set<String> keepObjectIds) {
        try {
            Path objectsDir = objectRepositoryFilesystemService.getObjectsDirectory(projectPath);
            List<TestObject> diskObjects = objectRepositoryFilesystemService.readAllObjects(objectsDir);

            ObjectId headId = repo.resolve(Constants.HEAD);
            RevTree headTree = headId != null ? new RevWalk(repo).parseCommit(headId).getTree() : null;

            for (TestObject obj : diskObjects) {
                if (obj.getOriginOperationId() != null && obj.getOriginOperationId().equals(operationId)) {
                    String id = obj.getId();
                    if (keepObjectIds != null && keepObjectIds.contains(id)) {
                        continue; // Retained and needed in the current import
                    }
                    boolean inHead = false;
                    if (headTree != null) {
                        try (TreeWalk tw = TreeWalk.forPath(repo, "objects/" + id + ".yaml", headTree)) {
                            inHead = (tw != null);
                        }
                    }
                    if (!inHead) {
                        log.info(
                                "Purging crash-generated uncommitted orphan object '{}' ({}) from prior attempt of operation '{}'",
                                obj.getName(), id, operationId);
                        Path objFile = objectsDir.resolve(id + ".yaml");
                        Files.deleteIfExists(objFile);
                        try (Git git = new Git(repo)) {
                            git.reset().addPath("objects/" + id + ".yaml").call();
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to purge uncommitted object remnants for operation {}: {}", operationId, ex.getMessage());
        }
    }

    /**
     * Computes the authoritative server-side canonical SHA-256 payload hash.
     */
    public String computeCanonicalPayloadHash(ImportRecordedTestCaseRequest request) {
        StringBuilder sb = new StringBuilder();

        // 1. Name: lowercased and trimmed
        sb.append(request.getName() != null ? request.getName().trim().toLowerCase() : "").append("\n");

        // 2. Description: trimmed
        sb.append(request.getDescription() != null ? request.getDescription().trim() : "").append("\n");

        // 3. Tags: trimmed, lowercased, deduplicated, sorted
        if (request.getTags() != null) {
            String tagsStr = request.getTags().stream()
                    .filter(t -> t != null && !t.isBlank())
                    .map(String::trim)
                    .map(String::toLowerCase)
                    .distinct()
                    .sorted()
                    .collect(Collectors.joining(","));
            sb.append(tagsStr).append("\n");
        } else {
            sb.append("\n");
        }

        // 4. Steps: strictly sorted by clientSequence
        if (request.getSteps() != null) {
            Set<Integer> seenSeq = new HashSet<>();
            List<ImportRecordedTestStepDto> sortedSteps = request.getSteps().stream()
                    .sorted(Comparator.comparingInt(ImportRecordedTestStepDto::getClientSequence))
                    .collect(Collectors.toList());

            for (ImportRecordedTestStepDto step : sortedSteps) {
                if (!seenSeq.add(step.getClientSequence())) {
                    throw new IllegalArgumentException(
                            "Duplicate clientSequence '" + step.getClientSequence() + "' in import payload.");
                }

                sb.append(step.getClientSequence()).append("|");
                sb.append(step.getAction() != null ? step.getAction().toUpperCase().trim() : "").append("|");

                // Normalize parameters: sorted alphabetically by key
                if (step.getParameters() != null && !step.getParameters().isEmpty()) {
                    String paramsStr = step.getParameters().entrySet().stream()
                            .filter(e -> e.getKey() != null)
                            .sorted(Map.Entry.comparingByKey())
                            .map(e -> e.getKey().trim() + "=" + (e.getValue() != null ? e.getValue().toString() : ""))
                            .collect(Collectors.joining(";"));
                    sb.append(paramsStr);
                }
                sb.append("|");

                // Normalize locators: sorted alphabetically by strategy
                if (step.getLocators() != null && !step.getLocators().isEmpty()) {
                    String locsStr = step.getLocators().stream()
                            .filter(l -> l.getStrategy() != null && l.getValue() != null)
                            .sorted(Comparator.comparing(l -> l.getStrategy().toUpperCase().trim()))
                            .map(l -> l.getStrategy().toUpperCase().trim() + "=" + l.getValue().trim())
                            .collect(Collectors.joining(";"));
                    sb.append(locsStr);
                }
                sb.append("\n");
            }
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hashBytes) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    private TestCaseResponse toResponse(TestCase tc) {
        TestCaseResponse res = new TestCaseResponse(
                tc.getSchemaVersion() != null ? tc.getSchemaVersion() : "2.0",
                tc.getId(),
                tc.getName(),
                tc.getDescription(),
                tc.getTags(),
                tc.getNodes(),
                tc.getCreatedAt(),
                tc.getUpdatedAt());
        res.setImportReceipt(tc.getImportReceipt());
        res.setDataProvider(tc.getDataProvider());
        return res;
    }

    private List<String> cleanTags(List<String> raw) {
        return raw.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
    }

    private Path resolveProjectPath(String projectId) {
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        if (project.getPath() == null) {
            throw new ProjectNotFoundException(projectId);
        }
        Path projectPath = Paths.get(project.getPath()).toAbsolutePath().normalize();
        if (!Files.exists(projectPath)) {
            throw new ProjectNotFoundException(projectId);
        }
        return projectPath;
    }
}
