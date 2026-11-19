# OpenAutomate — Extension Message Security Contract
## Cross-Frame Trust Boundaries, Quarantine Protocols & Payload Enforcement

**Document ID:** `OA-CONTRACT-2026-EXTENSION-SECURITY`  
**Authoritative Reference:** `extension/src/content/frame-discovery.ts` & `service-worker.ts`  
**Version:** 1.0.0 (Post-Implementation Reconciled)  
**Date:** November 19, 2026  

---

## 1. Chromium Execution World Architecture & Threat Model

```mermaid
flowchart TD
    subgraph Browser ["Chromium Browser Process"]
        subgraph PageWorld ["Untrusted MAIN World (Web Page & Third-Party JS)"]
            HostDOM["Host Page DOM & Window"]
            FrameDOM["Subframe DOM & Window"]
            HostDOM <--> |"window.postMessage (UNTRUSTED CHANNEL)"| FrameDOM
        end

        subgraph IsolatedWorld ["Extension ISOLATED World (Content Scripts)"]
            CS_Parent["Parent Content Script (FrameDiscoveryManager)"]
            CS_Child["Child Frame Content Script"]
        end

        subgraph BackgroundWorker ["Extension Background Service Worker (MV3)"]
            SW["Background Service Worker (chrome.runtime)"]
        end
    end

    CS_Parent -.->|"Monitors Shared Window"| HostDOM
    CS_Child -.->|"Monitors Shared Window"| FrameDOM
    CS_Parent -->|"chrome.runtime.sendMessage (TAMPER-PROOF SENDER)"| SW
    CS_Child -->|"chrome.runtime.sendMessage (TAMPER-PROOF SENDER)"| SW
```

### 1.1 Fundamental Security Boundaries & Limitations
1. **Isolated World Isolation**: Content scripts run in Chrome's `ISOLATED` world. JavaScript variables and prototypes cannot be directly accessed or modified by page scripts in the `MAIN` world.
2. **Shared DOM & Window Object Reality**: Because content scripts share the `Window` object and DOM with the `MAIN` world, page-world scripts can listen to, forge, or tamper with `window.postMessage` events.
3. **No Cryptographic Non-Repudiation**:
   - `event.origin` and `event.source` confirm origin and window references, but do **not** prove that a message originated from an isolated-world content script rather than a page-world script.
   - Nonces and sequence epochs provide **correlation and replay protection**, NOT cryptographic signatures.
4. **Untrusted Input Policy**:
   - All data received via `window.postMessage` is classified as **untrusted input**.
   - Child selector payloads arriving from cross-frame page messaging must be quarantined and validated before reaching the Object Repository.

---

## 2. Canonical Payload Size Bound: 65,536 Bytes (64 KB)

### 2.1 Uniform Canonical Constant
The platform enforces a single, uniform payload ceiling across all extension messaging interfaces:
```typescript
export const MAX_MESSAGE_PAYLOAD_BYTES = 65_536; // 64 KB canonical limit
export const MAX_FRAME_PAYLOAD_BYTES = MAX_MESSAGE_PAYLOAD_BYTES;
```

### 2.2 Deterministic UTF-8 Byte Measurement
Payload bounding is measured strictly in UTF-8 bytes using `TextEncoder`, preventing multibyte Unicode evasion:
```typescript
const serialized = JSON.stringify(msg);
const byteLength = new TextEncoder().encode(serialized).length;
if (byteLength > MAX_FRAME_PAYLOAD_BYTES) {
  return { valid: false, error: 'PAYLOAD_TOO_LARGE' };
}
```
Any message whose UTF-8 serialization exceeds 65,536 bytes is immediately rejected with protocol error `PAYLOAD_TOO_LARGE`.

---

## 3. Correlation Nonces & Navigation Epochs

### 3.1 Nonce Invariants
1. **Cryptographic Randomness**: Generated via `crypto.randomUUID()`.
2. **Single-Use Replay Cache**: Consumed nonces are cached for 60 seconds (`NONCE_CACHE_TTL_MS`). Replay attempts are dropped with `REPLAYED_OR_MISSING_NONCE`.
3. **Correlation Binding**: Responses must match a registered `PendingFrameRequest(requestId, nonce, frameElementId, expectedOrigin, epoch)`. Mismatches fail with `NONCE_REQUEST_MISMATCH`.

### 3.2 Monotonic Navigation Epochs
1. Each tab maintains an atomic monotonic `currentEpoch` counter (initialized to 1).
2. Navigation in the parent frame advances the epoch:
   - Increments `currentEpoch`.
   - Clears all pending requests and consumed nonces.
3. Responses tagged with an epoch lower than `currentEpoch` are discarded with `STALE_EPOCH`.

---

## 4. Opaque-Origin Sandboxed Frames & Fail-Closed Quarantine

### 4.1 Opaque Frame Identification
An iframe is classified as opaque-sandboxed if:
- `iframe.getAttribute("sandbox")` exists and does NOT contain the token `allow-same-origin`.
- `event.origin === "null"` or `expectedOrigin === "null"`.

### 4.2 Fail-Closed Protocol Behavior
1. Opaque-origin sandboxed frames **STRICTLY FAIL CLOSED** as `CONTAINER_ONLY_CAPTURE`:
   - `disposition`: `CONTAINER_ONLY_CAPTURE`
   - `error`: `OPAQUE_SANDBOXED_FRAME_INSPECT_FORBIDDEN`
   - `quarantined`: `true`
2. **Child Selector Rejection**:
   - Calling `createNestedFrameObject` on a quarantined frame throws `QUARANTINED_CHILD_SELECTORS_REJECTED`.
   - The platform refuses to record or stage child selectors inside opaque sandboxed frames.
3. **Container Fallback Object**:
   - Staged exclusively as an iframe container object (`isIframeContainer: true`, `targetScope: ROOT_DOCUMENT`, `frameAncestry: []`) in the parent document.

---

## 5. Background Service Worker High-Assurance Validation

When communicating with the extension background service worker via `chrome.runtime.sendMessage`:
1. **Tamper-Proof Sender Metadata**:
   - Chromium assigns `sender.tab.id`, `sender.frameId`, and `sender.url`. Content scripts cannot forge or override these fields.
2. **Tab Authorization Check**:
   - The background worker validates that `sender.tab.id === session.tabId`. Unpaired or cross-tab messages are rejected.
3. **Origin Authorization Check**:
   - The sender URL is parsed and verified against approved origins (`isTrustedOrigin(senderOrigin)`).
4. **Independent Schema Validation**:
   - The background worker executes independent syntactic and privacy validation (`validateInspectedElementMetadata`, sensitive field scrubbing) before accepting locator candidates.
