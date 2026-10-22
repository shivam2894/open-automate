import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { GitCollaborationSection } from '../components/git/GitCollaborationSection';
import { DiffViewer } from '../components/git/DiffViewer';
import { BranchManagementModal } from '../components/git/BranchManagementModal';
import { RemoteManagementModal } from '../components/git/RemoteManagementModal';
import { ConflictResolutionModal } from '../components/git/ConflictResolutionModal';
import { api } from '../api/client';
import { GitStatusResponse, GitCommitSummary, GitBranch, GitRemote, GitDiffEntry } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getGitStatus: vi.fn(),
    getGitHistory: vi.fn(),
    getGitBranches: vi.fn(),
    getGitRemotes: vi.fn(),
    getGitDiff: vi.fn(),
    getGitCommitDetails: vi.fn(),
    createGitBranch: vi.fn(),
    checkoutGitBranch: vi.fn(),
    deleteGitBranch: vi.fn(),
    addGitRemote: vi.fn(),
    removeGitRemote: vi.fn(),
    fetchGitRemote: vi.fn(),
    pullGitRemote: vi.fn(),
    pushGitRemote: vi.fn(),
    getGitConflicts: vi.fn(),
    resolveGitConflict: vi.fn(),
    abortGitMerge: vi.fn(),
    initGit: vi.fn(),
    getGitCredentials: vi.fn(),
    saveGitCredentials: vi.fn(),
    deleteGitCredentials: vi.fn(),
    revertGitCommit: vi.fn(),
    restoreGitToRevision: vi.fn(),
  },
}));

