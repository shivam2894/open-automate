import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const FRONTEND_DIR = path.resolve(import.meta.dirname, '..');
const DEFAULT_DIST_DIR = path.join(FRONTEND_DIR, 'dist');

export const TEXT_EXTENSIONS = new Set([
  '.js',
  '.mjs',
  '.css',
  '.html',
  '.json',
  '.svg',
  '.xml',
  '.txt',
  '.webmanifest',
  '.map',
]);

export const BINARY_EXTENSIONS = new Set([
  '.png',
  '.ico',
  '.jpg',
  '.jpeg',
  '.webp',
  '.gif',
  '.ttf',
  '.woff',
  '.woff2',
  '.eot',
]);

export function walkDir(dir, baseDir = dir) {
  const results = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const fullPath = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...walkDir(fullPath, baseDir));
    } else if (entry.isFile()) {
      const stat = fs.statSync(fullPath);
      const relPath = path.relative(baseDir, fullPath).replace(/\\/g, '/');
      const ext = path.extname(entry.name).toLowerCase();
      results.push({
        relPath,
        fullPath,
        ext,
        sizeBytes: stat.size,
        isSourceMap: ext === '.map',
        isText: TEXT_EXTENSIONS.has(ext),
        isBinary: BINARY_EXTENSIONS.has(ext),
      });
    }
  }
  return results.sort((a, b) => a.relPath.localeCompare(b.relPath));
}

export function classifyPlaceholderOrEnv(rawValue) {
  const val = String(rawValue ?? '').trim();
  if (!val) return { kind: 'false_positive', reason: 'Empty value' };
  if (/^\$\{[A-Za-z0-9_.-]+\}$/.test(val) || /^\$[A-Z][A-Z0-9_]{1,}$/.test(val)) {
    return { kind: 'env_var', reason: 'Environment variable reference' };
  }
  if (/^<[^<>]{1,64}>$/.test(val)) {
    return { kind: 'placeholder', reason: 'Angle-bracket placeholder' };
  }
  if (
    /^(?:YOUR_[A-Z0-9_]+|CHANGE_?ME|REPLACE_?ME|PLACEHOLDER(?:_[A-Z0-9_]+)?|EXAMPLE(?:_[A-Z0-9_]+)?|DUMMY(?:_[A-Z0-9_]+)?|[*•]+)$/i.test(
      val
    ) ||
    /^(?:example|placeholder|changeme|replace_me|your-)/i.test(val)
  ) {
    return { kind: 'placeholder', reason: 'Recognized placeholder literal' };
  }
  // UI labels or multi-word natural-language sentences (contain spaces)
  if (/\s/.test(val)) {
    return { kind: 'false_positive', reason: 'UI label or prose phrase containing spaces' };
  }
  // Common harmless non-secret UI/form strings
  if (/^(?:password|passwd|text|hidden|required|invalid|true|false|null|undefined)$/i.test(val)) {
    return { kind: 'false_positive', reason: 'Non-secret UI/boolean/keyword value' };
  }
  return null;
}

function getLineNumber(content, index) {
  let line = 1;
  for (let i = 0; i < index; i++) {
    if (content.charCodeAt(i) === 10) line += 1;
  }
  return line;
}

