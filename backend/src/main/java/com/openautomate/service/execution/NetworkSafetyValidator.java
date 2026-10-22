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
}
