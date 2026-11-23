package com.openautomate.service.execution;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URL;

/**
 * Validates URLs before browser navigation to prevent SSRF and restrict access
 * to private/loopback networks unless explicitly enabled for development/testing.
 */
@Component
public class NetworkSafetyValidator {

    private static final Logger log = LoggerFactory.getLogger(NetworkSafetyValidator.class);

    private final boolean allowLocalNavigation;

    public NetworkSafetyValidator(
            @Value("${openautomate.execution.allow-local-navigation:false}") boolean allowLocalNavigation) {
        this.allowLocalNavigation = allowLocalNavigation;
    }

    public boolean isAllowLocalNavigation() {
        return allowLocalNavigation;
    }

    /**
     * Validates whether the given URL is safe and permitted for browser navigation.
     *
     * @param urlString the URL to inspect
     * @throws SecurityException if the URL violates security policies
     */
    public void validateUrl(String urlString) {
        if (urlString == null || urlString.trim().isEmpty()) {
            throw new SecurityException("Navigation URL cannot be empty or null.");
        }

        URI uri;
        try {
            uri = URI.create(urlString.trim());
        } catch (Exception e) {
            throw new SecurityException("Invalid URL syntax: " + urlString, e);
        }

        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new SecurityException("Unsupported navigation protocol: '" + scheme + "'. Only 'http' and 'https' are allowed.");
        }

        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) {
            throw new SecurityException("Invalid URL: missing host.");
        }

        host = host.trim().toLowerCase();

        // Mandatory unconditional cloud metadata endpoint denial (NEVER overridden by allowLocalNavigation)
        if (isCloudMetadataHost(host)) {
            throw new SecurityException("Navigation to cloud metadata destination ('" + host +
                    "') is strictly prohibited under all configurations.");
        }

        // If local navigation is explicitly enabled (e.g. during integration tests or local test server), skip private IP restrictions
        if (allowLocalNavigation) {
            log.debug("Local navigation permitted by configuration for host: {}", host);
            return;
        }

        // Check common loopback host strings
        if (host.equals("localhost") || host.endsWith(".localhost") || host.equals("127.0.0.1") || host.equals("::1") || host.equals("0.0.0.0")) {
            throw new SecurityException("Navigation to loopback/localhost destinations ('" + host +
                    "') is blocked by default. Set 'openautomate.execution.allow-local-navigation=true' to allow local test sites.");
        }

        // Check resolved IP address for private / link-local / loopback networks
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (isCloudMetadataHost(addr.getHostAddress())) {
                    throw new SecurityException("Navigation to cloud metadata destination ('" + host +
                            "' -> " + addr.getHostAddress() + ") is strictly prohibited under all configurations.");
                }
                if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()) {
                    throw new SecurityException("Navigation to internal/private IP destination ('" + host +
                            "' -> " + addr.getHostAddress() + ") is restricted for security.");
                }
            }
        } catch (SecurityException se) {
            throw se;
        } catch (Exception e) {
            log.warn("DNS resolution failed or could not verify address for host: {}", host, e);
            // If DNS resolution fails, allow browser navigation to attempt it or fail natively
        }
    }

    /**
     * Determines whether a given hostname or IP string corresponds to a restricted cloud metadata service.
     *
     * @param host the host string or IP address to inspect
     * @return true if the host is a cloud metadata destination
     */
    public static boolean isCloudMetadataHost(String host) {
        if (host == null || host.isBlank()) return false;
        String h = host.trim().toLowerCase();
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1).trim();
        }
        return h.equals("169.254.169.254")
                || h.equals("metadata.google.internal")
                || h.equals("100.100.100.200")
                || h.startsWith("169.254.")
                || h.contains("169.254.169.254")
                || h.equals("::ffff:169.254.169.254")
                || h.startsWith("::ffff:169.254.")
                || h.contains("fd00:ec2::254")
                || h.equals("2852039166")
                || h.equals("0xa9fea9fe")
                || h.startsWith("0xa9.0xfe.")
                || h.startsWith("0251.0372.");
    }
}
