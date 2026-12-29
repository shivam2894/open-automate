export type ProjectType = 'WEB';

export interface ProjectSummary {
  id: string;
  name: string;
  description: string | null;
  projectType: ProjectType;
  path: string;
  createdAt: string;
}

export interface ProjectDescriptor {
  schemaVersion: string;
  name: string;
  description?: string;
  projectType: string;
  createdAt: string;
}

export interface ProjectDetails {
  id: string;
  name: string;
  description: string | null;
  projectType: ProjectType;
  path: string;
  createdAt: string;
  updatedAt: string;
  folders: string[];
  descriptor: ProjectDescriptor | null;
  valid: boolean;
}

export type GitInitOption = 'INIT_LOCAL' | 'CONNECT_REMOTE' | 'DEFERRED';

export interface CreateProjectPayload {
  name: string;
  description?: string;
  projectType: ProjectType;
  location?: string;
  gitOption?: GitInitOption;
  remoteUrl?: string;
  remoteName?: string;
  initialBranch?: string;
  syncUsername?: string;
  syncToken?: string;
  saveCredentials?: boolean;
}

export interface GitImportPayload {
  name: string;
  location?: string;
  remoteUrl: string;
  branchOrTag?: string;
  username?: string;
  token?: string;
  saveCredentials?: boolean;
  reuseExisting?: boolean;
  overwriteExisting?: boolean;
}

export interface WorkspaceConfig {
  defaultLocation: string;
  allowedLocations?: string[];
}

export interface ApiError {
  status: number;
  error: string;
  message: string;
  timestamp: string;
  validationErrors?: Record<string, string>;
  errors?: Record<string, string>;
}

// Stage 2: Object Repository Types

export type LocatorStrategy =
  | 'TEST_ID'
  | 'ROLE'
  | 'LABEL'
  | 'PLACEHOLDER'
  | 'TEXT'
  | 'ALT_TEXT'
  | 'CSS'
  | 'XPATH';

export type TargetScope = 'ROOT_DOCUMENT' | 'EXPLICIT_FRAME_ANCESTRY' | 'ACTIVE_FRAME_SCOPE';

export interface FrameAncestryEntry {
  level: number;
  frameName?: string;
  expectedUrlPattern?: string;
  locators: TestObjectLocator[];
}

export interface TestObjectLocator {
  id?: string;
  strategy: LocatorStrategy;
  value: string;
  priority: number;
  enabled: boolean;
  exact?: boolean;
}

