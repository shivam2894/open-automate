import { beforeEach, describe, expect, it } from 'vitest';
import { DEFAULT_SERVER_URL, EXTENSION_VERSION, MAX_RECORDED_STEPS } from '../common/constants';
import {
  _resetMemoryStore,
  appendStepToSessionBuffer,
  clearSessionBuffer,
  getExtensionConfig,
  getSessionBuffer,
  initSessionBuffer,
  saveExtensionConfig,
  saveSessionBuffer,
  updateSessionBufferStatus,
} from '../common/storage';
import type { SessionBufferState } from '../common/types';

describe('Storage Abstraction & Decision 2 Buffer Tests (Phase E1 - E3)', () => {
  beforeEach(() => {
    _resetMemoryStore();
  });

  describe('Local Extension Configuration', () => {
    it('should return default configuration when uninitialized', async () => {
      const config = await getExtensionConfig();
      expect(config.serverUrl).toBe(DEFAULT_SERVER_URL);
      expect(config.paired).toBe(false);
      expect(config.version).toBe(EXTENSION_VERSION);
    });

    it('should save and update configuration', async () => {
      await saveExtensionConfig({
        serverUrl: 'http://egov-oam.pune.cdac.in',
        paired: true,
        activeProjectId: 'proj_cdac_automation',
      });

      const updated = await getExtensionConfig();
      expect(updated.serverUrl).toBe('http://egov-oam.pune.cdac.in');
      expect(updated.paired).toBe(true);
      expect(updated.activeProjectId).toBe('proj_cdac_automation');
      expect(updated.version).toBe(EXTENSION_VERSION);
    });
  });

  describe('Decision 2: In-Memory Recording Session Buffer', () => {
    it('should return null when no session is active', async () => {
      const buffer = await getSessionBuffer();
      expect(buffer).toBeNull();
    });

    it('should store and retrieve active session buffer state with timestamp', async () => {
      const initialState: SessionBufferState = {
        sessionId: 'sess_12345',
        targetUrl: 'https://saucedemo.com',
        tabId: 101,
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

      await saveSessionBuffer(initialState);

      const retrieved = await getSessionBuffer();
      expect(retrieved).not.toBeNull();
      expect(retrieved?.sessionId).toBe('sess_12345');
      expect(retrieved?.tabId).toBe(101);
      expect(retrieved?.sequenceCounter).toBe(1);
      expect(retrieved?.steps.length).toBe(1);
      expect(retrieved?.steps[0].action).toBe('OPEN_URL');
      expect(retrieved?.lastUpdatedAt).toBeDefined();
    });

    it('should clear session buffer on demand (simulating Save & Exit or Discard)', async () => {
      const state: SessionBufferState = {
        sessionId: 'sess_to_clear',
        targetUrl: 'http://localhost:3000',
        status: 'RECORDING',
        sequenceCounter: 0,
        steps: [],
        startedAt: new Date().toISOString(),
        lastUpdatedAt: new Date().toISOString(),
      };

      await saveSessionBuffer(state);
      expect(await getSessionBuffer()).not.toBeNull();

      await clearSessionBuffer();
      expect(await getSessionBuffer()).toBeNull();
    });

    it('should initialize a session buffer', async () => {
      const buffer = await initSessionBuffer('sess_new', 42, 'https://example.com/login', 'proj_1', 'http://localhost:5173');
      expect(buffer.sessionId).toBe('sess_new');
      expect(buffer.tabId).toBe(42);
      expect(buffer.targetUrl).toBe('https://example.com/login');
      expect(buffer.pairedProjectId).toBe('proj_1');
      expect(buffer.pairedOrigin).toBe('http://localhost:5173');
      expect(buffer.status).toBe('RECORDING');
      expect(buffer.sequenceCounter).toBe(0);
      expect(buffer.steps.length).toBe(0);

      const retrieved = await getSessionBuffer();
      expect(retrieved?.sessionId).toBe('sess_new');
    });

    it('should append steps and increment sequenceCounter monotonically', async () => {
      await initSessionBuffer('sess_append', 42, 'https://example.com');

      const step1 = await appendStepToSessionBuffer({
        action: 'OPEN_URL',
        targetUrl: 'https://example.com',
        timestamp: Date.now(),
      });
      expect(step1.success).toBe(true);
      expect(step1.sequence).toBe(1);

      const step2 = await appendStepToSessionBuffer({
        action: 'CLICK',
        targetUrl: 'https://example.com',
        timestamp: Date.now(),
        locators: [
          {
            strategy: 'ROLE',
            value: 'button[name="Submit"]',
            score: 90,
          },
        ],
      });
      expect(step2.success).toBe(true);
      expect(step2.sequence).toBe(2);

      const step3 = await appendStepToSessionBuffer({
        action: 'SET_TEXT',
        targetUrl: 'https://example.com',
        timestamp: Date.now(),
        textValue: 'admin',
        locators: [
          {
            strategy: 'TEST_ID',
            value: 'username-input',
            score: 100,
          },
        ],
      });
      expect(step3.success).toBe(true);
      expect(step3.sequence).toBe(3);

      const buffer = await getSessionBuffer();
      expect(buffer?.steps.length).toBe(3);
      expect(buffer?.sequenceCounter).toBe(3);
    });

    it('should update session buffer status cleanly', async () => {
      await initSessionBuffer('sess_status', 42, 'https://example.com');

      let buffer = await updateSessionBufferStatus('PAUSED');
      expect(buffer?.status).toBe('PAUSED');

      buffer = await updateSessionBufferStatus('RECORDING');
      expect(buffer?.status).toBe('RECORDING');

      buffer = await updateSessionBufferStatus('STOPPED');
      expect(buffer?.status).toBe('STOPPED');

      buffer = await updateSessionBufferStatus('INTERRUPTED', 'Active recording tab was closed');
      expect(buffer?.status).toBe('INTERRUPTED');
      expect(buffer?.interruptedReason).toBe('Active recording tab was closed');
    });

    it('should enforce buffer size limit of MAX_RECORDED_STEPS', async () => {
      await initSessionBuffer('sess_cap', 42, 'https://example.com');

      // Fast-forward sequenceCounter to MAX_RECORDED_STEPS
      const buffer = (await getSessionBuffer())!;
      while (buffer.steps.length < MAX_RECORDED_STEPS) {
        buffer.sequenceCounter += 1;
        buffer.steps.push({
          sequence: buffer.sequenceCounter,
          action: 'CLICK',
          targetUrl: 'https://example.com',
          timestamp: Date.now(),
        });
      }
      await saveSessionBuffer(buffer);

      const result = await appendStepToSessionBuffer({
        action: 'CLICK',
        targetUrl: 'https://example.com',
        timestamp: Date.now(),
      });
      expect(result.success).toBe(false);
      expect(result.error).toContain('Maximum recording action limit (500 steps) reached');
    });
  });
});

