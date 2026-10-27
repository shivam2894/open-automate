package com.openautomate.service.schedule;

import com.openautomate.dto.schedule.CreateScheduleRequest;
import com.openautomate.dto.schedule.ScheduleResponse;
import com.openautomate.dto.schedule.UpdateScheduleRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.ScheduleNotFoundException;
import com.openautomate.exception.ScheduleValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.GitRevisionDefinitionResolver;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import com.openautomate.logging.LoggingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

@Service
public class SuiteScheduleService {

    private static final Logger log = LoggerFactory.getLogger(SuiteScheduleService.class);
    private static final Duration DEFAULT_TRIGGER_LOCK_DURATION = Duration.ofMinutes(5);

    private final SuiteScheduleJpaRepository scheduleRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectRegistryService projectRegistryService;
    private final UserJpaRepository userRepository;
    private final ProjectMembershipJpaRepository membershipRepository;
    private final ProjectSecurityService projectSecurityService;
    private final SecurityAuditService securityAuditService;
    private final SuiteExecutionService suiteExecutionService;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;
    private final GitRepositoryService gitRepositoryService;
    private final GitRevisionDefinitionResolver gitRevisionDefinitionResolver;
    private final TestSuiteService testSuiteService;

    public SuiteScheduleService(SuiteScheduleJpaRepository scheduleRepository,
                                ProjectJpaRepository projectRepository,
                                ProjectRegistryService projectRegistryService,
                                UserJpaRepository userRepository,
                                ProjectMembershipJpaRepository membershipRepository,
                                ProjectSecurityService projectSecurityService,
                                SecurityAuditService securityAuditService,
                                SuiteExecutionService suiteExecutionService,
                                SuiteExecutionJpaRepository suiteExecutionRepository,
                                GitRepositoryService gitRepositoryService,
                                GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                TestSuiteService testSuiteService) {
        this.scheduleRepository = scheduleRepository;
        this.projectRepository = projectRepository;
        this.projectRegistryService = projectRegistryService;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.projectSecurityService = projectSecurityService;
        this.securityAuditService = securityAuditService;
        this.suiteExecutionService = suiteExecutionService;
        this.suiteExecutionRepository = suiteExecutionRepository;
        this.gitRepositoryService = gitRepositoryService;
        this.gitRevisionDefinitionResolver = gitRevisionDefinitionResolver;
        this.testSuiteService = testSuiteService;
    }

    // -------------------------------------------------------------------------
    // 1. Validation & Cron Calculation
    // -------------------------------------------------------------------------

    public void validateCronExpression(String cronExpression) {
        if (cronExpression == null || cronExpression.trim().isEmpty()) {
            throw new ScheduleValidationException("cronExpression cannot be empty");
        }
        if (!CronExpression.isValidExpression(cronExpression.trim())) {
            throw new ScheduleValidationException("Invalid cron expression: " + cronExpression);
        }
    }

    public void validateTimeZone(String timeZone) {
        if (timeZone == null || timeZone.trim().isEmpty()) {
            throw new ScheduleValidationException("timeZone cannot be empty");
        }
        try {
            ZoneId.of(timeZone.trim());
        } catch (DateTimeException ex) {
            throw new ScheduleValidationException("Invalid timezone identifier: " + timeZone);
        }
    }

    public void validateWorkersAndBrowserMode(Integer workers, SuiteBrowserMode browserMode) {
        int w = workers != null ? workers : 1;
        if (w < 1 || w > 8) {
            throw new ScheduleValidationException("parallelWorkers must be between 1 and 8, but was: " + w);
        }
        if (w > 1 && browserMode == SuiteBrowserMode.SHARED_SESSION) {
            throw new ScheduleValidationException("Parallel execution requires ISOLATED browser mode. SHARED_SESSION is incompatible with parallelWorkers > 1.");
        }
    }

    public Instant calculateNextRun(String cronExpression, String timeZone, Instant afterInstant) {
        validateCronExpression(cronExpression);
        validateTimeZone(timeZone);
        CronExpression cron = CronExpression.parse(cronExpression.trim());
        ZoneId zone = ZoneId.of(timeZone.trim());
        ZonedDateTime zdt = afterInstant.atZone(zone);
        ZonedDateTime nextZdt = cron.next(zdt);
        return nextZdt != null ? nextZdt.toInstant() : null;
    }

