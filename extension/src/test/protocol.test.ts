import { describe, expect, it } from 'vitest';
import { MAX_MESSAGE_PAYLOAD_BYTES, PROTOCOL_VERSION } from '../common/constants';
import { isTrustedOrigin, isValidProjectId, validateProtocolEnvelope } from '../common/validation';

describe('E2 Pairing Protocol & Schema Validation Tests', () => {
  describe('Origin Trust Verification', () => {
    it('should trust standard localhost development origins', () => {
      expect(isTrustedOrigin('http://localhost:5173')).toBe(true);
      expect(isTrustedOrigin('http://localhost:3000')).toBe(true);
      expect(isTrustedOrigin('http://localhost:8080')).toBe(true);
      expect(isTrustedOrigin('http://127.0.0.1:5173')).toBe(true);
      expect(isTrustedOrigin('http://127.0.0.1:8080')).toBe(true);
    });

    it('should trust CDAC deployment origins', () => {
      expect(isTrustedOrigin('http://egov-oam.pune.cdac.in')).toBe(true);
      expect(isTrustedOrigin('https://egov-oam.pune.cdac.in')).toBe(true);
      expect(isTrustedOrigin('http://egov-oam.pune.cdac.in:8080')).toBe(true);
    });

    it('should strictly reject untrusted, third-party or spoofed origins', () => {
      expect(isTrustedOrigin('http://attacker.com')).toBe(false);
      expect(isTrustedOrigin('http://localhost.attacker.com')).toBe(false);
      expect(isTrustedOrigin('http://egov-oam.pune.cdac.in.evil.com')).toBe(false);
      expect(isTrustedOrigin('https://google.com')).toBe(false);
      expect(isTrustedOrigin('file:///Users/shivam')).toBe(false);
      expect(isTrustedOrigin('')).toBe(false);
    });
  });

  describe('Project ID Format Verification', () => {
    it('should accept valid alphanumeric, hyphenated, and underscored project IDs', () => {
      expect(isValidProjectId('proj_123')).toBe(true);
      expect(isValidProjectId('project-alpha-beta')).toBe(true);
      expect(isValidProjectId('Project1234')).toBe(true);
      expect(isValidProjectId(undefined)).toBe(true); // Optional
    });

    it('should reject malformed project IDs with illegal characters or excessive length', () => {
      expect(isValidProjectId('proj with spaces')).toBe(false);
      expect(isValidProjectId('proj<script>')).toBe(false);
      expect(isValidProjectId('proj/../../traversal')).toBe(false);
      expect(isValidProjectId('a'.repeat(65))).toBe(false); // Max 64
    });
  });

  describe('Message Envelope Schema Validation', () => {
    const validEnvelope = {
      source: 'OPENAUTOMATE_WEBAPP',
      type: 'PAIR_REQUEST',
      version: PROTOCOL_VERSION,
      requestId: 'req_123',
      timestamp: Date.now(),
      payload: {
        projectId: 'proj_alpha',
        projectName: 'Alpha Test',
      },
    };

    it('should accept valid protocol envelopes', () => {
      const result = validateProtocolEnvelope(validEnvelope, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(true);
      expect(result.envelope).toBeDefined();
      expect(result.error).toBeUndefined();
    });

    it('should authorize all recorder lifecycle message types from OPENAUTOMATE_WEBAPP', () => {
      const recorderActions = [
        'RECORDER_START',
        'RECORDER_PAUSE',
        'RECORDER_RESUME',
        'RECORDER_STOP',
        'RECORDER_DISCARD',
        'RECORDER_GET_STATE',
      ] as const;

      for (const action of recorderActions) {
        const envelope = {
          ...validEnvelope,
          type: action,
          payload: action === 'RECORDER_START' ? { targetUrl: 'https://example.com' } : {},
        };
        const result = validateProtocolEnvelope(envelope, 'OPENAUTOMATE_WEBAPP');
        expect(result.valid, `Expected ${action} to be valid from OPENAUTOMATE_WEBAPP`).toBe(true);
        expect(result.error).toBeUndefined();
      }
    });

    it('should reject non-object messages', () => {
      const result = validateProtocolEnvelope('invalid string', 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
    });

    it('should reject messages from wrong source', () => {
      const wrongSource = { ...validEnvelope, source: 'OPENAUTOMATE_EXTENSION' };
      const result = validateProtocolEnvelope(wrongSource, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
      expect(result.error?.message).toContain('expected \'OPENAUTOMATE_WEBAPP\'');
    });

    it('should reject messages with unsupported protocol version', () => {
      const wrongVersion = { ...validEnvelope, version: '2.0.0' };
      const result = validateProtocolEnvelope(wrongVersion, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('INVALID_PROTOCOL_VERSION');
    });

    it('should reject unrecognized message types', () => {
      const unknownType = { ...validEnvelope, type: 'UNKNOWN_COMMAND' };
      const result = validateProtocolEnvelope(unknownType, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
      expect(result.error?.message).toContain('Unrecognized or invalid message type');
    });

    it('should reject missing or empty requestId', () => {
      const emptyReqId = { ...validEnvelope, requestId: '   ' };
      const result = validateProtocolEnvelope(emptyReqId, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
    });

    it('should reject invalid or negative timestamps', () => {
      const invalidTimestamp = { ...validEnvelope, timestamp: -100 };
      const result = validateProtocolEnvelope(invalidTimestamp, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('SCHEMA_VALIDATION_ERROR');
    });

    it('should reject oversized payloads exceeding 64KB', () => {
      const hugeData = 'x'.repeat(MAX_MESSAGE_PAYLOAD_BYTES + 100);
      const hugeEnvelope = {
        ...validEnvelope,
        payload: { bigString: hugeData },
      };
      const result = validateProtocolEnvelope(hugeEnvelope, 'OPENAUTOMATE_WEBAPP');
      expect(result.valid).toBe(false);
      expect(result.error?.code).toBe('PAYLOAD_TOO_LARGE');
    });
  });
});

