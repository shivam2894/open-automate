/**
 * OpenAutomate Browser Extension — WebApp Bridge Content Script (Phase E2)
 *
 * Injected ONLY into designated OpenAutomate application origins.
 * Provides secure, exact-origin, bi-directional message routing between
 * the React web application and the extension background service worker.
 */

import { PROTOCOL_VERSION } from '../common/constants';
import type { ErrorPayload, ProtocolMessageEnvelope } from '../common/types';
import { isTrustedOrigin, validateProtocolEnvelope } from '../common/validation';

(() => {
  // 1. Re-injection guard: prevent duplicate listeners on client-side routing
  const win = window as unknown as { __openautomate_bridge_initialized?: boolean };
  if (win.__openautomate_bridge_initialized) {
    return;
  }
  win.__openautomate_bridge_initialized = true;

  const currentOrigin = window.location.origin;

  // Verify that the current page origin is an authorized OpenAutomate host
  if (!isTrustedOrigin(currentOrigin)) {
    console.warn(`[OpenAutomate Extension] WebApp Bridge disabled: '${currentOrigin}' is not an authorized OpenAutomate origin.`);
    return;
  }

  console.info(`[OpenAutomate Extension] WebApp Bridge initialized (v${PROTOCOL_VERSION}) on ${currentOrigin}`);

  // 2. Exact-Origin window message listener
  window.addEventListener('message', (event: MessageEvent) => {
    // Defense-in-depth: Validate origin and window source
    if (event.source !== window) {
      return;
    }
    if (event.origin !== currentOrigin) {
      return;
    }

    const data = event.data;
    if (!data || typeof data !== 'object') {
      return;
    }

    // Only process messages explicitly targeted to OpenAutomate extension
    if (data.source !== 'OPENAUTOMATE_WEBAPP') {
      return;
    }

    // 3. Runtime schema and protocol validation
    const validation = validateProtocolEnvelope(data, 'OPENAUTOMATE_WEBAPP');
    if (!validation.valid || !validation.envelope) {
      const errorMsg: ProtocolMessageEnvelope<ErrorPayload> = {
        source: 'OPENAUTOMATE_EXTENSION',
        type: 'ERROR_RESPONSE',
        version: PROTOCOL_VERSION,
        requestId: typeof data.requestId === 'string' ? data.requestId : 'invalid_request',
        timestamp: Date.now(),
        payload: validation.error || {
          code: 'SCHEMA_VALIDATION_ERROR',
          message: 'Invalid message envelope.',
          recoverable: true,
        },
      };

      // NEVER use '*' target origin
      window.postMessage(errorMsg, currentOrigin);
      return;
    }

    const envelope = validation.envelope;

    // 4. Forward authenticated request to extension service worker
    if (typeof chrome !== 'undefined' && chrome.runtime?.sendMessage) {
      if (!chrome.runtime?.id) {
        // Extension was reloaded or updated; content script context is invalidated
        return;
      }
      try {
        chrome.runtime.sendMessage(
          {
            ...envelope,
            origin: currentOrigin, // Pass authentic origin
          },
          (response) => {
            if (chrome.runtime?.lastError) {
              const lastErr = chrome.runtime.lastError.message || '';
              if (lastErr.includes('Extension context invalidated')) {
                return;
              }
              const errPayload: ProtocolMessageEnvelope<ErrorPayload> = {
                source: 'OPENAUTOMATE_EXTENSION',
                type: 'ERROR_RESPONSE',
                version: PROTOCOL_VERSION,
                requestId: envelope.requestId,
                timestamp: Date.now(),
                payload: {
                  code: 'SERVICE_WORKER_UNAVAILABLE',
                  message: `Service worker error: ${lastErr || 'Worker unavailable'}`,
                  recoverable: true,
                },
              };
              window.postMessage(errPayload, currentOrigin);
              return;
            }

            if (response && typeof response === 'object') {
              const respObj = response as Record<string, unknown>;
              const envelopeResponse = {
                source: (respObj.source as string) || 'OPENAUTOMATE_EXTENSION',
                type: (respObj.type as string) || `${envelope.type}_RESPONSE`,
                version: (respObj.version as string) || PROTOCOL_VERSION,
                requestId: (respObj.requestId as string) || envelope.requestId,
                timestamp: (respObj.timestamp as number) || Date.now(),
                payload: respObj.payload !== undefined ? respObj.payload : respObj,
              };
              // Post response back to web application with exact origin
              window.postMessage(envelopeResponse, currentOrigin);
            }
          }
        );
      } catch (err: unknown) {
        const errMsg = err instanceof Error ? err.message : String(err);
        if (errMsg.includes('Extension context invalidated')) {
          // Expected when extension is reloaded or updated while web app tab remains open
          return;
        }
        console.error('[OpenAutomate Extension] Failed to send message to service worker:', err);
      }
    } else {
      console.warn('[OpenAutomate Extension] chrome.runtime.sendMessage unavailable.');
    }
  });

  // 5. Broadcast presence announcement to the web app
  window.postMessage(
    {
      source: 'OPENAUTOMATE_EXTENSION',
      type: 'EXTENSION_READY',
      version: PROTOCOL_VERSION,
      timestamp: Date.now(),
      payload: {
        origin: currentOrigin,
      },
    },
    currentOrigin
  );

  // 6. Relay broadcast messages from service worker to the web app
  if (typeof chrome !== 'undefined' && chrome.runtime?.onMessage) {
    chrome.runtime.onMessage.addListener((message: unknown) => {
      const msg = message as { type?: string; payload?: any };
      if (!msg || typeof msg !== 'object' || !msg.type) return;

      if (
        msg.type === 'SPY_ELEMENT_SELECTED' ||
        msg.type === 'SPY_STATE_UPDATE' ||
        msg.type === 'SPY_STATUS_CHANGED' ||
        msg.type === 'RECORDER_STATE_UPDATE' ||
        msg.type === 'PAIR_SUCCESS' ||
        msg.type === 'PAIR_REJECTED' ||
        msg.type === 'UNPAIR_SUCCESS'
      ) {
        window.postMessage(
          {
            source: 'OPENAUTOMATE_EXTENSION',
            type: msg.type,
            version: PROTOCOL_VERSION,
            timestamp: Date.now(),
            payload: msg.payload,
          },
          currentOrigin
        );
      }
    });
  }
})();
