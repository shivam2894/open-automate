import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { TestSuiteEditorModal } from '../components/suites/TestSuiteEditorModal';
import { DatasetManagementSection } from '../components/data/DatasetManagementSection';
import { api, ApiClientError } from '../api/client';
import { TestSuite, DatasetMetadata, DatasetVariableMapping } from '../types';

vi.mock('../api/client', () => {
  class MockApiClientError extends Error {
    status: number;
    details?: any;
    apiError?: { message: string; details?: any };
    constructor(msg: string, status: number, details?: any) {
      super(msg);
      this.status = status;
      this.details = details;
      this.apiError = { message: msg, details };
    }
  }

  return {
    api: {
      listTestCases: vi.fn(),
      getTestSuite: vi.fn(),
      createTestSuite: vi.fn(),
      updateTestSuite: vi.fn(),
      validateDataset: vi.fn(),
      uploadDataset: vi.fn(),
      listDatasets: vi.fn(),
      getDataset: vi.fn(),
      getDatasetGrid: vi.fn(),
      saveDatasetEdits: vi.fn(),
      downloadDataset: vi.fn(),
      deleteDataset: vi.fn(),
      previewDataset: vi.fn(),
      listDatasetMappings: vi.fn(),
      createDatasetMapping: vi.fn(),
      updateDatasetMapping: vi.fn(),
      deleteDatasetMapping: vi.fn(),
      autoMatchDatasetColumns: vi.fn(),
    },
    ApiClientError: MockApiClientError,
  };
});

