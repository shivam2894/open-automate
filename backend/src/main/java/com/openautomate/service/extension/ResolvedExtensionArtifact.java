package com.openautomate.service.extension;

import org.springframework.core.io.Resource;

/**
 * Encapsulates a resolved browser extension ZIP artifact ready for download streaming.
 */
public record ResolvedExtensionArtifact(
        Resource resource,
        long contentLength,
        long lastModified,
        String resolutionSource
) {}

