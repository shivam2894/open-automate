import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { copyToClipboard, copyText } from '../utils/clipboard';

describe('Unified Clipboard Utility (clipboard.ts)', () => {
  const originalClipboard = navigator.clipboard;
  const originalExecCommand = document.execCommand;

  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    // Restore originals
    Object.defineProperty(navigator, 'clipboard', {
      value: originalClipboard,
      writable: true,
      configurable: true,
    });
    document.execCommand = originalExecCommand;
  });

  describe('Input Validation & Empty Values', () => {
    it('returns failure result when input is null', async () => {
      const res = await copyToClipboard(null);
      expect(res.success).toBe(false);
      expect(res.method).toBe('none');
      expect(res.error).toBe('No text provided to copy');
    });

    it('returns failure result when input is undefined', async () => {
      const res = await copyToClipboard(undefined);
      expect(res.success).toBe(false);
      expect(res.method).toBe('none');
      expect(res.error).toBe('No text provided to copy');
    });

    it('returns failure result when input is empty string', async () => {
      const res = await copyToClipboard('');
      expect(res.success).toBe(false);
      expect(res.method).toBe('none');
      expect(res.error).toBe('No text provided to copy');
    });

    it('copyText helper returns false for empty input', async () => {
      const res = await copyText('');
      expect(res).toBe(false);
    });
  });

  describe('Modern Clipboard API (Secure Context / HTTPS / localhost)', () => {
    it('copies successfully using navigator.clipboard.writeText when available', async () => {
      const writeTextMock = vi.fn().mockResolvedValue(undefined);
      Object.defineProperty(navigator, 'clipboard', {
        value: { writeText: writeTextMock },
        writable: true,
        configurable: true,
      });

      const res = await copyToClipboard('secure_token_123');
      expect(res.success).toBe(true);
      expect(res.method).toBe('clipboard-api');
      expect(writeTextMock).toHaveBeenCalledWith('secure_token_123');
    });

    it('falls back to legacy execCommand if navigator.clipboard.writeText rejects', async () => {
      const writeTextMock = vi.fn().mockRejectedValue(new Error('Permission denied'));
      Object.defineProperty(navigator, 'clipboard', {
        value: { writeText: writeTextMock },
        writable: true,
        configurable: true,
      });

      const execCommandMock = vi.fn().mockReturnValue(true);
      document.execCommand = execCommandMock;

      const res = await copyToClipboard('fallback_token');
      expect(res.success).toBe(true);
      expect(res.method).toBe('exec-command');
      expect(execCommandMock).toHaveBeenCalledWith('copy');
    });
  });

  describe('Legacy Fallback (Non-Secure HTTP Context / navigator.clipboard undefined)', () => {
    beforeEach(() => {
      // Simulate non-secure HTTP context like http://egov-oam.pune.cdac.in
      Object.defineProperty(navigator, 'clipboard', {
        value: undefined,
        writable: true,
        configurable: true,
      });
    });

    it('copies successfully using temporary textarea and document.execCommand', async () => {
      const execCommandMock = vi.fn().mockReturnValue(true);
      document.execCommand = execCommandMock;

      const res = await copyToClipboard('http_credential_password');
      expect(res.success).toBe(true);
      expect(res.method).toBe('exec-command');
      expect(execCommandMock).toHaveBeenCalledWith('copy');
    });

    it('returns accurate failure result when document.execCommand returns false', async () => {
      const execCommandMock = vi.fn().mockReturnValue(false);
      document.execCommand = execCommandMock;

      const res = await copyToClipboard('some_value');
      expect(res.success).toBe(false);
      expect(res.method).toBe('exec-command');
      expect(res.error).toContain('rejected document.execCommand("copy")');
    });

    it('handles exceptions thrown by document.execCommand gracefully', async () => {
      document.execCommand = vi.fn().mockImplementation(() => {
        throw new Error('NotAllowedError');
      });

      const res = await copyToClipboard('test_val');
      expect(res.success).toBe(false);
      expect(res.method).toBe('exec-command');
      expect(res.error).toBe('NotAllowedError');
    });

    it('returns failure when document.execCommand is not a function', async () => {
      // @ts-expect-error test undefined execCommand
      document.execCommand = undefined;

      const res = await copyToClipboard('test_val');
      expect(res.success).toBe(false);
      expect(res.method).toBe('none');
      expect(res.error).toContain('not supported');
    });

    it('preserves user focus and selection during execCommand copy', async () => {
      // Create a focused input element
      const input = document.createElement('input');
      input.value = 'original focused text';
      document.body.appendChild(input);
      input.focus();
      const focusSpy = vi.spyOn(input, 'focus');

      document.execCommand = vi.fn().mockReturnValue(true);

      const res = await copyToClipboard('copied_value');
      expect(res.success).toBe(true);
      expect(focusSpy).toHaveBeenCalled();

      document.body.removeChild(input);
    });

    it('removes temporary textarea element from DOM after execution', async () => {
      document.execCommand = vi.fn().mockReturnValue(true);

      const bodyChildrenBefore = document.body.children.length;
      await copyToClipboard('clean_dom_check');
      const bodyChildrenAfter = document.body.children.length;

      expect(bodyChildrenAfter).toBe(bodyChildrenBefore);
    });
  });

  describe('copyText helper', () => {
    it('returns true when copy succeeds', async () => {
      Object.defineProperty(navigator, 'clipboard', {
        value: { writeText: vi.fn().mockResolvedValue(undefined) },
        writable: true,
        configurable: true,
      });

      const success = await copyText('valid_data');
      expect(success).toBe(true);
    });

    it('returns false when copy fails', async () => {
      Object.defineProperty(navigator, 'clipboard', {
        value: undefined,
        writable: true,
        configurable: true,
      });
      document.execCommand = vi.fn().mockReturnValue(false);

      const success = await copyText('valid_data');
      expect(success).toBe(false);
    });
  });
});

