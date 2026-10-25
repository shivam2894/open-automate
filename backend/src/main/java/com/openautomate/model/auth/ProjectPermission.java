package com.openautomate.model.auth;

import java.util.Set;

/**
 * Strongly typed permissions representing operational capabilities within an OpenAutomate project.
 */
public enum ProjectPermission {
    PROJECT_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    PROJECT_UPDATE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),
    PROJECT_DELETE(Set.of(ProjectRole.OWNER)),

    MEMBER_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    MEMBER_MANAGE(Set.of(ProjectRole.OWNER)),
    OWNERSHIP_TRANSFER(Set.of(ProjectRole.OWNER)),

    OBJECT_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    OBJECT_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),

    TEST_CASE_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    TEST_CASE_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),

    TEST_SUITE_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    TEST_SUITE_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),

    DATASET_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    DATASET_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),
    DATASET_DELETE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),

    TEST_EXECUTE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),
    EXECUTION_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    ARTIFACT_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),

    GIT_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER)),
    GIT_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),
    GIT_DESTRUCTIVE(Set.of(ProjectRole.OWNER)),
    GIT_CREDENTIAL_MANAGE(Set.of(ProjectRole.OWNER)),

    SPY_USE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)),
    RECORDER_USE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER));

    private final Set<ProjectRole> allowedRoles;

    ProjectPermission(Set<ProjectRole> allowedRoles) {
        this.allowedRoles = allowedRoles;
    }

    public boolean isAllowedFor(ProjectRole role) {
        return role != null && allowedRoles.contains(role);
    }

    public Set<ProjectRole> getAllowedRoles() {
        return allowedRoles;
    }
}
