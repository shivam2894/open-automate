import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, act } from '@testing-library/react';
import { MemoryRouter, Routes, Route, useLocation } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import { api } from '../api/client';
import { ProjectSummary, UserSafeProfile } from '../types';
import * as AuthContextModule from '../context/AuthContext';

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

describe('AppLayout Admin Console navigation & Application Log Explorer', () => {
  const mockDevAdminUser: UserSafeProfile = {
    id: 'dev-admin-1',
    email: 'devadmin@openautomate.local',
    fullName: 'Platform Dev Administrator',
    roles: ['ROLE_DEV_ADMIN', 'ROLE_ADMIN'],
    status: 'ACTIVE',
    mustChangePassword: false,
    lastLoginAt: '2026-10-27T00:00:00Z',
  };

  const mockAdminUser: UserSafeProfile = {
    id: 'admin-1',
    email: 'admin@openautomate.local',
    fullName: 'Platform Administrator',
    roles: ['ROLE_ADMIN'],
    status: 'ACTIVE',
    mustChangePassword: false,
    lastLoginAt: '2026-10-27T00:00:00Z',
  };

  const mockStandardUser: UserSafeProfile = {
    id: 'user-1',
    email: 'user@openautomate.local',
    fullName: 'Standard User',
    roles: ['ROLE_USER'],
    status: 'ACTIVE',
    mustChangePassword: false,
    lastLoginAt: null,
  };

  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
    vi.mocked(api.getDefaultWorkspace).mockResolvedValue({ defaultWorkspacePath: '/workspace' } as any);
  });

  it('renders Application Log Explorer in Admin Console sidebar and navigates to /admin/logs for dev admin', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockDevAdminUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="admin/projects" element={<div>Project Governance Content<LocationDisplay /></div>} />
            <Route path="admin/audit" element={<div>Audit Log Content<LocationDisplay /></div>} />
            <Route path="admin/logs" element={<div>Application Log Content<LocationDisplay /></div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Admin Console and Dev Admin Console buttons should be visible in the sidebar
    const adminConsoleBtn = screen.getByRole('button', { name: /^Admin Console$/i });
    const devAdminConsoleBtn = screen.getByRole('button', { name: /Dev Admin Console/i });
    expect(adminConsoleBtn).toBeInTheDocument();
    expect(devAdminConsoleBtn).toBeInTheDocument();

    // Since we are at /admin/projects, the admin sub-navigation is expanded automatically
    const userDirLink = screen.getByTitle('User Directory');
    const projectGovLink = screen.getByTitle('Project Governance');
    const auditLogLink = screen.getByTitle('Audit Log Explorer');
    const appLogLink = screen.getByTitle('Application Log Explorer');
    const maintLink = screen.getByTitle('Workspace Maintenance');

    expect(userDirLink).toBeInTheDocument();
    expect(projectGovLink).toBeInTheDocument();
    expect(auditLogLink).toBeInTheDocument();
    expect(appLogLink).toBeInTheDocument();
    expect(maintLink).toBeInTheDocument();

    // Click Application Log Explorer
    fireEvent.click(appLogLink);

    // Verify navigation
    expect(screen.getByTestId('location-display')).toHaveTextContent('/admin/logs');

    // Breadcrumb updates to Application Log Explorer
    expect(screen.getByText('Application Log Explorer', { selector: 'span.font-semibold' })).toBeInTheDocument();

    // Verify active styling on Application Log Explorer link
    expect(appLogLink.className).toContain('border-cyan-500/40');
    expect(appLogLink.className).toContain('text-cyan-200');
  });

  it('renders Application Log Explorer in user profile dropdown alongside Audit Log Explorer for dev admin', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockDevAdminUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/workspace/proj-1?tab=overview']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="workspace/:id" element={<div>Workspace Page Content<LocationDisplay /></div>} />
            <Route path="admin/audit" element={<div>Audit Log Content<LocationDisplay /></div>} />
            <Route path="admin/logs" element={<div>Application Log Content<LocationDisplay /></div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Open user profile menu
    const profileBtn = screen.getByRole('button', { name: /User profile menu/i });
    fireEvent.click(profileBtn);

    // Both Audit Log Explorer and Application Log Explorer must be present in the dropdown
    const dropdownAuditLink = screen.getByRole('link', { name: /Audit Log Explorer/i });
    const dropdownAppLogLink = screen.getByRole('link', { name: /Application Log Explorer/i });

    expect(dropdownAuditLink).toHaveAttribute('href', '/admin/audit');
    expect(dropdownAppLogLink).toHaveAttribute('href', '/admin/logs');

    // Click Application Log Explorer in dropdown
    fireEvent.click(dropdownAppLogLink);

    // Verify location
    expect(screen.getByTestId('location-display')).toHaveTextContent('/admin/logs');
  });

  it('preserves Audit Log Explorer as a distinct route and label without conflicts', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockAdminUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/admin/logs']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="admin/audit" element={<div>Audit Log Content<LocationDisplay /></div>} />
            <Route path="admin/logs" element={<div>Application Log Content<LocationDisplay /></div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // In sidebar, click Audit Log Explorer
    const auditLogLink = screen.getByTitle('Audit Log Explorer');
    expect(auditLogLink).toHaveAttribute('href', '/admin/audit');

    fireEvent.click(auditLogLink);
    expect(screen.getByTestId('location-display')).toHaveTextContent('/admin/audit');

    // Breadcrumb updates to Audit Log Explorer
    expect(screen.getByText('Audit Log Explorer', { selector: 'span.font-semibold' })).toBeInTheDocument();
  });

  it('hides Admin Console sidebar and profile links for non-admin users', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockStandardUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/workspace/proj-1?tab=overview']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="workspace/:id" element={<div>Workspace Page Content</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Admin Console button should not exist in sidebar
    expect(screen.queryByRole('button', { name: /Admin Console/i })).not.toBeInTheDocument();
    expect(screen.queryByTitle('Application Log Explorer')).not.toBeInTheDocument();

    // Open user profile menu
    const profileBtn = screen.getByRole('button', { name: /User profile menu/i });
    fireEvent.click(profileBtn);

    // Admin Console links must not be present in the dropdown
    expect(screen.queryByRole('link', { name: /Application Log Explorer/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Audit Log Explorer/i })).not.toBeInTheDocument();
  });

  it('renders System Health & Metrics under Admin Console and removes bottom-left health box for dev admin', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockDevAdminUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="admin/projects" element={<div>Project Governance</div>} />
            <Route path="admin/metrics" element={<div>System Health & Metrics Dashboard</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Bottom-left legacy health box should not exist
    expect(screen.queryByRole('button', { name: /Check Backend Health/i })).not.toBeInTheDocument();
    expect(screen.queryByText('Spring Boot (Port 8080)')).not.toBeInTheDocument();

    // System Health & Metrics navigation link should be rendered under Admin Console
    const metricsLink = screen.getByTitle('System Health & Metrics');
    expect(metricsLink).toBeInTheDocument();
    expect(metricsLink).toHaveAttribute('href', '/admin/metrics');

    // Click link to navigate to /admin/metrics
    await act(async () => {
      fireEvent.click(metricsLink);
    });

    expect(screen.getByText('System Health & Metrics Dashboard')).toBeInTheDocument();
  });

  it('hides Application Log Explorer and System Health & Metrics from normal admin users without ROLE_DEV_ADMIN', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: mockAdminUser,
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <Routes>
          <Route path="/" element={<AppLayout />}>
            <Route path="admin/projects" element={<div>Project Governance</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Admin Console sidebar is visible to normal admin
    expect(screen.getByRole('button', { name: /^Admin Console$/i })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Dev Admin Console/i })).not.toBeInTheDocument();
    expect(screen.getByTitle('User Directory')).toBeInTheDocument();
    expect(screen.getByTitle('Project Governance')).toBeInTheDocument();
    expect(screen.getByTitle('Audit Log Explorer')).toBeInTheDocument();

    // Exclusive dev-admin dashboards must NOT be visible to normal admin
    expect(screen.queryByTitle('Application Log Explorer')).not.toBeInTheDocument();
    expect(screen.queryByTitle('System Health & Metrics')).not.toBeInTheDocument();
    expect(screen.queryByTitle('Incident Center')).not.toBeInTheDocument();
    expect(screen.queryByTitle('DLQ Replay Center')).not.toBeInTheDocument();
    expect(screen.queryByTitle('Grafana Operational Console')).not.toBeInTheDocument();
    expect(screen.queryByTitle('RabbitMQ Management Console')).not.toBeInTheDocument();
    expect(screen.queryByTitle('Portainer Docker Fleet Management')).not.toBeInTheDocument();

    // Profile dropdown check
    const profileBtn = screen.getByRole('button', { name: /User profile menu/i });
    fireEvent.click(profileBtn);

    expect(screen.queryByRole('link', { name: /Application Log Explorer/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /System Health & Metrics/i })).not.toBeInTheDocument();
  });
});
