/**
 * OpenAutomate Browser Extension — Runtime Protocol Validation (Phase E2)
 *
 * Enforces strict runtime validation on all incoming postMessage and
 * chrome.runtime messages to guarantee schema integrity and prevent tampering.
 */

import {
  CANONICAL_LOCATOR_STRATEGIES,
  MAX_INPUT_TEXT_LENGTH,
  MAX_LOCATOR_VALUE_LENGTH,
  MAX_MESSAGE_PAYLOAD_BYTES,
  MAX_METADATA_TEXT_LENGTH,
  PROTOCOL_VERSION,
  SUPPORTED_RECORDER_ACTIONS,
  TRUSTED_ORIGIN_PATTERNS,
} from './constants';
import type {
  ErrorPayload,
  ExtensionMessageType,
  InspectedElementMetadata,
  LocatorCandidate,
  LocatorValidationRequest,
  ProtocolMessageEnvelope,
  RecordedStepItem,
} from './types';

export const WEBAPP_PERMITTED_MESSAGE_TYPES: ReadonlySet<ExtensionMessageType> = new Set([
  'PING_EXTENSION',
  'PAIR_REQUEST',
  'PAIR_CANCEL',
  'UNPAIR_REQUEST',
  'GET_PAIRING_STATUS',
  'RECORDER_GET_STATE',
  'RECORDER_START',
  'RECORDER_PAUSE',
  'RECORDER_RESUME',
  'RECORDER_STOP',
  'RECORDER_DISCARD',
  // Phase E4: WebApp Spy Messages
  'SPY_START',
  'SPY_STOP',
  'SPY_PAUSE',
  'SPY_RESUME',
  'SPY_GET_STATE',
  'SPY_VALIDATE_LOCATOR',
  'SPY_CLEAR_SELECTION',
]);

export const EXTENSION_PERMITTED_MESSAGE_TYPES: ReadonlySet<ExtensionMessageType> = new Set([
  'PONG_EXTENSION',
  'PAIR_PENDING_APPROVAL',
  'PAIR_SUCCESS',
  'PAIR_REJECTED',
  'UNPAIR_SUCCESS',
  'PAIRING_STATUS_RESPONSE',
  'ERROR_RESPONSE',
  'RECORDER_STATE_UPDATE',
  // Phase E4: Extension Spy Messages
  'SPY_STATE_UPDATE',
  'SPY_ELEMENT_SELECTED',
  'SPY_VALIDATE_RESULT',
  'SPY_START_RESPONSE',
  'SPY_STOP_RESPONSE',
  'SPY_PAUSE_RESPONSE',
  'SPY_RESUME_RESPONSE',
  'SPY_GET_STATE_RESPONSE',
  'SPY_VALIDATE_LOCATOR_RESPONSE',
  'SPY_CLEAR_SELECTION_RESPONSE',
  'RECORDER_START_RESPONSE',
  'RECORDER_STOP_RESPONSE',
  'RECORDER_PAUSE_RESPONSE',
  'RECORDER_RESUME_RESPONSE',
  'RECORDER_DISCARD_RESPONSE',
  'RECORDER_GET_STATE_RESPONSE',
]);

const VALID_MESSAGE_TYPES: ReadonlySet<ExtensionMessageType> = new Set([
  ...WEBAPP_PERMITTED_MESSAGE_TYPES,
  ...EXTENSION_PERMITTED_MESSAGE_TYPES,
  'PING',
  'PONG',
  'GET_CONFIG',
  'SET_CONFIG',
  'GET_SESSION_BUFFER',
  'CLEAR_SESSION_BUFFER',
  'PAIR_APPROVE_INTERNAL',
  'PAIR_REJECT_INTERNAL',
  'RECORDER_START',
  'RECORDER_PAUSE',
  'RECORDER_RESUME',
  'RECORDER_STOP',
  'RECORDER_DISCARD',
  'RECORDER_EVENT',
  'RECORDER_FLUSH',
  'SPY_START',
  'SPY_STOP',
  'SPY_PAUSE',
  'SPY_RESUME',
  'SPY_GET_STATE',
  'SPY_STATE_UPDATE',
  'SPY_ELEMENT_SELECTED',
  'SPY_VALIDATE_LOCATOR',
  'SPY_VALIDATE_RESULT',
  'SPY_CLEAR_SELECTION',
]);

const PROJECT_ID_PATTERN = /^[a-zA-Z0-9_-]{1,64}$/;

/**
 * Validates an origin against the trusted OpenAutomate origin patterns.
 */
export function isTrustedOrigin(origin: string): boolean {
  if (!origin || typeof origin !== 'string') {
    return false;
  }
  return TRUSTED_ORIGIN_PATTERNS.some((pattern) => pattern.test(origin.trim()));
}

