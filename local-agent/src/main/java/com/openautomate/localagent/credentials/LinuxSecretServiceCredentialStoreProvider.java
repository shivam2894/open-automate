package com.openautomate.localagent.credentials;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Linux Secret Service (org.freedesktop.secrets) provider using secret-tool over D-Bus.
 */
public class LinuxSecretServiceCredentialStoreProvider implements CredentialStoreProvider {

    private final Function<String, String> envLookup;

    public LinuxSecretServiceCredentialStoreProvider() {
        this(System::getenv);
    }

    LinuxSecretServiceCredentialStoreProvider(Function<String, String> envLookup) {
        this.envLookup = envLookup;
    }

    @Override
    public String getProviderType() {
        return "LINUX_SECRET_SERVICE";
    }

    @Override
    public boolean isAvailable() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("linux")) {
            return false;
        }
        String dbus = envLookup.apply("DBUS_SESSION_BUS_ADDRESS");
        if (dbus == null || dbus.isBlank()) {
            return false;
        }
        try {
            Process p = new ProcessBuilder("which", "secret-tool").start();
            return p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        if (!isAvailable()) {
            throw new CredentialStoreException("Linux Secret Service (org.freedesktop.secrets) is unavailable");
        }
        try {
            Process p = new ProcessBuilder(
                    "secret-tool", "store", "--label=OpenAutomate Local Agent",
                    "application", "openautomate-local-agent",
                    "worker_id", workerId.trim()).start();
            try (OutputStream os = p.getOutputStream()) {
                os.write(credential.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            if (!p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new CredentialStoreException("Failed to store credential in Linux Secret Service");
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to store credential in Linux Secret Service", ex);
        }
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        if (!isAvailable()) {
            throw new CredentialStoreException("Linux Secret Service (org.freedesktop.secrets) is unavailable");
        }
        try {
            Process p = new ProcessBuilder(
                    "secret-tool", "lookup",
                    "application", "openautomate-local-agent",
                    "worker_id", workerId.trim()).start();
            String val = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() != 0 || val.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(val);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to retrieve credential from Linux Secret Service", ex);
        }
    }

    @Override
    public void deleteCredential(String workerId) {
        if (!isAvailable()) {
            return;
        }
        try {
            Process p = new ProcessBuilder(
                    "secret-tool", "clear",
                    "application", "openautomate-local-agent",
                    "worker_id", workerId.trim()).start();
            p.waitFor(5, TimeUnit.SECONDS);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to delete credential from Linux Secret Service", ex);
        }
    }
}
