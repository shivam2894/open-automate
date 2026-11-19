# OpenAutomate — Final Extension Security & Trust Boundary Specification
## Manifest V3 Data Flow, Message Validation & Sandboxed Frame Quarantine

**Document ID:** `OA-SEC-2026-EXTENSION-TRUST-BOUNDARY`  
**Authoritative References:** 
- [frame-discovery.ts](file:///Users/shivam/Desktop/open-automate/extension/src/content/frame-discovery.ts)
- [frame-discovery.test.ts](file:///Users/shivam/Desktop/open-automate/extension/src/test/frame-discovery.test.ts)
- [service-worker.ts](file:///Users/shivam/Desktop/open-automate/extension/src/background/service-worker.ts)
- [security.test.ts](file:///Users/shivam/Desktop/open-automate/extension/src/test/security.test.ts)  
**Version:** 1.0.0 (Authoritative Final Security Specification)  
**Date:** November 19, 2026  

---

## 1. Architectural Architecture & Manifest V3 Boundaries

The OpenAutomate Chrome Extension operates under Chrome Manifest V3 security requirements. Content scripts executing within web pages (main frame and iframes) run in **isolated worlds**, separating their JavaScript execution environment from the page's unprivileged scripts while sharing the live DOM.

```
+---------------------------------------------------------------------------------------------------------+
|                                  BROWSER TAB (UNTRUSTED APPLICATION DOM)                                 |
|                                                                                                         |
|   +------------------------------------+             +----------------------------------------------+   |
|   |         MAIN DOCUMENT DOM          |             |              CHILD IFRAME DOM                |   |
|   |  [Isolated Content Script: Root]   |  postMessage|  [Isolated Content Script: Child Frame]      |   |
|   |  - Tracks container <iframe>       |<------------|  - Inspects target DOM element               |   |
|   |  - Receives frame hierarchy        |  (bounded)  |  - Computes candidate locators               |   |
|   |  - Sanitizes sensitive values      |             |  - Strips credentials & values               |   |
|   +------------------------------------+             +----------------------------------------------+   |
+---------------------------------------------------------------------------------------------------------+
                                         |
                                         | chrome.runtime.sendMessage
                                         | (Strict 64 KB Payload Bound: 65,536 UTF-8 bytes)
                                         v
+---------------------------------------------------------------------------------------------------------+
|                               EXTENSION BACKGROUND SERVICE WORKER (TRUST ROOT)                          |
|                                                                                                         |
|   Independent Multi-Stage Validation Pipeline:                                                          |
|   1. Sender Provenance: sender.tab.id matches active recorded/spied session target tab                  |
|   2. Frame Hierarchy: sender.frameId verified via chrome.webNavigation / chrome.scripting               |
|   3. Origin Policy: Bound to authenticated project origin; rejects unauthorized cross-origin injections  |
|   4. Payload Byte Limit: Deterministically checked using TextEncoder (rejects > 65,536 bytes)           |
|   5. Message Schema & Nonce: Validates monotonic sequence, timestamp expiry, and type definitions       |
|   6. Quarantine Enforcement: Blocks child inspection in opaque sandboxed frames (CONTAINER_ONLY_CAPTURE)|
|   7. Sensitive Data Scrubbing: Final verification that passwords, tokens, and PII are redacted          |
+---------------------------------------------------------------------------------------------------------+
```

---

## 2. Separation of Provenance from Validation

A fundamental security principle in OpenAutomate is that **content script assertions cannot be treated as trusted truth**. A compromised page script or malicious iframe could attempt to forge metadata or exfiltrate host data through extension APIs.

The Background Service Worker independently validates seven security invariants on every message:

### 2.1 Tab & Session Binding
- The message sender's `sender.tab.id` must match the specific tab authorized for recording or element spying.
- Messages from arbitrary untracked tabs are immediately discarded without processing.

### 2.2 Frame Hierarchy Verification
- Chrome MV3 assigns each frame a unique integer `sender.frameId` (where `0` denotes the top-level main frame).
- Child frame content scripts report their `frameId` and ancestry, which the Service Worker correlates against browser navigation state.

### 2.3 Strict Byte-Sized Payload Bound (64 KB)
- Network payloads between frames and the background worker are capped at **65,536 UTF-8 bytes (64 KB)**.
- Unlike length properties that count UTF-16 code units, byte size is measured deterministically using `new TextEncoder().encode(serialized).length`.
- Any message payload exceeding 65,536 bytes is immediately rejected with `PAYLOAD_SIZE_EXCEEDED` before parsing or processing.

### 2.4 Monotonic Nonces & Expiry
- In-flight messages incorporate cryptographically random nonces and ISO timestamps with a strict 60-second validity window to prevent replay attacks.

### 2.5 Sensitive Field Redaction
- Content scripts and the background worker actively scrub sensitive form elements (`type="password"`, `autocomplete="current-password"`, `name="cvv"`, `name="secret"`).
- Actual input values are replaced with sanitized masks (`"********"`) before transmission to the Control Plane.

---

## 3. Fail-Closed Quarantine for Sandboxed & Cross-Origin Iframes

### 3.1 Opaque & Sandboxed Frames
Web browsers strictly forbid DOM traversal into cross-origin iframes or iframes sandboxed without `allow-same-origin`. In such circumstances, attempting to access `contentDocument` throws a `SecurityError`.

### 3.2 CONTAINER_ONLY_CAPTURE Policy
When an iframe cannot be inspected due to cross-origin or sandbox restrictions, OpenAutomate enforces a **fail-closed quarantine policy**:
1. The container `<iframe>` element in the accessible parent document is captured as a root-level or parent-level TestObject container (`CONTAINER_ONLY_CAPTURE`).
2. The quarantined frame entry is marked with `quarantined: true` and an explicit security reason (e.g. `SANDBOXED_OPAQUE_ORIGIN` or `CROSS_ORIGIN_RESTRICTED`).
3. **Child Selectors Strictly Rejected**: Content scripts and background services refuse to generate or accept descendant child locators pointing into a quarantined frame (`QUARANTINED_CHILD_SELECTORS_REJECTED`).
4. **Candidate Validation**: Candidate selectors are evaluated for syntactic validity and safety; malformed or suspicious candidates are rejected with `MALFORMED_CHILD_SELECTOR`.

---

## 4. Verification & Negative Boundary Test Evidence

The extension security boundary is verified through an extensive test suite in [frame-discovery.test.ts](file:///Users/shivam/Desktop/open-automate/extension/src/test/frame-discovery.test.ts) (25 tests) and [security.test.ts](file:///Users/shivam/Desktop/open-automate/extension/src/test/security.test.ts) (16 tests):

| Test Case | Scenario / Boundary | Expected Result | Status |
| :--- | :--- | :--- | :--- |
| `serializeFrameDiscoveryMessage` | Exact 65,536 byte payload | Serializes successfully | **PASSED** |
| `serializeFrameDiscoveryMessage` | 65,537 byte payload (+1 byte over limit) | Throws `Error: Payload size (65537 bytes) exceeds maximum allowable limit of 65536 bytes` | **PASSED** |
| `serializeFrameDiscoveryMessage` | Multi-byte UTF-8 payload (4-byte Unicode characters) | Measures actual UTF-8 byte length via `TextEncoder`, rejects overflow | **PASSED** |
| `serializeFrameDiscoveryMessage` | Circular reference in frame metadata | Throws `Failed to serialize frame discovery message: circular` | **PASSED** |
| `createNestedFrameObject` | Frame marked as quarantined (`quarantined: true`) | Rejects with `QUARANTINED_CHILD_SELECTORS_REJECTED` | **PASSED** |
| `createNestedFrameObject` | Candidate selector is blank or malformed | Rejects with `MALFORMED_CHILD_SELECTOR` | **PASSED** |
| `createNestedFrameObject` | Non-canonical selector strategy (e.g. `EVAL_JS`) | Rejects with `MALFORMED_CHILD_SELECTOR` | **PASSED** |
| `validateFrameOrigin` | Opaque origin `"null"` without allow-same-origin | Flags frame as `quarantined: true`, `CONTAINER_ONLY_CAPTURE` | **PASSED** |
| `validateFrameOrigin` | Safe same-origin iframe (`http://example.com` to `http://example.com`) | Validates `isSecure: true`, `quarantined: false` | **PASSED** |
| `unsolicitedResponse` | Forged page-world postMessage with unknown requestId | Rejects with `UNKNOWN_OR_EXPIRED_REQUEST` | **PASSED** |
| `inFlightNavigation` | Response arrives after multiple epoch advancements | Rejects with `STALE_EPOCH` | **PASSED** |
| `quarantinePersistence` | Malicious payload claiming same-origin inside sandboxed frame | Enforces `quarantined: true`, rejects child staging | **PASSED** |

All **167 extension tests** pass cleanly with 0 failures and 0 skipped.
