package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestObjectConflictException;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.exception.TestObjectValidationException;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.Project;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

@Service
public class ObjectRepositoryService {

    private static final Logger log = LoggerFactory.getLogger(ObjectRepositoryService.class);

    private final ProjectRegistryService projectRegistryService;
    private final ObjectRepositoryFilesystemService filesystemService;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    @org.springframework.beans.factory.annotation.Autowired
    public ObjectRepositoryService(ProjectRegistryService projectRegistryService,
            ObjectRepositoryFilesystemService filesystemService,
            com.openautomate.service.git.GitRepositoryService gitRepositoryService,
            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService,
                "ProjectRegistryService must not be null");
        this.filesystemService = java.util.Objects.requireNonNull(filesystemService,
                "ObjectRepositoryFilesystemService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService,
                "ProjectSecurityService must not be null");
    }

    public TestObjectResponse createObject(String projectId, CreateTestObjectRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));

        String trimmedName = request.getName().trim();

        // Check for duplicate name in project
        List<TestObject> existingObjects = filesystemService.readAllObjects(objectsDir);
        boolean nameExists = existingObjects.stream()
                .anyMatch(obj -> obj.getName().equalsIgnoreCase(trimmedName));

        if (nameExists) {
            throw new TestObjectConflictException(
                    "An object named '" + trimmedName + "' already exists in this project");
        }

        // Validate and normalize locators
        validateLocators(request.getLocators());

        TargetScope scope = request.getTargetScope() != null ? request.getTargetScope() : TargetScope.ROOT_DOCUMENT;
        boolean isContainer = request.isIframeContainer();
        List<FrameAncestryEntry> frameAncestry = request.getFrameAncestry() != null
                ? request.getFrameAncestry().stream().map(FrameAncestryDto::toModel).collect(Collectors.toList())
                : new java.util.ArrayList<>();

        validateSchema2Contract(scope, isContainer, frameAncestry);

        List<TestObjectLocator> locators = request.getLocators().stream()
                .map(TestObjectLocatorDto::toModel)
                .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                .collect(Collectors.toList());

        String nowIso = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
        String objectId = UUID.randomUUID().toString();

        TestObject testObject = new TestObject(
                "2.0",
                objectId,
                trimmedName,
                request.getDescription() != null ? request.getDescription().trim() : null,
                request.getCategory() != null ? request.getCategory().trim() : null,
                scope,
                isContainer,
                frameAncestry,
                locators,
                nowIso,
                nowIso);

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    Paths.get(project.getPath()),
                    "objects/" + objectId + ".yaml",
                    "Create object: " + testObject.getName(),
                    null,
                    () -> {
                        filesystemService.saveObject(objectsDir, testObject);
                        return null;
                    });
        } else {
            filesystemService.saveObject(objectsDir, testObject);
        }
        log.info("Created test object '{}' ({}) in project {}", testObject.getName(), testObject.getId(),
                project.getName());

        return TestObjectResponse.from(testObject);
    }

    public List<TestObjectSummaryResponse> listObjects(String projectId, String categoryFilter) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_READ);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));

        List<TestObject> allObjects = filesystemService.readAllObjects(objectsDir);

        return allObjects.stream()
                .filter(obj -> {
                    if (categoryFilter == null || categoryFilter.trim().isEmpty()) {
                        return true;
                    }
                    return obj.getCategory() != null && obj.getCategory().equalsIgnoreCase(categoryFilter.trim());
                })
                .sorted(Comparator.comparing(TestObject::getName, String.CASE_INSENSITIVE_ORDER))
                .map(TestObjectSummaryResponse::from)
                .collect(Collectors.toList());
    }

    public TestObjectResponse getObject(String projectId, String objectId) {
        return TestObjectResponse.from(getObjectEntity(projectId, objectId));
    }

    public List<TestObject> getAllObjects(String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_READ);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));
        return filesystemService.readAllObjects(objectsDir);
    }

    public TestObject getObjectEntity(String projectId, String objectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_READ);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));

        return filesystemService.readObject(objectsDir, objectId)
                .orElseThrow(() -> new TestObjectNotFoundException(objectId));
    }

    public TestObjectResponse updateObject(String projectId, String objectId, UpdateTestObjectRequest request) {
        return updateObject(projectId, objectId, request, null);
    }

    public TestObjectResponse updateObject(String projectId, String objectId, UpdateTestObjectRequest request,
            String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));

        TestObject existing = filesystemService.readObject(objectsDir, objectId)
                .orElseThrow(() -> new TestObjectNotFoundException(objectId));

        String trimmedName = request.getName().trim();

        // Check duplicate name if name changed
        if (!existing.getName().equalsIgnoreCase(trimmedName)) {
            List<TestObject> allObjects = filesystemService.readAllObjects(objectsDir);
            boolean nameConflict = allObjects.stream()
                    .filter(obj -> !obj.getId().equals(objectId))
                    .anyMatch(obj -> obj.getName().equalsIgnoreCase(trimmedName));

            if (nameConflict) {
                throw new TestObjectConflictException(
                        "An object named '" + trimmedName + "' already exists in this project");
            }
        }

        validateLocators(request.getLocators());

        TargetScope scope = request.getTargetScope() != null ? request.getTargetScope() : TargetScope.ROOT_DOCUMENT;
        boolean isContainer = request.isIframeContainer();
        List<FrameAncestryEntry> frameAncestry = request.getFrameAncestry() != null
                ? request.getFrameAncestry().stream().map(FrameAncestryDto::toModel).collect(Collectors.toList())
                : new java.util.ArrayList<>();

        validateSchema2Contract(scope, isContainer, frameAncestry);

        List<TestObjectLocator> locators = request.getLocators().stream()
                .map(TestObjectLocatorDto::toModel)
                .sorted(Comparator.comparingInt(TestObjectLocator::getPriority))
                .collect(Collectors.toList());

        existing.setSchemaVersion("2.0");
        existing.setName(trimmedName);
        existing.setDescription(request.getDescription() != null ? request.getDescription().trim() : null);
        existing.setCategory(request.getCategory() != null ? request.getCategory().trim() : null);
        existing.setTargetScope(scope);
        existing.setIframeContainer(isContainer);
        existing.setFrameAncestry(frameAncestry);
        existing.setLocators(locators);
        existing.setUpdatedAt(DateTimeFormatter.ISO_INSTANT.format(Instant.now()));

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    Paths.get(project.getPath()),
                    "objects/" + objectId + ".yaml",
                    "Update object: " + existing.getName(),
                    ifMatch,
                    () -> {
                        filesystemService.saveObject(objectsDir, existing);
                        return null;
                    });
        } else {
            filesystemService.saveObject(objectsDir, existing);
        }
        log.info("Updated test object '{}' ({}) in project {}", existing.getName(), existing.getId(),
                project.getName());

        return TestObjectResponse.from(existing);
    }

    /**
     * Applies a self-healed locator (typically XPATH) to an existing TestObject as
     * priority 1,
     * shifting existing locators down and optionally disabling a broken locator
     * value.
     */
    public TestObjectResponse applyHealedLocator(String projectId, String objectId, ApplyHealedLocatorRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        Project project = getProjectOrThrow(projectId);
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));
        TestObject existing = filesystemService.readObject(objectsDir, objectId)
                .orElseThrow(() -> new TestObjectNotFoundException(objectId));

        String healedValue = request.getValue() != null ? request.getValue().trim() : "";
        if (healedValue.isEmpty()) {
            throw new TestObjectValidationException("Healed locator value cannot be empty");
        }
        com.openautomate.model.LocatorStrategy strategy = request.getStrategy();

        List<TestObjectLocator> updated = new java.util.ArrayList<>();
        boolean alreadyPresent = false;
        if (existing.getLocators() != null) {
            for (TestObjectLocator loc : existing.getLocators()) {
                if (loc.getStrategy() == strategy && healedValue.equals(loc.getValue())) {
                    loc.setEnabled(true);
                    loc.setPriority(1);
                    alreadyPresent = true;
                    updated.add(loc);
                } else {
                    loc.setPriority(Math.max(2, loc.getPriority() + 1));
                    if (request.getReplaceBrokenValue() != null && !request.getReplaceBrokenValue().isBlank()
                            && request.getReplaceBrokenValue().trim().equals(loc.getValue())) {
                        loc.setEnabled(false);
                    }
                    updated.add(loc);
                }
            }
        }
        if (!alreadyPresent) {
            updated.add(0, new TestObjectLocator(
                    UUID.randomUUID().toString(),
                    strategy,
                    healedValue,
                    1,
                    true,
                    false));
        }
        updated.sort(Comparator.comparingInt(TestObjectLocator::getPriority));
        existing.setLocators(updated);
        existing.setUpdatedAt(DateTimeFormatter.ISO_INSTANT.format(Instant.now()));

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedMutation(
                    Paths.get(project.getPath()),
                    "objects/" + objectId + ".yaml",
                    "Apply self-healed locator to object: " + existing.getName(),
                    null,
                    () -> {
                        filesystemService.saveObject(objectsDir, existing);
                        return null;
                    });
        } else {
            filesystemService.saveObject(objectsDir, existing);
        }
        log.info("Applied self-healed {} locator '{}' to object '{}' ({}) in project {}",
                strategy, healedValue, existing.getName(), existing.getId(), project.getName());
        return TestObjectResponse.from(existing);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FlowComponentService flowComponentService;

    public void deleteObject(String projectId, String objectId) {
        deleteObject(projectId, objectId, null);
    }

    public void deleteObject(String projectId, String objectId, String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        Project project = getProjectOrThrow(projectId);
        if (flowComponentService != null
                && flowComponentService.isObjectReferencedByAnyComponent(Paths.get(project.getPath()), objectId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Object '" + objectId + "' cannot be deleted because it is referenced by a reusable component");
        }
        Path objectsDir = filesystemService.getObjectsDirectory(Paths.get(project.getPath()));

        if (gitRepositoryService != null) {
            gitRepositoryService.executeGuardedDeletion(
                    Paths.get(project.getPath()),
                    "objects/" + objectId + ".yaml",
                    "Delete object: " + objectId,
                    ifMatch,
                    () -> {
                        boolean deleted = filesystemService.deleteObject(objectsDir, objectId);
                        if (!deleted) {
                            throw new TestObjectNotFoundException(objectId);
                        }
                        return null;
                    });
        } else {
            boolean deleted = filesystemService.deleteObject(objectsDir, objectId);
            if (!deleted) {
                throw new TestObjectNotFoundException(objectId);
            }
        }

        log.info("Deleted test object {} from project {}", objectId, project.getName());
    }

    private Project getProjectOrThrow(String projectId) {
        return projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
    }

    private void validateLocators(List<TestObjectLocatorDto> locators) {
        if (locators == null || locators.isEmpty()) {
            throw new TestObjectValidationException("At least one locator strategy must be provided");
        }

        for (TestObjectLocatorDto loc : locators) {
            if (loc.getStrategy() == null) {
                throw new TestObjectValidationException("Locator strategy cannot be null");
            }
            if (loc.getValue() == null || loc.getValue().trim().isEmpty()) {
                throw new TestObjectValidationException(
                        "Locator value cannot be blank for strategy: " + loc.getStrategy());
            }
            if (loc.getPriority() < 1) {
                throw new TestObjectValidationException("Locator priority must be positive (>= 1)");
            }
        }
    }

    private void validateSchema2Contract(TargetScope scope, boolean isContainer,
            List<FrameAncestryEntry> frameAncestry) {
        if (scope == null) {
            throw new TestObjectValidationException("targetScope cannot be null");
        }
        if (scope == TargetScope.ROOT_DOCUMENT) {
            if (frameAncestry != null && !frameAncestry.isEmpty()) {
                throw new TestObjectValidationException(
                        "frameAncestry must be empty when targetScope is ROOT_DOCUMENT");
            }
        } else if (scope == TargetScope.EXPLICIT_FRAME_ANCESTRY) {
            if (frameAncestry == null || frameAncestry.isEmpty()) {
                throw new TestObjectValidationException(
                        "frameAncestry cannot be empty when targetScope is EXPLICIT_FRAME_ANCESTRY");
            }
            if (frameAncestry.size() > 10) {
                throw new TestObjectValidationException(
                        "frameAncestry depth " + frameAncestry.size() + " exceeds maximum depth of 10");
            }
            for (int i = 0; i < frameAncestry.size(); i++) {
                FrameAncestryEntry entry = frameAncestry.get(i);
                int expectedLevel = i + 1;
                if (entry.getLevel() != expectedLevel) {
                    throw new TestObjectValidationException(
                            "frameAncestry levels must be consecutive integers starting at 1; expected " + expectedLevel
                                    + " but found " + entry.getLevel());
                }
                if (entry.getLocators() == null || entry.getLocators().isEmpty()) {
                    throw new TestObjectValidationException(
                            "At least one locator must be defined for frame at level " + entry.getLevel());
                }
                if (entry.getExpectedUrlPattern() != null && !entry.getExpectedUrlPattern().isBlank()) {
                    try {
                        Pattern.compile(entry.getExpectedUrlPattern());
                    } catch (PatternSyntaxException pse) {
                        throw new TestObjectValidationException(
                                "Invalid regex pattern in expectedUrlPattern: " + pse.getMessage());
                    }
                }
            }
        }
    }
}
