import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { BrowserRouter } from 'react-router-dom';
import { ProjectsListPage } from '../pages/ProjectsListPage';
import { api } from '../api/client';
import { ProjectSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    unregisterProject: vi.fn(),
    deleteProject: vi.fn(),
    checkProjectDeletion: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('ProjectsListPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.getDefaultWorkspace).mockResolvedValue({
      defaultLocation: '/Users/test/openautomate-workspace',
    });
  });

  it('renders loading state initially', () => {
    vi.mocked(api.listProjects).mockReturnValue(new Promise(() => {}));

    render(
      <BrowserRouter>
        <ProjectsListPage />
      </BrowserRouter>
    );

    expect(screen.getByText('Test Projects')).toBeInTheDocument();
  });

  it('renders empty state when no projects exist', async () => {
    vi.mocked(api.listProjects).mockResolvedValue([]);

    render(
      <BrowserRouter>
        <ProjectsListPage />
      </BrowserRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('No projects registered yet')).toBeInTheDocument();
    });
    expect(screen.getByText('Create Project')).toBeInTheDocument();
  });

  it('renders list of projects when populated', async () => {
    const mockProjects: ProjectSummary[] = [
      {
        id: 'proj-1',
        name: 'WebSmokeSuite',
        description: 'Smoke test suite',
        projectType: 'WEB',
        path: '/workspace/WebSmokeSuite',
        createdAt: '2026-10-19T10:00:00Z',
      },
    ];
    vi.mocked(api.listProjects).mockResolvedValue(mockProjects);

    render(
      <BrowserRouter>
        <ProjectsListPage />
      </BrowserRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('WebSmokeSuite')).toBeInTheDocument();
    });
    expect(screen.getByText('Smoke test suite')).toBeInTheDocument();
    expect(screen.getByText('Open Workspace')).toBeInTheDocument();
  });

  it('displays full project name in tooltip on hover', async () => {
    const user = userEvent.setup();
    const mockProjects: ProjectSummary[] = [
      {
        id: 'proj-hover',
        name: 'VeryLongProjectNameThatGetsTruncatedInTheUiHeader_123456789',
        description: 'Testing hover tooltip',
        projectType: 'WEB',
        path: '/workspace/long',
        createdAt: '2026-10-19T10:00:00Z',
      },
    ];
    vi.mocked(api.listProjects).mockResolvedValue(mockProjects);

    render(
      <BrowserRouter>
        <ProjectsListPage />
      </BrowserRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('VeryLongProjectNameThatGetsTruncatedInTheUiHeader_123456789')).toBeInTheDocument();
    });

    // Tooltip should not be in document before hover
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument();

    // Hover over project name
    const heading = screen.getByRole('heading', { name: 'VeryLongProjectNameThatGetsTruncatedInTheUiHeader_123456789' });
    await user.hover(heading);

    // Tooltip should now be displayed with full name
    const tooltip = screen.getByRole('tooltip');
    expect(tooltip).toBeInTheDocument();
    expect(tooltip).toHaveTextContent('VeryLongProjectNameThatGetsTruncatedInTheUiHeader_123456789');

    // Unhover
    await user.unhover(heading);
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument();
  });

  it('handles remove from OpenAutomate flow safely', async () => {
    const user = userEvent.setup();
    const mockProjects: ProjectSummary[] = [
      {
        id: 'proj-del',
        name: 'ToDelete',
        description: 'Test removal',
        projectType: 'WEB',
        path: '/workspace/ToDelete',
        createdAt: '2026-10-19T10:00:00Z',
      },
    ];
    vi.mocked(api.listProjects).mockResolvedValue(mockProjects);
    vi.mocked(api.deleteProject).mockResolvedValue(undefined);
    vi.mocked(api.checkProjectDeletion).mockResolvedValue({
      projectId: 'proj-del',
      projectName: 'ToDelete',
      projectPath: '/workspace/ToDelete',
      gitRepo: true,
      hasUncommittedChanges: false,
      uncommittedFiles: [],
      hasUnpushedCommits: false,
      unpushedCommitCount: 0,
      pushStatus: 'PUSHED',
      unpushedCommitSummary: [],
      canPush: true,
    });

    render(
      <BrowserRouter>
        <ProjectsListPage />
      </BrowserRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('ToDelete')).toBeInTheDocument();
    });

    // Click trash button
    const deleteBtn = screen.getByLabelText('Delete ToDelete');
    await user.click(deleteBtn);

    // Verify modal appears and offers Option A and Option B
    expect(screen.getByRole('heading', { name: 'Delete Project: ToDelete' })).toBeInTheDocument();
    expect(screen.getAllByText('Remove from OpenAutomate').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('Delete Project from Disk')).toBeInTheDocument();
    expect(screen.getByText(/Its files and local Git repository will remain on disk/i)).toBeInTheDocument();

    // Confirm unregister via Option A
    const confirmBtn = screen.getByRole('button', { name: 'Remove from OpenAutomate' });
    await user.click(confirmBtn);

    await waitFor(() => {
      expect(api.deleteProject).toHaveBeenCalledWith('proj-del', { deleteFromDisk: false });
    });
  });
});
