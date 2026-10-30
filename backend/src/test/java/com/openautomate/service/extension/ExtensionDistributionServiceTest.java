package com.openautomate.service.extension;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.ExtensionPackageException;
import com.openautomate.exception.ExtensionPackageNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("ExtensionDistributionService Unit Tests")
class ExtensionDistributionServiceTest {

    @TempDir
    Path tempDir;

    private OpenAutomateProperties properties;
    private ResourceLoader resourceLoader;
    private ExtensionDistributionService service;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        resourceLoader = new DefaultResourceLoader();
        service = new ExtensionDistributionService(properties, resourceLoader);
    }

    private Path createValidZip(Path targetPath) throws IOException {
        Files.createDirectories(targetPath.getParent());
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(targetPath))) {
            ZipEntry entry = new ZipEntry("manifest.json");
            zos.putNextEntry(entry);
            byte[] data = "{\"manifest_version\": 3, \"name\": \"OpenAutomate\"}".getBytes();
            zos.write(data);
            zos.closeEntry();

            // Add uncompressible dummy data so compressed ZIP exceeds 1024 bytes threshold
            ZipEntry dummy = new ZipEntry("dummy.bin");
            zos.putNextEntry(dummy);
            byte[] randomBytes = new byte[10000];
            new java.util.Random(42).nextBytes(randomBytes);
            zos.write(randomBytes);
            zos.closeEntry();
        }
        return targetPath;
    }

    @Test
    @DisplayName("Tier 1: Resolves package when openautomate.extension.zip-path is valid")
    void shouldResolveFromConfiguredZipPath() throws IOException {
        Path zipFile = createValidZip(tempDir.resolve("custom-ext.zip"));
        properties.getExtension().setZipPath(zipFile.toString());

        ResolvedExtensionArtifact artifact = service.resolveExtensionPackage();

        assertThat(artifact).isNotNull();
        assertThat(artifact.resolutionSource()).isEqualTo("CONFIGURED_PATH");
        assertThat(artifact.contentLength()).isGreaterThan(1024L);
        assertThat(artifact.resource().exists()).isTrue();
    }

    @Test
    @DisplayName("Tier 1: Throws 404 and does NOT fallback when configured zip-path does not exist")
    void shouldThrowNotFoundWithoutFallbackWhenConfiguredZipDoesNotExist() {
        properties.getExtension().setZipPath(tempDir.resolve("non-existent.zip").toString());

        assertThatThrownBy(() -> service.resolveExtensionPackage())
                .isInstanceOf(ExtensionPackageNotFoundException.class)
                .hasMessageContaining("Configured browser extension package was not found");
    }

    @Test
    @DisplayName("Tier 1: Throws 500 when configured zip-path is empty/too small")
    void shouldThrowPackageExceptionWhenConfiguredZipIsTooSmall() throws IOException {
        Path smallFile = tempDir.resolve("small.zip");
        Files.write(smallFile, new byte[]{0x50, 0x4B, 0x03, 0x04, 0x00}); // only 5 bytes
        properties.getExtension().setZipPath(smallFile.toString());

        assertThatThrownBy(() -> service.resolveExtensionPackage())
                .isInstanceOf(ExtensionPackageException.class)
                .hasMessageContaining("corrupt or incomplete");
    }

    @Test
    @DisplayName("Tier 1: Throws 500 when configured zip-path has invalid magic bytes")
    void shouldThrowPackageExceptionWhenConfiguredZipHasInvalidMagicBytes() throws IOException {
        Path fakeZip = tempDir.resolve("not-a-zip.zip");
        byte[] fakeData = new byte[2048];
        fakeData[0] = 'B';
        fakeData[1] = 'A';
        fakeData[2] = 'D';
        fakeData[3] = '!';
        Files.write(fakeZip, fakeData);

        properties.getExtension().setZipPath(fakeZip.toString());

        assertThatThrownBy(() -> service.resolveExtensionPackage())
                .isInstanceOf(ExtensionPackageException.class)
                .hasMessageContaining("invalid format");
    }

    @Test
    @DisplayName("Tier 3: Resolves from baseDir/downloads when Tier 1 is unconfigured")
    void shouldResolveFromBaseDirDownloadsWhenUnconfigured() throws IOException {
        Path baseDir = tempDir.resolve("app-base");
        Path downloadsDir = baseDir.resolve("downloads");
        Path zipFile = createValidZip(downloadsDir.resolve("openautomate-extension.zip"));

        properties.setBaseDir(baseDir.toString());

        ResolvedExtensionArtifact artifact = service.resolveExtensionPackage();

        assertThat(artifact).isNotNull();
        assertThat(artifact.resolutionSource()).isEqualTo("BASE_DIR");
        assertThat(artifact.contentLength()).isEqualTo(Files.size(zipFile));
    }

    @Test
    @DisplayName("Throws 404 when no package exists across any tier")
    void shouldThrowNotFoundWhenNoPackageExists() {
        properties.getExtension().setZipPath("");
        properties.setBaseDir(tempDir.resolve("empty-base").toString());

        ExtensionDistributionService isolatedService = new ExtensionDistributionService(
                properties,
                resourceLoader,
                java.util.List.of(tempDir.resolve("non-existent-dist.zip"))
        );

        assertThatThrownBy(isolatedService::resolveExtensionPackage)
                .isInstanceOf(ExtensionPackageNotFoundException.class)
                .hasMessageContaining("currently unavailable for download");
    }
}
