import { beforeEach, describe, expect, it } from 'vitest';
import {
  generateNonce,
  handleServiceWorkerMessage,
  isInternalExtensionSender,
} from '../background/service-worker';
import { PROTOCOL_VERSION } from '../common/constants';
import {
  _resetMemoryStore,
  addApprovedOrigin,
  clearActivePairing,
  clearPendingChallenge,
  getActivePairing,
  getPendingChallenge,
  saveActivePairing,
  savePendingChallenge,
} from '../common/storage';
import type { ErrorPayload, ProtocolMessageEnvelope } from '../common/types';
import { validateProtocolEnvelope } from '../common/validation';

describe('Phase E2 Security Audit & Negative Tests', () => {
  beforeEach(async () => {
    _resetMemoryStore();
  });

  // Helper to execute handleServiceWorkerMessage with a Promise response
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

  describe('1. Origin and Sender Trust Enforcement', () => {
    it('should reject untrusted origin attempting pairing', async () => {
      const untrustedEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_untrusted_1',
        timestamp: Date.now(),
        payload: { projectId: 'proj_test' },
      };

      const response = await dispatchMessage(
        { ...untrustedEnvelope, origin: 'http://attacker.com' },
        { origin: 'http://attacker.com' }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject origin spoofing when payload origin contradicts browser sender.origin', async () => {
      const spoofEnvelope: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_spoof_1',
        timestamp: Date.now(),
        payload: { projectId: 'proj_test' },
      };

      // Attacker running on evil.com claims to be localhost in the payload
      const response = await dispatchMessage(
        { ...spoofEnvelope, origin: 'http://localhost:5173' },
        {
          tab: { id: 1 } as chrome.tabs.Tab,
          origin: 'http://attacker-evil.com',
          url: 'http://attacker-evil.com/app',
        }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('UNTRUSTED_ORIGIN');
      expect((response.payload as ErrorPayload).message).toContain('Origin spoofing detected');
    });

    it('should reject external webapp trying to invoke internal operations (PAIR_APPROVE_INTERNAL)', async () => {
      // Content script or page attempting to invoke internal approval
      const response = await dispatchMessage(
        { type: 'PAIR_APPROVE_INTERNAL' },
        {
          tab: { id: 2 } as chrome.tabs.Tab,
          origin: 'http://localhost:5173',
          url: 'http://localhost:5173/workspace',
        }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('UNAUTHORIZED_INTERNAL_OPERATION');
      expect((response.payload as ErrorPayload).message).toContain('restricted to internal extension views');
    });

    it('should reject external webapp trying to invoke internal maintenance (CLEAR_SESSION_BUFFER)', async () => {
      const response = await dispatchMessage(
        { type: 'CLEAR_SESSION_BUFFER' },
        {
          tab: { id: 2 } as chrome.tabs.Tab,
          origin: 'http://localhost:5173',
        }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('UNAUTHORIZED_INTERNAL_OPERATION');
    });

    it('should allow internal sender from extension popup to execute PAIR_APPROVE_INTERNAL', async () => {
      // Setup a pending challenge
      await savePendingChallenge({
        pairingId: 'pair_int_1',
        origin: 'http://localhost:5173',
        projectId: 'proj_e2',
        challenge: 'nonce_int',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      // Internal sender (popup has no tab, extension origin)
      const internalSender: Partial<chrome.runtime.MessageSender> = {
        url: 'chrome-extension://mock-extension-id/popup/popup.html',
        origin: 'chrome-extension://mock-extension-id',
      };

      const response = await dispatchMessage({ type: 'PAIR_APPROVE_INTERNAL' }, internalSender);

      expect(response.success).toBe(true);
      expect(response.data?.pairingId).toBe('pair_int_1');
      expect(await getActivePairing()).not.toBeNull();
    });
  });

  describe('2. Pairing State Machine & Challenge Integrity', () => {
    it('should reject replayed approval when challenge is already consumed', async () => {
      await savePendingChallenge({
        pairingId: 'pair_consume',
        origin: 'http://localhost:5173',
        challenge: 'nonce_replay',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      const internalSender: Partial<chrome.runtime.MessageSender> = {
        origin: 'chrome-extension://mock-id',
      };

      // First approval succeeds
      const firstRes = await dispatchMessage({ type: 'PAIR_APPROVE_INTERNAL' }, internalSender);
      expect(firstRes.success).toBe(true);

      // Second replayed approval must fail because challenge was consumed and cleared
      const secondRes = await dispatchMessage({ type: 'PAIR_APPROVE_INTERNAL' }, internalSender);
      expect(secondRes.success).toBe(false);
      expect(secondRes.error?.code).toBe('CHALLENGE_EXPIRED');
    });

    it('should reject approval when challenge has expired (TTL exceeded)', async () => {
      const pastTime = Date.now() - 5_000;
      await savePendingChallenge({
        pairingId: 'pair_past',
        origin: 'http://localhost:5173',
        challenge: 'nonce_past',
        requestedAt: pastTime - 60_000,
        expiresAt: pastTime,
      });

      const internalSender: Partial<chrome.runtime.MessageSender> = {
        origin: 'chrome-extension://mock-id',
      };

      const response = await dispatchMessage({ type: 'PAIR_APPROVE_INTERNAL' }, internalSender);
      expect(response.success).toBe(false);
      expect(response.error?.code).toBe('CHALLENGE_EXPIRED');
    });

    it('should reject concurrent pairing from a different origin while challenge is pending', async () => {
      await savePendingChallenge({
        pairingId: 'pair_active_tab',
        origin: 'http://localhost:5173',
        projectId: 'proj_tab1',
        challenge: 'nonce_tab1',
        requestedAt: Date.now(),
        expiresAt: Date.now() + 60_000,
      });

      // Tab from CDAC tries to pair while localhost challenge is pending
      const conflictMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_conflict',
        timestamp: Date.now(),
        payload: { projectId: 'proj_tab2' },
      };

      const response = await dispatchMessage(
        { ...conflictMsg, origin: 'http://egov-oam.pune.cdac.in' },
        { origin: 'http://egov-oam.pune.cdac.in' }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('INVALID_STATE_TRANSITION');
      expect((response.payload as ErrorPayload).message).toContain('Another pairing request is already pending');
    });

    it('should return existing pending challenge idempotently for duplicate requests from the same origin & project', async () => {
      const now = Date.now();
      await savePendingChallenge({
        pairingId: 'pair_idem',
        origin: 'http://localhost:5173',
        projectId: 'proj_idem',
        challenge: 'nonce_idem',
        requestedAt: now,
        expiresAt: now + 50_000,
      });

      const repeatMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_repeat',
        timestamp: Date.now(),
        payload: { projectId: 'proj_idem' },
      };

      const response = await dispatchMessage(
        { ...repeatMsg, origin: 'http://localhost:5173' },
        { origin: 'http://localhost:5173' }
      );

      expect(response.type).toBe('PAIR_PENDING_APPROVAL');
      expect(response.payload.pairingId).toBe('pair_idem');
    });
  });

  describe('3. Project Binding & State Machine Protection', () => {
    it('should reject silent project-switch attempt from an already approved origin while actively paired', async () => {
      // Origin is in approvedOrigins AND currently actively paired to proj_A
      await addApprovedOrigin('http://localhost:5173');
      await saveActivePairing({
        pairingId: 'pair_active_a',
        origin: 'http://localhost:5173',
        projectId: 'proj_A',
        projectName: 'Project A',
        pairedAt: Date.now(),
      });

      // Request to switch to proj_B without unpairing
      const switchMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_switch',
        timestamp: Date.now(),
        payload: { projectId: 'proj_B', projectName: 'Project B' },
      };

      const response = await dispatchMessage(
        { ...switchMsg, origin: 'http://localhost:5173' },
        { origin: 'http://localhost:5173' }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('INVALID_STATE_TRANSITION');
      expect((response.payload as ErrorPayload).message).toContain('Explicitly unpair before switching projects');

      // Verify active pairing remains locked to proj_A
      const active = await getActivePairing();
      expect(active?.projectId).toBe('proj_A');
    });

    it('should allow idempotent pairing request if same origin and same project is already active', async () => {
      await addApprovedOrigin('http://localhost:5173');
      await saveActivePairing({
        pairingId: 'pair_active_same',
        origin: 'http://localhost:5173',
        projectId: 'proj_same',
        pairedAt: 1000,
      });

      const sameMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_same',
        timestamp: Date.now(),
        payload: { projectId: 'proj_same' },
      };

      const response = await dispatchMessage(
        { ...sameMsg, origin: 'http://localhost:5173' },
        { origin: 'http://localhost:5173' }
      );

      expect(response.type).toBe('PAIR_SUCCESS');
      expect(response.payload.pairingId).toBe('pair_active_same');
      expect(response.payload.pairedProjectId).toBe('proj_same');
    });

    it('should reject unpair request from an origin different from active.origin', async () => {
      await saveActivePairing({
        pairingId: 'pair_local',
        origin: 'http://localhost:5173',
        projectId: 'proj_1',
        pairedAt: Date.now(),
      });

      // Third-party or different host tries to unpair localhost session
      const unpairMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'UNPAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_unpair_mal',
        timestamp: Date.now(),
        payload: {},
      };

      const response = await dispatchMessage(
        { ...unpairMsg, origin: 'http://egov-oam.pune.cdac.in' },
        { origin: 'http://egov-oam.pune.cdac.in' }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('UNTRUSTED_ORIGIN');
      expect((response.payload as ErrorPayload).message).toContain('not authorized to unpair');

      // Verify session remains active
      expect(await getActivePairing()).not.toBeNull();
    });

    it('should cleanly unpair when requested by the paired origin', async () => {
      await saveActivePairing({
        pairingId: 'pair_to_kill',
        origin: 'http://localhost:5173',
        projectId: 'proj_1',
        pairedAt: Date.now(),
      });

      const unpairMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'UNPAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_legit_unpair',
        timestamp: Date.now(),
        payload: {},
      };

      const response = await dispatchMessage(
        { ...unpairMsg, origin: 'http://localhost:5173' },
        { origin: 'http://localhost:5173' }
      );

      expect(response.type).toBe('UNPAIR_SUCCESS');
      expect(await getActivePairing()).toBeNull();
    });

    it('should reject unpair request when already unpaired', async () => {
      const unpairMsg: ProtocolMessageEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'UNPAIR_REQUEST',
        version: PROTOCOL_VERSION,
        requestId: 'req_unpair_again',
        timestamp: Date.now(),
        payload: {},
      };

      const response = await dispatchMessage(
        { ...unpairMsg, origin: 'http://localhost:5173' },
        { origin: 'http://localhost:5173' }
      );

      expect(response.type).toBe('ERROR_RESPONSE');
      expect((response.payload as ErrorPayload).code).toBe('INVALID_STATE_TRANSITION');
    });
  });

  describe('4. Message Schema & Source Boundary Validation', () => {
    it('should reject webapp messages with unauthorized types like PAIR_APPROVE_INTERNAL', () => {
      const forgedEnvelope = {
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'PAIR_APPROVE_INTERNAL',
        version: PROTOCOL_VERSION,
        requestId: 'req_forged',
        timestamp: Date.now(),
        payload: {},
      };

      const validation = validateProtocolEnvelope(forgedEnvelope, 'OPENAUTOMATE_WEBAPP');
      expect(validation.valid).toBe(false);
      expect(validation.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
      expect(validation.error?.message).toContain('not authorized for source \'OPENAUTOMATE_WEBAPP\'');
    });

    it('should reject extension messages with unauthorized types', () => {
      const forgedEnvelope = {
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'PAIR_REQUEST', // PAIR_REQUEST is a client->extension request, not extension response
        version: PROTOCOL_VERSION,
        requestId: 'req_forged_ext',
        timestamp: Date.now(),
        payload: {},
      };

      const validation = validateProtocolEnvelope(forgedEnvelope, 'OPENAUTOMATE_EXTENSION');
      expect(validation.valid).toBe(false);
      expect(validation.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
      expect(validation.error?.message).toContain('not authorized for source \'OPENAUTOMATE_EXTENSION\'');
    });
  });
});

