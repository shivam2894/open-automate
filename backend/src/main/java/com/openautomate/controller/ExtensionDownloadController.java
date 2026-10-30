package com.openautomate.controller;

import com.openautomate.service.extension.ExtensionDistributionService;
import com.openautomate.service.extension.ResolvedExtensionArtifact;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller providing secure in-app distribution of the OpenAutomate browser extension.
 *
 * Endpoint:
 * GET /api/v1/downloads/openautomate-extension.zip
 *
 * Requires Spring Security authentication.
 * Employs streaming response with strict caching headers and ETag validation.
 */
@RestController
@RequestMapping("/api/v1/downloads")
public class ExtensionDownloadController {

    private static final Logger log = LoggerFactory.getLogger(ExtensionDownloadController.class);
    private static final MediaType APPLICATION_ZIP = MediaType.parseMediaType("application/zip");
    private static final String DOWNLOAD_FILENAME = "openautomate-extension.zip";

    private final ExtensionDistributionService distributionService;

    @Autowired
    public ExtensionDownloadController(ExtensionDistributionService distributionService) {
        this.distributionService = distributionService;
    }

    /**
     * Downloads the pre-packaged OpenAutomate browser extension ZIP file.
     *
     * @return 200 OK with binary ZIP stream and attachment headers
     */
    @GetMapping("/openautomate-extension.zip")
    public ResponseEntity<Resource> downloadExtensionZip() {
        ResolvedExtensionArtifact artifact = distributionService.resolveExtensionPackage();

        String etag = "\"" + artifact.lastModified() + "-" + artifact.contentLength() + "\"";

        log.debug("Serving extension package download from source '{}' ({} bytes, ETag: {})",
                artifact.resolutionSource(), artifact.contentLength(), etag);

        return ResponseEntity.ok()
                .contentType(APPLICATION_ZIP)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + DOWNLOAD_FILENAME + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .eTag(etag)
                .contentLength(artifact.contentLength())
                .body(artifact.resource());
    }
}

