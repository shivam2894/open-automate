import { getActiveAbortSignal } from '../utils/abort';
import {
  ProjectSummary,
  ProjectDetails,
  CreateProjectPayload,
  WorkspaceConfig,
  ApiError,
  TestObjectSummary,
  TestObject,
  LocatorStrategy,
  CreateTestObjectPayload,
  UpdateTestObjectPayload,
  TestCaseSummary,
  TestCase,
  CreateTestCasePayload,
  UpdateTestCasePayload,
  TestCaseValidationResult,
  ExecutionResult,
  ExecutionSummary,
  ExecutionRequest,
  ExecutionStepSyncResponse,
  WebSpySessionResponse,
  StartWebSpySessionPayload,
  NavigateSessionPayload,
  ToggleInspectModePayload,
  SelectElementPayload,
  ValidateLocatorPayload,
  ValidateLocatorResult,
  SaveInspectedObjectPayload,
  WebRecorderSessionResponse,
  StartRecorderSessionPayload,
  AddRecorderAssertionPayload,
  UpdateRecordedStepsPayload,
  SaveRecordedTestCasePayload,
  ImportRecordedTestCaseRequest,
  ImportRecordedTestCaseResponse,
  TestSuite,
  CreateTestSuitePayload,
  UpdateTestSuitePayload,
  ReorderTestCasesPayload,
  StartSuiteExecutionPayload,
  SuiteExecutionResult,
  SuiteValidationResult,
  SuiteSchedule,
  CreateSchedulePayload,
  UpdateSchedulePayload,
  DatasetUploadResponse,
  DatasetMetadata,
  DatasetGridResponse,
  DatasetVariableMapping,
  CreateMappingRequest,
  SaveDatasetEditsRequest,
  GitStatusResponse,
  GitCommitSummary,
  GitCommitDetail,
  GitDiffEntry,
  GitBranch,
  GitRemote,
  GitPullResponse,
  GitPushResponse,
  GitConflictFile,
  ResolveConflictPayload,
  GitImportPayload,
  GitCredentialsPreview,
  GitRevertRequest,
  GitRestoreRequest,
  SaveGitCredentialsPayload,
  ProjectDeletionCheckResponse,
  DeleteProjectPayload,
  InspectDestinationPayload,
  InspectDestinationResponse,
  RegisterExistingProjectPayload,
  UserSafeProfile,
  LoginPayload,
  ChangePasswordPayload,
  CsrfTokenResponse,
  ProjectMember,
  AddProjectMemberPayload,
  UpdateProjectMemberRolePayload,
  TransferProjectOwnershipPayload,
  AdminUser,
  CreateUserPayload,
  CreateUserResponse,
  ResetPasswordResponse,
  UpdateUserStatusPayload,
  UpdateUserProfilePayload,
  AdminUserPageResponse,
  AdminProjectSummary,
  AdminProjectPageResponse,
  AdminProjectMember,
  AdminTransferOwnershipPayload,
  ImportedTrace,
  AdminTransferOwnershipResponse,
  ServiceAccount,
  CreateServiceAccountPayload,
  UpdateServiceAccountPayload,
  ApiTokenSummary,
  CreateApiTokenPayload,
  CreatePersonalTokenPayload,
  RotateApiTokenPayload,
  CreateApiTokenResponse,
  ProjectExecutionAnalyticsResponse,
  EntityHistoricalAnalyticsResponse,
  AuditPageResponse,
  AuditQueryParams,
  OrphanedDirectoryInfo,
  QuarantineResult,
  QuarantinedPageResponse,
  PurgeQuarantinePayload,
  ExecutionArtifactResponse,
  ConsoleMessageDto,
  ProjectResource,
  FlowComponent,
} from '../types';

export class ApiClientError extends Error {
  status: number;
  apiError?: ApiError;

  constructor(message: string, status: number, apiError?: ApiError) {
    super(message);
    this.name = 'ApiClientError';
    this.status = status;
    this.apiError = apiError;
  }
}

const BASE_URL = '/api/v1';

export function getCookie(name: string): string | null {
  if (typeof document === 'undefined') return null;
  const match = document.cookie.match(new RegExp('(^|;\\s*)(' + name + ')=([^;]*)'));
  return match ? decodeURIComponent(match[3]) : null;
}

export function isAbortError(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false;
  const err = error as { name?: string; code?: string };
  return err.name === 'AbortError' || err.code === 'ABORT_ERR';
}

type UnauthorizedHandler = () => void;
let unauthorizedHandler: UnauthorizedHandler | null = null;
let unauthorizedNotifiedForSession = false;

export function registerUnauthorizedHandler(handler: UnauthorizedHandler | null): () => void {
  unauthorizedHandler = handler;
  return () => {
    if (unauthorizedHandler === handler) {
      unauthorizedHandler = null;
    }
  };
}

export function resetUnauthorizedNotification(): void {
  unauthorizedNotifiedForSession = false;
}

function isAuthExemptRequest(input: RequestInfo | URL): boolean {
  const url = typeof input === 'string'
    ? input
    : input instanceof URL
      ? input.toString()
      : input.url;
  return /\/auth\/(login|logout|me|csrf)(?:$|\?)/.test(url);
}

export async function authFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
  const effectiveSignal = init?.signal ?? getActiveAbortSignal();
  const options: RequestInit = {
    credentials: 'include',
    ...init,
    ...(effectiveSignal ? { signal: effectiveSignal } : {}),
  };

  const headers = new Headers(options.headers || {});
  const method = (options.method || 'GET').toUpperCase();

  if (['POST', 'PUT', 'DELETE', 'PATCH'].includes(method)) {
    const xsrfToken = getCookie('XSRF-TOKEN');
    if (xsrfToken && !headers.has('X-XSRF-TOKEN')) {
      headers.set('X-XSRF-TOKEN', xsrfToken);
    }
  }

  options.headers = headers;
  const fetchFn = typeof window !== 'undefined' && window.fetch
    ? window.fetch
    : (typeof globalThis !== 'undefined' && globalThis.fetch ? globalThis.fetch : fetch);
  const response = await fetchFn(input, options);
  if (response.status === 401 && !isAuthExemptRequest(input)) {
    if (!unauthorizedNotifiedForSession && unauthorizedHandler) {
      unauthorizedNotifiedForSession = true;
      unauthorizedHandler();
    }
  }
  return response;
}

