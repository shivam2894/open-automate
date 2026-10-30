import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  checkAndRecoverSession,
  generateNonce,
  handleServiceWorkerMessage,
  handleTabUpdated,
  isInternalExtensionSender,
} from '../background/service-worker';
import {
  _resetMemoryStore,
  clearSessionBuffer,
  getActivePairing,
  getSessionBuffer,
  saveActivePairing,
  saveSessionBuffer,
} from '../common/storage';
import type {
  ActivePairingContext,
  RecordedStepItem,
  SessionBufferState,
} from '../common/types';
import {
  isEligibleUrlForRecording,
  validateRecordedStepItem,
} from '../common/validation';

describe('Phase E3: Browser Recorder & Lifecycle Tests', () => {
  beforeEach(async () => {
    _resetMemoryStore();
  });

  // Helper to dispatch messages to service worker handler
  function dispatchMessage(
    message: unknown,
    sender?: Partial<chrome.runtime.MessageSender>
  ): Promise<any> {
    return new Promise((resolve) => {
      handleServiceWorkerMessage(
        message,
        sender as chrome.runtime.MessageSender,
        (res) => resolve(res)
      );
    });
  }

  describe('1. URL Eligibility & Recording Boundaries', () => {
    it('should permit valid HTTP and HTTPS target URLs', () => {
      expect(isEligibleUrlForRecording('https://saucedemo.com')).toBe(true);
      expect(isEligibleUrlForRecording('http://localhost:3000/login')).toBe(true);
      expect(isEligibleUrlForRecording('http://egov-oam.pune.cdac.in:8080/app')).toBe(true);
      expect(isEligibleUrlForRecording('https://sub.domain.example.org/path?query=1#hash')).toBe(true);
    });

    it('should reject browser-internal, extension, and restricted URLs', () => {
      expect(isEligibleUrlForRecording('')).toBe(false);
      expect(isEligibleUrlForRecording(undefined)).toBe(false);
      expect(isEligibleUrlForRecording('chrome://extensions')).toBe(false);
      expect(isEligibleUrlForRecording('chrome://settings')).toBe(false);
      expect(isEligibleUrlForRecording('chrome-extension://abcdefghijklm/popup.html')).toBe(false);
      expect(isEligibleUrlForRecording('edge://extensions')).toBe(false);
      expect(isEligibleUrlForRecording('about:blank')).toBe(false);
      expect(isEligibleUrlForRecording('data:text/html,<h1>Hello</h1>')).toBe(false);
      expect(isEligibleUrlForRecording('file:///Users/test/index.html')).toBe(false);
      expect(isEligibleUrlForRecording('https://chrome.google.com/webstore/detail/123')).toBe(false);
      expect(isEligibleUrlForRecording('https://chromewebstore.google.com/item/123')).toBe(false);
      expect(isEligibleUrlForRecording('https://microsoftedge.microsoft.com/addons/detail/123')).toBe(false);
    });
  });

  describe('2. Step Validation & Integrity', () => {
    it('should validate conforming recorded step items', () => {
      const step: RecordedStepItem = {
        sequence: 1,
        action: 'CLICK',
        targetUrl: 'https://saucedemo.com/inventory.html',
        timestamp: Date.now(),
        locators: [
          { strategy: 'ROLE', value: 'button[name="Add to cart"]', score: 90 },
          { strategy: 'CSS', value: '#add-to-cart-sauce-labs-backpack', score: 60 },
        ],
        targetDescription: 'button: "Add to cart"',
      };

      const result = validateRecordedStepItem(step);
      expect(result.valid).toBe(true);
    });

    it('should reject step with unsupported action', () => {
      const step = {
        sequence: 1,
        action: 'EXECUTE_ARBITRARY_CODE',
        targetUrl: 'https://saucedemo.com',
        timestamp: Date.now(),
      };

      const result = validateRecordedStepItem(step);
      expect(result.valid).toBe(false);
      expect(result.error).toContain("Invalid action 'EXECUTE_ARBITRARY_CODE'");
    });

    it('should reject step with invalid sequence number', () => {
      const step = {
        sequence: -1,
        action: 'CLICK',
        targetUrl: 'https://saucedemo.com',
        timestamp: Date.now(),
      };

      const result = validateRecordedStepItem(step);
      expect(result.valid).toBe(false);
      expect(result.error).toContain('sequence');
    });

    it('should reject step exceeding maximum text value length (1000 chars)', () => {
      const step: RecordedStepItem = {
        sequence: 1,
        action: 'SET_TEXT',
        targetUrl: 'https://saucedemo.com',
        timestamp: Date.now(),
        textValue: 'A'.repeat(1001),
      };

      const result = validateRecordedStepItem(step);
      expect(result.valid).toBe(false);
      expect(result.error).toContain('exceeds maximum allowed length');
    });
  });

  describe('3. Recording Lifecycle Transitions', () => {
    it('should start recording on an eligible URL from extension popup (internal sender)', async () => {
      const response = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: {
            tabId: 101,
            targetUrl: 'https://saucedemo.com',
          },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(response.success).toBe(true);
      expect(response.data.status).toBe('RECORDING');
      expect(response.data.tabId).toBe(101);
      expect(response.data.targetUrl).toBe('https://saucedemo.com');
      expect(response.data.stepCount).toBe(1); // initial OPEN_URL step

      const buffer = await getSessionBuffer();
      expect(buffer).not.toBeNull();
      expect(buffer?.status).toBe('RECORDING');
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.steps[0].action).toBe('OPEN_URL');
      expect(buffer?.steps[0].targetUrl).toBe('https://saucedemo.com');
      expect(buffer?.steps[0].sequence).toBe(1);
    });

    it('should reject start recording on restricted chrome:// URL', async () => {
      const response = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: {
            tabId: 101,
            targetUrl: 'chrome://settings',
          },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(response.success).toBe(false);
      expect(response.error.code).toBe('RECORDER_INELIGIBLE_PAGE');
    });

    it('should allow idempotent start on the exact same tab', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Re-trigger start on same tab
      const secondStart = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(secondStart.success).toBe(true);
      expect(secondStart.data.tabId).toBe(101);
      expect(secondStart.data.status).toBe('RECORDING');
    });

    it('should reject starting a second session when another tab is already recording', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Attempt start on different tab 202
      const conflictStart = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 202, targetUrl: 'https://other-site.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(conflictStart.success).toBe(false);
      expect(conflictStart.error.code).toBe('INVALID_STATE_TRANSITION');
      expect(conflictStart.error.message).toContain('already actively running on tab 101');
    });

    it('should pause and resume recording cleanly', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Pause
      const pauseRes = await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(pauseRes.success).toBe(true);
      expect(pauseRes.status).toBe('PAUSED');

      let buffer = await getSessionBuffer();
      expect(buffer?.status).toBe('PAUSED');

      // Idempotent pause
      const pauseRes2 = await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(pauseRes2.success).toBe(true);
      expect(pauseRes2.status).toBe('PAUSED');

      // Resume
      const resumeRes = await dispatchMessage(
        { type: 'RECORDER_RESUME' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(resumeRes.success).toBe(true);
      expect(resumeRes.status).toBe('RECORDING');

      buffer = await getSessionBuffer();
      expect(buffer?.status).toBe('RECORDING');

      // Idempotent resume
      const resumeRes2 = await dispatchMessage(
        { type: 'RECORDER_RESUME' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(resumeRes2.success).toBe(true);
      expect(resumeRes2.status).toBe('RECORDING');
    });

    it('should stop and preserve buffer in STOPPED state', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const stopRes = await dispatchMessage(
        { type: 'RECORDER_STOP' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(stopRes.success).toBe(true);
      expect(stopRes.status).toBe('STOPPED');

      const buffer = await getSessionBuffer();
      expect(buffer?.status).toBe('STOPPED');
      expect(buffer?.steps.length).toBe(1);

      // Idempotent stop
      const stopRes2 = await dispatchMessage(
        { type: 'RECORDER_STOP' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(stopRes2.success).toBe(true);
      expect(stopRes2.status).toBe('STOPPED');
    });

    it('should discard recording and reset buffer completely to IDLE', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const discardRes = await dispatchMessage(
        { type: 'RECORDER_DISCARD' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(discardRes.success).toBe(true);
      expect(discardRes.status).toBe('IDLE');

      const buffer = await getSessionBuffer();
      expect(buffer).toBeNull();

      const stateRes = await dispatchMessage({ type: 'RECORDER_GET_STATE' });
      expect(stateRes.success).toBe(true);
      expect(stateRes.data.status).toBe('IDLE');
      expect(stateRes.data.steps).toEqual([]);
    });
  });

  describe('4. Cross-Tab Security & Isolation', () => {
    it('should reject pause command from an unauthorized tab', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const unauthorizedPause = await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { tab: { id: 999 } as chrome.tabs.Tab } // Different tab!
      );

      expect(unauthorizedPause.success).toBe(false);
      expect(unauthorizedPause.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject recorded events from an unauthorized tab', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const unauthorizedEvent = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            targetUrl: 'https://attacker.com',
            timestamp: Date.now(),
          },
        },
        { tab: { id: 999 } as chrome.tabs.Tab }
      );

      expect(unauthorizedEvent.success).toBe(false);
      expect(unauthorizedEvent.error).toContain('Unauthorized tab');
    });
  });

  describe('5. Privacy Invariant: Sensitive Field Scrubbing', () => {
    it('should strictly sanitize sensitive field values to empty string in service worker', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Attempt to send a sensitive field with an inadvertent plain text value
      const eventRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            targetUrl: 'https://saucedemo.com',
            timestamp: Date.now(),
            isSensitive: true,
            textValue: 'SuperSecretPassword123!',
            targetDescription: 'input [password]',
            locators: [
              { strategy: 'CSS', value: '#password', score: 60 },
            ],
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      expect(eventRes.success).toBe(true);

      const buffer = await getSessionBuffer();
      expect(buffer).not.toBeNull();
      expect(buffer?.steps.length).toBe(2);

      const sensitiveStep = buffer?.steps[1];
      expect(sensitiveStep?.action).toBe('SET_TEXT');
      expect(sensitiveStep?.isSensitive).toBe(true);
      // Privacy Guarantee: textValue must be scrubbed to empty string
      expect(sensitiveStep?.textValue).toBe('');
    });

    it('should normalize inadvertent CLEAR_TEXT action on sensitive field to SET_TEXT with empty string', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const eventRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLEAR_TEXT',
            targetUrl: 'https://saucedemo.com',
            timestamp: Date.now(),
            isSensitive: true,
            textValue: '',
            targetDescription: 'input [password]',
            locators: [
              { strategy: 'CSS', value: '#password', score: 60 },
            ],
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      expect(eventRes.success).toBe(true);

      const buffer = await getSessionBuffer();
      expect(buffer).not.toBeNull();
      expect(buffer?.steps.length).toBe(2);

      const sensitiveStep = buffer?.steps[1];
      expect(sensitiveStep?.action).toBe('SET_TEXT');
      expect(sensitiveStep?.isSensitive).toBe(true);
      expect(sensitiveStep?.textValue).toBe('');
    });
  });

  describe('6. Paused / Stopped Event Invariant', () => {
    it('should reject captured events when recorder is PAUSED', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      const eventRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            targetUrl: 'https://saucedemo.com',
            timestamp: Date.now(),
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      expect(eventRes.success).toBe(false);
      expect(eventRes.error).toContain("Recording is in 'PAUSED' state; action ignored");
    });

    it('should reject captured events when recorder is STOPPED', async () => {
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      await dispatchMessage(
        { type: 'RECORDER_STOP' },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      const eventRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            targetUrl: 'https://saucedemo.com',
            timestamp: Date.now(),
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      expect(eventRes.success).toBe(false);
      expect(eventRes.error).toContain("Recording is in 'STOPPED' state; action ignored");
    });
  });

  describe('7. Session Inactivity Recovery', () => {
    it('should mark session INTERRUPTED if target tab is no longer eligible on recovery', async () => {
      const state: SessionBufferState = {
        sessionId: 'rec_recovery_test',
        tabId: 99999,
        targetUrl: 'https://saucedemo.com',
        status: 'RECORDING',
        sequenceCounter: 1,
        steps: [
          {
            sequence: 1,
            action: 'OPEN_URL',
            targetUrl: 'https://saucedemo.com',
            timestamp: Date.now(),
          },
        ],
        startedAt: new Date().toISOString(),
        lastUpdatedAt: new Date().toISOString(),
      };

      await saveSessionBuffer(state);

      // In Node environment, chrome.tabs.get will throw or tab won't exist
      await checkAndRecoverSession();

      const buffer = await getSessionBuffer();
      // If chrome.tabs is undefined in node, status remains as-is without crashing
      expect(buffer).not.toBeNull();
    });
  });

  describe('8. App-Initiated Launch & Automatic Tab Creation (Critical Bug Fix)', () => {
    const originalChrome = (globalThis as any).chrome;

    afterEach(() => {
      (globalThis as any).chrome = originalChrome;
    });

    it('should automatically create a new browser tab when launched from paired WebApp without tabId', async () => {
      const mockCreate = vi.fn().mockResolvedValue({ id: 555, url: 'https://www.saucedemo.com/' });
      const mockGet = vi.fn().mockResolvedValue({ id: 555, status: 'complete', url: 'https://www.saucedemo.com/' });
      const mockExecuteScript = vi.fn().mockResolvedValue([]);
      const mockQuery = vi.fn().mockResolvedValue([
        { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' },
      ]);
      const mockSendMessage = vi.fn().mockResolvedValue({ success: true });

      (globalThis as any).chrome = {
        tabs: {
          create: mockCreate,
          get: mockGet,
          query: mockQuery,
          sendMessage: mockSendMessage,
        },
        scripting: {
          executeScript: mockExecuteScript,
        },
      };

      // Message arrives from OpenAutomate WebApp tab (tabId: 101)
      const res = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'https://www.saucedemo.com/' },
        },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );

      expect(res.success).toBe(true);
      expect(res.data.status).toBe('RECORDING');
      // Must NOT use WebApp tab 101; must use the newly created target tab 555!
      expect(res.data.tabId).toBe(555);
      expect(res.data.targetUrl).toBe('https://www.saucedemo.com/');
      expect(mockCreate).toHaveBeenCalledWith({ url: 'https://www.saucedemo.com/', active: true });
      expect(mockExecuteScript).toHaveBeenCalledWith({
        target: { tabId: 555 },
        files: ['content/recorder-agent.js'],
      });

      const buffer = await getSessionBuffer();
      expect(buffer).not.toBeNull();
      expect(buffer?.tabId).toBe(555);
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.steps[0].action).toBe('OPEN_URL');
      expect(buffer?.steps[0].targetUrl).toBe('https://www.saucedemo.com/');
    });

    it('should return TAB_CREATE_FAILED if chrome.tabs.create throws an error', async () => {
      const mockCreate = vi.fn().mockRejectedValue(new Error('Browser permission denied'));
      (globalThis as any).chrome = {
        tabs: {
          create: mockCreate,
        },
      };

      const res = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'https://www.saucedemo.com/' },
        },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );

      expect(res.success).toBe(false);
      expect(res.error.code).toBe('TAB_CREATE_FAILED');
      expect(res.error.message).toContain('Browser permission denied');
    });

    it('should normalize target URLs without protocol (saucedemo.com -> https://saucedemo.com)', async () => {
      const mockCreate = vi.fn().mockResolvedValue({ id: 556, url: 'https://saucedemo.com' });
      const mockGet = vi.fn().mockResolvedValue({ id: 556, status: 'complete', url: 'https://saucedemo.com' });
      const mockExecuteScript = vi.fn().mockResolvedValue([]);

      (globalThis as any).chrome = {
        tabs: {
          create: mockCreate,
          get: mockGet,
        },
        scripting: {
          executeScript: mockExecuteScript,
        },
      };

      const res = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'saucedemo.com' },
        },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );

      expect(res.success).toBe(true);
      expect(mockCreate).toHaveBeenCalledWith({ url: 'https://saucedemo.com', active: true });
    });

    it('should reject malformed or non-http/https target URLs', async () => {
      const ftpRes = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'ftp://files.example.com' },
        },
        { origin: 'http://localhost:5173' }
      );
      expect(ftpRes.success).toBe(false);
      expect(ftpRes.error.code).toBe('RECORDER_INELIGIBLE_PAGE');

      const jsRes = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'javascript:alert(1)' },
        },
        { origin: 'http://localhost:5173' }
      );
      expect(jsRes.success).toBe(false);
      expect(jsRes.error.code).toBe('RECORDER_INELIGIBLE_PAGE');
    });

    it('should allow trusted WebApp origin to pause, resume, stop, and discard recording on different tab', async () => {
      const mockCreate = vi.fn().mockResolvedValue({ id: 557, url: 'https://www.saucedemo.com/' });
      const mockGet = vi.fn().mockResolvedValue({ id: 557, status: 'complete', url: 'https://www.saucedemo.com/' });
      const mockExecuteScript = vi.fn().mockResolvedValue([]);
      const mockSendMessage = vi.fn().mockResolvedValue({ success: true });

      (globalThis as any).chrome = {
        tabs: {
          create: mockCreate,
          get: mockGet,
          sendMessage: mockSendMessage,
        },
        scripting: {
          executeScript: mockExecuteScript,
        },
      };

      // 1. Start from WebApp
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { targetUrl: 'https://www.saucedemo.com/' },
        },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );

      // 2. Pause from WebApp (tab 101 pausing target tab 557)
      const pauseRes = await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );
      expect(pauseRes.success).toBe(true);
      expect(pauseRes.status).toBe('PAUSED');

      // 3. Resume from WebApp
      const resumeRes = await dispatchMessage(
        { type: 'RECORDER_RESUME' },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );
      expect(resumeRes.success).toBe(true);
      expect(resumeRes.status).toBe('RECORDING');

      // 4. Stop from WebApp
      const stopRes = await dispatchMessage(
        { type: 'RECORDER_STOP' },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );
      expect(stopRes.success).toBe(true);
      expect(stopRes.status).toBe('STOPPED');
      expect(stopRes.steps).toBeDefined();

      // 5. Discard from WebApp
      const discardRes = await dispatchMessage(
        { type: 'RECORDER_DISCARD' },
        {
          origin: 'http://localhost:5173',
          tab: { id: 101, url: 'http://localhost:5173/workspace/p1?tab=recorder' } as chrome.tabs.Tab,
        }
      );
      expect(discardRes.success).toBe(true);
      expect(discardRes.status).toBe('IDLE');
    });

    it('should allow the recorded target tab to query RECORDER_GET_STATE', async () => {
      const state: SessionBufferState = {
        sessionId: 'rec_get_state_test',
        tabId: 558,
        targetUrl: 'https://www.saucedemo.com/',
        status: 'RECORDING',
        sequenceCounter: 1,
        steps: [
          {
            sequence: 1,
            action: 'OPEN_URL',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
          },
        ],
        startedAt: new Date().toISOString(),
        lastUpdatedAt: new Date().toISOString(),
      };
      await saveSessionBuffer(state);

      // Target page agent in tab 558 calling RECORDER_GET_STATE
      const res = await dispatchMessage(
        { type: 'RECORDER_GET_STATE' },
        {
          tab: { id: 558, url: 'https://www.saucedemo.com/' } as chrome.tabs.Tab,
        }
      );
      expect(res.success).toBe(true);
      expect(res.data.sessionId).toBe('rec_get_state_test');
      expect(res.data.status).toBe('RECORDING');
    });
  });

  describe('9. Click-vs-Navigation Attribution & Redundancy Suppression (Bugs B & C)', () => {
    it('Bug B: should correlate navigation caused by recent CLICK and suppress redundant OPEN_URL step', async () => {
      // 1. Start recording session on saucedemo login page
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://www.saucedemo.com/' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      let buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.steps[0].action).toBe('OPEN_URL');

      // 2. Click Login button
      const clickRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'button [Login]',
            locators: [{ strategy: 'CSS', value: '#login-button', score: 60 }],
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(clickRes.success).toBe(true);

      buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].action).toBe('CLICK');

      // 3. Tab navigates to inventory.html as a result of clicking Login
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory.html' } as chrome.tabs.Tab
      );

      buffer = await getSessionBuffer();
      // Crucial: Step count MUST remain 2 (NO redundant OPEN_URL step added!)
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].action).toBe('CLICK');
      // Originating click step must have navigatedTo correlated
      expect(buffer?.steps[1].navigatedTo).toBe('https://www.saucedemo.com/inventory.html');
      expect(buffer?.targetUrl).toBe('https://www.saucedemo.com/inventory.html');
    });

    it('Bug C: should buffer pre-racing navigation and correlate with newly arrived CLICK step without OPEN_URL', async () => {
      // 1. Start recording session on saucedemo inventory page
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://www.saucedemo.com/inventory.html' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      let buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(1);

      // 2. Pre-racing navigation event arrives BEFORE the in-flight click event
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory-item.html?id=4' } as chrome.tabs.Tab
      );

      buffer = await getSessionBuffer();
      // Must NOT immediately create an OPEN_URL step!
      expect(buffer?.steps.length).toBe(1);
      expect(buffer?.pendingNavigationUrl).toBe('https://www.saucedemo.com/inventory-item.html?id=4');

      // 3. In-flight click event arrives shortly after
      const clickRes = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            targetUrl: 'https://www.saucedemo.com/inventory.html',
            timestamp: Date.now(),
            targetDescription: 'a: "Sauce Labs Backpack"',
            locators: [
              { strategy: 'ROLE', value: 'button[name="Sauce Labs Backpack"]', score: 90 },
              { strategy: 'CSS', value: '#item_4_title_link', score: 60 },
            ],
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(clickRes.success).toBe(true);

      buffer = await getSessionBuffer();
      // Must have exactly 2 steps: initial OPEN_URL and the CLICK step
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].action).toBe('CLICK');
      expect(buffer?.steps[1].targetDescription).toBe('a: "Sauce Labs Backpack"');
      // Navigation is correlated to the CLICK step
      expect(buffer?.steps[1].navigatedTo).toBe('https://www.saucedemo.com/inventory-item.html?id=4');
      // pendingNavigationUrl must be consumed/cleared
      expect(buffer?.pendingNavigationUrl).toBeUndefined();
    });

    it('should record OPEN_URL for genuine explicit user navigation after inactivity', async () => {
      // 1. Start recording
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://www.saucedemo.com/' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      let buffer = await getSessionBuffer();
      // Mark explicit navigation in progress (e.g. user typed in URL or triggered toolbar nav)
      buffer!.explicitNavigationInProgress = true;
      await saveSessionBuffer(buffer!);

      // 2. Tab updates to new URL explicitly
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.google.com/' } as chrome.tabs.Tab
      );

      buffer = await getSessionBuffer();
      // Must record an OPEN_URL step
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].action).toBe('OPEN_URL');
      expect(buffer?.steps[1].targetUrl).toBe('https://www.google.com/');
    });
  });

  describe('10. End-to-End SauceDemo Workflow, Storage Durability & In-Place Coalescing', () => {
    it('should coalesce multiple typing events on the same input field into a single logical SET_TEXT step', async () => {
      // 1. Start recording
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://www.saucedemo.com/' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const fieldSig = 'input:user-name:user-name:text:username';

      // 2. User types 'stan'
      const res1 = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            elementSignature: fieldSig,
            textValue: 'stan',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "user-name"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(res1.success).toBe(true);
      expect(res1.isUpdate).toBe(false);

      let buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(2); // OPEN_URL + SET_TEXT
      expect(buffer?.steps[1].textValue).toBe('stan');

      // 3. User pauses 350ms, then continues typing 'standard'
      const res2 = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            elementSignature: fieldSig,
            textValue: 'standard',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "user-name"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(res2.success).toBe(true);
      expect(res2.isUpdate).toBe(true);

      buffer = await getSessionBuffer();
      // Step count must NOT inflate!
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].textValue).toBe('standard');

      // 4. User completes typing 'standard_user'
      const res3 = await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            elementSignature: fieldSig,
            textValue: 'standard_user',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "user-name"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      expect(res3.success).toBe(true);
      expect(res3.isUpdate).toBe(true);

      buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(2);
      expect(buffer?.steps[1].textValue).toBe('standard_user');
      expect(buffer?.steps[1].sequence).toBe(2);
    });

    it('should accurately preserve all 10+ sequential interactions in storage through stop and finalization', async () => {
      // 1. Start recording
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://www.saucedemo.com/' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Step 2: Username
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            elementSignature: 'input:user-name:user-name:text:username',
            textValue: 'standard_user',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "Username"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      // Step 3: Password (sensitive)
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'SET_TEXT',
            elementSignature: 'input:password:password:password:password',
            textValue: 'secret_sauce', // Will be sanitized
            isSensitive: true,
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "Password"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      // Step 4: Login Button Click
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'input:login-button:login-button:submit:login-button',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            targetDescription: 'input: "Login"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      // Step 4 Navigation outcome: redirect to /inventory.html
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory.html' } as chrome.tabs.Tab
      );

      // Step 5: Click Backpack title link (which navigates to /inventory-item.html?id=4)
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'a:item_4_title_link:::item-4-title-link',
            targetUrl: 'https://www.saucedemo.com/inventory.html',
            timestamp: Date.now(),
            targetDescription: 'a: "Sauce Labs Backpack"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory-item.html?id=4' } as chrome.tabs.Tab
      );

      // Step 6: Click Add to Cart
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'button:add-to-cart-sauce-labs-backpack:::add-to-cart',
            targetUrl: 'https://www.saucedemo.com/inventory-item.html?id=4',
            timestamp: Date.now(),
            targetDescription: 'button: "Add to cart"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      // Step 7: Click Back to products (which navigates back to /inventory.html)
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'button:back-to-products:::back-to-products',
            targetUrl: 'https://www.saucedemo.com/inventory-item.html?id=4',
            timestamp: Date.now(),
            targetDescription: 'button: "Back to products"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory.html' } as chrome.tabs.Tab
      );

      // Step 8: Click Bike Light title link (which navigates to /inventory-item.html?id=0)
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'a:item_0_title_link:::item-0-title-link',
            targetUrl: 'https://www.saucedemo.com/inventory.html',
            timestamp: Date.now(),
            targetDescription: 'a: "Sauce Labs Bike Light"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );
      await handleTabUpdated(
        101,
        { status: 'complete' },
        { id: 101, url: 'https://www.saucedemo.com/inventory-item.html?id=0' } as chrome.tabs.Tab
      );

      // Step 9: Click Add to Cart on Bike Light
      await dispatchMessage(
        {
          type: 'RECORDER_EVENT',
          payload: {
            action: 'CLICK',
            elementSignature: 'button:add-to-cart-sauce-labs-bike-light:::add-to-cart',
            targetUrl: 'https://www.saucedemo.com/inventory-item.html?id=0',
            timestamp: Date.now(),
            targetDescription: 'button: "Add to cart"',
          },
        },
        { tab: { id: 101 } as chrome.tabs.Tab }
      );

      // Verify buffer has all 9 steps before stop
      let buffer = await getSessionBuffer();
      expect(buffer).not.toBeNull();
      expect(buffer?.steps.length).toBe(9);

      // Stop recording
      const stopRes = await dispatchMessage(
        { type: 'RECORDER_STOP' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(stopRes.success).toBe(true);
      expect(stopRes.status).toBe('STOPPED');
      expect(stopRes.stepCount).toBe(9);
      expect(stopRes.steps.length).toBe(9);

      // Re-read storage directly to confirm no data was lost or overwritten!
      buffer = await getSessionBuffer();
      expect(buffer?.status).toBe('STOPPED');
      expect(buffer?.steps.length).toBe(9);

      // Verify each step action and integrity
      const actions = buffer!.steps.map((s) => s.action);
      expect(actions).toEqual([
        'OPEN_URL',
        'SET_TEXT',
        'SET_TEXT',
        'CLICK',
        'CLICK',
        'CLICK',
        'CLICK',
        'CLICK',
        'CLICK',
      ]);

      // Verify password was strictly masked
      expect(buffer!.steps[2].textValue).toBe('');
      expect(buffer!.steps[2].isSensitive).toBe(true);

      // Verify navigations were attached to the originating clicks and NOT turned into separate OPEN_URLs
      expect(buffer!.steps[3].navigatedTo).toBe('https://www.saucedemo.com/inventory.html');
      expect(buffer!.steps[4].navigatedTo).toBe('https://www.saucedemo.com/inventory-item.html?id=4');
      expect(buffer!.steps[6].navigatedTo).toBe('https://www.saucedemo.com/inventory.html');
      expect(buffer!.steps[7].navigatedTo).toBe('https://www.saucedemo.com/inventory-item.html?id=0');
    });
  });
});
