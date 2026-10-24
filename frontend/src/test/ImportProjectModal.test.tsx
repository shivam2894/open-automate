import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { BrowserRouter } from 'react-router-dom';
import { ImportProjectModal } from '../components/projects/ImportProjectModal';
import { api } from '../api/client';
import { InspectDestinationResponse } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getDefaultWorkspace: vi.fn(),
    inspectImportDestination: vi.fn(),
    registerExistingProject: vi.fn(),
    importProjectFromGit: vi.fn(),
    importProjectFromZip: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('ImportProjectModal', () => {
  const onClose = vi.fn();
  const onProjectImported = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.getDefaultWorkspace).mockResolvedValue({
      defaultLocation: '/Users/test/workspace',
    });
  });

  it('detects existing registered project and displays warning with Open Workspace link', async () => {
    const user = userEvent.setup();
    const inspectResponse: InspectDestinationResponse = {
      targetPath: '/Users/test/workspace/ExistingRegistered',
      directoryExists: true,
      registered: true,
      registeredProjectId: 'proj-reg-1',
      registeredProjectName: 'ExistingRegistered',
      validProject: true,
      gitRepo: true,
    };
    vi.mocked(api.inspectImportDestination).mockResolvedValue(inspectResponse);

    render(
      <BrowserRouter>
        <ImportProjectModal
          isOpen={true}
          onClose={onClose}
          onProjectImported={onProjectImported}
        />
      </BrowserRouter>
    );

    const urlInput = screen.getByPlaceholderText('https://github.com/organization/my-test-project.git');
    await user.type(urlInput, 'https://github.com/test/ExistingRegistered.git');

    await waitFor(() => {
      expect(api.inspectImportDestination).toHaveBeenCalled();
    }, { timeout: 2000 });

    await waitFor(() => {
      expect(screen.getByText('Project Already Registered')).toBeInTheDocument();
      expect(screen.getByText('Open Workspace')).toBeInTheDocument();
    });
  });

  it('detects reusable unregistered project and performs HEAD comparison', async () => {
    const user = userEvent.setup();
    const inspectResponse: InspectDestinationResponse = {
      targetPath: '/Users/test/workspace/ExistingRepo',
      directoryExists: true,
      registered: false,
      validProject: true,
      gitRepo: true,
      headComparison: {
        status: 'DIFFER',
        localHeadSha: 'aaaa111122223333444455556666777788889999',
        localHeadAbbreviated: 'aaaa111',
        remoteHeadSha: 'bbbb111122223333444455556666777788889999',
        remoteHeadAbbreviated: 'bbbb111',
        message: 'The existing project and the selected remote repository are at different commits.',
      },
    };
    vi.mocked(api.inspectImportDestination).mockResolvedValue(inspectResponse);
    vi.mocked(api.importProjectFromGit).mockResolvedValue({
      id: 'proj-new-reused',
      name: 'ExistingRepo',
      description: '',
      projectType: 'WEB',
      path: '/Users/test/workspace/ExistingRepo',
      createdAt: '2026-10-19T10:00:00Z',
    });

    render(
      <BrowserRouter>
        <ImportProjectModal
          isOpen={true}
          onClose={onClose}
          onProjectImported={onProjectImported}
        />
      </BrowserRouter>
    );

    const urlInput = screen.getByPlaceholderText('https://github.com/organization/my-test-project.git');
    await user.type(urlInput, 'https://github.com/test/ExistingRepo.git');

    await waitFor(() => {
      expect(screen.getByText('Existing Project Directory Found')).toBeInTheDocument();
      expect(screen.getByText(/The existing project and the selected remote repository are at different commits/i)).toBeInTheDocument();
      expect(screen.getByText('aaaa111')).toBeInTheDocument();
      expect(screen.getByText('bbbb111')).toBeInTheDocument();
    }, { timeout: 2000 });

    const reuseBtn = screen.getByRole('button', { name: 'Reuse Existing Directory & Register' });
    expect(reuseBtn).toBeInTheDocument();

    await user.click(reuseBtn);

    await waitFor(() => {
      expect(api.importProjectFromGit).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'ExistingRepo',
          reuseExisting: true,
        })
      );
    });

    expect(onProjectImported).toHaveBeenCalledWith(
      expect.objectContaining({ id: 'proj-new-reused' })
    );
    expect(onClose).toHaveBeenCalled();
  });

  it('prompts overwrite confirmation modal when existing directory found and user chooses Delete & Clone Fresh', async () => {
    const user = userEvent.setup();
    const inspectResponse: InspectDestinationResponse = {
      targetPath: '/Users/test/workspace/ExistingRepo',
      directoryExists: true,
      registered: false,
      validProject: true,
      gitRepo: true,
    };
    vi.mocked(api.inspectImportDestination).mockResolvedValue(inspectResponse);
    vi.mocked(api.importProjectFromGit).mockResolvedValue({
      id: 'proj-cloned-fresh',
      name: 'ExistingRepo',
      description: '',
      projectType: 'WEB',
      path: '/Users/test/workspace/ExistingRepo',
      createdAt: '2026-10-19T10:00:00Z',
    });

    render(
      <BrowserRouter>
        <ImportProjectModal
          isOpen={true}
          onClose={onClose}
          onProjectImported={onProjectImported}
        />
      </BrowserRouter>
    );

    const urlInput = screen.getByPlaceholderText('https://github.com/organization/my-test-project.git');
    await user.type(urlInput, 'https://github.com/test/ExistingRepo.git');

    await waitFor(() => {
      expect(screen.getByText('Existing Project Directory Found')).toBeInTheDocument();
    });

    // 1. Click main "Import from Git" button - should prompt confirmation modal instead of failing
    const importGitBtn = screen.getByRole('button', { name: 'Import from Git' });
    await user.click(importGitBtn);

    // Warning confirmation modal appears
    await waitFor(() => {
      expect(screen.getByText('Delete Existing Files & Clone Fresh?')).toBeInTheDocument();
      expect(screen.getByText(/permanently delete all existing files and folders/i)).toBeInTheDocument();
    });

    // 2. Click Cancel in confirmation modal - closes modal and doesn't call API
    const cancelConfirmBtn = screen.getAllByRole('button', { name: 'Cancel' }).find((btn) =>
      btn.closest('.animate-scaleIn')
    );
    expect(cancelConfirmBtn).toBeDefined();
    await user.click(cancelConfirmBtn!);

    await waitFor(() => {
      expect(screen.queryByText('Delete Existing Files & Clone Fresh?')).not.toBeInTheDocument();
    });
    expect(api.importProjectFromGit).not.toHaveBeenCalled();

    // 3. Click "Delete & Clone Fresh" button in the directory collision card
    const deleteCloneCardBtn = screen.getByRole('button', { name: 'Delete & Clone Fresh' });
    await user.click(deleteCloneCardBtn);

    await waitFor(() => {
      expect(screen.getByText('Delete Existing Files & Clone Fresh?')).toBeInTheDocument();
    });

    // 4. Click confirm button inside the modal
    const confirmDeleteBtn = screen.getAllByRole('button', { name: 'Delete & Clone Fresh' }).find((btn) =>
      btn.closest('.animate-scaleIn')
    );
    expect(confirmDeleteBtn).toBeDefined();
    await user.click(confirmDeleteBtn!);

    await waitFor(() => {
      expect(api.importProjectFromGit).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'ExistingRepo',
          reuseExisting: false,
          overwriteExisting: true,
        })
      );
    });

    expect(onProjectImported).toHaveBeenCalledWith(
      expect.objectContaining({ id: 'proj-cloned-fresh' })
    );
    expect(onClose).toHaveBeenCalled();
  });
});
