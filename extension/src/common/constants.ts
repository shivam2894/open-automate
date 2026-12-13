/**
 * OpenAutomate Browser Extension — Canonical Constants (Phase E2)
 */

export const EXTENSION_VERSION = '1.0.0';
export const PROTOCOL_VERSION = '1.0.0';

export const DEFAULT_SERVER_URL = 'http://localhost:5173';
export const CDAC_SERVER_URL = 'http://egov-oam.pune.cdac.in';

/**
 * Protocol Timing & Bounds (Phase E2)
 */
export const PAIRING_CHALLENGE_TTL_MS = 60_000; // 60 seconds TTL for pending challenge
export const MAX_MESSAGE_PAYLOAD_BYTES = 65_536; // 64 KB maximum message size

/**
 * Storage Keys
 */
export const STORAGE_KEYS = {
  CONFIG: 'openautomate_config',
  SESSION_BUFFER: 'openautomate_session_buffer',
  APPROVED_ORIGINS: 'openautomate_approved_origins',
  ACTIVE_PAIRING: 'openautomate_active_pairing',
  PENDING_CHALLENGE: 'openautomate_pending_challenge',
  SPY_SESSION: 'openautomate_spy_session',
} as const;

/**
 * Allowed Origin Patterns (Strict Host matching)
 */
export const TRUSTED_ORIGIN_PATTERNS = [
  /^http:\/\/localhost(:\d+)?$/,
  /^http:\/\/127\.0\.0\.1(:\d+)?$/,
  /^http:\/\/egov-oam\.pune\.cdac\.in(:\d+)?$/,
  /^https:\/\/egov-oam\.pune\.cdac\.in(:\d+)?$/,
];

/**
 * Reconciled Canonical Locator Strategies (Section 8 of Architecture Specification).
 * Matches com.openautomate.model.LocatorStrategy in backend and frontend/src/types/index.ts.
 */
export const CANONICAL_LOCATOR_STRATEGIES = [
  'TEST_ID',
  'ROLE',
  'LABEL',
  'PLACEHOLDER',
  'TEXT',
  'ALT_TEXT',
  'CSS',
  'XPATH',
] as const;

export type CanonicalLocatorStrategy = typeof CANONICAL_LOCATOR_STRATEGIES[number];

/**
 * Phase E3: Recording Bounds & Action Types
 */
export const MAX_RECORDED_STEPS = 500;
export const MAX_INPUT_TEXT_LENGTH = 1000;
export const INPUT_DEBOUNCE_DELAY_MS = 300;

/**
 * Phase E3 / Phase 9 Stage B5: Canonical Recording Action Types
 */
export const SUPPORTED_RECORDER_ACTIONS = [
  // Navigation & Core Interaction
  'OPEN_URL',
  'CLICK',
  'DOUBLE_CLICK',
  'RIGHT_CLICK',
  'HOVER',
  'DRAG_TO',
  'SCROLL_PAGE',
  'SET_TEXT',
  'CLEAR_TEXT',
  'SELECT_OPTION',
  'SELECT_CUSTOM_OPTION',
  'PRESS_KEY',
  'SUBMIT',

  // Form Controls & Toggles
  'CHECK',
  'UNCHECK',
  'SET_CHECKED',
  'SELECT_RADIO',
  'SET_RANGE_VALUE',
  'SET_COLOR',
  'SET_DATE_TIME',
  'UPLOAD_FILE',

  // Phase 9 Advanced Element Actions
  'SET_CONTENTEDITABLE_TEXT',
  'FORMAT_RICH_TEXT',
  'SELECT_COMBOBOX_OPTION',
  'SELECT_CALENDAR_DATE',
  'SET_SLIDER_VALUE',
  'INTERACT_TABLE_CELL',
  'EXPAND_TREE_NODE',
  'SELECT_TREE_NODE',
  'SCROLL_TO_VIRTUAL_ITEM',

  // Browser Dialog & Tab/Window Lifecycle Actions
  'HANDLE_DIALOG',
  'SWITCH_TAB',
  'CLOSE_TAB',
  'SWITCH_TO_MAIN_TAB',
] as const;

export type SupportedRecorderAction = typeof SUPPORTED_RECORDER_ACTIONS[number];

/**
 * Phase 9 Stage B5: Composite Element Archetypes
 */
export const ELEMENT_ARCHETYPES = [
  'STANDARD',
  'COMBOBOX',
  'RICH_TEXT',
  'CALENDAR',
  'SLIDER',
  'TABLE',
  'TABLE_CELL',
  'TREE',
  'TREE_NODE',
  'VIRTUAL_LIST',
] as const;

export type ElementArchetype = typeof ELEMENT_ARCHETYPES[number];

/**
 * Sensitive field regex heuristics (passwords, tokens, pins, cards, secrets, national/tax IDs)
 */
export const SENSITIVE_FIELD_REGEX = /(password|passwd|pwd|secret|token|api[-_]?key|auth[-_]?(code|token)?|bearer|otp|cvv|cvc|credit[-_]?card|card[-_]?number|ssn|tax[-_]?id|ein|national[-_]?id|pin)/i;

/**
 * Phase E4: Object Spy Bounds & Controls
 */
export const MAX_LOCATOR_VALUE_LENGTH = 1000;
export const MAX_METADATA_TEXT_LENGTH = 150;
export const MAX_SUGGESTED_NAME_LENGTH = 64;
export const MAX_STAGED_OBJECTS = 200;
export const SPY_THROTTLE_DELAY_MS = 30;

