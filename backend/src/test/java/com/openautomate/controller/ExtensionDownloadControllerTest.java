package com.openautomate.controller;

import com.openautomate.exception.ExtensionPackageException;
import com.openautomate.exception.ExtensionPackageNotFoundException;
import com.openautomate.service.extension.ExtensionDistributionService;
import com.openautomate.service.extension.ResolvedExtensionArtifact;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("ExtensionDownloadController Integration & Security Tests")
class ExtensionDownloadControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExtensionDistributionService distributionService;

    @Test
    @DisplayName("GET /api/v1/downloads/openautomate-extension.zip without authentication returns 401")
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/downloads/openautomate-extension.zip"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "standard_user", roles = {"USER"})
    @DisplayName("GET /api/v1/downloads/openautomate-extension.zip with authenticated user returns 200 and valid ZIP stream")
    void authenticatedUserReturns200AndZipStream() throws Exception {
        byte[] dummyZipBytes = new byte[2048];
        dummyZipBytes[0] = 0x50;
        dummyZipBytes[1] = 0x4B;
        dummyZipBytes[2] = 0x03;
        dummyZipBytes[3] = 0x04;

        ByteArrayResource resource = new ByteArrayResource(dummyZipBytes);
        ResolvedExtensionArtifact artifact = new ResolvedExtensionArtifact(
                resource,
                dummyZipBytes.length,
                1700000000000L,
                "CONFIGURED_PATH"
        );

        when(distributionService.resolveExtensionPackage()).thenReturn(artifact);

        mockMvc.perform(get("/api/v1/downloads/openautomate-extension.zip"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.parseMediaType("application/zip")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"openautomate-extension.zip\""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")))
                .andExpect(header().string(HttpHeaders.PRAGMA, "no-cache"))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andExpect(content().bytes(dummyZipBytes));
    }

    @Test
    @WithMockUser(username = "admin_user", roles = {"ADMIN"})
    @DisplayName("GET /api/v1/downloads/openautomate-extension.zip with ADMIN role returns 200")
    void adminUserReturns200() throws Exception {
        byte[] dummyZipBytes = new byte[2048];
        dummyZipBytes[0] = 0x50;
        dummyZipBytes[1] = 0x4B;
        dummyZipBytes[2] = 0x03;
        dummyZipBytes[3] = 0x04;

        ByteArrayResource resource = new ByteArrayResource(dummyZipBytes);
        ResolvedExtensionArtifact artifact = new ResolvedExtensionArtifact(
                resource,
                dummyZipBytes.length,
                1700000000000L,
                "LOCAL_DEV"
        );

        when(distributionService.resolveExtensionPackage()).thenReturn(artifact);

        mockMvc.perform(get("/api/v1/downloads/openautomate-extension.zip"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"openautomate-extension.zip\""));
    }

    @Test
    @WithMockUser(username = "viewer_user", roles = {"USER"})
    @DisplayName("Returns 404 when extension package is not found without leaking filesystem paths")
    void missingPackageReturns404WithoutPathLeakage() throws Exception {
        when(distributionService.resolveExtensionPackage())
                .thenThrow(new ExtensionPackageNotFoundException(
                        "Browser extension package is currently unavailable for download. Please contact your administrator."
                ));

        mockMvc.perform(get("/api/v1/downloads/openautomate-extension.zip"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value(containsString("currently unavailable for download")))
                .andExpect(jsonPath("$.message").value(not(containsString("/Users/"))))
                .andExpect(jsonPath("$.message").value(not(containsString("/data/"))));
    }

    @Test
    @WithMockUser(username = "viewer_user", roles = {"USER"})
    @DisplayName("Returns 500 when extension package is corrupt or unreadable without leaking filesystem paths")
    void corruptPackageReturns500WithoutPathLeakage() throws Exception {
        when(distributionService.resolveExtensionPackage())
                .thenThrow(new ExtensionPackageException(
                        "Browser extension package is invalid or unreadable. Please check server configuration."
                ));

        mockMvc.perform(get("/api/v1/downloads/openautomate-extension.zip"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Unable to prepare the browser extension package. Please try again."))
                .andExpect(jsonPath("$.message").value(not(containsString("/var/"))))
                .andExpect(jsonPath("$.message").value(not(containsString(".zip"))));
    }
}
