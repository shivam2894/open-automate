import React, { useState, useEffect, useRef } from 'react';
import {
  ArrowLeft,
  Save,
  CheckCircle2,
  AlertCircle,
  Plus,
  Trash2,
  ChevronUp,
  ChevronDown,
  Tag,
  Target,
  Globe,
  Type,
  FileCheck2,
  Play,
  Settings,
  Database,
  Wand2,
  Table,
  Upload,
  GitBranch,
  Clock,
  Layers,
  Repeat,
  RotateCcw,
  ShieldAlert,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  ActionNode,
  CallComponentNode,
  ConditionalNode,
  FlowComponent,
  LoopControlNode,
  LoopNode,
  RetryNode,
  TestCase,
  TestNode,
  TestStep,
  ActionType,
  TestObjectSummary,
  TestCaseValidationResult,
  TryCatchNode,
  ValidationIssue,
  WaitNode,
  CreateTestCasePayload,
  UpdateTestCasePayload,
  DataProviderConfig,
  DatasetMetadata,
  DatasetVariableMapping,
  DatasetGridResponse,
  ProjectResource,
} from '../../types';
import { ValidationResultsPanel } from './ValidationResultsPanel';
import { TestNodeTreeEditor, ActionNodeRenderMeta } from './TestNodeTreeEditor';
import {
  collectNodePaths,
  createDefaultCallComponentNode,
  createDefaultConditionalNode,
  createDefaultLoopControlNode,
  createDefaultLoopNode,
  createDefaultRetryNode,
  createDefaultTryCatchNode,
  createDefaultVariableNode,
  createDefaultWaitNode,
  deleteNodeById,
  findNodeById,
  findNodeEntryForIssue,
  insertNodeInContainer,
  listTargetContainers,
  moveNodeToContainer,
  reorderNodeInContainer,
  updateNodeById,
} from '../../utils/testNodeTree';
import { ConfirmModal } from '../common/ConfirmModal';
import { ExecutionResultsModal } from '../execution/ExecutionResultsModal';
import { ExecutionSettingsModal } from '../execution/ExecutionSettingsModal';
import {
  ExecutionSettings,
  loadExecutionSettings,
  saveExecutionSettings,
  toExecutionRequestPayload,
} from '../../utils/executionSettings';

interface TestCaseEditorProps {
  projectId: string;
  testCaseId?: string | null;
  onBack: () => void;
  onSaved: (tc: TestCase) => void;
}

