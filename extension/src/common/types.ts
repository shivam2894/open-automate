/**
 * OpenAutomate Browser Extension — Core Type Definitions (Phase E2)
 *
 * Expands core types to include typed message envelopes, runtime validation
 * structures, and pairing lifecycle state machine contracts.
 */

import type { CanonicalLocatorStrategy, ElementArchetype } from './constants';
export type { CanonicalLocatorStrategy, ElementArchetype };

export const PROTOCOL_VERSION = '1.0.0';

export type RecordingStatus = 'IDLE' | 'RECORDING' | 'PAUSED' | 'STOPPED' | 'INTERRUPTED';
export type SpyStatus = 'IDLE' | 'INSPECTING' | 'PAUSED' | 'ELEMENT_SELECTED' | 'STOPPED' | 'INTERRUPTED';

export type PairingState = 'UNPAIRED' | 'PAIRING_PENDING' | 'PAIRED' | 'REJECTED';

export interface ExtensionConfig {
  serverUrl: string;
  activeProjectId?: string;
  paired: boolean;
  lastPairedAt?: string;
  version: string;
}

export interface ActivePairingContext {
  pairingId: string;
  origin: string;
  projectId?: string;
  projectName?: string;
  pairedAt: number;
}

export interface PendingPairingChallenge {
  pairingId: string;
  origin: string;
  projectId?: string;
  projectName?: string;
  challenge: string;
  requestedAt: number;
  expiresAt: number;
}

export interface LocatorCandidate {
  strategy: CanonicalLocatorStrategy;
  value: string;
  priority?: number;
  score?: number;
  enabled?: boolean;
  isUnique?: boolean;
  unique?: boolean;
  matchCount?: number;
  isValid?: boolean;
  valid?: boolean;
  matchesTarget?: boolean;
  description?: string;
}

export interface InspectedElementMetadata {
  tagName: string;
  id: string;
  name: string;
  type: string;
  role: string;
  accessibleName: string;
  labelText: string;
  placeholder: string;
  alt: string;
  title: string;
  testId: string;
  testIdAttr?: string;
  textPreview: string;
  className: string;
  visible: boolean;
  enabled: boolean;
  isSensitive: boolean;
  boundingRect?: {
    top: number;
    left: number;
    width: number;
    height: number;
  };
  // Phase 9 Stage B5 additions
  archetype?: ElementArchetype;
  interactionCapabilities?: string[];
  compositeContext?: Record<string, any>;
}

export interface LocatorValidationRequest {
  sessionId?: string;
  strategy: CanonicalLocatorStrategy;
  value: string;
}

export interface LocatorValidationResult {
  strategy: CanonicalLocatorStrategy;
  value: string;
  matchCount: number;
  isUnique: boolean;
  isValid: boolean;
  matchesTarget?: boolean;
  errorMessage?: string;
}

export interface SpySessionState {
  sessionId: string;
  tabId?: number;
  targetUrl: string;
  status: SpyStatus;
  selectedElement?: InspectedElementMetadata | null;
  candidates?: LocatorCandidate[];
  suggestedName?: string;
  pairedProjectId?: string;
  pairedOrigin?: string;
  startedAt: string;
  lastUpdatedAt: string;
  interruptedReason?: string;
}

export type TargetScope = 'ROOT_DOCUMENT' | 'EXPLICIT_FRAME_ANCESTRY' | 'ACTIVE_FRAME_SCOPE';

export interface FrameAncestryEntry {
  level: number;
  frameName?: string;
  expectedUrlPattern?: string;
  locators: LocatorCandidate[];
}

export type FrameInspectionDisposition =
  | 'FRAME_DISCOVERY_SUCCESS'
  | 'CONTAINER_ONLY_CAPTURE'
  | 'UNINSPECTABLE_FRAME';

