export interface FormattedError {
  friendlyMessage: string;
  rawError: string;
  isTlsError: boolean;
}

const SECRET_REGEX = /(oat_pa_|oap_|oas_|owk_|Bearer\s+)[A-Za-z0-9._-]+/gi;

export function redactSecrets(input: string): string {
  return input.replace(SECRET_REGEX, '$1[REDACTED]');
}

export function extractRawError(err: unknown): string {
  const raw = err instanceof Error ? err.message : typeof err === 'string' ? err : 'Unknown error';
  return redactSecrets(raw.trim() || 'Unknown error');
}

export function formatUserFriendlyError(err: unknown, action: string): FormattedError {
  const rawError = extractRawError(err);
  const lower = rawError.toLowerCase();

  const isTlsError =
    lower.includes('pkix path building failed') ||
    lower.includes('suncertpathbuilderexception') ||
    lower.includes('certificate_unknown') ||
    lower.includes('unable to find valid certification path') ||
    lower.includes('sslhandshakeexception') ||
    lower.includes('self-signed certificate');

  if (isTlsError) {
    return {
      friendlyMessage:
        'This server uses an internal or self-signed HTTPS certificate that is not trusted by your computer yet. Please check "Trust self-signed TLS certificates" below and try again.',
      rawError,
      isTlsError: true,
    };
  }

  if (
    lower.includes('connection refused') ||
    lower.includes('unknownhostexception') ||
    lower.includes('connectexception') ||
    lower.includes('enotfound') ||
    lower.includes('econnrefused') ||
    lower.includes('aggregateerror') ||
    lower.includes('timed out') ||
    lower.includes('network')
  ) {
    return {
      friendlyMessage:
        'Could not reach the OpenAutomate server. Please check your internet or VPN connection and verify the Server URL (default: https://egov-oam.pune.cdac.in).',
      rawError,
      isTlsError: false,
    };
  }

  if (
    lower.includes('invalid or expired') ||
    lower.includes('already redeemed') ||
    lower.includes('invalid pairing') ||
    lower.includes('token expired') ||
    lower.includes('http 401') ||
    lower.includes('http 404') ||
    lower.includes('401') ||
    lower.includes('404')
  ) {
    return {
      friendlyMessage:
        'This pairing token is invalid, expired, or has already been used. Open OpenAutomate → Developer Settings → Local Agents → Add Local Agent, generate a fresh token, and try again.',
      rawError,
      isTlsError: false,
    };
  }

  if (lower.includes('already running') || lower.includes('agent.lock')) {
    return {
      friendlyMessage:
        'Another Local Agent instance is already running on this computer. Close or stop the other instance first.',
      rawError,
      isTlsError: false,
    };
  }

  if (
    lower.includes('credential') ||
    lower.includes('keychain') ||
    lower.includes('secret service')
  ) {
    return {
      friendlyMessage:
        'Could not access your computer’s secure credential store. Open Diagnostics or send an error report to your OpenAutomate admin.',
      rawError,
      isTlsError: false,
    };
  }

  return {
    friendlyMessage: `Could not complete ${action}. Please try again or send this error report to your OpenAutomate admin.`,
    rawError,
    isTlsError: false,
  };
}
