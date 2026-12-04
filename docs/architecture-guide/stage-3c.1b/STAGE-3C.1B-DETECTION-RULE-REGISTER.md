# Stage 3C.1B Detection Rule Register

**Stage:** 3C.1B — Final Credential Detection Coverage & Security Audit Closure

| Rule ID | Category | Scope / Target | Classification Policy |
| --- | --- | --- | --- |
| `INFRA_PRIVATE_IP` | Private IPv4 & Loopback | `10/8`, `172.16/12`, `192.168/16`, `169.254/16`, `127.0.0.1` | `false_positive` for `trace-viewer/` or documented loopback/mock; otherwise `genuine` |
| `INFRA_INTERNAL_DOMAIN` | Internal Hostnames & Domains | `*.internal`, `*.corp`, `*.local`, internal domain suffixes | `false_positive` for minified JS props (`s.internal`), example `.local`, or `trace-viewer/`; otherwise `genuine` |
| `CRED_PROVIDER_TOKEN` | Provider & Platform Tokens | `oat_*`, `owk_*`, `ghp_*`, `gho_*`, `glpat-*`, `AKIA*`, `xox*-*`, `sk-*` | `genuine` (outside `trace-viewer/`) |
| `CRED_BEARER_LITERAL` | Bearer Authorization Literals | `Bearer <token>` (`>=16` chars) | `placeholder`/`env_var` if templated; otherwise `genuine` |
| `CRED_DB_CONN_STRING` | Database Connection Strings | `jdbc:postgresql://`, `jdbc:mysql://`, `postgresql://`, `mysql://`, `mongodb(+srv)://`, `redis(s)://` with `:password@` | `placeholder`/`env_var` if templated; otherwise `genuine` |
| `CRED_GENERIC_PASSWORD` | Generic Password Assignments | `password`, `passwd`, `db_password`, `database_password`, `spring.datasource.password` assignments | `genuine` (`>=8` chars), `unresolved` (`4-7` chars), or `placeholder`/`env_var`/`false_positive` |
| `CRED_API_KEY_SECRET` | API Keys & Client Secrets | `api_key`, `apikey`, `client_secret`, `clientSecret`, `secret_key`, `access_key`, `private_token`, `service_token` | `genuine` (`>=8` chars), `unresolved` (`4-7` chars), or `placeholder`/`env_var`/`false_positive` |
| `CRED_OAUTH_TOKEN` | OAuth & Session Token Assignments | `access_token`, `refresh_token`, `oauth_token`, `client_credentials` | `genuine` (`>=8` chars), `unresolved` (`4-7` chars), or `placeholder`/`env_var`/`false_positive` |
| `CRED_PEM_PRIVATE_KEY` | PEM Private Keys | `BEGIN (RSA|EC|OPENSSH|DSA|ENCRYPTED)? PRIVATE KEY` | `genuine` (excludes `BEGIN CERTIFICATE` / `BEGIN PUBLIC KEY`) |
| `ARTIFACT_SOURCE_MAP` | Source Map References | `.map` files, `sourceMappingURL=`, `"sourcesContent":` | `genuine` in app bundles; `false_positive` for pre-bundled `trace-viewer/` comment without `.map` |
