import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { DeleteProjectModal } from '../components/projects/DeleteProjectModal';
import { api } from '../api/client';
import { ProjectSummary, ProjectDeletionCheckResponse } from '../types';

vi.mock('../api/client', () => ({
  api: {
    checkProjectDeletion: vi.fn(),
    deleteProject: vi.fn(),
  },
}));

describe('DeleteProjectModal', () => {
  const onClose = vi.fn();
  const onDeleted = vi.fn();

  const mockProject: ProjectSummary = {
    id: 'proj-123',
    name: 'SampleProject',
    description: 'Sample description',
    projectType: 'WEB',
    path: '/Users/test/workspace/SampleProject',
    createdAt: '2026-10-19T10:00:00Z',
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders Option A by default and allows removing from OpenAutomate', async () => {
    const user = userEvent.setup();
    const checkResponse: ProjectDeletionCheckResponse = {
      projectId: 'proj-123',
      projectName: 'SampleProject',
      projectPath: '/Users/test/workspace/SampleProject',
      gitRepo: true,
      hasUncommittedChanges: false,
      uncommittedFiles: [],
      hasUnpushedCommits: false,
      unpushedCommitCount: 0,
      pushStatus: 'PUSHED',
      unpushedCommitSummary: [],
      canPush: true,
    };
    vi.mocked(api.checkProjectDeletion).mockResolvedValue(checkResponse);
    vi.mocked(api.deleteProject).mockResolvedValue(undefined);

    render(
      <DeleteProjectModal
        isOpen={true}
        project={mockProject}
        onClose={onClose}
        onDeleted={onDeleted}
      />
    );

    expect(screen.getByRole('heading', { name: 'Delete Project: SampleProject' })).toBeInTheDocument();
    expect(screen.getByText('Safest: Files preserved on disk')).toBeInTheDocument();
    expect(screen.getByText('Irreversible: Deletes local directory')).toBeInTheDocument();

    const submitBtn = screen.getByRole('button', { name: 'Remove from OpenAutomate' });
    await user.click(submitBtn);

    await waitFor(() => {
      expect(api.deleteProject).toHaveBeenCalledWith('proj-123', { deleteFromDisk: false });
    });
    expect(onDeleted).toHaveBeenCalled();
    expect(onClose).toHaveBeenCalled();
  });

  it('switches to Option B for clean repo and deletes directly', async () => {
    const user = userEvent.setup();
    const checkResponse: ProjectDeletionCheckResponse = {
      projectId: 'proj-123',
      projectName: 'SampleProject',
      projectPath: '/Users/test/workspace/SampleProject',
      gitRepo: true,
      hasUncommittedChanges: false,
      uncommittedFiles: [],
      hasUnpushedCommits: false,
      unpushedCommitCount: 0,
      upstreamBranch: 'origin/main',
      pushStatus: 'PUSHED',
      unpushedCommitSummary: [],
      canPush: true,
    };
    vi.mocked(api.checkProjectDeletion).mockResolvedValue(checkResponse);
    vi.mocked(api.deleteProject).mockResolvedValue(undefined);

    render(
      <DeleteProjectModal
        isOpen={true}
        project={mockProject}
        onClose={onClose}
        onDeleted={onDeleted}
      />
    );

    // Switch to Option B
    await user.click(screen.getByText('Delete Project from Disk'));

    await waitFor(() => {
      expect(screen.getByText(/Repository is synchronized/i)).toBeInTheDocument();
    });

    const deleteBtn = screen.getByRole('button', { name: 'Delete Project from Disk' });
    expect(deleteBtn).not.toBeDisabled();

    await user.click(deleteBtn);

    await waitFor(() => {
      expect(api.deleteProject).toHaveBeenCalledWith('proj-123', {
        deleteFromDisk: true,
        pushBeforeDelete: false,
        confirmDeleteUncommitted: false,
        confirmDeleteUnpushed: true,
      });
    });
    expect(onDeleted).toHaveBeenCalled();
  });

  it('displays warnings for uncommitted changes and unpushed commits in Option B', async () => {
    const user = userEvent.setup();
    const checkResponse: ProjectDeletionCheckResponse = {
      projectId: 'proj-123',
      projectName: 'SampleProject',
      projectPath: '/Users/test/workspace/SampleProject',
      gitRepo: true,
      hasUncommittedChanges: true,
      uncommittedFiles: ['modified: Test.java', 'untracked: config.json'],
      hasUnpushedCommits: true,
      unpushedCommitCount: 2,
      pushStatus: 'UNPUSHED',
      remoteUrl: 'https://github.com/test/repo.git',
      branch: 'feature-1',
      upstreamBranch: 'origin/feature-1',
      unpushedCommitSummary: ['2 local commits ahead of upstream'],
      canPush: true,
    };
    vi.mocked(api.checkProjectDeletion).mockResolvedValue(checkResponse);
    vi.mocked(api.deleteProject).mockResolvedValue(undefined);

    render(
      <DeleteProjectModal
        isOpen={true}
        project={mockProject}
        onClose={onClose}
        onDeleted={onDeleted}
      />
    );

    // Switch to Option B
    await user.click(screen.getByText('Delete Project from Disk'));

    await waitFor(() => {
      expect(screen.getByText('Uncommitted Changes Detected')).toBeInTheDocument();
      expect(screen.getByText(/This project has local commits that have not been pushed/i)).toBeInTheDocument();
      expect(screen.getByText(/2 Local Commit\(s\) Ahead/i)).toBeInTheDocument();
    });

    // Action choices for unpushed commits:
    const pushAndDeleteBtn = screen.getByRole('button', { name: 'Push Changes & Delete' });
    const deleteWithoutPushingBtn = screen.getByRole('button', { name: 'Delete Without Pushing' });

    expect(pushAndDeleteBtn).toBeInTheDocument();
    expect(deleteWithoutPushingBtn).toBeInTheDocument();

    // Checkboxes required before deleting without pushing:
    const uncommittedCheckbox = screen.getByLabelText(/I understand that uncommitted changes will be permanently lost/i);
    const unpushedCheckbox = screen.getByLabelText(/I understand that unpushed local commits will be permanently lost/i);

    await user.click(uncommittedCheckbox);
    await user.click(unpushedCheckbox);

    // Test Delete Without Pushing
    await user.click(deleteWithoutPushingBtn);

    await waitFor(() => {
      expect(api.deleteProject).toHaveBeenCalledWith('proj-123', {
        deleteFromDisk: true,
        pushBeforeDelete: false,
        confirmDeleteUnpushed: true,
        confirmDeleteUncommitted: true,
      });
    });
    expect(onDeleted).toHaveBeenCalled();
  });

  it('handles unverifiable push status with safe confirmation checkbox', async () => {
    const user = userEvent.setup();
    const checkResponse: ProjectDeletionCheckResponse = {
      projectId: 'proj-123',
      projectName: 'SampleProject',
      projectPath: '/Users/test/workspace/SampleProject',
      gitRepo: true,
      hasUncommittedChanges: false,
      uncommittedFiles: [],
      hasUnpushedCommits: false,
      unpushedCommitCount: 0,
      pushStatus: 'NO_UPSTREAM',
      unpushedCommitSummary: [],
      canPush: false,
    };
    vi.mocked(api.checkProjectDeletion).mockResolvedValue(checkResponse);
    vi.mocked(api.deleteProject).mockResolvedValue(undefined);

    render(
      <DeleteProjectModal
        isOpen={true}
        project={mockProject}
        onClose={onClose}
        onDeleted={onDeleted}
      />
    );

    // Switch to Option B
    await user.click(screen.getByText('Delete Project from Disk'));

    await waitFor(() => {
      expect(screen.getByText(/Push Status Cannot Be Verified \(NO_UPSTREAM\)/i)).toBeInTheDocument();
    });

    const checkbox = screen.getByLabelText(/I understand that unpushed commits may be lost/i);
    const deleteBtn = screen.getByRole('button', { name: 'Delete Without Pushing' });

    await user.click(checkbox);
    await user.click(deleteBtn);

    await waitFor(() => {
      expect(api.deleteProject).toHaveBeenCalledWith('proj-123', {
        deleteFromDisk: true,
        pushBeforeDelete: false,
        confirmDeleteUnpushed: true,
        confirmDeleteUncommitted: false,
      });
    });
  });
});
