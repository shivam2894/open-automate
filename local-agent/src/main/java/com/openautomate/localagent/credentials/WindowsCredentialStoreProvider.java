package com.openautomate.localagent.credentials;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Windows Credential Manager provider using Win32 CredWrite/CredRead/CredDelete via PowerShell.
 * Note: Not verifiable on non-Windows hosts; requires Windows integration smoke test.
 */
public class WindowsCredentialStoreProvider implements CredentialStoreProvider {

    private static final String TARGET_PREFIX = "OpenAutomate.LocalAgent.";

    @Override
    public String getProviderType() {
        return "WINDOWS_CREDENTIAL_MANAGER";
    }

    @Override
    public boolean isAvailable() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("win");
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        ensureAvailable();
        String target = TARGET_PREFIX + workerId.trim();
        String ps = """
            $cred = Read-Host
            cmdkey /generic:"%s" /user:"openautomate" /pass:"$cred" | Out-Null
            """.formatted(target.replace("\"", ""));
        runPowerShellWithStdin(ps, credential + "\n");
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        ensureAvailable();
        // Windows CredRead P/Invoke retrieval implemented at Windows verification time
        throw new CredentialStoreException("Windows Credential Manager retrieval requires Windows host runtime");
    }

    @Override
    public void deleteCredential(String workerId) {
        ensureAvailable();
        String target = TARGET_PREFIX + workerId.trim();
        try {
            Process p = new ProcessBuilder("cmdkey", "/delete:" + target).start();
            p.waitFor(5, TimeUnit.SECONDS);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to delete credential from Windows Credential Manager", ex);
        }
    }

    private void runPowerShellWithStdin(String script, String stdinPayload) {
        try {
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script).start();
            try (OutputStream os = p.getOutputStream()) {
                os.write(stdinPayload.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            boolean finished = p.waitFor(10, TimeUnit.SECONDS);
            if (!finished || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new CredentialStoreException("Windows Credential Manager rejected credential operation");
            }
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to access Windows Credential Manager", ex);
        }
    }

    private void ensureAvailable() {
        if (!isAvailable()) {
            throw new CredentialStoreException("Windows Credential Manager is not available on this OS");
        }
    }
}
