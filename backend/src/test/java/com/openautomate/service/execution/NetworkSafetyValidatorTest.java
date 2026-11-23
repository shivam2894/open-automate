package com.openautomate.service.execution;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NetworkSafetyValidatorTest {

    @Test
    void rejectsEmptyOrNullUrl() {
        NetworkSafetyValidator validator = new NetworkSafetyValidator(false);
        assertThrows(SecurityException.class, () -> validator.validateUrl(null));
        assertThrows(SecurityException.class, () -> validator.validateUrl(""));
        assertThrows(SecurityException.class, () -> validator.validateUrl("   "));
    }

    @Test
    void rejectsDisallowedProtocols() {
        NetworkSafetyValidator validator = new NetworkSafetyValidator(false);
        assertThrows(SecurityException.class, () -> validator.validateUrl("ftp://example.com"));
        assertThrows(SecurityException.class, () -> validator.validateUrl("file:///etc/passwd"));
        assertThrows(SecurityException.class, () -> validator.validateUrl("javascript:alert(1)"));
    }

    @Test
    void blocksLocalhostAndLoopbackByDefault() {
        NetworkSafetyValidator validator = new NetworkSafetyValidator(false);
        assertThrows(SecurityException.class, () -> validator.validateUrl("http://localhost:8080/test"));
        assertThrows(SecurityException.class, () -> validator.validateUrl("http://127.0.0.1:3000/app"));
        assertThrows(SecurityException.class, () -> validator.validateUrl("http://0.0.0.0:80/"));
    }

    @Test
    void allowsLocalhostWhenOptInEnabled() {
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        assertTrue(validator.isAllowLocalNavigation());
        assertDoesNotThrow(() -> validator.validateUrl("http://localhost:8080/test"));
        assertDoesNotThrow(() -> validator.validateUrl("http://127.0.0.1:3000/app"));
    }

    @Test
    void allowsPublicHttpAndHttpsUrls() {
        NetworkSafetyValidator validator = new NetworkSafetyValidator(false);
        assertDoesNotThrow(() -> validator.validateUrl("https://example.com"));
        assertDoesNotThrow(() -> validator.validateUrl("http://example.org/path?query=1"));
    }

    @Test
    void blocksCloudMetadataUnconditionallyEvenWithAllowLocalNavigation() {
        NetworkSafetyValidator strict = new NetworkSafetyValidator(false);
        NetworkSafetyValidator permissive = new NetworkSafetyValidator(true);

        assertThrows(SecurityException.class, () -> strict.validateUrl("http://169.254.169.254/latest/meta-data/"));
        assertThrows(SecurityException.class, () -> permissive.validateUrl("http://169.254.169.254/latest/meta-data/"));
        assertThrows(SecurityException.class, () -> permissive.validateUrl("http://metadata.google.internal/computeMetadata/v1/"));
        assertThrows(SecurityException.class, () -> permissive.validateUrl("http://100.100.100.200/latest/meta-data/"));

        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("169.254.169.254"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("metadata.google.internal"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("100.100.100.200"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("::ffff:169.254.169.254"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("[::ffff:169.254.169.254]"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("[fd00:ec2::254]"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("fd00:ec2::254"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("2852039166"));
        assertTrue(NetworkSafetyValidator.isCloudMetadataHost("0xa9fea9fe"));
        assertFalse(NetworkSafetyValidator.isCloudMetadataHost("example.com"));
        assertFalse(NetworkSafetyValidator.isCloudMetadataHost("localhost"));
    }
}