describe('GitCollaboration UI Components', () => {
  const mockStatus: GitStatusResponse = {
    initialized: true,
    branch: 'main',
    upstreamBranch: 'origin/main',
    aheadCount: 2,
    behindCount: 1,
    headCommitSha: 'a1b2c3d4e5f6',
    clean: true,
    modifiedFiles: [],
    untrackedFiles: [],
    totalCommits: 12,
    latestCommitMessage: 'Update test case definition',
    latestCommitAuthor: 'Developer',
    latestCommitAt: '2026-10-21T00:00:00Z',
  };

  const mockHistory: GitCommitSummary[] = [
    {
      sha: 'a1b2c3d4e5f6',
      shortMessage: 'Update test case definition',
      fullMessage: 'Update test case definition to v2',
      authorName: 'Developer',
      authorEmail: 'dev@local',
      committedAt: '2026-10-21T00:00:00Z',
    },
    {
      sha: 'f6e5d4c3b2a1',
      shortMessage: 'Initial project setup',
      authorName: 'OpenAutomate',
      authorEmail: 'openautomate@local',
      committedAt: '2026-10-20T00:00:00Z',
    },
  ];

  const mockBranches: GitBranch[] = [
    { name: 'main', current: true, remote: false, commitSha: 'a1b2c3d4e5f6' },
    { name: 'feature/login', current: false, remote: false, commitSha: 'f6e5d4c3b2a1' },
  ];

  const mockRemotes: GitRemote[] = [
    { name: 'origin', fetchUrl: 'https://github.com/org/repo.git', pushUrl: 'https://github.com/org/repo.git' },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.getGitStatus).mockResolvedValue(mockStatus);
    vi.mocked(api.getGitHistory).mockResolvedValue(mockHistory);
    vi.mocked(api.getGitBranches).mockResolvedValue(mockBranches);
    vi.mocked(api.getGitRemotes).mockResolvedValue(mockRemotes);
    vi.mocked(api.getGitDiff).mockResolvedValue([]);
    vi.mocked(api.getGitCredentials).mockResolvedValue({
      hasSavedCredentials: true,
      usernamePreview: 'shivam',
      tokenPreview: 'ghp_****ab12',
    });
  });

  it('renders repository overview with branch, upstream tracking, ahead/behind badges, and clean working tree', async () => {
    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Git Collaboration')).toBeInTheDocument();
      expect(screen.getAllByText('main').length).toBeGreaterThan(0);
      expect(screen.getByText('origin/main')).toBeInTheDocument();
      expect(screen.getByText('2 ahead')).toBeInTheDocument();
      expect(screen.getByText('1 behind')).toBeInTheDocument();
      expect(screen.getByText('Working Tree Clean')).toBeInTheDocument();
      expect(screen.getByText('12')).toBeInTheDocument(); // total commits
      expect(screen.getByText('Update test case definition')).toBeInTheDocument();
      expect(screen.getByText(/shivam • ghp_\*\*\*\*ab12/i)).toBeInTheDocument();
    });
  });

  it('renders deferred Git initialization banner when initialized is false and supports initializing', async () => {
    vi.mocked(api.getGitStatus).mockResolvedValueOnce({
      initialized: false,
      branch: null,
      headCommitSha: null,
      clean: true,
      modifiedFiles: [],
      untrackedFiles: [],
      totalCommits: 0,
    });
    vi.mocked(api.initGit).mockResolvedValue({
      initialized: true,
      branch: 'develop',
      headCommitSha: '11223344',
      clean: true,
      modifiedFiles: [],
      untrackedFiles: [],
      totalCommits: 1,
    });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Git Version Control Not Initialized')).toBeInTheDocument();
      expect(screen.getByText('Initialize Local Git Repository')).toBeInTheDocument();
    });

    const branchInput = screen.getByLabelText(/initial branch/i);
    fireEvent.change(branchInput, { target: { value: 'develop' } });

    fireEvent.click(screen.getByText('Initialize Local Git Repository'));

    await waitFor(() => {
      expect(api.initGit).toHaveBeenCalledWith('proj-1', 'develop');
    });
  });

  it('renders line-level unified diffs accurately in DiffViewer', () => {
    const diffEntry: GitDiffEntry = {
      relativePath: 'tests/login.yaml',
      changeType: 'MODIFY',
      patchDiff: '@@ -1,3 +1,3 @@\n name: Login Test\n-version: 1\n+version: 2',
    };

    render(<DiffViewer diffEntry={diffEntry} />);

    expect(screen.getByText('tests/login.yaml')).toBeInTheDocument();
    expect(screen.getByText('MODIFIED')).toBeInTheDocument();
    expect(screen.getByText('-version: 1')).toBeInTheDocument();
    expect(screen.getByText('+version: 2')).toBeInTheDocument();
  });

  it('allows switching and creating branches in BranchManagementModal', async () => {
    const onRefresh = vi.fn().mockResolvedValue(undefined);
    vi.mocked(api.createGitBranch).mockResolvedValue({
      name: 'feature/new',
      current: false,
      remote: false,
    });
    vi.mocked(api.checkoutGitBranch).mockResolvedValue({
      name: 'feature/login',
      current: true,
      remote: false,
    });

    render(
      <BranchManagementModal
        isOpen={true}
        projectId="proj-1"
        branches={mockBranches}
        currentBranch="main"
        onClose={vi.fn()}
        onRefresh={onRefresh}
      />
    );

    expect(screen.getByText('Branch Management')).toBeInTheDocument();
    expect(screen.getByText('CURRENT')).toBeInTheDocument();

    // Switch branch
    const switchBtn = screen.getByText('Switch');
    fireEvent.click(switchBtn);

    await waitFor(() => {
      expect(api.checkoutGitBranch).toHaveBeenCalledWith('proj-1', 'feature/login');
      expect(onRefresh).toHaveBeenCalled();
    });

    // Create branch
    const input = screen.getByPlaceholderText(/feature\/checkout-flow/i);
    fireEvent.change(input, { target: { value: 'feature/new' } });
    const createBtn = screen.getByText('Create');
    fireEvent.click(createBtn);

    await waitFor(() => {
      expect(api.createGitBranch).toHaveBeenCalledWith('proj-1', 'feature/new');
    });
  });

  it('separates local and remote-tracking branches and handles checkout tracking for remote branches', async () => {
    const onRefresh = vi.fn().mockResolvedValue(undefined);
    vi.mocked(api.checkoutGitBranch).mockResolvedValue({
      name: 'main',
      current: true,
      remote: false,
      upstreamBranch: 'origin/main',
    });

    const branchesWithRemote: GitBranch[] = [
      { name: 'master', current: true, remote: false, commitSha: 'a1b2c3d4e5f6' },
      { name: 'feature', current: false, remote: false, commitSha: 'c3d4e5f6a1b2' },
      { name: 'origin/main', current: false, remote: true, commitSha: 'f6e5d4c3b2a1' },
      { name: 'origin/master', current: false, remote: true, commitSha: 'a1b2c3d4e5f6' },
      { name: 'origin/feature', current: false, remote: true, commitSha: 'c3d4e5f6a1b2' },
    ];

    render(
      <BranchManagementModal
        isOpen={true}
        projectId="proj-1"
        branches={branchesWithRemote}
        currentBranch="master"
        onClose={vi.fn()}
        onRefresh={onRefresh}
      />
    );

    // 1. Separate sections
    expect(screen.getByText(/Local Branches/i)).toBeInTheDocument();
    expect(screen.getByText(/Remote-Tracking Branches/i)).toBeInTheDocument();
    expect(screen.getByText('master')).toBeInTheDocument();
    expect(screen.getByText('origin/main')).toBeInTheDocument();
    expect(screen.getByText('origin/master')).toBeInTheDocument();
    expect(screen.getByText('origin/feature')).toBeInTheDocument();

    // master has CURRENT badge, and origin/master has TRACKED (CURRENT) badge
    expect(screen.getByText('CURRENT')).toBeInTheDocument();
    expect(screen.getByText('TRACKED (CURRENT)')).toBeInTheDocument();

    // 2. origin/feature has an existing non-current local branch (feature) -> offers "Switch to 'feature'"
    expect(screen.getByRole('button', { name: /switch to 'feature'/i })).toBeInTheDocument();

    // 3. origin/main has no local branch 'main' -> offers "Checkout / Track"
    const checkoutTrackBtn = screen.getByRole('button', { name: /checkout \/ track/i });
    expect(checkoutTrackBtn).toBeInTheDocument();

    fireEvent.click(checkoutTrackBtn);

    // Prompt opens to configure local tracking branch
    await waitFor(() => {
      expect(screen.getByText(/Track Remote Branch 'origin\/main'/i)).toBeInTheDocument();
      expect(screen.getByText(/No local branch tracks/i)).toBeInTheDocument();
    });

    // Default local name placeholder should be 'main'
    const nameInput = screen.getByPlaceholderText('main');
    expect(nameInput).toBeInTheDocument();

    // Submit checkout tracking
    const confirmBtn = screen.getByRole('button', { name: /create & checkout 'main'/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.checkoutGitBranch).toHaveBeenCalledWith('proj-1', 'main', true, 'origin/main');
      expect(onRefresh).toHaveBeenCalled();
    });
  });

  it('allows adding and removing remotes in RemoteManagementModal', async () => {
    const onRefresh = vi.fn().mockResolvedValue(undefined);
    vi.mocked(api.addGitRemote).mockResolvedValue({
      name: 'upstream',
      fetchUrl: 'https://github.com/upstream/repo.git',
    });
    vi.mocked(api.removeGitRemote).mockResolvedValue(undefined);
    vi.spyOn(window, 'confirm').mockReturnValue(true);

    render(
      <RemoteManagementModal
        isOpen={true}
        projectId="proj-1"
        remotes={mockRemotes}
        onClose={vi.fn()}
        onRefresh={onRefresh}
      />
    );

    expect(screen.getByText('Remote Repositories')).toBeInTheDocument();
    expect(screen.getByText('origin')).toBeInTheDocument();

    // Add remote
    const nameInput = screen.getByPlaceholderText('origin');
    const urlInput = screen.getByPlaceholderText(/https:\/\/github.com/i);
    fireEvent.change(nameInput, { target: { value: 'upstream' } });
    fireEvent.change(urlInput, { target: { value: 'https://github.com/upstream/repo.git' } });
    fireEvent.click(screen.getByText('Add Remote'));

    await waitFor(() => {
      expect(api.addGitRemote).toHaveBeenCalledWith('proj-1', 'upstream', 'https://github.com/upstream/repo.git');
    });

    // Remove remote
    const deleteBtn = screen.getByTitle('Remove remote');
    fireEvent.click(deleteBtn);

    await waitFor(() => {
      expect(api.removeGitRemote).toHaveBeenCalledWith('proj-1', 'origin');
    });
  });

  it('renders conflict resolution options and handles Accept Current Change, confirmation, and Abort Merge', async () => {
    const onResolved = vi.fn().mockResolvedValue(undefined);
    vi.mocked(api.resolveGitConflict).mockResolvedValue(undefined);
    vi.mocked(api.abortGitMerge).mockResolvedValue(undefined);
    vi.spyOn(window, 'confirm').mockReturnValue(true);

    const conflicts = [
      {
        relativePath: 'tests/checkout.yaml',
        conflictType: 'CONTENT_CONFLICT',
        localContent: '<<<<<<< HEAD\nname: Local Checkout\n=======\nname: Remote Checkout\n>>>>>>> origin/main\n',
        remoteContent: 'name: Remote Checkout\n',
        resolved: false,
      },
    ];

    render(
      <ConflictResolutionModal
        isOpen={true}
        projectId="proj-1"
        conflicts={conflicts}
        onClose={vi.fn()}
        onResolved={onResolved}
      />
    );

    expect(screen.getByText('Merge Conflict Resolution')).toBeInTheDocument();
    expect(screen.getByText('tests/checkout.yaml')).toBeInTheDocument();

    // Accept Current Change (Ours) via CodeLens action
    const acceptCurrentBtn = screen.getByRole('button', { name: /accept current change/i });
    fireEvent.click(acceptCurrentBtn);

    // After resolving the conflict block, remaining conflicts count becomes 0 and YAML is valid
    await waitFor(() => {
      expect(screen.getByText('All conflicts resolved')).toBeInTheDocument();
      expect(screen.getByText('Valid YAML')).toBeInTheDocument();
    });

    // Confirm & Stage Resolved File
    const confirmBtn = screen.getByRole('button', { name: /confirm & stage resolved file/i });
    expect(confirmBtn).not.toBeDisabled();
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.resolveGitConflict).toHaveBeenCalledWith('proj-1', {
        relativePath: 'tests/checkout.yaml',
        strategy: 'MANUAL',
        manualContent: expect.stringContaining('name: Local Checkout'),
      });
      expect(onResolved).toHaveBeenCalled();
    });

    // Abort Merge
    const abortBtn = screen.getByRole('button', { name: /abort merge/i });
    fireEvent.click(abortBtn);

    await waitFor(() => {
      expect(api.abortGitMerge).toHaveBeenCalledWith('proj-1');
    });
  });

  it('triggers remote synchronization actions (fetch, pull, push)', async () => {
    vi.mocked(api.fetchGitRemote).mockResolvedValue({
      success: true,
      status: 'ALREADY_UP_TO_DATE',
      message: 'Fetched successfully',
    });
    vi.mocked(api.pullGitRemote).mockResolvedValue({
      success: true,
      status: 'FAST_FORWARD',
      message: 'Pulled successfully',
    });
    vi.mocked(api.pushGitRemote).mockResolvedValue({
      success: true,
      status: 'SUCCESS',
      message: 'Pushed successfully',
    });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Fetch')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Fetch'));
    await waitFor(() => {
      expect(api.fetchGitRemote).toHaveBeenCalledWith('proj-1', {});
    });

    fireEvent.click(screen.getByText('Pull'));
    await waitFor(() => {
      expect(api.pullGitRemote).toHaveBeenCalledWith('proj-1', {});
    });

    fireEvent.click(screen.getByText('Push'));
    await waitFor(() => {
      expect(api.pushGitRemote).toHaveBeenCalledWith('proj-1', {
        force: false,
        token: undefined,
        username: undefined,
      });
    });
  });

  it('handles non-fast-forward push rejection and requires explicit confirmation for force push', async () => {
    vi.mocked(api.pushGitRemote)
      .mockResolvedValueOnce({
        success: false,
        status: 'REJECTED_NON_FAST_FORWARD',
        message: 'Push rejected: remote contains commits that do not exist locally.',
        rejectedNonFastForward: true,
      })
      .mockResolvedValueOnce({
        success: true,
        status: 'SUCCESS',
        message: 'Force push succeeded',
      });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Push')).toBeInTheDocument();
    });

    // 1. Ordinary Push rejected with non-fast-forward
    fireEvent.click(screen.getByText('Push'));

    await waitFor(() => {
      expect(screen.getByText(/Push rejected: remote contains commits/i)).toBeInTheDocument();
      expect(screen.getAllByText('Force Push...').length).toBeGreaterThan(0);
    });

    // 2. Click Force Push to open safeguard modal
    const forcePushBtns = screen.getAllByRole('button', { name: /force push/i });
    fireEvent.click(forcePushBtns[1]);

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Confirm Force Push' })).toBeInTheDocument();
      expect(screen.getByText(/History-rewriting destructive operation/i)).toBeInTheDocument();
    });

    const confirmSubmitBtn = screen.getByRole('button', { name: /confirm force push/i });
    expect(confirmSubmitBtn).toBeDisabled();

    // 3. Check acknowledgement checkbox
    const checkbox = screen.getByRole('checkbox');
    fireEvent.click(checkbox);
    expect(checkbox).toBeChecked();
    expect(confirmSubmitBtn).toBeDisabled(); // Still disabled because text not typed

    // 4. Type confirmation text
    const textInput = screen.getByPlaceholderText('FORCE PUSH');
    fireEvent.change(textInput, { target: { value: 'FORCE PUSH' } });
    expect(confirmSubmitBtn).not.toBeDisabled();

    // 5. Submit force push
    fireEvent.click(confirmSubmitBtn);

    await waitFor(() => {
      expect(api.pushGitRemote).toHaveBeenLastCalledWith('proj-1', {
        force: true,
        token: undefined,
        username: undefined,
      });
    });
  });

  it('allows reverting a commit with confirmation and custom message', async () => {
    vi.mocked(api.revertGitCommit).mockResolvedValue({
      sha: 'rev999888',
      shortMessage: 'Revert "Update test case definition"',
      authorName: 'OpenAutomate',
      authorEmail: 'openautomate@local',
      committedAt: '2026-10-21T01:00:00Z',
    });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /revert/i }).length).toBeGreaterThan(0);
    });

    // 1. Click Revert button on the first commit
    const revertButtons = screen.getAllByRole('button', { name: /revert/i });
    fireEvent.click(revertButtons[0]);

    // 2. Confirmation modal should appear with commit details
    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
      expect(screen.getByText('a1b2c3d4e5f6')).toBeInTheDocument();
    });

    // 3. Confirm revert
    const confirmBtn = screen.getByRole('button', { name: /confirm revert/i });
    expect(confirmBtn).not.toBeDisabled();
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.revertGitCommit).toHaveBeenCalledWith('proj-1', 'a1b2c3d4e5f6', {
        commitMessage: undefined,
      });
    });

    await waitFor(() => {
      expect(screen.queryByText('Revert Commit')).not.toBeInTheDocument();
      expect(screen.getByText(/Successfully reverted commit a1b2c3d/i)).toBeInTheDocument();
    });
  });

  it('reverts a non-HEAD commit when selected, closes modal, and refreshes history', async () => {
    vi.mocked(api.revertGitCommit).mockResolvedValue({
      sha: 'revMiddle123',
      shortMessage: 'Revert "Initial project setup"',
      authorName: 'OpenAutomate',
      authorEmail: 'openautomate@local',
      committedAt: '2026-10-21T02:00:00Z',
    });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /revert/i }).length).toBeGreaterThan(1);
    });

    // Click Revert button on the second (older / non-HEAD) commit: 'f6e5d4c3b2a1'
    const revertButtons = screen.getAllByRole('button', { name: /revert/i });
    fireEvent.click(revertButtons[1]);

    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
      expect(screen.getByText('f6e5d4c3b2a1')).toBeInTheDocument();
      expect(screen.getAllByText('Initial project setup').length).toBeGreaterThan(0);
    });

    const confirmBtn = screen.getByRole('button', { name: /confirm revert/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.revertGitCommit).toHaveBeenCalledWith('proj-1', 'f6e5d4c3b2a1', {
        commitMessage: undefined,
      });
    });

    await waitFor(() => {
      expect(screen.queryByText('Revert Commit')).not.toBeInTheDocument();
      expect(screen.getByText(/Successfully reverted commit f6e5d4c/i)).toBeInTheDocument();
    });
  });

  it('displays merge conflict error inside revert modal when backend returns HTTP 409 conflict', async () => {
    const conflictMessage = 'Revert resulted in merge conflicts in [tests/8a0f3756.yaml]. The operation has been aborted to preserve repository stability.';
    vi.mocked(api.revertGitCommit).mockRejectedValue(new Error(conflictMessage));

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /revert/i }).length).toBeGreaterThan(1);
    });

    // Select older commit
    const revertButtons = screen.getAllByRole('button', { name: /revert/i });
    fireEvent.click(revertButtons[1]);

    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
    });

    const confirmBtn = screen.getByRole('button', { name: /confirm revert/i });
    fireEvent.click(confirmBtn);

    // Modal must remain open and display the exact conflict message in an alert
    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
      const alert = screen.getByRole('alert');
      expect(alert).toBeInTheDocument();
      expect(within(alert).getByText(conflictMessage)).toBeInTheDocument();
    });

    // Loading spinner must stop and button should be active again for retry or cancel
    expect(screen.getByRole('button', { name: /confirm revert/i })).not.toBeDisabled();
    expect(screen.getByRole('button', { name: /cancel/i })).not.toBeDisabled();

    // User can safely cancel out
    fireEvent.click(screen.getByRole('button', { name: /cancel/i }));
    await waitFor(() => {
      expect(screen.queryByText('Revert Commit')).not.toBeInTheDocument();
    });
  });

  it('displays general error inside revert modal and resets loading state when backend fails', async () => {
    vi.mocked(api.revertGitCommit).mockRejectedValue(new Error('Network error connecting to backend'));

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /revert/i }).length).toBeGreaterThan(0);
    });

    const revertButtons = screen.getAllByRole('button', { name: /revert/i });
    fireEvent.click(revertButtons[0]);

    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
    });

    const confirmBtn = screen.getByRole('button', { name: /confirm revert/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(screen.getByText('Revert Commit')).toBeInTheDocument();
      const alert = screen.getByRole('alert');
      expect(alert).toBeInTheDocument();
      expect(within(alert).getByText('Network error connecting to backend')).toBeInTheDocument();
    });

    expect(screen.getByRole('button', { name: /confirm revert/i })).not.toBeDisabled();
  });

  it('blocks revert and restore when working tree has uncommitted modifications', async () => {
    vi.mocked(api.getGitDiff).mockResolvedValue([
      { relativePath: 'objects/button.yaml', changeType: 'MODIFY' },
    ]);

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /revert/i }).length).toBeGreaterThan(0);
    });

    // Open revert modal
    const revertButtons = screen.getAllByRole('button', { name: /revert/i });
    fireEvent.click(revertButtons[0]);

    await waitFor(() => {
      expect(screen.getByText(/Working tree contains uncommitted changes/i)).toBeInTheDocument();
    });

    const confirmRevertBtn = screen.getByRole('button', { name: /confirm revert/i });
    expect(confirmRevertBtn).toBeDisabled();

    // Cancel and open restore modal
    fireEvent.click(screen.getByRole('button', { name: /cancel/i }));

    await waitFor(() => {
      expect(screen.queryByText('Revert Commit')).not.toBeInTheDocument();
    });

    const restoreButtons = screen.getAllByRole('button', { name: /restore/i });
    fireEvent.click(restoreButtons[0]);

    await waitFor(() => {
      expect(screen.getByText('Restore Project Definitions')).toBeInTheDocument();
      expect(screen.getByText(/Working tree contains uncommitted changes/i)).toBeInTheDocument();
    });

    const confirmRestoreBtn = screen.getByRole('button', { name: /restore to this revision/i });
    expect(confirmRestoreBtn).toBeDisabled();
  });

  it('allows restoring project definitions to a historical revision after acknowledgement', async () => {
    vi.mocked(api.restoreGitToRevision).mockResolvedValue({
      sha: 'restored123',
      shortMessage: 'Restore project definitions to revision f6e5d4c',
      authorName: 'OpenAutomate',
      authorEmail: 'openautomate@local',
      committedAt: '2026-10-21T02:00:00Z',
    });

    render(<GitCollaborationSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByRole('button', { name: /restore/i }).length).toBeGreaterThan(0);
    });

    const restoreButtons = screen.getAllByRole('button', { name: /restore/i });
    fireEvent.click(restoreButtons[1]);

    await waitFor(() => {
      expect(screen.getByText('Restore Project Definitions')).toBeInTheDocument();
      expect(screen.getByText('f6e5d4c3b2a1')).toBeInTheDocument();
    });

    const confirmBtn = screen.getByRole('button', { name: /restore to this revision/i });
    expect(confirmBtn).toBeDisabled(); // Disabled until acknowledgement checkbox is checked

    // Check acknowledgement
    const checkbox = screen.getByRole('checkbox');
    fireEvent.click(checkbox);
    expect(checkbox).toBeChecked();
    expect(confirmBtn).not.toBeDisabled();

    // Execute restore
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.restoreGitToRevision).toHaveBeenCalledWith('proj-1', 'f6e5d4c3b2a1', {
        commitMessage: undefined,
      });
    });
  });
});
