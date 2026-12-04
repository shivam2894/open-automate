import type { SourceReference } from './types';

export const STAGE_0_BASELINE_SHA = '23d14c8727fa0b3611dfa4efe021241befb4f086';

const DEFAULT_REPO_BLOB_URL = 'https://github.com/shivam2894/open-automate/blob';

const SAFE_SHA_REGEX = /^[0-9a-f]{7,40}$/i;

function isSafeRelativeRepoPath(rawPath: string): string | null {
  if (!rawPath || typeof rawPath !== 'string') return null;
  const trimmed = rawPath.trim();
  if (
    !trimmed ||
    trimmed.startsWith('/') ||
    trimmed.includes('\\') ||
    trimmed.includes('..') ||
    trimmed.includes('?') ||
    trimmed.includes('#') ||
    /%2e|%2f|%5c/i.test(trimmed) ||
    /\s/.test(trimmed)
  ) {
    return null;
  }
  return trimmed;
}

/**
 * Returns the configured canonical GitHub blob base URL without trailing slashes.
 * Validates scheme (http/https) and strips invalid query/hash fragments.
 */
export function getRepoBlobBaseUrl(): string | null {
  const configured = import.meta.env.VITE_REPO_BLOB_URL;
  const raw =
    typeof configured === 'string' && configured.trim().length > 0
      ? configured.trim()
      : DEFAULT_REPO_BLOB_URL;

  try {
    const parsed = new URL(raw);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      return null;
    }
    if (parsed.search || parsed.hash) {
      return null;
    }
    return parsed.toString().replace(/\/+$/, '');
  } catch {
    return null;
  }
}

/**
 * Builds a pinned GitHub source URL for a repository-relative SourceReference.
 * Returns null if the path, SHA, or configured base URL is invalid.
 */
export function buildGitHubSourceUrl(ref: SourceReference): string | null {
  const normalizedPath = isSafeRelativeRepoPath(ref.path);
  if (!normalizedPath) {
    return null;
  }
  const sha = ref.commitSha.trim();
  if (!SAFE_SHA_REGEX.test(sha)) {
    return null;
  }
  const baseUrl = getRepoBlobBaseUrl();
  if (!baseUrl) {
    return null;
  }

  const encodedPath = normalizedPath
    .split('/')
    .map((segment) => encodeURIComponent(segment))
    .join('/');
  const base = `${baseUrl}/${encodeURIComponent(sha)}/${encodedPath}`;

  if (
    ref.lineRange &&
    Number.isInteger(ref.lineRange.start) &&
    Number.isInteger(ref.lineRange.end) &&
    ref.lineRange.start > 0 &&
    ref.lineRange.end >= ref.lineRange.start
  ) {
    return `${base}#L${ref.lineRange.start}-L${ref.lineRange.end}`;
  }
  return base;
}

/**
 * Builds a VS Code deep-link ONLY in explicit local development when VITE_LOCAL_WORKSPACE_ROOT is set.
 * Never emits local machine filesystem paths in production builds.
 */
export function buildDevVsCodeUrl(ref: SourceReference): string | null {
  if (!import.meta.env.DEV) {
    return null;
  }
  const workspaceRoot = import.meta.env.VITE_LOCAL_WORKSPACE_ROOT;
  if (typeof workspaceRoot !== 'string' || workspaceRoot.trim().length === 0) {
    return null;
  }
  const normalizedPath = isSafeRelativeRepoPath(ref.path);
  if (!normalizedPath) {
    return null;
  }
  const root = workspaceRoot.trim().replace(/\/+$/, '');
  const lineSuffix =
    ref.lineRange && Number.isInteger(ref.lineRange.start) && ref.lineRange.start > 0
      ? `:${ref.lineRange.start}`
      : '';
  return `vscode://file/${root}/${normalizedPath}${lineSuffix}`;
}

export function formatSourceLocation(ref: SourceReference): string {
  if (
    ref.lineRange &&
    Number.isInteger(ref.lineRange.start) &&
    ref.lineRange.start > 0
  ) {
    return Number.isInteger(ref.lineRange.end) && ref.lineRange.end > ref.lineRange.start
      ? `${ref.path}#L${ref.lineRange.start}-${ref.lineRange.end}`
      : `${ref.path}#L${ref.lineRange.start}`;
  }
  return ref.path;
}
