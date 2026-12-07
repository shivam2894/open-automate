import type { Page, Route } from '@playwright/test';

export const E2E_TEST_EMAIL = 'e2e-admin@openautomate.local';
export const E2E_TEST_PASSWORD = 'e2e-test-pass-123';

export interface MockApiOptions {
  initiallyAuthenticated?: boolean;
  projectsStatusOverride?: number;
}

export interface MockExecutionSummary {
  executionId: string;
  projectId: string;
  testCaseId: string;
  testCaseName: string;
  status: string;
  browser?: string;
  durationMs: number;
  passedSteps: number;
  totalSteps: number;
  startTime: string;
  errorMessage?: string;
}

export interface MockApiController {
  setAuthenticated: (value: boolean) => void;
  setProjectsStatusOverride: (status?: number) => void;
  setExecutionsOverride: (opts: {
    items?: MockExecutionSummary[];
    status?: number;
    delayMs?: number;
  }) => void;
  setExecutionDetailStatusOverride: (status?: number) => void;
  getPageErrors: () => Error[];
}

const TEST_USER = {
  id: 'e2e-user-1',
  email: E2E_TEST_EMAIL,
  fullName: 'E2E Dev Admin',
  roles: ['ROLE_ADMIN', 'ROLE_DEV_ADMIN'],
  status: 'ACTIVE',
  mustChangePassword: false,
  lastLoginAt: null,
};

const TEST_PROJECTS = [
  {
    id: 'proj-1',
    name: 'Checkout Regression Suite',
    description: 'Deterministic E2E fixture project for browser verification',
    testCasesCount: 1,
    objectsCount: 1,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  },
];

const TEST_CASES = [
  {
    id: 'tc-1',
    name: 'Verify Login Navigation',
    description: 'Fixture test case',
    tags: ['smoke'],
    schemaVersion: '2.0',
    nodes: [
      {
        id: 'node-1',
        nodeType: 'ACTION',
        name: 'Open Home Page',
        action: 'OPEN_URL',
        parameters: { url: 'https://example.test' },
      },
    ],
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  },
];

const TEST_OBJECTS = [
  {
    id: 'obj-1',
    name: 'btn_submit',
    description: 'Submit button',
    category: 'BUTTON',
    locatorsCount: 1,
    primaryStrategy: 'TEST_ID',
    primaryValue: 'submit-btn',
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  },
];

const TEST_EXECUTIONS: MockExecutionSummary[] = [
  {
    executionId: 'exec-1',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Verify Login Navigation',
    status: 'PASSED',
    browser: 'CHROMIUM',
    durationMs: 420,
    passedSteps: 1,
    totalSteps: 1,
    startTime: '2026-12-01T10:00:00Z',
  },
  {
    executionId: 'exec-2',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Checkout Submit Flow',
    status: 'FAILED',
    browser: 'CHROMIUM',
    durationMs: 1850,
    passedSteps: 1,
    totalSteps: 2,
    startTime: '2026-12-01T10:05:00Z',
    errorMessage: 'Element #checkout-btn not found within 5000ms',
  },
  {
    executionId: 'exec-3',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Payment Timeout Fallback',
    status: 'FAILED',
    browser: 'CHROMIUM',
    durationMs: 900,
    passedSteps: 0,
    totalSteps: 1,
    startTime: '2026-12-01T10:06:00Z',
  },
  {
    executionId: 'exec-4',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Active Smoke Run',
    status: 'RUNNING',
    browser: 'CHROMIUM',
    durationMs: 0,
    passedSteps: 0,
    totalSteps: 2,
    startTime: '2026-12-01T10:07:00Z',
  },
  {
    executionId: 'exec-5',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Queued Nightly Run',
    status: 'QUEUED',
    browser: 'CHROMIUM',
    durationMs: 0,
    passedSteps: 0,
    totalSteps: 2,
    startTime: '2026-12-01T10:08:00Z',
  },
  {
    executionId: 'exec-6',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Aborted Draft Run',
    status: 'CANCELLED',
    browser: 'CHROMIUM',
    durationMs: 150,
    passedSteps: 0,
    totalSteps: 2,
    startTime: '2026-12-01T10:09:00Z',
  },
];

