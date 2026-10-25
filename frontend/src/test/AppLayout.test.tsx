import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route, useLocation } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import { api } from '../api/client';
import { ProjectSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
}));

function LocationDisplay() {
  const location = useLocation();
  return <div data-testid="location-display">{location.pathname}{location.search}</div>;
}

describe('AppLayout persistent left-side project navigation', () => {
  const mockProjects: ProjectSummary[] = [
    {
      id: 'proj-1',
      name: 'Alpha Project',
      description: 'Alpha description',
      projectType: 'WEB',
      path: '/workspace/alpha',
      createdAt: '2026-10-21T00:00:00Z',
    },
    {
      id: 'proj-2',
      name: 'Beta Project',
      description: 'Beta description',
      projectType: 'WEB',
      path: '/workspace/beta',
      createdAt: '2026-10-21T00:00:00Z',
    },
  ];

  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue(mockProjects);
    vi.mocked(api.getProject).mockResolvedValue({
      id: 'proj-1',
      name: 'Alpha Project',
      description: 'Alpha description',
      projectType: 'WEB',
      path: '/workspace/alpha',
      createdAt: '2026-10-21T00:00:00Z',
      updatedAt: '2026-10-21T00:00:00Z',
      folders: ['objects', 'tests', 'suites'],
      valid: true,
      descriptor: {
        schemaVersion: '1.0',
        name: 'Alpha Project',
        description: 'Alpha description',
        projectType: 'WEB',
        createdAt: '2026-10-21T00:00:00Z',
      },
    });
    vi.mocked(api.getDefaultWorkspace).mockResolvedValue({ defaultWorkspacePath: '/workspace' } as any);
  });

  it('renders global sections and current project navigation with all 9 items', async () => {
    render(
      <MemoryRouter initialEntries={['/workspace/proj-1?tab=objects']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="workspace/:id" element={<div>Workspace Page Content<LocationDisplay /></div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Global sidebar items
    expect(screen.getByText('New Project')).toBeInTheDocument();
    expect(screen.getAllByText('Projects').length).toBeGreaterThan(0);
    const activeWs = await screen.findByText('Active Workspace');
    expect(activeWs).toBeInTheDocument();

    // Active project section
    await waitFor(() => {
      expect(screen.getAllByText('Alpha Project').length).toBeGreaterThan(0);
    });

    // Verify all 9 project navigation items are present
    expect(screen.getByRole('button', { name: /Project Overview/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Object Repository/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Web Spy/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Web Recorder/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Test Cases/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Test Suites/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Executions/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Git Collaboration/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Project Files/i })).toBeInTheDocument();

    // Object Repository should have active styling
    const objectsBtn = screen.getByRole('button', { name: /Object Repository/i });
    expect(objectsBtn.className).toContain('border-brand-400');
    expect(objectsBtn.className).toContain('text-brand-300');

    // Click on "Git Collaboration"
    const gitBtn = screen.getByRole('button', { name: /Git Collaboration/i });
    fireEvent.click(gitBtn);

    // Verify search param updated
    expect(screen.getByTestId('location-display')).toHaveTextContent('/workspace/proj-1?tab=git');

    // Click on "Trace Viewer" button below "New Project"
    const traceViewerBtn = screen.getByRole('button', { name: /Playwright Trace Viewer/i });
    fireEvent.click(traceViewerBtn);
    expect(screen.getByTestId('location-display')).toHaveTextContent('/workspace/proj-1?tab=traces');
  });

  it('toggles collapsible sidebar between expanded and compact icon-only mode', async () => {
    render(
      <MemoryRouter initialEntries={['/workspace/proj-1?tab=overview']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="workspace/:id" element={<div>Workspace Page Content</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getAllByText('Alpha Project').length).toBeGreaterThan(0);
    });

    // Find collapse button
    const collapseBtn = screen.getByTitle(/Collapse sidebar/i);
    expect(collapseBtn).toBeInTheDocument();

    // Click collapse
    fireEvent.click(collapseBtn);

    // Text labels are hidden in compact mode
    expect(screen.queryByText('Active Workspace')).not.toBeInTheDocument();

    // Expand button is now available
    const expandBtn = screen.getByTitle(/Expand sidebar/i);
    expect(expandBtn).toBeInTheDocument();

    // Click expand
    fireEvent.click(expandBtn);

    // Text labels reappear
    expect(screen.getByText('Active Workspace')).toBeInTheDocument();
    expect(screen.getAllByText('Alpha Project').length).toBeGreaterThan(0);
  });
});
