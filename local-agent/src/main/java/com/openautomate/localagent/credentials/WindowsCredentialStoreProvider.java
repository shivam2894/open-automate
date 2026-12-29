package com.openautomate.localagent.credentials;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Windows Credential Manager provider using Win32 CredWriteW/CredReadW/CredDeleteW via PowerShell P/Invoke.
 */
public class WindowsCredentialStoreProvider implements CredentialStoreProvider {

    private static final String TARGET_PREFIX = "OpenAutomate.LocalAgent.";
    private static final String WIN32_CRED_TYPE_DEF = """
        Add-Type -TypeDefinition @"
        using System;
        using System.Runtime.InteropServices;
        using System.Runtime.InteropServices.ComTypes;
        using System.Text;

        public static class OpenAutomateWinCred {
            public const uint CRED_TYPE_GENERIC = 1;
            public const uint CRED_PERSIST_LOCAL_MACHINE = 2;
            public const int ERROR_NOT_FOUND = 1168;

            [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
            public struct CREDENTIAL {
                public uint Flags;
                public uint Type;
                public string TargetName;
                public string Comment;
                public System.Runtime.InteropServices.ComTypes.FILETIME LastWritten;
                public uint CredentialBlobSize;
                public IntPtr CredentialBlob;
                public uint Persist;
                public uint AttributeCount;
                public IntPtr Attributes;
                public string TargetAlias;
                public string UserName;
            }

            [DllImport("advapi32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
            public static extern bool CredWriteW(ref CREDENTIAL userCredential, uint flags);

            [DllImport("advapi32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
            public static extern bool CredReadW(string target, uint type, uint reservedFlag, out IntPtr credentialPtr);

            [DllImport("advapi32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
            public static extern bool CredDeleteW(string target, uint type, uint flags);

            [DllImport("advapi32.dll", SetLastError = true)]
            public static extern void CredFree(IntPtr cred);

            public static void Write(string target, string secret) {
                byte[] blob = Encoding.Unicode.GetBytes(secret ?? "");
                IntPtr blobPtr = Marshal.AllocCoTaskMem(blob.Length);
                try {
                    if (blob.Length > 0) {
                        Marshal.Copy(blob, 0, blobPtr, blob.Length);
                    }
                    CREDENTIAL cred = new CREDENTIAL {
                        Flags = 0,
                        Type = CRED_TYPE_GENERIC,
                        TargetName = target,
                        Comment = "OpenAutomate Local Agent Credential",
                        CredentialBlobSize = (uint)blob.Length,
                        CredentialBlob = blobPtr,
                        Persist = CRED_PERSIST_LOCAL_MACHINE,
                        AttributeCount = 0,
                        Attributes = IntPtr.Zero,
                        TargetAlias = null,
                        UserName = "openautomate"
                    };
                    if (!CredWriteW(ref cred, 0)) {
                        throw new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error());
                    }
                } finally {
                    if (blobPtr != IntPtr.Zero) {
                        if (blob.Length > 0) {
                            byte[] zero = new byte[blob.Length];
                            Marshal.Copy(zero, 0, blobPtr, blob.Length);
                        }
                        Marshal.FreeCoTaskMem(blobPtr);
                    }
                }
            }

            public static string ReadBase64(string target) {
                IntPtr credPtr;
                if (!CredReadW(target, CRED_TYPE_GENERIC, 0, out credPtr)) {
                    int err = Marshal.GetLastWin32Error();
                    if (err == ERROR_NOT_FOUND) {
                        return null;
                    }
                    throw new System.ComponentModel.Win32Exception(err);
                }
                try {
                    CREDENTIAL cred = (CREDENTIAL)Marshal.PtrToStructure(credPtr, typeof(CREDENTIAL));
                    if (cred.CredentialBlobSize == 0 || cred.CredentialBlob == IntPtr.Zero) {
                        return Convert.ToBase64String(new byte[0]);
                    }
                    byte[] blob = new byte[cred.CredentialBlobSize];
                    Marshal.Copy(cred.CredentialBlob, blob, 0, (int)cred.CredentialBlobSize);
                    string secret = Encoding.Unicode.GetString(blob);
                    return Convert.ToBase64String(Encoding.UTF8.GetBytes(secret));
                } finally {
                    CredFree(credPtr);
                }
            }

            public static void Delete(string target) {
                if (!CredDeleteW(target, CRED_TYPE_GENERIC, 0)) {
                    int err = Marshal.GetLastWin32Error();
                    if (err != ERROR_NOT_FOUND) {
                        throw new System.ComponentModel.Win32Exception(err);
                    }
                }
            }
        }
"@
        """;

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
        String target = buildTargetName(workerId);
        String ps = WIN32_CRED_TYPE_DEF + """
            $b64 = [Console]::In.ReadToEnd().Trim()
            $secret = [System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
            [OpenAutomateWinCred]::Write($env:OA_CRED_TARGET, $secret)
            """;
        String b64 = Base64.getEncoder().encodeToString((credential == null ? "" : credential).getBytes(StandardCharsets.UTF_8));
        runPowerShell(ps, target, b64 + "\n");
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        ensureAvailable();
        String target = buildTargetName(workerId);
        String ps = WIN32_CRED_TYPE_DEF + """
            $res = [OpenAutomateWinCred]::ReadBase64($env:OA_CRED_TARGET)
            if ($null -ne $res) {
                [Console]::Out.Write("OA_CRED_B64:" + $res)
            }
            """;
        String out = runPowerShell(ps, target, null).trim();
        if (out.isEmpty()) {
            return Optional.empty();
        }
        int marker = out.lastIndexOf("OA_CRED_B64:");
        if (marker >= 0) {
            out = out.substring(marker + "OA_CRED_B64:".length()).trim();
        }
        if (out.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new String(Base64.getDecoder().decode(out), StandardCharsets.UTF_8));
    }

    @Override
    public void deleteCredential(String workerId) {
        ensureAvailable();
        String target = buildTargetName(workerId);
        String ps = WIN32_CRED_TYPE_DEF + """
            [OpenAutomateWinCred]::Delete($env:OA_CRED_TARGET)
            """;
        runPowerShell(ps, target, null);
    }

    private String buildTargetName(String workerId) {
        if (workerId == null || workerId.isBlank()) {
            throw new CredentialStoreException("Worker ID must not be blank");
        }
        return TARGET_PREFIX + workerId.trim();
    }

    private String runPowerShell(String script, String target, String stdinPayload) {
        try {
            String encodedCommand = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
            ProcessBuilder pb = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", encodedCommand);
            pb.environment().put("OA_CRED_TARGET", target);
            Process p = pb.start();
            try (OutputStream os = p.getOutputStream()) {
                if (stdinPayload != null) {
                    os.write(stdinPayload.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            }
            String stdout = readAll(p.getInputStream());
            String stderr = readAll(p.getErrorStream());
            boolean finished = p.waitFor(15, TimeUnit.SECONDS);
            if (!finished || p.exitValue() != 0) {
                p.destroyForcibly();
                throw new CredentialStoreException("Windows Credential Manager operation failed: " + (stderr.isBlank() ? stdout : stderr).trim());
            }
            return stdout;
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new CredentialStoreException("Failed to access Windows Credential Manager", ex);
        }
    }

    private static String readAll(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = is.read(buf)) >= 0) {
            baos.write(buf, 0, n);
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    private void ensureAvailable() {
        if (!isAvailable()) {
            throw new CredentialStoreException("Windows Credential Manager is not available on this OS");
        }
    }
}
