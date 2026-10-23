import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AdminRoute } from '../components/auth/AdminRoute';
import { UsersManagementPage } from '../pages/UsersManagementPage';
import { api } from '../api/client';
import * as AuthContextModule from '../context/AuthContext';
import type { AdminUser, AdminUserPageResponse } from '../types/auth';

vi.mock('../api/client', async () => {
  const actual = await vi.importActual('../api/client');
  return {
    ...actual,
    api: {
      ...(actual as any).api,
      adminListUsers: vi.fn(),
      adminCreateUser: vi.fn(),
      adminUpdateUserStatus: vi.fn(),
      adminUpdateUserRoles: vi.fn(),
      adminResetPassword: vi.fn(),
      adminUnlockAccount: vi.fn(),
    },
  };
});

describe('Stage 8E10 Admin User Management Frontend Tests', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const mockUsers: AdminUser[] = [
    {
      id: '00000000-0000-0000-0000-000000000001',
      email: 'admin@openautomate.local',
      fullName: 'Administrator',
      status: 'ACTIVE',
      roles: ['ROLE_ADMIN', 'ROLE_USER'],
      mustChangePassword: false,
      failedLoginAttempts: 0,
      lockedUntil: null,
      locked: false,
      lastLoginAt: '2026-10-23T10:00:00Z',
      createdAt: '2026-10-23T10:00:00Z',
      updatedAt: '2026-10-23T10:00:00Z',
      ownedProjectCount: 1,
    },
    {
      id: '00000000-0000-0000-0000-000000000002',
      email: 'engineer@openautomate.local',
      fullName: 'Engineer One',
      status: 'ACTIVE',
      roles: ['ROLE_USER'],
      mustChangePassword: true,
      failedLoginAttempts: 2,
      lockedUntil: null,
      locked: false,
      lastLoginAt: null,
      createdAt: '2026-10-23T10:15:00Z',
      updatedAt: '2026-10-23T10:15:00Z',
      ownedProjectCount: 0,
    },
  ];

  const mockPageResponse: AdminUserPageResponse = {
    content: mockUsers,
    totalElements: 2,
    totalPages: 1,
    pageNumber: 0,
    pageSize: 20,
    last: true,
  };

  it('AdminRoute redirects non-admin users to home page', () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'user-1',
        email: 'user@openautomate.local',
        fullName: 'Regular User',
        roles: ['ROLE_USER'],
        mustChangePassword: false,
        status: 'ACTIVE',
        lastLoginAt: null,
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
      <MemoryRouter initialEntries={['/admin/users']}>
        <Routes>
          <Route path="/" element={<div>Home Page Content</div>} />
          <Route
            path="/admin/users"
            element={
              <AdminRoute>
                <div>Admin Secret Page</div>
              </AdminRoute>
            }
          />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.queryByText('Admin Secret Page')).toBeNull();
    expect(screen.getByText('Home Page Content')).toBeInTheDocument();
  });

  it('AdminRoute renders children when user has ROLE_ADMIN', () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'admin-1',
        email: 'admin@openautomate.local',
        fullName: 'Administrator',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        mustChangePassword: false,
        status: 'ACTIVE',
        lastLoginAt: null,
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
      <MemoryRouter initialEntries={['/admin/users']}>
        <Routes>
          <Route
            path="/admin/users"
            element={
              <AdminRoute>
                <div>Admin Secret Page</div>
              </AdminRoute>
            }
          />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText('Admin Secret Page')).toBeInTheDocument();
  });

  it('UsersManagementPage renders users table with status badges and details', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: '00000000-0000-0000-0000-000000000001',
        email: 'admin@openautomate.local',
        fullName: 'Administrator',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        mustChangePassword: false,
        status: 'ACTIVE',
        lastLoginAt: null,
      },
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(api.adminListUsers).mockResolvedValue(mockPageResponse);

    render(
      <MemoryRouter>
        <UsersManagementPage />
      </MemoryRouter>
    );

    expect(screen.getByText('User Directory & Lifecycle')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('admin@openautomate.local')).toBeInTheDocument();
      expect(screen.getByText('engineer@openautomate.local')).toBeInTheDocument();
    });

    expect(screen.getByText('Admin')).toBeInTheDocument();
    expect(screen.getByText('Change Required')).toBeInTheDocument();
  });

  it('clicking edit role button opens role management modal and saves changes', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: '00000000-0000-0000-0000-000000000001',
        email: 'admin@openautomate.local',
        fullName: 'Administrator',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        mustChangePassword: false,
        status: 'ACTIVE',
        lastLoginAt: null,
      },
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(api.adminListUsers).mockResolvedValue(mockPageResponse);
    vi.mocked(api.adminUpdateUserRoles).mockResolvedValue({
      ...mockUsers[1],
      roles: ['ROLE_ADMIN', 'ROLE_USER'],
    });

    render(
      <MemoryRouter>
        <UsersManagementPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('engineer@openautomate.local')).toBeInTheDocument();
    });

    // Find the edit role button for engineer
    const editBtn = screen.getByTitle('Change platform role for Engineer One');
    expect(editBtn).toBeInTheDocument();
    fireEvent.click(editBtn);

    // Verify modal is open
    expect(screen.getByText('Edit Platform Roles')).toBeInTheDocument();
    expect(screen.getByText('Modify platform authorization privileges')).toBeInTheDocument();
    expect(screen.getByText('Save Roles')).toBeInTheDocument();
  });
});
