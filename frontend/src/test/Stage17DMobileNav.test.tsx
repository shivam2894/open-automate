import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AppLayout } from '../components/layout/AppLayout';
import * as AuthContextModule from '../context/AuthContext';
import { UserSafeProfile } from '../types';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
}));

function mockUser(roles: string[]): UserSafeProfile {
  return {
    id: 'user-1',
    email: 'tester@openautomate.local',
    fullName: 'Test User',
    status: 'ACTIVE',
    mustChangePassword: false,
    lastLoginAt: null,
    roles,
  };
}

function renderLayout(roles: string[] = ['ROLE_USER'], initialPath = '/') {
  vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
    user: mockUser(roles),
    isAuthenticated: true,
    isLoading: false,
    mustChangePassword: false,
    login: vi.fn(),
    logout: vi.fn(),
    changePassword: vi.fn(),
    refreshSession: vi.fn(),
  });

  return render(
    <MemoryRouter initialEntries={[initialPath]}>
      <Routes>
        <Route element={<AppLayout />}>
          <Route path="/" element={<div>Projects Home</div>} />
          <Route path="/workspace/:id" element={<div>Workspace View</div>} />
          <Route path="/admin/users" element={<div>Admin Users</div>} />
        </Route>
      </Routes>
    </MemoryRouter>
  );
}

describe('Stage 17D.1 — F16A-11 Mobile Drawer Navigation', () => {
  beforeEach(() => {
    localStorage.clear();
    document.body.style.overflow = '';
    vi.clearAllMocks();
    vi.mocked(api.listProjects).mockResolvedValue([]);
  });

  afterEach(() => {
    document.body.style.overflow = '';
    vi.restoreAllMocks();
  });

  it('exposes accessible trigger attributes, opens modal drawer, locks body scroll, and closes via button/backdrop/Escape restoring focus', async () => {
    renderLayout(['ROLE_USER']);

    const trigger = screen.getByRole('button', { name: 'Open navigation menu' });
    expect(trigger).toHaveAttribute('aria-expanded', 'false');
    expect(trigger).toHaveAttribute('aria-controls', 'mobile-navigation-drawer');
    expect(screen.queryByRole('dialog', { name: 'Navigation menu' })).not.toBeInTheDocument();

    // Open drawer
    fireEvent.click(trigger);
    const dialog = screen.getByRole('dialog', { name: 'Navigation menu' });
    expect(dialog).toHaveAttribute('aria-modal', 'true');
    expect(trigger).toHaveAttribute('aria-expanded', 'true');
    expect(document.body.style.overflow).toBe('hidden');

    // Close via Close button
    const closeBtn = screen.getByRole('button', { name: 'Close navigation menu' });
    fireEvent.click(closeBtn);
    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Navigation menu' })).not.toBeInTheDocument();
    });
    expect(document.body.style.overflow).toBe('');
    expect(document.activeElement).toBe(trigger);

    // Re-open and close via Escape
    fireEvent.click(trigger);
    expect(screen.getByRole('dialog', { name: 'Navigation menu' })).toBeInTheDocument();
    fireEvent.keyDown(document, { key: 'Escape' });
    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Navigation menu' })).not.toBeInTheDocument();
    });
    expect(document.body.style.overflow).toBe('');
    expect(document.activeElement).toBe(trigger);

    // Re-open and close via backdrop click
    fireEvent.click(trigger);
    const drawerWrapper = screen.getByRole('dialog', { name: 'Navigation menu' }).parentElement!;
    const backdrop = drawerWrapper.firstElementChild as HTMLElement;
    fireEvent.click(backdrop);
    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Navigation menu' })).not.toBeInTheDocument();
    });
    expect(document.body.style.overflow).toBe('');
  });

  it('closes drawer on route navigation and cleans up body scroll lock on unmount', async () => {
    const { unmount } = renderLayout(['ROLE_ADMIN']);

    fireEvent.click(screen.getByRole('button', { name: 'Open navigation menu' }));
    const dialog = screen.getByRole('dialog', { name: 'Navigation menu' });
    expect(dialog).toBeInTheDocument();
    expect(document.body.style.overflow).toBe('hidden');

    // Expand Admin Console inside mobile drawer and navigate
    fireEvent.click(within(dialog).getByRole('button', { name: 'Admin Console' }));
    fireEvent.click(within(dialog).getByText('User Directory'));

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Navigation menu' })).not.toBeInTheDocument();
    });
    expect(screen.getByText('Admin Users')).toBeInTheDocument();
    expect(document.body.style.overflow).toBe('');

    // Re-open and unmount to verify cleanup
    fireEvent.click(screen.getByRole('button', { name: 'Open navigation menu' }));
    expect(document.body.style.overflow).toBe('hidden');
    unmount();
    expect(document.body.style.overflow).toBe('');
  });

  it('keeps role-restricted Admin Console hidden in mobile drawer for non-admin users', () => {
    renderLayout(['ROLE_USER']);
    fireEvent.click(screen.getByRole('button', { name: 'Open navigation menu' }));
    expect(screen.getByRole('dialog', { name: 'Navigation menu' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Admin Console' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Dev Admin Console' })).not.toBeInTheDocument();
  });
});
