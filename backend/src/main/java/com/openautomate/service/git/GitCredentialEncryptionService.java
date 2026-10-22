package com.openautomate.service.git;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Service providing authenticated encryption (AES-256-GCM) for Git credentials.
 * The master encryption key is sourced outside the database:
 * 1. Environment variable OPENAUTOMATE_ENCRYPTION_KEY or System property openautomate.encryption.key
 * 2. Fallback to restricted filesystem location ~/.openautomate/secrets/master.key
 *
 * Secrets (tokens, passwords) are NEVER stored in plaintext and NEVER logged.
 */
@Service
public class GitCredentialEncryptionService {

    private static final Logger log = LoggerFactory.getLogger(GitCredentialEncryptionService.class);

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int IV_LENGTH_BYTES = 12;

    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public GitCredentialEncryptionService() {
        this.secretKey = resolveMasterKey();
    }

    public GitCredentialEncryptionService(String explicitKey) {
        this.secretKey = deriveKey(explicitKey);
    }

    private SecretKey resolveMasterKey() {
        String envKey = System.getenv("OPENAUTOMATE_ENCRYPTION_KEY");
        if (envKey != null && !envKey.isBlank()) {
            log.info("Using master encryption key from OPENAUTOMATE_ENCRYPTION_KEY environment variable");
            return deriveKey(envKey.trim());
        }

        String propKey = System.getProperty("openautomate.encryption.key");
        if (propKey != null && !propKey.isBlank()) {
            log.info("Using master encryption key from system property");
            return deriveKey(propKey.trim());
        }

        // Fallback to local secrets directory
        try {
            String userHome = System.getProperty("user.home", ".");
            Path secretDir = Paths.get(userHome, ".openautomate", "secrets");
            Files.createDirectories(secretDir);

            Path keyFile = secretDir.resolve("master.key");
            if (Files.exists(keyFile)) {
                String keyStr = Files.readString(keyFile, StandardCharsets.UTF_8).trim();
                return deriveKey(keyStr);
            } else {
                byte[] rawKey = new byte[32];
                secureRandom.nextBytes(rawKey);
                String base64Key = Base64.getEncoder().encodeToString(rawKey);

                Files.writeString(keyFile, base64Key, StandardCharsets.UTF_8);
                File file = keyFile.toFile();
                file.setReadable(false, false);
                file.setReadable(true, true);
                file.setWritable(false, false);
                file.setWritable(true, true);
                file.setExecutable(false, false);

                log.info("Generated new 256-bit master key at {}", keyFile);
                return new SecretKeySpec(rawKey, "AES");
            }
        } catch (Exception e) {
            log.warn("Failed to persist master key to filesystem, generating ephemeral in-memory key: {}", e.getMessage());
            byte[] ephemeral = new byte[32];
            secureRandom.nextBytes(ephemeral);
            return new SecretKeySpec(ephemeral, "AES");
        }
    }

    private SecretKey deriveKey(String input) {
        try {
            // Attempt Base64 decode first
            byte[] decoded = Base64.getDecoder().decode(input);
            if (decoded.length == 32) {
                return new SecretKeySpec(decoded, "AES");
            }
        } catch (IllegalArgumentException ignored) {
            // Not a valid Base64 string, proceed to SHA-256 derivation
        }

        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha.digest(input.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to derive AES key: " + e.getMessage(), e);
        }
    }

    /**
     * Encrypts plaintext using AES-256-GCM with a randomized 12-byte IV.
     * Returns Base64 encoded string: [12 bytes IV][Ciphertext + 16 bytes GCM Tag]
     */
    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec);

            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(iv.length + cipherBytes.length);
            buffer.put(iv);
            buffer.put(cipherBytes);

            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception e) {
            throw new RuntimeException("Credential encryption failed", e);
        }
    }

    /**
     * Decrypts Base64 payload containing [12 bytes IV][Ciphertext + 16 bytes GCM Tag].
     */
    public String decrypt(String base64Encrypted) {
        if (base64Encrypted == null || base64Encrypted.isBlank()) {
            return null;
        }
        try {
            byte[] fullBytes = Base64.getDecoder().decode(base64Encrypted);
            if (fullBytes.length <= IV_LENGTH_BYTES) {
                throw new IllegalArgumentException("Encrypted payload is too short to contain IV and ciphertext");
            }

            ByteBuffer buffer = ByteBuffer.wrap(fullBytes);
            byte[] iv = new byte[IV_LENGTH_BYTES];
            buffer.get(iv);

            byte[] cipherBytes = new byte[buffer.remaining()];
            buffer.get(cipherBytes);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec);

            byte[] plainBytes = cipher.doFinal(cipherBytes);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Credential decryption failed: " + e.getMessage(), e);
        }
    }

    /**
     * Generates a safe preview of a token (e.g. "ghp_...ab12" or "****1234") without exposing the secret.
     */
    public String createTokenPreview(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String trimmed = token.trim();
        if (trimmed.length() <= 8) {
            return "****";
        }
        if (trimmed.startsWith("ghp_") || trimmed.startsWith("github_pat_") || trimmed.startsWith("glpat-")) {
            int prefixEnd = trimmed.indexOf('_') + 1;
            String prefix = prefixEnd > 0 ? trimmed.substring(0, prefixEnd) : trimmed.substring(0, 4);
            return prefix + "..." + trimmed.substring(trimmed.length() - 4);
        }
        return trimmed.substring(0, 2) + "..." + trimmed.substring(trimmed.length() - 4);
    }

    /**
     * Generates a safe preview of a username without exposing full identity if sensitive.
     */
    public String createUsernamePreview(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String trimmed = username.trim();
        if (trimmed.length() <= 3) {
            return trimmed;
        }
        return trimmed.charAt(0) + "***" + trimmed.charAt(trimmed.length() - 1);
    }
}
