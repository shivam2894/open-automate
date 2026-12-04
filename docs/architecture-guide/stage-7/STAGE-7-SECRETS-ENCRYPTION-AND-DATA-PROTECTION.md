# STAGE-7-SECRETS-ENCRYPTION-AND-DATA-PROTECTION

| Mechanism | Algorithm / Handling | Enforcement File | Test Reference | Evidence Status |
|---|---|---|---|---|
| Password Hashing | `BCryptPasswordEncoder(12)` | `SecurityConfig.java` | `AuthControllerIntegrationTest.java` | Implemented and verified |
| API & Worker Token Digest | `SHA-256` + `MessageDigest.isEqual` | `ApiTokenService.java`, `GridSessionTokenService.java` | `ApiTokenSecurityIntegrationTest.java` | Implemented and verified |
| Git Credential Encryption | `AES/GCM/NoPadding` (12B IV, 128-bit tag) | `GitCredentialEncryptionService.java` | `GitCredentialEncryptionServiceTest.java` | Implemented and verified |
| DLQ Payload Encryption | `AES/GCM/NoPadding` + plaintext `SHA-256` + DB triggers | `DlqEvidenceService.java` | `Phase04DlqSecurityHardeningIntegrationTest.java` | Implemented and verified (DB triggers provide write-protection, not cryptographic integrity) |
| Log4j2 Secret Masking | None configured | `log4j2-spring.xml` | — | Not implemented (`F7-05`) |

Base64 in Nginx `/rabbitmq/` is encoding, **not** encryption.
