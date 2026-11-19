import { beforeEach, describe, expect, it } from 'vitest';
import {
  FrameDiscoveryManager,
  MAX_FRAME_PAYLOAD_BYTES,
} from '../content/frame-discovery';

function createMockEvent(data: any, origin: string, source: any): MessageEvent {
  return {
    data,
    origin,
    source,
  } as MessageEvent;
}

function createMockIframe(src?: string, sandbox?: string, id?: string, name?: string) {
  const attrs: Record<string, string> = {};
  if (src !== undefined) attrs['src'] = src;
  if (sandbox !== undefined) attrs['sandbox'] = sandbox;
  return {
    id,
    name,
    getAttribute: (attr: string) => attrs[attr] ?? null,
    hasAttribute: (attr: string) => attr in attrs,
  };
}

describe('Phase 5 Correction 1: Genuine Extension Message Authenticity & Frame Discovery', () => {
  let manager: FrameDiscoveryManager;
  let mockParentWindow: Window;
  let mockChildWindow: Window;
  let mockAttackerWindow: Window;

  beforeEach(() => {
    manager = new FrameDiscoveryManager(1);
    mockParentWindow = {} as Window;
    mockChildWindow = {} as Window;
    mockAttackerWindow = {} as Window;
  });

  describe('1. Origin Trust & Sender Window Identity', () => {
    it('should accept valid messages with matching origin and window source', () => {
      const { requestId, nonce, message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const responseMessage = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
      };
      const event = createMockEvent(responseMessage, 'https://app.example.com', mockParentWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(true);
      expect(result.disposition).toBe('FRAME_DISCOVERY_SUCCESS');
      expect(result.message?.action).toBe('DISCOVER_FRAMES_RESPONSE');
      expect(result.quarantined).toBe(false);
    });

    it('should reject forged messages with wrong origin', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const event = createMockEvent(message, 'https://evil-attacker.com', mockParentWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('UNTRUSTED_ORIGIN');
    });

    it('should reject forged messages from wrong window source (attacker window)', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const event = createMockEvent(message, 'https://app.example.com', mockAttackerWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('WRONG_SOURCE_WINDOW');
    });

    it('should reject invalid protocol or malformed message envelopes', () => {
      const event = createMockEvent(
        { protocol: 'SOME_OTHER_PROTOCOL', action: 'DISCOVER_REQUEST' },
        'https://app.example.com',
        mockParentWindow
      );

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('INVALID_PROTOCOL');
    });
  });

  describe('2. Request Correlation & Nonce Replay Protection', () => {
    it('should reject duplicate responses or replayed nonces', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const responseMessage = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
      };
      const event = createMockEvent(responseMessage, 'https://app.example.com', mockChildWindow);

      const firstPass = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'https://app.example.com',
        false
      );
      expect(firstPass.valid).toBe(true);

      const replayPass = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'https://app.example.com',
        false
      );
      expect(replayPass.valid).toBe(false);
      expect(replayPass.error).toBe('REPLAYED_OR_MISSING_NONCE');
    });

    it('should reject forged response with spoofed nonce on known request ID', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const forgedMessage = {
        ...message,
        nonce: 'forged-nonce-12345',
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
      };
      const event = createMockEvent(forgedMessage, 'https://app.example.com', mockChildWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('NONCE_REQUEST_MISMATCH');
    });

    it('should reject stale messages matching older epochs', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      expect(message.epoch).toBe(1);

      // Advance epoch due to page/frame navigation
      manager.advanceEpoch();
      expect(manager.getEpoch()).toBe(2);

      const event = createMockEvent(message, 'https://app.example.com', mockParentWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('STALE_EPOCH');
    });
  });

  describe('3. Redirect Tolerance & Origin Verification', () => {
    it('should accept message from confirmed redirected origin', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://auth.initial.com');
      const responseMessage = {
        ...message,
        senderOrigin: 'https://auth.redirected.com',
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
      };
      const event = createMockEvent(responseMessage, 'https://auth.redirected.com', mockChildWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'https://auth.initial.com',
        false,
        'https://auth.redirected.com' // confirmed redirect origin
      );

      expect(result.valid).toBe(true);
      expect(result.disposition).toBe('FRAME_DISCOVERY_SUCCESS');
    });

    it('should reject message when redirect origin does not match confirmed destination', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://auth.initial.com');
      const event = createMockEvent(message, 'https://unconfirmed-redirect.com', mockChildWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'https://auth.initial.com',
        false,
        'https://auth.redirected.com' // confirmed redirect origin differs from event.origin
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('UNTRUSTED_ORIGIN');
    });
  });

  describe('4. Opaque-Origin Sandboxed Frames & Child Selector Quarantine', () => {
    it('should strictly forbid child element inspection on opaque-origin sandboxed frames', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'null');
      const event = createMockEvent(message, 'null', mockChildWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        'null',
        true
      );

      expect(result.valid).toBe(false);
      expect(result.disposition).toBe('CONTAINER_ONLY_CAPTURE');
      expect(result.error).toBe('OPAQUE_SANDBOXED_FRAME_INSPECT_FORBIDDEN');
      expect(result.quarantined).toBe(true);
    });

    it('should properly derive origin and identify sandboxed opaque frame', () => {
      const sandboxedIframe = createMockIframe('https://thirdparty.com/embed', 'allow-scripts allow-forms');

      const derivation = manager.deriveExpectedOrigin(sandboxedIframe);
      expect(derivation.isSandboxedOpaque).toBe(true);
      expect(derivation.origin).toBe('null');
    });

    it('should correctly derive origin when allow-same-origin is granted', () => {
      const sameOriginIframe = createMockIframe('https://partner.example.com/widget', 'allow-scripts allow-same-origin');

      const derivation = manager.deriveExpectedOrigin(sameOriginIframe);
      expect(derivation.isSandboxedOpaque).toBe(false);
      expect(derivation.origin).toBe('https://partner.example.com');
    });

    it('should reject creating nested frame object when child selectors are quarantined', () => {
      expect(() => {
        manager.createNestedFrameObject(
          [{ strategy: 'CSS', value: '#injected-selector', priority: 1 }],
          'Injected Element',
          [{ level: 1, frameName: 'sandboxed', locators: [] }],
          true // quarantined = true
        );
      }).toThrow('QUARANTINED_CHILD_SELECTORS_REJECTED');
    });

    it('should create a valid Schema 2.0 container fallback object', () => {
      const iframe = createMockIframe(undefined, undefined, 'payment-frame', 'stripe-payment');

      const fallbackObj = manager.createContainerFallbackObject(
        iframe,
        [{ strategy: 'CSS', value: '#payment-frame', priority: 1, isUnique: true }],
        'Stripe Payment Frame'
      );

      expect(fallbackObj.schemaVersion).toBe('2.0');
      expect(fallbackObj.targetScope).toBe('ROOT_DOCUMENT');
      expect(fallbackObj.isIframeContainer).toBe(true);
      expect(fallbackObj.frameAncestry).toEqual([]);
      expect(fallbackObj.name).toBe('Stripe Payment Frame');
      expect(fallbackObj.locators).toHaveLength(1);
    });

    it('should create a valid Schema 2.0 nested frame object with ancestry when verified', () => {
      const ancestry = [
        {
          level: 1,
          frameName: 'outer-frame',
          locators: [{ strategy: 'CSS' as const, value: 'iframe#outer', priority: 1 }],
        },
      ];

      const nestedObj = manager.createNestedFrameObject(
        [{ strategy: 'CSS', value: 'button#submit', priority: 1 }],
        'Submit Button Inside Frame',
        ancestry,
        false
      );

      expect(nestedObj.schemaVersion).toBe('2.0');
      expect(nestedObj.targetScope).toBe('EXPLICIT_FRAME_ANCESTRY');
      expect(nestedObj.isIframeContainer).toBe(false);
      expect(nestedObj.frameAncestry).toEqual(ancestry);
    });
  });

  describe('5. Canonical Payload Size & Boundary Enforcement (65,536 Bytes / 64 KB)', () => {
    it('should accept payload with exactly the maximum permitted size (65,536 bytes)', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const responseMsg = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        payload: '',
      };
      const baseByteLength = new TextEncoder().encode(JSON.stringify(responseMsg)).length;
      const padding = 'a'.repeat(MAX_FRAME_PAYLOAD_BYTES - baseByteLength);
      responseMsg.payload = padding;

      const exactBytes = new TextEncoder().encode(JSON.stringify(responseMsg)).length;
      expect(exactBytes).toBe(MAX_FRAME_PAYLOAD_BYTES);

      const event = createMockEvent(responseMsg, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(true);
      expect(result.disposition).toBe('FRAME_DISCOVERY_SUCCESS');
    });

    it('should reject payload that is exactly one byte over the limit (65,537 bytes)', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const responseMsg = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        payload: '',
      };
      const baseByteLength = new TextEncoder().encode(JSON.stringify(responseMsg)).length;
      const padding = 'a'.repeat(MAX_FRAME_PAYLOAD_BYTES - baseByteLength + 1);
      responseMsg.payload = padding;

      const overBytes = new TextEncoder().encode(JSON.stringify(responseMsg)).length;
      expect(overBytes).toBe(MAX_FRAME_PAYLOAD_BYTES + 1);

      const event = createMockEvent(responseMsg, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('PAYLOAD_TOO_LARGE');
    });

    it('should reject multibyte Unicode payload where character count is small but UTF-8 byte count exceeds 65,536 bytes', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      // 20,000 emoji characters (each emoji \u{1F600} is 4 bytes in UTF-8 = 80,000 bytes)
      // Note: JavaScript string length is 40,000 code units (< 65,536), but UTF-8 bytes = ~80,000+ bytes!
      const unicodeString = '🚀'.repeat(20000);
      const responseMsg = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        payload: unicodeString,
      };

      const event = createMockEvent(responseMsg, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('PAYLOAD_TOO_LARGE');
    });

    it('should reject circular or un-serializable malformed payload', () => {
      const circularData: any = { protocol: 'OPENAUTOMATE_FRAME_DISCOVERY_V1' };
      circularData.self = circularData;

      const event = createMockEvent(circularData, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('SERIALIZATION_ERROR');
    });

    it('should handle deeply nested complex payloads safely without stack overflow', () => {
      let nested: any = { value: 'deep-leaf' };
      for (let i = 0; i < 50; i++) {
        nested = { level: i, child: nested };
      }
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      const responseMsg = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        payload: nested,
      };

      const event = createMockEvent(responseMsg, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      // Total size of 50-level nested object is < 64KB, so it passes serialization and size checks
      expect(result.valid).toBe(true);
    });

    it('should reject malformed child selector candidates with empty or non-string values', () => {
      expect(() => {
        manager.createNestedFrameObject(
          [{ strategy: 'CSS', value: '   ' } as any],
          'Invalid Button',
          [{ level: 1, frameName: 'f1', locators: [] }],
          false
        );
      }).toThrow('MALFORMED_CHILD_SELECTOR');
    });
  });

  describe('6. Hardened Negative Security Tests & Message Provenance', () => {
    it('should reject unsolicited page-world postMessage claiming discovery response without registered request', () => {
      const forgedPayload = {
        protocol: 'OPENAUTOMATE_FRAME_DISCOVERY_V1',
        messageId: 'unsolicited-fake-req-999',
        nonce: 'fake-nonce-xyz',
        epoch: 1,
        senderOrigin: 'https://app.example.com',
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        payload: { leakedData: 'exploit' },
      };

      const event = createMockEvent(forgedPayload, 'https://app.example.com', mockParentWindow);
      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('UNKNOWN_OR_EXPIRED_REQUEST');
    });

    it('should reject in-flight response when multiple epoch advancements occurred during slow discovery', () => {
      const { message } = manager.registerPendingRequest('frame-1', 'https://app.example.com');
      expect(message.epoch).toBe(1);

      // Advance epoch multiple times (e.g. rapid page redirects / navigations)
      manager.advanceEpoch(); // epoch 2
      manager.advanceEpoch(); // epoch 3
      expect(manager.getEpoch()).toBe(3);

      const responseMessage = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
      };
      const event = createMockEvent(responseMessage, 'https://app.example.com', mockParentWindow);

      const result = manager.validateIncomingMessage(
        event,
        mockParentWindow,
        'https://app.example.com',
        false
      );

      expect(result.valid).toBe(false);
      expect(result.error).toBe('STALE_EPOCH');
    });

    it('should reject child selector candidates with non-canonical strategies (e.g., EVAL_JS)', () => {
      expect(() => {
        manager.createNestedFrameObject(
          [{ strategy: 'EVAL_JS' as any, value: 'window.__token' }],
          'Malicious Injected Selector',
          [{ level: 1, frameName: 'f1', locators: [] }],
          false
        );
      }).toThrow('MALFORMED_CHILD_SELECTOR');
    });

    it('should prevent quarantined sandboxed frame from staging child selectors in Object Repository', () => {
      const sandboxedIframe = createMockIframe('https://ad.doubleclick.net/widget', 'allow-scripts');
      const derivation = manager.deriveExpectedOrigin(sandboxedIframe);
      expect(derivation.isSandboxedOpaque).toBe(true);

      const { message } = manager.registerPendingRequest('frame-ad', derivation.origin);
      const responseMessage = {
        ...message,
        action: 'DISCOVER_FRAMES_RESPONSE' as const,
        senderOrigin: 'https://attacker-origin.com',
      };
      const event = createMockEvent(responseMessage, 'null', mockChildWindow);

      const validation = manager.validateIncomingMessage(
        event,
        mockChildWindow,
        derivation.origin,
        derivation.isSandboxedOpaque
      );

      expect(validation.valid).toBe(false);
      expect(validation.quarantined).toBe(true);
      expect(validation.disposition).toBe('CONTAINER_ONLY_CAPTURE');

      // Attempting to create nested child element from quarantined frame MUST throw and fail closed
      expect(() => {
        manager.createNestedFrameObject(
          [{ strategy: 'CSS', value: '#staged-button' }],
          'Ad Button',
          [{ level: 1, frameName: 'ad-frame', locators: [] }],
          validation.quarantined
        );
      }).toThrow('QUARANTINED_CHILD_SELECTORS_REJECTED');
    });
  });
});
