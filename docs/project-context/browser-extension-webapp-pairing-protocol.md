# OpenAutomate — Browser Extension & WebApp Secure Pairing Protocol Specification

> **Document Status**: Authoritative Protocol Specification (Phase E2)  
> **Protocol Version**: `1.0.0`  
> **Subsystem**: Interactive Authoring (WebApp Bridge & Secure Pairing)  
> **Date**: October 28, 2026  
> **Target Path**: `docs/project-context/browser-extension-webapp-pairing-protocol.md`  

---

## 1. Protocol Objective & Scope

This specification defines the exact-origin message schemas, cryptographic challenge lifecycle, state machine, and trust boundaries governing communication between:
1. The **OpenAutomate React Web Application** running in a browser tab.
2. The **Content Script Bridge (`webapp-bridge.ts`)** injected into the web application DOM.
3. The **Extension Background Service Worker (`service-worker.ts`)**.
4. The **Extension Popup UI (`popup.ts`)**.

The protocol provides an explicit, user-governed, auditable association between an OpenAutomate workspace instance and the local browser extension. It strictly prohibits unvalidated command execution, prevents cross-origin spoofing, and establishes tamper-resistant handshake boundaries.

---

## 2. Trust Boundaries & Threat Model

```
+--------------------------------------------------------------------------------------------------+
| CLIENT BROWSER WORKSTATION                                                                       |
|                                                                                                  |
| [ Web Application DOM ]               [ Content Script Bridge ]       [ Service Worker / Popup ] |
| (React App Context)                   (Isolated World)                (Extension Core)           |
|                                                                                                  |
|   +-----------------------+              +-----------------------+      +---------------------+  |
|   | useExtensionBridge.ts |              | webapp-bridge.ts      |      | service-worker.ts   |  |
|   +-----------|-----------+              +-----------|-----------+      +----------|----------+  |
|               |                                      |                             |             |
|               |   window.postMessage(Exact Origin)   |                             |             |
|               |=====================================>|                             |             |
|               |   1. event.source === window         |                             |             |
|               |   2. event.origin === window.origin  |                             |             |
|               |   3. runtime schema validation       |                             |             |
|               |                                      |   chrome.runtime.sendMessage|             |
|               |                                      |============================>|             |
|               |                                      |   1. sender.origin validated|             |
|               |                                      |   2. challenge TTL validated|             |
|               |                                      |   3. state machine enforced |             |
|               |                                      |                             |             |
+--------------------------------------------------------------------------------------------------+
```

### 2.1 Threat Mitigations
1. **Malicious Third-Party Origin Hijacking**:
   - *Threat*: A malicious website in another tab attempts to send pairing messages to overwrite the extension's target server URL.
   - *Mitigation*: Content scripts run in isolated worlds and are restricted via `manifest.json` match patterns to designated OpenAutomate origins (`http://localhost:*`, `http://127.0.0.1:*`, `http://egov-oam.pune.cdac.in/*`, `https://egov-oam.pune.cdac.in/*`). Unmatched domains never execute `webapp-bridge.ts`.
   - *Defense-in-Depth*: In `webapp-bridge.ts`, `event.origin` is strictly verified against `window.location.origin`. Target origin in `window.postMessage` is explicitly `window.location.origin`, NEVER wildcard `'*'`.
2. **Untrusted Project Context Injection**:
   - *Threat*: A compromised or rogue script attempts to associate the extension with an unauthorized `projectId`.
   - *Mitigation*: The service worker validates project ID formats against strict identifier regex (`^[a-zA-Z0-9_-]{1,64}$`). Pairing context must be confirmed through user interaction in the extension popup.
3. **Replay & Stale Handshake Attacks**:
   - *Threat*: An attacker captures and replays a previous handshake message.
   - *Mitigation*: State-changing pairing operations generate a cryptographic challenge nonce (`crypto.randomUUID()`) bound to a 60-second time-to-live (TTL). Challenges are invalidated immediately upon use, expiration, cancellation, or rejection.
4. **Command Injection Prevention**:
   - *Threat*: Arbitrary JavaScript execution via the message bridge.
   - *Mitigation*: The protocol is typed and closed. No generic `EXECUTE`, `EVAL`, or arbitrary extension API calls are supported. Only the documented protocol message types are processed.

---

## 3. Protocol State Machine

The extension pairing lifecycle operates as a finite state machine:

```mermaid
stateDiagram-v2
    [*] --> UNPAIRED : Extension Installed
    UNPAIRED --> DETECTED : PING_EXTENSION / PONG_EXTENSION
    DETECTED --> PAIRING_PENDING : PAIR_REQUEST (New Origin)
    DETECTED --> PAIRED : PAIR_REQUEST (Previously Approved Origin)
    PAIRING_PENDING --> PAIRED : User Approves in Popup
    PAIRING_PENDING --> REJECTED : User Rejects / Timeout (60s)
    REJECTED --> UNPAIRED : Reset / Re-detect
    PAIRED --> UNPAIRED : UNPAIR_REQUEST / Disconnect
```

### 3.1 State Definitions
- **`UNPAIRED`**: Extension is loaded, but no web application instance is paired.
- **`DETECTED`**: The web application has received a `PONG_EXTENSION` reply. Connectivity is confirmed, but privileged pairing is not yet established.
- **`PAIRING_PENDING`**: A pairing challenge has been created and is awaiting user approval in the extension popup.
- **`PAIRED`**: Explicit association confirmed between extension and web application. Paired context (`origin`, `projectId`, `pairedAt`, `pairingId`) is active.
- **`REJECTED`**: The user explicitly declined pairing, or the 60-second challenge expired.

