import { beforeEach, describe, expect, it } from 'vitest';
import {
  _resetMemoryStore,
  addApprovedOrigin,
  clearActivePairing,
  clearPendingChallenge,
  getActivePairing,
  getApprovedOrigins,
  getPendingChallenge,
  isOriginApproved,
  removeApprovedOrigin,
  saveActivePairing,
  savePendingChallenge,
} from '../common/storage';
import type { ActivePairingContext, PendingPairingChallenge } from '../common/types';

describe('E2 Pairing State Machine & Storage Tests', () => {
  beforeEach(() => {
    _resetMemoryStore();
  });

  describe('Approved Origins Whitelist', () => {
    it('should initially have an empty approved origins list', async () => {
      const origins = await getApprovedOrigins();
      expect(origins).toEqual([]);
      expect(await isOriginApproved('http://localhost:5173')).toBe(false);
    });

    it('should add and check approved origins idempotently', async () => {
      await addApprovedOrigin('http://localhost:5173');
      await addApprovedOrigin('http://localhost:5173'); // duplicate add

      const origins = await getApprovedOrigins();
      expect(origins.length).toBe(1);
      expect(origins[0]).toBe('http://localhost:5173');
      expect(await isOriginApproved('http://localhost:5173')).toBe(true);
    });

    it('should remove approved origins on revocation', async () => {
      await addApprovedOrigin('http://localhost:5173');
      await addApprovedOrigin('http://egov-oam.pune.cdac.in');

      await removeApprovedOrigin('http://localhost:5173');

      expect(await isOriginApproved('http://localhost:5173')).toBe(false);
      expect(await isOriginApproved('http://egov-oam.pune.cdac.in')).toBe(true);
    });
  });

  describe('Ephemeral Pending Pairing Challenge Lifecycle', () => {
    it('should return null when no challenge is pending', async () => {
      const challenge = await getPendingChallenge();
      expect(challenge).toBeNull();
    });

    it('should save and retrieve an active pending challenge', async () => {
      const now = Date.now();
      const challenge: PendingPairingChallenge = {
        pairingId: 'pair_123',
        origin: 'http://localhost:5173',
        projectId: 'proj_demo',
        challenge: 'nonce_abc',
        requestedAt: now,
        expiresAt: now + 60_000,
      };

      await savePendingChallenge(challenge);

      const retrieved = await getPendingChallenge();
      expect(retrieved).not.toBeNull();
      expect(retrieved?.pairingId).toBe('pair_123');
      expect(retrieved?.challenge).toBe('nonce_abc');
    });

    it('should automatically reject and purge an expired challenge (TTL exceeded)', async () => {
      const pastTime = Date.now() - 5_000;
      const expiredChallenge: PendingPairingChallenge = {
        pairingId: 'pair_expired',
        origin: 'http://localhost:5173',
        challenge: 'nonce_expired',
        requestedAt: pastTime - 60_000,
        expiresAt: pastTime, // expired 5 seconds ago
      };

      await savePendingChallenge(expiredChallenge);

      // Retrieval must detect expiration, purge, and return null
      const retrieved = await getPendingChallenge();
      expect(retrieved).toBeNull();
    });

    it('should clear pending challenge on explicit rejection or cancellation', async () => {
      const now = Date.now();
      const challenge: PendingPairingChallenge = {
        pairingId: 'pair_to_clear',
        origin: 'http://localhost:5173',
        challenge: 'nonce_temp',
        requestedAt: now,
        expiresAt: now + 60_000,
      };

      await savePendingChallenge(challenge);
      expect(await getPendingChallenge()).not.toBeNull();

      await clearPendingChallenge();
      expect(await getPendingChallenge()).toBeNull();
    });
  });

  describe('Active Pairing Context Management', () => {
    it('should start in UNPAIRED state', async () => {
      const active = await getActivePairing();
      expect(active).toBeNull();
    });

    it('should transition to PAIRED upon saving active pairing', async () => {
      const pairing: ActivePairingContext = {
        pairingId: 'pair_confirmed_456',
        origin: 'http://egov-oam.pune.cdac.in',
        projectId: 'proj_cdac',
        projectName: 'CDAC e-Gov Suite',
        pairedAt: Date.now(),
      };

      await saveActivePairing(pairing);

      const active = await getActivePairing();
      expect(active).not.toBeNull();
      expect(active?.pairingId).toBe('pair_confirmed_456');
      expect(active?.origin).toBe('http://egov-oam.pune.cdac.in');
      expect(active?.projectId).toBe('proj_cdac');
    });

    it('should transition to UNPAIRED upon unpairing', async () => {
      const pairing: ActivePairingContext = {
        pairingId: 'pair_to_unpair',
        origin: 'http://localhost:5173',
        pairedAt: Date.now(),
      };

      await saveActivePairing(pairing);
      expect(await getActivePairing()).not.toBeNull();

      await clearActivePairing();
      expect(await getActivePairing()).toBeNull();
    });
  });
});