export interface TestObjectSummary {
  id: string;
  name: string;
  description: string | null;
  category: string | null;
  targetScope?: TargetScope;
  isIframeContainer?: boolean;
  locatorsCount: number;
  primaryStrategy: LocatorStrategy | null;
  primaryValue: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface TestObject {
  schemaVersion: string;
  id: string;
  name: string;
  description: string | null;
  category: string | null;
  targetScope?: TargetScope;
  isIframeContainer?: boolean;
  frameAncestry?: FrameAncestryEntry[];
  locators: TestObjectLocator[];
  createdAt: string;
  updatedAt: string;
}

export interface CreateTestObjectPayload {
  name: string;
  description?: string;
  category?: string;
  targetScope?: TargetScope;
  isIframeContainer?: boolean;
  frameAncestry?: FrameAncestryEntry[];
  locators: TestObjectLocator[];
}

export interface UpdateTestObjectPayload {
  name: string;
  description?: string;
  category?: string;
  targetScope?: TargetScope;
  isIframeContainer?: boolean;
  frameAncestry?: FrameAncestryEntry[];
  locators: TestObjectLocator[];
}

// Stage 3: Test Case Types

export type ActionType =
  | 'OPEN_URL'
  | 'CLICK'
  | 'DOUBLE_CLICK'
  | 'RIGHT_CLICK'
  | 'HOVER'
  | 'DRAG_TO'
  | 'SCROLL_PAGE'
  | 'SET_TEXT'
  | 'CLEAR_TEXT'
  | 'SELECT_OPTION'
  | 'SELECT_CUSTOM_OPTION'
  | 'PRESS_KEY'
  | 'CHECK'
  | 'UNCHECK'
  | 'SET_CHECKED'
  | 'SELECT_RADIO'
  | 'SET_RANGE_VALUE'
  | 'SET_COLOR'
  | 'SET_DATE_TIME'
  | 'UPLOAD_FILE'
  | 'HANDLE_DIALOG'
  | 'SELECT_FILE_CHOOSER'
  | 'SWITCH_TAB'
  | 'CLOSE_TAB'
  | 'SWITCH_TO_MAIN_TAB'
  | 'SWITCH_FRAME'
  | 'SWITCH_TO_PARENT_FRAME'
  | 'DOWNLOAD_FILE'
  | 'WAIT_FOR_ELEMENT_VISIBLE'
  | 'WAIT_FOR_ELEMENT_HIDDEN'
  | 'WAIT_FOR_ELEMENT_PRESENT'
  | 'WAIT_FOR_ELEMENT_ABSENT'
  | 'WAIT_FOR_ELEMENT_ENABLED'
  | 'WAIT_FOR_ELEMENT_DISABLED'
  | 'WAIT_FOR_ELEMENT_STABLE'
  | 'WAIT_FOR_TEXT'
  | 'WAIT_FOR_ATTRIBUTE'
  | 'WAIT_FOR_URL'
  | 'WAIT_FOR_PAGE_READINESS'
  | 'WAIT_FOR_FUNCTION'
  | 'WAIT_FOR_NETWORK_RESPONSE'
  | 'VERIFY_ELEMENT_PRESENT'
  | 'VERIFY_ELEMENT_NOT_PRESENT'
  | 'VERIFY_ELEMENT_VISIBLE'
  | 'VERIFY_ELEMENT_NOT_VISIBLE'
  | 'VERIFY_ELEMENT_ENABLED'
  | 'VERIFY_ELEMENT_DISABLED'
  | 'VERIFY_CHECKED'
  | 'VERIFY_NOT_CHECKED'
  | 'VERIFY_RADIO_SELECTED'
  | 'VERIFY_RADIO_NOT_SELECTED'
  | 'VERIFY_SELECTED_OPTION'
  | 'VERIFY_TEXT'
  | 'VERIFY_ATTRIBUTE'
  | 'VERIFY_INPUT_VALUE'
  | 'VERIFY_ELEMENT_COUNT'
  | 'VERIFY_PAGE_TITLE'
  | 'VERIFY_URL'
  | 'SET_CONTENTEDITABLE_TEXT'
  | 'FORMAT_RICH_TEXT'
  | 'SELECT_COMBOBOX_OPTION'
  | 'SELECT_CALENDAR_DATE'
  | 'SET_SLIDER_VALUE'
  | 'INTERACT_TABLE_CELL'
  | 'EXPAND_TREE_NODE'
  | 'SELECT_TREE_NODE'
  | 'SCROLL_TO_VIRTUAL_ITEM'
  | 'MOCK_NETWORK_RESPONSE'
  | 'CLEAR_NETWORK_MOCKS'
  | 'GRANT_PERMISSIONS'
  | 'CLEAR_PERMISSIONS'
  | 'PAUSE_FOR_USER';

export type NodeType =
  | 'ACTION'
  | 'CONDITIONAL'
  | 'VARIABLE'
  | 'WAIT'
  | 'RETRY'
  | 'TRY_CATCH'
  | 'LOOP'
  | 'LOOP_CONTROL'
  | 'CALL_COMPONENT';

export type LogicalOperator = 'AND' | 'OR';

export type ConditionType =
  | 'ELEMENT_EXISTS'
  | 'ELEMENT_NOT_EXISTS'
  | 'ELEMENT_VISIBLE'
  | 'ELEMENT_NOT_VISIBLE'
  | 'ELEMENT_HIDDEN'
  | 'ELEMENT_ENABLED'
  | 'ELEMENT_DISABLED'
  | 'ELEMENT_CHECKED'
  | 'ELEMENT_TEXT_EQUALS'
  | 'ELEMENT_TEXT_CONTAINS'
  | 'ELEMENT_VALUE_EQUALS'
  | 'ELEMENT_ATTRIBUTE_EQUALS'
  | 'TEXT_EQUALS'
  | 'TEXT_CONTAINS'
  | 'TEXT_MATCHES_REGEX'
  | 'VARIABLE_COMPARE'
  | 'URL_EQUALS'
  | 'URL_CONTAINS'
  | 'URL_MATCHES_REGEX'
  | 'TITLE_CONTAINS'
  | 'ATTRIBUTE_EQUALS'
  | 'COUNT_COMPARE';

export type ComparisonOperator =
  | 'EQUALS'
  | 'NOT_EQUALS'
  | 'CONTAINS'
  | 'NOT_CONTAINS'
  | 'MATCHES_REGEX'
  | 'GREATER_THAN'
  | 'GREATER_THAN_OR_EQUAL'
  | 'LESS_THAN'
  | 'LESS_THAN_OR_EQUAL'
  | 'IS_EMPTY'
  | 'IS_NOT_EMPTY';

export interface ConditionClause {
  id?: string;
  conditionType: ConditionType;
  objectId?: string;
  variableName?: string;
  attributeName?: string;
  operator?: ComparisonOperator;
  expectedValue?: string;
  timeoutMs?: number;
  caseSensitive?: boolean;
  negated?: boolean;
}

export interface ConditionGroup {
  operator?: LogicalOperator;
  negated?: boolean;
  clauses?: ConditionClause[];
  nestedGroups?: ConditionGroup[];
}

export interface ConditionalBranch {
  branchKey: string;
  label?: string;
  condition?: ConditionGroup;
  nodes: TestNode[];
}

export interface TestNodeBase {
  id: string;
  nodeType: NodeType;
  name?: string;
  description?: string;
  disabled?: boolean;
}

export interface ActionNode extends TestNodeBase {
  nodeType: 'ACTION';
  action: ActionType;
  objectId?: string;
  parameters: Record<string, any>;
}

export interface ConditionalNode extends TestNodeBase {
  nodeType: 'CONDITIONAL';
  branches: ConditionalBranch[];
  elseNodes?: TestNode[];
}

export type VariableOperation =
  | 'SET'
  | 'SET_VARIABLE'
  | 'EXTRACT_TEXT'
  | 'CAPTURE_TEXT'
  | 'EXTRACT_ATTRIBUTE'
  | 'CAPTURE_ATTRIBUTE'
  | 'EXTRACT_VALUE'
  | 'CAPTURE_VALUE'
  | 'EXTRACT_COUNT'
  | 'COUNT_ELEMENTS'
  | 'INCREMENT'
  | 'DECREMENT'
  | 'CLEAR';

export interface VariableNode extends TestNodeBase {
  nodeType: 'VARIABLE';
  variableName: string;
  operation: VariableOperation | string;
  value?: string;
  objectId?: string;
  attributeName?: string;
  scope?: 'LOCAL' | 'FLOW' | 'ITERATION';
  sensitive?: boolean;
}

export interface WaitNode extends TestNodeBase {
  nodeType: 'WAIT';
  condition?: ConditionGroup;
  timeoutMs?: number;
  pollIntervalMs?: number;
}

export interface RetryNode extends TestNodeBase {
  nodeType: 'RETRY';
  policy?: { maxAttempts?: number; backoffMs?: number; exponentialBackoff?: boolean; retryOnReasons?: string[] };
  nodes: TestNode[];
}

export interface TryCatchNode extends TestNodeBase {
  nodeType: 'TRY_CATCH';
  errorVariableName?: string;
  tryNodes: TestNode[];
  catchNodes?: TestNode[];
  finallyNodes?: TestNode[];
}

export interface LoopNode extends TestNodeBase {
  nodeType: 'LOOP';
  loopType: 'WHILE' | 'REPEAT_UNTIL' | 'FOR_COUNT' | 'FOR_EACH';
  condition?: ConditionGroup;
  maxIterations?: number;
  count?: number;
  collectionVariable?: string;
  itemVariable?: string;
  indexVariable?: string;
  bodyNodes: TestNode[];
}

export interface LoopControlNode extends TestNodeBase {
  nodeType: 'LOOP_CONTROL';
  controlType: 'BREAK' | 'CONTINUE';
}

export interface CallComponentNode extends TestNodeBase {
  nodeType: 'CALL_COMPONENT';
  componentId: string;
  componentName?: string;
  inputBindings?: Record<string, any>;
  outputBindings?: Record<string, string>;
}

export type ComponentParameterType = 'STRING' | 'NUMBER' | 'BOOLEAN' | 'JSON' | 'SECRET';

export interface ComponentParameterDefinition {
  name: string;
  type: ComponentParameterType;
  required: boolean;
  defaultValue?: string;
  description?: string;
}

export interface FlowComponent {
  schemaVersion: string;
  id: string;
  projectId?: string;
  name: string;
  description?: string;
  inputParameters: ComponentParameterDefinition[];
  outputParameters: ComponentParameterDefinition[];
  nodes: TestNode[];
  createdAt?: string;
  updatedAt?: string;
}

export type TestNode =
  | ActionNode
  | ConditionalNode
  | VariableNode
  | WaitNode
  | RetryNode
  | TryCatchNode
  | LoopNode
  | LoopControlNode
  | CallComponentNode;

export type TestStep = ActionNode;

export interface TestCase {
  schemaVersion: string;
  id: string;
  name: string;
  description?: string;
  tags: string[];
  nodes: TestNode[];
  createdAt: string;
  updatedAt: string;
  importReceipt?: ImportReceipt;
  dataProvider?: DataProviderConfig;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

export interface TestCaseSummary {
  id: string;
  name: string;
  description?: string;
  tags: string[];
  stepCount: number;
  nodeCount?: number;
  createdAt: string;
  updatedAt: string;
  valid?: boolean;
}

export interface CreateTestCasePayload {
  name: string;
  description?: string;
  tags?: string[];
  nodes?: TestNode[];
  dataProvider?: DataProviderConfig;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

export interface UpdateTestCasePayload {
  name: string;
  description?: string;
  tags?: string[];
  nodes?: TestNode[];
  dataProvider?: DataProviderConfig;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

export type ValidationSeverity = 'ERROR' | 'WARNING';

export interface ValidationIssue {
  authoredNodeId?: string;
  nodePath?: string;
  stepId?: string;
  stepIndex?: number;
  field?: string;
  message: string;
  severity: ValidationSeverity;
}

export interface TestCaseValidationResult {
  valid: boolean;
  errorCount: number;
  warningCount: number;
  issues: ValidationIssue[];
}

export type ExecutionStatus = 'QUEUED' | 'DISPATCHED' | 'RUNNING' | 'WAITING_FOR_USER' | 'PASSED' | 'FAILED' | 'ERROR' | 'CANCEL_PENDING' | 'CANCELLED' | 'SKIPPED';
export type StepExecutionStatus = 'QUEUED' | 'PENDING' | 'STARTED' | 'RUNNING' | 'PASSED' | 'FAILED' | 'SKIPPED' | 'ERROR' | 'CANCELLED';

export interface LocatorAttempt {
  priority: number;
  strategy: string;
  locatorValue: string;
  status: string;
  message?: string;
  frameLevel?: number;
  framePath?: string;
}

export interface StepFailureDetails {
  errorCategory?: string;
  message?: string;
  targetObjectId?: string;
  targetObjectName?: string;
  attemptedLocatorCount?: number;
  locatorAttempts?: LocatorAttempt[];
  expectedValue?: string;
  actualValue?: string;
  technicalDetails?: string;
  frameLevel?: number;
  framePath?: string;
  diagnosticCode?: string;
  comparisonMode?: string;
  uncertain?: boolean;
}

export interface StepExecutionResult {
  invocationId?: string;
  invocationRevision?: number;
  eventId?: string;
  authoredNodeId?: string;
  parentInvocationId?: string;
  componentId?: string;
  executionPath?: string;
  depth?: number;
  nodeType?: NodeType;
  branchKey?: string;
  loopIteration?: number;
  attemptNumber?: number;
  skipReason?: string;
  conditionOutcome?: boolean;
  conditionSummary?: string;
  executionSeq?: number;
  errorCode?: string;
  stepId: string;
  stepIndex: number;
  stepName: string;
  action?: ActionType;
  status: StepExecutionStatus;
  resolvedObjectId?: string;
  resolvedObjectName?: string;
  matchedLocatorStrategy?: LocatorStrategy;
  matchedLocatorValue?: string;
  healed?: boolean;
  healedFromLocator?: string;
  healingConfidence?: number;
  healingReason?: string;
  durationMs: number;
  errorMessage?: string;
  diagnostic?: string;
  frameLevel?: number;
  framePath?: string;
  uncertain?: boolean;
  failureDetails?: StepFailureDetails;
  screenshotFilename?: string;
  claimGeneration?: number;
  dataIterationIndex?: number;
}

export interface ScreenshotArtifact {
  id?: string;
  invocationId?: string;
  executionSeq?: number;
  stepIndex: number;
  phase: 'FAILURE' | 'BEFORE' | 'AFTER' | 'BEFORE_STEP' | 'AFTER_STEP' | string;
  filename: string;
  storageKey: string;
  capturedAt?: string;
  fileSizeBytes?: number;
}

export interface TraceArtifact {
  filename?: string;
  storageKey?: string;
  status: 'RECORDED' | 'DISCARDED' | 'DISABLED' | 'FAILED';
  capturedAt?: string;
  fileSizeBytes?: number;
  errorMessage?: string;
}

export interface VideoArtifact {
  id?: string;
  executionId?: string;
  pageId?: string;
  popupIndex?: number;
  filename: string;
  storageKey: string;
  contentType?: string;
  fileSizeBytes?: number;
  sha256Hash?: string;
  capturedAt?: string;
}

export interface ConsoleMessageDto {
  timestamp?: string;
  level: 'DEBUG' | 'INFO' | 'WARN' | 'ERROR';
  text: string;
  location?: string;
  stepIndex?: number;
  invocationId?: string;
}

export interface ExecutionArtifactResponse {
  id: string;
  executionId: string;
  invocationId?: string;
  artifactType: string;
  filename: string;
  storageKey: string;
  contentType: string;
  fileSizeBytes?: number;
  sha256Hash?: string;
  stepIndex?: number;
  screenshotPhase?: string;
  traceCaptureStatus?: string;
  capturedAt?: string;
  existsOnDisk?: boolean;
  integrityValid?: boolean;
  localReferencePath?: string;
  deletedAt?: string;
  deletionReason?: string;
  retentionExpiresAt?: string;
}

export interface ImportedTrace {
  id: string;
  projectId: string;
  name: string;
  originalFilename: string;
  storagePath: string;
  sizeBytes: number;
  sha256Hash: string;
  validationStatus: string;
  errorMessage?: string;
  browserName?: string;
  browserVersion?: string;
  traceDurationMs?: number;
  metadata?: Record<string, any>;
  createdAt: string;
  updatedAt: string;
  createdByUserId?: string;
  updatedByUserId?: string;
  viewerUrl: string;
  downloadUrl: string;
}

export interface RenameTraceRequest {
  name: string;
}

export type BrowserEngine = 'CHROMIUM' | 'FIREFOX' | 'WEBKIT' | 'chromium' | 'firefox' | 'webkit';

export type ExecutionTarget = 'LOCAL_ENGINE' | 'DISTRIBUTED_GRID' | 'PERSONAL_AGENT';

export interface LocalAgentBrowserCapability {
  browserEngine: string;
  browserVersion?: string;
}

export interface LocalAgentSummary {
  workerId: string;
  displayName: string;
  status: string;
  os?: string;
  arch?: string;
  agentVersion?: string;
  browserCapabilities?: LocalAgentBrowserCapability[];
  lastHeartbeatAt?: string;
  pairedAt?: string;
  serverTime?: string;
}

export interface PairingTokenResponse {
  pairingCode: string;
  expiresAt: string;
  ttlSeconds: number;
}

export interface ExecutionResult {
  executionId: string;
  projectId: string;
  testCaseId: string;
  testCaseName: string;
  status: ExecutionStatus;
  browser?: BrowserEngine;
  headless?: boolean;
  startTime?: string;
  endTime?: string;
  durationMs: number;
  totalSteps?: number;
  errorMessage?: string;
  failedStepIndex?: number;
  failedInvocationId?: string;
  failureDetails?: StepFailureDetails;
  stepResults: StepExecutionResult[];
  traceArtifact?: TraceArtifact;
  screenshots?: ScreenshotArtifact[];
  screenshotArtifacts?: ScreenshotArtifact[];
  jsonReportPath?: string;
  htmlReportPath?: string;
  screenshotOnFailure?: boolean;
  screenshotBeforeStep?: boolean;
  screenshotAfterStep?: boolean;
  fullPageScreenshot?: boolean;
  traceMode?: 'OFF' | 'ON_FAILURE' | 'ALL';
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
  videoArtifacts?: VideoArtifact[];
  gitCommitSha?: string;
  cancellationReason?: string;
  cancellationRequestedAt?: string;
  cleanupStatus?: string;
  claimGeneration?: number;
  claimedByWorker?: string;
  claimExpiresAt?: string;
  pauseInstruction?: string;
  pauseVariableName?: string;
  pauseExpiresAt?: string;
  pauseStepIndex?: number;
  resumeArtifactId?: string;
  resumedAt?: string;
  lastHeartbeatAt?: string;
  dataIterationIndex?: number;
  totalIterations?: number;
  iterationDataSummary?: string;
  datasetPath?: string;
  datasetSha256?: string;
  executionTarget?: ExecutionTarget | null;
  targetWorkerId?: string | null;
  targetAgentName?: string | null;
  targetAgentOs?: string | null;
  distributed?: boolean;
  failureCategory?: string | null;
  iterationVariables?: Record<string, string>;
  parentExecutionId?: string;
  suiteExecutionId?: string;
}

export interface ExecutionSummary {
  executionId: string;
  projectId: string;
  parentExecutionId?: string;
  testCaseId: string;
  testCaseName: string;
  status: ExecutionStatus;
  startTime?: string;
  endTime?: string;
  durationMs: number;
  totalSteps: number;
  passedSteps: number;
  failedSteps: number;
  errorMessage?: string;
  gitCommitSha?: string;
  cancellationReason?: string;
  cancellationRequestedAt?: string;
  cleanupStatus?: string;
  claimedByWorker?: string;
  browser?: BrowserEngine;
  dataIterationIndex?: number;
  totalIterations?: number;
  datasetPath?: string;
  executionTarget?: ExecutionTarget | null;
  distributed?: boolean;
  targetAgentName?: string | null;
}

export interface ExecutionStepSyncResponse {
  steps: StepExecutionResult[];
  from_sequence: number;
  to_sequence: number;
  has_more: boolean;
  latest_committed_sequence: number;
}

export type TraceRecordingMode = 'OFF' | 'ON_FAILURE' | 'ALL';

export * from './dataset';
export * from './grid';

// Data Provider Configuration
export interface DataProviderConfig {
  datasetId?: string;
  mappingId?: string;
  mappingOverrides?: Record<string, string>;
  iterationFailurePolicy?: 'CONTINUE_ON_FAILURE' | 'STOP_ON_FAILURE';
  maxIterations?: number;
  type?: string;
  file?: string;
  mapping?: Record<string, string>;
}

export interface DatasetPreviewResponse {
  valid: boolean;
  format?: string;
  filePath?: string;
  sha256?: string;
  rowCount: number;
  columns: string[];
  previewRows: Record<string, string>[];
  errorMessage?: string;
}


export interface ExecutionRequest {
  headless?: boolean;
  timeoutMs?: number;
  slowMoMs?: number;
  browser?: BrowserEngine;
  browserEngine?: BrowserEngine;
  screenshotOnFailure?: boolean;
  screenshotBeforeStep?: boolean;
  screenshotAfterStep?: boolean;
  fullPageScreenshot?: boolean;
  traceMode?: TraceRecordingMode;
  captureScreenshotsOnFailure?: boolean;
  captureScreenshotsBeforeStep?: boolean;
  captureScreenshotsAfterStep?: boolean;
  captureFullPageScreenshots?: boolean;
  traceRecordingMode?: TraceRecordingMode;
  gitRevision?: string;
  distributed?: boolean;
  executionTarget?: ExecutionTarget;
  targetWorkerId?: string;
  dataIterationIndex?: number;
  totalIterations?: number;
  iterationDataSummary?: string;
  datasetPath?: string;
  datasetSha256?: string;
  iterationVariables?: Record<string, string>;
  dataProvider?: DataProviderConfig;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

// Stage 5: Web Spy / Object Spy Types

export type WebSpySessionStatus = 'STARTING' | 'ACTIVE' | 'ELEMENT_SELECTED' | 'CLOSED' | 'ERROR';

export interface InspectedElementMetadata {
  tagName: string;
  id: string;
  name: string;
  type: string;
  value: string;
  placeholder: string;
  title: string;
  alt: string;
  testId: string;
  testIdAttr?: string;
  role: string;
  ariaLabel: string;
  ariaLabelledBy: string;
  labelText: string;
  innerText: string;
  className: string;
  visible: boolean;
  enabled: boolean;
  xpath: string;
  cssSelector: string;
  textPreview?: string;
  isSensitive?: boolean;
}

export interface LocatorCandidate {
  strategy: LocatorStrategy;
  value: string;
  exact: boolean;
  priority: number;
  enabled: boolean;
  matchCount: number;
  unique: boolean;
  valid: boolean;
  score?: number;
  description?: string;
}

export type ExtensionSpyStatus =
  | 'IDLE'
  | 'INSPECTING'
  | 'PAUSED'
  | 'ELEMENT_SELECTED'
  | 'STOPPED'
  | 'INTERRUPTED';

export interface StagedTestObject {
  id: string;
  projectId?: string;
  name: string;
  description?: string;
  category?: string;
  preferredLocator?: LocatorCandidate;
  locators: LocatorCandidate[];
  metadata?: InspectedElementMetadata | null;
  stagedAt: string;
  status: 'STAGED_LOCAL' | 'PERSISTING' | 'PERSISTED';
  errorMessage?: string;
}

export interface WebSpySessionResponse {
  sessionId: string;
  projectId: string;
  status: WebSpySessionStatus;
  currentUrl: string;
  pageTitle: string;
  inspectModeActive: boolean;
  selectedElement: InspectedElementMetadata | null;
  locatorCandidates: LocatorCandidate[];
  errorMessage?: string;
  createdAt: string;
  lastActivityAt: string;
}

export interface StartWebSpySessionPayload {
  url: string;
  headless?: boolean;
}

export interface NavigateSessionPayload {
  url: string;
}

export interface ToggleInspectModePayload {
  enabled: boolean;
}

export interface SelectElementPayload {
  selector?: string;
  x?: number;
  y?: number;
}

export interface ValidateLocatorPayload {
  strategy: LocatorStrategy;
  value: string;
  exact?: boolean;
}

export interface ValidateLocatorResult {
  strategy: LocatorStrategy;
  value: string;
  matchCount: number;
  unique: boolean;
  valid: boolean;
  errorMessage?: string;
}

export interface SaveInspectedObjectPayload {
  name: string;
  description?: string;
  category?: string;
  locators: TestObjectLocator[];
}

// Stage 6: Web Recorder Types

export type WebRecorderSessionStatus = 'INITIALIZING' | 'RECORDING' | 'PAUSED' | 'STOPPED' | 'CLOSED' | 'ERROR';

export interface RecordedStep {
  id: string;
  sequence: number;
  actionType: ActionType;
  name: string;
  targetObjectId?: string | null;
  targetObjectName?: string | null;
  parameters: Record<string, unknown>;
  elementMetadata?: InspectedElementMetadata | null;
  status: 'VALID' | 'WARNING' | 'NEEDS_REVIEW';
  timestamp: string;
  clientSequence?: number;
  clientTimestamp?: number;
}

export interface WebRecorderSessionResponse {
  sessionId: string;
  projectId: string;
  status: WebRecorderSessionStatus;
  targetUrl: string;
  currentUrl: string;
  pageTitle: string;
  createdAt: string;
  lastActivityAt: string;
  stoppedAt?: string | null;
  errorMessage?: string | null;
  steps: RecordedStep[];
  capturedObjectsCount: number;
  capturedObjects?: TestObject[];
}

export interface StartRecorderSessionPayload {
  url: string;
  headless?: boolean;
}

export interface AddRecorderAssertionPayload {
  actionType: ActionType;
  targetObjectId?: string;
  expectedText?: string;
  name?: string;
}

export interface UpdateRecordedStepsPayload {
  steps: RecordedStep[];
}

export interface SaveRecordedTestCasePayload {
  name: string;
  description?: string;
  tags?: string[];
  steps?: RecordedStep[];
}

// Phase E5B: Recorder Import & Execution Integration Types

export interface ImportReceipt {
  operationId: string;
  payloadSha256: string;
  importedAt: string;
  createdObjectIds: string[];
  reusedObjectIds: string[];
  importedStepCount: number;
  omittedStepCount: number;
  warnings: string[];
}

export interface ImportLocatorCandidate {
  strategy: LocatorStrategy;
  value: string;
  priority: number;
  uniquenessScore?: number;
  matchCount?: number;
}

export interface ImportSubmitterMetadata {
  tagName?: string;
  type?: string;
  id?: string;
  name?: string;
  text?: string;
  value?: string;
  accessibleName?: string;
}

export interface ImportRecordedTestStep {
  clientSequence: number;
  action: ActionType | 'SUBMIT';
  targetUrl?: string;
  targetDescription?: string;
  suggestedObjectName?: string;
  parameters?: Record<string, any>;
  locators?: ImportLocatorCandidate[];
  isSensitive?: boolean;
  navigatedTo?: string;
  submitter?: ImportSubmitterMetadata;
}

export interface ImportRecordedTestCaseRequest {
  recordingSessionId: string;
  importOperationId: string;
  payloadSha256?: string;
  name: string;
  description?: string;
  tags?: string[];
  steps: ImportRecordedTestStep[];
}

export interface ImportRecordedTestCaseResponse {
  testCase: TestCase;
  createdObjects: TestObjectSummary[];
  reusedObjects: TestObjectSummary[];
  importedStepCount: number;
  omittedStepCount: number;
  warnings: string[];
  receipt: ImportReceipt;
  isReplay?: boolean;
}

// Stage 7: Test Suites & Sequential Suite Execution Types

export type FailurePolicy = 'CONTINUE_ON_FAILURE' | 'STOP_ON_FAILURE';

export type SuiteBrowserMode = 'ISOLATED' | 'SHARED_SESSION';

export interface TestSuiteTestCaseLink {
  id: string;
  testCaseId: string;
  testCaseName?: string;
  order: number;
  exists?: boolean;
  dataProvider?: DataProviderConfig;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

export type NotificationTrigger = 'ALWAYS' | 'ON_FAILURE';

export interface SuiteNotificationConfig {
  emailEnabled: boolean;
  recipientEmails: string[];
  notifyOn: NotificationTrigger;
}

export interface TestSuite {
  schemaVersion: string;
  id: string;
  name: string;
  description?: string | null;
  tags: string[];
  failurePolicy: FailurePolicy;
  browserMode: SuiteBrowserMode;
  browser?: BrowserEngine;
  parallelWorkers?: number;
  notifications?: SuiteNotificationConfig;
  testCases: TestSuiteTestCaseLink[];
  testCasesCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface CreateTestSuitePayload {
  name: string;
  description?: string;
  tags?: string[];
  failurePolicy?: FailurePolicy;
  browserMode?: SuiteBrowserMode;
  browser?: BrowserEngine;
  parallelWorkers?: number;
  notifications?: SuiteNotificationConfig;
  testCaseIds?: string[];
}

export interface UpdateTestSuitePayload {
  name: string;
  description?: string;
  tags?: string[];
  failurePolicy?: FailurePolicy;
  browserMode?: SuiteBrowserMode;
  browser?: BrowserEngine;
  parallelWorkers?: number;
  notifications?: SuiteNotificationConfig;
  testCases: { id?: string; testCaseId: string; order: number; dataProvider?: DataProviderConfig }[];
}

export interface ReorderTestCasesPayload {
  orderedLinkIds: string[];
}

export interface StartSuiteExecutionPayload {
  headless?: boolean;
  slowMoMs?: number;
  timeoutMs?: number;
  browserMode?: SuiteBrowserMode;
  browser?: BrowserEngine;
  browserEngine?: BrowserEngine;
  parallelWorkers?: number;
  screenshotOnFailure?: boolean;
  screenshotBeforeStep?: boolean;
  screenshotAfterStep?: boolean;
  fullPageScreenshot?: boolean;
  traceMode?: TraceRecordingMode;
  captureScreenshotsOnFailure?: boolean;
  captureScreenshotsBeforeStep?: boolean;
  captureScreenshotsAfterStep?: boolean;
  captureFullPageScreenshots?: boolean;
  traceRecordingMode?: TraceRecordingMode;
  gitRevision?: string;
  executionTarget?: ExecutionTarget;
  targetWorkerId?: string;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
}

export type SuiteExecutionStatus = 'QUEUED' | 'RUNNING' | 'PASSED' | 'FAILED' | 'CANCEL_PENDING' | 'CANCELLED' | 'ERROR';

export type TestCaseExecutionSummaryStatus = 'QUEUED' | 'RUNNING' | 'PASSED' | 'FAILED' | 'ERROR' | 'NOT_RUN' | 'CANCEL_PENDING' | 'CANCELLED';

export interface TestCaseExecutionSummary {
  order: number;
  testCaseId: string;
  testCaseName: string;
  executionId?: string | null;
  status: TestCaseExecutionSummaryStatus;
  durationMs: number;
  errorMessage?: string | null;
  traceArtifact?: TraceArtifact | null;
  iterationIndex?: number | null;
  totalIterations?: number | null;
  iterationDataSummary?: string | null;
  datasetPath?: string | null;
  datasetSha256?: string | null;
}

export interface SuiteExecutionResult {
  suiteExecutionId: string;
  projectId: string;
  suiteId: string;
  suiteName: string;
  status: SuiteExecutionStatus;
  failurePolicy: FailurePolicy;
  browserMode: SuiteBrowserMode;
  browser?: BrowserEngine;
  parallelWorkers?: number;
  startTime?: string | null;
  endTime?: string | null;
  durationMs: number;
  totalTestCases: number;
  passedCount: number;
  failedCount: number;
  notRunCount: number;
  currentTestCaseIndex: number;
  currentTestCaseName?: string | null;
  currentTestCaseId?: string | null;
  testCaseResults: TestCaseExecutionSummary[];
  failureSummary?: string | null;
  stopReason?: string | null;
  screenshotOnFailure?: boolean;
  screenshotBeforeStep?: boolean;
  screenshotAfterStep?: boolean;
  fullPageScreenshot?: boolean;
  traceMode?: TraceRecordingMode;
  recordVideo?: boolean;
  captureConsoleLogs?: boolean;
  cancellationReason?: string | null;
  cancellationRequestedAt?: string | null;
  datasetPath?: string | null;
  datasetSha256?: string | null;
  dataDriven?: boolean;
  isDataDriven?: boolean;
  gitCommitSha?: string;
  executionTarget?: ExecutionTarget | null;
  targetWorkerId?: string | null;
  testCaseGroups?: TestCaseGroupSummary[];
}

export interface TestCaseGroupSummary {
  testCaseId: string;
  testCaseName: string;
  dataDriven: boolean;
  datasetPath?: string | null;
  datasetId?: string | null;
  totalIterations: number;
  completedIterations: number;
  passedCount: number;
  failedCount: number;
  runningCount: number;
  pendingCount: number;
  cancelledCount: number;
  errorCount: number;
  status: TestCaseExecutionSummaryStatus;
  durationMs: number;
  errorMessage?: string | null;
  executionId?: string | null;
  traceArtifact?: TraceArtifact | null;
  traceMode?: string | null;
  iterations: TestCaseExecutionSummary[];
}

export interface SuiteValidationResult {
  valid: boolean;
  errorCount: number;
  warningCount: number;
  issues: {
    field: string;
    message: string;
    severity: 'ERROR' | 'WARNING';
  }[];
}

// Stage 9E: Persistent Suite Scheduling Types
export type MisfirePolicy = 'IGNORE' | 'FIRE_ONCE_ON_RESTART' | 'FIRE_ALL_MISSED';

export interface SuiteSchedule {
  id: string;
  projectId: string;
  suiteId: string;
  name: string;
  description?: string;
  cronExpression: string;
  timeZone: string;
  enabled: boolean;
  parallelWorkers: number;
  headless: boolean;
  browserMode: SuiteBrowserMode;
  failurePolicy: FailurePolicy;
  gitRevision?: string;
  misfirePolicy: MisfirePolicy;
  createdByUserId?: string;
  serviceAccountId?: string;
  createdAt?: string;
  updatedAt?: string;
  lastRunAt?: string;
  lastRunStatus?: string;
  nextRunAt?: string;
}

export interface CreateSchedulePayload {
  suiteId: string;
  name: string;
  description?: string;
  cronExpression: string;
  timeZone?: string;
  enabled?: boolean;
  parallelWorkers?: number;
  headless?: boolean;
  browserMode?: SuiteBrowserMode;
  failurePolicy?: FailurePolicy;
  gitRevision?: string;
  misfirePolicy?: MisfirePolicy;
}

export interface UpdateSchedulePayload {
  name?: string;
  description?: string;
  cronExpression?: string;
  timeZone?: string;
  enabled?: boolean;
  parallelWorkers?: number;
  headless?: boolean;
  browserMode?: SuiteBrowserMode;
  failurePolicy?: FailurePolicy;
  gitRevision?: string;
  misfirePolicy?: MisfirePolicy;
}

// Stage 8C: Git Collaboration Types

export interface GitStatusResponse {
  initialized?: boolean;
  branch: string | null;
  upstreamBranch?: string | null;
  aheadCount?: number;
  behindCount?: number;
  headCommitSha: string | null;
  clean: boolean;
  modifiedFiles: string[];
  untrackedFiles: string[];
  stagedFiles?: string[];
  conflictingFiles?: string[];
  hasConflicts?: boolean;
  totalCommits: number;
  latestCommitMessage?: string | null;
  latestCommitAuthor?: string | null;
  latestCommitAt?: string | null;
}

export interface GitCommitSummary {
  sha: string;
  shortMessage: string;
  fullMessage?: string;
  authorName: string;
  authorEmail: string;
  committedAt: string;
}

export interface GitRevertRequest {
  commitMessage?: string;
}

export interface GitRestoreRequest {
  commitMessage?: string;
}

export interface GitDiffEntry {
  relativePath: string;
  oldPath?: string;
  changeType: 'ADD' | 'MODIFY' | 'DELETE' | 'RENAME' | 'COPY';
  patchDiff?: string;
  oldContent?: string;
  newContent?: string;
}

export interface GitCommitDetail {
  sha: string;
  shortMessage: string;
  fullMessage: string;
  authorName: string;
  authorEmail: string;
  committedAt: string;
  parentShas: string[];
  changedFiles: GitDiffEntry[];
}

export interface GitBranch {
  name: string;
  refName?: string;
  current: boolean;
  remote: boolean;
  upstreamBranch?: string;
  commitSha?: string;
  commitMessage?: string;
  commitAuthor?: string;
  committedAt?: string;
}

export interface GitRemote {
  name: string;
  fetchUrl?: string;
  pushUrl?: string;
}

export interface GitPullResponse {
  success: boolean;
  status: 'FAST_FORWARD' | 'ALREADY_UP_TO_DATE' | 'MERGED' | 'CONFLICT' | 'ERROR';
  statusText?: string;
  message: string;
  headCommitSha?: string;
  updatedFiles?: string[];
  conflictingFiles?: string[];
}

export interface GitPushResponse {
  success: boolean;
  status: 'SUCCESS' | 'UP_TO_DATE' | 'REJECTED_NON_FAST_FORWARD' | 'ERROR';
  message: string;
  remoteRef?: string;
  rejectedNonFastForward?: boolean;
}

export interface GitConflictFile {
  relativePath: string;
  conflictType: string;
  localContent?: string;
  remoteContent?: string;
  resolved: boolean;
}

export interface ResolveConflictPayload {
  relativePath: string;
  strategy: 'OURS' | 'THEIRS' | 'BOTH' | 'MANUAL';
  manualContent?: string;
}

export interface GitCredentialsPreview {
  hasSavedCredentials: boolean;
  authType?: string;
  usernamePreview?: string;
  tokenPreview?: string;
}

export interface SaveGitCredentialsPayload {
  authType?: string;
  username?: string;
  token: string;
}

export interface ProjectDeletionCheckResponse {
  projectId: string;
  projectName: string;
  projectPath: string;
  gitRepo: boolean;
  hasUncommittedChanges: boolean;
  uncommittedFiles: string[];
  hasUnpushedCommits: boolean;
  unpushedCommitCount: number;
  branch?: string;
  upstreamBranch?: string;
  pushStatus: 'PUSHED' | 'UNPUSHED' | 'NO_UPSTREAM' | 'NO_REMOTE' | 'UNREACHABLE_REMOTE' | 'DIVERGED' | 'NOT_GIT' | 'EMPTY_REPO' | string;
  remoteUrl?: string;
  unpushedCommitSummary: string[];
  canPush: boolean;
}

export interface DeleteProjectPayload {
  deleteFromDisk?: boolean;
  pushBeforeDelete?: boolean;
  confirmDeleteUncommitted?: boolean;
  confirmDeleteUnpushed?: boolean;
  remote?: string;
  branch?: string;
  username?: string;
  token?: string;
}

export interface GitHeadComparisonResult {
  status: 'MATCH' | 'DIFFER' | 'REMOTE_UNAVAILABLE' | 'NOT_GIT' | 'EMPTY_REPO' | 'UNKNOWN' | string;
  localHeadSha?: string;
  localHeadAbbreviated?: string;
  remoteHeadSha?: string;
  remoteHeadAbbreviated?: string;
  message?: string;
}

export interface InspectDestinationPayload {
  name: string;
  location?: string;
  remoteUrl?: string;
  branchOrTag?: string;
  username?: string;
  token?: string;
}

export interface InspectDestinationResponse {
  targetPath: string;
  directoryExists: boolean;
  registered: boolean;
  registeredProjectId?: string;
  registeredProjectName?: string;
  validProject: boolean;
  gitRepo: boolean;
  projectDescription?: string;
  headComparison?: GitHeadComparisonResult;
}

export interface RegisterExistingProjectPayload {
  path: string;
  name?: string;
  description?: string;
}

export * from './auth';

// Execution Analytics & Metrics Types
export interface OutcomeDistributionItem {
  status: string;
  count: number;
  percentage: number;
}

export interface TimeSeriesBucket {
  timestamp: string;
  label: string;
  total: number;
  passed: number;
  failed: number;
  error: number;
  cancelled: number;
  passRate: number | null;
}

export interface DurationMetrics {
  averageDurationMs: number;
  medianDurationMs: number;
  p90DurationMs: number;
  minDurationMs: number;
  maxDurationMs: number;
  sampleCount: number;
}

export interface SlowestTestCaseItem {
  testCaseId: string;
  testCaseName: string;
  executionCount: number;
  averageDurationMs: number;
  maxDurationMs: number;
  mostRecentStatus: string;
}

export interface FailureProneTestCaseItem {
  testCaseId: string;
  testCaseName: string;
  failureCount: number;
  executionCount: number;
  failureRate: number;
  mostRecentFailureAt: string | null;
  lowSample: boolean;
}

export interface RecentExecutionItem {
  executionId: string;
  testCaseId: string;
  testCaseName: string;
  status: string;
  startTime: string;
  durationMs: number;
  browser: string;
  dataDriven: boolean;
  iterationIndex?: number;
  totalIterations?: number;
}

export interface PeriodComparison {
  hasPreviousPeriod: boolean;
  passRateDelta?: number;
  failedExecutionsDeltaPercent?: number;
  averageDurationDeltaPercent?: number;
  totalExecutionsDeltaPercent?: number;
}

export interface ProjectExecutionAnalyticsResponse {
  projectId: string;
  timeRange: string;
  periodStart: string;
  periodEnd: string;
  totalExecutions: number;
  passedExecutions: number;
  failedExecutions: number;
  errorExecutions: number;
  cancelledExecutions: number;
  activeExecutions: number;
  passRate: number | null;
  totalDistinctTestCases: number;
  totalIterationsExecuted: number;
  averageDurationMs: number;
  totalSuiteExecutions: number;
  passedSuiteExecutions: number;
  failedSuiteExecutions: number;
  suitePassRate: number | null;
  averageSuiteDurationMs: number;
  periodComparison: PeriodComparison;
  outcomeDistribution: OutcomeDistributionItem[];
  timeSeries: TimeSeriesBucket[];
  durationMetrics: DurationMetrics;
  slowestTestCases: SlowestTestCaseItem[];
  failureProneTestCases: FailureProneTestCaseItem[];
  recentExecutions: RecentExecutionItem[];
}

export interface EntityHistoricalAnalyticsResponse {
  entityId: string;
  entityName: string;
  entityType: 'TEST_CASE' | 'TEST_SUITE';
  timeRange: string;
  periodStart: string;
  periodEnd: string;
  totalExecutions: number;
  passedCount: number;
  failedCount: number;
  errorCount: number;
  passRate: number | null;
  averageDurationMs: number;
  mostRecentResult: string | null;
  lastSuccessfulExecutionAt: string | null;
  mostRecentFailureAt: string | null;
  timeSeries: TimeSeriesBucket[];
  recentExecutions: RecentExecutionItem[];
}

export interface ProjectResource {
  name: string;
  relativePath: string;
  size: number;
  lastModified: string;
  extension: string;
}

