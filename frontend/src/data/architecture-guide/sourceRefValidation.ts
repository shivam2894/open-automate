import type { SourceReference } from './types';

export interface SourceRefValidationError {
  path: string;
  symbol?: string;
  reason: string;
}

/**
 * Validates a SourceReference path and optional lineRange.
 * Distinguishes syntactic line-range validity from baseline file line-count bounds.
 * Does NOT claim symbol-level verification (symbol strings in historical metadata
 * may be descriptive labels rather than exact AST identifiers).
 */
export function validateSourceReferenceLineRange(
  ref: SourceReference,
  baselineLineCount?: number
): SourceRefValidationError | null {
  if (!ref || typeof ref.path !== 'string' || ref.path.trim().length === 0) {
    return { path: ref?.path ?? '', symbol: ref?.symbol, reason: 'SourceReference path is empty' };
  }
  const rawPath = ref.path;
  if (rawPath.includes('\0')) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path contains null byte: ${rawPath}`,
    };
  }
  if (rawPath.startsWith('\\\\') || rawPath.startsWith('//')) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path is a disallowed UNC or network path: ${rawPath}`,
    };
  }
  if (rawPath.startsWith('/')) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path is a disallowed absolute POSIX path: ${rawPath}`,
    };
  }
  if (/^[a-zA-Z]:/.test(rawPath)) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path is a disallowed Windows drive-letter path: ${rawPath}`,
    };
  }
  if (rawPath.includes('\\')) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path contains disallowed backslash: ${rawPath}`,
    };
  }
  const segments = rawPath.split('/');
  if (segments.includes('..')) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `SourceReference path contains disallowed traversal (..): ${rawPath}`,
    };
  }
  if (baselineLineCount !== undefined && (!Number.isInteger(baselineLineCount) || baselineLineCount < 1)) {
    return {
      path: rawPath,
      symbol: ref.symbol,
      reason: `Invalid baselineLineCount (${baselineLineCount}) for ${rawPath}: must be a positive integer`,
    };
  }
  if (ref.lineRange) {
    const { start, end } = ref.lineRange;
    if (!Number.isInteger(start) || start < 1) {
      return {
        path: rawPath,
        symbol: ref.symbol,
        reason: `Invalid lineRange.start (${start}) in ${rawPath}: must be an integer >= 1`,
      };
    }
    if (!Number.isInteger(end) || end < start) {
      return {
        path: rawPath,
        symbol: ref.symbol,
        reason: `Invalid lineRange.end (${end}) in ${rawPath}: must be >= start (${start})`,
      };
    }
    if (baselineLineCount !== undefined && end > baselineLineCount) {
      return {
        path: rawPath,
        symbol: ref.symbol,
        reason: `lineRange ${start}-${end} exceeds baseline file length (${baselineLineCount} lines) in ${rawPath}`,
      };
    }
  }
  return null;
}

export function validateSourceReferenceBatch(
  refs: readonly SourceReference[],
  getBaselineLineCount?: (path: string) => number | undefined
): SourceRefValidationError[] {
  const errors: SourceRefValidationError[] = [];
  for (const ref of refs) {
    const lineCount = getBaselineLineCount ? getBaselineLineCount(ref.path) : undefined;
    const err = validateSourceReferenceLineRange(ref, lineCount);
    if (err) errors.push(err);
  }
  return errors;
}