    // -------------------------------------------------------------------------
    // 2. Schedule CRUD APIs
    // -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ScheduleResponse> getSchedules(String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);
        return scheduleRepository.findByProjectIdOrderByCreatedAtDesc(projectId)
                .stream()
                .map(ScheduleResponse::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> getSchedulesForSuite(String projectId, String suiteId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);
        return scheduleRepository.findByProjectIdAndSuiteIdOrderByCreatedAtDesc(projectId, suiteId)
                .stream()
                .map(ScheduleResponse::fromEntity)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ScheduleResponse getSchedule(String projectId, String scheduleId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);
        SuiteScheduleEntity entity = scheduleRepository.findByIdAndProjectId(scheduleId, projectId)
                .orElseThrow(() -> new ScheduleNotFoundException(projectId, scheduleId));
        return ScheduleResponse.fromEntity(entity);
    }

    @Transactional
    public ScheduleResponse createSchedule(String projectId, CreateScheduleRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
        UserEntity currentUser = projectSecurityService.getCurrentUser();
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        if (request.getSuiteId() == null || request.getSuiteId().trim().isEmpty()) {
            throw new ScheduleValidationException("suiteId is required");
        }
        // Verify suite exists
        testSuiteService.getTestSuite(projectId, request.getSuiteId().trim());

        validateCronExpression(request.getCronExpression());
        validateTimeZone(request.getTimeZone());
        validateWorkersAndBrowserMode(request.getParallelWorkers(), request.getBrowserMode());

        SuiteScheduleEntity entity = new SuiteScheduleEntity();
        String scheduleId = "sched-" + UUID.randomUUID().toString().substring(0, 12);
        entity.setId(scheduleId);
        entity.setProject(project);
        entity.setSuiteId(request.getSuiteId().trim());
        entity.setName(request.getName().trim());
        entity.setDescription(request.getDescription());
        entity.setCronExpression(request.getCronExpression().trim());
        entity.setTimeZone(request.getTimeZone().trim());
        entity.setEnabled(request.getEnabled());
        entity.setParallelWorkers(request.getParallelWorkers());
        entity.setHeadless(request.getHeadless());
        entity.setBrowserMode(request.getBrowserMode());
        entity.setFailurePolicy(request.getFailurePolicy());
        entity.setGitRevision(request.getGitRevision() != null ? request.getGitRevision().trim() : null);
        entity.setMisfirePolicy(request.getMisfirePolicy());
        entity.setCreatedByUserId(currentUser.getId());
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());

        if (entity.isEnabled()) {
            entity.setNextRunAt(calculateNextRun(entity.getCronExpression(), entity.getTimeZone(), Instant.now()));
        }

        SuiteScheduleEntity saved = scheduleRepository.save(entity);
        log.info("Created suite schedule '{}' ({}) in project '{}' for suite '{}' (nextRunAt={})",
                saved.getName(), saved.getId(), projectId, saved.getSuiteId(), saved.getNextRunAt());

        securityAuditService.recordProjectAuditEvent(
                "SCHEDULE_CREATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of("scheduleId", saved.getId(), "suiteId", saved.getSuiteId(), "name", saved.getName(), "cron", saved.getCronExpression())
        );

