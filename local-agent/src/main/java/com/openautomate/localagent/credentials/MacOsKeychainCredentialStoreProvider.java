package com.openautomate.localagent.credentials;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * macOS Keychain credential store backed by /usr/bin/security.
 * Passes secrets over stdin (-i interactive mode) to avoid exposing credentials in process args.
 */
public class MacOsKeychainCredentialStoreProvider implements CredentialStoreProvider {

    private static final String SERVICE_NAME = "com.openautomate.local-agent";

    @Override
    public String getProviderType() {
        return "MACOS_KEYCHAIN";
    }

    @Override
    public boolean isAvailable() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("mac") && Files.isExecutable(Path.of("/usr/bin/security"));
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        ensureAvailable();
        String safeWorkerId = sanitizeId(workerId);
        String cmd = String.format("add-generic-password -U -a \"%s\" -s \"%s\" -w \"%s\"%n",
                escapeSecurityArg(safeWorkerId), SERVICE_NAME, escapeSecurityArg(credential));
        runSecurityInteractive(cmd);
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        ensureAvailable();
        String safeWorkerId = sanitizeId(workerId);
        ProcessBuilder pb = new ProcessBuilder(
                "/usr/bin/security", "find-generic-password",
                "-a", safeWorkerId, "-s", SERVICE_NAME, "-w");
        try {
            Process p = pb.start();
            String stdout = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                throw new CredentialStoreException("Timed out querying macOS Keychain");
            }
            if (p.exitValue() == 44) { // errSecItemNotFound
                return Optional.empty();
            }
            if (p.exitValue() != 0 || stdout.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(stdout);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to read credential from macOS Keychain", ex);
        }
    }

    @Override
    public void deleteCredential(String workerId) {
        ensureAvailable();
        String safeWorkerId = sanitizeId(workerId);
        ProcessBuilder pb = new ProcessBuilder(
                "/usr/bin/security", "delete-generic-password",
                "-a", safeWorkerId, "-s", SERVICE_NAME);
        try {
            Process p = pb.start();
            p.waitFor(5, TimeUnit.SECONDS);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to delete credential from macOS Keychain", ex);
        }
    }

    private void runSecurityInteractive(String stdinCommand) {
        ProcessBuilder pb = new ProcessBuilder("/usr/bin/security", "-i");
        try {
            Process p = pb.start();
            try (OutputStream os = p.getOutputStream()) {
                os.write(stdinCommand.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new CredentialStoreException("macOS Keychain rejected credential update");
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to store credential in macOS Keychain", ex);
        }
    }

    private void ensureAvailable() {
        if (!isAvailable()) {
            throw new CredentialStoreException("macOS Keychain is not available on this platform");
        }
    }

    private static String sanitizeId(String workerId) {
        if (workerId == null || workerId.isBlank()) {
            throw new IllegalArgumentException("workerId must be non-blank");
        }
        return workerId.trim();
    }

    private static String escapeSecurityArg(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
