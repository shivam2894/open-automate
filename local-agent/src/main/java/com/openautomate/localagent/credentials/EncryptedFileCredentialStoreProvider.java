package com.openautomate.localagent.credentials;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Explicit opt-in encrypted-file credential store (--credential-store=encrypted-file).
 * Uses PBKDF2WithHmacSHA256 + AES-256-GCM; never stores the passphrase beside the encrypted file.
 */
public class EncryptedFileCredentialStoreProvider implements CredentialStoreProvider {

    private static final int SALT_LEN = 16;
    private static final int IV_LEN = 12;
    private static final int ITERATIONS = 120_000;

    private final Path directory;
    private final Supplier<char[]> passphraseSupplier;
    private final SecureRandom secureRandom = new SecureRandom();

    public EncryptedFileCredentialStoreProvider(Path directory, Supplier<char[]> passphraseSupplier) {
        this.directory = directory;
        this.passphraseSupplier = passphraseSupplier;
    }

    @Override
    public String getProviderType() {
        return "ENCRYPTED_FILE";
    }

    @Override
    public boolean isAvailable() {
        if (passphraseSupplier == null) {
            return false;
        }
        char[] pass = passphraseSupplier.get();
        return pass != null && pass.length > 0;
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        char[] pass = requirePassphrase();
        try {
            Files.createDirectories(directory);
            byte[] salt = new byte[SALT_LEN];
            byte[] iv = new byte[IV_LEN];
            secureRandom.nextBytes(salt);
            secureRandom.nextBytes(iv);

            SecretKey key = deriveKey(pass, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(credential.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buf = ByteBuffer.allocate(SALT_LEN + IV_LEN + ct.length);
            buf.put(salt).put(iv).put(ct);
            Files.write(fileFor(workerId), buf.array());
        } catch (Exception ex) {
            throw new CredentialStoreException("Failed to write encrypted credential", ex);
        }
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        Path path = fileFor(workerId);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        char[] pass = requirePassphrase();
        try {
            byte[] raw = Files.readAllBytes(path);
            if (raw.length <= SALT_LEN + IV_LEN) {
                throw new CredentialStoreException("Corrupted encrypted credential file");
            }
            ByteBuffer buf = ByteBuffer.wrap(raw);
            byte[] salt = new byte[SALT_LEN];
            byte[] iv = new byte[IV_LEN];
            buf.get(salt);
            buf.get(iv);
            byte[] ct = new byte[buf.remaining()];
            buf.get(ct);

            SecretKey key = deriveKey(pass, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] pt = cipher.doFinal(ct);
            return Optional.of(new String(pt, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new CredentialStoreException("Failed to decrypt credential", ex);
        }
    }

    @Override
    public void deleteCredential(String workerId) {
        try {
            Files.deleteIfExists(fileFor(workerId));
        } catch (IOException ex) {
            throw new CredentialStoreException("Failed to delete encrypted credential", ex);
        }
    }

    private Path fileFor(String workerId) {
        return directory.resolve(workerId.replaceAll("[^a-zA-Z0-9._-]", "_") + ".cred.enc");
    }

    private char[] requirePassphrase() {
        char[] pass = passphraseSupplier != null ? passphraseSupplier.get() : null;
        if (pass == null || pass.length == 0) {
            throw new CredentialStoreException("Keystore passphrase is required for encrypted-file mode");
        }
        return pass;
    }

    private static SecretKey deriveKey(char[] pass, byte[] salt) throws Exception {
        SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] keyBytes = skf.generateSecret(new PBEKeySpec(pass, salt, ITERATIONS, 256)).getEncoded();
        return new SecretKeySpec(keyBytes, "AES");
    }
}
