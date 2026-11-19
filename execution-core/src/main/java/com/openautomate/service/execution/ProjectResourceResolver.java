package com.openautomate.service.execution;

import java.nio.file.Path;

/**
 * Functional interface for resolving authoritative project resource root directories.
 */
@FunctionalInterface
public interface ProjectResourceResolver {

    /**
     * Resolves the canonical root directory where project resources (e.g. upload files) are stored.
     *
     * @param projectId unique project identifier
     * @return Path pointing to the project's authoritative resources directory
     */
    Path resolveResourceRoot(String projectId);
}
