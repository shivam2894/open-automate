import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  handleServiceWorkerMessage,
} from '../background/service-worker';
import {
  _resetMemoryStore,
  clearSpySession,
  clearSessionBuffer,
  getActivePairing,
  getSessionBuffer,
  getSpySession,
  saveActivePairing,
  saveSpySession,
  saveSessionBuffer,
  updateSpySessionStatus,
} from '../common/storage';
import type {
  ActivePairingContext,
  InspectedElementMetadata,
  LocatorCandidate,
  SpySessionState,
} from '../common/types';
import {
  isEligibleUrlForRecording,
  validateInspectedElementMetadata,
  validateLocatorValidationRequest,
} from '../common/validation';
import { SENSITIVE_FIELD_REGEX } from '../common/constants';

describe('Phase E4: Object Spy & Element Inspector Tests', () => {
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

  describe('1. URL Eligibility & Inspection Boundaries', () => {
    it('should permit valid HTTP and HTTPS target URLs for inspection', () => {
      expect(isEligibleUrlForRecording('https://saucedemo.com')).toBe(true);
      expect(isEligibleUrlForRecording('http://localhost:3000/products')).toBe(true);
      expect(isEligibleUrlForRecording('http://egov-oam.pune.cdac.in:8080/')).toBe(true);
      expect(isEligibleUrlForRecording('https://app.example.com/login?step=2#top')).toBe(true);
    });

    it('should reject browser-internal, extension, and restricted URLs', () => {
      expect(isEligibleUrlForRecording('')).toBe(false);
      expect(isEligibleUrlForRecording('chrome://inspect')).toBe(false);
      expect(isEligibleUrlForRecording('chrome://settings')).toBe(false);
      expect(isEligibleUrlForRecording('chrome-extension://abcdefghijklm/popup.html')).toBe(false);
      expect(isEligibleUrlForRecording('edge://extensions')).toBe(false);
      expect(isEligibleUrlForRecording('about:blank')).toBe(false);
      expect(isEligibleUrlForRecording('data:text/html,<div>Test</div>')).toBe(false);
      expect(isEligibleUrlForRecording('file:///Users/demo/index.html')).toBe(false);
      expect(isEligibleUrlForRecording('https://chrome.google.com/webstore')).toBe(false);
      expect(isEligibleUrlForRecording('https://chromewebstore.google.com/detail/123')).toBe(false);
      expect(isEligibleUrlForRecording('https://microsoftedge.microsoft.com/addons')).toBe(false);
    });
  });

  describe('2. Metadata & Locator Validation', () => {
    it('should validate conforming InspectedElementMetadata', () => {
      const meta: InspectedElementMetadata = {
        tagName: 'BUTTON',
        role: 'button',
        accessibleName: 'Login',
        textPreview: 'Log In',
        id: 'login-btn',
        name: 'login',
        type: 'submit',
        labelText: '',
        placeholder: '',
        alt: '',
        title: '',
        testId: 'login-btn',
        className: 'btn btn-primary',
        visible: true,
        enabled: true,
        isSensitive: false,
      };

      const result = validateInspectedElementMetadata(meta);
      expect(result.valid).toBe(true);
    });

    it('should reject element metadata without tagName', () => {
      const meta = {
        tagName: '',
        role: 'button',
        visible: true,
        enabled: true,
      };

      const result = validateInspectedElementMetadata(meta);
      expect(result.valid).toBe(false);
      expect(result.error).toContain('tagName is required');
    });

    it('should truncate or reject metadata with oversized textPreview', () => {
      const meta = {
        tagName: 'DIV',
        textPreview: 'X'.repeat(200),
        visible: true,
        enabled: true,
      };

      const result = validateInspectedElementMetadata(meta);
      expect(result.valid).toBe(false);
      expect(result.error).toContain('exceeds maximum allowed length');
    });

    it('should validate valid locator validation requests', () => {
      const validReq = {
        strategy: 'CSS' as const,
        value: '#submit-btn',
      };
      expect(validateLocatorValidationRequest(validReq).valid).toBe(true);

      const xpathReq = {
        strategy: 'XPATH' as const,
        value: '//button[@name="submit"]',
      };
      expect(validateLocatorValidationRequest(xpathReq).valid).toBe(true);
    });

    it('should reject invalid locator validation requests', () => {
      expect(validateLocatorValidationRequest(null).valid).toBe(false);
      expect(validateLocatorValidationRequest({ strategy: 'INVALID' as any, value: 'div' }).valid).toBe(false);
      expect(validateLocatorValidationRequest({ strategy: 'CSS', value: '' }).valid).toBe(false);
      expect(validateLocatorValidationRequest({ strategy: 'CSS', value: 'a'.repeat(1001) }).valid).toBe(false);
    });
  });

  describe('3. Spy Lifecycle State Machine', () => {
    it('should start Object Spy session from internal extension popup', async () => {
      const response = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: {
            tabId: 201,
            targetUrl: 'https://saucedemo.com',
          },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(response.success).toBe(true);
      expect(response.data.status).toBe('INSPECTING');
      expect(response.data.tabId).toBe(201);
      expect(response.data.targetUrl).toBe('https://saucedemo.com');

      const session = await getSpySession();
      expect(session).not.toBeNull();
      expect(session?.status).toBe('INSPECTING');
      expect(session?.tabId).toBe(201);
    });

    it('should reject starting Object Spy on restricted browser URLs', async () => {
      const response = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: {
            tabId: 201,
            targetUrl: 'chrome://settings',
          },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(response.success).toBe(false);
      expect(response.error.code).toBe('SPY_INELIGIBLE_PAGE');
    });

    it('should allow idempotent start on the same tab', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const secondStart = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(secondStart.success).toBe(true);
      expect(secondStart.data.tabId).toBe(201);
      expect(secondStart.data.status).toBe('INSPECTING');
    });

    it('should reject starting spy when another tab already has an active spy session', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const secondTabStart = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 202, targetUrl: 'https://saucedemo.com/inventory.html' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(secondTabStart.success).toBe(false);
      expect(secondTabStart.error.code).toBe('INVALID_STATE_TRANSITION');
    });

    it('should pause and resume active inspection session', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Pause
      const pauseRes = await dispatchMessage(
        { type: 'SPY_PAUSE' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(pauseRes.success).toBe(true);
      expect(pauseRes.status).toBe('PAUSED');

      let session = await getSpySession();
      expect(session?.status).toBe('PAUSED');

      // Resume
      const resumeRes = await dispatchMessage(
        { type: 'SPY_RESUME' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(resumeRes.success).toBe(true);
      expect(resumeRes.status).toBe('INSPECTING');

      session = await getSpySession();
      expect(session?.status).toBe('INSPECTING');
    });

    it('should stop spy session and clear active state', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const stopRes = await dispatchMessage(
        { type: 'SPY_STOP' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(stopRes.success).toBe(true);

      const session = await getSpySession();
      expect(session).toBeNull();
    });
  });

  describe('4. Mutual Exclusion with Web Recorder', () => {
    it('should reject starting Object Spy when Web Recorder is actively RECORDING', async () => {
      // Start recording on tab 101
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Attempt to start spy
      const spyRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(spyRes.success).toBe(false);
      expect(spyRes.error.code).toBe('SPY_CONFLICT_RECORDING');
      expect(spyRes.error.message).toContain('Cannot start Object Spy while Web Recorder is actively recording');
    });

    it('should reject starting Web Recorder when Object Spy is actively INSPECTING', async () => {
      // Start spy on tab 201
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Attempt to start recorder
      const recRes = await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(recRes.success).toBe(false);
      expect(recRes.error.code).toBe('INVALID_STATE_TRANSITION');
      expect(recRes.error.message).toContain('Cannot start recording while Object Spy is inspecting');
    });

    it('should permit starting Object Spy when Web Recorder is PAUSED', async () => {
      // Start recording and pause it
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Attempt to start spy
      const spyRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(spyRes.success).toBe(true);
      expect(spyRes.data.status).toBe('INSPECTING');
    });

    it('should reject RECORDER_RESUME when Object Spy is actively INSPECTING (SW-02)', async () => {
      // 1. Start recorder and pause it
      await dispatchMessage(
        {
          type: 'RECORDER_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      await dispatchMessage(
        { type: 'RECORDER_PAUSE' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // 2. Start Spy
      const spyRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(spyRes.success).toBe(true);

      // 3. Attempt RECORDER_RESUME while Spy is actively inspecting
      const resumeRes = await dispatchMessage(
        { type: 'RECORDER_RESUME' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(resumeRes.success).toBe(false);
      expect(resumeRes.error.code).toBe('RECORDER_CONFLICT_SPY');
      expect(resumeRes.error.message).toContain('Cannot resume Web Recorder while Object Spy is actively inspecting');

      // Verify sessions were not altered
      const buffer = await getSessionBuffer();
      expect(buffer?.status).toBe('PAUSED');
      const spySession = await getSpySession();
      expect(spySession?.status).toBe('INSPECTING');
    });

    it('should reject SPY_RESUME when Web Recorder is actively RECORDING (SW-02)', async () => {
      // 1. Start spy and pause it
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      await dispatchMessage(
        { type: 'SPY_PAUSE' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // 2. Force recorder into RECORDING state
      await saveSessionBuffer({
        sessionId: 'rec_sess_force',
        tabId: 101,
        targetUrl: 'https://saucedemo.com',
        status: 'RECORDING',
        steps: [],
        startedAt: new Date().toISOString(),
        lastUpdatedAt: new Date().toISOString(),
        sequenceCounter: 0,
      });

      // 3. Attempt SPY_RESUME
      const spyResumeRes = await dispatchMessage(
        { type: 'SPY_RESUME' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(spyResumeRes.success).toBe(false);
      expect(spyResumeRes.error.code).toBe('SPY_CONFLICT_RECORDING');
      expect(spyResumeRes.error.message).toContain('Cannot resume Object Spy while Web Recorder is actively recording');

      // Verify sessions were not corrupted
      const spySession = await getSpySession();
      expect(spySession?.status).toBe('PAUSED');
    });

    it('should permit RECORDER_RESUME after Object Spy is stopped (SW-02)', async () => {
      // Recorder paused + Spy inspecting
      await saveSessionBuffer({
        sessionId: 'rec_sess_test',
        tabId: 101,
        targetUrl: 'https://saucedemo.com',
        status: 'PAUSED',
        steps: [],
        startedAt: new Date().toISOString(),
        lastUpdatedAt: new Date().toISOString(),
        sequenceCounter: 0,
      });
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 101, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Stop Spy
      await dispatchMessage(
        { type: 'SPY_STOP' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Resume Recorder
      const resumeRes = await dispatchMessage(
        { type: 'RECORDER_RESUME' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(resumeRes.success).toBe(true);
      expect(resumeRes.status).toBe('RECORDING');
    });
  });

  describe('5. Strict Privacy & Sensitive Field Scrubbing', () => {
    it('should strictly scrub textPreview for sensitive element selections', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const sensitiveMeta = {
        tagName: 'INPUT',
        role: 'textbox',
        accessibleName: 'Password',
        textPreview: 'super_secret_password_123',
        id: 'password',
        name: 'password',
        type: 'password',
        labelText: 'Password',
        placeholder: 'Enter password',
        alt: '',
        title: '',
        testId: 'password',
        className: 'input_error form_input',
        visible: true,
        enabled: true,
        isSensitive: true,
      } as InspectedElementMetadata;

      const candidates: LocatorCandidate[] = [
        {
          strategy: 'CSS',
          value: '#password',
          score: 60,
          matchCount: 1,
          isUnique: true,
          isValid: true,
          enabled: true,
          priority: 1,
        },
      ];

      // Dispatch SPY_ELEMENT_SELECTED from inspected tab
      const selectRes = await dispatchMessage(
        {
          type: 'SPY_ELEMENT_SELECTED',
          payload: {
            metadata: sensitiveMeta,
            candidates,
            suggestedName: 'txt_password',
          },
        },
        { tab: { id: 201, url: 'https://saucedemo.com' } as any }
      );

      expect(selectRes.success).toBe(true);

      const session = await getSpySession();
      expect(session).not.toBeNull();
      expect(session?.status).toBe('ELEMENT_SELECTED');
      expect(session?.selectedElement?.isSensitive).toBe(true);
      // Value must be scrubbed to empty string
      expect(session?.selectedElement?.textPreview).toBe('');
      expect(session?.suggestedName).toBe('txt_password');
    });

    it('should clear selection and return to INSPECTING on SPY_CLEAR_SELECTION', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const meta = {
        tagName: 'BUTTON',
        role: 'button',
        accessibleName: 'Submit',
        textPreview: 'Submit',
        id: 'submit-btn',
        name: 'submit',
        type: 'submit',
        labelText: '',
        placeholder: '',
        alt: '',
        title: '',
        testId: 'submit',
        className: 'btn',
        visible: true,
        enabled: true,
        isSensitive: false,
      } as InspectedElementMetadata;

      await dispatchMessage(
        {
          type: 'SPY_ELEMENT_SELECTED',
          payload: { metadata: meta, candidates: [], suggestedName: 'btn_submit' },
        },
        { tab: { id: 201, url: 'https://saucedemo.com' } as any }
      );

      let session = await getSpySession();
      expect(session?.status).toBe('ELEMENT_SELECTED');

      const clearRes = await dispatchMessage(
        { type: 'SPY_CLEAR_SELECTION' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );
      expect(clearRes.success).toBe(true);
      expect(clearRes.status).toBe('INSPECTING');

      session = await getSpySession();
      expect(session?.status).toBe('INSPECTING');
      expect(session?.selectedElement).toBeNull();
    });

    it('should independently sanitize sensitive fields even if client falsely claims isSensitive: false (SW-04)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      // Sender payload maliciously or mistakenly sets isSensitive: false with sensitive field name/type
      const forgedMeta = {
        tagName: 'INPUT',
        role: 'textbox',
        accessibleName: 'API Secret Key',
        textPreview: 'sk_live_1234567890abcdef',
        id: 'apiKeyInput',
        name: 'api_key',
        type: 'text',
        labelText: 'API Key',
        placeholder: 'Enter your API key',
        alt: '',
        title: '',
        testId: 'api-key',
        className: 'form-control',
        visible: true,
        enabled: true,
        isSensitive: false, // Forged / untrusted client claim
      } as InspectedElementMetadata;

      const selectRes = await dispatchMessage(
        {
          type: 'SPY_ELEMENT_SELECTED',
          payload: {
            metadata: forgedMeta,
            candidates: [],
            suggestedName: 'txt_api_key',
          },
        },
        { tab: { id: 201, url: 'https://saucedemo.com' } as any }
      );

      expect(selectRes.success).toBe(true);

      const session = await getSpySession();
      expect(session?.selectedElement?.isSensitive).toBe(true);
      // textPreview must be scrubbed by service worker independent sanitization
      expect(session?.selectedElement?.textPreview).toBe('');
    });

    it('should identify national identifiers, tax IDs, and authorization tokens under SENSITIVE_FIELD_REGEX (VAL-01)', () => {
      expect(SENSITIVE_FIELD_REGEX.test('tax_id')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('tax-id')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('ein')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('national_id')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('national-id')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('bearer_token')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('auth_token')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('ssn')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('cvv')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('credit_card')).toBe(true);
      expect(SENSITIVE_FIELD_REGEX.test('password')).toBe(true);

      // Non-sensitive fields must not trigger false positives
      expect(SENSITIVE_FIELD_REGEX.test('username')).toBe(false);
      expect(SENSITIVE_FIELD_REGEX.test('firstName')).toBe(false);
      expect(SENSITIVE_FIELD_REGEX.test('emailAddress')).toBe(false);
      expect(SENSITIVE_FIELD_REGEX.test('quantity')).toBe(false);
      expect(SENSITIVE_FIELD_REGEX.test('zipcode')).toBe(false);
    });
  });

  describe('6. Cross-Tab Security & Origin Enforcement', () => {
    it('should reject SPY_START from unauthorized origins', async () => {
      const response = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { origin: 'https://malicious-website.com' }
      );

      expect(response.success).toBe(false);
      expect(response.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject element selection from a tab other than active spy tab', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const rogueTabRes = await dispatchMessage(
        {
          type: 'SPY_ELEMENT_SELECTED',
          payload: {
            metadata: { tagName: 'BUTTON', visible: true, enabled: true },
            candidates: [],
          },
        },
        { tab: { id: 999, url: 'https://rogue-site.com' } as any }
      );

      expect(rogueTabRes.success).toBe(false);
      expect(rogueTabRes.error).toContain('Unauthorized tab');
    });

    it('should allow SPY_START from paired OpenAutomate WebApp origin', async () => {
      // Register paired context
      const pairing: ActivePairingContext = {
        pairingId: 'pair_test_123',
        origin: 'http://localhost:5173',
        projectId: 'proj_demo_1',
        pairedAt: Date.now(),
      };
      await saveActivePairing(pairing);

      const response = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { origin: 'http://localhost:5173' }
      );

      expect(response.success).toBe(true);
      expect(response.data.status).toBe('INSPECTING');
      expect(response.data.pairedProjectId).toBe('proj_demo_1');
    });

    it('should reject SPY_PAUSE from untrusted external origin (SW-01)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const pauseRes = await dispatchMessage(
        { type: 'SPY_PAUSE' },
        { origin: 'https://evil-attacker.com' }
      );

      expect(pauseRes.success).toBe(false);
      expect(pauseRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject SPY_RESUME from untrusted external origin (SW-01)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const resumeRes = await dispatchMessage(
        { type: 'SPY_RESUME' },
        { origin: 'https://evil-attacker.com' }
      );

      expect(resumeRes.success).toBe(false);
      expect(resumeRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject SPY_GET_STATE from untrusted external origin (SW-01)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const stateRes = await dispatchMessage(
        { type: 'SPY_GET_STATE' },
        { origin: 'https://evil-attacker.com' }
      );

      expect(stateRes.success).toBe(false);
      expect(stateRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject SPY_CLEAR_SELECTION from untrusted external origin (SW-01)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const clearRes = await dispatchMessage(
        { type: 'SPY_CLEAR_SELECTION' },
        { origin: 'https://evil-attacker.com' }
      );

      expect(clearRes.success).toBe(false);
      expect(clearRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject SPY_VALIDATE_LOCATOR from untrusted external origin (SW-01)', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      const validateRes = await dispatchMessage(
        {
          type: 'SPY_VALIDATE_LOCATOR',
          payload: { strategy: 'CSS', value: '#password' },
        },
        { origin: 'https://evil-attacker.com' }
      );

      expect(validateRes.success).toBe(false);
      expect(validateRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject RECORDER_GET_STATE from untrusted external origin (SW-01)', async () => {
      const stateRes = await dispatchMessage(
        { type: 'RECORDER_GET_STATE' },
        { origin: 'https://evil-attacker.com' }
      );

      expect(stateRes.success).toBe(false);
      expect(stateRes.error.code).toBe('UNTRUSTED_ORIGIN');
    });
  });

  describe('7. Tab Closure & Interruption Handling', () => {
    it('should update status to INTERRUPTED when inspected tab is closed', async () => {
      await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { tabId: 201, targetUrl: 'https://saucedemo.com' },
        },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      await updateSpySessionStatus('INTERRUPTED', 'Target tab was closed.');

      const session = await getSpySession();
      expect(session).not.toBeNull();
      expect(session?.status).toBe('INTERRUPTED');
      expect(session?.interruptedReason).toContain('Target tab was closed');
    });
  });

  describe('8. App-Initiated Launch & Automatic Tab Creation', () => {
    const originalChrome = (globalThis as any).chrome;

    afterEach(() => {
      (globalThis as any).chrome = originalChrome;
    });

    it('should automatically create a new tab and start inspection when tabId is omitted', async () => {
      const mockCreate = vi.fn().mockResolvedValue({ id: 555, url: 'https://www.saucedemo.com/' });
      const mockGet = vi.fn().mockResolvedValue({ id: 555, status: 'complete', url: 'https://www.saucedemo.com/' });
      const mockExecuteScript = vi.fn().mockResolvedValue([]);
      const mockQuery = vi.fn().mockResolvedValue([
        { id: 101, url: 'http://localhost:5173/workspace/p1?tab=spy' },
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

      const response = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { targetUrl: 'https://www.saucedemo.com/' },
        },
        { origin: 'http://localhost:5173', tab: { id: 101, url: 'http://localhost:5173/workspace/p1' } as any }
      );

      expect(response.success).toBe(true);
      expect(response.data.status).toBe('INSPECTING');
      expect(response.data.tabId).toBe(555);
      expect(response.data.targetUrl).toBe('https://www.saucedemo.com/');
      expect(mockCreate).toHaveBeenCalledWith({ url: 'https://www.saucedemo.com/', active: true });
      expect(mockExecuteScript).toHaveBeenCalledWith({
        target: { tabId: 555 },
        files: ['content/spy-agent.js'],
      });

      // Verify broadcast to paired webapp
      expect(mockSendMessage).toHaveBeenCalledWith(101, expect.objectContaining({
        type: 'SPY_STATE_UPDATE',
        payload: expect.objectContaining({
          status: 'INSPECTING',
          tabId: 555,
        }),
      }));
    });

    it('should reject non-http/https schemes when launching Object Spy', async () => {
      const ftpRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { targetUrl: 'ftp://ftp.example.com/file' },
        },
        { origin: 'http://localhost:5173' }
      );
      expect(ftpRes.success).toBe(false);
      expect(ftpRes.error.code).toBe('SPY_INELIGIBLE_PAGE');

      const jsRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { targetUrl: 'javascript:alert(1)' },
        },
        { origin: 'http://localhost:5173' }
      );
      expect(jsRes.success).toBe(false);
      expect(jsRes.error.code).toBe('SPY_INELIGIBLE_PAGE');
    });

    it('should reject malformed URLs when launching Object Spy', async () => {
      const malformedRes = await dispatchMessage(
        {
          type: 'SPY_START',
          payload: { targetUrl: 'not_a_valid_url' },
        },
        { origin: 'http://localhost:5173' }
      );
      expect(malformedRes.success).toBe(false);
      expect(malformedRes.error.code).toBe('INVALID_URL');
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
          type: 'SPY_START',
          payload: { targetUrl: 'https://www.saucedemo.com/' },
        },
        { origin: 'http://localhost:5173' }
      );

      expect(res.success).toBe(false);
      expect(res.error.code).toBe('TAB_CREATE_FAILED');
      expect(res.error.message).toContain('Browser permission denied');
    });
  });
});
