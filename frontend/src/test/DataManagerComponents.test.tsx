import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { DatasetImportModal } from '../components/data/DatasetImportModal';
import { DatasetGridEditor } from '../components/data/DatasetGridEditor';
import { DatasetMappingModal } from '../components/data/DatasetMappingModal';
import { api } from '../api/client';
import { DatasetMetadata, DatasetGridResponse, DatasetVariableMapping } from '../types';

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
      uploadDataset: vi.fn(),
      getDatasetGrid: vi.fn(),
      saveDatasetEdits: vi.fn(),
      listDatasetMappings: vi.fn(),
      createDatasetMapping: vi.fn(),
      updateDatasetMapping: vi.fn(),
      deleteDatasetMapping: vi.fn(),
      autoMatchDatasetColumns: vi.fn(),
    },
    ApiClientError: MockApiClientError,
  };
});

describe('Centralized Data Manager Modal Components', () => {
  const mockDataset: DatasetMetadata = {
    id: 'ds-1',
    projectId: 'proj-1',
    name: 'users.csv',
    format: 'CSV',
    sizeBytes: 1024,
    rowCount: 2,
    columns: ['id', 'username', 'email'],
    sha256: 'abc1234567890',
    version: 1,
    createdAt: '2026-10-25T01:00:00Z',
    updatedAt: '2026-10-25T01:00:00Z',
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe('DatasetImportModal', () => {
    it('uploads a file with selected format and overwrite flag', async () => {
      vi.mocked(api.uploadDataset).mockResolvedValue({
        valid: true,
        id: 'ds-1',
        datasetId: 'ds-1',
        name: 'users.csv',
        format: 'CSV',
        sizeBytes: 1024,
        rowCount: 2,
        columns: ['id', 'username'],
        sha256: 'abc',
        version: 1,
      });

      const onUploaded = vi.fn();
      const onClose = vi.fn();

      render(
        <DatasetImportModal
          isOpen={true}
          projectId="proj-1"
          onClose={onClose}
          onSuccess={onUploaded}
        />
      );

      expect(screen.getByRole('heading', { name: 'Import Dataset' })).toBeInTheDocument();

      // Upload file
      const file = new File(['id,username\n1,admin'], 'users.csv', { type: 'text/csv' });
      const fileInput = document.getElementById('dataset-file-input') as HTMLInputElement;
      fireEvent.change(fileInput, { target: { files: [file] } });

      await waitFor(() => {
        expect(screen.getByText('users.csv')).toBeInTheDocument();
      });

      // Click Import Dataset button
      const importBtn = screen.getByRole('button', { name: 'Import Dataset' });
      fireEvent.click(importBtn);

      await waitFor(() => {
        expect(api.uploadDataset).toHaveBeenCalledWith('proj-1', file, undefined, false);
        expect(onUploaded).toHaveBeenCalled();
        expect(onClose).toHaveBeenCalled();
      });
    });

    it('rejects files exceeding 5 MB limit', async () => {
      render(
        <DatasetImportModal
          isOpen={true}
          projectId="proj-1"
          onClose={vi.fn()}
          onSuccess={vi.fn()}
        />
      );

      const oversizedContent = new Uint8Array(6 * 1024 * 1024);
      const bigFile = new File([oversizedContent], 'huge.csv', { type: 'text/csv' });
      const fileInput = document.getElementById('dataset-file-input') as HTMLInputElement;

      fireEvent.change(fileInput, { target: { files: [bigFile] } });

      await waitFor(() => {
        expect(screen.getByText(/exceeds 5 MB limit/i)).toBeInTheDocument();
      });

      expect(api.uploadDataset).not.toHaveBeenCalled();
    });

    it('resets error, selected file, and inputs when closed and reopened', async () => {
      vi.mocked(api.uploadDataset).mockRejectedValueOnce({
        apiError: { message: 'Dataset exceeds maximum allowed rows of 500' },
      });

      const onClose = vi.fn();
      const { rerender } = render(
        <DatasetImportModal
          isOpen={true}
          projectId="proj-1"
          onClose={onClose}
          onSuccess={vi.fn()}
        />
      );

      // Select file
      const file = new File(['{"rows": []}'], 'testData.json', { type: 'application/json' });
      const fileInput = document.getElementById('dataset-file-input') as HTMLInputElement;
      fireEvent.change(fileInput, { target: { files: [file] } });

      await waitFor(() => {
        expect(screen.getByText('testData.json')).toBeInTheDocument();
      });

      // Submit and observe error
      const importBtn = screen.getByRole('button', { name: 'Import Dataset' });
      fireEvent.click(importBtn);

      await waitFor(() => {
        expect(screen.getByText('Dataset exceeds maximum allowed rows of 500')).toBeInTheDocument();
      });

      // Close modal (simulate parent setting isOpen = false)
      rerender(
        <DatasetImportModal
          isOpen={false}
          projectId="proj-1"
          onClose={onClose}
          onSuccess={vi.fn()}
        />
      );

      // Reopen modal (simulate parent setting isOpen = true)
      rerender(
        <DatasetImportModal
          isOpen={true}
          projectId="proj-1"
          onClose={onClose}
          onSuccess={vi.fn()}
        />
      );

      // Verify fresh view: error message and previously uploaded file name are gone
      expect(screen.queryByText('Dataset exceeds maximum allowed rows of 500')).not.toBeInTheDocument();
      expect(screen.queryByText('testData.json')).not.toBeInTheDocument();
      expect(screen.getByText('Click to select or drag and drop a dataset file')).toBeInTheDocument();
    });
  });

  describe('DatasetGridEditor', () => {
    const mockGrid: DatasetGridResponse = {
      id: 'ds-1',
      name: 'users.csv',
      format: 'CSV',
      version: 1,
      columns: ['id', 'username'],
      rows: [
        { id: '1', username: 'alice' },
        { id: '2', username: 'bob' },
      ],
      totalRows: 2,
    };

    it('loads and displays rows and supports cell editing', async () => {
      vi.mocked(api.getDatasetGrid).mockResolvedValue(mockGrid);

      render(
        <DatasetGridEditor
          projectId="proj-1"
          datasetId="ds-1"
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByDisplayValue('alice')).toBeInTheDocument();
        expect(screen.getByDisplayValue('bob')).toBeInTheDocument();
      });

      // Edit cell directly
      const input = screen.getByDisplayValue('alice');
      fireEvent.change(input, { target: { value: 'alice_updated' } });

      await waitFor(() => {
        expect(screen.getByDisplayValue('alice_updated')).toBeInTheDocument();
      });
    });

    it('saves edited rows with expected version', async () => {
      vi.mocked(api.getDatasetGrid).mockResolvedValue(mockGrid);
      vi.mocked(api.saveDatasetEdits).mockResolvedValue({
        id: 'ds-1',
        projectId: 'proj-1',
        name: 'users.csv',
        format: 'CSV',
        sizeBytes: 1024,
        rowCount: 2,
        columns: ['id', 'username'],
        sha256: 'xyz',
        version: 2,
        createdAt: '2026-10-25T01:00:00Z',
        updatedAt: '2026-10-25T01:05:00Z',
      });

      const onSaved = vi.fn();

      render(
        <DatasetGridEditor
          projectId="proj-1"
          datasetId="ds-1"
          onClose={vi.fn()}
          onSaved={onSaved}
        />
      );

      await waitFor(() => {
        expect(screen.getByDisplayValue('alice')).toBeInTheDocument();
      });

      // Edit a cell so dirtyRows is populated
      const input = screen.getByDisplayValue('alice');
      fireEvent.change(input, { target: { value: 'alice_changed' } });

      const saveBtn = screen.getByRole('button', { name: /Save Changes/i });
      fireEvent.click(saveBtn);

      await waitFor(() => {
        expect(api.saveDatasetEdits).toHaveBeenCalledWith(
          'proj-1',
          'ds-1',
          expect.objectContaining({ expectedVersion: 1 })
        );
        expect(onSaved).toHaveBeenCalled();
      });
    });
  });

  describe('DatasetMappingModal', () => {
    const mockMappings: DatasetVariableMapping[] = [
      {
        id: 'map-1',
        datasetId: 'ds-1',
        name: 'Default Profile',
        isDefault: true,
        rules: { username: 'username', password: 'password' },
        createdAt: '2026-10-25T01:00:00Z',
        updatedAt: '2026-10-25T01:00:00Z',
      },
    ];

    it('loads and lists mapping profiles for a dataset', async () => {
      vi.mocked(api.listDatasetMappings).mockResolvedValue(mockMappings);

      render(
        <DatasetMappingModal
          isOpen={true}
          projectId="proj-1"
          dataset={mockDataset}
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Default Profile')).toBeInTheDocument();
        expect(screen.getByText('DEFAULT')).toBeInTheDocument();
      });
    });

    it('creates a new mapping profile', async () => {
      vi.mocked(api.listDatasetMappings).mockResolvedValue(mockMappings);
      vi.mocked(api.createDatasetMapping).mockResolvedValue({
        id: 'map-2',
        datasetId: 'ds-1',
        name: 'Custom Profile',
        isDefault: false,
        rules: { role: 'role' },
        createdAt: '2026-10-25T01:05:00Z',
        updatedAt: '2026-10-25T01:05:00Z',
      });

      render(
        <DatasetMappingModal
          isOpen={true}
          projectId="proj-1"
          dataset={mockDataset}
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Default Profile')).toBeInTheDocument();
      });

      // Enter profile name
      const nameInput = screen.getByPlaceholderText(/Default User Mapping/i);
      fireEvent.change(nameInput, { target: { value: 'Custom Profile' } });

      // Enter variable name
      const varInput = screen.getByPlaceholderText(/TestCase Variable/i);
      fireEvent.change(varInput, { target: { value: 'role' } });

      const saveProfileBtn = screen.getByRole('button', { name: /Save Profile/i });
      fireEvent.click(saveProfileBtn);

      await waitFor(() => {
        expect(api.createDatasetMapping).toHaveBeenCalledWith(
          'proj-1',
          'ds-1',
          expect.objectContaining({ name: 'Custom Profile' })
        );
      });
    });

    it('validates empty variables when auto-matching and populates matched columns', async () => {
      vi.mocked(api.listDatasetMappings).mockResolvedValue([]);
      vi.mocked(api.autoMatchDatasetColumns).mockResolvedValue({
        username: 'username',
      });

      render(
        <DatasetMappingModal
          isOpen={true}
          projectId="proj-1"
          dataset={mockDataset}
          onClose={vi.fn()}
        />
      );

      const autoMatchBtn = screen.getByRole('button', { name: /Auto-Match/i });

      // Click auto-match when input is blank
      fireEvent.click(autoMatchBtn);
      expect(screen.getByText('Please add at least one variable name to auto-match')).toBeInTheDocument();

      // Enter a variable
      const varInput = screen.getByPlaceholderText(/TestCase Variable/i);
      fireEvent.change(varInput, { target: { value: 'username' } });

      // Click auto-match again
      fireEvent.click(autoMatchBtn);

      await waitFor(() => {
        expect(api.autoMatchDatasetColumns).toHaveBeenCalledWith('proj-1', 'ds-1', ['username']);
        expect(screen.queryByText('Please add at least one variable name to auto-match')).not.toBeInTheDocument();
      });
    });
  });
});
