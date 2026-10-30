/**
 * OpenAutomate — Unified Clipboard Utility
 *
 * Provides a resilient clipboard copying mechanism that works across:
 * 1. Modern Secure Contexts (HTTPS & localhost) via `navigator.clipboard.writeText`.
 * 2. Legacy / Non-Secure HTTP Contexts (e.g. http://egov-oam.pune.cdac.in) via a temporary
 *    `<textarea>` element and `document.execCommand('copy')`.
 *
 * Operational & Security Invariants:
 * - Direct User Gesture: Must be triggered within an active user click event handler.
 * - Non-Destructive Selection: Preserves and restores the user's active focus element
 *   and DOM text selection range.
 * - Secret Safety: Never logs passwords, tokens, or sensitive values to console.
 * - Accurate Outcome: Returns a structured `ClipboardCopyResult` indicating success or failure.
 *
 * LIMITATION NOTICE:
 * In non-secure HTTP contexts, the legacy `document.execCommand('copy')` fallback is
 * browser-dependent and cannot guarantee clipboard access in every browser or headless
 * environment (e.g. if the browser strictly requires HTTPS for all clipboard mutations,
 * or if user activation is lost). In such cases, the utility returns `success: false`
 * and an informative error message so the UI can prompt the user to copy manually.
 */

export interface ClipboardCopyResult {
  success: boolean;
  method: 'clipboard-api' | 'exec-command' | 'none';
  error?: string;
}

/**
 * Copies text using the legacy document.execCommand('copy') fallback.
 * Restores user focus and DOM selection upon completion.
 */
function copyUsingExecCommand(text: string): ClipboardCopyResult {
  if (typeof document === 'undefined') {
    return {
      success: false,
      method: 'none',
      error: 'Document environment is not available',
    };
  }

  // Check if execCommand is supported
  if (typeof document.execCommand !== 'function') {
    return {
      success: false,
      method: 'none',
      error: 'Clipboard API is unavailable and document.execCommand is not supported in this environment.',
    };
  }

  // 1. Preserve active focus and selection
  const previouslyFocused = document.activeElement as HTMLElement | null;
  const selection = document.getSelection();
  const originalRange = selection && selection.rangeCount > 0 ? selection.getRangeAt(0) : null;

  // 2. Create off-screen, non-scrolling textarea
  const textarea = document.createElement('textarea');
  textarea.value = text;
  textarea.setAttribute('readonly', '');
  textarea.setAttribute('aria-hidden', 'true');
  textarea.tabIndex = -1;

  // Position off-screen without altering viewport scroll
  textarea.style.position = 'fixed';
  textarea.style.top = '0';
  textarea.style.left = '-9999px';
  textarea.style.width = '2em';
  textarea.style.height = '2em';
  textarea.style.padding = '0';
  textarea.style.border = 'none';
  textarea.style.outline = 'none';
  textarea.style.boxShadow = 'none';
  textarea.style.background = 'transparent';

  document.body.appendChild(textarea);

  let success = false;
  let errorMessage: string | undefined;

  try {
    textarea.focus();
    textarea.select();
    textarea.setSelectionRange(0, text.length);

    success = document.execCommand('copy');
    if (!success) {
      errorMessage = 'The browser rejected document.execCommand("copy"). Please select and copy manually.';
    }
  } catch (err: unknown) {
    success = false;
    errorMessage = err instanceof Error ? err.message : 'Clipboard copy exception occurred';
  } finally {
    // 3. Remove temporary textarea
    if (textarea.parentNode) {
      document.body.removeChild(textarea);
    }

    // 4. Restore original DOM text selection
    if (selection) {
      selection.removeAllRanges();
      if (originalRange) {
        try {
          selection.addRange(originalRange);
        } catch {
          // Ignore if original range became detached
        }
      }
    }

    // 5. Restore original active element focus
    if (previouslyFocused && typeof previouslyFocused.focus === 'function') {
      try {
        previouslyFocused.focus();
      } catch {
        // Ignore focus restoration failure
      }
    }
  }

  if (success) {
    return { success: true, method: 'exec-command' };
  } else {
    return {
      success: false,
      method: 'exec-command',
      error: errorMessage || 'Failed to copy text using fallback method.',
    };
  }
}

/**
 * Copies text to the system clipboard using the modern Clipboard API when available,
 * falling back to document.execCommand('copy') in non-secure HTTP environments.
 *
 * @param text The string to copy. Null, undefined, or empty values will return a failure result.
 * @returns Promise resolving to ClipboardCopyResult
 */
export async function copyToClipboard(text: string | null | undefined): Promise<ClipboardCopyResult> {
  // Reject empty or non-string inputs
  if (text === null || text === undefined || text === '') {
    return {
      success: false,
      method: 'none',
      error: 'No text provided to copy',
    };
  }

  // 1. Try modern navigator.clipboard if available (Requires Secure Context / HTTPS / localhost)
  if (
    typeof navigator !== 'undefined' &&
    navigator.clipboard &&
    typeof navigator.clipboard.writeText === 'function'
  ) {
    try {
      await navigator.clipboard.writeText(text);
      return {
        success: true,
        method: 'clipboard-api',
      };
    } catch {
      // Modern API rejected (e.g., document not focused, permission denied, or HTTP context).
      // Fall through to legacy execCommand fallback below.
    }
  }

  // 2. Fallback to document.execCommand('copy') (Initiated synchronously in current call stack)
  return copyUsingExecCommand(text);
}

/**
 * Simplified boolean helper for components that only need a binary success indicator.
 */
export async function copyText(text: string | null | undefined): Promise<boolean> {
  const result = await copyToClipboard(text);
  return result.success;
}

