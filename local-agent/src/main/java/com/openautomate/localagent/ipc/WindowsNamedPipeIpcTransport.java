package com.openautomate.localagent.ipc;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Advapi32;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase;
import com.sun.jna.platform.win32.WinError;
import com.sun.jna.platform.win32.WinNT;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Windows Named Pipe transport for {@link LocalIpcServer}.
 *
 * Uses Win32 {@code CreateNamedPipe} with an owner-only DACL ({@code D:(A;;GA;;;OW)})
 * and zero inbound TCP ports.
 */
final class WindowsNamedPipeIpcTransport {

    private static final Logger log = LoggerFactory.getLogger(WindowsNamedPipeIpcTransport.class);
    private static final int PIPE_ACCESS_DUPLEX = 0x00000003;
    private static final int PIPE_TYPE_BYTE = 0x00000000;
    private static final int PIPE_READMODE_BYTE = 0x00000000;
    private static final int PIPE_WAIT = 0x00000000;
    private static final int PIPE_UNLIMITED_INSTANCES = 255;
    private static final int BUFFER_SIZE = 65_536;

    interface LineHandler {
        String handleLine(String requestLine);
    }

    private interface Advapi32Ext extends com.sun.jna.win32.StdCallLibrary {
        Advapi32Ext INSTANCE = Native.load("Advapi32", Advapi32Ext.class, com.sun.jna.win32.W32APIOptions.DEFAULT_OPTIONS);
        boolean ConvertStringSecurityDescriptorToSecurityDescriptor(
                String StringSecurityDescriptor,
                int StringSDRevision,
                PointerByReference SecurityDescriptor,
                IntByReference SecurityDescriptorSize);
    }

    private WindowsNamedPipeIpcTransport() {
    }

    static String resolvePipeName(Path stateDir) {
        try {
            String normalized = stateDir.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return "\\\\.\\pipe\\openautomate-local-agent-" + hex;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute named pipe name", e);
        }
    }

    static void serveLoop(
            String pipeName,
            AtomicBoolean running,
            ExecutorService clientExecutor,
            LineHandler handler) {
        WinBase.SECURITY_ATTRIBUTES sa = buildOwnerOnlySecurityAttributes();
        try {
            while (running.get()) {
                WinNT.HANDLE pipe = Kernel32.INSTANCE.CreateNamedPipe(
                        pipeName,
                        PIPE_ACCESS_DUPLEX,
                        PIPE_TYPE_BYTE | PIPE_READMODE_BYTE | PIPE_WAIT,
                        PIPE_UNLIMITED_INSTANCES,
                        BUFFER_SIZE,
                        BUFFER_SIZE,
                        0,
                        sa);
                if (WinBase.INVALID_HANDLE_VALUE.equals(pipe)) {
                    if (running.get()) {
                        log.warn("CreateNamedPipe failed (err={})", Kernel32.INSTANCE.GetLastError());
                    }
                    break;
                }

                boolean connected = Kernel32.INSTANCE.ConnectNamedPipe(pipe, null)
                        || Kernel32.INSTANCE.GetLastError() == WinError.ERROR_PIPE_CONNECTED;
                if (!connected || !running.get()) {
                    Kernel32.INSTANCE.CloseHandle(pipe);
                    continue;
                }

                clientExecutor.submit(() -> handlePipeClient(pipe, handler));
            }
        } finally {
            if (sa != null && sa.lpSecurityDescriptor != null) {
                Kernel32.INSTANCE.LocalFree(sa.lpSecurityDescriptor);
            }
        }
    }

    private static void handlePipeClient(WinNT.HANDLE pipe, LineHandler handler) {
        try {
            ByteArrayOutputStream acc = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            IntByReference bytesRead = new IntByReference();
            while (Kernel32.INSTANCE.ReadFile(pipe, buf, buf.length, bytesRead, null) && bytesRead.getValue() > 0) {
                for (int i = 0; i < bytesRead.getValue(); i++) {
                    byte b = buf[i];
                    if (b == '\n') {
                        String line = acc.toString(StandardCharsets.UTF_8).trim();
                        acc.reset();
                        if (!line.isEmpty()) {
                            String resp = handler.handleLine(line) + "\n";
                            byte[] respBytes = resp.getBytes(StandardCharsets.UTF_8);
                            IntByReference written = new IntByReference();
                            Kernel32.INSTANCE.WriteFile(pipe, respBytes, respBytes.length, written, null);
                            Kernel32.INSTANCE.FlushFileBuffers(pipe);
                        }
                    } else if (acc.size() < BUFFER_SIZE) {
                        acc.write(b);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Named pipe client error: {}", e.getMessage());
        } finally {
            Kernel32.INSTANCE.DisconnectNamedPipe(pipe);
            Kernel32.INSTANCE.CloseHandle(pipe);
        }
    }

    private static WinBase.SECURITY_ATTRIBUTES buildOwnerOnlySecurityAttributes() {
        try {
            PointerByReference sdRef = new PointerByReference();
            if (Advapi32Ext.INSTANCE.ConvertStringSecurityDescriptorToSecurityDescriptor(
                    "D:(A;;GA;;;OW)", 1, sdRef, null)) {
                WinBase.SECURITY_ATTRIBUTES sa = new WinBase.SECURITY_ATTRIBUTES();
                sa.dwLength = new com.sun.jna.platform.win32.WinDef.DWORD(sa.size());
                sa.lpSecurityDescriptor = sdRef.getValue();
                sa.bInheritHandle = false;
                return sa;
            }
        } catch (Throwable t) {
            log.debug("Falling back to default Windows pipe security attributes: {}", t.getMessage());
        }
        return null;
    }
}
