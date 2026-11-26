import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { TestCase, TestObjectSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listTestCases: vi.fn(),
    getTestCase: vi.fn(),
    createTestCase: vi.fn(),
    updateTestCase: vi.fn(),
    deleteTestCase: vi.fn(),
    duplicateTestCase: vi.fn(),
    validateDraft: vi.fn(),
    listObjects: vi.fn(),
    startExecution: vi.fn(),
    getExecution: vi.fn(),
    listExecutions: vi.fn(),
    listDatasets: vi.fn().mockResolvedValue([]),
    listDatasetMappings: vi.fn().mockResolvedValue([]),
    autoMatchDatasetColumns: vi.fn().mockResolvedValue({}),
    getDatasetGrid: vi.fn().mockResolvedValue(null),
    getExecutionJsonReportUrl: vi.fn(),
    getExecutionHtmlReportUrl: vi.fn(),
    getExecutionScreenshotUrl: vi.fn(),
    getExecutionTraceUrl: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockObjects: TestObjectSummary[] = [
  {
    id: 'obj-1',
    name: 'submit_button',
    description: 'Submit Button',
    category: 'BUTTON',
    locatorsCount: 1,
    primaryStrategy: 'CSS',
    primaryValue: '#submit-btn',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
];

describe('TestCaseEditor Phase 10 - Advanced Browser Capabilities', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.listObjects as any).mockResolvedValue(mockObjects);
    (api.validateDraft as any).mockResolvedValue({ isValid: true, errors: [], warnings: [] });
  });

  it('authors MOCK_NETWORK_RESPONSE step with custom parameters and serializes correctly on save', async () => {
    const existingTc: TestCase = {
      schemaVersion: '2.0',
      id: 'tc-phase10-1',
      name: 'Network Mocking Suite',
      description: 'Tests network stubbing',
      tags: ['phase10', 'mock'],
      createdAt: '2026-11-20T10:00:00Z',
      updatedAt: '2026-11-20T10:00:00Z',
      nodes: [
        {
          id: 'step-1',
          nodeType: 'ACTION',
          name: 'Intercept User Profile API',
          action: 'MOCK_NETWORK_RESPONSE',
          parameters: {
            urlPattern: '**/api/v1/profile',
            httpMethod: 'GET',
            statusCode: 200,
            contentType: 'application/json',
            responseBody: '{"id": 42, "name": "Antigravity"}',
          },
        },
      ],
    };

    (api.getTestCase as any).mockResolvedValue(existingTc);
    (api.updateTestCase as any).mockResolvedValue({ ...existingTc, name: 'Network Mocking Suite Updated' });

    render(
      <TestCaseEditor
        projectId="proj-p10"
        testCaseId="tc-phase10-1"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue('Network Mocking Suite')).toBeInTheDocument();
    });

    // Verify Action dropdown displays Mock Network Response
    const actionSelect = screen.getByDisplayValue('Mock Network Response');
    expect(actionSelect).toBeInTheDocument();

    // Verify Target Web Object selector is NOT rendered for MOCK_NETWORK_RESPONSE
    expect(screen.queryByText(/Target Web Object/i)).not.toBeInTheDocument();

    // Verify parameter form fields
    const urlInput = screen.getByDisplayValue('**/api/v1/profile');
    const methodSelect = screen.getByDisplayValue('GET');
    const statusInput = screen.getByDisplayValue('200');
    const contentTypeInput = screen.getByDisplayValue('application/json');
    const bodyTextarea = screen.getByDisplayValue('{"id": 42, "name": "Antigravity"}');

    expect(urlInput).toBeInTheDocument();
    expect(methodSelect).toBeInTheDocument();
    expect(statusInput).toBeInTheDocument();
    expect(contentTypeInput).toBeInTheDocument();
    expect(bodyTextarea).toBeInTheDocument();

    // Mutate parameters
    fireEvent.change(urlInput, { target: { value: '**/api/v2/user/*' } });
    fireEvent.change(methodSelect, { target: { value: 'POST' } });
    fireEvent.change(statusInput, { target: { value: '201' } });
    fireEvent.change(contentTypeInput, { target: { value: 'application/json; charset=utf-8' } });
    fireEvent.change(bodyTextarea, { target: { value: '{"status": "created", "id": 100}' } });

    // Save test case
    const saveButton = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveButton);

    await waitFor(() => {
      expect(api.updateTestCase).toHaveBeenCalledWith(
        'proj-p10',
        'tc-phase10-1',
        expect.objectContaining({
          nodes: expect.arrayContaining([
            expect.objectContaining({
              nodeType: 'ACTION',
              action: 'MOCK_NETWORK_RESPONSE',
              parameters: expect.objectContaining({
                urlPattern: '**/api/v2/user/*',
                httpMethod: 'POST',
                statusCode: 201,
                contentType: 'application/json; charset=utf-8',
                responseBody: '{"status": "created", "id": 100}',
              }),
            }),
          ]),
        })
      );
    });
  });

  it('authors GRANT_PERMISSIONS step with permission checkboxes and origin scope', async () => {
    const existingTc: TestCase = {
      schemaVersion: '2.0',
      id: 'tc-phase10-2',
      name: 'Permissions Suite',
      tags: ['phase10'],
      createdAt: '2026-11-20T10:00:00Z',
      updatedAt: '2026-11-20T10:00:00Z',
      nodes: [
        {
          id: 'step-1',
          nodeType: 'ACTION',
          name: 'Grant Location and Notification Permissions',
          action: 'GRANT_PERMISSIONS',
          parameters: {
            permissions: ['geolocation'],
            origin: 'https://test.openautomate.io',
          },
        },
      ],
    };

    (api.getTestCase as any).mockResolvedValue(existingTc);
    (api.updateTestCase as any).mockResolvedValue(existingTc);

    render(
      <TestCaseEditor
        projectId="proj-p10"
        testCaseId="tc-phase10-2"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue('Permissions Suite')).toBeInTheDocument();
    });

    // Verify Action dropdown displays Grant Permissions
    expect(screen.getByDisplayValue('Grant Permissions')).toBeInTheDocument();

    // Verify Target Web Object selector is NOT rendered
    expect(screen.queryByText(/Target Web Object/i)).not.toBeInTheDocument();

    // Verify Geolocation is checked
    const geoCheckbox = screen.getByLabelText(/Geolocation/i);
    expect(geoCheckbox).toBeChecked();

    // Check Notifications and Camera
    const notifCheckbox = screen.getByLabelText(/Notifications/i);
    const cameraCheckbox = screen.getByLabelText(/Camera/i);
    expect(notifCheckbox).not.toBeChecked();

    fireEvent.click(notifCheckbox);
    expect(notifCheckbox).toBeChecked();

    fireEvent.click(cameraCheckbox);
    expect(cameraCheckbox).toBeChecked();

    // Update origin
    const originInput = screen.getByDisplayValue('https://test.openautomate.io');
    fireEvent.change(originInput, { target: { value: 'https://secured.openautomate.io' } });

    // Save test case
    const saveButton = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveButton);

    await waitFor(() => {
      expect(api.updateTestCase).toHaveBeenCalledWith(
        'proj-p10',
        'tc-phase10-2',
        expect.objectContaining({
          nodes: expect.arrayContaining([
            expect.objectContaining({
              nodeType: 'ACTION',
              action: 'GRANT_PERMISSIONS',
              parameters: expect.objectContaining({
                permissions: expect.arrayContaining(['geolocation', 'notifications', 'camera']),
                origin: 'https://secured.openautomate.io',
              }),
            }),
          ]),
        })
      );
    });
  });

  it('authors CLEAR_NETWORK_MOCKS and CLEAR_PERMISSIONS without requiring target web object selector', async () => {
    const existingTc: TestCase = {
      schemaVersion: '2.0',
      id: 'tc-phase10-3',
      name: 'Reset Capabilities Suite',
      tags: ['phase10'],
      createdAt: '2026-11-20T10:00:00Z',
      updatedAt: '2026-11-20T10:00:00Z',
      nodes: [
        {
          id: 'step-1',
          nodeType: 'ACTION',
          name: 'Clear Active Mocks',
          action: 'CLEAR_NETWORK_MOCKS',
          parameters: {
            urlPattern: '**/api/**',
          },
        },
        {
          id: 'step-2',
          nodeType: 'ACTION',
          name: 'Clear All Granted Permissions',
          action: 'CLEAR_PERMISSIONS',
          parameters: {},
        },
      ],
    };

    (api.getTestCase as any).mockResolvedValue(existingTc);
    (api.updateTestCase as any).mockResolvedValue(existingTc);

    render(
      <TestCaseEditor
        projectId="proj-p10"
        testCaseId="tc-phase10-3"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByDisplayValue('Reset Capabilities Suite')).toBeInTheDocument();
    });

    // Both CLEAR_NETWORK_MOCKS and CLEAR_PERMISSIONS must NOT render Target Web Object selector
    expect(screen.queryByText(/Target Web Object/i)).not.toBeInTheDocument();

    // Verify Clear Network Mocks renders URL pattern input
    expect(screen.getByDisplayValue('**/api/**')).toBeInTheDocument();

    // Verify Clear Permissions renders explanation banner
    expect(screen.getByText(/Reset Browser Permissions/i)).toBeInTheDocument();

    // Save test case
    const saveButton = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveButton);

    await waitFor(() => {
      expect(api.updateTestCase).toHaveBeenCalledWith(
        'proj-p10',
        'tc-phase10-3',
        expect.objectContaining({
          nodes: expect.arrayContaining([
            expect.objectContaining({
              nodeType: 'ACTION',
              action: 'CLEAR_NETWORK_MOCKS',
              parameters: expect.objectContaining({ urlPattern: '**/api/**' }),
            }),
            expect.objectContaining({
              nodeType: 'ACTION',
              action: 'CLEAR_PERMISSIONS',
            }),
          ]),
        })
      );
    });
  });
});
