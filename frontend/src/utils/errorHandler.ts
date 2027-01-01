/**
 * Centralized UI error resolver and logger.
 *
 * Ensures raw technical/server/stack-trace error messages are never exposed
 * directly in the frontend UI, while always logging the original error
 * alongside the exact user-facing message for searchability and tracing.
 */

interface ErrorLike {
  message?: unknown;
  name?: unknown;
  status?: unknown;
  code?: unknown;
  apiError?: {
    message?: unknown;
    errorCode?: unknown;
    errors?: Record<string, string>;
    validationErrors?: Record<string, string>;
  };
}

const RAW_TECHNICAL_PATTERNS: RegExp[] = [
  /<!doctype/i,
  /<html[\s>]/i,
  /<head[\s>]/i,
  /<body[\s>]/i,
  /request failed with status/i,
  /\b(500|502|503|504)\s+(internal server error|bad gateway|service unavailable|gateway timeout)/i,
  /\bfailed to fetch\b/i,
  /\bnetworkerror\b/i,
  /\bload failed\b/i,
  /\bnetwork request failed\b/i,
  /\b(econnrefused|enotfound|etimedout|econnreset|err_network|socket hang up)\b/i,
  /\b(typeerror|referenceerror|syntaxerror|rangeerror):/i,
  /cannot read propert/i,
  /cannot set propert/i,
  /is not a function/i,
  /is not defined/i,
  /undefined is not/i,
  /null is not/i,
  /\bjson\.parse\b/i,
  /unexpected token/i,
  /unexpected end of json/i,
  /\b(java|javax|jakarta)\.[a-z0-9_.]+/i,
  /\borg\.(springframework|hibernate|eclipse\.jgit|postgresql)\./i,
  /\b(sqlexception|sqlstate|jdbc|nullpointerexception|illegalargumentexception|illegalstateexception|dataintegrityviolation|constraintviolation)\b/i,
  /could not execute statement/i,
  /nested exception is/i,
  /\n\s*at\s+[a-zA-Z0-9_.$<>]+\s*\(/,
];

function extractRawDetails(error: unknown): {
  rawMessage: string;
  status?: number;
  errorCode?: string;
  name?: string;
} {
  if (typeof error === 'string') {
    return { rawMessage: error.trim() };
  }
  if (!error || typeof error !== 'object') {
    return { rawMessage: '' };
  }

  const err = error as ErrorLike;
  const status = typeof err.status === 'number' ? err.status : undefined;
  const errorCode =
    typeof err.apiError?.errorCode === 'string' ? err.apiError.errorCode : undefined;
  const name = typeof err.name === 'string' ? err.name : undefined;

  let rawMessage = '';
  if (typeof err.apiError?.message === 'string' && err.apiError.message.trim()) {
    const fieldMap = err.apiError.errors || err.apiError.validationErrors;
    if (fieldMap && typeof fieldMap === 'object' && Object.keys(fieldMap).length > 0) {
      const details = Object.entries(fieldMap)
        .map(([field, msg]) => `${field}: ${msg}`)
        .join('; ');
      rawMessage = `${err.apiError.message.trim()}: ${details}`;
    } else {
      rawMessage = err.apiError.message.trim();
    }
  } else if (typeof err.message === 'string' && err.message.trim()) {
    rawMessage = err.message.trim();
  }

  return { rawMessage, status, errorCode, name };
}

export function isRawTechnicalMessage(message: string): boolean {
  if (!message || !message.trim()) return true;
  if (message.length > 220) return true;
  return RAW_TECHNICAL_PATTERNS.some((pattern) => pattern.test(message));
}

function selectUserMessage(
  rawMessage: string,
  fallbackMessage: string,
  status?: number,
  name?: string,
  context?: string,
): string {
  const lower = rawMessage.toLowerCase();

  // Network connectivity failures
  if (
    lower.includes('failed to fetch') ||
    lower.includes('networkerror') ||
    lower.includes('load failed') ||
    lower.includes('network request failed') ||
    lower.includes('econnrefused') ||
    lower.includes('err_network')
  ) {
    return 'Unable to reach the server. Please check your connection and try again.';
  }

  // Timeouts / Aborts
  if (name === 'AbortError' || lower.includes('timed out') || lower.includes('timeout')) {
    return 'The request timed out. Please try again.';
  }

  // HTTP status-specific handling
  if (status === 401) {
    if (context === 'LoginPage.login') {
      if (
        rawMessage &&
        !isRawTechnicalMessage(rawMessage) &&
        lower !== 'unauthorized' &&
        lower !== 'authentication failed'
      ) {
        return rawMessage;
      }
      return 'Incorrect email or password. Please try again.';
    }
    return 'Your session has expired. Please sign in again.';
  }
  if (status === 403) {
    if (
      rawMessage &&
      !isRawTechnicalMessage(rawMessage) &&
      lower !== 'forbidden' &&
      lower !== 'access denied'
    ) {
      return rawMessage;
    }
    return 'You do not have permission to perform this action.';
  }
  if (status === 413) {
    return 'The uploaded file is too large. Please choose a smaller file.';
  }
  if (status === 429) {
    return 'Too many requests right now. Please wait a moment and try again.';
  }
  if (status !== undefined && status >= 500) {
    return fallbackMessage;
  }

  // Filter out raw technical messages, HTML error pages, stack traces, etc.
  if (!rawMessage || isRawTechnicalMessage(rawMessage)) {
    return fallbackMessage;
  }

  return rawMessage;
}

/**
 * Resolves an unknown thrown error into a meaningful, user-safe message
 * and logs both the user-facing message and the original error details
 * so any UI error can be traced in logs by searching the displayed message.
 */
export function getUserFriendlyError(
  error: unknown,
  fallbackMessage: string,
  context?: string,
): string {
  const { rawMessage, status, errorCode, name } = extractRawDetails(error);
  const userMessage = selectUserMessage(rawMessage, fallbackMessage, status, name, context);

  console.error(`[UI Error] ${userMessage}`, {
    userMessage,
    originalMessage: rawMessage || (error instanceof Error ? error.message : String(error)),
    ...(status !== undefined ? { status } : {}),
    ...(errorCode ? { errorCode } : {}),
    ...(context ? { context } : {}),
    error,
  });

  return userMessage;
}

/**
 * Logs a static/custom user-facing error message alongside an underlying raw error
 * when a component already constructs a custom user message.
 */
export function logUserError(
  userMessage: string,
  error: unknown,
  context?: string,
): string {
  const { rawMessage, status, errorCode } = extractRawDetails(error);
  console.error(`[UI Error] ${userMessage}`, {
    userMessage,
    originalMessage: rawMessage || (error instanceof Error ? error.message : String(error)),
    ...(status !== undefined ? { status } : {}),
    ...(errorCode ? { errorCode } : {}),
    ...(context ? { context } : {}),
    error,
  });
  return userMessage;
}