const TEST_EXECUTION_DETAILS: Record<string, unknown> = {
  'exec-1': {
    executionId: 'exec-1',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Verify Login Navigation',
    status: 'PASSED',
    durationMs: 420,
    totalSteps: 1,
    passedSteps: 1,
    failedSteps: 0,
    stepResults: [
      {
        invocationId: 'inv-1',
        authoredNodeId: 'node-1',
        nodeType: 'ACTION',
        stepId: 'node-1',
        stepIndex: 1,
        stepName: 'Open Home Page',
        action: 'OPEN_URL',
        status: 'PASSED',
        durationMs: 420,
      },
    ],
  },
  'exec-2': {
    executionId: 'exec-2',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Checkout Submit Flow',
    status: 'FAILED',
    durationMs: 1850,
    totalSteps: 2,
    passedSteps: 1,
    failedSteps: 1,
    errorMessage: 'Element #checkout-btn not found within 5000ms',
    stepResults: [
      {
        invocationId: 'inv-2-1',
        authoredNodeId: 'node-1',
        nodeType: 'ACTION',
        stepId: 'node-1',
        stepIndex: 1,
        stepName: 'Open Cart Page',
        action: 'OPEN_URL',
        status: 'PASSED',
        durationMs: 350,
      },
      {
        invocationId: 'inv-2-2',
        authoredNodeId: 'node-2',
        nodeType: 'ACTION',
        stepId: 'node-2',
        stepIndex: 2,
        stepName: 'Click Checkout',
        action: 'CLICK',
        status: 'FAILED',
        durationMs: 1500,
        errorMessage: 'Element #checkout-btn not found within 5000ms',
      },
    ],
  },
  'exec-3': {
    executionId: 'exec-3',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Payment Timeout Fallback',
    status: 'FAILED',
    durationMs: 900,
    totalSteps: 1,
    passedSteps: 0,
    failedSteps: 1,
    stepResults: [
      {
        invocationId: 'inv-3-1',
        authoredNodeId: 'node-1',
        nodeType: 'ACTION',
        stepId: 'node-1',
        stepIndex: 1,
        stepName: 'Submit Payment',
        action: 'CLICK',
        status: 'FAILED',
        durationMs: 900,
      },
    ],
  },
};

const TEST_GRID_WORKERS = [
  {
    workerId: 'worker-e2e-1',
    hostname: 'e2e-worker-01',
    status: 'ONLINE',
    browserEngines: ['CHROMIUM'],
    maxConcurrentSlots: 4,
    activeSlots: 1,
    lastHeartbeatAt: '2026-12-01T10:00:00Z',
    registeredAt: '2026-12-01T09:00:00Z',
  },
];

const TEST_GRID_QUEUE = [
  {
    queueId: 'q-e2e-1',
    executionId: 'exec-queued-1',
    projectId: 'proj-1',
    priority: 5,
    requiredBrowserEngine: 'CHROMIUM',
    status: 'QUEUED',
    attempts: 0,
    maxAttempts: 3,
    nextVisibleAt: '2026-12-01T10:05:00Z',
    enqueuedAt: '2026-12-01T10:00:00Z',
  },
];

const TEST_DLQ_RECORDS = [
  {
    id: 'dlq-1',
    originalMessageId: 'msg-101',
    exchangeName: 'openautomate.execution',
    routingKey: 'execution.dispatch',
    status: 'PENDING',
    failureReason: 'Fixture timeout during dispatch',
    payloadSha256: 'abc123def456',
    createdAt: '2026-12-01T10:00:00Z',
    updatedAt: '2026-12-01T10:00:00Z',
  },
];

function fulfillJson(route: Route, body: unknown, status = 200): Promise<void> {
  return route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(body),
  });
}

