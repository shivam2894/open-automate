import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import { GridWorkersPage } from '../pages/admin/GridWorkersPage';
import { TestCaseListSection } from '../components/tests/TestCaseListSection';
import { FrontendOverviewView } from '../components/admin/architecture/frontend/FrontendOverviewView';
import * as AuthContextModule from '../context/AuthContext';
import * as gridAdminApi from '../api/gridAdmin';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
    listTestCases: vi.fn(),
    listTestSuites: vi.fn(),
  },
}));

vi.mock('../api/gridAdmin', () => ({
  fetchGridWorkers: vi.fn(),
  drainGridWorker: vi.fn(),
  resumeGridWorker: vi.fn(),
  terminateGridWorker: vi.fn(),
}));

describe('Stage 17E.1 — Accessibility Remediation Regression Tests', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValue([]);
    vi.mocked(api.listTestCases).mockResolvedValue([
      {
        id: 'tc-1',
        name: 'Checkout Smoke',
        description: 'Smoke check',
        tags: ['smoke'],
        stepCount: 1,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z',
      },
    ]);
  });

  it('A11Y-17B-02: AppLayout Trace Viewer and User Profile controls preserve accessible names without visible-label mismatch', () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'u-1',
        email: 'admin@openautomate.local',
        fullName: 'Dev Admin',
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: null,
        roles: ['ROLE_DEV_ADMIN'],
      },
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route element={<AppLayout />}>
            <Route path="/" element={<div>Home</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Expanded Trace Viewer button omits mismatched aria-label so accessible name matches visible text
    const traceBtn = screen.getByRole('button', { name: /Trace Viewer/i });
    expect(traceBtn).not.toHaveAttribute('aria-label');

    // User profile menu includes sr-only label and visible name without mismatched aria-label
    const profileBtn = screen.getByRole('button', { name: /User profile menu/i });
    expect(profileBtn).not.toHaveAttribute('aria-label');
    expect(profileBtn.textContent).toContain('Dev Admin');

    // Collapsing sidebar restores aria-label for icon-only Trace Viewer
    fireEvent.click(screen.getByRole('button', { name: 'Collapse sidebar' }));
    expect(screen.getByRole('button', { name: 'Playwright Trace Viewer' })).toHaveAttribute(
      'aria-label',
      'Playwright Trace Viewer'
    );
  });

  it('A11Y-17B-03 & A11Y-17B-01: GridWorkersPage status select has accessible label and avoids low-contrast text-slate-500', async () => {
    const { container } = render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    const statusSelect = await screen.findByLabelText('Status');
    expect(statusSelect.tagName).toBe('SELECT');
    expect(container.querySelector('.text-slate-500')).toBeNull();
  });

  it('A11Y-17B-03: TestCaseListSection tag filter select has an associated label', async () => {
    render(
      <MemoryRouter>
        <TestCaseListSection projectId="proj-1" />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByLabelText('Tag').tagName).toBe('SELECT');
    });
  });

  it('Stage 18F: FrontendOverviewView directory map table container is keyboard-focusable for mobile scroll', () => {
    render(<FrontendOverviewView />);
    const scrollRegion = screen.getByRole('region', { name: 'Source Directory Map table' });
    expect(scrollRegion).toHaveAttribute('tabIndex', '0');
  });
});