        return ScheduleResponse.fromEntity(saved);
    }

    @Transactional
    public ScheduleResponse updateSchedule(String projectId, String scheduleId, UpdateScheduleRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
        UserEntity currentUser = projectSecurityService.getCurrentUser();
        SuiteScheduleEntity entity = scheduleRepository.findByIdAndProjectId(scheduleId, projectId)
                .orElseThrow(() -> new ScheduleNotFoundException(projectId, scheduleId));

        if (request.getSuiteId() != null && !request.getSuiteId().isBlank()) {
            testSuiteService.getTestSuite(projectId, request.getSuiteId().trim());
            entity.setSuiteId(request.getSuiteId().trim());
        }
        if (request.getName() != null && !request.getName().isBlank()) {
            entity.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            entity.setDescription(request.getDescription());
        }

        boolean scheduleTimingChanged = false;
        if (request.getCronExpression() != null && !request.getCronExpression().isBlank()) {
            validateCronExpression(request.getCronExpression());
            entity.setCronExpression(request.getCronExpression().trim());
            scheduleTimingChanged = true;
        }
        if (request.getTimeZone() != null && !request.getTimeZone().isBlank()) {
            validateTimeZone(request.getTimeZone());
            entity.setTimeZone(request.getTimeZone().trim());
            scheduleTimingChanged = true;
        }
        if (request.getParallelWorkers() != null || request.getBrowserMode() != null) {
            int workers = request.getParallelWorkers() != null ? request.getParallelWorkers() : entity.getParallelWorkers();
            SuiteBrowserMode mode = request.getBrowserMode() != null ? request.getBrowserMode() : entity.getBrowserMode();
            validateWorkersAndBrowserMode(workers, mode);
            entity.setParallelWorkers(workers);
            entity.setBrowserMode(mode);
        }
        if (request.getHeadless() != null) {
            entity.setHeadless(request.getHeadless());
        }
        if (request.getFailurePolicy() != null) {
            entity.setFailurePolicy(request.getFailurePolicy());
        }
        if (request.getGitRevision() != null) {
            entity.setGitRevision(request.getGitRevision().trim().isEmpty() ? null : request.getGitRevision().trim());
        }
        if (request.getMisfirePolicy() != null) {
            entity.setMisfirePolicy(request.getMisfirePolicy());
        }
        if (request.getEnabled() != null) {
            if (entity.isEnabled() != request.getEnabled()) {
                entity.setEnabled(request.getEnabled());
                scheduleTimingChanged = true;
            }
        }

        entity.setUpdatedAt(Instant.now());
        if (entity.isEnabled()) {
            if (scheduleTimingChanged || entity.getNextRunAt() == null || entity.getNextRunAt().isBefore(Instant.now())) {
                entity.setNextRunAt(calculateNextRun(entity.getCronExpression(), entity.getTimeZone(), Instant.now()));
            }
        } else {
            entity.setNextRunAt(null);
            entity.setTriggerLockUntil(null);
        }

        SuiteScheduleEntity saved = scheduleRepository.save(entity);
        log.info("Updated suite schedule '{}' ({}) in project '{}' (enabled={}, nextRunAt={})",
                saved.getName(), saved.getId(), projectId, saved.isEnabled(), saved.getNextRunAt());

        securityAuditService.recordProjectAuditEvent(
                "SCHEDULE_UPDATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of("scheduleId", saved.getId(), "name", saved.getName(), "enabled", saved.isEnabled())
        );

        return ScheduleResponse.fromEntity(saved);
    }

    @Transactional
    public ScheduleResponse toggleSchedule(String projectId, String scheduleId, boolean enabled) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
        UserEntity currentUser = projectSecurityService.getCurrentUser();
        SuiteScheduleEntity entity = scheduleRepository.findByIdAndProjectId(scheduleId, projectId)
                .orElseThrow(() -> new ScheduleNotFoundException(projectId, scheduleId));

        entity.setEnabled(enabled);
        entity.setUpdatedAt(Instant.now());
        if (enabled) {
            entity.setNextRunAt(calculateNextRun(entity.getCronExpression(), entity.getTimeZone(), Instant.now()));
        } else {
            entity.setNextRunAt(null);
            entity.setTriggerLockUntil(null);
        }

        SuiteScheduleEntity saved = scheduleRepository.save(entity);
        log.info("Toggled suite schedule '{}' ({}) in project '{}' to enabled={}", saved.getName(), saved.getId(), projectId, enabled);

        securityAuditService.recordProjectAuditEvent(
                "SCHEDULE_TOGGLED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of("scheduleId", saved.getId(), "enabled", enabled)
        );

        return ScheduleResponse.fromEntity(saved);
    }

    @Transactional
    public void deleteSchedule(String projectId, String scheduleId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
        UserEntity currentUser = projectSecurityService.getCurrentUser();
        SuiteScheduleEntity entity = scheduleRepository.findByIdAndProjectId(scheduleId, projectId)
                .orElseThrow(() -> new ScheduleNotFoundException(projectId, scheduleId));

        scheduleRepository.delete(entity);
        log.info("Deleted suite schedule '{}' ({}) from project '{}'", entity.getName(), scheduleId, projectId);

        securityAuditService.recordProjectAuditEvent(
                "SCHEDULE_DELETED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of("scheduleId", scheduleId, "suiteId", entity.getSuiteId())
        );
    }

    // -------------------------------------------------------------------------
    // 3. Execution Triggering Protocol & Transaction Engine
    // -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<SuiteScheduleEntity> findDueSchedules(Instant now, int limit) {
        return scheduleRepository.findDueSchedules(now, PageRequest.of(0, limit));
    }

    /**
     * Executes the authoritative 6-step transactional claim and execution protocol for a due schedule occurrence.
     */
    public boolean processDueOccurrence(String scheduleId, Instant expectedNextRunAt) {
        String existingCorrelation = LoggingContext.getCorrelationId();
        if (existingCorrelation == null || existingCorrelation.isBlank()) {
            String shortId = scheduleId != null && scheduleId.length() > 8 ? scheduleId.substring(0, 8) : String.valueOf(scheduleId);
            LoggingContext.setCorrelationId("sched-" + shortId + "-" + UUID.randomUUID().toString().substring(0, 8));
        }

        try {
            Instant now = Instant.now();
            Instant lockUntil = now.plus(DEFAULT_TRIGGER_LOCK_DURATION);

            // Step 1: Atomic Occurrence Claim (Conditional CAS)
            int claimed = scheduleRepository.claimScheduleOccurrence(scheduleId, expectedNextRunAt, lockUntil, now);
            if (claimed == 0) {
                log.debug("Schedule '{}' occurrence at {} was not claimed (already locked or advanced)", scheduleId, expectedNextRunAt);
                return false;
            }

            SuiteScheduleEntity schedule = scheduleRepository.findById(scheduleId).orElse(null);
            if (schedule == null || !schedule.isEnabled()) {
                scheduleRepository.releaseTriggerLock(scheduleId, now);
                return false;
            }

            String projectId = schedule.getProject().getId();
            String suiteId = schedule.getSuiteId();
            LoggingContext.setProjectId(projectId);
            LoggingContext.setSuiteId(suiteId);

            // Step 2: Trigger-Time Creator Eligibility Verification
            UserEntity creator = userRepository.findById(schedule.getCreatedByUserId()).orElse(null);
            if (creator == null || creator.getStatus() != UserStatus.ACTIVE) {
                log.warn("Schedule '{}' creator '{}' is invalid or not ACTIVE (status={}). Auto-disabling schedule.",
                        scheduleId, schedule.getCreatedByUserId(), creator != null ? creator.getStatus() : "NOT_FOUND");
                scheduleRepository.disableSchedule(scheduleId, "BLOCKED_UNAUTHORIZED", now);
                securityAuditService.recordProjectAuditEvent(
                        "SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED",
                        schedule.getCreatedByUserId(),
                        creator != null ? creator.getEmail() : "unknown",
                        projectId,
                        Map.of("scheduleId", scheduleId, "reason", "Creator not active: " + (creator != null ? creator.getStatus() : "NOT_FOUND"))
                );
                return false;
            }

            boolean hasExecutePermission = membershipRepository.findByProjectIdAndUserId(projectId, creator.getId())
                    .map(m -> ProjectPermission.TEST_EXECUTE.isAllowedFor(m.getRole()))
                    .orElse(false);

            if (!hasExecutePermission) {
                log.warn("Schedule '{}' creator '{}' lacks TEST_EXECUTE permission in project '{}'. Blocking trigger.",
                        scheduleId, creator.getEmail(), projectId);
                Instant calculatedNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), expectedNextRunAt);
                scheduleRepository.advanceScheduleTelemetry(scheduleId, expectedNextRunAt, expectedNextRunAt, "BLOCKED_UNAUTHORIZED", calculatedNext, now);
                securityAuditService.recordProjectAuditEvent(
                        "SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED",
                        creator.getId(),
                        creator.getEmail(),
                        projectId,
                        Map.of("scheduleId", scheduleId, "reason", "Creator lacks TEST_EXECUTE permission")
                );
                return false;
            }

            // Step 3: Pinned Git Revision & Suite Definition Resolution
            Project project = projectRegistryService.findById(projectId).orElse(null);
            if (project == null) {
                log.error("Schedule '{}': project '{}' not registered in registry", scheduleId, projectId);
                Instant calculatedNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), expectedNextRunAt);
                scheduleRepository.advanceScheduleTelemetry(scheduleId, expectedNextRunAt, expectedNextRunAt, "ERROR", calculatedNext, now);
                return false;
            }

            Path projectPath = Path.of(project.getPath());
            ReentrantLock projectLock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
            if (projectLock != null) {
                projectLock.lock();
            }

            String commitSha;
            TestSuite suite;
            try {
                String rawRevision = schedule.getGitRevision();
                if (gitRepositoryService != null) {
                    commitSha = gitRepositoryService.resolveRevision(projectPath, rawRevision);
                } else {
                    commitSha = rawRevision;
                }

                suite = null;
                if (commitSha != null && gitRevisionDefinitionResolver != null) {
                    suite = gitRevisionDefinitionResolver.readTestSuiteAtRevision(projectPath, commitSha, suiteId);
                }
                if (suite == null) {
                    suite = testSuiteService.getTestSuiteEntity(projectId, suiteId);
                }
            } catch (Exception ex) {
                log.error("Schedule '{}' Git definition resolution failed for suite '{}' revision '{}': {}",
                        scheduleId, suiteId, schedule.getGitRevision(), ex.getMessage());
                Instant calculatedNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), expectedNextRunAt);
                scheduleRepository.advanceScheduleTelemetry(scheduleId, expectedNextRunAt, expectedNextRunAt, "ERROR", calculatedNext, now);
                securityAuditService.recordProjectAuditEvent(
                        "SCHEDULE_DEFINITION_RESOLUTION_FAILED",
                        creator.getId(),
                        creator.getEmail(),
                        projectId,
                        Map.of("scheduleId", scheduleId, "suiteId", suiteId, "gitRevision", String.valueOf(schedule.getGitRevision()), "error", ex.getMessage())
                );
                return false;
            } finally {
                if (projectLock != null) {
                    projectLock.unlock();
                }
            }

            // Step 4: Deterministic Idempotency Key Generation
            String idempotencyKey = scheduleId + ":" + DateTimeFormatter.ISO_INSTANT.format(expectedNextRunAt);

            // Step 5: Duplicate Idempotency Key Verification
            Optional<com.openautomate.repository.entity.SuiteExecutionEntity> existingOccurrence =
                    suiteExecutionRepository.findByTriggerIdempotencyKey(idempotencyKey);
            if (existingOccurrence.isPresent()) {
                log.warn("Detected duplicate idempotency key '{}'. Suite execution already exists (id={}). Advancing schedule.",
                        idempotencyKey, existingOccurrence.get().getId());
                Instant calculatedNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), expectedNextRunAt);
                scheduleRepository.advanceScheduleTelemetry(scheduleId, expectedNextRunAt, expectedNextRunAt,
                        existingOccurrence.get().getStatus().name(), calculatedNext, now);
                return true;
            }

            // Step 6: Atomic Suite Execution Launch & Schedule Telemetry Advancement
            Instant calculatedNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), expectedNextRunAt);
            scheduleRepository.advanceScheduleTelemetry(scheduleId, expectedNextRunAt, expectedNextRunAt, "QUEUED", calculatedNext, now);

            StartSuiteExecutionRequest execReq = new StartSuiteExecutionRequest();
            execReq.setHeadless(schedule.isHeadless());
            execReq.setParallelWorkers(schedule.getParallelWorkers());
            execReq.setBrowserMode(schedule.getBrowserMode());
            execReq.setGitRevision(commitSha);
            execReq.setScheduleId(scheduleId);
            execReq.setTriggerIdempotencyKey(idempotencyKey);

            SecurityUser securityUser = new SecurityUser(creator);
            UsernamePasswordAuthenticationToken auth =
                    new UsernamePasswordAuthenticationToken(securityUser, null, securityUser.getAuthorities());

            org.springframework.security.core.context.SecurityContext prevContext = SecurityContextHolder.getContext();
            try {
                org.springframework.security.core.context.SecurityContext newContext = SecurityContextHolder.createEmptyContext();
                newContext.setAuthentication(auth);
                SecurityContextHolder.setContext(newContext);

                suiteExecutionService.startSuiteExecution(projectId, suiteId, execReq);
                log.info("Successfully triggered scheduled execution for schedule '{}' (idempotencyKey={})", scheduleId, idempotencyKey);

                securityAuditService.recordProjectAuditEvent(
                        "SCHEDULE_EXECUTION_TRIGGERED",
                        creator.getId(),
                        creator.getEmail(),
                        projectId,
                        Map.of("scheduleId", scheduleId, "suiteId", suiteId, "idempotencyKey", idempotencyKey, "commitSha", String.valueOf(commitSha))
                );
                return true;
            } catch (Exception ex) {
                log.error("Failed to start scheduled suite execution for schedule '{}': {}", scheduleId, ex.getMessage(), ex);
                return false;
            } finally {
                SecurityContextHolder.setContext(prevContext);
            }
        } finally {
            LoggingContext.clear();
        }
    }

    /**
     * Reconciles overdue occurrences upon server startup or scheduled heartbeat discovery.
     */
    public void reconcileMisfiresOnStartup() {
        Instant now = Instant.now();
        Instant threshold = now.minus(Duration.ofSeconds(60));
        List<SuiteScheduleEntity> allEnabled = scheduleRepository.findAllEnabled();

        for (SuiteScheduleEntity schedule : allEnabled) {
            if (schedule.getNextRunAt() != null && schedule.getNextRunAt().isBefore(threshold)) {
                MisfirePolicy policy = schedule.getMisfirePolicy() != null ? schedule.getMisfirePolicy() : MisfirePolicy.FIRE_ONCE_ON_RESTART;
                log.info("Detected misfired schedule '{}' ({}) at {}. Applying misfire policy: {}",
                        schedule.getName(), schedule.getId(), schedule.getNextRunAt(), policy);

                switch (policy) {
                    case IGNORE -> {
                        Instant futureNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), now);
                        scheduleRepository.advanceScheduleTelemetry(schedule.getId(), schedule.getNextRunAt(),
                                schedule.getNextRunAt(), "MISFIRE_IGNORED", futureNext, now);
                        log.info("Misfire policy IGNORE: advanced schedule '{}' to next future occurrence: {}", schedule.getId(), futureNext);
                    }
                    case FIRE_ONCE_ON_RESTART -> {
                        // Trigger earliest missed occurrence
                        Instant missedOccurrence = schedule.getNextRunAt();
                        processDueOccurrence(schedule.getId(), missedOccurrence);
                        // Make sure next_run_at is strictly in future
                        SuiteScheduleEntity reloaded = scheduleRepository.findById(schedule.getId()).orElse(null);
                        if (reloaded != null && reloaded.getNextRunAt() != null && reloaded.getNextRunAt().isBefore(now)) {
                            Instant futureNext = calculateNextRun(reloaded.getCronExpression(), reloaded.getTimeZone(), now);
                            scheduleRepository.advanceScheduleTelemetry(reloaded.getId(), reloaded.getNextRunAt(),
                                    reloaded.getLastRunAt(), reloaded.getLastRunStatus(), futureNext, now);
                        }
                    }
                    case FIRE_ALL_MISSED -> {
                        // Loop up to 5 missed occurrences
                        int count = 0;
                        Instant currentMissed = schedule.getNextRunAt();
                        while (currentMissed != null && currentMissed.isBefore(now) && count < 5) {
                            processDueOccurrence(schedule.getId(), currentMissed);
                            count++;
                            currentMissed = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), currentMissed);
                        }
                        // Advance to strictly future
                        Instant futureNext = calculateNextRun(schedule.getCronExpression(), schedule.getTimeZone(), now);
                        scheduleRepository.advanceScheduleTelemetry(schedule.getId(), schedule.getNextRunAt(),
                                now, "MISFIRE_CATCHUP_COMPLETED", futureNext, now);
                    }
                }
            }
        }
    }
}