/**
 * Checks if a target URL is eligible for recording.
 * Rejects chrome://, edge://, about:, file:, and browser webstores.
 */
export function isEligibleUrlForRecording(url?: string): boolean {
  if (!url || typeof url !== 'string') return false;
  const trimmed = url.trim();
  if (!trimmed.startsWith('http://') && !trimmed.startsWith('https://')) return false;
  if (
    trimmed.includes('chrome.google.com/webstore') ||
    trimmed.includes('chromewebstore.google.com') ||
    trimmed.includes('microsoftedge.microsoft.com/addons')
  ) {
    return false;
  }
  return true;
}

/**
 * Validates a single recorded step item structure.
 */
export function validateRecordedStepItem(raw: unknown): { valid: boolean; error?: string } {
  if (!raw || typeof raw !== 'object') {
    return { valid: false, error: 'Step item must be a non-null object.' };
  }
  const step = raw as Partial<RecordedStepItem>;
  if (typeof step.sequence !== 'number' || step.sequence < 1 || !Number.isInteger(step.sequence)) {
    return { valid: false, error: 'Step sequence must be a positive integer.' };
  }
  if (typeof step.action !== 'string' || !SUPPORTED_RECORDER_ACTIONS.includes(step.action as any)) {
    return { valid: false, error: `Invalid action '${String(step.action)}'. Must be one of: ${SUPPORTED_RECORDER_ACTIONS.join(', ')}` };
  }
  if (typeof step.timestamp !== 'number' || step.timestamp <= 0) {
    return { valid: false, error: 'Step timestamp must be a valid positive number.' };
  }
  if (step.textValue !== undefined && typeof step.textValue === 'string') {
    if (step.textValue.length > MAX_INPUT_TEXT_LENGTH) {
      return { valid: false, error: `Step textValue exceeds maximum allowed length of ${MAX_INPUT_TEXT_LENGTH}.` };
    }
  }
  if (step.locators !== undefined) {
    if (!Array.isArray(step.locators)) {
      return { valid: false, error: 'Step locators must be an array of LocatorCandidates.' };
    }
    for (const loc of step.locators) {
      if (!loc || typeof loc !== 'object' || !loc.strategy || !loc.value) {
        return { valid: false, error: 'Invalid locator candidate: missing strategy or value.' };
      }
      if (!CANONICAL_LOCATOR_STRATEGIES.includes(loc.strategy)) {
        return { valid: false, error: `Invalid locator strategy '${String(loc.strategy)}'.` };
      }
    }
  }
  return { valid: true };
}

/**
 * Validates a project ID string.
 */
export function isValidProjectId(projectId?: string): boolean {
  if (!projectId) return true; // Optional field
  return typeof projectId === 'string' && PROJECT_ID_PATTERN.test(projectId.trim());
}

export interface ValidationResult<T = unknown> {
  valid: boolean;
  error?: ErrorPayload;
  envelope?: ProtocolMessageEnvelope<T>;
}

/**
 * Performs comprehensive runtime schema validation on an incoming message.
 */