const ACTION_DEFINITIONS: {
  value: ActionType;
  label: string;
  category: 'Navigation' | 'Interaction' | 'Form Controls' | 'Browser Lifecycle' | 'Synchronization & Waits' | 'Assertion' | 'Advanced Elements' | 'Advanced Browser Capabilities';
  requiresObject: boolean;
  desc: string;
}[] = [
  // Navigation
  { value: 'OPEN_URL', label: 'Open URL', category: 'Navigation', requiresObject: false, desc: 'Navigate browser to target address' },

  // Interaction
  { value: 'CLICK', label: 'Click Element', category: 'Interaction', requiresObject: true, desc: 'Click on a target web element' },
  { value: 'DOUBLE_CLICK', label: 'Double Click', category: 'Interaction', requiresObject: true, desc: 'Double-click on target web element' },
  { value: 'RIGHT_CLICK', label: 'Right Click (Context Menu)', category: 'Interaction', requiresObject: true, desc: 'Perform right-click on target element' },
  { value: 'HOVER', label: 'Hover', category: 'Interaction', requiresObject: true, desc: 'Hover mouse cursor over target element' },
  { value: 'DRAG_TO', label: 'Drag To', category: 'Interaction', requiresObject: true, desc: 'Drag element and drop onto destination element' },
  { value: 'SCROLL_PAGE', label: 'Scroll Page', category: 'Interaction', requiresObject: false, desc: 'Scroll viewport or target container element' },
  { value: 'SET_TEXT', label: 'Set Text', category: 'Interaction', requiresObject: true, desc: 'Input text into form field or element' },
  { value: 'CLEAR_TEXT', label: 'Clear Text', category: 'Interaction', requiresObject: true, desc: 'Clear existing text value from input' },
  { value: 'PRESS_KEY', label: 'Press Key / Shortcut', category: 'Interaction', requiresObject: false, desc: 'Send keyboard key or modifier shortcut (e.g. Enter, Tab, Control+A)' },

  // Form Controls
  { value: 'SELECT_OPTION', label: 'Select Option (Native)', category: 'Form Controls', requiresObject: true, desc: 'Select option(s) in a native <select> element' },
  { value: 'SELECT_CUSTOM_OPTION', label: 'Select Custom Option', category: 'Form Controls', requiresObject: false, desc: 'Trigger and select option in custom dropdown' },
  { value: 'CHECK', label: 'Check (Checkbox/Toggle)', category: 'Form Controls', requiresObject: true, desc: 'Ensure checkbox or toggle is checked' },
  { value: 'UNCHECK', label: 'Uncheck (Checkbox/Toggle)', category: 'Form Controls', requiresObject: true, desc: 'Ensure checkbox or toggle is unchecked' },
  { value: 'SET_CHECKED', label: 'Set Checked State', category: 'Form Controls', requiresObject: true, desc: 'Set boolean checked state idempotently' },
  { value: 'SELECT_RADIO', label: 'Select Radio Button', category: 'Form Controls', requiresObject: true, desc: 'Select radio button within a radio group' },
  { value: 'SET_RANGE_VALUE', label: 'Set Range Slider', category: 'Form Controls', requiresObject: true, desc: 'Set numeric value on <input type="range">' },
  { value: 'SET_COLOR', label: 'Set Color', category: 'Form Controls', requiresObject: true, desc: 'Set hex color on <input type="color">' },
  { value: 'SET_DATE_TIME', label: 'Set Date/Time', category: 'Form Controls', requiresObject: true, desc: 'Set ISO value on date, time, or datetime input' },
  { value: 'UPLOAD_FILE', label: 'Upload File (Direct Input)', category: 'Form Controls', requiresObject: true, desc: 'Upload file(s) or clear an <input type="file">' },

  // Advanced Elements (Phase 9)
  { value: 'SELECT_COMBOBOX_OPTION', label: 'Select Combobox Option', category: 'Advanced Elements', requiresObject: true, desc: 'Select option in W3C ARIA combobox, listbox, or custom dropdown' },
  { value: 'SET_SLIDER_VALUE', label: 'Set Slider Value', category: 'Advanced Elements', requiresObject: true, desc: 'Set numeric value on native range or ARIA slider' },
  { value: 'SET_CONTENTEDITABLE_TEXT', label: 'Set Contenteditable Text', category: 'Advanced Elements', requiresObject: true, desc: 'Set text or HTML in rich text editor or contenteditable element' },
  { value: 'FORMAT_RICH_TEXT', label: 'Format Rich Text', category: 'Advanced Elements', requiresObject: true, desc: 'Apply rich text formatting command' },
  { value: 'SELECT_CALENDAR_DATE', label: 'Select Calendar Date', category: 'Advanced Elements', requiresObject: true, desc: 'Navigate and select date in calendar date picker' },
  { value: 'INTERACT_TABLE_CELL', label: 'Interact Table Cell', category: 'Advanced Elements', requiresObject: true, desc: 'Click or edit cell in data grid or table' },
  { value: 'EXPAND_TREE_NODE', label: 'Expand Tree Node', category: 'Advanced Elements', requiresObject: true, desc: 'Expand hierarchical tree node' },
  { value: 'SELECT_TREE_NODE', label: 'Select Tree Node', category: 'Advanced Elements', requiresObject: true, desc: 'Select tree view leaf node' },
  { value: 'SCROLL_TO_VIRTUAL_ITEM', label: 'Scroll to Virtual Item', category: 'Advanced Elements', requiresObject: true, desc: 'Scroll virtualized list to materialize target item' },

  // Browser Lifecycle
  { value: 'HANDLE_DIALOG', label: 'Handle Dialog (Alert / Confirm / Prompt)', category: 'Browser Lifecycle', requiresObject: false, desc: 'Handle browser dialog (alert, confirm, prompt, beforeunload)' },
  { value: 'SELECT_FILE_CHOOSER', label: 'Select File Chooser (Custom / Hidden UI)', category: 'Browser Lifecycle', requiresObject: true, desc: 'Intercept custom file picker button and set files' },
  { value: 'SWITCH_TAB', label: 'Switch Tab / Window', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch execution context to tab by index, title or URL regex' },
  { value: 'CLOSE_TAB', label: 'Close Tab', category: 'Browser Lifecycle', requiresObject: false, desc: 'Close tab by selector or active tab and deterministically revert' },
  { value: 'SWITCH_TO_MAIN_TAB', label: 'Switch to Main Tab', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch execution context back to primary main tab' },
  { value: 'SWITCH_FRAME', label: 'Switch Frame (Iframe / Frame)', category: 'Browser Lifecycle', requiresObject: false, desc: 'Switch active execution scope to an iframe by container object, index, name or URL' },
  { value: 'SWITCH_TO_PARENT_FRAME', label: 'Switch to Parent Frame', category: 'Browser Lifecycle', requiresObject: false, desc: 'Pop active frame scope back to parent frame or root document' },
  { value: 'DOWNLOAD_FILE', label: 'Download File', category: 'Browser Lifecycle', requiresObject: false, desc: 'Await and capture file download artifact triggered by action' },

  // Synchronization & Waits (Phase 6)
  { value: 'WAIT_FOR_ELEMENT_VISIBLE', label: 'Wait for Element Visible', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is attached and visible (Playwright native semantics)' },
  { value: 'WAIT_FOR_ELEMENT_HIDDEN', label: 'Wait for Element Hidden', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is detached from DOM or hidden' },
  { value: 'WAIT_FOR_ELEMENT_PRESENT', label: 'Wait for Element Present', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is attached in DOM (regardless of visibility)' },
  { value: 'WAIT_FOR_ELEMENT_ABSENT', label: 'Wait for Element Absent', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is completely detached from DOM' },
  { value: 'WAIT_FOR_ELEMENT_ENABLED', label: 'Wait for Element Enabled', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element is visible and enabled (no disabled attribute or aria-disabled)' },
  { value: 'WAIT_FOR_ELEMENT_DISABLED', label: 'Wait for Element Disabled', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element has disabled attribute or aria-disabled="true"' },
  { value: 'WAIT_FOR_ELEMENT_STABLE', label: 'Wait for Element Stable', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element bounding box coordinates remain unchanged over stability window' },
  { value: 'WAIT_FOR_TEXT', label: 'Wait for Text', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until element text contains or equals expected string' },
  { value: 'WAIT_FOR_ATTRIBUTE', label: 'Wait for Attribute', category: 'Synchronization & Waits', requiresObject: true, desc: 'Wait until attribute is present, equals value, contains substring, or is absent' },
  { value: 'WAIT_FOR_URL', label: 'Wait for URL', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait until page URL matches substring, exact URL, or regex pattern (supports SPAs)' },
  { value: 'WAIT_FOR_PAGE_READINESS', label: 'Wait for Page Readiness', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait for lifecycle load state: DOMCONTENTLOADED, LOAD, or NETWORKIDLE' },
  { value: 'WAIT_FOR_FUNCTION', label: 'Wait for Function', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait until JavaScript boolean predicate expression evaluates to truthy' },
  { value: 'WAIT_FOR_NETWORK_RESPONSE', label: 'Wait for Network Response', category: 'Synchronization & Waits', requiresObject: false, desc: 'Wait for HTTP response matching URL pattern, HTTP method, and status' },

  // Assertion & Verification (17 Actions)
  { value: 'VERIFY_ELEMENT_PRESENT', label: 'Verify Element Present', category: 'Assertion', requiresObject: true, desc: 'Assert element is present in the DOM' },
  { value: 'VERIFY_ELEMENT_NOT_PRESENT', label: 'Verify Element Not Present', category: 'Assertion', requiresObject: true, desc: 'Assert element is absent from the DOM' },
  { value: 'VERIFY_ELEMENT_VISIBLE', label: 'Verify Element Visible', category: 'Assertion', requiresObject: true, desc: 'Assert element is rendered and visible' },
  { value: 'VERIFY_ELEMENT_NOT_VISIBLE', label: 'Verify Element Not Visible', category: 'Assertion', requiresObject: true, desc: 'Assert element is hidden or absent' },
  { value: 'VERIFY_ELEMENT_ENABLED', label: 'Verify Element Enabled', category: 'Assertion', requiresObject: true, desc: 'Assert element is interactive and enabled' },
  { value: 'VERIFY_ELEMENT_DISABLED', label: 'Verify Element Disabled', category: 'Assertion', requiresObject: true, desc: 'Assert element is disabled' },
  { value: 'VERIFY_CHECKED', label: 'Verify Checked', category: 'Assertion', requiresObject: true, desc: 'Assert checkbox or toggle is checked' },
  { value: 'VERIFY_NOT_CHECKED', label: 'Verify Not Checked', category: 'Assertion', requiresObject: true, desc: 'Assert checkbox or toggle is unchecked' },
  { value: 'VERIFY_RADIO_SELECTED', label: 'Verify Radio Selected', category: 'Assertion', requiresObject: true, desc: 'Assert radio button is selected' },
  { value: 'VERIFY_RADIO_NOT_SELECTED', label: 'Verify Radio Not Selected', category: 'Assertion', requiresObject: true, desc: 'Assert radio button is not selected' },
  { value: 'VERIFY_SELECTED_OPTION', label: 'Verify Selected Option(s)', category: 'Assertion', requiresObject: true, desc: 'Assert selected option value(s) or label(s)' },
  { value: 'VERIFY_TEXT', label: 'Verify Text', category: 'Assertion', requiresObject: true, desc: 'Assert element text against criteria' },
  { value: 'VERIFY_ATTRIBUTE', label: 'Verify Attribute', category: 'Assertion', requiresObject: true, desc: 'Assert element attribute existence or value' },
  { value: 'VERIFY_INPUT_VALUE', label: 'Verify Input Value', category: 'Assertion', requiresObject: true, desc: 'Assert form input field value' },
  { value: 'VERIFY_ELEMENT_COUNT', label: 'Verify Element Count', category: 'Assertion', requiresObject: true, desc: 'Assert element collection count' },
  { value: 'VERIFY_PAGE_TITLE', label: 'Verify Page Title', category: 'Assertion', requiresObject: false, desc: 'Assert browser page title' },
  { value: 'VERIFY_URL', label: 'Verify URL', category: 'Assertion', requiresObject: false, desc: 'Assert browser page URL' },

  // Advanced Browser Capabilities (Phase 10)
  { value: 'MOCK_NETWORK_RESPONSE', label: 'Mock Network Response', category: 'Advanced Browser Capabilities', requiresObject: false, desc: 'Intercept HTTP requests matching URL/method and return mock status, headers, and body' },
  { value: 'CLEAR_NETWORK_MOCKS', label: 'Clear Network Mocks', category: 'Advanced Browser Capabilities', requiresObject: false, desc: 'Clear specific network mock pattern or all active network mock routes' },
  { value: 'GRANT_PERMISSIONS', label: 'Grant Permissions', category: 'Advanced Browser Capabilities', requiresObject: false, desc: 'Grant browser context permissions (e.g. geolocation, notifications, camera, microphone, clipboard)' },
  { value: 'CLEAR_PERMISSIONS', label: 'Clear Permissions', category: 'Advanced Browser Capabilities', requiresObject: false, desc: 'Reset and clear all granted browser context permissions' },
  { value: 'PAUSE_FOR_USER', label: 'Pause for User (Upload & Resume)', category: 'Browser Lifecycle', requiresObject: false, desc: 'Pause execution so a user can download captured files, edit them, and upload a modified file to resume' },
];

export const TestCaseEditor: React.FC<TestCaseEditorProps> = ({
  projectId,
  testCaseId,
  onBack,
  onSaved,
}) => {
  const isEditing = !!testCaseId;

  // Form State
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [tagsInput, setTagsInput] = useState('');
  const [nodes, setNodes] = useState<TestNode[]>([]);
  const [collapsedNodeIds, setCollapsedNodeIds] = useState<Record<string, boolean>>({});
  const [focusedNodeId, setFocusedNodeId] = useState<string | null>(null);
  const nodeRefs = useRef<Record<string, HTMLDivElement | null>>({});
  const nodeCounterRef = useRef<number>(100);

  // Object Repository available objects
  const [availableObjects, setAvailableObjects] = useState<TestObjectSummary[]>([]);
  const [isLoadingObjects, setIsLoadingObjects] = useState(true);
  const [availableComponents, setAvailableComponents] = useState<FlowComponent[]>([]);

  // Status State
  const [isLoading, setIsLoading] = useState(isEditing);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isValidating, setIsValidating] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);
  const [validationResult, setValidationResult] = useState<TestCaseValidationResult | null>(null);
  const [isDirty, setIsDirty] = useState(false);
  const [showDiscardModal, setShowDiscardModal] = useState(false);
  const [showDraftWarningModal, setShowDraftWarningModal] = useState(false);

  // Data Provider State
  const [dataProvider, setDataProvider] = useState<DataProviderConfig | null>(null);
  const [availableDatasets, setAvailableDatasets] = useState<DatasetMetadata[]>([]);
  const [projectResources, setProjectResources] = useState<ProjectResource[]>([]);
  const [isUploadingResource, setIsUploadingResource] = useState(false);
  const [datasetMappings, setDatasetMappings] = useState<DatasetVariableMapping[]>([]);
  const [datasetPreviewGrid, setDatasetPreviewGrid] = useState<DatasetGridResponse | null>(null);
  const [isDataProviderExpanded, setIsDataProviderExpanded] = useState(false);
  const [isLoadingDatasets, setIsLoadingDatasets] = useState(false);
  const [isLoadingPreview, setIsLoadingPreview] = useState(false);
  const [isAutoMatching, setIsAutoMatching] = useState(false);

  // Execution state (Stage 4 & Stage 8.1)
  const [isExecuting, setIsExecuting] = useState(false);
  const [activeExecutionId, setActiveExecutionId] = useState<string | null>(null);
  const [executionSettings, setExecutionSettings] = useState<ExecutionSettings>(() => loadExecutionSettings());
  const [isSettingsOpen, setIsSettingsOpen] = useState(false);

  const handleSettingsChange = (newSettings: ExecutionSettings) => {
    setExecutionSettings(newSettings);
    saveExecutionSettings(newSettings);
  };

  // Highlighting
  const [focusedStepIndex, setFocusedStepIndex] = useState<number | null>(null);
  const stepRefs = useRef<Record<number, HTMLDivElement | null>>({});

  // 1. Fetch available objects from Object Repository
  const fetchObjects = async () => {
    setIsLoadingObjects(true);
    try {
      const data = await api.listObjects(projectId);
      setAvailableObjects(data);
    } catch (err: unknown) {
      console.error('Failed to load project objects for step editor', err);
    } finally {
      setIsLoadingObjects(false);
    }
  };

  // 1b. Fetch available datasets for Data Provider
  const fetchDatasets = async () => {
    setIsLoadingDatasets(true);
    try {
      const data = await api.listDatasets(projectId);
      setAvailableDatasets(data);
    } catch (err: unknown) {
      console.error('Failed to load project datasets', err);
    } finally {
      setIsLoadingDatasets(false);
    }
  };

  // 1c. Fetch available test resources for file upload steps
  const fetchResources = async () => {
    try {
      const data = await api.listProjectResources(projectId);
      setProjectResources(data);
    } catch (err: unknown) {
      console.error('Failed to load project resources', err);
    }
  };

  const handleQuickResourceUpload = async (e: React.ChangeEvent<HTMLInputElement>, stepIdx: number, isMulti = false) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setIsUploadingResource(true);
    try {
      const res = await api.uploadProjectResource(projectId, file);
      await fetchResources();
      const currentStep = findNodeById(nodes, String(stepIdx)) as ActionNode | null;
      if (!currentStep) return;
      if (isMulti) {
        const existing = Array.isArray(currentStep.parameters?.filePaths) ? [...currentStep.parameters.filePaths] : [];
        if (!existing.includes(res.relativePath)) {
          existing.push(res.relativePath);
        }
        handleUpdateNodeById(currentStep.id, {
          parameters: { ...currentStep.parameters, filePaths: existing, filePath: undefined },
        });
      } else {
        handleUpdateNodeById(currentStep.id, {
          parameters: { ...currentStep.parameters, filePath: res.relativePath, filePaths: undefined },
        });
      }
    } catch (err) {
      console.error('Failed to quick upload resource', err);
    } finally {
      setIsUploadingResource(false);
      e.target.value = '';
    }
  };

  useEffect(() => {
    if (dataProvider?.datasetId) {
      api.listDatasetMappings(projectId, dataProvider.datasetId)
        .then(setDatasetMappings)
        .catch(() => setDatasetMappings([]));
      setIsLoadingPreview(true);
      api.getDatasetGrid(projectId, dataProvider.datasetId, 1, 5)
        .then(setDatasetPreviewGrid)
        .catch(() => setDatasetPreviewGrid(null))
        .finally(() => setIsLoadingPreview(false));
    } else {
      setDatasetMappings([]);
      setDatasetPreviewGrid(null);
    }
  }, [projectId, dataProvider?.datasetId]);

  // Auto-match variable tokens from steps against dataset columns
  const handleAutoMatch = async () => {
    if (!dataProvider?.datasetId) return;
    setIsAutoMatching(true);
    try {
      const extractedVars = new Set<string>();
      const varRegex = /\$\{([a-zA-Z0-9_.-]+)\}/g;
      const scanNodes = (list: TestNode[]) => {
        list.forEach((n) => {
          if (n.name) {
            let m: RegExpExecArray | null;
            while ((m = varRegex.exec(n.name)) !== null) extractedVars.add(m[1]);
          }
          if (n.nodeType === 'ACTION') {
            const act = n as ActionNode;
            if (act.parameters) {
              Object.values(act.parameters).forEach((v) => {
                if (typeof v === 'string') {
                  let m: RegExpExecArray | null;
                  while ((m = varRegex.exec(v)) !== null) extractedVars.add(m[1]);
                }
              });
            }
          } else if (n.nodeType === 'CONDITIONAL') {
            const cond = n as ConditionalNode;
            (cond.branches || []).forEach((b) => scanNodes(b.nodes || []));
            if (cond.elseNodes) scanNodes(cond.elseNodes);
          } else if (n.nodeType === 'RETRY') {
            const retry = n as RetryNode;
            scanNodes(retry.nodes || []);
          } else if (n.nodeType === 'TRY_CATCH') {
            const tc = n as TryCatchNode;
            scanNodes(tc.tryNodes || []);
            if (tc.catchNodes) scanNodes(tc.catchNodes);
            if (tc.finallyNodes) scanNodes(tc.finallyNodes);
          } else if (n.nodeType === 'LOOP') {
            const loop = n as LoopNode;
            scanNodes(loop.bodyNodes || []);
          }
        });
      };
      scanNodes(nodes);
      const varList = Array.from(extractedVars);
      if (varList.length > 0) {
        const matches = await api.autoMatchDatasetColumns(projectId, dataProvider.datasetId, varList);
        setDataProvider((prev) => ({
          ...(prev || { datasetId: dataProvider.datasetId }),
          mappingOverrides: { ...(prev?.mappingOverrides || {}), ...matches },
        }));
        setIsDirty(true);
      }
    } catch (err) {
      console.error('Auto match failed', err);
    } finally {
      setIsAutoMatching(false);
    }
  };

  const handleAddOverride = () => {
    setDataProvider((prev) => ({
      ...(prev || {}),
      mappingOverrides: {
        ...(prev?.mappingOverrides || {}),
        '': '',
      },
    }));
    setIsDirty(true);
  };

  const handleUpdateOverride = (oldKey: string, newKey: string, columnVal: string) => {
    if (!dataProvider) return;
    const current = { ...(dataProvider.mappingOverrides || {}) };
    if (oldKey !== newKey) {
      delete current[oldKey];
    }
    if (newKey) {
      current[newKey] = columnVal;
    }
    setDataProvider({
      ...dataProvider,
      mappingOverrides: current,
    });
    setIsDirty(true);
  };

  const handleRemoveOverride = (keyToRemove: string) => {
    if (!dataProvider) return;
    const current = { ...(dataProvider.mappingOverrides || {}) };
    delete current[keyToRemove];
    setDataProvider({
      ...dataProvider,
      mappingOverrides: current,
    });
    setIsDirty(true);
  };

  // 2. Fetch existing test case if editing
  const fetchTestCase = async (id: string) => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const tc = await api.getTestCase(projectId, id);
      setName(tc.name);
      setDescription(tc.description || '');
      setTagsInput(tc.tags ? tc.tags.join(', ') : '');
      const hydrateNodes = (rawNodes: TestNode[]): TestNode[] =>
        rawNodes.map((n, idx) => {
          const id = n.id || `node-${++nodeCounterRef.current}-${idx + 1}`;
          if (n.nodeType === 'CONDITIONAL') {
            const cond = n as ConditionalNode;
            return {
              ...cond,
              id,
              branches: (cond.branches || []).map((b) => ({
                ...b,
                nodes: hydrateNodes(b.nodes || []),
              })),
              elseNodes: cond.elseNodes ? hydrateNodes(cond.elseNodes) : undefined,
            };
          }
          if (n.nodeType === 'ACTION') {
            return {
              ...n,
              id,
              nodeType: 'ACTION' as const,
              parameters: (n as ActionNode).parameters || {},
            };
          }
          return { ...n, id };
        });

      setNodes(tc.nodes && tc.nodes.length > 0 ? hydrateNodes(tc.nodes) : []);
      setDataProvider(tc.dataProvider || null);
      setIsDataProviderExpanded(!!tc.dataProvider?.datasetId);
      setIsDirty(false);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load test case definition. Please try again.', 'TestCaseEditor.loadTestCase'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    fetchObjects();
    fetchDatasets();
    fetchResources();
    if (typeof api.listComponents === 'function') {
      api.listComponents(projectId)
        .then(setAvailableComponents)
        .catch(() => setAvailableComponents([]));
    }
    if (testCaseId) {
      fetchTestCase(testCaseId);
    } else {
      // Default initial state for a new test case
      setName('');
      setDescription('');
      setTagsInput('');
      setDataProvider(null);
      setIsDataProviderExpanded(false);
      setNodes([
        {
          id: 'step-1',
          nodeType: 'ACTION',
          name: 'Open Home Page',
          action: 'OPEN_URL',
          parameters: { url: 'https://' },
        },
      ]);
      setIsDirty(false);
    }
  }, [projectId, testCaseId]);

  // Canonical Node Tree Operations
  const nextNodeId = (prefix: string) => {
    nodeCounterRef.current += 1;
    return `${prefix}-${nodeCounterRef.current}-${Math.random().toString(36).slice(2, 6)}`;
  };

  const handleAddActionNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newStep: TestStep = {
      id: nextNodeId('step'),
      nodeType: 'ACTION',
      name: `Step ${collectNodePaths(nodes).length + 1}`,
      action: 'CLICK',
      objectId: availableObjects.length > 0 ? availableObjects[0].id : '',
      parameters: {},
    };
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newStep));
    setIsDirty(true);
  };

  const handleAddConditionalNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newCond = createDefaultConditionalNode(
      nextNodeId('cond'),
      availableObjects.length > 0 ? availableObjects[0].id : ''
    );
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newCond));
    setIsDirty(true);
  };

  const handleAddVariableNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newVar = createDefaultVariableNode(nextNodeId('var'));
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newVar));
    setIsDirty(true);
  };

  const handleAddWaitNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newWait = createDefaultWaitNode(
      nextNodeId('wait'),
      availableObjects.length > 0 ? availableObjects[0].id : ''
    );
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newWait));
    setIsDirty(true);
  };

  const handleAddRetryNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newRetry = createDefaultRetryNode(nextNodeId('retry'));
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newRetry));
    setIsDirty(true);
  };

  const handleAddTryCatchNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newTryCatch = createDefaultTryCatchNode(nextNodeId('trycatch'));
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newTryCatch));
    setIsDirty(true);
  };

  const handleAddLoopNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newLoop = createDefaultLoopNode(
      nextNodeId('loop'),
      availableObjects.length > 0 ? availableObjects[0].id : ''
    );
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newLoop));
    setIsDirty(true);
  };

  const handleAddLoopControlNode = (
    parentCondId: string | null = null,
    branchKey: string | null = null,
    controlType: 'BREAK' | 'CONTINUE' = 'BREAK'
  ) => {
    const newCtrl = createDefaultLoopControlNode(nextNodeId('loopctrl'), controlType);
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newCtrl));
    setIsDirty(true);
  };

  const handleAddCallComponentNode = (parentCondId: string | null = null, branchKey: string | null = null) => {
    const newCall = createDefaultCallComponentNode(nextNodeId('call'));
    if (availableComponents.length > 0) {
      newCall.componentId = availableComponents[0].id;
    }
    setNodes((prev) => insertNodeInContainer(prev, parentCondId, branchKey, newCall));
    setIsDirty(true);
  };

  const handleAddStep = () => handleAddActionNode(null, null);

  const handleDeleteNodeById = (nodeId: string) => {
    setNodes((prev) => deleteNodeById(prev, nodeId));
    setIsDirty(true);
  };

  const handleReorderNode = (
    parentCondId: string | null,
    branchKey: string | null,
    index: number,
    direction: 'up' | 'down'
  ) => {
    setNodes((prev) => reorderNodeInContainer(prev, parentCondId, branchKey, index, direction));
    setIsDirty(true);
  };

  const handleMoveNode = (
    nodeId: string,
    targetParentCondId: string | null,
    targetBranchKey: string | null
  ) => {
    setNodes((prev) => moveNodeToContainer(prev, nodeId, targetParentCondId, targetBranchKey));
    setIsDirty(true);
  };

  const handleToggleCollapse = (nodeId: string) => {
    setCollapsedNodeIds((prev) => ({
      ...prev,
      [nodeId]: !prev[nodeId],
    }));
  };

  const handleUpdateNodeById = (nodeId: string, updates: Partial<TestStep>) => {
    setNodes((prev) =>
      updateNodeById(prev, nodeId, (n) => ({ ...n, ...updates } as TestNode))
    );
    setIsDirty(true);
  };

  const handleActionChangeById = (nodeId: string, newAction: ActionType) => {
    const targetNode = findNodeById(nodes, nodeId) as ActionNode | null;
    if (!targetNode) return;
    const def = ACTION_DEFINITIONS.find((d) => d.value === newAction);
    const existingParams = targetNode.parameters || {};
    let newParams: Record<string, any> = {};

    if (newAction === 'OPEN_URL') {
      newParams = { url: existingParams.url || 'https://' };
    } else if (newAction === 'SET_TEXT') {
      newParams = { text: existingParams.text || '' };
    } else if (newAction === 'VERIFY_TEXT') {
      newParams = { expectedText: existingParams.expectedText || '', comparisonMode: existingParams.comparisonMode || 'CONTAINS', textSource: existingParams.textSource || 'INNER_TEXT', ignoreCase: !!existingParams.ignoreCase, trimWhitespace: existingParams.trimWhitespace ?? true };
    } else if (newAction === 'VERIFY_ATTRIBUTE') {
      newParams = { attributeName: existingParams.attributeName || '', expectedValue: existingParams.expectedValue || '', comparisonMode: existingParams.comparisonMode || 'EQUALS', ignoreCase: !!existingParams.ignoreCase };
    } else if (newAction === 'VERIFY_INPUT_VALUE') {
      newParams = { expectedValue: existingParams.expectedValue || '', comparisonMode: existingParams.comparisonMode || 'EQUALS', ignoreCase: !!existingParams.ignoreCase, trimWhitespace: existingParams.trimWhitespace ?? true };
    } else if (newAction === 'VERIFY_ELEMENT_COUNT') {
      newParams = { expectedCount: existingParams.expectedCount ?? 1, comparisonMode: existingParams.comparisonMode || 'EQUALS' };
    } else if (newAction === 'VERIFY_PAGE_TITLE') {
      newParams = { expectedTitle: existingParams.expectedTitle || '', comparisonMode: existingParams.comparisonMode || 'EQUALS', ignoreCase: !!existingParams.ignoreCase, trimWhitespace: existingParams.trimWhitespace ?? true };
    } else if (newAction === 'VERIFY_URL') {
      newParams = { expectedUrl: existingParams.expectedUrl || '', comparisonMode: existingParams.comparisonMode || 'EQUALS', ignoreCase: !!existingParams.ignoreCase, normalize: existingParams.normalize ?? true };
    } else if (newAction === 'PRESS_KEY') {
      newParams = { key: existingParams.key || 'Enter' };
    } else if (newAction === 'DRAG_TO') {
      newParams = { destinationObjectId: existingParams.destinationObjectId || '', force: false };
    } else if (newAction === 'SCROLL_PAGE') {
      newParams = { direction: existingParams.direction || 'DOWN', amount: existingParams.amount || 500 };
    } else if (newAction === 'SELECT_COMBOBOX_OPTION') {
      newParams = { selectionMode: existingParams.selectionMode || 'SINGLE', optionText: existingParams.optionText || '', exactMatch: !!existingParams.exactMatch, preserveExisting: !!existingParams.preserveExisting };
    } else if (newAction === 'SET_SLIDER_VALUE') {
      newParams = { value: existingParams.value !== undefined ? existingParams.value : 50, handle: existingParams.handle || 'PRIMARY', interactionMode: existingParams.interactionMode || 'AUTO', tolerance: existingParams.tolerance || 0.001 };
    } else if (newAction === 'SET_CONTENTEDITABLE_TEXT') {
      newParams = { mode: existingParams.mode || 'REPLACE', text: existingParams.text || '', clearBefore: !!existingParams.clearBefore, typingDelayMs: existingParams.typingDelayMs || 0 };
    } else if (newAction === 'FORMAT_RICH_TEXT') {
      newParams = { command: existingParams.command || 'BOLD', selectAll: existingParams.selectAll ?? true };
    } else if (newAction === 'SELECT_CALENDAR_DATE') {
      newParams = { date: existingParams.date || new Date().toISOString().split('T')[0], interactionMode: existingParams.interactionMode || 'AUTO' };
    } else if (newAction === 'INTERACT_TABLE_CELL') {
      newParams = { rowIndex: existingParams.rowIndex !== undefined ? existingParams.rowIndex : 0, columnIndex: existingParams.columnIndex !== undefined ? existingParams.columnIndex : 0, operation: existingParams.operation || 'CLICK' };
    } else if (newAction === 'EXPAND_TREE_NODE') {
      newParams = { nodePath: existingParams.nodePath || ['Root', 'Child'], desiredState: existingParams.desiredState || 'EXPAND' };
    } else if (newAction === 'SELECT_TREE_NODE') {
      newParams = { nodePath: existingParams.nodePath || ['Root', 'Leaf'], selectionMode: existingParams.selectionMode || 'SELECT' };
    } else if (newAction === 'SCROLL_TO_VIRTUAL_ITEM') {
      newParams = { targetText: existingParams.targetText || 'Item 50', direction: existingParams.direction || 'DOWN', maxScrollIterations: existingParams.maxScrollIterations || 25, scrollDelta: existingParams.scrollDelta || 400 };
    } else if (newAction === 'MOCK_NETWORK_RESPONSE') {
      newParams = {
        urlPattern: existingParams.urlPattern || '**/api/**',
        httpMethod: existingParams.httpMethod || '*',
        statusCode: existingParams.statusCode !== undefined ? existingParams.statusCode : 200,
        contentType: existingParams.contentType || 'application/json',
        responseBody: existingParams.responseBody !== undefined ? existingParams.responseBody : '{\n  "status": "success"\n}',
        responseHeaders: existingParams.responseHeaders || {},
      };
    } else if (newAction === 'CLEAR_NETWORK_MOCKS') {
      newParams = { urlPattern: existingParams.urlPattern || '' };
    } else if (newAction === 'GRANT_PERMISSIONS') {
      newParams = {
        permissions: Array.isArray(existingParams.permissions) ? existingParams.permissions : ['geolocation'],
        origin: existingParams.origin || '',
      };
    } else if (newAction === 'CLEAR_PERMISSIONS') {
      newParams = {};
    } else if (newAction === 'PAUSE_FOR_USER') {
      newParams = {
        instruction: existingParams.instruction || 'Download any captured file, edit it locally, and upload the modified file to resume.',
        outputVariable: existingParams.outputVariable || 'editedFile',
        timeoutMinutes: existingParams.timeoutMinutes || 15,
      };
    }

    const retainsOptionalObject = newAction === 'PRESS_KEY' || newAction === 'SCROLL_PAGE';
    const nextObjectId = def?.requiresObject
      ? targetNode.objectId || (availableObjects.length > 0 ? availableObjects[0].id : '')
      : (retainsOptionalObject ? targetNode.objectId : undefined);

    handleUpdateNodeById(nodeId, {
      action: newAction,
      objectId: nextObjectId,
      parameters: newParams,
    });
  };

  const clearStepWarning = (stepNumber: number) => {
    if (!validationResult) return;
    const remainingIssues = (validationResult.issues || []).filter(
      (i) => !(i.stepIndex === stepNumber && i.field?.startsWith('parameters.filePath'))
    );
    const errCount = remainingIssues.filter((i) => i.severity === 'ERROR').length;
    const warnCount = remainingIssues.filter((i) => i.severity === 'WARNING').length;
    setValidationResult({
      ...validationResult,
      valid: errCount === 0,
      errorCount: errCount,
      warningCount: warnCount,
      issues: remainingIssues,
    });
  };

  const normalizeActionNode = (s: ActionNode): ActionNode => {
    const params = { ...(s.parameters || {}) };
    if (s.action === 'UPLOAD_FILE') {
      const hasFp = typeof params.filePath === 'string' && params.filePath.trim() !== '';
      const hasFps = Array.isArray(params.filePaths) && params.filePaths.length > 0;
      const isClr = Boolean(params.clear);
      if (hasFp || hasFps || isClr) {
        delete params.unassociated;
      }
    }
    if (s.action === 'EXPAND_TREE_NODE' || s.action === 'SELECT_TREE_NODE') {
      if (typeof params.nodePath === 'string') {
        const val = params.nodePath.trim();
        const parts = val.includes(' > ') ? val.split(' > ') : (val.includes('/') ? val.split('/') : (val.includes('>') ? val.split('>') : [val]));
        params.nodePath = parts.map((str: string) => str.trim()).filter(Boolean);
      }
    }
    if (s.action === 'SELECT_COMBOBOX_OPTION' && params.selectionMode === 'MULTI') {
      if (typeof params.optionValues === 'string') {
        params.optionValues = params.optionValues.split(',').map((str: string) => str.trim()).filter(Boolean);
      }
    }
    return { ...s, nodeType: 'ACTION' as const, parameters: params };
  };

  const normalizeNodesForPayload = (rawNodes: TestNode[]): TestNode[] => {
    return rawNodes.map((n) => {
      if (n.nodeType === 'ACTION') {
        return normalizeActionNode(n as ActionNode);
      }
      if (n.nodeType === 'CONDITIONAL') {
        const cond = n as ConditionalNode;
        return {
          ...cond,
          nodeType: 'CONDITIONAL' as const,
          branches: (cond.branches || []).map((b) => ({
            ...b,
            nodes: normalizeNodesForPayload(b.nodes || []),
          })),
          elseNodes: cond.elseNodes ? normalizeNodesForPayload(cond.elseNodes) : undefined,
        };
      }
      if (n.nodeType === 'WAIT') {
        return {
          ...(n as WaitNode),
          nodeType: 'WAIT' as const,
        };
      }
      if (n.nodeType === 'RETRY') {
        const retry = n as RetryNode;
        return {
          ...retry,
          nodeType: 'RETRY' as const,
          nodes: normalizeNodesForPayload(retry.nodes || []),
        };
      }
      if (n.nodeType === 'TRY_CATCH') {
        const tc = n as TryCatchNode;
        return {
          ...tc,
          nodeType: 'TRY_CATCH' as const,
          tryNodes: normalizeNodesForPayload(tc.tryNodes || []),
          catchNodes: tc.catchNodes ? normalizeNodesForPayload(tc.catchNodes) : undefined,
          finallyNodes: tc.finallyNodes ? normalizeNodesForPayload(tc.finallyNodes) : undefined,
        };
      }
      if (n.nodeType === 'LOOP') {
        const loop = n as LoopNode;
        return {
          ...loop,
          nodeType: 'LOOP' as const,
          bodyNodes: normalizeNodesForPayload(loop.bodyNodes || []),
        };
      }
      if (n.nodeType === 'LOOP_CONTROL') {
        return {
          ...(n as LoopControlNode),
          nodeType: 'LOOP_CONTROL' as const,
        };
      }
      if (n.nodeType === 'CALL_COMPONENT') {
        return {
          ...(n as CallComponentNode),
          nodeType: 'CALL_COMPONENT' as const,
        };
      }
      return n;
    });
  };

  // Validation
  const handleValidate = async () => {
    setIsValidating(true);
    setErrorMessage(null);
    try {
      const payload: UpdateTestCasePayload = {
        name: name.trim(),
        description: description.trim() || undefined,
        tags: tagsInput
          .split(',')
          .map((t) => t.trim())
          .filter(Boolean),
        nodes: normalizeNodesForPayload(nodes),
      };

      const result = await api.validateDraft(projectId, payload);
      setValidationResult(result);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to validate test case steps. Please try again.', 'TestCaseEditor.validateSteps'),
      );
    } finally {
      setIsValidating(false);
    }
  };

  // Save
  const handleSave = async (e?: React.FormEvent) => {
    if (e) e.preventDefault();
    setErrorMessage(null);
    setSuccessMessage(null);

    const trimmedName = name.trim();
    if (!trimmedName) {
      setErrorMessage('Test case name is required');
      return;
    }

    const parsedTags = tagsInput
      .split(',')
      .map((t) => t.trim())
      .filter(Boolean);

    const normalizedNodes = normalizeNodesForPayload(nodes);

    const payload: CreateTestCasePayload | UpdateTestCasePayload = {
      name: trimmedName,
      description: description.trim() || undefined,
      tags: parsedTags,
      dataProvider: dataProvider?.datasetId ? dataProvider : undefined,
      nodes: normalizedNodes,
    };

    setIsSubmitting(true);
    try {
      // Pre-save validation: Check if there are blocking error-level issues
      const valResult = await api.validateDraft(projectId, payload);
      setValidationResult(valResult);

      if (!valResult.valid && valResult.errorCount > 0) {
        setIsSubmitting(false);
        setShowDraftWarningModal(true);
        return;
      }
    } catch {
      // If validation endpoint itself has an error, proceed to save attempt
    }

    await executeSave(payload);
  };

  const executeSave = async (payloadOverride?: CreateTestCasePayload | UpdateTestCasePayload) => {
    setIsSubmitting(true);
    setErrorMessage(null);
    try {
      const trimmedName = name.trim();
      const parsedTags = tagsInput
        .split(',')
        .map((t) => t.trim())
        .filter(Boolean);

      const payload: CreateTestCasePayload | UpdateTestCasePayload = payloadOverride || {
        name: trimmedName,
        description: description.trim() || undefined,
        tags: parsedTags,
        dataProvider: dataProvider?.datasetId ? dataProvider : undefined,
        nodes: normalizeNodesForPayload(nodes),
      };

      let saved: TestCase;
      if (isEditing && testCaseId) {
        saved = await api.updateTestCase(projectId, testCaseId, payload);
      } else {
        saved = await api.createTestCase(projectId, payload);
      }

      setIsDirty(false);
      setSuccessMessage(`Test case "${saved.name}" saved successfully.`);
      setShowDraftWarningModal(false);
      onSaved(saved);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save test case. Please check your steps and try again.', 'TestCaseEditor.saveTestCase'),
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleExecuteCurrent = async (customSettings?: ExecutionSettings) => {
    if (!testCaseId) return;
    setIsExecuting(true);
    setErrorMessage(null);
    try {
      if (isDirty) {
        await executeSave();
      }
      const active = customSettings || executionSettings;
      const payload = toExecutionRequestPayload(active);
      const res = await api.startExecution(projectId, testCaseId, payload);
      setActiveExecutionId(res.executionId);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to start test execution. Please try again.', 'TestCaseEditor.runTestCase'),
      );
    } finally {
      setIsExecuting(false);
    }
  };

  // Navigate back with unsaved change check
  const handleBackClick = () => {
    if (isDirty) {
      setShowDiscardModal(true);
    } else {
      onBack();
    }
  };

  const handleJumpToStep = (stepIndex: number) => {
    setFocusedStepIndex(stepIndex);
    const entry = collectNodePaths(nodes).find((e) => e.stepIndex === stepIndex);
    if (entry) {
      if (entry.ancestorConditionalIds.length > 0) {
        setCollapsedNodeIds((prev) => {
          const next = { ...prev };
          entry.ancestorConditionalIds.forEach((id) => {
            next[id] = false;
          });
          return next;
        });
      }
      setFocusedNodeId(entry.nodeId);
      setTimeout(() => {
        const el = nodeRefs.current[entry.nodeId] || stepRefs.current[stepIndex];
        el?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
      }, 30);
    } else {
      const element = stepRefs.current[stepIndex];
      element?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
    }
    setTimeout(() => {
      setFocusedStepIndex(null);
      setFocusedNodeId(null);
    }, 2500);
  };

  const handleJumpToIssue = (issue: ValidationIssue) => {
    const entry = findNodeEntryForIssue(nodes, issue);
    if (!entry) {
      if (issue.stepIndex) {
        handleJumpToStep(issue.stepIndex);
      }
      return;
    }

    if (entry.ancestorConditionalIds.length > 0 || collapsedNodeIds[entry.nodeId]) {
      setCollapsedNodeIds((prev) => {
        const next = { ...prev };
        entry.ancestorConditionalIds.forEach((id) => {
          next[id] = false;
        });
        next[entry.nodeId] = false;
        return next;
      });
    }

    setFocusedNodeId(entry.nodeId);
    setFocusedStepIndex(entry.stepIndex);
    setTimeout(() => {
      const el = nodeRefs.current[entry.nodeId] || stepRefs.current[entry.stepIndex];
      el?.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
    }, 30);

    setTimeout(() => {
      setFocusedNodeId(null);
      setFocusedStepIndex(null);
    }, 2500);
  };

  if (isLoading) {
    return (
      <div className="p-8 space-y-4 animate-pulse">
        <div className="h-6 bg-surface-raised rounded w-48" />
        <div className="h-28 bg-surface-raised rounded-xl" />
        <div className="h-64 bg-surface-raised rounded-xl" />
      </div>
    );
  }

  return (
    <div className="space-y-6 animate-fadeIn">
      {/* Top Header / Actions Bar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-4 border-b border-border">
        <div className="flex items-center gap-3">
          <button
            onClick={handleBackClick}
            className="p-2 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
            title="Back to test cases"
          >
            <ArrowLeft className="w-5 h-5" />
          </button>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-xl font-bold text-foreground tracking-tight">
                {isEditing ? 'Edit Test Case' : 'New Test Case'}
              </h2>
              {isDirty && (
                <span className="text-[10px] font-semibold uppercase px-2 py-0.5 rounded bg-amber-500/10 text-amber-300 border border-amber-500/20">
                  Unsaved Changes
                </span>
              )}
            </div>
            <p className="text-xs text-muted-foreground mt-0.5">
              Sequence prioritized steps, actions, and assertions with Object Repository elements.
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2.5 self-end sm:self-auto">
          <button
            type="button"
            onClick={handleValidate}
            disabled={isValidating || isSubmitting}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-surface-raised hover:bg-surface-raised text-foreground rounded-lg text-xs font-semibold transition-colors border border-border disabled:opacity-50"
          >
            {isValidating ? (
              <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
            ) : (
              <FileCheck2 className="w-3.5 h-3.5 text-brand-400" />
            )}
            <span>Validate Steps</span>
          </button>

          <button
            type="button"
            onClick={handleSave}
            disabled={isSubmitting}
            className="inline-flex items-center gap-1.5 px-4 py-2 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm disabled:opacity-50"
          >
            {isSubmitting ? (
              <span className="w-3.5 h-3.5 border-2 border-white/20 border-t-white rounded-full animate-spin" />
            ) : (
              <Save className="w-3.5 h-3.5" />
            )}
            <span>Save Test Case</span>
          </button>

          {isEditing && testCaseId && (
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                onClick={() => setIsSettingsOpen(true)}
                className="inline-flex items-center gap-1.5 px-2.5 py-2 bg-surface-raised hover:bg-surface-raised text-foreground/85 rounded-lg text-xs font-semibold transition-colors border border-border shadow-sm"
                title="Configure Execution & Evidence Settings"
                aria-label="Execution Settings"
              >
                <Settings className="w-3.5 h-3.5 text-muted-foreground" />
                <span className="text-[10px] font-mono px-1 py-0.2 rounded bg-indigo-950 text-indigo-300 border border-indigo-700/60">
                  {executionSettings.traceRecordingMode}
                </span>
              </button>
              <button
                type="button"
                onClick={() => handleExecuteCurrent()}
                disabled={isExecuting || isSubmitting}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm disabled:opacity-50"
              >
                <Play className="w-3.5 h-3.5" />
                <span>Execute</span>
              </button>
            </div>
          )}
        </div>
      </div>

      {/* Error & Success Messages */}
      {errorMessage && (
        <div className="p-3.5 rounded-xl bg-red-500/10 border border-red-500/20 text-red-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 text-red-400 flex-shrink-0" />
            <span>{errorMessage}</span>
          </div>
          <button
            onClick={() => setErrorMessage(null)}
            className="text-red-400 hover:text-foreground"
          >
            Dismiss
          </button>
        </div>
      )}

      {successMessage && (
        <div className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-300 text-xs flex items-center justify-between gap-3 animate-fadeIn">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="w-4 h-4 text-emerald-400 flex-shrink-0" />
            <span>{successMessage}</span>
          </div>
          <button
            onClick={() => setSuccessMessage(null)}
            className="text-emerald-400 hover:text-foreground"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Validation Results Panel */}
      {validationResult && (
        <ValidationResultsPanel
          result={validationResult}
          onClose={() => setValidationResult(null)}
          onSelectStep={handleJumpToStep}
          onSelectIssue={handleJumpToIssue}
        />
      )}

      {/* Test Case Metadata Section */}
      <div className="p-5 rounded-2xl bg-surface-raised/80 border border-border shadow-sm space-y-4">
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          <div>
            <label
              htmlFor="testCaseName"
              className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5"
            >
              Test Case Name <span className="text-red-400">*</span>
            </label>
            <input
              id="testCaseName"
              type="text"
              value={name}
              onChange={(e) => {
                setName(e.target.value);
                setIsDirty(true);
              }}
              placeholder="e.g. Verify_Successful_Login"
              className="w-full px-3.5 py-2 bg-card border border-border rounded-lg text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
            />
          </div>

          <div>
            <label
              htmlFor="testCaseTags"
              className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5 flex items-center gap-1.5"
            >
              <Tag className="w-3.5 h-3.5 text-muted-foreground" />
              <span>Tags</span>
              <span className="text-muted-foreground font-normal lowercase">(comma-separated)</span>
            </label>
            <input
              id="testCaseTags"
              type="text"
              value={tagsInput}
              onChange={(e) => {
                setTagsInput(e.target.value);
                setIsDirty(true);
              }}
              placeholder="e.g. smoke, auth, regression"
              className="w-full px-3.5 py-2 bg-card border border-border rounded-lg text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
            />
          </div>
        </div>

        <div>
          <label
            htmlFor="testCaseDescription"
            className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5"
          >
            Description <span className="text-muted-foreground font-normal lowercase">(optional)</span>
          </label>
          <input
            id="testCaseDescription"
            type="text"
            value={description}
            onChange={(e) => {
              setDescription(e.target.value);
              setIsDirty(true);
            }}
            placeholder="e.g. Verifies valid user authentication flow and welcome redirection"
            className="w-full px-3.5 py-2 bg-card border border-border rounded-lg text-sm text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 focus:ring-1 focus:ring-brand-500/20 transition-colors"
          />
        </div>
      </div>

      {/* Data Provider Configuration Panel */}
      <div className="bg-surface-raised/80 rounded-2xl border border-border p-5 shadow-lg space-y-4">
        <div className="flex items-center justify-between cursor-pointer" onClick={() => setIsDataProviderExpanded(!isDataProviderExpanded)}>
          <div className="flex items-center gap-3">
            <div className={`p-2 rounded-xl ${dataProvider?.datasetId ? 'bg-purple-500/10 text-purple-400 border border-purple-500/20' : 'bg-surface-raised text-muted-foreground'}`}>
              <Database className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-bold text-foreground flex items-center gap-2">
                <span>Data-Driven Testing (Data Provider)</span>
                {dataProvider?.datasetId ? (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-purple-500/20 text-purple-300 border border-purple-500/30">
                    Active Dataset
                  </span>
                ) : (
                  <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-surface-raised text-muted-foreground">
                    Disabled
                  </span>
                )}
              </h3>
              <p className="text-xs text-muted-foreground">
                Execute this test case across multiple dataset rows with parameter substitution.
              </p>
            </div>
          </div>
          <button
            type="button"
            className="text-xs font-semibold text-muted-foreground hover:text-foreground px-2.5 py-1 rounded-lg bg-surface-raised hover:bg-surface-raised transition-colors"
          >
            {isDataProviderExpanded ? 'Collapse' : 'Configure'}
          </button>
        </div>

        {isDataProviderExpanded && (
          <div className="pt-4 border-t border-border space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {/* Dataset Selector */}
              <div>
                <label className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5">
                  Dataset Source
                </label>
                <select
                  value={dataProvider?.datasetId || ''}
                  onChange={(e) => {
                    const dsId = e.target.value;
                    if (!dsId) {
                      setDataProvider(null);
                    } else {
                      setDataProvider({
                        datasetId: dsId,
                        iterationFailurePolicy: dataProvider?.iterationFailurePolicy || 'CONTINUE_ON_FAILURE',
                        maxIterations: dataProvider?.maxIterations,
                        mappingOverrides: dataProvider?.mappingOverrides || {},
                      });
                    }
                    setIsDirty(true);
                  }}
                  className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                >
                  <option value="">{isLoadingDatasets ? 'Loading datasets...' : 'None (Single static execution)'}</option>
                  {availableDatasets.map((ds) => (
                    <option key={ds.id} value={ds.id}>
                      {ds.name} ({ds.rowCount} rows, {ds.format})
                    </option>
                  ))}
                </select>
              </div>

              {/* Saved Mapping Profile Selector */}
              {dataProvider?.datasetId && datasetMappings.length > 0 && (
                <div>
                  <label className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5">
                    Saved Mapping Profile
                  </label>
                  <select
                    defaultValue=""
                    onChange={(e) => {
                      const mapId = e.target.value;
                      const selected = datasetMappings.find((m) => m.id === mapId);
                      if (selected) {
                        const rules = selected.mappings || selected.mappingRules || selected.rules || {};
                        setDataProvider((prev) => prev ? {
                          ...prev,
                          mappingOverrides: {
                            ...(prev.mappingOverrides || {}),
                            ...rules,
                          },
                        } : null);
                        setIsDirty(true);
                      }
                    }}
                    className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                  >
                    <option value="">Apply saved profile...</option>
                    {datasetMappings.map((m) => (
                      <option key={m.id} value={m.id}>
                        {m.name} {m.isDefault ? '(Default)' : ''}
                      </option>
                    ))}
                  </select>
                </div>
              )}

              {/* Failure Policy */}
              {dataProvider?.datasetId && (
                <div>
                  <label className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5">
                    Iteration Failure Policy
                  </label>
                  <select
                    value={dataProvider?.iterationFailurePolicy || 'CONTINUE_ON_FAILURE'}
                    onChange={(e) => {
                      setDataProvider((prev) => prev ? {
                        ...prev,
                        iterationFailurePolicy: e.target.value as 'CONTINUE_ON_FAILURE' | 'STOP_ON_FAILURE',
                      } : null);
                      setIsDirty(true);
                    }}
                    className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                  >
                    <option value="CONTINUE_ON_FAILURE">Continue on Failure (Run all iterations)</option>
                    <option value="STOP_ON_FAILURE">Stop on Failure (Abort remaining iterations)</option>
                  </select>
                </div>
              )}

              {/* Max Iterations */}
              {dataProvider?.datasetId && (
                <div>
                  <label className="block text-xs font-semibold text-foreground/85 uppercase tracking-wider mb-1.5">
                    Max Iterations <span className="text-muted-foreground font-normal lowercase">(optional limit)</span>
                  </label>
                  <input
                    type="number"
                    min={1}
                    value={dataProvider?.maxIterations ?? ''}
                    onChange={(e) => {
                      const val = e.target.value ? parseInt(e.target.value, 10) : undefined;
                      setDataProvider((prev) => prev ? { ...prev, maxIterations: val } : null);
                      setIsDirty(true);
                    }}
                    placeholder="All rows"
                    className="w-full px-3 py-2 bg-card border border-border rounded-lg text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500"
                  />
                </div>
              )}
            </div>

            {/* Variable Mapping Overrides & Auto-Match */}
            {dataProvider?.datasetId && (
              <div className="space-y-3 pt-2">
                <div className="flex items-center justify-between">
                  <div>
                    <h4 className="text-xs font-bold text-foreground/85 uppercase tracking-wider">
                      Parameter Mappings (Step Variables &rarr; Dataset Columns)
                    </h4>
                    <p className="text-[11px] text-muted-foreground">
                      Map variables referenced in steps (e.g. <code className="text-indigo-300">&#36;&#123;username&#125;</code>) to dataset column headers.
                    </p>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={handleAutoMatch}
                      disabled={isAutoMatching}
                      className="inline-flex items-center gap-1.5 px-2.5 py-1.5 bg-indigo-600/80 hover:bg-indigo-600 text-white rounded-lg text-xs font-semibold transition-colors disabled:opacity-50 shadow-sm"
                      title="Scan steps for ${var} and match against dataset headers"
                    >
                      <Wand2 className={`w-3.5 h-3.5 ${isAutoMatching ? 'animate-spin' : ''}`} />
                      <span>{isAutoMatching ? 'Matching...' : 'Auto-Match Variables'}</span>
                    </button>
                    <button
                      type="button"
                      onClick={handleAddOverride}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 bg-surface-raised hover:bg-slate-600 text-foreground rounded-lg text-xs font-semibold transition-colors"
                    >
                      <Plus className="w-3.5 h-3.5" />
                      <span>Add Mapping</span>
                    </button>
                  </div>
                </div>

                {/* Overrides Table */}
                {Object.entries(dataProvider.mappingOverrides || {}).length > 0 ? (
                  <div className="rounded-xl border border-border overflow-hidden bg-card/85">
                    <table className="w-full text-xs text-left">
                      <thead className="bg-surface-raised/80 text-muted-foreground text-[10px] uppercase font-semibold border-b border-border">
                        <tr>
                          <th className="px-3 py-2">Test Step Variable</th>
                          <th className="px-3 py-2">Dataset Column Header</th>
                          <th className="px-3 py-2 w-12 text-center">Action</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-border">
                        {Object.entries(dataProvider.mappingOverrides || {}).map(([varKey, colVal]) => (
                          <tr key={varKey}>
                            <td className="px-3 py-1.5">
                              <div className="flex items-center gap-1">
                                <span className="text-muted-foreground font-mono text-xs">&#36;&#123;</span>
                                <input
                                  type="text"
                                  value={varKey}
                                  onChange={(e) => handleUpdateOverride(varKey, e.target.value, colVal)}
                                  placeholder="variable_name"
                                  className="px-2 py-1 bg-surface border border-border rounded text-xs font-mono text-indigo-300 focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground font-mono text-xs">&#125;</span>
                              </div>
                            </td>
                            <td className="px-3 py-1.5">
                              <select
                                value={colVal}
                                onChange={(e) => handleUpdateOverride(varKey, varKey, e.target.value)}
                                className="px-2 py-1 bg-surface border border-border rounded text-xs font-mono text-emerald-300 focus:outline-none focus:border-brand-500"
                              >
                                <option value="">Select column...</option>
                                {datasetPreviewGrid?.columns.map((colName) => (
                                  <option key={colName} value={colName}>
                                    {colName}
                                  </option>
                                ))}
                              </select>
                            </td>
                            <td className="px-3 py-1.5 text-center">
                              <button
                                type="button"
                                onClick={() => handleRemoveOverride(varKey)}
                                className="p-1 text-muted-foreground hover:text-red-400 rounded transition-colors"
                                title="Remove mapping"
                              >
                                <Trash2 className="w-3.5 h-3.5" />
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                ) : (
                  <p className="text-xs text-muted-foreground italic py-1">
                    No custom overrides configured. Variables matching dataset column names directly will be automatically interpolated.
                  </p>
                )}

                {/* 5-Row Interactive Preview Grid */}
                {isLoadingPreview ? (
                  <div className="mt-4 pt-3 border-t border-border text-center py-4 text-xs text-muted-foreground">
                    Loading dataset preview...
                  </div>
                ) : datasetPreviewGrid && (
                  <div className="mt-4 pt-3 border-t border-border space-y-2">
                    <div className="flex items-center justify-between">
                      <div className="flex items-center gap-2">
                        <Table className="w-4 h-4 text-purple-400" />
                        <span className="text-xs font-bold text-foreground/85">
                          Dataset Preview (First {Math.min(5, datasetPreviewGrid.rows.length)} of {datasetPreviewGrid.totalRows} rows)
                        </span>
                      </div>
                      <span className="text-[11px] text-muted-foreground">
                        {datasetPreviewGrid.columns.length} columns available
                      </span>
                    </div>

                    <div className="rounded-xl border border-border overflow-x-auto bg-card/85 max-h-48">
                      <table className="w-full text-xs text-left">
                        <thead className="bg-surface-raised text-muted-foreground text-[10px] uppercase font-semibold border-b border-border">
                          <tr>
                            <th className="px-3 py-1.5 w-10 text-center font-mono text-muted-foreground">#</th>
                            {datasetPreviewGrid.columns.map((colName) => (
                              <th key={colName} className="px-3 py-1.5 font-mono text-foreground/85">
                                {colName}
                              </th>
                            ))}
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-border">
                          {datasetPreviewGrid.rows.slice(0, 5).map((row, rIdx) => (
                            <tr key={rIdx} className="hover:bg-surface-raised/80">
                              <td className="px-3 py-1.5 text-center font-mono text-[10px] text-muted-foreground">
                                {rIdx + 1}
                              </td>
                              {datasetPreviewGrid.columns.map((colName) => (
                                <td key={colName} className="px-3 py-1.5 font-mono text-[11px] text-foreground/85 truncate max-w-xs">
                                  {String(row[colName] ?? '')}
                                </td>
                              ))}
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                )}
              </div>
            )}
          </div>
        )}
      </div>

      {/* Ordered Steps Sequence */}
      <div className="space-y-4">
        <div className="flex items-center justify-between pb-2">
          <div>
            <h3 className="text-base font-bold text-foreground flex items-center gap-2">
              <span>Test Steps</span>
              <span className="px-2 py-0.5 rounded-full text-xs font-mono font-semibold bg-brand-500/10 text-brand-300 border border-brand-500/20">
                {collectNodePaths(nodes).length}
              </span>
            </h3>
            <p className="text-xs text-muted-foreground">
              Steps execute sequentially from top to bottom.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={handleAddStep}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Add Step</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddConditionalNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <GitBranch className="w-3.5 h-3.5" />
              <span>Add IF Block</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddVariableNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-teal-600 hover:bg-teal-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Add Variable</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddWaitNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-cyan-600 hover:bg-cyan-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <Clock className="w-3.5 h-3.5" />
              <span>Add Wait</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddRetryNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-orange-600 hover:bg-orange-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Add Retry</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddTryCatchNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-violet-600 hover:bg-violet-500 text-foreground rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <ShieldAlert className="w-3.5 h-3.5" />
              <span>Add Try/Catch</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddLoopNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-lime-600 hover:bg-lime-500 text-foreground rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <Repeat className="w-3.5 h-3.5" />
              <span>Add Loop</span>
            </button>
            <button
              type="button"
              onClick={() => handleAddCallComponentNode(null, null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-sky-600 hover:bg-sky-500 text-white rounded-lg text-xs font-semibold transition-colors shadow-sm"
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Call Component</span>
            </button>
          </div>
        </div>

        {nodes.length === 0 ? (
          <div className="p-8 text-center rounded-2xl bg-surface-raised/80 border border-border border-dashed">
            <Target className="w-8 h-8 text-slate-600 mx-auto mb-2" />
            <h4 className="text-sm font-semibold text-foreground">No Steps Added Yet</h4>
            <p className="text-xs text-muted-foreground mt-1 max-w-sm mx-auto">
              Add your first test step to navigate to a page, click an element, input text, or verify expectations.
            </p>
            <div className="mt-4 flex items-center justify-center gap-2">
              <button
                type="button"
                onClick={handleAddStep}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-brand-600 hover:bg-brand-500 text-white rounded-lg text-xs font-semibold transition-colors"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>Add Step</span>
              </button>
              <button
                type="button"
                onClick={() => handleAddConditionalNode(null, null)}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-lg text-xs font-semibold transition-colors"
              >
                <GitBranch className="w-3.5 h-3.5" />
                <span>Add IF Block</span>
              </button>
            </div>
          </div>
        ) : (
          <TestNodeTreeEditor
            nodes={nodes}
            allNodes={nodes}
            parentCondId={null}
            branchKey={null}
            depth={0}
            containerPath="nodes"
            availableObjects={availableObjects}
            availableComponents={availableComponents}
            validationResult={validationResult}
            collapsedNodeIds={collapsedNodeIds}
            focusedNodeId={focusedNodeId}
            nodeRefs={nodeRefs}
            onToggleCollapse={handleToggleCollapse}
            onAddActionNode={handleAddActionNode}
            onAddConditionalNode={handleAddConditionalNode}
            onAddVariableNode={handleAddVariableNode}
            onAddWaitNode={handleAddWaitNode}
            onAddRetryNode={handleAddRetryNode}
            onAddTryCatchNode={handleAddTryCatchNode}
            onAddLoopNode={handleAddLoopNode}
            onAddLoopControlNode={handleAddLoopControlNode}
            onAddCallComponentNode={handleAddCallComponentNode}
            onUpdateNode={(nodeId, updater) => {
              setNodes((prev) => updateNodeById(prev, nodeId, updater));
              setIsDirty(true);
            }}
            onDeleteNode={handleDeleteNodeById}
            onReorderNode={handleReorderNode}
            onMoveNode={handleMoveNode}
            renderActionNode={(step: ActionNode, meta: ActionNodeRenderMeta) => {
              const idx = meta.siblingIndex;
              const nodeEntry = collectNodePaths(nodes).find((e) => e.nodeId === step.id);
              const flatStepIndex = nodeEntry?.stepIndex ?? idx + 1;
              const handleUpdateStep = (_unusedIdx: number, updates: Partial<TestStep>) =>
                handleUpdateNodeById(step.id, updates);
              const handleActionChange = (_unusedIdx: number, newAction: ActionType) =>
                handleActionChangeById(step.id, newAction);

              const actionDef = ACTION_DEFINITIONS.find((d) => d.value === step.action);
              const isFocused = focusedNodeId === step.id || focusedStepIndex === flatStepIndex;
              const selectedObject = availableObjects.find((o) => o.id === step.objectId);
              const isOrphanObject = actionDef?.requiresObject && step.objectId && !selectedObject;
              const stepIssues =
                validationResult?.issues?.filter(
                  (i) =>
                    i.authoredNodeId === step.id ||
                    i.nodePath === meta.nodePath ||
                    (!i.authoredNodeId && !i.nodePath && i.stepIndex === flatStepIndex)
                ) || [];
              const stepErrors = stepIssues.filter((i) => i.severity === 'ERROR');
              const stepWarnings = stepIssues.filter((i) => i.severity === 'WARNING');
              const moveOptions = listTargetContainers(nodes, step);
              const currentMoveVal = `${meta.parentCondId ?? '__ROOT__'}::${meta.branchKey ?? '__ROOT__'}`;

              return (
                <div
                  key={step.id || idx}
                  ref={(el) => {
                    stepRefs.current[flatStepIndex] = el;
                    nodeRefs.current[step.id] = el;
                  }}
                  data-testid={`action-node-${step.id}`}
                  className={`p-4 rounded-xl border transition-all duration-300 ${
                    isFocused
                      ? 'bg-brand-950/40 border-brand-500 ring-2 ring-brand-500/30'
                      : stepErrors.length > 0
                      ? 'bg-red-950/20 border-red-500/80 shadow-[0_0_15px_rgba(239,68,68,0.15)]'
                      : stepWarnings.length > 0
                      ? 'bg-amber-950/20 border-amber-500/80'
                      : 'bg-surface-raised/80 border-border hover:border-border'
                  }`}
                >
                  {/* Step Header */}
                  <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-border">
                    <div className="flex items-center gap-3">
                      <span className="w-6 h-6 rounded-full bg-card border border-border flex items-center justify-center text-xs font-bold font-mono text-brand-400">
                        {idx + 1}
                      </span>
                      <input
                        type="text"
                        value={step.name || ''}
                        onChange={(e) => handleUpdateStep(idx, { name: e.target.value })}
                        placeholder={`Step ${idx + 1} Description...`}
                        className="px-2.5 py-1 bg-card/85 border border-border rounded-md text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:border-brand-500 font-medium sm:w-64"
                      />
                      {stepErrors.length > 0 && (
                        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-bold bg-red-500/20 text-red-300 border border-red-500/30 flex-shrink-0">
                          <AlertCircle className="w-3 h-3 text-red-400" />
                          <span>{stepErrors.length} {stepErrors.length === 1 ? 'Error' : 'Errors'}</span>
                        </span>
                      )}
                    </div>

                    <div className="flex items-center gap-1.5 self-end sm:self-auto">
                      {moveOptions.length > 1 && (
                        <select
                          aria-label={`Move step ${step.name || step.id} to container`}
                          value={currentMoveVal}
                          onChange={(e) => {
                            const [pId, bKey] = e.target.value.split('::');
                            handleMoveNode(
                              step.id,
                              pId === '__ROOT__' ? null : pId,
                              bKey === '__ROOT__' ? null : bKey
                            );
                          }}
                          className="px-2 py-1 bg-card border border-border rounded text-[11px] text-foreground/85 focus:outline-none focus:border-brand-500 max-w-[170px]"
                          title="Move step to another container"
                        >
                          {moveOptions.map((opt) => {
                            const val = `${opt.parentCondId ?? '__ROOT__'}::${opt.branchKey ?? '__ROOT__'}`;
                            return (
                              <option key={val} value={val} disabled={!opt.allowed}>
                                {opt.allowed ? `Move: ${opt.label}` : `Disabled: ${opt.label}`}
                              </option>
                            );
                          })}
                        </select>
                      )}
                      <button
                        type="button"
                        onClick={() => handleReorderNode(meta.parentCondId, meta.branchKey, idx, 'up')}
                        disabled={idx === 0}
                        className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20 transition-colors"
                        title="Move step up"
                      >
                        <ChevronUp className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => handleReorderNode(meta.parentCondId, meta.branchKey, idx, 'down')}
                        disabled={idx === meta.siblingCount - 1}
                        className="p-1 rounded text-muted-foreground hover:text-foreground hover:bg-surface-raised disabled:opacity-20 transition-colors"
                        title="Move step down"
                      >
                        <ChevronDown className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDeleteNodeById(step.id)}
                        className="p-1 rounded text-muted-foreground hover:text-red-400 hover:bg-red-500/10 transition-colors ml-1"
                        title="Delete step"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>

                  {/* Step Configuration Body */}
                  <div className="pt-3 grid grid-cols-1 md:grid-cols-12 gap-3.5 items-start">
                    {/* Action Selector */}
                    <div className="md:col-span-4 space-y-1">
                      <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                        Action
                      </label>
                      <select
                        value={step.action}
                        onChange={(e) => handleActionChange(idx, e.target.value as ActionType)}
                        className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-semibold text-foreground focus:outline-none focus:border-brand-500"
                      >
                        <optgroup label="Navigation">
                          <option value="OPEN_URL">Open URL</option>
                        </optgroup>
                        <optgroup label="Interaction">
                          <option value="CLICK">Click Element</option>
                          <option value="DOUBLE_CLICK">Double Click</option>
                          <option value="RIGHT_CLICK">Right Click (Context Menu)</option>
                          <option value="HOVER">Hover</option>
                          <option value="DRAG_TO">Drag To</option>
                          <option value="SCROLL_PAGE">Scroll Page</option>
                          <option value="SET_TEXT">Set Text</option>
                          <option value="CLEAR_TEXT">Clear Text</option>
                          <option value="PRESS_KEY">Press Key / Shortcut</option>
                        </optgroup>
                        <optgroup label="Form Controls">
                          <option value="SELECT_OPTION">Select Option (Native)</option>
                          <option value="SELECT_CUSTOM_OPTION">Select Custom Option</option>
                          <option value="CHECK">Check (Checkbox/Toggle)</option>
                          <option value="UNCHECK">Uncheck (Checkbox/Toggle)</option>
                          <option value="SET_CHECKED">Set Checked State</option>
                          <option value="SELECT_RADIO">Select Radio Button</option>
                          <option value="SET_RANGE_VALUE">Set Range Slider</option>
                          <option value="SET_COLOR">Set Color</option>
                          <option value="SET_DATE_TIME">Set Date/Time</option>
                          <option value="UPLOAD_FILE">Upload File (Direct Input)</option>
                        </optgroup>
                        <optgroup label="Advanced Elements">
                          <option value="SELECT_COMBOBOX_OPTION">Select Combobox Option</option>
                          <option value="SET_SLIDER_VALUE">Set Slider Value</option>
                          <option value="SET_CONTENTEDITABLE_TEXT">Set Contenteditable Text</option>
                          <option value="FORMAT_RICH_TEXT">Format Rich Text</option>
                          <option value="SELECT_CALENDAR_DATE">Select Calendar Date</option>
                          <option value="INTERACT_TABLE_CELL">Interact Table Cell</option>
                          <option value="EXPAND_TREE_NODE">Expand Tree Node</option>
                          <option value="SELECT_TREE_NODE">Select Tree Node</option>
                          <option value="SCROLL_TO_VIRTUAL_ITEM">Scroll to Virtual Item</option>
                        </optgroup>
                        <optgroup label="Browser Lifecycle">
                          <option value="HANDLE_DIALOG">Handle Dialog (Alert / Confirm / Prompt)</option>
                          <option value="SELECT_FILE_CHOOSER">Select File Chooser (Custom / Hidden UI)</option>
                          <option value="SWITCH_TAB">Switch Tab / Window</option>
                          <option value="CLOSE_TAB">Close Tab</option>
                          <option value="SWITCH_TO_MAIN_TAB">Switch to Main Tab</option>
                          <option value="SWITCH_FRAME">Switch Frame (Iframe / Frame)</option>
                          <option value="SWITCH_TO_PARENT_FRAME">Switch to Parent Frame</option>
                          <option value="DOWNLOAD_FILE">Download File</option>
                        </optgroup>
                        <optgroup label="Assertion & Verification">
                          <option value="VERIFY_ELEMENT_PRESENT">Verify Element Present</option>
                          <option value="VERIFY_ELEMENT_NOT_PRESENT">Verify Element Not Present</option>
                          <option value="VERIFY_ELEMENT_VISIBLE">Verify Element Visible</option>
                          <option value="VERIFY_ELEMENT_NOT_VISIBLE">Verify Element Not Visible</option>
                          <option value="VERIFY_ELEMENT_ENABLED">Verify Element Enabled</option>
                          <option value="VERIFY_ELEMENT_DISABLED">Verify Element Disabled</option>
                          <option value="VERIFY_CHECKED">Verify Checked</option>
                          <option value="VERIFY_NOT_CHECKED">Verify Not Checked</option>
                          <option value="VERIFY_RADIO_SELECTED">Verify Radio Selected</option>
                          <option value="VERIFY_RADIO_NOT_SELECTED">Verify Radio Not Selected</option>
                          <option value="VERIFY_SELECTED_OPTION">Verify Selected Option(s)</option>
                          <option value="VERIFY_TEXT">Verify Text</option>
                          <option value="VERIFY_ATTRIBUTE">Verify Attribute</option>
                          <option value="VERIFY_INPUT_VALUE">Verify Input Value</option>
                          <option value="VERIFY_ELEMENT_COUNT">Verify Element Count</option>
                          <option value="VERIFY_PAGE_TITLE">Verify Page Title</option>
                          <option value="VERIFY_URL">Verify URL</option>
                        </optgroup>
                        <optgroup label="Synchronization & Waits">
                          <option value="WAIT_FOR_ELEMENT_VISIBLE">Wait for Element Visible</option>
                          <option value="WAIT_FOR_ELEMENT_HIDDEN">Wait for Element Hidden</option>
                          <option value="WAIT_FOR_ELEMENT_PRESENT">Wait for Element Present</option>
                          <option value="WAIT_FOR_ELEMENT_ABSENT">Wait for Element Absent</option>
                          <option value="WAIT_FOR_ELEMENT_ENABLED">Wait for Element Enabled</option>
                          <option value="WAIT_FOR_ELEMENT_DISABLED">Wait for Element Disabled</option>
                          <option value="WAIT_FOR_ELEMENT_STABLE">Wait for Element Stable</option>
                          <option value="WAIT_FOR_TEXT">Wait for Text</option>
                          <option value="WAIT_FOR_ATTRIBUTE">Wait for Attribute</option>
                          <option value="WAIT_FOR_URL">Wait for URL</option>
                          <option value="WAIT_FOR_PAGE_READINESS">Wait for Page Readiness</option>
                          <option value="WAIT_FOR_FUNCTION">Wait for Function (JS Predicate)</option>
                          <option value="WAIT_FOR_NETWORK_RESPONSE">Wait for Network Response</option>
                        </optgroup>
                        <optgroup label="Advanced Browser Capabilities">
                          <option value="MOCK_NETWORK_RESPONSE">Mock Network Response</option>
                          <option value="CLEAR_NETWORK_MOCKS">Clear Network Mocks</option>
                          <option value="GRANT_PERMISSIONS">Grant Permissions</option>
                          <option value="CLEAR_PERMISSIONS">Clear Permissions</option>
                          <option value="PAUSE_FOR_USER">Pause for User (Upload & Resume)</option>
                        </optgroup>
                      </select>
                      <p className="text-[10px] text-muted-foreground italic line-clamp-1">
                        {actionDef?.desc}
                      </p>
                    </div>

                    {/* Object Repository Selector (when required or optional) */}
                    {(actionDef?.requiresObject || step.action === 'PRESS_KEY' || step.action === 'SCROLL_PAGE' || step.action === 'HANDLE_DIALOG' || step.action === 'DOWNLOAD_FILE' || step.action === 'SWITCH_FRAME' || step.action === 'WAIT_FOR_NETWORK_RESPONSE') && (
                      <div className="md:col-span-4 space-y-1">
                        <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider flex items-center justify-between">
                          <span>Target Web Object {actionDef?.requiresObject ? '' : '(Optional Trigger / Container)'}</span>
                          {isOrphanObject && (
                            <span className="text-[10px] font-bold text-red-400 bg-red-500/10 px-1.5 py-0.2 rounded border border-red-500/20">
                              Missing in Repo
                            </span>
                          )}
                        </label>
                        <select
                          value={step.objectId || ''}
                          onChange={(e) => handleUpdateStep(idx, { objectId: e.target.value || undefined })}
                          className={`w-full px-3 py-1.5 bg-card border rounded-lg text-xs font-medium text-foreground focus:outline-none ${
                            isOrphanObject
                              ? 'border-red-500 focus:border-red-500'
                              : 'border-border focus:border-brand-500'
                          }`}
                        >
                          <option value="">
                            {isLoadingObjects
                              ? 'Loading objects...'
                              : (actionDef?.requiresObject ? '-- Select an Object --' : '-- No Target Object (Page / Viewport Level) --')}
                          </option>
                          {availableObjects.map((obj) => (
                            <option key={obj.id} value={obj.id}>
                              {obj.name} {obj.isIframeContainer ? '[Container]' : ''} {obj.category ? `[${obj.category}]` : ''}
                            </option>
                          ))}
                          {isOrphanObject && (
                            <option value={step.objectId} disabled>
                              ⚠️ Unresolved Object (ID: {step.objectId})
                            </option>
                          )}
                        </select>

                        {selectedObject && (
                          <div className="space-y-1">
                            <div className="flex items-center gap-1.5 text-[10px] text-muted-foreground font-mono line-clamp-1">
                              {selectedObject.isIframeContainer && (
                                <span className="px-1 rounded bg-purple-900/60 border border-purple-600 text-purple-300 font-bold">
                                  Container
                                </span>
                              )}
                              {selectedObject.targetScope === 'EXPLICIT_FRAME_ANCESTRY' && (
                                <span className="px-1 rounded bg-blue-900/60 border border-blue-600 text-blue-300 font-bold">
                                  In-Frame
                                </span>
                              )}
                              <span className="px-1 rounded bg-card border border-border text-brand-300">
                                {selectedObject.primaryStrategy}
                              </span>
                              <span className="truncate">{selectedObject.primaryValue}</span>
                            </div>
                            {selectedObject.isIframeContainer && step.action !== 'SWITCH_FRAME' && (
                              <p className="text-[10px] text-amber-400 bg-amber-500/10 px-1.5 py-0.5 rounded border border-amber-500/20 font-semibold">
                                ⚠️ Container objects cannot be interacted with directly. Target with SWITCH_FRAME instead.
                              </p>
                            )}
                          </div>
                        )}
                      </div>
                    )}

                    {/* Parameters Input */}
                    <div
                      className={
                        actionDef?.requiresObject ? 'md:col-span-4 space-y-1' : 'md:col-span-8 space-y-1'
                      }
                    >
                      {step.action === 'OPEN_URL' && (
                        <>
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider flex items-center gap-1">
                              <Globe className="w-3 h-3 text-muted-foreground" />
                              <span>Target URL</span>
                            </label>
                            <span className="text-[10px] text-purple-400 font-mono">Supports {'${var}'} or {'{var}'}</span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.url || ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, url: e.target.value },
                              })
                            }
                            placeholder="https://example.com/login or ${url}"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </>
                      )}

                      {step.action === 'SET_TEXT' && (
                        <div className="space-y-2">
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider flex items-center gap-1">
                              <Type className="w-3 h-3 text-muted-foreground" />
                              <span>Input Text</span>
                            </label>
                            <span className="text-[10px] text-purple-400 font-mono">Supports {'${var}'} or {'{var}'}</span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.text ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, text: e.target.value },
                              })
                            }
                            placeholder="e.g. test_user@example.com"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <div className="flex items-center gap-4 pt-0.5">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.append)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, append: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Append</span>
                            </label>
                            <div className="flex items-center gap-1.5 text-xs text-foreground/85">
                              <span>Delay:</span>
                              <input
                                type="number"
                                min="0"
                                step="10"
                                value={step.parameters?.typingDelayMs ?? 0}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      typingDelayMs: Math.max(0, parseInt(e.target.value, 10) || 0),
                                    },
                                  })
                                }
                                className="w-14 px-1.5 py-0.5 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                              />
                              <span className="text-muted-foreground text-[10px]">ms</span>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_OPTION' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Selection Strategy
                          </label>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">By Value:</span>
                              <input
                                type="text"
                                value={step.parameters?.optionValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, optionValue: e.target.value, optionValues: undefined },
                                  })
                                }
                                placeholder="e.g. US"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">By Label:</span>
                              <input
                                type="text"
                                value={step.parameters?.optionLabel ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, optionLabel: e.target.value, optionLabels: undefined },
                                  })
                                }
                                placeholder="e.g. United States"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">By Index (0-based):</span>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.optionIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionIndex: e.target.value === '' ? undefined : parseInt(e.target.value, 10),
                                    },
                                  })
                                }
                                placeholder="e.g. 1"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Multi-select Values (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.optionValues) ? step.parameters.optionValues.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionValues: arr.length > 0 ? arr : undefined,
                                      optionValue: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. java, python"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_CUSTOM_OPTION' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Trigger Object <span className="text-red-400">*</span>
                            </label>
                            <select
                              value={step.parameters?.triggerObjectId || ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, triggerObjectId: e.target.value },
                                })
                              }
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                            >
                              <option value="">-- Select Dropdown Trigger --</option>
                              {availableObjects.map((obj) => (
                                <option key={obj.id} value={obj.id}>
                                  {obj.name}
                                </option>
                              ))}
                            </select>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Option Object (Preferred):</span>
                              <select
                                value={step.parameters?.optionObjectId || ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionObjectId: e.target.value,
                                      optionText: undefined,
                                    },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="">-- None / Use Text --</option>
                                {availableObjects.map((obj) => (
                                  <option key={obj.id} value={obj.id}>
                                    {obj.name}
                                  </option>
                                ))}
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Option Text (Accessible):</span>
                              <input
                                type="text"
                                value={step.parameters?.optionText ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionText: e.target.value,
                                      optionObjectId: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. India"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Search Query (Optional):</span>
                              <input
                                type="text"
                                value={step.parameters?.searchQuery ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, searchQuery: e.target.value },
                                  })
                                }
                                placeholder="e.g. Ind"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Portal Root (Optional):</span>
                              <input
                                type="text"
                                value={step.parameters?.portalRoot ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, portalRoot: e.target.value },
                                  })
                                }
                                placeholder="e.g. .MuiAutocomplete-popper"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.isMultiSelect)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, isMultiSelect: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Keep Menu Open (Multi-Select)</span>
                            </label>
                            <div className="flex items-center gap-1 text-xs text-foreground/85">
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <input
                                type="number"
                                min="500"
                                step="500"
                                value={step.parameters?.timeoutMs ?? 5000}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                  })
                                }
                                className="w-16 px-1.5 py-0.5 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                              />
                              <span className="text-muted-foreground text-[10px]">ms</span>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_CHECKED' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Desired State
                          </label>
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="radio"
                                name={`checked-${idx}`}
                                checked={step.parameters?.checked !== false}
                                onChange={() =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, checked: true },
                                  })
                                }
                                className="text-brand-500 bg-card border-border"
                              />
                              <span>Checked (True)</span>
                            </label>
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="radio"
                                name={`checked-${idx}`}
                                checked={step.parameters?.checked === false}
                                onChange={() =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, checked: false },
                                  })
                                }
                                className="text-brand-500 bg-card border-border"
                              />
                              <span>Unchecked (False)</span>
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_RANGE_VALUE' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Target Range Value
                          </label>
                          <input
                            type="number"
                            step="any"
                            value={step.parameters?.value ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, value: e.target.value },
                              })
                            }
                            placeholder="e.g. 50"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'SET_COLOR' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Hex Color (#rrggbb)
                          </label>
                          <div className="flex items-center gap-2">
                            <input
                              type="color"
                              value={step.parameters?.value?.startsWith('#') ? step.parameters.value : '#3b82f6'}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, value: e.target.value },
                                })
                              }
                              className="w-8 h-8 rounded border border-border bg-card cursor-pointer p-0.5"
                            />
                            <input
                              type="text"
                              value={step.parameters?.value ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, value: e.target.value },
                                })
                              }
                              placeholder="#3b82f6"
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_DATE_TIME' && (
                        <div className="space-y-1">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Date / Time ISO Value
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.value ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, value: e.target.value },
                              })
                            }
                            placeholder="YYYY-MM-DD or HH:mm or YYYY-MM-DDTHH:mm"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'UPLOAD_FILE' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            File Upload Configuration (Project-relative inside resources/)
                          </label>

                          {(step.parameters?.recordedFileName || step.parameters?.recordedFileNames) && !step.parameters?.filePath && (!step.parameters?.filePaths || step.parameters?.filePaths.length === 0) && !step.parameters?.clear && (
                            <div className="p-2 bg-amber-500/10 border border-amber-500/30 rounded text-[11px] text-amber-300">
                              <span className="font-semibold">Recorded local file:</span> {String(step.parameters?.recordedFileName || (step.parameters?.recordedFileNames as string[] || []).join(', '))} (Unassociated).
                              <br/>
                              Please place the resource file in the project's <code className="px-1 py-0.5 bg-card rounded text-amber-200">resources/</code> folder and specify its relative path below.
                            </div>
                          )}

                          <div className="flex items-center gap-4 text-xs text-foreground/85">
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={!step.parameters?.clear && !Array.isArray(step.parameters?.filePaths)}
                                onChange={() => {
                                  const { clear, filePaths, unassociated, ...rest } = step.parameters || {};
                                  const fp = step.parameters?.filePath || '';
                                  const newParams: Record<string, any> = { ...rest, filePath: fp };
                                  if (fp.trim()) {
                                    clearStepWarning(idx + 1);
                                  } else if (step.parameters?.recordedFileName) {
                                    newParams.unassociated = true;
                                  }
                                  handleUpdateStep(idx, { parameters: newParams });
                                }}
                                className="accent-brand-500"
                              />
                              Single File
                            </label>
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={!step.parameters?.clear && Array.isArray(step.parameters?.filePaths)}
                                onChange={() => {
                                  const { clear, filePath, unassociated, ...rest } = step.parameters || {};
                                  const initialPaths = filePath ? [filePath] : [];
                                  const newParams: Record<string, any> = { ...rest, filePaths: initialPaths };
                                  if (initialPaths.length > 0) {
                                    clearStepWarning(idx + 1);
                                  } else if (step.parameters?.recordedFileName || step.parameters?.recordedFileNames) {
                                    newParams.unassociated = true;
                                  }
                                  handleUpdateStep(idx, { parameters: newParams });
                                }}
                                className="accent-brand-500"
                              />
                              Multiple Files
                            </label>
                            <label className="flex items-center gap-1.5 cursor-pointer">
                              <input
                                type="radio"
                                name={`upload-mode-${step.id}`}
                                checked={Boolean(step.parameters?.clear)}
                                onChange={() => {
                                  const { filePath, filePaths, unassociated, ...rest } = step.parameters || {};
                                  handleUpdateStep(idx, {
                                    parameters: { ...rest, clear: true },
                                  });
                                  clearStepWarning(idx + 1);
                                }}
                                className="accent-brand-500"
                              />
                              Clear Selection
                            </label>
                          </div>

                          {!step.parameters?.clear && !Array.isArray(step.parameters?.filePaths) && (
                            <div className="space-y-1.5">
                              <div className="flex items-center justify-between">
                                <span className="text-[10px] text-muted-foreground">File Path (relative to resources/):</span>
                                <label className="flex items-center gap-1 text-[10px] text-brand-400 hover:text-brand-300 cursor-pointer">
                                  <Upload className="w-3 h-3" />
                                  <span>{isUploadingResource ? 'Uploading...' : '+ Upload New File'}</span>
                                  <input
                                    type="file"
                                    className="hidden"
                                    onChange={(e) => handleQuickResourceUpload(e, idx, false)}
                                  />
                                </label>
                              </div>

                              {projectResources.length > 0 && (
                                <select
                                  value={step.parameters?.filePath || ''}
                                  onChange={(e) => {
                                    if (e.target.value !== '__custom__') {
                                      const newPath = e.target.value;
                                      const { unassociated, ...rest } = step.parameters || {};
                                      const newParams: Record<string, any> = { ...rest, filePath: newPath };
                                      if (newPath.trim()) {
                                        clearStepWarning(idx + 1);
                                      } else if (step.parameters?.recordedFileName) {
                                        newParams.unassociated = true;
                                      }
                                      handleUpdateStep(idx, { parameters: newParams });
                                    }
                                  }}
                                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                                >
                                  <option value="">-- Choose from Project Resources ({projectResources.length} files) --</option>
                                  {projectResources.map((res) => (
                                    <option key={res.relativePath} value={res.relativePath}>
                                      {res.relativePath} ({res.size < 1024 * 1024 ? `${(res.size / 1024).toFixed(1)} KB` : `${(res.size / (1024 * 1024)).toFixed(2)} MB`})
                                    </option>
                                  ))}
                                  <option value="__custom__">-- Or enter custom path / variable below --</option>
                                </select>
                              )}

                              <input
                                type="text"
                                value={step.parameters?.filePath ?? ''}
                                onChange={(e) => {
                                  const newPath = e.target.value;
                                  const { unassociated, ...rest } = step.parameters || {};
                                  const newParams: Record<string, any> = { ...rest, filePath: newPath };
                                  if (newPath.trim()) {
                                    clearStepWarning(idx + 1);
                                  } else if (step.parameters?.recordedFileName) {
                                    newParams.unassociated = true;
                                  }
                                  handleUpdateStep(idx, { parameters: newParams });
                                }}
                                placeholder="documents/sample.pdf or ${filePath}"
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          {!step.parameters?.clear && Array.isArray(step.parameters?.filePaths) && (
                            <div className="space-y-1.5">
                              <div className="flex items-center justify-between">
                                <span className="text-[10px] text-muted-foreground">File Paths (one per line or comma-separated):</span>
                                <label className="flex items-center gap-1 text-[10px] text-brand-400 hover:text-brand-300 cursor-pointer">
                                  <Upload className="w-3 h-3" />
                                  <span>{isUploadingResource ? 'Uploading...' : '+ Upload New File'}</span>
                                  <input
                                    type="file"
                                    className="hidden"
                                    onChange={(e) => handleQuickResourceUpload(e, idx, true)}
                                  />
                                </label>
                              </div>

                              {projectResources.length > 0 && (
                                <select
                                  value=""
                                  onChange={(e) => {
                                    const val = e.target.value;
                                    if (val && val !== '__custom__') {
                                      const currentPaths = Array.isArray(step.parameters?.filePaths) ? [...step.parameters.filePaths] : [];
                                      if (!currentPaths.includes(val)) {
                                        currentPaths.push(val);
                                        const { unassociated, ...rest } = step.parameters || {};
                                        handleUpdateStep(idx, {
                                          parameters: { ...rest, filePaths: currentPaths },
                                        });
                                        clearStepWarning(idx + 1);
                                      }
                                    }
                                  }}
                                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                                >
                                  <option value="">+ Add file from Project Resources...</option>
                                  {projectResources.map((res) => (
                                    <option key={res.relativePath} value={res.relativePath}>
                                      {res.relativePath} ({res.size < 1024 * 1024 ? `${(res.size / 1024).toFixed(1)} KB` : `${(res.size / (1024 * 1024)).toFixed(2)} MB`})
                                    </option>
                                  ))}
                                </select>
                              )}

                              <textarea
                                rows={2}
                                value={(step.parameters?.filePaths || []).join('\n')}
                                onChange={(e) => {
                                  const lines = e.target.value.split(/[\n,]/).map(s => s.trim()).filter(Boolean);
                                  const { unassociated, ...rest } = step.parameters || {};
                                  const newParams: Record<string, any> = { ...rest, filePaths: lines };
                                  if (lines.length > 0) {
                                    clearStepWarning(idx + 1);
                                  } else if (step.parameters?.recordedFileName || step.parameters?.recordedFileNames) {
                                    newParams.unassociated = true;
                                  }
                                  handleUpdateStep(idx, { parameters: newParams });
                                }}
                                placeholder="documents/file1.pdf&#10;documents/file2.pdf"
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          {Boolean(step.parameters?.clear) && (
                            <p className="text-xs text-amber-400 bg-amber-950/30 border border-amber-900/50 rounded p-2">
                              This step will clear any currently selected files on the target &lt;input type="file"&gt;.
                            </p>
                          )}
                        </div>
                      )}

                      {step.action === 'SELECT_COMBOBOX_OPTION' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Selection Mode
                              </label>
                              <select
                                value={step.parameters?.selectionMode || 'SINGLE'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, selectionMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="SINGLE">Single Selection</option>
                                <option value="MULTI">Multi-Selection (Tokens)</option>
                                <option value="CLEAR_ALL">Clear All Selections</option>
                                <option value="SELECT_ALL">Select All Options</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Search Query (Pre-filter)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.searchQuery ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, searchQuery: e.target.value },
                                  })
                                }
                                placeholder="e.g. Calif"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          {(step.parameters?.selectionMode === 'SINGLE' || !step.parameters?.selectionMode) && (
                            <div className="grid grid-cols-3 gap-2">
                              <div>
                                <span className="text-[10px] text-muted-foreground">Option Text:</span>
                                <input
                                  type="text"
                                  value={step.parameters?.optionText ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, optionText: e.target.value },
                                    })
                                  }
                                  placeholder="e.g. California"
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div>
                                <span className="text-[10px] text-muted-foreground">Option Value:</span>
                                <input
                                  type="text"
                                  value={step.parameters?.optionValue ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, optionValue: e.target.value },
                                    })
                                  }
                                  placeholder="e.g. CA"
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div>
                                <span className="text-[10px] text-muted-foreground">Option Index (0-based):</span>
                                <input
                                  type="number"
                                  min="0"
                                  value={step.parameters?.optionIndex ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: {
                                        ...step.parameters,
                                        optionIndex: e.target.value === '' ? undefined : parseInt(e.target.value, 10),
                                      },
                                    })
                                  }
                                  placeholder="e.g. 0"
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                            </div>
                          )}

                          {step.parameters?.selectionMode === 'MULTI' && (
                            <div className="space-y-1">
                              <span className="text-[10px] text-muted-foreground">Option Values or Labels (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.optionValues) ? step.parameters.optionValues.join(', ') : (step.parameters?.optionText ?? '')}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      optionValues: arr.length > 0 ? arr : undefined,
                                      optionText: arr.length === 1 ? arr[0] : undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. React, Vue, Angular"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Portal Root Selector (Optional):</span>
                              <input
                                type="text"
                                value={step.parameters?.portalRoot ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, portalRoot: e.target.value },
                                  })
                                }
                                placeholder="e.g. .MuiAutocomplete-popper, [role='listbox']"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div className="flex items-center gap-1 text-xs text-foreground/85 pt-3">
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <input
                                type="number"
                                min="500"
                                step="500"
                                value={step.parameters?.timeoutMs ?? 5000}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                  })
                                }
                                className="w-20 px-1.5 py-0.5 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                              />
                              <span className="text-muted-foreground text-[10px]">ms</span>
                            </div>
                          </div>

                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.exactMatch)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, exactMatch: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Exact Match</span>
                            </label>

                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={step.parameters?.closeAfterSelect !== false}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, closeAfterSelect: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Close After Select</span>
                            </label>

                            {step.parameters?.selectionMode === 'MULTI' && (
                              <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                                <input
                                  type="checkbox"
                                  checked={Boolean(step.parameters?.preserveExisting)}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, preserveExisting: e.target.checked },
                                    })
                                  }
                                  className="rounded border-border bg-card text-brand-500 focus:ring-0"
                                />
                                <span>Preserve Existing Selections</span>
                              </label>
                            )}
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_SLIDER_VALUE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Target Value <span className="text-red-400">*</span>
                              </label>
                              <input
                                type="number"
                                step="any"
                                value={step.parameters?.value ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, value: e.target.value === '' ? '' : parseFloat(e.target.value) },
                                  })
                                }
                                placeholder="e.g. 50"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Handle Target
                              </label>
                              <select
                                value={step.parameters?.handle || 'PRIMARY'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, handle: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="PRIMARY">PRIMARY (Default Single Handle)</option>
                                <option value="START">START (Range Minimum / Start)</option>
                                <option value="END">END (Range Maximum / End)</option>
                              </select>
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Interaction Mode:</span>
                              <select
                                value={step.parameters?.interactionMode || 'AUTO'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, interactionMode: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="AUTO">AUTO (Drag + Nudge Refinement)</option>
                                <option value="DRAG">DRAG (Pointer Drag Only)</option>
                                <option value="KEYBOARD">KEYBOARD (Arrow Keys Only)</option>
                                <option value="VALUE_PROPERTY">VALUE_PROPERTY (DOM Input)</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Tolerance:</span>
                              <input
                                type="number"
                                step="any"
                                min="0"
                                value={step.parameters?.tolerance ?? 0.001}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      tolerance: e.target.value === '' ? undefined : parseFloat(e.target.value),
                                    },
                                  })
                                }
                                placeholder="0.001"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>

                          <div className="pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.relative)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, relative: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Relative Delta Adjustment (offset from current value)</span>
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SET_CONTENTEDITABLE_TEXT' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Text Insertion Mode
                              </label>
                              <select
                                value={step.parameters?.mode || 'REPLACE'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, mode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="REPLACE">REPLACE (Overwrite entire content)</option>
                                <option value="APPEND">APPEND (Add at end)</option>
                                <option value="PREPEND">PREPEND (Add at beginning)</option>
                                <option value="CLEAR">CLEAR (Empty editor)</option>
                                <option value="INSERT_HTML">INSERT_HTML (Insert sanitized markup)</option>
                              </select>
                            </div>
                            <div className="grid grid-cols-2 gap-2">
                              <div>
                                <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                  Typing Delay (ms)
                                </label>
                                <input
                                  type="number"
                                  min="0"
                                  max="1000"
                                  value={step.parameters?.typingDelayMs ?? 0}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, typingDelayMs: parseInt(e.target.value, 10) || 0 },
                                    })
                                  }
                                  placeholder="0"
                                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div>
                                <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                  Timeout (ms)
                                </label>
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                            </div>
                          </div>

                          {step.parameters?.mode !== 'CLEAR' && step.parameters?.mode !== 'INSERT_HTML' && (
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Text to Enter
                              </label>
                              <textarea
                                rows={2}
                                value={step.parameters?.text ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, text: e.target.value },
                                  })
                                }
                                placeholder="Enter contenteditable text (supports ${var} interpolation)..."
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          {step.parameters?.mode === 'INSERT_HTML' && (
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                HTML Markup (Sanitized Whitelist)
                              </label>
                              <textarea
                                rows={3}
                                value={step.parameters?.html ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, html: e.target.value },
                                  })
                                }
                                placeholder="e.g. <p><strong>Important:</strong> item list</p>"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground font-mono placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.clearBefore)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, clearBefore: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Clear Before Typing</span>
                            </label>
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.pressEnterAfter)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, pressEnterAfter: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Press Enter After</span>
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'FORMAT_RICH_TEXT' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Formatting Command <span className="text-red-400">*</span>
                              </label>
                              <select
                                value={step.parameters?.command || 'BOLD'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, command: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="BOLD">BOLD (Control+B / Toolbar / API)</option>
                                <option value="ITALIC">ITALIC (Control+I / Toolbar / API)</option>
                                <option value="UNDERLINE">UNDERLINE (Control+U / Toolbar / API)</option>
                                <option value="STRIKETHROUGH">STRIKETHROUGH</option>
                                <option value="ORDERED_LIST">ORDERED_LIST (Numbered List)</option>
                                <option value="UNORDERED_LIST">UNORDERED_LIST (Bullet List)</option>
                                <option value="CLEAR_FORMAT">CLEAR_FORMAT (Remove Formatting)</option>
                                <option value="LINK">LINK (Insert Hyperlink)</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1 pt-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>

                          {step.parameters?.command === 'LINK' && (
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Target Link URL <span className="text-red-400">*</span>
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.linkUrl ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, linkUrl: e.target.value },
                                  })
                                }
                                placeholder="https://example.com"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}

                          <div className="pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                              <input
                                type="checkbox"
                                checked={step.parameters?.selectAll !== false}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, selectAll: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500 focus:ring-0"
                              />
                              <span>Select Entire Editor (apply formatting to all contents)</span>
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_CALENDAR_DATE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Target Date (YYYY-MM-DD) <span className="text-red-400">*</span>
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.date ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, date: e.target.value },
                                  })
                                }
                                placeholder="YYYY-MM-DD"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Range End Date (Optional)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.endDate ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, endDate: e.target.value || undefined },
                                  })
                                }
                                placeholder="YYYY-MM-DD"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Interaction Mode:</span>
                              <select
                                value={step.parameters?.interactionMode || 'AUTO'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, interactionMode: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="AUTO">AUTO (Native or Calendar Popover)</option>
                                <option value="CALENDAR_ONLY">CALENDAR_ONLY (Popover Traversal Only)</option>
                                <option value="DIRECT_ONLY">DIRECT_ONLY (Direct Value Set)</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Format Pattern:</span>
                              <input
                                type="text"
                                value={step.parameters?.format ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, format: e.target.value || undefined },
                                  })
                                }
                                placeholder="YYYY-MM-DD"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'INTERACT_TABLE_CELL' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-4 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Operation:</span>
                              <select
                                value={step.parameters?.operation || 'CLICK'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, operation: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="CLICK">CLICK</option>
                                <option value="DOUBLE_CLICK">DOUBLE_CLICK</option>
                                <option value="RIGHT_CLICK">RIGHT_CLICK</option>
                                <option value="HOVER">HOVER</option>
                                <option value="SET_VALUE">SET_VALUE</option>
                                <option value="CLEAR">CLEAR</option>
                                <option value="VERIFY_VALUE">VERIFY_VALUE</option>
                                <option value="SELECT_ROW">SELECT_ROW</option>
                                <option value="READ">READ</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Column Header:</span>
                              <input
                                type="text"
                                value={step.parameters?.columnHeader ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, columnHeader: e.target.value },
                                  })
                                }
                                placeholder="Status, User, etc."
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Column Index:</span>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.columnIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, columnIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined },
                                  })
                                }
                                placeholder="0, 1, 2..."
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>

                          <div className="grid grid-cols-4 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Row Index (0-based):</span>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.rowIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, rowIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined },
                                  })
                                }
                                placeholder="0, 1, 2..."
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Or Row Key:</span>
                              <input
                                type="text"
                                value={step.parameters?.rowKey ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, rowKey: e.target.value || undefined },
                                  })
                                }
                                placeholder="row-42, key_10..."
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Or Match Column:</span>
                              <input
                                type="text"
                                value={step.parameters?.rowMatchColumn ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, rowMatchColumn: e.target.value || undefined },
                                  })
                                }
                                placeholder="Email, ID, etc."
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Match Value:</span>
                              <input
                                type="text"
                                value={step.parameters?.rowMatchValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, rowMatchValue: e.target.value || undefined },
                                  })
                                }
                                placeholder="user@example.com"
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          {(step.parameters?.operation === 'SET_VALUE' || step.parameters?.operation === 'VERIFY_VALUE') && (
                            <div className="grid grid-cols-2 gap-2">
                              <div>
                                <span className="text-[10px] text-muted-foreground">Cell Value / Expected:</span>
                                <input
                                  type="text"
                                  value={step.parameters?.cellValue ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, cellValue: e.target.value },
                                    })
                                  }
                                  placeholder="New cell value"
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div>
                                <span className="text-[10px] text-muted-foreground">Commit Mode:</span>
                                <select
                                  value={step.parameters?.commitMode || 'AUTO'}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, commitMode: e.target.value },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                                >
                                  <option value="AUTO">AUTO (Enter & Blur)</option>
                                  <option value="ENTER">ENTER</option>
                                  <option value="TAB">TAB</option>
                                  <option value="BLUR">BLUR</option>
                                  <option value="CLICK_OUTSIDE">CLICK_OUTSIDE</option>
                                  <option value="SUBMIT">SUBMIT</option>
                                  <option value="ESCAPE">ESCAPE</option>
                                  <option value="CANCEL">CANCEL</option>
                                  <option value="NONE">NONE</option>
                                </select>
                              </div>
                            </div>
                          )}
                        </div>
                      )}

                      {step.action === 'EXPAND_TREE_NODE' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Node Path (Hierarchy) <span className="text-red-400">*</span>
                            </label>
                            <input
                              type="text"
                              value={
                                Array.isArray(step.parameters?.nodePath)
                                  ? step.parameters.nodePath.join(' > ')
                                  : (step.parameters?.nodePath ?? '')
                              }
                              onChange={(e) => {
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, nodePath: e.target.value },
                                });
                              }}
                              onBlur={(e) => {
                                const val = e.target.value.trim();
                                if (val) {
                                  const parts = val.includes(' > ') ? val.split(' > ') : (val.includes('/') ? val.split('/') : (val.includes('>') ? val.split('>') : [val]));
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, nodePath: parts.map((s: string) => s.trim()).filter(Boolean) },
                                  });
                                }
                              }}
                              placeholder="Applications > Administration > Users"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono"
                            />
                            <span className="text-[10px] text-muted-foreground">Separate path levels with &gt; or /</span>
                          </div>

                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Desired State:</span>
                              <select
                                value={step.parameters?.desiredState || (step.parameters?.collapsed ? 'COLLAPSE' : 'EXPAND')}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, desiredState: e.target.value, collapsed: e.target.value === 'COLLAPSE' },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EXPAND">EXPAND (Ensure Expanded)</option>
                                <option value="COLLAPSE">COLLAPSE (Ensure Collapsed)</option>
                                <option value="TOGGLE">TOGGLE</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Lazy Load Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.lazyLoadTimeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, lazyLoadTimeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_TREE_NODE' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Node Path to Target Leaf <span className="text-red-400">*</span>
                            </label>
                            <input
                              type="text"
                              value={
                                Array.isArray(step.parameters?.nodePath)
                                  ? step.parameters.nodePath.join(' > ')
                                  : (step.parameters?.nodePath ?? '')
                              }
                              onChange={(e) => {
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, nodePath: e.target.value },
                                });
                              }}
                              onBlur={(e) => {
                                const val = e.target.value.trim();
                                if (val) {
                                  const parts = val.includes(' > ') ? val.split(' > ') : (val.includes('/') ? val.split('/') : (val.includes('>') ? val.split('>') : [val]));
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, nodePath: parts.map((s: string) => s.trim()).filter(Boolean) },
                                  });
                                }
                              }}
                              placeholder="Applications > Administration > User.txt"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500 font-mono"
                            />
                            <span className="text-[10px] text-muted-foreground">Separate path levels with &gt; or /</span>
                          </div>

                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Selection Mode:</span>
                              <select
                                value={step.parameters?.selectionMode || 'SELECT'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, selectionMode: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="SELECT">SELECT (Single Selection)</option>
                                <option value="SINGLE">SINGLE</option>
                                <option value="MULTI">MULTI</option>
                                <option value="DESELECT">DESELECT</option>
                                <option value="TOGGLE">TOGGLE</option>
                                <option value="CHECK">CHECK (Checkbox)</option>
                                <option value="UNCHECK">UNCHECK (Checkbox)</option>
                                <option value="DOUBLE_CLICK">DOUBLE_CLICK</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SCROLL_TO_VIRTUAL_ITEM' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Target Item Text
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.targetText ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, targetText: e.target.value || undefined, targetSelector: undefined, itemKey: undefined },
                                  })
                                }
                                placeholder="Item #50"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Or Target Selector
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.targetSelector ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, targetSelector: e.target.value || undefined, targetText: undefined, itemKey: undefined },
                                  })
                                }
                                placeholder="[data-testid='row-50']"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Or Item Key
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.itemKey ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, itemKey: e.target.value || undefined, targetText: undefined, targetSelector: undefined },
                                  })
                                }
                                placeholder="item-50"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          <div className="grid grid-cols-5 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Direction:</span>
                              <select
                                value={step.parameters?.direction || 'DOWN'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, direction: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="DOWN">DOWN</option>
                                <option value="UP">UP</option>
                                <option value="RIGHT">RIGHT</option>
                                <option value="LEFT">LEFT</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Scroll Delta (px):</span>
                              <input
                                type="number"
                                min="50"
                                step="50"
                                value={step.parameters?.scrollDelta ?? 400}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, scrollDelta: parseInt(e.target.value, 10) || 400 },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Max Iterations:</span>
                              <input
                                type="number"
                                min="1"
                                max="100"
                                value={step.parameters?.maxScrollIterations ?? 25}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, maxScrollIterations: parseInt(e.target.value, 10) || 25 },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Alignment:</span>
                              <select
                                value={step.parameters?.alignment || 'NEAREST'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, alignment: e.target.value },
                                  })
                                }
                                className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="NEAREST">NEAREST</option>
                                <option value="START">START</option>
                                <option value="CENTER">CENTER</option>
                                <option value="END">END</option>
                              </select>
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Timeout:</span>
                              <div className="flex items-center gap-1">
                                <input
                                  type="number"
                                  min="500"
                                  step="500"
                                  value={step.parameters?.timeoutMs ?? 5000}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, timeoutMs: parseInt(e.target.value, 10) || 5000 },
                                    })
                                  }
                                  className="w-full px-2 py-1 bg-card border border-border rounded text-xs text-foreground text-center focus:outline-none focus:border-brand-500"
                                />
                                <span className="text-muted-foreground text-[10px]">ms</span>
                              </div>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_SELECTED_OPTION' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Expected Selection (Choose Single or Multi)
                          </label>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Single Value:</span>
                              <input
                                type="text"
                                value={step.parameters?.expectedValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedValue: e.target.value || undefined,
                                      expectedLabel: undefined,
                                      expectedValues: undefined,
                                      expectedLabels: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. US"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Single Label:</span>
                              <input
                                type="text"
                                value={step.parameters?.expectedLabel ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedLabel: e.target.value || undefined,
                                      expectedValue: undefined,
                                      expectedValues: undefined,
                                      expectedLabels: undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. United States"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <span className="text-[10px] text-muted-foreground">Multi Values (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.expectedValues) ? step.parameters.expectedValues.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedValues: arr,
                                      expectedValue: undefined,
                                      expectedLabel: undefined,
                                      expectedLabels: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. java, python"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <span className="text-[10px] text-muted-foreground">Multi Labels (comma-separated):</span>
                              <input
                                type="text"
                                value={Array.isArray(step.parameters?.expectedLabels) ? step.parameters.expectedLabels.join(', ') : ''}
                                onChange={(e) => {
                                  const raw = e.target.value;
                                  const arr = raw.split(',').map((s: string) => s.trim()).filter((s: string) => s.length > 0);
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedLabels: arr,
                                      expectedValue: undefined,
                                      expectedLabel: undefined,
                                      expectedValues: undefined,
                                    },
                                  });
                                }}
                                placeholder="e.g. Java, Python"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer pt-1">
                            <input
                              type="checkbox"
                              checked={Boolean(step.parameters?.matchExactOrder)}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, matchExactOrder: e.target.checked },
                                })
                              }
                              className="rounded border-border bg-card text-brand-500 focus:ring-0"
                            />
                            <span>Match Exact Order (for multi-select)</span>
                          </label>
                        </div>
                      )}

                      {step.action === 'PRESS_KEY' && (
                        <div className="space-y-1">
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                              Key or Modifier Shortcut <span className="text-red-400">*</span>
                            </label>
                            <span className="text-[10px] text-muted-foreground">
                              e.g. Enter, Tab, Escape, Control+A, Shift+Tab
                            </span>
                          </div>
                          <input
                            type="text"
                            value={step.parameters?.key ?? 'Enter'}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, key: e.target.value },
                              })
                            }
                            placeholder="Enter, Tab, Control+A, Shift+Tab, ArrowDown, F1-F12"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'DRAG_TO' && (
                        <div className="space-y-3">
                          <div className="space-y-1">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                              Destination Object (Drop Target) <span className="text-red-400">*</span>
                            </label>
                            <select
                              value={step.parameters?.destinationObjectId ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, destinationObjectId: e.target.value },
                                })
                              }
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
                            >
                              <option value="">-- Select Destination Object --</option>
                              {availableObjects.map((obj) => (
                                <option key={obj.id} value={obj.id}>
                                  {obj.name} ({obj.id})
                                </option>
                              ))}
                            </select>
                          </div>
                          <div className="flex items-center gap-2">
                            <input
                              type="checkbox"
                              id={`force-drag-${idx}`}
                              checked={Boolean(step.parameters?.force)}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, force: e.target.checked },
                                })
                              }
                              className="rounded border-border bg-card text-brand-500 focus:ring-0"
                            />
                            <label htmlFor={`force-drag-${idx}`} className="text-xs text-foreground/85">
                              Force Drag (bypass hit-testing)
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'SCROLL_PAGE' && (
                        <div className="space-y-3">
                          <div className="grid grid-cols-2 gap-2">
                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                Direction
                              </label>
                              <select
                                value={step.parameters?.direction ?? 'DOWN'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, direction: e.target.value },
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="DOWN">Down (Default)</option>
                                <option value="UP">Up</option>
                                <option value="RIGHT">Right</option>
                                <option value="LEFT">Left</option>
                              </select>
                            </div>
                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                Distance (Pixels)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.amount ?? 500}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      amount: parseInt(e.target.value) || 0,
                                    },
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_TEXT' && (
                        <div className="space-y-3">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Expected Text
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedText ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedText: e.target.value },
                                })
                              }
                              placeholder="e.g. Welcome"
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">CONTAINS (Substring)</option>
                                <option value="EQUALS">EQUALS (Exact)</option>
                                <option value="NOT_CONTAINS">NOT_CONTAINS</option>
                                <option value="MATCHES_REGEX">MATCHES_REGEX</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Text Source
                              </label>
                              <select
                                value={step.parameters?.textSource ?? 'INNER_TEXT'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, textSource: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="INNER_TEXT">INNER_TEXT (Visible Text)</option>
                                <option value="TEXT_CONTENT">TEXT_CONTENT (DOM Text)</option>
                              </select>
                            </div>
                          </div>
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                              <input
                                type="checkbox"
                                checked={!!step.parameters?.ignoreCase}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, ignoreCase: e.target.checked },
                                  })
                                }
                                className="rounded bg-card border-border text-brand-500 focus:ring-0"
                              />
                              Ignore Case
                            </label>
                            <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                              <input
                                type="checkbox"
                                checked={step.parameters?.trimWhitespace ?? true}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, trimWhitespace: e.target.checked },
                                  })
                                }
                                className="rounded bg-card border-border text-brand-500 focus:ring-0"
                              />
                              Trim Whitespace
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_ATTRIBUTE' && (
                        <div className="space-y-3">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Attribute Name
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.attributeName ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, attributeName: e.target.value },
                                  })
                                }
                                placeholder="e.g. href, data-id, class"
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">EQUALS</option>
                                <option value="CONTAINS">CONTAINS</option>
                                <option value="NOT_CONTAINS">NOT_CONTAINS</option>
                                <option value="EXISTS">EXISTS</option>
                                <option value="ABSENT">ABSENT</option>
                                <option value="MATCHES_REGEX">MATCHES_REGEX</option>
                              </select>
                            </div>
                          </div>
                          {step.parameters?.comparisonMode !== 'EXISTS' && step.parameters?.comparisonMode !== 'ABSENT' && (
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Attribute Value
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedValue: e.target.value },
                                  })
                                }
                                placeholder="e.g. /home, active"
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          )}
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                              <input
                                type="checkbox"
                                checked={!!step.parameters?.ignoreCase}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, ignoreCase: e.target.checked },
                                  })
                                }
                                className="rounded bg-card border-border text-brand-500 focus:ring-0"
                              />
                              Ignore Case
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_INPUT_VALUE' && (
                        <div className="space-y-3">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Expected Value
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedValue ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedValue: e.target.value },
                                })
                              }
                              placeholder="e.g. test@example.com"
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">EQUALS</option>
                                <option value="CONTAINS">CONTAINS</option>
                                <option value="NOT_CONTAINS">NOT_CONTAINS</option>
                                <option value="MATCHES_REGEX">MATCHES_REGEX</option>
                              </select>
                            </div>
                            <div className="flex items-center gap-4 pt-5">
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={!!step.parameters?.ignoreCase}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, ignoreCase: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Ignore Case
                              </label>
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={step.parameters?.trimWhitespace ?? true}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, trimWhitespace: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Trim Whitespace
                              </label>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_ELEMENT_COUNT' && (
                        <div className="space-y-3">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Count (&gt;= 0)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.expectedCount ?? 1}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedCount: Math.max(0, parseInt(e.target.value) || 0) },
                                  })
                                }
                                className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">EQUALS (==)</option>
                                <option value="GREATER_THAN">GREATER_THAN (&gt;)</option>
                                <option value="LESS_THAN">LESS_THAN (&lt;)</option>
                                <option value="AT_LEAST">AT_LEAST (&gt;=)</option>
                                <option value="AT_MOST">AT_MOST (&lt;=)</option>
                              </select>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_PAGE_TITLE' && (
                        <div className="space-y-3">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Expected Page Title
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedTitle ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedTitle: e.target.value },
                                })
                              }
                              placeholder="e.g. OpenAutomate Dashboard"
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">EQUALS</option>
                                <option value="CONTAINS">CONTAINS</option>
                                <option value="NOT_CONTAINS">NOT_CONTAINS</option>
                                <option value="MATCHES_REGEX">MATCHES_REGEX</option>
                              </select>
                            </div>
                            <div className="flex items-center gap-4 pt-5">
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={!!step.parameters?.ignoreCase}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, ignoreCase: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Ignore Case
                              </label>
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={step.parameters?.trimWhitespace ?? true}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, trimWhitespace: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Trim Whitespace
                              </label>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'VERIFY_URL' && (
                        <div className="space-y-3">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Expected URL
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedUrl ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedUrl: e.target.value },
                                })
                              }
                              placeholder="e.g. https://example.com/dashboard"
                              className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Comparison Mode
                              </label>
                              <select
                                value={step.parameters?.comparisonMode ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, comparisonMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">EQUALS</option>
                                <option value="CONTAINS">CONTAINS</option>
                                <option value="NOT_CONTAINS">NOT_CONTAINS</option>
                                <option value="MATCHES_REGEX">MATCHES_REGEX</option>
                              </select>
                            </div>
                            <div className="flex items-center gap-4 pt-5">
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={!!step.parameters?.ignoreCase}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, ignoreCase: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Ignore Case
                              </label>
                              <label className="flex items-center gap-2 cursor-pointer text-xs text-foreground/85">
                                <input
                                  type="checkbox"
                                  checked={step.parameters?.normalize ?? true}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, normalize: e.target.checked },
                                    })
                                  }
                                  className="rounded bg-card border-border text-brand-500 focus:ring-0"
                                />
                                Normalize URL
                              </label>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'HANDLE_DIALOG' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Operation
                              </label>
                              <select
                                value={step.parameters?.operation ?? 'ACCEPT'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, operation: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="ACCEPT">Accept (OK / Yes)</option>
                                <option value="DISMISS">Dismiss (Cancel / No)</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Dialog Type (Expected)
                              </label>
                              <select
                                value={step.parameters?.dialogType ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, dialogType: e.target.value || undefined },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="">Any Dialog Type</option>
                                <option value="ALERT">Alert</option>
                                <option value="CONFIRM">Confirm</option>
                                <option value="PROMPT">Prompt</option>
                                <option value="BEFOREUNLOAD">BeforeUnload</option>
                              </select>
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2">
                            <div className="col-span-2">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Message (Optional)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedMessage ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedMessage: e.target.value || undefined },
                                  })
                                }
                                placeholder="Expected message or regex..."
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Match Mode
                              </label>
                              <select
                                value={step.parameters?.messageMatchMode ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, messageMatchMode: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains</option>
                                <option value="EQUALS">Exact (Equals)</option>
                                <option value="REGEX">Regular Expression</option>
                              </select>
                            </div>
                          </div>

                          {(!step.parameters?.dialogType || step.parameters?.dialogType === 'PROMPT') && (
                            <div className="grid grid-cols-3 gap-2 items-center">
                              <div className="col-span-2">
                                <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                  Prompt Response Text
                                </label>
                                <input
                                  type={step.parameters?.isSensitive ? 'password' : 'text'}
                                  value={step.parameters?.promptText ?? ''}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, promptText: e.target.value },
                                    })
                                  }
                                  placeholder="Text to submit into prompt..."
                                  className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                                />
                              </div>
                              <div className="pt-4">
                                <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                                  <input
                                    type="checkbox"
                                    checked={Boolean(step.parameters?.isSensitive)}
                                    onChange={(e) =>
                                      handleUpdateStep(idx, {
                                        parameters: { ...step.parameters, isSensitive: e.target.checked },
                                      })
                                    }
                                    className="rounded border-border bg-card text-brand-500 focus:ring-0"
                                  />
                                  <span>Mask in Logs</span>
                                </label>
                              </div>
                            </div>
                          )}

                          <div className="text-[10px] text-muted-foreground italic">
                            {step.objectId
                              ? 'Atomic mode: clicks trigger object and handles the triggered dialog in a single step.'
                              : 'Pre-armed mode: arms expectation for step N+1 before navigation or asynchronous triggers.'}
                          </div>
                        </div>
                      )}

                      {step.action === 'SELECT_FILE_CHOOSER' && (
                        <div className="space-y-2">
                          <div className="flex items-center justify-between">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                              Project Resource File Path(s)
                            </label>
                            <label className="flex items-center gap-1 text-[10px] text-brand-400 hover:text-brand-300 cursor-pointer">
                              <Upload className="w-3 h-3" />
                              <span>{isUploadingResource ? 'Uploading...' : '+ Upload New File'}</span>
                              <input
                                type="file"
                                className="hidden"
                                onChange={(e) => handleQuickResourceUpload(e, idx, false)}
                              />
                            </label>
                          </div>

                          {projectResources.length > 0 && (
                            <select
                              value={step.parameters?.filePath || ''}
                              onChange={(e) => {
                                const val = e.target.value;
                                if (val && val !== '__custom__') {
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, filePath: val, filePaths: undefined },
                                  });
                                }
                              }}
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded-lg text-xs text-foreground focus:outline-none focus:border-brand-500"
                            >
                              <option value="">-- Choose from Project Resources ({projectResources.length} files) --</option>
                              {projectResources.map((res) => (
                                <option key={res.relativePath} value={res.relativePath}>
                                  {res.relativePath} ({res.size < 1024 * 1024 ? `${(res.size / 1024).toFixed(1)} KB` : `${(res.size / (1024 * 1024)).toFixed(2)} MB`})
                                </option>
                              ))}
                              <option value="__custom__">-- Or enter custom path / variable below --</option>
                            </select>
                          )}

                          <input
                            type="text"
                            value={
                              Array.isArray(step.parameters?.filePaths)
                                ? step.parameters.filePaths.join(', ')
                                : step.parameters?.filePath ?? ''
                            }
                            onChange={(e) => {
                              const val = e.target.value;
                              if (val.includes(',')) {
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    filePaths: val.split(',').map((p) => p.trim()).filter(Boolean),
                                    filePath: undefined,
                                  },
                                });
                              } else {
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    filePath: val,
                                    filePaths: undefined,
                                  },
                                });
                              }
                            }}
                            placeholder="e.g. data/upload.csv or data/doc1.pdf, data/doc2.pdf"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <p className="text-[10px] text-muted-foreground italic">
                            Clicks the trigger object to intercept Playwright's FileChooser event and supplies staged files.
                          </p>
                        </div>
                      )}

                      {step.action === 'SWITCH_TAB' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Tab Index (0-based)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.tabIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      tabIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 1"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div className="col-span-2">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Window Title (Substring)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.title ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, title: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. Checkout Confirmation"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              URL Regex Pattern (Optional)
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.urlPattern ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, urlPattern: e.target.value || undefined },
                                })
                              }
                              placeholder="e.g. .*popup.*"
                              className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'CLOSE_TAB' && (
                        <div className="space-y-2">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            Tab ID (Optional)
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.tabId ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, tabId: e.target.value || undefined },
                              })
                            }
                            placeholder="Leave blank to close active tab"
                            className="w-full px-3 py-1.5 bg-card border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <p className="text-[10px] text-muted-foreground italic">
                            Closes the tab and deterministically reverts active context (to 'main' or oldest open secondary tab).
                          </p>
                        </div>
                      )}

                      {step.action === 'DOWNLOAD_FILE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Filename
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedFilename ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedFilename: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. report.pdf"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Extension
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedExtension ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedExtension: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. pdf, csv"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>

                          <div className="grid grid-cols-3 gap-2 items-center">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Min Size (Bytes)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.minSizeBytes ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      minSizeBytes: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="0"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Max Size (Bytes)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.maxSizeBytes ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      maxSizeBytes: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="No limit"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div className="pt-4">
                              <label className="flex items-center gap-1.5 text-xs text-foreground/85 cursor-pointer">
                                <input
                                  type="checkbox"
                                  checked={step.parameters?.verifyNotEmpty !== false}
                                  onChange={(e) =>
                                    handleUpdateStep(idx, {
                                      parameters: { ...step.parameters, verifyNotEmpty: e.target.checked },
                                    })
                                  }
                                  className="rounded border-border bg-card text-brand-500 focus:ring-0"
                                />
                                <span>Verify Non-Empty</span>
                              </label>
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'SWITCH_FRAME' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Frame Index (0-based)
                              </label>
                              <input
                                type="number"
                                min="0"
                                value={step.parameters?.frameIndex ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      frameIndex: e.target.value !== '' ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 0"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Frame Name / ID
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.frameName ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, frameName: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. payment-frame"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                URL Pattern (Regex)
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.urlPattern ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, urlPattern: e.target.value || undefined },
                                  })
                                }
                                placeholder="e.g. .*checkout.*"
                                className="w-full px-2.5 py-1 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <p className="text-[10px] text-muted-foreground italic">
                            Specify either a container Target Object above OR one of Frame Index, Frame Name, or URL Pattern. Criteria are mutually exclusive.
                          </p>
                        </div>
                      )}

                      {step.action === 'SWITCH_TO_PARENT_FRAME' && (
                        <div className="py-1">
                          <p className="text-[11px] text-muted-foreground italic">
                            Pops the active frame scope back to the immediate parent frame, or no-op if already at document root.
                          </p>
                        </div>
                      )}

                      {/* Phase 6: Synchronization & Waits */}
                      {(step.action === 'WAIT_FOR_ELEMENT_VISIBLE' ||
                        step.action === 'WAIT_FOR_ELEMENT_HIDDEN' ||
                        step.action === 'WAIT_FOR_ELEMENT_PRESENT' ||
                        step.action === 'WAIT_FOR_ELEMENT_ABSENT' ||
                        step.action === 'WAIT_FOR_ELEMENT_ENABLED' ||
                        step.action === 'WAIT_FOR_ELEMENT_DISABLED') && (
                        <div>
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                            Timeout (ms)
                          </label>
                          <input
                            type="number"
                            min="100"
                            step="500"
                            value={step.parameters?.timeoutMs ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: {
                                  ...step.parameters,
                                  timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                },
                              })
                            }
                            placeholder="10000"
                            className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_ELEMENT_STABLE' && (
                        <div className="grid grid-cols-2 gap-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Stability Window (ms)
                            </label>
                            <input
                              type="number"
                              min="50"
                              max="1000"
                              step="50"
                              value={step.parameters?.stabilityWindowMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    stabilityWindowMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="200"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Timeout (ms)
                            </label>
                            <input
                              type="number"
                              min="100"
                              step="500"
                              value={step.parameters?.timeoutMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="10000"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_TEXT' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Expected Text
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.expectedText ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, expectedText: e.target.value },
                                })
                              }
                              placeholder="e.g. Completed or Order #1234"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains (Substring)</option>
                                <option value="EQUALS">Equals (Exact)</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="flex items-center gap-4 pt-1">
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85">
                              <input
                                type="checkbox"
                                checked={Boolean(step.parameters?.caseSensitive)}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, caseSensitive: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500"
                              />
                              Case Sensitive
                            </label>
                            <label className="flex items-center gap-1.5 text-xs text-foreground/85">
                              <input
                                type="checkbox"
                                checked={step.parameters?.trimWhitespace !== false}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, trimWhitespace: e.target.checked },
                                  })
                                }
                                className="rounded border-border bg-card text-brand-500"
                              />
                              Trim Whitespace
                            </label>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_ATTRIBUTE' && (
                        <div className="space-y-2">
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Attribute Name
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.attributeName ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, attributeName: e.target.value },
                                  })
                                }
                                placeholder="e.g. class, data-status, aria-expanded"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Value
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.expectedValue ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, expectedValue: e.target.value },
                                  })
                                }
                                placeholder="e.g. active, true"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'EQUALS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="EQUALS">Equals Value</option>
                                <option value="CONTAINS">Contains Substring</option>
                                <option value="ABSENT">Absent / Removed</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_URL' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Target URL / Pattern
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.url ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, url: e.target.value },
                                })
                              }
                              placeholder="e.g. /dashboard or https://example.com/checkout"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Match Type
                              </label>
                              <select
                                value={step.parameters?.matchType ?? 'CONTAINS'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, matchType: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="CONTAINS">Contains Substring</option>
                                <option value="EQUALS">Exact URL</option>
                                <option value="REGEX">Regular Expression</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="15000"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_PAGE_READINESS' && (
                        <div className="grid grid-cols-2 gap-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Lifecycle Load State
                            </label>
                            <select
                              value={step.parameters?.state ?? 'DOMCONTENTLOADED'}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, state: e.target.value },
                                })
                              }
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                            >
                              <option value="DOMCONTENTLOADED">DOMContentLoaded (DOM parsed)</option>
                              <option value="LOAD">Load (All assets loaded)</option>
                              <option value="NETWORKIDLE">Network Idle (500ms inactivity)</option>
                            </select>
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Timeout (ms)
                            </label>
                            <input
                              type="number"
                              min="100"
                              step="500"
                              value={step.parameters?.timeoutMs ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: {
                                    ...step.parameters,
                                    timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                  },
                                })
                              }
                              placeholder="30000"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_FUNCTION' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              JavaScript Boolean Predicate
                            </label>
                            <textarea
                              rows={2}
                              value={step.parameters?.predicate ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, predicate: e.target.value },
                                })
                              }
                              placeholder="() => window.__APP_READY__ === true"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-2 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Polling Interval (ms)
                              </label>
                              <input
                                type="number"
                                min="25"
                                max="2000"
                                step="25"
                                value={step.parameters?.pollingIntervalMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      pollingIntervalMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="100"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="10000"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {step.action === 'WAIT_FOR_NETWORK_RESPONSE' && (
                        <div className="space-y-2">
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              URL Pattern (glob or substring)
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.urlPattern ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, urlPattern: e.target.value },
                                })
                              }
                              placeholder="e.g. /api/orders* or **/graphql"
                              className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                          <div className="grid grid-cols-3 gap-2">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                HTTP Method
                              </label>
                              <select
                                value={step.parameters?.httpMethod ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, httpMethod: e.target.value || undefined },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground focus:outline-none focus:border-brand-500"
                              >
                                <option value="">ANY</option>
                                <option value="GET">GET</option>
                                <option value="POST">POST</option>
                                <option value="PUT">PUT</option>
                                <option value="DELETE">DELETE</option>
                                <option value="PATCH">PATCH</option>
                              </select>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Expected Status
                              </label>
                              <input
                                type="number"
                                min="100"
                                max="599"
                                value={step.parameters?.expectedStatus ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      expectedStatus: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="e.g. 200"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Timeout (ms)
                              </label>
                              <input
                                type="number"
                                min="100"
                                step="500"
                                value={step.parameters?.timeoutMs ?? ''}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      timeoutMs: e.target.value ? parseInt(e.target.value, 10) : undefined,
                                    },
                                  })
                                }
                                placeholder="15000"
                                className="w-full px-2.5 py-1.5 bg-card border border-border rounded text-xs text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                              />
                            </div>
                          </div>
                          <p className="text-[10px] text-muted-foreground italic">
                            Optional: Set a Target Object above to trigger a click that arms the listener before dispatching.
                          </p>
                        </div>
                      )}

                      {/* Phase 10: Mock Network Response */}
                      {step.action === 'MOCK_NETWORK_RESPONSE' && (
                        <div className="space-y-3 p-3 rounded-xl bg-card/85 border border-border">
                          <div className="flex items-center justify-between border-b border-border pb-2">
                            <span className="text-xs font-bold text-foreground flex items-center gap-1.5">
                              <Globe className="w-3.5 h-3.5 text-purple-400" />
                              <span>Network Mock Configuration</span>
                            </span>
                            <span className="text-[10px] text-purple-400 font-mono">Glob pattern or URL</span>
                          </div>

                          <div className="grid grid-cols-1 md:grid-cols-3 gap-2">
                            <div className="md:col-span-2 space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                URL Pattern
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.urlPattern ?? '**/api/**'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, urlPattern: e.target.value },
                                  })
                                }
                                placeholder="**/api/v1/users* or https://api.example.com/*"
                                className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-purple-500"
                              />
                            </div>

                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                HTTP Method
                              </label>
                              <select
                                value={step.parameters?.httpMethod || '*'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, httpMethod: e.target.value },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-semibold text-foreground focus:outline-none focus:border-purple-500"
                              >
                                <option value="*">* (All Methods)</option>
                                <option value="GET">GET</option>
                                <option value="POST">POST</option>
                                <option value="PUT">PUT</option>
                                <option value="DELETE">DELETE</option>
                                <option value="PATCH">PATCH</option>
                                <option value="HEAD">HEAD</option>
                                <option value="OPTIONS">OPTIONS</option>
                              </select>
                            </div>
                          </div>

                          <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                HTTP Status Code
                              </label>
                              <input
                                type="number"
                                min="100"
                                max="599"
                                value={step.parameters?.statusCode ?? 200}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: {
                                      ...step.parameters,
                                      statusCode: parseInt(e.target.value, 10) || 200,
                                    },
                                  })
                                }
                                className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground focus:outline-none focus:border-purple-500"
                              />
                            </div>

                            <div className="space-y-1">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                Content-Type Header
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.contentType ?? 'application/json'}
                                onChange={(e) =>
                                  handleUpdateStep(idx, {
                                    parameters: { ...step.parameters, contentType: e.target.value },
                                  })
                                }
                                placeholder="application/json"
                                className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-purple-500"
                              />
                            </div>
                          </div>

                          <div className="space-y-1">
                            <div className="flex items-center justify-between">
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                                Mock Response Body
                              </label>
                              <span className="text-[10px] text-muted-foreground font-mono">JSON / Plain Text</span>
                            </div>
                            <textarea
                              rows={3}
                              value={step.parameters?.responseBody ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, responseBody: e.target.value },
                                })
                              }
                              placeholder='{\n  "status": "mocked",\n  "data": {}\n}'
                              className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-purple-500 resize-y"
                            />
                          </div>
                        </div>
                      )}

                      {/* Phase 10: Clear Network Mocks */}
                      {step.action === 'CLEAR_NETWORK_MOCKS' && (
                        <div className="space-y-2 p-3 rounded-xl bg-card/85 border border-border">
                          <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                            URL Pattern to Clear (Optional)
                          </label>
                          <input
                            type="text"
                            value={step.parameters?.urlPattern ?? ''}
                            onChange={(e) =>
                              handleUpdateStep(idx, {
                                parameters: { ...step.parameters, urlPattern: e.target.value },
                              })
                            }
                            placeholder="Leave blank to unroute ALL network mocks, or specify URL pattern"
                            className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                          />
                          <p className="text-[10px] text-muted-foreground">
                            When left blank, all registered network route mocks in the browser context will be cleared.
                          </p>
                        </div>
                      )}

                      {/* Phase 10: Grant Permissions */}
                      {step.action === 'GRANT_PERMISSIONS' && (
                        <div className="space-y-3 p-3 rounded-xl bg-card/85 border border-border">
                          <div className="flex items-center justify-between border-b border-border pb-2">
                            <span className="text-xs font-bold text-foreground">Browser Context Permissions</span>
                            <span className="text-[10px] text-muted-foreground">Select permissions to grant</span>
                          </div>

                          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                            {[
                              { id: 'geolocation', label: 'Geolocation' },
                              { id: 'notifications', label: 'Notifications' },
                              { id: 'camera', label: 'Camera' },
                              { id: 'microphone', label: 'Microphone' },
                              { id: 'clipboard-read', label: 'Clipboard Read' },
                              { id: 'clipboard-write', label: 'Clipboard Write' },
                              { id: 'midi', label: 'MIDI' },
                            ].map((perm) => {
                              const activePerms: string[] = Array.isArray(step.parameters?.permissions)
                                ? step.parameters.permissions
                                : [];
                              const isChecked = activePerms.includes(perm.id);

                              return (
                                <label
                                  key={perm.id}
                                  className={`flex items-center gap-2 p-2 rounded-lg border cursor-pointer text-xs transition-colors ${
                                    isChecked
                                      ? 'bg-brand-950/40 border-brand-500 text-foreground'
                                      : 'bg-surface/60 border-border text-muted-foreground hover:text-foreground/85'
                                  }`}
                                >
                                  <input
                                    type="checkbox"
                                    checked={isChecked}
                                    onChange={(e) => {
                                      const next = e.target.checked
                                        ? [...activePerms, perm.id]
                                        : activePerms.filter((p: string) => p !== perm.id);
                                      handleUpdateStep(idx, {
                                        parameters: { ...step.parameters, permissions: next },
                                      });
                                    }}
                                    className="rounded border-border bg-card text-brand-500 focus:ring-0"
                                  />
                                  <span>{perm.label}</span>
                                </label>
                              );
                            })}
                          </div>

                          <div className="space-y-1 pt-1">
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider">
                              Origin Scope (Optional)
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.origin ?? ''}
                              onChange={(e) =>
                                handleUpdateStep(idx, {
                                  parameters: { ...step.parameters, origin: e.target.value },
                                })
                              }
                              placeholder="e.g. https://example.com (Leave blank for all origins)"
                              className="w-full px-2.5 py-1.5 bg-surface border border-border rounded-lg text-xs font-mono text-foreground placeholder-slate-600 focus:outline-none focus:border-brand-500"
                            />
                          </div>
                        </div>
                      )}

                      {/* Phase 10: Clear Permissions */}
                      {step.action === 'CLEAR_PERMISSIONS' && (
                        <div className="p-3 rounded-xl bg-card/85 border border-border text-xs text-foreground/85">
                          <p className="font-semibold text-foreground mb-0.5">Reset Browser Permissions</p>
                          <p className="text-[11px] text-muted-foreground leading-snug">
                            Clears all previously granted context permissions (geolocation, camera, notifications, clipboard, etc.), reverting them to the browser's default prompt/denied state.
                          </p>
                        </div>
                      )}

                      {/* Human-in-the-Loop Pause & Upload Resume */}
                      {step.action === 'PAUSE_FOR_USER' && (
                        <div className="p-3 rounded-xl bg-amber-500/5 border border-amber-500/20 space-y-3">
                          <div>
                            <p className="text-xs font-semibold text-amber-300 mb-0.5">Interactive Pause &amp; Resume Checkpoint</p>
                            <p className="text-[11px] text-muted-foreground leading-snug">
                              Pauses the Grid execution in <code className="text-amber-300">WAITING_FOR_USER</code> state while keeping the browser session alive. You can download any captured file, edit it, and upload the modified file to resume.
                            </p>
                          </div>
                          <div>
                            <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                              Instruction for User
                            </label>
                            <input
                              type="text"
                              value={step.parameters?.instruction ?? ''}
                              onChange={(e) => handleUpdateStep(idx, { parameters: { ...step.parameters, instruction: e.target.value } })}
                              placeholder="Download the captured file, edit it, and upload to resume."
                              className="w-full px-3 py-1.5 rounded-lg bg-card border border-border text-xs text-foreground focus:outline-none focus:border-amber-500"
                            />
                          </div>
                          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Output Variable Name
                              </label>
                              <input
                                type="text"
                                value={step.parameters?.outputVariable ?? 'editedFile'}
                                onChange={(e) => handleUpdateStep(idx, { parameters: { ...step.parameters, outputVariable: e.target.value } })}
                                placeholder="editedFile"
                                className="w-full px-3 py-1.5 rounded-lg bg-card border border-border text-xs font-mono text-foreground focus:outline-none focus:border-amber-500"
                              />
                              <p className="text-[10px] text-muted-foreground mt-1">
                                Use <code className="text-foreground/85">{'${' + (step.parameters?.outputVariable || 'editedFile') + '}'}</code> in the next Upload File step.
                              </p>
                            </div>
                            <div>
                              <label className="block text-[11px] font-semibold text-muted-foreground uppercase tracking-wider mb-1">
                                Max Wait (Minutes)
                              </label>
                              <input
                                type="number"
                                min={1}
                                max={60}
                                value={step.parameters?.timeoutMinutes ?? 15}
                                onChange={(e) => handleUpdateStep(idx, { parameters: { ...step.parameters, timeoutMinutes: Math.max(1, Math.min(60, Number(e.target.value) || 15)) } })}
                                className="w-full px-3 py-1.5 rounded-lg bg-card border border-border text-xs text-foreground focus:outline-none focus:border-amber-500"
                              />
                            </div>
                          </div>
                        </div>
                      )}

                      {(step.action === 'CLICK' ||
                        step.action === 'DOUBLE_CLICK' ||
                        step.action === 'RIGHT_CLICK' ||
                        step.action === 'HOVER' ||
                        step.action === 'CLEAR_TEXT' ||
                        step.action === 'SWITCH_TO_MAIN_TAB' ||
                        step.action === 'SWITCH_TO_PARENT_FRAME' ||
                        step.action === 'VERIFY_ELEMENT_PRESENT' ||
                        step.action === 'VERIFY_ELEMENT_NOT_PRESENT' ||
                        step.action === 'VERIFY_ELEMENT_VISIBLE' ||
                        step.action === 'VERIFY_ELEMENT_NOT_VISIBLE' ||
                        step.action === 'VERIFY_ELEMENT_ENABLED' ||
                        step.action === 'VERIFY_ELEMENT_DISABLED' ||
                        step.action === 'CHECK' ||
                        step.action === 'UNCHECK' ||
                        step.action === 'SELECT_RADIO' ||
                        step.action === 'VERIFY_CHECKED' ||
                        step.action === 'VERIFY_NOT_CHECKED' ||
                        step.action === 'VERIFY_RADIO_SELECTED' ||
                        step.action === 'VERIFY_RADIO_NOT_SELECTED') && (
                        <div className="pt-5 text-[11px] text-muted-foreground italic">
                          No additional parameters required for this action.
                        </div>
                      )}
                    </div>
                  </div>

                  {stepIssues.length > 0 && (
                    <div className="mt-3 pt-3 border-t border-border space-y-1.5">
                      {stepIssues.map((issue, issueIdx) => (
                        <div
                          key={issueIdx}
                          className={`px-3 py-1.5 rounded-lg text-xs flex items-center gap-2 ${
                            issue.severity === 'ERROR'
                              ? 'bg-red-950/40 border border-red-500/30 text-red-200'
                              : 'bg-amber-950/40 border border-amber-500/30 text-amber-200'
                          }`}
                        >
                          <AlertCircle className={`w-3.5 h-3.5 flex-shrink-0 ${issue.severity === 'ERROR' ? 'text-red-400' : 'text-amber-400'}`} />
                          {issue.field && <span className="font-mono text-[11px] text-foreground/85 font-semibold">{issue.field}:</span>}
                          <span className="flex-1">{issue.message}</span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            }}
          />
        )}
      </div>

      {/* Discard Changes Confirmation Modal */}
      <ConfirmModal
        isOpen={showDiscardModal}
        title="Discard Unsaved Changes?"
        message="You have unsaved changes in this test case. If you leave now, these changes will be lost."
        confirmLabel="Discard Changes"
        cancelLabel="Keep Editing"
        isDanger={true}
        onConfirm={() => {
          setShowDiscardModal(false);
          onBack();
        }}
        onCancel={() => setShowDiscardModal(false)}
      />

      {/* Save Draft Warning Confirmation Modal */}
      <ConfirmModal
        isOpen={showDraftWarningModal}
        title="Save Incomplete Draft?"
        message={`This test case has ${validationResult?.errorCount || 0} validation error(s) (e.g. unresolved object references or invalid parameters). It cannot be executed until resolved.`}
        warningNote="The test case will be saved as an incomplete draft. Unresolved object references will remain linked for editing."
        confirmLabel="Save as Draft"
        cancelLabel="Keep Editing"
        isDanger={false}
        isLoading={isSubmitting}
        onConfirm={() => executeSave()}
        onCancel={() => setShowDraftWarningModal(false)}
      />

      {/* Execution Results Modal */}
      <ExecutionResultsModal
        isOpen={!!activeExecutionId}
        projectId={projectId}
        executionId={activeExecutionId}
        onClose={() => setActiveExecutionId(null)}
        onReRun={(_tcId, prevExec) => {
          let rerunSettings = executionSettings;
          if (prevExec && (prevExec.traceMode || prevExec.screenshotOnFailure !== undefined || prevExec.recordVideo !== undefined)) {
            rerunSettings = {
              captureScreenshotsOnFailure: prevExec.screenshotOnFailure !== false,
              captureScreenshotsBeforeStep: Boolean(prevExec.screenshotBeforeStep),
              captureScreenshotsAfterStep: Boolean(prevExec.screenshotAfterStep),
              captureFullPageScreenshots: Boolean(prevExec.fullPageScreenshot),
              traceRecordingMode: prevExec.traceMode || 'ON_FAILURE',
              browserEngine: prevExec.browser || executionSettings.browserEngine || 'CHROMIUM',
              recordVideo: prevExec.recordVideo !== undefined ? Boolean(prevExec.recordVideo) : Boolean(executionSettings.recordVideo),
              captureConsoleLogs: prevExec.captureConsoleLogs !== undefined ? Boolean(prevExec.captureConsoleLogs) : Boolean(executionSettings.captureConsoleLogs),
              distributed: prevExec.distributed !== undefined ? Boolean(prevExec.distributed) : Boolean(executionSettings.distributed),
              gitRevision: prevExec.gitCommitSha || executionSettings.gitRevision,
            };
          }
          handleExecuteCurrent(rerunSettings);
        }}
      />

      {/* Execution Settings Modal */}
      <ExecutionSettingsModal
        isOpen={isSettingsOpen}
        onClose={() => setIsSettingsOpen(false)}
        settings={executionSettings}
        onSettingsChange={handleSettingsChange}
      />
    </div>
  );
};