---

## 4. Message Schemas & Type Contracts

All protocol messages adhere to the common envelope structure:

```typescript
interface ProtocolMessageEnvelope<T = unknown> {
  source: 'OPENAUTOMATE_WEBAPP' | 'OPENAUTOMATE_EXTENSION';
  type: string;
  version: '1.0.0';
  requestId: string;
  timestamp: number;
  payload: T;
}
```

### 4.1 Presence Detection (`PING_EXTENSION` / `PONG_EXTENSION`)

#### Request: WebApp $\rightarrow$ Content Script
```json
{
  "source": "OPENAUTOMATE_WEBAPP",
  "type": "PING_EXTENSION",
  "version": "1.0.0",
  "requestId": "req_1730140000_abc123",
  "timestamp": 1730140000000,
  "payload": {}
}
```

#### Response: Content Script $\rightarrow$ WebApp
```json
{
  "source": "OPENAUTOMATE_EXTENSION",
  "type": "PONG_EXTENSION",
  "version": "1.0.0",
  "requestId": "req_1730140000_abc123",
  "timestamp": 1730140000010,
  "payload": {
    "status": "UNPAIRED",
    "extensionVersion": "1.0.0",
    "pairedOrigin": null,
    "pairedProjectId": null
  }
}
```

---

### 4.2 Pairing Handshake (`PAIR_REQUEST`)

#### Request: WebApp $\rightarrow$ Content Script $\rightarrow$ Service Worker
```json
{
  "source": "OPENAUTOMATE_WEBAPP",
  "type": "PAIR_REQUEST",
  "version": "1.0.0",
  "requestId": "req_pair_123456",
  "timestamp": 1730140005000,
  "payload": {
    "projectId": "proj_automation_demo",
    "projectName": "Automation Demo Project"
  }
}
```

#### Response (Pending User Approval):
```json
{
  "source": "OPENAUTOMATE_EXTENSION",
  "type": "PAIR_PENDING_APPROVAL",
  "version": "1.0.0",
  "requestId": "req_pair_123456",
  "timestamp": 1730140005020,
  "payload": {
    "pairingId": "pair_9876-uuid",
    "expiresAt": 1730140065000,
    "message": "Pairing approval requested. Please confirm in OpenAutomate extension popup."
  }
}
```

#### Response (Success / Immediate if Approved):
```json
{
  "source": "OPENAUTOMATE_EXTENSION",
  "type": "PAIR_SUCCESS",
  "version": "1.0.0",
  "requestId": "req_pair_123456",
  "timestamp": 1730140006000,
  "payload": {
    "pairingId": "pair_9876-uuid",
    "pairedOrigin": "http://localhost:5173",
    "pairedProjectId": "proj_automation_demo",
    "pairedAt": 1730140006000
  }
}
```

---

### 4.3 Unpair / Disconnect (`UNPAIR_REQUEST` / `UNPAIR_SUCCESS`)

#### Request: WebApp $\rightarrow$ Content Script $\rightarrow$ Service Worker
```json
{
  "source": "OPENAUTOMATE_WEBAPP",
  "type": "UNPAIR_REQUEST",
  "version": "1.0.0",
  "requestId": "req_unpair_789",
  "timestamp": 1730140020000,
  "payload": {}
}
```

#### Response:
```json
{
  "source": "OPENAUTOMATE_EXTENSION",
  "type": "UNPAIR_SUCCESS",
  "version": "1.0.0",
  "requestId": "req_unpair_789",
  "timestamp": 1730140020015,
  "payload": {
    "status": "UNPAIRED",
    "unpairedAt": 1730140020015
  }
}
```

---

### 4.4 Error Envelopes (`ERROR_RESPONSE`)

When any validation or state violation occurs, the extension returns a standardized error payload:

```json
{
  "source": "OPENAUTOMATE_EXTENSION",
  "type": "ERROR_RESPONSE",
  "version": "1.0.0",
  "requestId": "req_failed_999",
  "timestamp": 1730140025000,
  "payload": {
    "code": "CHALLENGE_EXPIRED",
    "message": "The pairing challenge expired after 60 seconds without user approval.",
    "recoverable": true
  }
}
```

#### Error Code Ledger:
- `UNTRUSTED_ORIGIN`: The page origin is not recognized as an allowed OpenAutomate origin.
- `INVALID_PROTOCOL_VERSION`: Message protocol version does not match `"1.0.0"`.
- `SCHEMA_VALIDATION_ERROR`: Missing required fields, unexpected data types, or payload $> 64$ KB.
- `CHALLENGE_EXPIRED`: Pairing challenge exceeded the 60-second TTL.
- `USER_REJECTED`: The user explicitly denied pairing in the extension popup.
- `INVALID_STATE_TRANSITION`: Requested action is not valid for current pairing status (e.g. unpairing when already unpaired).
- `SERVICE_WORKER_UNAVAILABLE`: Background worker failed to respond within timeout window (5000ms).

---

## 5. Storage & Persistence Boundary

| Data Item | Storage Target | Lifetime | Justification |
| :--- | :--- | :--- | :--- |
| **`approvedOrigins`** | `chrome.storage.local` | Persistent across sessions | Remembers user-authorized OpenAutomate origins (e.g. `http://localhost:5173`) to avoid redundant re-prompting. |
| **`activePairing`** | `chrome.storage.local` | Persistent until unpair | Remembers current paired origin and project context. |
| **`pendingPairingChallenge`** | `chrome.storage.session` | Ephemeral (max 60s TTL) | In-memory challenge token. Clears on browser restart or challenge resolution to prevent replay. |