export interface FrameDiscoveryMessage<T = unknown> {
  protocol: 'OPENAUTOMATE_FRAME_DISCOVERY_V1';
  messageId: string;
  nonce: string;
  epoch: number;
  senderOrigin: string;
  action: 'DISCOVER_REQUEST' | 'DISCOVER_RESPONSE' | 'INSPECT_REQUEST' | 'INSPECT_RESPONSE';
  payload?: T;
}

export interface StagedTestObject {
  schemaVersion?: string;
  id: string;
  name: string;
  description?: string;
  category?: string;
  targetScope?: TargetScope;
  isIframeContainer?: boolean;
  frameAncestry?: FrameAncestryEntry[];
  preferredLocator?: LocatorCandidate;
  locators: LocatorCandidate[];
  metadata?: InspectedElementMetadata;
  stagedAt: string;
  status: 'STAGED_LOCAL';
}

export interface RecordedStepItem {
  id?: string;
  sequence: number;
  action: string;
  frameLevel?: number;
  framePath?: string;
  frameAncestry?: FrameAncestryEntry[];
  locators?: LocatorCandidate[];
  destinationLocators?: LocatorCandidate[];
  destinationTargetDescription?: string;
  destinationSuggestedObjectName?: string;
  targetDescription?: string;
  targetObjectId?: string;
  targetUrl?: string;
  navigatedTo?: string;
  elementSignature?: string;
  textValue?: string;
  optionValue?: string;
  optionLabel?: string;
  optionValues?: string[];
  optionLabels?: string[];
  value?: any;
  key?: string;
  direction?: string;
  amount?: number;
  deltaX?: number;
  deltaY?: number;
  submitter?: {
    tagName: string;
    id?: string;
    name?: string;
    text?: string;
    locators?: LocatorCandidate[];
  };
  description?: string;
  isSensitive?: boolean;
  timestamp: number;
  tabId?: number;
  // Phase 9 Stage B5 parameter additions
  parameters?: Record<string, any>;
  archetype?: ElementArchetype;
  searchQuery?: string;
  exactMatch?: boolean;
  closeAfterSelect?: boolean;
  portalSelector?: string;
  date?: string;
  endDate?: string;
  dateFormat?: string;
  targetValue?: number;
  handleIndex?: number;
  tolerance?: number;
  step?: number;
  rowIndex?: number;
  rowKey?: string;
  rowMatchColumn?: string;
  rowMatchValue?: string;
  columnIndex?: number;
  columnHeader?: string;
  operation?: string;
  cellValue?: string;
  expectedValue?: string;
  targetControlSelector?: string;
  commitMode?: string;
  nodePath?: string[] | string;
  desiredState?: string;
  selectionMode?: string;
  targetText?: string;
  targetSelector?: string;
  itemKey?: string;
  maxScrollIterations?: number;
  scrollDelta?: number;
  alignment?: string;
  command?: string;
  clearFirst?: boolean;
  pressEnterAfter?: boolean;
  typingDelayMs?: number;
}

export interface SessionBufferState {
  sessionId: string;
  tabId?: number;
  mainTabId?: number;
  trackedTabIds?: number[];
  tabUrls?: Record<number, string>;
  targetUrl: string;
  status: RecordingStatus;
  steps: RecordedStepItem[];
  sequenceCounter: number;
  pairedProjectId?: string;
  pairedOrigin?: string;
  startedAt: string;
  lastUpdatedAt: string;
  interruptedReason?: string;
  lastInteractionTimestamp?: number;
  lastInteractionStepSequence?: number;
  lastRedirectTimestamp?: number;
  pendingNavigationUrl?: string;
  pendingNavigationTimestamp?: number;
  explicitNavigationInProgress?: boolean;
  pendingTextFieldSignature?: string;
  pendingTextStepSequence?: number;
}