export async function installMockApi(
  page: Page,
  options: MockApiOptions = {}
): Promise<MockApiController> {
  let authenticated = options.initiallyAuthenticated ?? false;
  let projectsStatusOverride = options.projectsStatusOverride;
  let executionsItemsOverride: MockExecutionSummary[] | undefined;
  let executionsStatusOverride: number | undefined;
  let executionsDelayMs = 0;
  let executionDetailStatusOverride: number | undefined;
  const pageErrors: Error[] = [];

  page.on('pageerror', (err) => {
    pageErrors.push(err);
  });

  await page.route('**/api/v1/**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const method = request.method().toUpperCase();

    if (path === '/api/v1/auth/csrf') {
      return fulfillJson(route, { token: 'e2e-csrf-token' });
    }

    if (path === '/api/v1/auth/me') {
      if (!authenticated) {
        return fulfillJson(route, { message: 'Not authenticated' }, 401);
      }
      return fulfillJson(route, TEST_USER);
    }

    if (path === '/api/v1/auth/login' && method === 'POST') {
      const payload = request.postDataJSON() as { email?: string; password?: string } | null;
      if (payload?.email === E2E_TEST_EMAIL && payload?.password === E2E_TEST_PASSWORD) {
        authenticated = true;
        return fulfillJson(route, TEST_USER);
      }
      return fulfillJson(route, { message: 'Invalid email or password.' }, 401);
    }

    if (path === '/api/v1/auth/logout' && method === 'POST') {
      authenticated = false;
      return route.fulfill({ status: 204 });
    }

    if (path === '/api/v1/projects' && method === 'GET') {
      if (projectsStatusOverride) {
        const status = projectsStatusOverride;
        return fulfillJson(
          route,
          { message: status === 401 ? 'Session expired' : 'Forbidden resource' },
          status
        );
      }
      return fulfillJson(route, TEST_PROJECTS);
    }

    if (path === '/api/v1/projects' && method === 'POST') {
      const payload = request.postDataJSON() as { name?: string; description?: string } | null;
      return fulfillJson(
        route,
        {
          id: 'proj-e2e-created',
          name: payload?.name || 'E2E Created Project',
          description: payload?.description || '',
          testCasesCount: 0,
          objectsCount: 0,
          createdAt: '2026-12-01T00:00:00Z',
          updatedAt: '2026-12-01T00:00:00Z',
        },
        201
      );
    }

    if (path === '/api/v1/projects/proj-1') {
      return fulfillJson(route, {
        ...TEST_PROJECTS[0],
        testCases: TEST_CASES,
        objects: TEST_OBJECTS,
      });
    }

    if (path === '/api/v1/projects/proj-1/test-cases') {
      return fulfillJson(route, TEST_CASES);
    }

    if (path === '/api/v1/projects/proj-1/test-cases/tc-1') {
      return fulfillJson(route, TEST_CASES[0]);
    }

    if (path === '/api/v1/projects/proj-1/objects') {
      return fulfillJson(route, TEST_OBJECTS);
    }

    if (path === '/api/v1/projects/proj-1/executions') {
      if (executionsDelayMs > 0) {
        await new Promise((r) => setTimeout(r, executionsDelayMs));
      }
      if (executionsStatusOverride) {
        return fulfillJson(route, { message: 'Execution history unavailable' }, executionsStatusOverride);
      }
      return fulfillJson(route, executionsItemsOverride ?? TEST_EXECUTIONS);
    }

    if (path.startsWith('/api/v1/projects/proj-1/executions/')) {
      const rest = path.replace('/api/v1/projects/proj-1/executions/', '');
      if (rest.includes('/artifacts') || rest.includes('/console-logs')) {
        return fulfillJson(route, []);
      }
      if (executionDetailStatusOverride) {
        return fulfillJson(route, { message: 'Execution result not found' }, executionDetailStatusOverride);
      }
      const detail = TEST_EXECUTION_DETAILS[rest];
      if (!detail) {
        return fulfillJson(route, { message: 'Execution result not found' }, 404);
      }
      return fulfillJson(route, detail);
    }

    if (path === '/api/v1/admin/grid/workers') {
      return fulfillJson(route, TEST_GRID_WORKERS);
    }

    if (path === '/api/v1/admin/grid/queue') {
      return fulfillJson(route, TEST_GRID_QUEUE);
    }

    if (path === '/api/v1/admin/dlq/records') {
      return fulfillJson(route, TEST_DLQ_RECORDS);
    }

    if (path === '/api/v1/admin/logs/query') {
      return fulfillJson(route, {
        content: [],
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 0,
      });
    }

    if (method === 'GET') {
      return fulfillJson(route, []);
    }

    return fulfillJson(route, {});
  });

  return {
    setAuthenticated: (value: boolean) => {
      authenticated = value;
    },
    setProjectsStatusOverride: (status?: number) => {
      projectsStatusOverride = status;
    },
    setExecutionsOverride: (opts) => {
      executionsItemsOverride = opts.items;
      executionsStatusOverride = opts.status;
      executionsDelayMs = opts.delayMs ?? 0;
    },
    setExecutionDetailStatusOverride: (status?: number) => {
      executionDetailStatusOverride = status;
    },
    getPageErrors: () => pageErrors,
  };
}
