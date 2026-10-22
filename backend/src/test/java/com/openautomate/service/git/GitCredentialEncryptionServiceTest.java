package com.openautomate.service.git;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitCredentialEncryptionServiceTest {

    @Test
    @DisplayName("Encrypt and decrypt roundtrip restores exact plaintext secret")
    void encryptDecrypt_roundtrip() {
        GitCredentialEncryptionService service = new GitCredentialEncryptionService("test-super-secret-master-key-32ch");
        String secretToken = "ghp_1234567890abcdefghijklmnopqrstuvwxyz";

        String encrypted = service.encrypt(secretToken);
        assertThat(encrypted).isNotNull();
        assertThat(encrypted).isNotEqualTo(secretToken);

        String decrypted = service.decrypt(encrypted);
        assertThat(decrypted).isEqualTo(secretToken);
    }

    @Test
    @DisplayName("Decryption fails when ciphertext is tampered (GCM auth tag verification)")
    void decrypt_tamperedCiphertextFails() {
        GitCredentialEncryptionService service = new GitCredentialEncryptionService("test-super-secret-master-key-32ch");
        String secretToken = "my-private-git-token";
        String encrypted = service.encrypt(secretToken);

        byte[] raw = Base64.getDecoder().decode(encrypted);
        // Tamper with last byte (tag)
        raw[raw.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> service.decrypt(tampered))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("decryption failed");
    }

    @Test
    @DisplayName("Previews do not expose full secrets")
    void createTokenAndUsernamePreviews() {
        GitCredentialEncryptionService service = new GitCredentialEncryptionService();

        assertThat(service.createTokenPreview("ghp_1234567890abcdef"))
                .isEqualTo("ghp_...cdef");
        assertThat(service.createTokenPreview("secret123456789"))
                .isEqualTo("se...6789");
        assertThat(service.createTokenPreview(null)).isNull();

        assertThat(service.createUsernamePreview("john.doe"))
                .isEqualTo("j***e");
        assertThat(service.createUsernamePreview("shivam"))
                .isEqualTo("s***m");
        assertThat(service.createUsernamePreview("ab"))
                .isEqualTo("ab");
    }
}
