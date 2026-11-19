/**
 * OpenAutomate Browser Extension — Cross-Frame Discovery & Trust Protocol (Phase 5)
 *
 * Execution World Architecture & Threat Model:
 * --------------------------------------------
 * 1. Isolated World: Content scripts run in Chrome's ISOLATED world, isolated from page-world
 *    JavaScript variables and prototypes.
 * 2. Main World: Host web application and third-party scripts run in the MAIN world.
 * 3. Background Service Worker: Runs in a dedicated background worker execution environment with
 *    tamper-proof sender metadata (`sender.tab.id`, `sender.frameId`, `sender.url`) assigned
 *    by the Chromium browser kernel.
 *
 * Security Guarantees & Limitations:
 * -----------------------------------
 * - window.postMessage passes through the shared DOM Window object. Therefore, page-world scripts
 *   in either the parent or child window CAN observe and CAN forge window.postMessage events.
 * - event.origin and event.source confirm document origin and Window object identity, but do NOT
 *   prove that the sender was an extension isolated-world content script rather than a page-world script.
 * - Nonce matching establishes request-response correlation and prevents replay, but does NOT
 *   constitute a cryptographic signature.
 * - Defensible Trust Boundary:
 *   a) Any payload from an opaque-origin sandboxed frame (`origin === "null"`) or an untrusted origin
 *      STRICTLY FAILS CLOSED as `CONTAINER_ONLY_CAPTURE`. Child element selectors are QUARANTINED
 *      and forbidden from reaching the Object Repository.
 *   b) Untrusted or unauthenticated cross-frame payloads cannot supply child selectors; only the
 *      parent container frame element in the parent document is captured.
 *   c) High-assurance inspection utilizes the background service worker channel (`chrome.runtime.sendMessage`),
 *      which page-world scripts cannot access or impersonate.
 */

import { CANONICAL_LOCATOR_STRATEGIES, MAX_MESSAGE_PAYLOAD_BYTES } from '../common/constants';
import type {
  FrameAncestryEntry,
  FrameDiscoveryMessage,
  FrameInspectionDisposition,
  LocatorCandidate,
  StagedTestObject,
  TargetScope,
} from '../common/types';

export const FRAME_PROTOCOL = 'OPENAUTOMATE_FRAME_DISCOVERY_V1';
export const MAX_FRAME_PAYLOAD_BYTES = MAX_MESSAGE_PAYLOAD_BYTES; // 65,536 bytes (64 KB canonical limit)
export const NONCE_CACHE_TTL_MS = 60000; // 60s replay cache
export const REQUEST_TIMEOUT_MS = 10000; // 10s pending request timeout

export interface PendingFrameRequest {
  requestId: string;
  nonce: string;
  frameElementId: string;
  expectedOrigin: string | null;
  epoch: number;
  timestamp: number;
}

export interface FrameValidationResult {
  valid: boolean;
  disposition?: FrameInspectionDisposition;
  error?: string;
  message?: FrameDiscoveryMessage;
  quarantined?: boolean;
}

export class FrameDiscoveryManager {
  private currentEpoch: number;
  private readonly consumedNonces = new Map<string, number>();
  private readonly pendingRequests = new Map<string, PendingFrameRequest>();

  constructor(initialEpoch = 1) {
    this.currentEpoch = initialEpoch;
  }

  public getEpoch(): number {
    return this.currentEpoch;
  }

  public advanceEpoch(): number {
    this.currentEpoch++;
    this.consumedNonces.clear();
    this.pendingRequests.clear();
    return this.currentEpoch;
  }

  /**
   * Derives the expected origin of an iframe, accounting for sandbox attributes and static src URLs.
   */
  public deriveExpectedOrigin(iframe: { getAttribute?(attr: string): string | null; hasAttribute?(attr: string): boolean }): { origin: string | null; isSandboxedOpaque: boolean } {
    if (!iframe) {
      return { origin: null, isSandboxedOpaque: false };
    }

    // Check if sandboxed without allow-same-origin
    if (iframe.hasAttribute && iframe.hasAttribute('sandbox')) {
      const sandboxAttr = (iframe.getAttribute && iframe.getAttribute('sandbox')) || '';
      const tokens = sandboxAttr.toLowerCase().split(/\s+/).filter(Boolean);
      if (!tokens.includes('allow-same-origin')) {
        return { origin: 'null', isSandboxedOpaque: true };
      }
    }

    const src = iframe.getAttribute ? iframe.getAttribute('src') : null;
    const parentOrigin = typeof window !== 'undefined' && window.location ? window.location.origin : 'https://example.com';

    if (!src || src.trim() === '' || src === 'about:blank') {
      return { origin: parentOrigin, isSandboxedOpaque: false };
    }

    try {
      const base = typeof window !== 'undefined' && window.location ? window.location.href : 'https://example.com/';
      const url = new URL(src, base);
      return { origin: url.origin, isSandboxedOpaque: false };
    } catch {
      return { origin: null, isSandboxedOpaque: false };
    }
  }

