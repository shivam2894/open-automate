# STAGE-8A — Spring Boot Precedence Audit

## Scope
Audit of Concern 4: Spring Boot property precedence verification against actual backend behavior (`prec-backend`).

## Findings
1. **Standard Spring Boot Relaxed Binding:**
   - JVM `-D` system properties > OS / Docker Compose environment variables (`SPRING_*`, `OPENAUTOMATE_*`) > profile-specific `application-{profile}.properties` (`dev`, `prod`, `test`) > `application.properties` > Java field defaults.
2. **Derived & Clamped Defaults (`OpenAutomateProperties`):**
   - `@ConfigurationProperties("openautomate")` derives `data-dir`, `default-workspace`, `artifacts-dir`, `logging.dir`, and `playwright-browsers-path` from `openautomate.base-dir` (`~/.openautomate`).
3. **Explicit `System.getenv()` Bypass & Fail-Closed Startup Checks:**
   - Some components (e.g., `DlqEvidenceService` checking `OPENAUTOMATE_DLQ_ENCRYPTION_KEY`, `OtlpTelemetryConfiguration` checking `OTEL_EXPORTER_OTLP_ENDPOINT`) read `System.getenv()` directly, which bypasses `application*.properties` and Spring relaxed binding.
   - `WebSocketOriginPolicy`, `TomcatTrustedProxyConfiguration`, and `DlqEvidenceService` enforce fail-closed startup validation in `prod`.

## Correction Applied
- Updated `prec-backend` in `configurationRelationships.ts` with `mechanismKind: 'property-precedence'` and explicit notes on `System.getenv()` direct reads and fail-closed startup checks.