export type ExtensionMessageType =
  | 'PING'
  | 'PONG'
  | 'GET_CONFIG'
  | 'SET_CONFIG'
  | 'GET_SESSION_BUFFER'
  | 'CLEAR_SESSION_BUFFER'
  // Protocol E2 Message Types
  | 'PING_EXTENSION'
  | 'PONG_EXTENSION'
  | 'PAIR_REQUEST'
  | 'PAIR_CANCEL'
  | 'PAIR_PENDING_APPROVAL'
  | 'PAIR_SUCCESS'
  | 'PAIR_REJECTED'
  | 'PAIR_APPROVE_INTERNAL'
  | 'PAIR_REJECT_INTERNAL'
  | 'UNPAIR_REQUEST'
  | 'UNPAIR_SUCCESS'
  | 'GET_PAIRING_STATUS'
  | 'PAIRING_STATUS_RESPONSE'
  | 'ERROR_RESPONSE'
  // Phase E3: Web Recorder & HUD Message Types
  | 'RECORDER_START'
  | 'RECORDER_PAUSE'
  | 'RECORDER_RESUME'
  | 'RECORDER_STOP'
  | 'RECORDER_DISCARD'
  | 'RECORDER_GET_STATE'
  | 'RECORDER_STATE_UPDATE'
  | 'RECORDER_EVENT'
  | 'RECORDER_FLUSH'
  // Phase E4: Object Spy Message Types
  | 'SPY_START'
  | 'SPY_STOP'
  | 'SPY_PAUSE'
  | 'SPY_RESUME'
  | 'SPY_GET_STATE'
  | 'SPY_STATE_UPDATE'
  | 'SPY_ELEMENT_SELECTED'
  | 'SPY_VALIDATE_LOCATOR'
  | 'SPY_VALIDATE_RESULT'
  | 'SPY_CLEAR_SELECTION'
  | 'SPY_START_RESPONSE'
  | 'SPY_STOP_RESPONSE'
  | 'SPY_PAUSE_RESPONSE'
  | 'SPY_RESUME_RESPONSE'
  | 'SPY_GET_STATE_RESPONSE'
  | 'SPY_VALIDATE_LOCATOR_RESPONSE'
  | 'SPY_CLEAR_SELECTION_RESPONSE'
  | 'RECORDER_START_RESPONSE'
  | 'RECORDER_STOP_RESPONSE'
  | 'RECORDER_PAUSE_RESPONSE'
  | 'RECORDER_RESUME_RESPONSE'
  | 'RECORDER_DISCARD_RESPONSE'
  | 'RECORDER_GET_STATE_RESPONSE';

export interface ProtocolMessageEnvelope<T = unknown> {
  source: 'OPENAUTOMATE_WEBAPP' | 'OPENAUTOMATE_EXTENSION';
  type: ExtensionMessageType;
  version: typeof PROTOCOL_VERSION;
  requestId: string;
  timestamp: number;
  payload: T;
}

export type ExtensionMessage<T = unknown> = ProtocolMessageEnvelope<T>;

export interface ErrorPayload {
  code:
    | 'UNTRUSTED_ORIGIN'
    | 'INVALID_PROTOCOL_VERSION'
    | 'SCHEMA_VALIDATION_ERROR'
    | 'CHALLENGE_EXPIRED'
    | 'USER_REJECTED'
    | 'INVALID_STATE_TRANSITION'
    | 'PAYLOAD_TOO_LARGE'
    | 'SERVICE_WORKER_UNAVAILABLE'
    | 'UNAUTHORIZED_INTERNAL_OPERATION'
    | 'RECORDER_INELIGIBLE_PAGE'
    | 'RECORDER_LIMIT_REACHED'
    | 'SESSION_NOT_FOUND'
    | 'TAB_NOT_FOUND'
    | 'SPY_INELIGIBLE_PAGE'
    | 'SPY_CONFLICT_RECORDING'
    | 'LOCATOR_SYNTAX_ERROR'
    | 'TARGET_ELEMENT_LOST';
  message: string;
  recoverable: boolean;
}