  /**
   * Registers a pending outbound discovery request bound to a specific frame, origin, and epoch.
   */
  public registerPendingRequest(
    frameElementId: string,
    expectedOrigin: string | null
  ): { requestId: string; nonce: string; message: FrameDiscoveryMessage; targetOrigin: string } {
    const rawNonce =
      typeof crypto !== 'undefined' && crypto.randomUUID
        ? crypto.randomUUID()
        : Math.random().toString(36).substring(2) + Date.now().toString(36);

    const requestId = 'req-' + rawNonce.substring(0, 8);
    const origin = typeof window !== 'undefined' && window.location ? window.location.origin : 'https://example.com';

    const pending: PendingFrameRequest = {
      requestId,
      nonce: rawNonce,
      frameElementId,
      expectedOrigin,
      epoch: this.currentEpoch,
      timestamp: Date.now(),
    };
    this.pendingRequests.set(requestId, pending);

    const message: FrameDiscoveryMessage = {
      protocol: FRAME_PROTOCOL,
      messageId: requestId,
      nonce: rawNonce,
      epoch: this.currentEpoch,
      senderOrigin: origin,
      action: 'DISCOVER_FRAMES_REQUEST',
    };

    const targetOrigin = expectedOrigin && expectedOrigin !== 'null' ? expectedOrigin : '*';
    return { requestId, nonce: rawNonce, message, targetOrigin };
  }

  /**
   * Validates an incoming cross-frame postMessage event against pending requests and security invariants.
   */
  public validateIncomingMessage(
    event: MessageEvent,
    expectedSourceWindow: Window | null,
    expectedOrigin: string | null,
    isSandboxedOpaque = false,
    confirmedRedirectOrigin?: string | null
  ): FrameValidationResult {
    // 1. Verify message envelope
    const data = event.data;
    if (!data || typeof data !== 'object' || data.protocol !== FRAME_PROTOCOL) {
      return { valid: false, error: 'INVALID_PROTOCOL' };
    }

    const msg = data as FrameDiscoveryMessage;

    // 2. Payload size bounding (max 65,536 bytes, measured deterministically in UTF-8 bytes)
    try {
      const serialized = JSON.stringify(msg);
      const byteLength = typeof TextEncoder !== 'undefined'
        ? new TextEncoder().encode(serialized).length
        : Buffer.byteLength(serialized, 'utf8');
      if (byteLength > MAX_FRAME_PAYLOAD_BYTES) {
        return { valid: false, error: 'PAYLOAD_TOO_LARGE' };
      }
    } catch {
      return { valid: false, error: 'SERIALIZATION_ERROR' };
    }

    // 3. Sandboxed opaque frame handling: fail closed as container-only
    if (isSandboxedOpaque || event.origin === 'null' || expectedOrigin === 'null') {
      return {
        valid: false,
        disposition: 'CONTAINER_ONLY_CAPTURE',
        error: 'OPAQUE_SANDBOXED_FRAME_INSPECT_FORBIDDEN',
        message: msg,
        quarantined: true,
      };
    }

    // 4. Sender window identity check
    if (expectedSourceWindow && event.source !== expectedSourceWindow) {
      return { valid: false, error: 'WRONG_SOURCE_WINDOW' };
    }

    // 5. Origin trust check (with redirect tolerance)
    const effectiveExpectedOrigin = confirmedRedirectOrigin || expectedOrigin;
    if (effectiveExpectedOrigin && event.origin !== effectiveExpectedOrigin) {
      return { valid: false, error: 'UNTRUSTED_ORIGIN' };
    }

    // 6. Navigation epoch verification
    if (msg.epoch < this.currentEpoch) {
      return { valid: false, error: 'STALE_EPOCH' };
    }

    // 7. Nonce replay rejection
    this.cleanExpiredNonces();
    if (!msg.nonce || typeof msg.nonce !== 'string' || this.consumedNonces.has(msg.nonce)) {
      return { valid: false, error: 'REPLAYED_OR_MISSING_NONCE' };
    }

    // 8. Pending request correlation verification
    this.cleanExpiredRequests();
    if (msg.action === 'DISCOVER_FRAMES_RESPONSE') {
      if (!msg.messageId || !this.pendingRequests.has(msg.messageId)) {
        return { valid: false, error: 'UNKNOWN_OR_EXPIRED_REQUEST' };
      }
      const pending = this.pendingRequests.get(msg.messageId)!;
      this.pendingRequests.delete(msg.messageId);

      if (pending.nonce !== msg.nonce) {
        return { valid: false, error: 'NONCE_REQUEST_MISMATCH' };
      }
      if (pending.epoch !== msg.epoch) {
        return { valid: false, error: 'REQUEST_EPOCH_MISMATCH' };
      }
    } else if (msg.messageId && this.pendingRequests.has(msg.messageId)) {
      const pending = this.pendingRequests.get(msg.messageId)!;
      this.pendingRequests.delete(msg.messageId);

      if (pending.nonce !== msg.nonce) {
        return { valid: false, error: 'NONCE_REQUEST_MISMATCH' };
      }
      if (pending.epoch !== msg.epoch) {
        return { valid: false, error: 'REQUEST_EPOCH_MISMATCH' };
      }
    }

    this.consumedNonces.set(msg.nonce, Date.now());

    return {
      valid: true,
      disposition: 'FRAME_DISCOVERY_SUCCESS',
      message: msg,
      quarantined: false,
    };
  }