export function validateProtocolEnvelope<T = unknown>(
  raw: unknown,
  expectedSource: 'OPENAUTOMATE_WEBAPP' | 'OPENAUTOMATE_EXTENSION'
): ValidationResult<T> {
  if (!raw || typeof raw !== 'object') {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Message must be a non-null object.',
        recoverable: true,
      },
    };
  }

  // Size limit check
  try {
    const serialized = JSON.stringify(raw);
    if (serialized.length > MAX_MESSAGE_PAYLOAD_BYTES) {
      return {
        valid: false,
        error: {
          code: 'PAYLOAD_TOO_LARGE',
          message: `Message exceeds maximum allowed size of ${MAX_MESSAGE_PAYLOAD_BYTES} bytes.`,
          recoverable: false,
        },
      };
    }
  } catch {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Message could not be serialized to JSON.',
        recoverable: true,
      },
    };
  }

  const obj = raw as Record<string, unknown>;

  // Check source
  if (obj.source !== expectedSource) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: `Invalid message source: expected '${expectedSource}', received '${String(obj.source)}'.`,
        recoverable: true,
      },
    };
  }

  // Check protocol version
  if (obj.version !== PROTOCOL_VERSION) {
    return {
      valid: false,
      error: {
        code: 'INVALID_PROTOCOL_VERSION',
        message: `Unsupported protocol version '${String(obj.version)}'. Expected '${PROTOCOL_VERSION}'.`,
        recoverable: false,
      },
    };
  }

  // Check message type against source permissions
  if (typeof obj.type !== 'string') {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Missing or non-string message type.',
        recoverable: true,
      },
    };
  }

  const msgType = obj.type as ExtensionMessageType;
  if (!VALID_MESSAGE_TYPES.has(msgType)) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: `Unrecognized or invalid message type '${String(obj.type)}'.`,
        recoverable: true,
      },
    };
  }

  if (expectedSource === 'OPENAUTOMATE_WEBAPP' && !WEBAPP_PERMITTED_MESSAGE_TYPES.has(msgType)) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: `Message type '${msgType}' is not authorized for source 'OPENAUTOMATE_WEBAPP'.`,
        recoverable: true,
      },
    };
  }

  if (expectedSource === 'OPENAUTOMATE_EXTENSION' && !EXTENSION_PERMITTED_MESSAGE_TYPES.has(msgType)) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: `Message type '${msgType}' is not authorized for source 'OPENAUTOMATE_EXTENSION'.`,
        recoverable: true,
      },
    };
  }

  // Check requestId
  if (typeof obj.requestId !== 'string' || obj.requestId.trim().length === 0) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Missing or empty requestId string.',
        recoverable: true,
      },
    };
  }

  // Check timestamp
  if (typeof obj.timestamp !== 'number' || isNaN(obj.timestamp) || obj.timestamp <= 0) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Missing or invalid timestamp.',
        recoverable: true,
      },
    };
  }

  // Validate payload object
  if (obj.payload !== undefined && (typeof obj.payload !== 'object' || obj.payload === null)) {
    return {
      valid: false,
      error: {
        code: 'SCHEMA_VALIDATION_ERROR',
        message: 'Payload must be an object if defined.',
        recoverable: true,
      },
    };
  }

  // Specific payload check for PAIR_REQUEST: validate projectId if present
  if (obj.type === 'PAIR_REQUEST' && obj.payload) {
    const payload = obj.payload as Record<string, unknown>;
    if (payload.projectId !== undefined && !isValidProjectId(payload.projectId as string)) {
      return {
        valid: false,
        error: {
          code: 'SCHEMA_VALIDATION_ERROR',
          message: 'Invalid projectId format. Must be alphanumeric with hyphens/underscores (max 64 chars).',
          recoverable: true,
        },
      };
    }
  }

  return {
    valid: true,
    envelope: raw as ProtocolMessageEnvelope<T>,
  };
}

/**
 * Phase E4: Validates an interactive locator validation request.
 */
export function validateLocatorValidationRequest(raw: unknown): { valid: boolean; error?: string } {
  if (!raw || typeof raw !== 'object') {
    return { valid: false, error: 'Locator validation request must be a non-null object.' };
  }
  const req = raw as Partial<LocatorValidationRequest>;
  if (!req.strategy || !(CANONICAL_LOCATOR_STRATEGIES as readonly string[]).includes(req.strategy)) {
    return {
      valid: false,
      error: `Invalid locator strategy '${req.strategy}'. Must be one of: ${CANONICAL_LOCATOR_STRATEGIES.join(', ')}`,
    };
  }
  if (typeof req.value !== 'string' || req.value.trim().length === 0) {
    return { valid: false, error: 'Locator value must be a non-empty string.' };
  }
  if (req.value.length > MAX_LOCATOR_VALUE_LENGTH) {
    return {
      valid: false,
      error: `Locator value exceeds maximum allowed length (${MAX_LOCATOR_VALUE_LENGTH} characters).`,
    };
  }
  return { valid: true };
}

/**
 * Phase E4: Validates inspected element metadata.
 */
export function validateInspectedElementMetadata(raw: unknown): { valid: boolean; error?: string } {
  if (!raw || typeof raw !== 'object') {
    return { valid: false, error: 'Inspected metadata must be a non-null object.' };
  }
  const meta = raw as Partial<InspectedElementMetadata>;
  if (typeof meta.tagName !== 'string' || meta.tagName.trim().length === 0) {
    return { valid: false, error: 'tagName is required.' };
  }
  if (typeof meta.visible !== 'boolean' || typeof meta.enabled !== 'boolean') {
    return { valid: false, error: 'visible and enabled must be boolean flags.' };
  }
  if (meta.textPreview && meta.textPreview.length > MAX_METADATA_TEXT_LENGTH) {
    return {
      valid: false,
      error: `textPreview exceeds maximum allowed length (${MAX_METADATA_TEXT_LENGTH} characters).`,
    };
  }
  // Privacy invariant: isSensitive true must not contain non-empty textPreview or value
  if (meta.isSensitive && meta.textPreview && meta.textPreview.length > 0) {
    return { valid: false, error: 'Sensitive element text preview must be scrubbed to empty string.' };
  }
  return { valid: true };
}