describe('Centralized Data Manager Frontend Tests', () => {
  const mockSuite: TestSuite = {
    schemaVersion: '1.0',
    id: 'suite-upload-test',
    name: 'Upload Test Suite',
    description: 'Suite for testing dataset uploads',
    tags: ['data-driven'],
    failurePolicy: 'CONTINUE_ON_FAILURE',
    browserMode: 'ISOLATED',
    testCasesCount: 1,
    testCases: [
      { id: 'l-1', testCaseId: 'tc-1', testCaseName: 'Login Test', order: 1, exists: true },
    ],
    createdAt: '2026-10-25T00:00:00Z',
    updatedAt: '2026-10-25T00:00:00Z',
  };

  const mockDatasets: DatasetMetadata[] = [
    {
      id: 'ds-1',
      projectId: 'proj-1',
      name: 'users.csv',
      format: 'CSV',
      sizeBytes: 2048,
      rowCount: 10,
      columns: ['username', 'password', 'role'],
      sha256: 'a1b2c3d4e5f678901234567890abcdef',
      version: 1,
      createdAt: '2026-10-25T01:00:00Z',
      updatedAt: '2026-10-25T01:00:00Z',
    },
    {
      id: 'ds-2',
      projectId: 'proj-1',
      name: 'orders.json',
      format: 'JSON',
      sizeBytes: 4096,
      rowCount: 25,
      columns: ['orderId', 'amount', 'status'],
      sha256: 'b2c3d4e5f6a178901234567890abcdef',
      version: 1,
      createdAt: '2026-10-25T01:30:00Z',
      updatedAt: '2026-10-25T01:30:00Z',
    },
  ];

  const mockMappings: DatasetVariableMapping[] = [
    {
      id: 'map-1',
      datasetId: 'ds-1',
      name: 'Auth Mapping',
      isDefault: true,
      rules: { username: 'username', password: 'password' },
      createdAt: '2026-10-25T01:00:00Z',
      updatedAt: '2026-10-25T01:00:00Z',
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe('TestSuiteEditorModal - Centralized Dataset Selection Workflow', () => {
    it('loads available datasets and allows attaching a dataset to a test case', async () => {
      vi.mocked(api.listTestCases).mockResolvedValue([
        { id: 'tc-1', name: 'Login Test', description: '', tags: [], stepCount: 2, createdAt: '', updatedAt: '' },
      ]);
      vi.mocked(api.getTestSuite).mockResolvedValue(mockSuite);
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);
      vi.mocked(api.listDatasetMappings).mockResolvedValue(mockMappings);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-upload-test"
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByDisplayValue('Upload Test Suite')).toBeInTheDocument();
      });

      // Expand Data Provider drawer
      const dpButton = screen.getByRole('button', { name: /Data Provider/i });
      fireEvent.click(dpButton);

      await waitFor(() => {
        expect(screen.getByText('Data-Driven Test Configuration')).toBeInTheDocument();
      });

      // Select dataset from dropdown
      const select = screen.getByDisplayValue('-- Choose a Dataset --');
      fireEvent.change(select, { target: { value: 'ds-1' } });

      await waitFor(() => {
        expect(screen.getAllByText(/users\.csv/i).length).toBeGreaterThan(0);
        expect(screen.getAllByText(/10 rows/i).length).toBeGreaterThan(0);
        expect(screen.getByText(/3 columns/i)).toBeInTheDocument();
      });
    });

    it('detaches an attached dataset by disabling data provider', async () => {
      const suiteWithDp: TestSuite = {
        ...mockSuite,
        testCases: [
          {
            id: 'l-1',
            testCaseId: 'tc-1',
            testCaseName: 'Login Test',
            order: 1,
            exists: true,
            dataProvider: {
              datasetId: 'ds-1',
              mappingId: 'map-1',
              mappingOverrides: {},
            },
          },
        ],
      };

      vi.mocked(api.listTestCases).mockResolvedValue([
        { id: 'tc-1', name: 'Login Test', description: '', tags: [], stepCount: 2, createdAt: '', updatedAt: '' },
      ]);
      vi.mocked(api.getTestSuite).mockResolvedValue(suiteWithDp);
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);
      vi.mocked(api.listDatasetMappings).mockResolvedValue(mockMappings);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-upload-test"
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByDisplayValue('Upload Test Suite')).toBeInTheDocument();
      });

      fireEvent.click(screen.getByRole('button', { name: /Data Provider/i }));

      await waitFor(() => {
        expect(screen.getByText('Disable Data Provider')).toBeInTheDocument();
      });

      // Click Disable Data Provider
      const disableBtn = screen.getByRole('button', { name: /Disable Data Provider/i });
      fireEvent.click(disableBtn);

      await waitFor(() => {
        expect(screen.queryByText('Disable Data Provider')).not.toBeInTheDocument();
      });
    });
  });

  describe('DatasetManagementSection (Centralized Catalog)', () => {
    it('renders dataset list with metadata badges and columns', async () => {
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);

      render(<DatasetManagementSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('users.csv')).toBeInTheDocument();
        expect(screen.getByText('orders.json')).toBeInTheDocument();
        expect(screen.getAllByText('10').length).toBeGreaterThan(0);
        expect(screen.getAllByText('25').length).toBeGreaterThan(0);
        expect(screen.getAllByText('CSV').length).toBeGreaterThan(0);
        expect(screen.getAllByText('JSON').length).toBeGreaterThan(0);
      });
    });

    it('filters datasets by search query', async () => {
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);

      render(<DatasetManagementSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('users.csv')).toBeInTheDocument();
      });

      const searchInput = screen.getByPlaceholderText(/Search datasets by name or column/i);
      fireEvent.change(searchInput, { target: { value: 'orders' } });

      await waitFor(() => {
        expect(screen.queryByText('users.csv')).not.toBeInTheDocument();
        expect(screen.getByText('orders.json')).toBeInTheDocument();
      });
    });

    it('deletes a dataset directly after confirmation', async () => {
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);
      vi.mocked(api.deleteDataset).mockResolvedValue(undefined);

      render(<DatasetManagementSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('users.csv')).toBeInTheDocument();
      });

      // Find delete button for users.csv
      const deleteButtons = screen.getAllByTitle(/delete dataset/i);
      fireEvent.click(deleteButtons[0]);

      // Confirm delete modal appears
      await waitFor(() => {
        expect(screen.getByRole('heading', { name: 'Delete Dataset' })).toBeInTheDocument();
        expect(screen.getByText(/Are you sure you want to delete dataset/i)).toBeInTheDocument();
      });

      const confirmBtn = screen.getByRole('button', { name: /Confirm Delete/i });
      fireEvent.click(confirmBtn);

      await waitFor(() => {
        expect(api.deleteDataset).toHaveBeenCalledWith('proj-1', 'ds-1');
      });
    });

    it('shows 409 conflict error when deleting an active in-use dataset', async () => {
      vi.mocked(api.listDatasets).mockResolvedValue(mockDatasets);
      const conflictErr = new ApiClientError('Cannot delete dataset: currently in use', 409);
      conflictErr.apiError = { message: 'Dataset in use by running suite execution' } as any;
      vi.mocked(api.deleteDataset).mockRejectedValue(conflictErr);

      render(<DatasetManagementSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('orders.json')).toBeInTheDocument();
      });

      const deleteButtons = screen.getAllByTitle(/delete dataset/i);
      fireEvent.click(deleteButtons[1]);

      await waitFor(() => {
        expect(screen.getByRole('heading', { name: 'Delete Dataset' })).toBeInTheDocument();
      });

      const confirmBtn = screen.getByRole('button', { name: /Confirm Delete/i });
      fireEvent.click(confirmBtn);

      await waitFor(() => {
        expect(screen.getByText(/Dataset in use by running suite execution/i)).toBeInTheDocument();
      });
    });
  });
});