  /**
   * Safely stages an iframe container TestObject in root document scope.
   */
  public createContainerFallbackObject(
    containerIframe: { id?: string; name?: string },
    containerLocators: LocatorCandidate[],
    suggestedName: string
  ): StagedTestObject {
    return {
      schemaVersion: '2.0',
      id: 'container-' + (containerIframe.id || 'iframe-' + Math.random().toString(36).substring(2, 8)),
      name: suggestedName || containerIframe.name || containerIframe.id || 'Iframe Container',
      targetScope: 'ROOT_DOCUMENT',
      isIframeContainer: true,
      frameAncestry: [],
      locators: containerLocators,
      stagedAt: new Date().toISOString(),
      status: 'STAGED_LOCAL',
    };
  }

  /**
   * Constructs a nested frame element TestObject. If validation failed or the sender was unverified,
   * child selectors are rejected and only container fallback is produced.
   */
  public createNestedFrameObject(
    childElementLocators: LocatorCandidate[],
    suggestedName: string,
    ancestry: FrameAncestryEntry[],
    isQuarantined = false
  ): StagedTestObject {
    if (isQuarantined || !childElementLocators || childElementLocators.length === 0) {
      throw new Error('QUARANTINED_CHILD_SELECTORS_REJECTED: Untrusted child selector payloads cannot reach Object Repository');
    }

    // Validate that each locator candidate has a canonical strategy and non-empty value
    for (const loc of childElementLocators) {
      if (
        !loc ||
        typeof loc.value !== 'string' ||
        loc.value.trim() === '' ||
        typeof loc.strategy !== 'string' ||
        !CANONICAL_LOCATOR_STRATEGIES.includes(loc.strategy as any)
      ) {
        throw new Error('MALFORMED_CHILD_SELECTOR: Invalid locator candidate in child payload');
      }
    }

    return {
      schemaVersion: '2.0',
      id: 'obj-' + Math.random().toString(36).substring(2, 10),
      name: suggestedName || 'Nested Frame Element',
      targetScope: ancestry && ancestry.length > 0 ? 'EXPLICIT_FRAME_ANCESTRY' : 'ROOT_DOCUMENT',
      isIframeContainer: false,
      frameAncestry: ancestry || [],
      locators: childElementLocators,
      stagedAt: new Date().toISOString(),
      status: 'STAGED_LOCAL',
    };
  }

  private cleanExpiredNonces(): void {
    const cutoff = Date.now() - NONCE_CACHE_TTL_MS;
    for (const [nonce, time] of this.consumedNonces.entries()) {
      if (time < cutoff) {
        this.consumedNonces.delete(nonce);
      }
    }
  }

  private cleanExpiredRequests(): void {
    const cutoff = Date.now() - REQUEST_TIMEOUT_MS;
    for (const [id, req] of this.pendingRequests.entries()) {
      if (req.timestamp < cutoff) {
        this.pendingRequests.delete(id);
      }
    }
  }
}
