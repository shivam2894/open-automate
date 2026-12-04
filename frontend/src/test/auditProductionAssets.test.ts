import { describe, it, expect } from 'vitest';
import { scanTextContent } from '../../scripts/audit-production-assets.mjs';

describe('Stage 3C.1B — Production Asset Credential & Security Scanner', () => {
  it('detects and redacts generic, DB, API key, OAuth, Bearer, connection string, provider, and PEM secrets', () => {
    const syntheticSecrets = [
      'password="SuperSecretValue123!"',
      'db_password=ProdDbPassword99',
      'spring.datasource.password=SpringSecret99',
      'api_key="live_api_key_99887766"',
      'clientSecret="oauth_client_secret_xyz123"',
      'access_token="eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.fake"',
      'refresh_token="refresh_token_secret_987654"',
      'Authorization: Bearer abcdefghijklmnopqrstuvwxyz123456',
      'jdbc:postgresql://dbhost:5432/app?user=admin&password=JdbcPassValue99',
      'postgresql://dbuser:PgSecretPass99@db.internal:5432/openautomate',
      'const pat = "oat_testtoken1234567890";',
      'const worker = "owk_workertoken1234567890";',
      'const gh = "ghp_githubtoken1234567890";',
      'const aws = "AKIA1234567890ABCDEF";',
      '-----BEGIN RSA PRIVATE KEY-----',
      '-----BEGIN EC PRIVATE KEY-----',
      '-----BEGIN OPENSSH PRIVATE KEY-----',
      '-----BEGIN DSA PRIVATE KEY-----',
      '-----BEGIN PRIVATE KEY-----',
    ];

    const joined = syntheticSecrets.join('\n');
    const results = scanTextContent('assets/test-bundle.js', joined);
    const genuine = results.filter((r) => r.classification === 'genuine');

    expect(genuine.length).toBeGreaterThanOrEqual(17);

    // Output-safety check: no raw secret value may appear in structured output
    const serialized = JSON.stringify(results);
    for (const secretFragment of [
      'SuperSecretValue123!',
      'ProdDbPassword99',
      'SpringSecret99',
      'live_api_key_99887766',
      'oauth_client_secret_xyz123',
      'refresh_token_secret_987654',
      'abcdefghijklmnopqrstuvwxyz123456',
      'PgSecretPass99',
      'oat_testtoken1234567890',
      'owk_workertoken1234567890',
      'ghp_githubtoken1234567890',
      'AKIA1234567890ABCDEF',
    ]) {
      expect(serialized).not.toContain(secretFragment);
    }

    for (const item of genuine) {
      expect(item.redacted).toBe('<REDACTED>');
      expect(item.file).toBe('assets/test-bundle.js');
      expect(item.ruleId).toBeTruthy();
    }
  });

  it('excludes placeholders, env-var refs, UI labels, public certs/keys, DB URLs without creds, and minified JS', () => {
    const safeInputs = [
      'password="${DB_PASSWORD}"',
      'api_key="${API_KEY}"',
      'client_secret="${CLIENT_SECRET}"',
      'api_key="YOUR_API_KEY"',
      'password="CHANGE_ME"',
      'secret_key="REPLACE_ME"',
      'password=""',
      'password="Enter your password"',
      'postgresql://localhost:5432/openautomate',
      'https://github.com/shivam2894/open-automate',
      '-----BEGIN CERTIFICATE-----',
      '-----BEGIN PUBLIC KEY-----',
      'const x = s.internal ? a.internal : i.internal;',
      'const topo = "frontend-net execution-net datastore-net management-net control_plane_backend";',
    ].join('\n');

    const results = scanTextContent('assets/safe-bundle.js', safeInputs);
    const genuineOrUnresolved = results.filter(
      (r) => r.classification === 'genuine' || r.classification === 'unresolved'
    );
    expect(genuineOrUnresolved).toEqual([]);
  });

  it('flags ambiguous short contextual literals as unresolved rather than suppressing them', () => {
    const results = scanTextContent('assets/ambiguous.js', 'password="ab12z"\napi_key="k9x2m"');
    const unresolved = results.filter((r) => r.classification === 'unresolved');
    expect(unresolved).toHaveLength(2);
    expect(JSON.stringify(unresolved)).not.toContain('ab12z');
    expect(JSON.stringify(unresolved)).not.toContain('k9x2m');
  });

  it('detects and redacts Base64-encoded credentials, credential variable assignments, and storage/cookie sinks', () => {
    const b64UserPass = Buffer.from('synthetic_user:SyntheticPass99!', 'utf8').toString('base64');
    const b64Json = Buffer.from('{"password":"SyntheticJsonPass99"}', 'utf8').toString('base64');
    const payload = [
      `const RABBITMQ_CREDS = "${b64UserPass}";`,
      `const header = "Basic ${b64UserPass}";`,
      `const encodedJson = '${b64Json}';`,
      `localStorage.setItem('rabbitmq.credentials', 'SyntheticStoredSecret99');`,
      `document.cookie = "auth_token=SyntheticCookieSecret99; path=/";`,
    ].join('\n');

    const results = scanTextContent('assets/console-bundle.js', payload);
    const genuine = results.filter((r) => r.classification === 'genuine');
    expect(genuine.length).toBeGreaterThanOrEqual(5);

    const ruleIds = new Set(genuine.map((r) => r.ruleId));
    expect(ruleIds.has('CRED_BASE64_EMBEDDED')).toBe(true);
    expect(ruleIds.has('CRED_VAR_ASSIGNMENT')).toBe(true);
    expect(ruleIds.has('CRED_STORAGE_OR_AUTH_SINK')).toBe(true);

    const serialized = JSON.stringify(results);
    expect(serialized).not.toContain(b64UserPass);
    expect(serialized).not.toContain(b64Json);
    expect(serialized).not.toContain('SyntheticStoredSecret99');
    expect(serialized).not.toContain('SyntheticCookieSecret99');
    for (const item of genuine) {
      expect(item.redacted).toBe('<REDACTED>');
    }
  });

  it('excludes Fetch credentials modes, auth scheme labels, and non-credential Base64 strings', () => {
    const benignB64 = Buffer.from('Hello OpenAutomate UI', 'utf8').toString('base64');
    const safeInputs = [
      `fetch('/api/v1/auth/me', { credentials: "include" });`,
      `fetch('/api/v1/auth/me', { credentials: "same-origin" });`,
      `localStorage.setItem('rabbitmq.auth-scheme', 'Basic');`,
      `const label = "${benignB64}";`,
      `const icon = "data:image/svg+xml;base64,${benignB64}";`,
    ].join('\n');

    const results = scanTextContent('assets/safe-fetch.js', safeInputs);
    const genuineOrUnresolved = results.filter(
      (r) => r.classification === 'genuine' || r.classification === 'unresolved'
    );
    expect(genuineOrUnresolved).toEqual([]);
  });
});