const fetch = authFetch;

export async function handleResponse<T>(response: Response): Promise<T> {
  if (response.status === 204) {
    return {} as T;
  }

  const contentType = response.headers.get('content-type');
  const isJson = contentType && contentType.includes('application/json');

  if (!response.ok) {
    let apiError: ApiError | undefined;
    let errorMessage = `Request failed with status ${response.status}`;

    if (isJson) {
      try {
        apiError = await response.json();
        if (apiError && apiError.message) {
          const fieldMap = apiError.errors || apiError.validationErrors;
          if (fieldMap && typeof fieldMap === 'object' && Object.keys(fieldMap).length > 0) {
            const fieldDetails = Object.entries(fieldMap)
              .map(([field, msg]) => `${field}: ${msg}`)
              .join('; ');
            errorMessage = `${apiError.message}: ${fieldDetails}`;
          } else {
            errorMessage = apiError.message;
          }
        }
      } catch {
        // Fallback to generic message
      }
    } else {
      const text = await response.text();
      if (text) errorMessage = text;
    }

    throw new ApiClientError(errorMessage, response.status, apiError);
  }

  if (isJson) {
    return response.json();
  }

  return {} as T;
}

export const api = {
  // Authentication & Session (Stage 8E4)
  async getCsrfToken(): Promise<CsrfTokenResponse> {
    const res = await authFetch(`${BASE_URL}/auth/csrf`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<CsrfTokenResponse>(res);
  },

  async login(payload: LoginPayload): Promise<UserSafeProfile> {
    const res = await authFetch(`${BASE_URL}/auth/login`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<UserSafeProfile>(res);
  },

  async logout(): Promise<void> {
    const res = await authFetch(`${BASE_URL}/auth/logout`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    await handleResponse<void>(res);
  },

  async getCurrentUser(): Promise<UserSafeProfile> {
    const res = await authFetch(`${BASE_URL}/auth/me`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<UserSafeProfile>(res);
  },

  async changePassword(payload: ChangePasswordPayload): Promise<void> {
    const res = await authFetch(`${BASE_URL}/auth/change-password`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    await handleResponse<void>(res);
  },
  // Projects
  async listProjects(signal?: AbortSignal): Promise<ProjectSummary[]> {
    const res = await fetch(`${BASE_URL}/projects`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal,
    });
    return handleResponse<ProjectSummary[]>(res);
  },

  async getProject(id: string): Promise<ProjectDetails> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(id)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ProjectDetails>(res);
  },

  async createProject(payload: CreateProjectPayload): Promise<ProjectSummary> {
    const res = await fetch(`${BASE_URL}/projects`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectSummary>(res);
  },

  async checkProjectDeletion(id: string): Promise<ProjectDeletionCheckResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(id)}/deletion-check`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ProjectDeletionCheckResponse>(res);
  },

  async deleteProject(id: string, payload?: DeleteProjectPayload): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(id)}`, {
      method: 'DELETE',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: payload ? JSON.stringify(payload) : undefined,
    });
    return handleResponse<void>(res);
  },

  async unregisterProject(id: string): Promise<void> {
    return this.deleteProject(id, { deleteFromDisk: false });
  },

  async inspectImportDestination(payload: InspectDestinationPayload): Promise<InspectDestinationResponse> {
    const res = await fetch(`${BASE_URL}/projects/import/inspect-destination`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<InspectDestinationResponse>(res);
  },

  async registerExistingProject(payload: RegisterExistingProjectPayload): Promise<ProjectSummary> {
    const res = await fetch(`${BASE_URL}/projects/register-existing`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectSummary>(res);
  },

  async getDefaultWorkspace(): Promise<WorkspaceConfig> {
    const res = await fetch(`${BASE_URL}/workspace/default-location`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WorkspaceConfig>(res);
  },

  // Object Repository (Stage 2)
  async listObjects(projectId: string, category?: string): Promise<TestObjectSummary[]> {
    const query = category ? `?category=${encodeURIComponent(category)}` : '';
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects${query}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestObjectSummary[]>(res);
  },

  async getObject(projectId: string, objectId: string): Promise<TestObject> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects/${encodeURIComponent(objectId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestObject>(res);
  },

  async createObject(projectId: string, payload: CreateTestObjectPayload): Promise<TestObject> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestObject>(res);
  },

  async updateObject(projectId: string, objectId: string, payload: UpdateTestObjectPayload): Promise<TestObject> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects/${encodeURIComponent(objectId)}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestObject>(res);
  },

  async applyHealedLocator(
    projectId: string,
    objectId: string,
    payload: { strategy?: LocatorStrategy; value: string; replaceBrokenValue?: string },
  ): Promise<TestObject> {
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects/${encodeURIComponent(objectId)}/apply-healed-locator`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json',
        },
        body: JSON.stringify(payload),
      },
    );
    return handleResponse<TestObject>(res);
  },

  async deleteObject(projectId: string, objectId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/objects/${encodeURIComponent(objectId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  // Test Case Authoring (Stage 3)
  async listTestCases(projectId: string, tag?: string, search?: string): Promise<TestCaseSummary[]> {
    const params = new URLSearchParams();
    if (tag) params.append('tag', tag);
    if (search) params.append('search', search);
    const query = params.toString() ? `?${params.toString()}` : '';

    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases${query}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestCaseSummary[]>(res);
  },

  async getTestCase(projectId: string, testCaseId: string): Promise<TestCase> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestCase>(res);
  },

  async createTestCase(projectId: string, payload: CreateTestCasePayload): Promise<TestCase> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestCase>(res);
  },

  async updateTestCase(projectId: string, testCaseId: string, payload: UpdateTestCasePayload): Promise<TestCase> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestCase>(res);
  },

  async deleteTestCase(projectId: string, testCaseId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  async duplicateTestCase(projectId: string, testCaseId: string, name?: string): Promise<TestCase> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}/duplicate`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: name ? JSON.stringify({ name }) : undefined,
    });
    return handleResponse<TestCase>(res);
  },

  async validateTestCase(projectId: string, testCaseId: string): Promise<TestCaseValidationResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}/validate`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestCaseValidationResult>(res);
  },

  async validateDraft(projectId: string, payload: UpdateTestCasePayload): Promise<TestCaseValidationResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/validate-draft`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestCaseValidationResult>(res);
  },

  async listComponents(projectId: string): Promise<FlowComponent[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/components`, {
      headers: { Accept: 'application/json' },
    });
    return handleResponse<FlowComponent[]>(res);
  },

  async getComponent(projectId: string, componentId: string): Promise<FlowComponent> {
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/components/${encodeURIComponent(componentId)}`,
      { headers: { Accept: 'application/json' } }
    );
    return handleResponse<FlowComponent>(res);
  },

  async createComponent(projectId: string, payload: Partial<FlowComponent>): Promise<FlowComponent> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/components`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(payload),
    });
    return handleResponse<FlowComponent>(res);
  },

  async updateComponent(
    projectId: string,
    componentId: string,
    payload: Partial<FlowComponent>
  ): Promise<FlowComponent> {
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/components/${encodeURIComponent(componentId)}`,
      {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify(payload),
      }
    );
    return handleResponse<FlowComponent>(res);
  },

  async deleteComponent(projectId: string, componentId: string): Promise<void> {
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/components/${encodeURIComponent(componentId)}`,
      { method: 'DELETE' }
    );
    await handleResponse<void>(res);
  },

  async importRecordedTestCase(
    projectId: string,
    payload: ImportRecordedTestCaseRequest
  ): Promise<ImportRecordedTestCaseResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/import-recording`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    const isReplay = res.headers.get('X-Idempotent-Replay') === 'true' || (res.status === 200 && res.ok);
    const data = await handleResponse<ImportRecordedTestCaseResponse>(res);
    return {
      ...data,
      isReplay,
    };
  },

  // Playwright Browser Execution (Stage 4)
  async startExecution(
    projectId: string,
    testCaseId: string,
    request?: ExecutionRequest,
    sync: boolean = false
  ): Promise<ExecutionResult> {
    const url = `${BASE_URL}/projects/${encodeURIComponent(projectId)}/test-cases/${encodeURIComponent(testCaseId)}/executions?sync=${sync}`;
    const res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(request || {}),
    });
    return handleResponse<ExecutionResult>(res);
  },

  async getExecution(projectId: string, executionId: string): Promise<ExecutionResult> {
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ExecutionResult>(res);
  },

  async getExecutionIterations(projectId: string, executionId: string): Promise<ExecutionResult[]> {
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/iterations`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ExecutionResult[]>(res);
  },

  async syncExecutionSteps(
    projectId: string,
    executionId: string,
    sinceSequence: number = 0,
    pageSize: number = 100
  ): Promise<ExecutionStepSyncResponse> {
    const params = new URLSearchParams({
      since_sequence: sinceSequence.toString(),
      page_size: pageSize.toString(),
    });
    const res = await fetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/sync?${params}`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ExecutionStepSyncResponse>(res);
  },

  async resumeExecution(
    projectId: string,
    executionId: string,
    file?: File
  ): Promise<ExecutionResult> {
    const formData = new FormData();
    if (file) {
      formData.append('file', file);
    }
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/resume`,
      {
        method: 'POST',
        body: formData,
      }
    );
    return handleResponse<ExecutionResult>(res);
  },

  async cancelExecution(
    projectId: string,
    executionId: string,
    reason?: string
  ): Promise<ExecutionResult> {
    const url = `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/cancel`;
    const res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ reason: reason || 'User cancellation request' }),
    });
    return handleResponse<ExecutionResult>(res);
  },

  async listExecutions(projectId: string): Promise<ExecutionSummary[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ExecutionSummary[]>(res);
  },

  // Stage 8: Execution Evidence & Artifact URLs
  getExecutionJsonReportUrl(projectId: string, executionId: string): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/report.json`;
  },

  getExecutionHtmlReportUrl(projectId: string, executionId: string): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/report.html`;
  },

  getExecutionScreenshotUrl(projectId: string, executionId: string, filename: string): string {
    const cleanFilename = (filename || '').replace(/^screenshots\//, '');
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/screenshots/${encodeURIComponent(cleanFilename)}`;
  },

  getExecutionTraceUrl(projectId: string, executionId: string, filename: string = 'trace.zip'): string {
    const cleanFilename = (filename || 'trace.zip').replace(/^traces\//, '');
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/traces/${encodeURIComponent(cleanFilename)}`;
  },

  getExecutionVideoUrl(projectId: string, executionId: string, filename: string = 'video.webm'): string {
    const cleanFilename = (filename || 'video.webm').replace(/^videos\//, '');
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/videos/${encodeURIComponent(cleanFilename)}`;
  },

  getExecutionArtifactDownloadUrl(executionId: string, artifactId: string): string {
    return `${BASE_URL}/executions/${encodeURIComponent(executionId)}/artifacts/${encodeURIComponent(artifactId)}/download`;
  },

  async listExecutionArtifacts(projectId: string, executionId: string): Promise<ExecutionArtifactResponse[]> {
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ExecutionArtifactResponse[]>(res);
  },

  async deleteExecutionVideo(
    projectId: string,
    executionId: string,
    filename: string = 'video.webm'
  ): Promise<ExecutionArtifactResponse> {
    const cleanFilename = filename.startsWith('videos/') ? filename.slice('videos/'.length) : filename;
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/videos/${encodeURIComponent(cleanFilename)}`,
      {
        method: 'DELETE',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ExecutionArtifactResponse>(res);
  },

  async saveExecutionVideoLocalReference(
    projectId: string,
    executionId: string,
    filename: string = 'video.webm',
    localReferencePath: string
  ): Promise<ExecutionArtifactResponse> {
    const cleanFilename = filename.startsWith('videos/') ? filename.slice('videos/'.length) : filename;
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/videos/${encodeURIComponent(cleanFilename)}/local-reference`,
      {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ localReferencePath }),
      }
    );
    return handleResponse<ExecutionArtifactResponse>(res);
  },

  async getExecutionConsoleLogs(projectId: string, executionId: string): Promise<ConsoleMessageDto[]> {
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/executions/${encodeURIComponent(executionId)}/artifacts/console-logs.json`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ConsoleMessageDto[]>(res);
  },

  getEmbeddedTraceViewerUrl(projectId: string, executionId: string, filename: string = 'trace.zip'): string {
    const traceUrl = this.getExecutionTraceUrl(projectId, executionId, filename);
    const fullTraceUrl = traceUrl.startsWith('http') ? traceUrl : `${window.location.origin}${traceUrl}`;
    return `/trace-viewer/index.html?trace=${encodeURIComponent(fullTraceUrl)}`;
  },

  // External Playwright Trace Import & Viewer
  async importTrace(projectId: string, file: File): Promise<ImportedTrace> {
    const formData = new FormData();
    formData.append('file', file);
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported`, {
      method: 'POST',
      body: formData,
    });
    return handleResponse<ImportedTrace>(res);
  },

  async listImportedTraces(projectId: string): Promise<ImportedTrace[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ImportedTrace[]>(res);
  },

  async getImportedTrace(projectId: string, traceId: string): Promise<ImportedTrace> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported/${encodeURIComponent(traceId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ImportedTrace>(res);
  },

  async renameImportedTrace(projectId: string, traceId: string, name: string): Promise<ImportedTrace> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported/${encodeURIComponent(traceId)}/rename`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ name }),
    });
    return handleResponse<ImportedTrace>(res);
  },

  async deleteImportedTrace(projectId: string, traceId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported/${encodeURIComponent(traceId)}`, {
      method: 'DELETE',
    });
    await handleResponse<void>(res);
  },

  getImportedTraceContentUrl(projectId: string, traceId: string, download: boolean = false): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/traces/imported/${encodeURIComponent(traceId)}/content${download ? '?download=true' : ''}`;
  },

  getEmbeddedImportedTraceViewerUrl(projectId: string, traceId: string): string {
    const traceUrl = this.getImportedTraceContentUrl(projectId, traceId);
    const fullTraceUrl = traceUrl.startsWith('http') ? traceUrl : `${window.location.origin}${traceUrl}`;
    return `/trace-viewer/index.html?trace=${encodeURIComponent(fullTraceUrl)}`;
  },

  getSuiteJsonReportUrl(projectId: string, suiteId: string, executionId: string): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/executions/${encodeURIComponent(executionId)}/report.json`;
  },

  getSuiteHtmlReportUrl(projectId: string, suiteId: string, executionId: string): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/executions/${encodeURIComponent(executionId)}/report.html`;
  },

  // Web Spy / Object Spy (Stage 5)
  async startSpySession(projectId: string, payload: StartWebSpySessionPayload): Promise<WebSpySessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebSpySessionResponse>(res);
  },

  async getSpySession(projectId: string, sessionId: string): Promise<WebSpySessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WebSpySessionResponse>(res);
  },

  async navigateSpySession(projectId: string, sessionId: string, payload: NavigateSessionPayload): Promise<WebSpySessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}/navigate`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebSpySessionResponse>(res);
  },

  async toggleInspectMode(projectId: string, sessionId: string, payload: ToggleInspectModePayload): Promise<WebSpySessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}/inspect-mode`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebSpySessionResponse>(res);
  },

  async selectSpyElement(projectId: string, sessionId: string, payload: SelectElementPayload): Promise<WebSpySessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}/select-element`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebSpySessionResponse>(res);
  },

  async validateSpyLocator(projectId: string, sessionId: string, payload: ValidateLocatorPayload): Promise<ValidateLocatorResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}/validate-locator`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ValidateLocatorResult>(res);
  },

  async saveInspectedObject(projectId: string, sessionId: string, payload: SaveInspectedObjectPayload): Promise<TestObject> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}/save-object`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestObject>(res);
  },

  async closeSpySession(projectId: string, sessionId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/spy/sessions/${encodeURIComponent(sessionId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  // Stage 6: Web Recorder Methods
  async startRecorderSession(projectId: string, payload: StartRecorderSessionPayload): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async getRecorderSession(projectId: string, sessionId: string): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}`, {
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async pauseRecorderSession(projectId: string, sessionId: string): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/pause`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async resumeRecorderSession(projectId: string, sessionId: string): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/resume`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async stopRecorderSession(projectId: string, sessionId: string): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/stop`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async navigateRecorderSession(projectId: string, sessionId: string, url: string): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/navigate`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ url }),
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async addRecorderAssertion(projectId: string, sessionId: string, payload: AddRecorderAssertionPayload): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/assertions`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async updateRecordedSteps(projectId: string, sessionId: string, payload: UpdateRecordedStepsPayload): Promise<WebRecorderSessionResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/steps`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<WebRecorderSessionResponse>(res);
  },

  async saveRecordedTestCase(projectId: string, sessionId: string, payload: SaveRecordedTestCasePayload): Promise<TestCase> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}/save-test-case`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestCase>(res);
  },

  async discardRecorderSession(projectId: string, sessionId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/recorder/sessions/${encodeURIComponent(sessionId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  // Stage 7: Test Suites & Sequential Execution APIs

  async listTestSuites(projectId: string): Promise<TestSuite[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestSuite[]>(res);
  },

  async getTestSuite(projectId: string, suiteId: string): Promise<TestSuite> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestSuite>(res);
  },

  async createTestSuite(projectId: string, payload: CreateTestSuitePayload): Promise<TestSuite> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestSuite>(res);
  },

  async updateTestSuite(projectId: string, suiteId: string, payload: UpdateTestSuitePayload): Promise<TestSuite> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestSuite>(res);
  },

  async deleteTestSuite(projectId: string, suiteId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  async duplicateTestSuite(projectId: string, suiteId: string): Promise<TestSuite> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/duplicate`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<TestSuite>(res);
  },

  async reorderTestCases(projectId: string, suiteId: string, payload: ReorderTestCasesPayload): Promise<TestSuite> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/reorder`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<TestSuite>(res);
  },

  async validateTestSuite(projectId: string, suiteId: string): Promise<SuiteValidationResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/validate`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteValidationResult>(res);
  },

  async startSuiteExecution(projectId: string, suiteId: string, payload?: StartSuiteExecutionPayload): Promise<SuiteExecutionResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/execute`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload || {}),
    });
    return handleResponse<SuiteExecutionResult>(res);
  },

  async getSuiteExecution(projectId: string, suiteId: string, executionId: string): Promise<SuiteExecutionResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/executions/${encodeURIComponent(executionId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteExecutionResult>(res);
  },

  async cancelSuiteExecution(projectId: string, suiteId: string, executionId: string, reason?: string): Promise<SuiteExecutionResult> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/executions/${encodeURIComponent(executionId)}/cancel`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ reason: reason || 'User cancellation request' }),
    });
    return handleResponse<SuiteExecutionResult>(res);
  },

  async listSuiteExecutions(projectId: string, suiteId: string): Promise<SuiteExecutionResult[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suites/${encodeURIComponent(suiteId)}/executions`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteExecutionResult[]>(res);
  },

  async listAllProjectSuiteExecutions(projectId: string): Promise<SuiteExecutionResult[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/suite-executions`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteExecutionResult[]>(res);
  },

  // Centralized Data Manager APIs
  async uploadDataset(
    projectId: string,
    file: File,
    format?: string,
    overwrite?: boolean
  ): Promise<DatasetUploadResponse> {
    const formData = new FormData();
    formData.append('file', file);
    if (format) {
      formData.append('format', format);
    }
    if (overwrite) {
      formData.append('overwrite', 'true');
    }

    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/import`, {
      method: 'POST',
      body: formData,
    });
    return handleResponse<DatasetUploadResponse>(res);
  },

  async listDatasets(projectId: string): Promise<DatasetMetadata[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<DatasetMetadata[]>(res);
  },

  async getDataset(projectId: string, datasetId: string): Promise<DatasetMetadata> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<DatasetMetadata>(res);
  },

  async getDatasetGrid(projectId: string, datasetId: string, page = 1, pageSize = 50): Promise<DatasetGridResponse> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/grid?page=${page}&pageSize=${pageSize}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<DatasetGridResponse>(res);
  },

  async saveDatasetEdits(
    projectId: string,
    datasetId: string,
    payload: SaveDatasetEditsRequest
  ): Promise<DatasetMetadata> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/save`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<DatasetMetadata>(res);
  },

  async downloadDataset(projectId: string, datasetId: string): Promise<Blob> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/download`, {
      method: 'GET',
    });
    if (!res.ok) {
      const err = await res.json().catch(() => ({ message: 'Download failed' }));
      throw new Error(err.message || 'Download failed');
    }
    return res.blob();
  },

  /**
   * Downloads the pre-packaged OpenAutomate browser extension ZIP archive.
   */
  async downloadExtensionZip(): Promise<Blob> {
    const res = await authFetch(`${BASE_URL}/downloads/openautomate-extension.zip`, {
      method: 'GET',
    });
    if (!res.ok) {
      let errorMessage = 'Failed to download extension package';
      try {
        const err = await res.json();
        if (err && err.message) errorMessage = err.message;
      } catch {
        // fallback
      }
      throw new ApiClientError(errorMessage, res.status);
    }
    return res.blob();
  },

  async deleteDataset(projectId: string, datasetId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  async listDatasetMappings(projectId: string, datasetId: string): Promise<DatasetVariableMapping[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/mappings`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<DatasetVariableMapping[]>(res);
  },

  async createDatasetMapping(
    projectId: string,
    datasetId: string,
    payload: CreateMappingRequest
  ): Promise<DatasetVariableMapping> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/mappings`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<DatasetVariableMapping>(res);
  },

  async updateDatasetMapping(
    projectId: string,
    datasetId: string,
    mappingId: string,
    payload: CreateMappingRequest
  ): Promise<DatasetVariableMapping> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/mappings/${encodeURIComponent(mappingId)}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<DatasetVariableMapping>(res);
  },

  async deleteDatasetMapping(projectId: string, datasetId: string, mappingId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/mappings/${encodeURIComponent(mappingId)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  async autoMatchDatasetColumns(
    projectId: string,
    datasetId: string,
    variables: string[]
  ): Promise<Record<string, string>> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/datasets/${encodeURIComponent(datasetId)}/mappings/auto-match`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(variables),
    });
    return handleResponse<Record<string, string>>(res);
  },

  // Stage 9E: Persistent Suite Scheduling APIs

  async listSchedules(projectId: string, suiteId?: string): Promise<SuiteSchedule[]> {
    const url = suiteId
      ? `${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules?suiteId=${encodeURIComponent(suiteId)}`
      : `${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules`;
    const res = await fetch(url, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteSchedule[]>(res);
  },

  async getSchedule(projectId: string, scheduleId: string): Promise<SuiteSchedule> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules/${encodeURIComponent(scheduleId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteSchedule>(res);
  },

  async createSchedule(projectId: string, payload: CreateSchedulePayload): Promise<SuiteSchedule> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<SuiteSchedule>(res);
  },

  async updateSchedule(projectId: string, scheduleId: string, payload: UpdateSchedulePayload): Promise<SuiteSchedule> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules/${encodeURIComponent(scheduleId)}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<SuiteSchedule>(res);
  },

  async toggleSchedule(projectId: string, scheduleId: string, enabled: boolean): Promise<SuiteSchedule> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules/${encodeURIComponent(scheduleId)}/toggle?enabled=${enabled}`, {
      method: 'PATCH',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<SuiteSchedule>(res);
  },

  async deleteSchedule(projectId: string, scheduleId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules/${encodeURIComponent(scheduleId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  async triggerSchedule(projectId: string, scheduleId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/schedules/${encodeURIComponent(scheduleId)}/trigger`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<void>(res);
  },

  // Stage 8C: Git Collaboration
  async getGitStatus(projectId: string): Promise<GitStatusResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/status`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitStatusResponse>(res);
  },

  async getGitHistory(projectId: string, maxCount = 50): Promise<GitCommitSummary[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/history?maxCount=${maxCount}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitCommitSummary[]>(res);
  },

  async getGitRevisions(projectId: string, maxCount = 50): Promise<string[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/revisions?maxCount=${maxCount}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<string[]>(res);
  },

  async getGitCommitDetails(projectId: string, sha: string): Promise<GitCommitDetail> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/commits/${encodeURIComponent(sha)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitCommitDetail>(res);
  },

  async revertGitCommit(projectId: string, sha: string, request?: GitRevertRequest): Promise<GitCommitSummary> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/commits/${encodeURIComponent(sha)}/revert`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: request ? JSON.stringify(request) : undefined,
    });
    return handleResponse<GitCommitSummary>(res);
  },

  async restoreGitToRevision(projectId: string, sha: string, request?: GitRestoreRequest): Promise<GitCommitSummary> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/commits/${encodeURIComponent(sha)}/restore`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: request ? JSON.stringify(request) : undefined,
    });
    return handleResponse<GitCommitSummary>(res);
  },

  async getGitDiff(projectId: string, oldSha?: string, newSha?: string): Promise<GitDiffEntry[]> {
    const query = new URLSearchParams();
    if (oldSha) query.set('oldSha', oldSha);
    if (newSha) query.set('newSha', newSha);
    const qs = query.toString() ? `?${query.toString()}` : '';

    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/diff${qs}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitDiffEntry[]>(res);
  },

  async getGitBranches(projectId: string): Promise<GitBranch[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/branches`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitBranch[]>(res);
  },

  async createGitBranch(projectId: string, branchName: string, startPointSha?: string): Promise<GitBranch> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/branches`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ name: branchName, startPoint: startPointSha }),
    });
    return handleResponse<GitBranch>(res);
  },

  async checkoutGitBranch(projectId: string, branchName: string, createBranch = false, startPoint?: string): Promise<GitBranch> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/branches/checkout`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ name: branchName, createBranch, startPoint }),
    });
    return handleResponse<GitBranch>(res);
  },

  async deleteGitBranch(projectId: string, branchName: string, force = false): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/branches/${encodeURIComponent(branchName)}?force=${force}`, {
      method: 'DELETE',
    });
    await handleResponse<void>(res);
  },

  async getGitRemotes(projectId: string): Promise<GitRemote[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/remotes`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitRemote[]>(res);
  },

  async addGitRemote(projectId: string, name: string, url: string): Promise<GitRemote> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/remotes`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ name, url }),
    });
    return handleResponse<GitRemote>(res);
  },

  async removeGitRemote(projectId: string, name: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/remotes/${encodeURIComponent(name)}`, {
      method: 'DELETE',
    });
    await handleResponse<void>(res);
  },

  async fetchGitRemote(projectId: string, payload?: { remote?: string; username?: string; token?: string }): Promise<GitPullResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/fetch`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload || {}),
    });
    return handleResponse<GitPullResponse>(res);
  },

  async pullGitRemote(projectId: string, payload?: { remote?: string; branch?: string; username?: string; token?: string }): Promise<GitPullResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/pull`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload || {}),
    });
    return handleResponse<GitPullResponse>(res);
  },

  async pushGitRemote(projectId: string, payload?: { remote?: string; branch?: string; force?: boolean; username?: string; token?: string }): Promise<GitPushResponse> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/push`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload || {}),
    });
    return handleResponse<GitPushResponse>(res);
  },

  async getGitConflicts(projectId: string): Promise<GitConflictFile[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/conflicts`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitConflictFile[]>(res);
  },

  async resolveGitConflict(projectId: string, payload: ResolveConflictPayload): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/conflicts/resolve`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    await handleResponse<void>(res);
  },

  async abortGitMerge(projectId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/conflicts/abort`, {
      method: 'POST',
    });
    await handleResponse<void>(res);
  },

  async initGit(projectId: string, initialBranch?: string): Promise<GitStatusResponse> {
    const query = initialBranch ? `?initialBranch=${encodeURIComponent(initialBranch)}` : '';
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/init${query}`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitStatusResponse>(res);
  },

  async getGitCredentials(projectId: string): Promise<GitCredentialsPreview> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/credentials`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<GitCredentialsPreview>(res);
  },

  async saveGitCredentials(projectId: string, payload: SaveGitCredentialsPayload): Promise<GitCredentialsPreview> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/credentials`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<GitCredentialsPreview>(res);
  },

  async deleteGitCredentials(projectId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/git/credentials`, {
      method: 'DELETE',
    });
    await handleResponse<void>(res);
  },

  async importProjectFromGit(payload: GitImportPayload): Promise<ProjectSummary> {
    const res = await fetch(`${BASE_URL}/projects/import/git`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectSummary>(res);
  },

  async importProjectFromZip(file: File, name: string, location?: string): Promise<ProjectSummary> {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('name', name);
    if (location) formData.append('location', location);

    const res = await fetch(`${BASE_URL}/projects/import/zip`, {
      method: 'POST',
      headers: {
        Accept: 'application/json',
      },
      body: formData,
    });
    return handleResponse<ProjectSummary>(res);
  },

  async getProjectMembers(projectId: string): Promise<ProjectMember[]> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/members`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    const data = await handleResponse<(ProjectMember & { id?: string })[]>(res);
    return data.map((m) => ({
      ...m,
      membershipId: m.membershipId || m.id || '',
    }));
  },

  async addProjectMember(projectId: string, payload: AddProjectMemberPayload): Promise<ProjectMember> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/members`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectMember>(res);
  },

  async updateProjectMemberRole(projectId: string, membershipId: string, payload: UpdateProjectMemberRolePayload): Promise<ProjectMember> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/members/${encodeURIComponent(membershipId)}`, {
      method: 'PATCH',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectMember>(res);
  },

  async removeProjectMember(projectId: string, membershipId: string): Promise<void> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/members/${encodeURIComponent(membershipId)}`, {
      method: 'DELETE',
    });
    await handleResponse<void>(res);
  },

  async transferProjectOwnership(projectId: string, payload: TransferProjectOwnershipPayload): Promise<ProjectMember> {
    const res = await fetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/transfer-ownership`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ProjectMember>(res);
  },

  // Platform Administration (Stage 8E10)
  async adminListUsers(search?: string, status?: string, page = 0, size = 20): Promise<AdminUserPageResponse> {
    const params = new URLSearchParams();
    if (search && search.trim()) params.append('search', search.trim());
    if (status && status !== 'ALL') params.append('status', status);
    params.append('page', String(page));
    params.append('size', String(size));

    const res = await authFetch(`${BASE_URL}/admin/users?${params.toString()}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<AdminUserPageResponse>(res);
  },

  async adminCreateUser(payload: CreateUserPayload): Promise<CreateUserResponse> {
    const res = await authFetch(`${BASE_URL}/admin/users`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<CreateUserResponse>(res);
  },

  async adminGetUser(userId: string): Promise<AdminUser> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<AdminUser>(res);
  },

  async adminUpdateUserProfile(userId: string, payload: UpdateUserProfilePayload): Promise<AdminUser> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}`, {
      method: 'PATCH',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<AdminUser>(res);
  },

  async adminDeleteUser(userId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}`, {
      method: 'DELETE',
      headers: { Accept: 'application/json' },
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  async adminUpdateUserStatus(userId: string, payload: UpdateUserStatusPayload): Promise<AdminUser> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}/status`, {
      method: 'PATCH',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<AdminUser>(res);
  },

  async adminUpdateUserRoles(userId: string, payload: { roles?: string[]; admin?: boolean }): Promise<AdminUser> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}/roles`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<AdminUser>(res);
  },

  async adminTransferDevAdmin(userId: string, reason: string): Promise<{ priorDevAdminId: string; newDevAdminId: string; message: string; transferredAt: string }> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}/transfer-dev-admin`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify({ reason }),
    });
    return handleResponse<{ priorDevAdminId: string; newDevAdminId: string; message: string; transferredAt: string }>(res);
  },

  async adminResetPassword(userId: string): Promise<ResetPasswordResponse> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}/reset-password`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ResetPasswordResponse>(res);
  },

  async adminUnlockAccount(userId: string): Promise<AdminUser> {
    const res = await authFetch(`${BASE_URL}/admin/users/${encodeURIComponent(userId)}/unlock`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<AdminUser>(res);
  },

  // Stage 8E11: Platform Project Governance Methods
  async adminListProjects(search?: string, ownerStatus?: string, page = 0, size = 15): Promise<AdminProjectPageResponse> {
    const params = new URLSearchParams();
    if (search && search.trim()) params.append('search', search.trim());
    if (ownerStatus && ownerStatus !== 'ALL') params.append('ownerStatus', ownerStatus);
    params.append('page', String(page));
    params.append('size', String(size));

    const res = await authFetch(`${BASE_URL}/admin/projects?${params.toString()}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<AdminProjectPageResponse>(res);
  },

  async adminGetProjectGovernance(projectId: string): Promise<AdminProjectSummary> {
    const res = await authFetch(`${BASE_URL}/admin/projects/${encodeURIComponent(projectId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<AdminProjectSummary>(res);
  },

  async adminGetProjectMembers(projectId: string, signal?: AbortSignal): Promise<AdminProjectMember[]> {
    const res = await authFetch(`${BASE_URL}/admin/projects/${encodeURIComponent(projectId)}/members`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal,
    });
    return handleResponse<AdminProjectMember[]>(res);
  },

  async adminTransferProjectOwnership(projectId: string, payload: AdminTransferOwnershipPayload): Promise<AdminTransferOwnershipResponse> {
    const res = await authFetch(`${BASE_URL}/admin/projects/${encodeURIComponent(projectId)}/transfer-ownership`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<AdminTransferOwnershipResponse>(res);
  },

  // Stage 8E12: Service Accounts
  async listServiceAccounts(projectId: string): Promise<ServiceAccount[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ServiceAccount[]>(res);
  },

  async createServiceAccount(projectId: string, payload: CreateServiceAccountPayload): Promise<ServiceAccount> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ServiceAccount>(res);
  },

  async getServiceAccount(projectId: string, saId: string): Promise<ServiceAccount> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ServiceAccount>(res);
  },

  async updateServiceAccount(projectId: string, saId: string, payload: UpdateServiceAccountPayload): Promise<ServiceAccount> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}`, {
      method: 'PATCH',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<ServiceAccount>(res);
  },

  async deleteServiceAccount(projectId: string, saId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  async listServiceAccountTokens(projectId: string, saId: string): Promise<ApiTokenSummary[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}/tokens`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ApiTokenSummary[]>(res);
  },

  async createServiceAccountToken(projectId: string, saId: string, payload: CreateApiTokenPayload): Promise<CreateApiTokenResponse> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}/tokens`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<CreateApiTokenResponse>(res);
  },

  async rotateServiceAccountToken(projectId: string, saId: string, tokenId: string, payload: RotateApiTokenPayload): Promise<CreateApiTokenResponse> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}/tokens/${encodeURIComponent(tokenId)}/rotate`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<CreateApiTokenResponse>(res);
  },

  async revokeServiceAccountToken(projectId: string, saId: string, tokenId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/service-accounts/${encodeURIComponent(saId)}/tokens/${encodeURIComponent(tokenId)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  // Stage 8E12: Personal Access Tokens
  async listPersonalTokens(): Promise<ApiTokenSummary[]> {
    const res = await authFetch(`${BASE_URL}/auth/tokens`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ApiTokenSummary[]>(res);
  },

  async createPersonalToken(payload: CreatePersonalTokenPayload): Promise<CreateApiTokenResponse> {
    const res = await authFetch(`${BASE_URL}/auth/tokens`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<CreateApiTokenResponse>(res);
  },

  async revokePersonalToken(tokenId: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/auth/tokens/${encodeURIComponent(tokenId)}`, {
      method: 'DELETE',
    });
    if (!res.ok) {
      await handleResponse<void>(res);
    }
  },

  // Execution Analytics & Metrics
  async getProjectExecutionAnalytics(
    projectId: string,
    timeRange: string = '7d',
    from?: string,
    to?: string
  ): Promise<ProjectExecutionAnalyticsResponse> {
    const params = new URLSearchParams();
    if (timeRange) params.append('timeRange', timeRange);
    if (from) params.append('from', from);
    if (to) params.append('to', to);
    const queryString = params.toString() ? `?${params.toString()}` : '';
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/analytics/executions${queryString}`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<ProjectExecutionAnalyticsResponse>(res);
  },

  async getTestCaseAnalyticsHistory(
    projectId: string,
    testCaseId: string,
    timeRange: string = '7d',
    from?: string,
    to?: string
  ): Promise<EntityHistoricalAnalyticsResponse> {
    const params = new URLSearchParams();
    if (timeRange) params.append('timeRange', timeRange);
    if (from) params.append('from', from);
    if (to) params.append('to', to);
    const queryString = params.toString() ? `?${params.toString()}` : '';
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/analytics/test-cases/${encodeURIComponent(testCaseId)}${queryString}`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<EntityHistoricalAnalyticsResponse>(res);
  },

  async getSuiteAnalyticsHistory(
    projectId: string,
    suiteId: string,
    timeRange: string = '7d',
    from?: string,
    to?: string
  ): Promise<EntityHistoricalAnalyticsResponse> {
    const params = new URLSearchParams();
    if (timeRange) params.append('timeRange', timeRange);
    if (from) params.append('from', from);
    if (to) params.append('to', to);
    const queryString = params.toString() ? `?${params.toString()}` : '';
    const res = await authFetch(
      `${BASE_URL}/projects/${encodeURIComponent(projectId)}/analytics/suites/${encodeURIComponent(suiteId)}${queryString}`,
      {
        method: 'GET',
        headers: { Accept: 'application/json' },
      }
    );
    return handleResponse<EntityHistoricalAnalyticsResponse>(res);
  },

  // Milestone 12 Phase 2: Administrator Audit Explorer
  async queryAuditEvents(params?: AuditQueryParams, signal?: AbortSignal): Promise<AuditPageResponse> {
    const qp = new URLSearchParams();
    if (params?.from) qp.append('from', params.from);
    if (params?.to) qp.append('to', params.to);
    if (params?.actor && params.actor.trim()) qp.append('actor', params.actor.trim());
    if (params?.eventType && params.eventType.trim()) qp.append('eventType', params.eventType.trim());
    if (params?.projectId && params.projectId.trim()) qp.append('projectId', params.projectId.trim());
    if (params?.page !== undefined) qp.append('page', String(params.page));
    if (params?.size !== undefined) qp.append('size', String(params.size));

    const queryString = qp.toString() ? `?${qp.toString()}` : '';
    const res = await authFetch(`${BASE_URL}/admin/audit-events${queryString}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal,
    });
    return handleResponse<AuditPageResponse>(res);
  },

  async exportAuditEventsCsv(params?: AuditQueryParams): Promise<Blob> {
    const qp = new URLSearchParams();
    if (params?.from) qp.append('from', params.from);
    if (params?.to) qp.append('to', params.to);
    if (params?.actor && params.actor.trim()) qp.append('actor', params.actor.trim());
    if (params?.eventType && params.eventType.trim()) qp.append('eventType', params.eventType.trim());
    if (params?.projectId && params.projectId.trim()) qp.append('projectId', params.projectId.trim());

    const queryString = qp.toString() ? `?${qp.toString()}` : '';
    const res = await authFetch(`${BASE_URL}/admin/audit-events/export${queryString}`, {
      method: 'GET',
      headers: { Accept: 'text/csv' },
    });
    if (!res.ok) {
      let errorMessage = `Request failed with status ${res.status}`;
      try {
        const err = await res.json();
        if (err && err.message) errorMessage = err.message;
      } catch {
        // Fallback to default
      }
      throw new ApiClientError(errorMessage, res.status);
    }
    return res.blob();
  },

  // Milestone 12 Phase 3: Workspace Maintenance & Quarantine Management
  async listOrphanedDirectories(): Promise<OrphanedDirectoryInfo[]> {
    const res = await authFetch(`${BASE_URL}/admin/maintenance/orphaned-directories`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<OrphanedDirectoryInfo[]>(res);
  },

  async quarantineOrphanedDirectory(dirName: string): Promise<QuarantineResult> {
    const res = await authFetch(`${BASE_URL}/admin/maintenance/orphaned-directories/${encodeURIComponent(dirName)}/quarantine`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<QuarantineResult>(res);
  },

  async listQuarantinedDirectories(page: number = 0, size: number = 25): Promise<QuarantinedPageResponse> {
    const qp = new URLSearchParams();
    qp.append('page', String(page));
    qp.append('size', String(size));
    const res = await authFetch(`${BASE_URL}/admin/maintenance/quarantined-directories?${qp.toString()}`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<QuarantinedPageResponse>(res);
  },

  async purgeQuarantinedDirectory(quarantineId: string, confirmation: string): Promise<void> {
    const payload: PurgeQuarantinePayload = { confirmation };
    const res = await authFetch(`${BASE_URL}/admin/maintenance/quarantined-directories/${encodeURIComponent(quarantineId)}`, {
      method: 'DELETE',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<void>(res);
  },

  async getSystemTelemetry(): Promise<import('../types/metrics').SystemTelemetryResponse> {
    const res = await authFetch(`${BASE_URL}/admin/metrics`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<import('../types/metrics').SystemTelemetryResponse>(res);
  },

  async triggerGarbageCollection(): Promise<import('../types/metrics').ManualGcResult> {
    const res = await authFetch(`${BASE_URL}/admin/metrics/gc`, {
      method: 'POST',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<import('../types/metrics').ManualGcResult>(res);
  },

  async getEmailSettings(): Promise<import('../types/auth').EmailSettingsResponse> {
    const res = await authFetch(`${BASE_URL}/admin/email-settings`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<import('../types/auth').EmailSettingsResponse>(res);
  },

  async updateEmailSettings(
    payload: import('../types/auth').UpdateEmailSettingsPayload,
  ): Promise<import('../types/auth').EmailSettingsResponse> {
    const res = await authFetch(`${BASE_URL}/admin/email-settings`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<import('../types/auth').EmailSettingsResponse>(res);
  },

  async sendTestEmail(
    payload: import('../types/auth').TestEmailSettingsPayload,
  ): Promise<import('../types/auth').TestEmailSettingsResponse> {
    const res = await authFetch(`${BASE_URL}/admin/email-settings/test`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    });
    return handleResponse<import('../types/auth').TestEmailSettingsResponse>(res);
  },

  async listProjectResources(projectId: string): Promise<ProjectResource[]> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/resources`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
    });
    return handleResponse<ProjectResource[]>(res);
  },

  async uploadProjectResource(projectId: string, file: File, subpath?: string): Promise<ProjectResource> {
    const formData = new FormData();
    formData.append('file', file);
    if (subpath && subpath.trim()) {
      formData.append('subpath', subpath.trim());
    }
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/resources`, {
      method: 'POST',
      body: formData,
    });
    return handleResponse<ProjectResource>(res);
  },

  async deleteProjectResource(projectId: string, relativePath: string): Promise<void> {
    const res = await authFetch(`${BASE_URL}/projects/${encodeURIComponent(projectId)}/resources?path=${encodeURIComponent(relativePath)}`, {
      method: 'DELETE',
    });
    return handleResponse<void>(res);
  },

  getProjectResourceDownloadUrl(projectId: string, relativePath: string): string {
    return `${BASE_URL}/projects/${encodeURIComponent(projectId)}/resources/download?path=${encodeURIComponent(relativePath)}`;
  },
};