export function scanTextContent(fileRelPath, content) {
  const isTraceViewer = fileRelPath.startsWith('trace-viewer/');
  const isJsFile = /\.(?:js|mjs)$/i.test(fileRelPath);
  const matches = [];

  const rules = [
    {
      ruleId: 'INFRA_PRIVATE_IP',
      category: 'Private IPv4 & Loopback',
      re: /\b(?:10\.\d{1,3}\.\d{1,3}\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|169\.254\.\d{1,3}\.\d{1,3}|127\.0\.0\.1)\b/g,
      classify: (m, ctx) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        if (/127\.0\.0\.1/.test(m[0]) && /localhost|127\.0\.0\.1/.test(ctx)) {
          return { kind: 'false_positive', reason: 'Standard loopback reference in client bundle' };
        }
        if (/192\.168\.|10\.0\.0\./.test(m[0]) && /placeholder|example|mock/i.test(ctx)) {
          return { kind: 'false_positive', reason: 'Mock/placeholder IP example' };
        }
        return { kind: 'genuine', reason: 'Private IPv4 address in app bundle' };
      },
    },
    {
      ruleId: 'INFRA_INTERNAL_DOMAIN',
      category: 'Internal Hostnames & Domains',
      re: /\b[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:internal|corp|local)\b|[a-z0-9.-]*cdac\.in/gi,
      classify: (m) => {
        if (/^(?:[a-zA-Z_$]{1,4}|this)\.(?:internal|local|corp)$/.test(m[0])) {
          return { kind: 'false_positive', reason: 'Minified JS object property access' };
        }
        if (m[0].endsWith('.local') && /localhost|test\.local|example\.local|openautomate\.local/i.test(m[0])) {
          return { kind: 'false_positive', reason: 'Example/local placeholder domain' };
        }
        if (/^docker-compose\.local$/i.test(m[0])) {
          return { kind: 'false_positive', reason: 'Compose filename prefix (docker-compose.local-verify.yml)' };
        }
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        return { kind: 'genuine', reason: 'Internal hostname or domain in app bundle' };
      },
    },
    {
      ruleId: 'CRED_PROVIDER_TOKEN',
      category: 'Provider & Platform Tokens',
      re: /\b(?:oat_|owk_|ghp_|gho_|glpat-)[A-Za-z0-9_-]{12,}\b|\bAKIA[0-9A-Z]{16}\b|\bxox[baprs]-[A-Za-z0-9-]{10,}\b|\bsk-[A-Za-z0-9]{20,}\b/g,
      classify: () => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        return { kind: 'genuine', reason: 'High-confidence provider/platform token signature' };
      },
    },
    {
      ruleId: 'CRED_BEARER_LITERAL',
      category: 'Bearer Authorization Literals',
      re: /Bearer\s+([A-Za-z0-9._${}-]{16,})/g,
      classify: (m) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const ph = classifyPlaceholderOrEnv(m[1]);
        if (ph) return ph;
        return { kind: 'genuine', reason: 'Literal Bearer token embedded in bundle' };
      },
    },
    {
      ruleId: 'CRED_DB_CONN_STRING',
      category: 'Database Connection Strings',
      re: /(?:jdbc:(?:postgresql|mysql):\/\/|postgres(?:ql)?:\/\/|mysql:\/\/|mongodb(?:\+srv)?:\/\/|rediss?:\/\/)[^:\s"'`]+:([^@\s"'`]{3,})@[^\s"'`]+/gi,
      classify: (m) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const ph = classifyPlaceholderOrEnv(m[1]);
        if (ph) return ph;
        return { kind: 'genuine', reason: 'Database connection string with embedded credentials' };
      },
    },
    {
      ruleId: 'CRED_GENERIC_PASSWORD',
      category: 'Generic Password Assignments',
      re: /(?:spring\.datasource\.password|database_password|db_password|passwd|password)["']?\s*[:=]\s*(?:"([^"\\]{1,128})"|'([^'\\]{1,128})'|([^\s,;'"`}\]]{1,128}))/gi,
      classify: (m, _ctx, isJsFile) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const isQuoted = m[1] !== undefined || m[2] !== undefined;
        const val = m[1] ?? m[2] ?? m[3] ?? '';
        // In JS bundles, unquoted values like !!x, async()=>{}, p.password, he.temporaryPassword are JS expressions
        if (isJsFile && !isQuoted && (/^[!({[]|^async\b|=>|\./.test(val) || /\)$/.test(val))) {
          return { kind: 'false_positive', reason: 'Minified JS expression value (not a literal)' };
        }
        const ph = classifyPlaceholderOrEnv(val);
        if (ph) return ph;
        if (val.length >= 8) {
          return { kind: 'genuine', reason: 'Hardcoded password assignment literal' };
        }
        if (val.length >= 4) {
          return { kind: 'unresolved', reason: 'Ambiguous short password-like literal (4-7 chars)' };
        }
        return { kind: 'false_positive', reason: 'Trivial short/empty token' };
      },
    },
    {
      ruleId: 'CRED_API_KEY_SECRET',
      category: 'API Keys & Client Secrets',
      re: /(?:client_secret|clientSecret|secret_key|api_key|apikey|access_key|private_token|service_token)["']?\s*[:=]\s*(?:"([^"\\]{1,128})"|'([^'\\]{1,128})'|([^\s,;'"`}\]]{1,128}))/gi,
      classify: (m, _ctx, isJsFile) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const isQuoted = m[1] !== undefined || m[2] !== undefined;
        const val = m[1] ?? m[2] ?? m[3] ?? '';
        if (isJsFile && !isQuoted && (/^[!({[]|^async\b|=>|\./.test(val) || /\)$/.test(val))) {
          return { kind: 'false_positive', reason: 'Minified JS expression value (not a literal)' };
        }
        const ph = classifyPlaceholderOrEnv(val);
        if (ph) return ph;
        if (val.length >= 8) {
          return { kind: 'genuine', reason: 'Hardcoded API key or client secret literal' };
        }
        if (val.length >= 4) {
          return { kind: 'unresolved', reason: 'Ambiguous short key/secret literal (4-7 chars)' };
        }
        return { kind: 'false_positive', reason: 'Trivial short/empty token' };
      },
    },
    {
      ruleId: 'CRED_OAUTH_TOKEN',
      category: 'OAuth & Session Token Assignments',
      re: /(?:access_token|refresh_token|oauth_token|client_credentials)["']?\s*[:=]\s*(?:"([^"\\]{1,128})"|'([^'\\]{1,128})')/gi,
      classify: (m) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const val = m[1] ?? m[2] ?? '';
        const ph = classifyPlaceholderOrEnv(val);
        if (ph) return ph;
        if (val.length >= 8) {
          return { kind: 'genuine', reason: 'Hardcoded OAuth/session token assignment literal' };
        }
        if (val.length >= 4) {
          return { kind: 'unresolved', reason: 'Ambiguous short OAuth/session literal (4-7 chars)' };
        }
        return { kind: 'false_positive', reason: 'Trivial short/empty token' };
      },
    },
    {
      ruleId: 'CRED_BASE64_EMBEDDED',
      category: 'Base64-Encoded Credentials',
      re: /(?:Basic\s+([A-Za-z0-9+/]{12,}={0,2})|["']([A-Za-z0-9+/]{16,}={0,2})["'])/g,
      classify: (m, ctx) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        if (/data:(?:image|font|application)\/|sourceMappingURL/i.test(ctx)) {
          return { kind: 'false_positive', reason: 'Non-credential data URI or source map reference' };
        }
        const b64 = m[1] ?? m[2] ?? '';
        const ph = classifyPlaceholderOrEnv(b64);
        if (ph) return ph;
        // Must be valid Base64 whose length is divisible by 4 (or padded) and decodes to printable ASCII
        if (b64.length % 4 !== 0) {
          return { kind: 'false_positive', reason: 'Non-Base64 token length' };
        }
        let decoded = '';
        try {
          decoded = Buffer.from(b64, 'base64').toString('utf8');
        } catch {
          return { kind: 'false_positive', reason: 'Invalid Base64 sequence' };
        }
        if (!/^[\x20-\x7e]{6,}$/.test(decoded)) {
          return { kind: 'false_positive', reason: 'Decoded bytes are not printable ASCII' };
        }
        if (
          /^[A-Za-z0-9._@-]{2,64}:[^\s]{4,128}$/.test(decoded) &&
          !/^(?:https?|urn|mailto|data|file|blob|wss?|chrome|moz):/i.test(decoded)
        ) {
          return { kind: 'genuine', reason: 'Base64-encoded user:password credential literal' };
        }
        if (/(?:password|passwd|secret|client_secret|access_token|refresh_token)["']?\s*:/i.test(decoded)) {
          return { kind: 'genuine', reason: 'Base64-encoded credential JSON/object payload' };
        }
        return { kind: 'false_positive', reason: 'Printable Base64 string without credential structure' };
      },
    },
    {
      ruleId: 'CRED_VAR_ASSIGNMENT',
      category: 'Credential Variable Assignments',
      re: /\b[A-Za-z0-9_]*(?:CREDS|CREDENTIALS|ADMIN_PASS(?:WORD)?|AUTH_SECRET|BASIC_AUTH)\b["']?\s*[:=]\s*(?:"([^"\\]{6,128})"|'([^'\\]{6,128})')/gi,
      classify: (m) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const val = m[1] ?? m[2] ?? '';
        if (/^(?:include|same-origin|omit|true|false|null|undefined)$/i.test(val)) {
          return { kind: 'false_positive', reason: 'Standard Fetch/DOM credentials mode value' };
        }
        const ph = classifyPlaceholderOrEnv(val);
        if (ph) return ph;
        if (val.length >= 8) {
          return { kind: 'genuine', reason: 'Hardcoded credential variable assignment literal' };
        }
        return { kind: 'unresolved', reason: 'Ambiguous short credential variable assignment (6-7 chars)' };
      },
    },
    {
      ruleId: 'CRED_STORAGE_OR_AUTH_SINK',
      category: 'Browser Storage & Cookie Credential Sinks',
      re: /(?:(?:localStorage|sessionStorage)\.setItem\(\s*["'][^"']*(?:cred|pass|secret|token|auth)[^"']*["']\s*,\s*(?:"([^"\\]{6,128})"|'([^'\\]{6,128})')\)|document\.cookie\s*=\s*(?:"[^"']*(?:cred|pass|secret|token|auth)=([^;"'\s]{6,128})[^"]*"|'[^']*(?:cred|pass|secret|token|auth)=([^;'\s]{6,128})[^']*'))/gi,
      classify: (m) => {
        if (isTraceViewer) {
          return { kind: 'false_positive', reason: 'Bundled Playwright trace-viewer third-party asset' };
        }
        const val = m[1] ?? m[2] ?? m[3] ?? m[4] ?? '';
        const ph = classifyPlaceholderOrEnv(val);
        if (ph) return ph;
        if (/^(?:Basic|Bearer|Digest|Lax|Strict|None)$/i.test(val)) {
          return { kind: 'false_positive', reason: 'Auth scheme or cookie attribute name, not a secret' };
        }
        return { kind: 'genuine', reason: 'Literal credential written to browser storage or cookie' };
      },
    },
    {
      ruleId: 'CRED_PEM_PRIVATE_KEY',
      category: 'PEM Private Keys',
      re: /-----BEGIN (?:RSA |EC |OPENSSH |DSA |ENCRYPTED )?PRIVATE KEY-----/g,
      classify: () => ({ kind: 'genuine', reason: 'PEM private key header detected' }),
    },
    {
      ruleId: 'ARTIFACT_SOURCE_MAP',
      category: 'Source Map References',
      re: /sourceMappingURL=[^\s"']+|"sourcesContent"\s*:/g,
      classify: (m) => {
        if (isTraceViewer && /sourceMappingURL=/.test(m[0])) {
          return { kind: 'false_positive', reason: 'Pre-bundled Playwright trace-viewer comment without shipped .map file' };
        }
        return { kind: 'genuine', reason: 'Source map artifact or reference in app bundle' };
      },
    },
  ];

  for (const rule of rules) {
    rule.re.lastIndex = 0;
    let m;
    while ((m = rule.re.exec(content)) !== null) {
      const start = Math.max(0, m.index - 40);
      const end = Math.min(content.length, m.index + m[0].length + 40);
      const ctx = content.slice(start, end);
      const res = rule.classify(m, ctx, isJsFile);
      matches.push({
        file: fileRelPath,
        line: getLineNumber(content, m.index),
        ruleId: rule.ruleId,
        category: rule.category,
        classification: res.kind,
        reason: res.reason,
        redacted: '<REDACTED>',
      });
    }
  }

  return matches;
}

export function auditProductionDist(distDir = DEFAULT_DIST_DIR) {
  if (!fs.existsSync(distDir)) {
    throw new Error(`Production dist directory not found: ${distDir}`);
  }

  const inventory = walkDir(distDir);
  const totalBytes = inventory.reduce((sum, f) => sum + f.sizeBytes, 0);
  const sourceMaps = inventory.filter((f) => f.isSourceMap);
  const textFiles = inventory.filter((f) => f.isText);
  const binaryFiles = inventory.filter((f) => f.isBinary);

  const summary = {};
  const allFindings = [];

  for (const file of textFiles) {
    const content = fs.readFileSync(file.fullPath, 'utf8');
    const fileMatches = scanTextContent(file.relPath, content);
    for (const match of fileMatches) {
      if (!summary[match.category]) {
        summary[match.category] = {
          raw: 0,
          genuine: 0,
          falsePositives: 0,
          placeholders: 0,
          envVars: 0,
          unresolved: 0,
          details: [],
        };
      }
      const bucket = summary[match.category];
      bucket.raw += 1;
      if (match.classification === 'genuine') {
        bucket.genuine += 1;
        bucket.details.push(match);
        allFindings.push(match);
      } else if (match.classification === 'unresolved') {
        bucket.unresolved += 1;
        bucket.details.push(match);
        allFindings.push(match);
      } else if (match.classification === 'placeholder') {
        bucket.placeholders += 1;
      } else if (match.classification === 'env_var') {
        bucket.envVars += 1;
      } else {
        bucket.falsePositives += 1;
      }
    }
  }

  const guideChunk = textFiles.find((f) => /^assets\/ArchitectureGuidePage-.*\.js$/.test(f.relPath));
  const symbolicTokens = [
    'frontend-net',
    'execution-net',
    'datastore-net',
    'management-net',
    'control_plane_backend',
  ];
  const symbolicTopologyPresent = {};
  if (guideChunk) {
    const chunkContent = fs.readFileSync(guideChunk.fullPath, 'utf8');
    for (const tok of symbolicTokens) {
      symbolicTopologyPresent[tok] = chunkContent.includes(tok);
    }
  }

  const totalGenuineExposures =
    Object.values(summary).reduce((s, v) => s + v.genuine, 0) + sourceMaps.length;
  const totalUnresolved = Object.values(summary).reduce((s, v) => s + v.unresolved, 0);

  return {
    distDir: 'frontend/dist',
    totalFiles: inventory.length,
    totalBytes,
    textFilesCount: textFiles.length,
    binaryFilesCount: binaryFiles.length,
    sourceMapFilesCount: sourceMaps.length,
    symbolicTopologyPresent,
    summary,
    findings: allFindings,
    totalGenuineExposures,
    totalUnresolved,
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const report = auditProductionDist(DEFAULT_DIST_DIR);
  console.log(JSON.stringify(report, null, 2));
  if (report.totalGenuineExposures > 0 || report.totalUnresolved > 0) {
    process.exit(1);
  }
}
