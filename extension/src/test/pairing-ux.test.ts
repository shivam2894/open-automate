import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  clearPairingIndicator,
  handleServiceWorkerMessage,
  setPendingPairingIndicator,
  tryOpenExtensionPopup,
} from '../background/service-worker';
import { PROTOCOL_VERSION } from '../common/constants';
import {
  _resetMemoryStore,
  clearActivePairing,
  clearPendingChallenge,
  getActivePairing,
  getPendingChallenge,
  saveActivePairing,
  savePendingChallenge,
} from '../common/storage';
import type { ProtocolMessageEnvelope } from '../common/types';

describe('Phase E2/E3 Enhancement: Improved First-Time Extension Pairing UX', () => {
  const originalChrome = (globalThis as any).chrome;

  beforeEach(() => {
    _resetMemoryStore();
  });

  afterEach(() => {
    (globalThis as any).chrome = originalChrome;
  });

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

  describe('1. Programmatic Popup Opening & Fallback Handling', () => {
    it('should attempt to open extension popup when chrome.action.openPopup is supported', async () => {
      const mockOpenPopup = vi.fn().mockResolvedValue(undefined);
      const mockGetCurrent = vi.fn().mockResolvedValue({ id: 10 });

      (globalThis as any).chrome = {
        action: {
          openPopup: mockOpenPopup,
        },
        windows: {
          getCurrent: mockGetCurrent,
        },
      };

      const result = await tryOpenExtensionPopup();
      expect(result).toBe(true);
      expect(mockOpenPopup).toHaveBeenCalledWith({ windowId: 10 });
    });

    it('should gracefully handle openPopup rejection (e.g., user-gesture required or unsupported context)', async () => {
      const mockOpenPopup = vi.fn().mockRejectedValue(new Error('Failed to open popup without user gesture'));

      (globalThis as any).chrome = {
        action: {
          openPopup: mockOpenPopup,
        },
      };

      const result = await tryOpenExtensionPopup();
      expect(result).toBe(false);
    });

    it('should safely return false when chrome.action or openPopup is undefined', async () => {
      (globalThis as any).chrome = {};
      const result = await tryOpenExtensionPopup();
      expect(result).toBe(false);
    });
  });

  describe('2. Pending Pairing Indicator (Badge & Tooltip) Management', () => {
    it('should set PAIR badge and informative tooltip when pairing is pending', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSetBadgeBackgroundColor = vi.fn().mockResolvedValue(undefined);
      const mockSetTitle = vi.fn().mockResolvedValue(undefined);

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setBadgeBackgroundColor: mockSetBadgeBackgroundColor,
          setTitle: mockSetTitle,
        },
      };

      await setPendingPairingIndicator('http://localhost:5173');

      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: 'PAIR' });
      expect(mockSetBadgeBackgroundColor).toHaveBeenCalledWith({ color: '#0d9488' });
      expect(mockSetTitle).toHaveBeenCalledWith({
        title: 'OpenAutomate — Pairing request waiting from http://localhost:5173',
      });
    });

    it('should clear badge and reset tooltip to default when indicator is cleared', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSetTitle = vi.fn().mockResolvedValue(undefined);

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setTitle: mockSetTitle,
        },
      };

      await clearPairingIndicator();

      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: '' });
      expect(mockSetTitle).toHaveBeenCalledWith({ title: 'OpenAutomate Recorder & Spy' });
    });
  });

  describe('3. PAIR_REQUEST Lifecycle & Fallback Activation', () => {
    it('should receive PAIR_REQUEST, set indicator badge/tooltip, and attempt popup opening', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSetBadgeBackgroundColor = vi.fn().mockResolvedValue(undefined);
      const mockSetTitle = vi.fn().mockResolvedValue(undefined);
      const mockOpenPopup = vi.fn().mockResolvedValue(undefined);

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setBadgeBackgroundColor: mockSetBadgeBackgroundColor,
          setTitle: mockSetTitle,
          openPopup: mockOpenPopup,
        },
        tabs: {
          query: vi.fn().mockResolvedValue([]),
        },
      };

      const requestEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_pair_1',
        timestamp: Date.now(),
        payload: { projectId: 'proj_test', projectName: 'Test Project' },
      };

      const response = await dispatchMessage(requestEnvelope, {
        origin: 'http://localhost:5173',
      });

      expect(response.type).toBe('PAIR_PENDING_APPROVAL');
      expect(response.payload.message).toContain('Please click the OpenAutomate extension icon');

      // Verify indicator was set
      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: 'PAIR' });
      expect(mockSetTitle).toHaveBeenCalledWith(
        expect.objectContaining({
          title: expect.stringContaining('http://localhost:5173'),
        })
      );

      // Verify popup opening was attempted
      expect(mockOpenPopup).toHaveBeenCalled();

      // Verify challenge was saved with TTL
      const pending = await getPendingChallenge();
      expect(pending).not.toBeNull();
      expect(pending?.origin).toBe('http://localhost:5173');
      expect(pending?.projectId).toBe('proj_test');
    });

    it('should require explicit user acceptance (cannot be auto-accepted without PAIR_APPROVE_INTERNAL)', async () => {
      const requestEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_pair_2',
        timestamp: Date.now(),
        payload: { projectId: 'proj_test' },
      };

      await dispatchMessage(requestEnvelope, { origin: 'http://localhost:5173' });

      // Extension must remain UNPAIRED until user explicitly approves
      const active = await getActivePairing();
      expect(active).toBeNull();

      const pending = await getPendingChallenge();
      expect(pending).not.toBeNull();
    });
  });

  describe('4. Approval, Rejection, Cancellation, Expiry & Retry', () => {
    it('should clear indicator and broadcast PAIR_SUCCESS upon explicit user acceptance', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSetTitle = vi.fn().mockResolvedValue(undefined);
      const mockSendMessage = vi.fn().mockResolvedValue({ success: true });

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setTitle: mockSetTitle,
        },
        tabs: {
          query: vi.fn().mockResolvedValue([
            { id: 101, url: 'http://localhost:5173/workspace' },
          ]),
          sendMessage: mockSendMessage,
        },
      };

      // Create pending challenge
      await savePendingChallenge({
        pairingId: 'p_123',
        origin: 'http://localhost:5173',
        projectId: 'proj_test',
        projectName: 'Test Project',
        challenge: 'nonce_abc',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      // Internal user approves from popup
      const approveRes = await dispatchMessage(
        { type: 'PAIR_APPROVE_INTERNAL' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(approveRes.success).toBe(true);

      // Verify active pairing established
      const active = await getActivePairing();
      expect(active).not.toBeNull();
      expect(active?.origin).toBe('http://localhost:5173');

      // Verify pending challenge and indicator cleared
      expect(await getPendingChallenge()).toBeNull();
      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: '' });

      // Verify broadcast to paired webapp
      expect(mockSendMessage).toHaveBeenCalledWith(101, expect.objectContaining({
        type: 'PAIR_SUCCESS',
        payload: expect.objectContaining({
          pairedOrigin: 'http://localhost:5173',
          pairedProjectId: 'proj_test',
        }),
      }));
    });

    it('should clear indicator and broadcast PAIR_REJECTED upon user rejection', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSendMessage = vi.fn().mockResolvedValue({ success: true });

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setTitle: vi.fn().mockResolvedValue(undefined),
        },
        tabs: {
          query: vi.fn().mockResolvedValue([
            { id: 101, url: 'http://localhost:5173/workspace' },
          ]),
          sendMessage: mockSendMessage,
        },
      };

      await savePendingChallenge({
        pairingId: 'p_reject',
        origin: 'http://localhost:5173',
        challenge: 'nonce_rej',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      const rejectRes = await dispatchMessage(
        { type: 'PAIR_REJECT_INTERNAL' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(rejectRes.success).toBe(true);
      expect(await getActivePairing()).toBeNull();
      expect(await getPendingChallenge()).toBeNull();
      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: '' });

      // Verify broadcast of rejection
      expect(mockSendMessage).toHaveBeenCalledWith(101, expect.objectContaining({
        type: 'PAIR_REJECTED',
      }));
    });

    it('should allow user cancellation of pending request via UNPAIR_REQUEST and clear indicator', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setTitle: vi.fn().mockResolvedValue(undefined),
        },
        tabs: {
          query: vi.fn().mockResolvedValue([]),
        },
      };

      await savePendingChallenge({
        pairingId: 'p_cancel',
        origin: 'http://localhost:5173',
        challenge: 'nonce_cancel',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      const cancelEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'UNPAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_cancel_1',
        timestamp: Date.now(),
        payload: {},
      };

      const cancelRes = await dispatchMessage(cancelEnvelope, {
        origin: 'http://localhost:5173',
      });

      expect(cancelRes.type).toBe('UNPAIR_SUCCESS');
      expect(await getPendingChallenge()).toBeNull();
      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: '' });
    });

    it('should cleanly cancel pending challenge via PAIR_CANCEL without invalidating existing active session', async () => {
      const mockSetBadgeText = vi.fn().mockResolvedValue(undefined);
      const mockSendMessage = vi.fn().mockResolvedValue({ success: true });

      (globalThis as any).chrome = {
        action: {
          setBadgeText: mockSetBadgeText,
          setTitle: vi.fn().mockResolvedValue(undefined),
        },
        tabs: {
          query: vi.fn().mockResolvedValue([{ id: 202, url: 'http://localhost:5173/workspace' }]),
          sendMessage: mockSendMessage,
        },
      };

      // Set existing active pairing
      await saveActivePairing({
        pairingId: 'p_exist',
        origin: 'http://localhost:5173',
        projectId: 'proj_existing',
        pairedAt: Date.now() - 10000,
      });

      // User creates a pending re-pairing challenge for a different project
      await savePendingChallenge({
        pairingId: 'p_re_pair',
        origin: 'http://localhost:5173',
        projectId: 'proj_new',
        challenge: 'nonce_new',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      // User cancels via PAIR_CANCEL
      const cancelEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_CANCEL',
        version: PROTOCOL_VERSION,
        requestId: 'req_cancel_pair',
        timestamp: Date.now(),
        payload: {},
      };

      const cancelRes = await dispatchMessage(cancelEnvelope, {
        origin: 'http://localhost:5173',
      });

      expect(cancelRes.type).toBe('PAIRING_STATUS_RESPONSE');
      expect(cancelRes.payload.status).toBe('PAIRED');
      expect(cancelRes.payload.pairedProjectId).toBe('proj_existing');

      // Pending challenge cleared
      expect(await getPendingChallenge()).toBeNull();
      expect(mockSetBadgeText).toHaveBeenCalledWith({ text: '' });

      // Existing active pairing MUST remain intact!
      const active = await getActivePairing();
      expect(active).not.toBeNull();
      expect(active?.projectId).toBe('proj_existing');
    });

    it('should reject approval when challenge is expired and allow clean retry', async () => {
      const past = Date.now() - 5000;
      await savePendingChallenge({
        pairingId: 'p_expired',
        origin: 'http://localhost:5173',
        challenge: 'nonce_exp',
        requestedAt: past - 60_000,
        expiresAt: past,
      });

      // Attempting to approve expired challenge must fail
      const approveRes = await dispatchMessage(
        { type: 'PAIR_APPROVE_INTERNAL' },
        { url: 'chrome-extension://test-id/popup/popup.html' }
      );

      expect(approveRes.success).toBe(false);
      expect(approveRes.error.code).toBe('CHALLENGE_EXPIRED');

      // Subsequent retry should succeed in issuing a new challenge
      const retryEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_retry_1',
        timestamp: Date.now(),
        payload: { projectId: 'proj_retry' },
      };

      const retryRes = await dispatchMessage(retryEnvelope, {
        origin: 'http://localhost:5173',
      });

      expect(retryRes.type).toBe('PAIR_PENDING_APPROVAL');
      const newPending = await getPendingChallenge();
      expect(newPending).not.toBeNull();
      expect(newPending?.projectId).toBe('proj_retry');
    });
  });
});
