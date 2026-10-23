import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AdminRoute } from '../components/auth/AdminRoute';
import { AdminProjectsPage } from '../pages/AdminProjectsPage';
import { api } from '../api/client';
import * as AuthContextModule from '../context/AuthContext';
import type {
  AdminProjectSummary,
  AdminProjectPageResponse,
  AdminProjectMember,
  AdminTransferOwnershipResponse,
} from '../types/auth';

vi.mock('../api/client', async () => {
  const actual = await vi.importActual('../api/client');
  return {
    ...actual,
    api: {
      ...(actual as any).api,
      adminListProjects: vi.fn(),
      adminGetProjectGovernance: vi.fn(),
      adminGetProjectMembers: vi.fn(),
      adminTransferProjectOwnership: vi.fn(),
    },
  };
});

describe('Stage 8E11 Admin Project Governance Frontend Tests', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const mockProjects: AdminProjectSummary[] = [
    {
      id: 'proj-alpha-123',
      name: 'Alpha Ecommerce App',
      projectType: 'WEB',
      createdAt: '2026-10-23T10:00:00Z',
      updatedAt: '2026-10-23T10:00:00Z',
      ownerId: 'user-owner-1',
      ownerEmail: 'owner@openautomate.local',
      ownerFullName: 'Alice Owner',
      ownerStatus: 'ACTIVE',
      memberCount: 3,
    },
    {
      id: 'proj-beta-456',
      name: 'Beta Finance Portal',
      projectType: 'WEB',
      createdAt: '2026-10-23T11:00:00Z',
      updatedAt: '2026-10-23T11:00:00Z',
      ownerId: 'user-owner-2',
      ownerEmail: 'suspended.owner@openautomate.local',
      ownerFullName: 'Bob Departed',
      ownerStatus: 'SUSPENDED',
      memberCount: 2,
    },
  ];

  const mockPageResponse: AdminProjectPageResponse = {
    content: mockProjects,
    totalElements: 2,
    totalPages: 1,
    pageNumber: 0,
    pageSize: 15,
  };

  const mockMembers: AdminProjectMember[] = [
    {
      membershipId: 'mem-1',
      userId: 'user-owner-1',
      email: 'owner@openautomate.local',
      fullName: 'Alice Owner',
      role: 'OWNER',
      status: 'ACTIVE',
    },
    {
      membershipId: 'mem-2',
      userId: 'user-member-2',
      email: 'engineer@openautomate.local',
      fullName: 'Evan Engineer',
      role: 'MAINTAINER',
      status: 'ACTIVE',
    },
    {
      membershipId: 'mem-3',
      userId: 'user-member-3',
      email: 'inactive@openautomate.local',
      fullName: 'Ian Inactive',
      role: 'VIEWER',
      status: 'DEACTIVATED',
    },
  ];

  it('redirects standard non-admin users to root dashboard', () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'u-1',
        email: 'user@openautomate.local',
        fullName: 'Standard User',
        roles: ['ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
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
      <MemoryRouter initialEntries={['/admin/projects']}>
        <Routes>
          <Route path="/" element={<div data-testid="user-dashboard">User Dashboard</div>} />
          <Route element={<AdminRoute />}>
            <Route path="/admin/projects" element={<AdminProjectsPage />} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByTestId('user-dashboard')).toBeInTheDocument();
  });

  it('renders project governance table for platform administrators', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'admin-1',
        email: 'admin@openautomate.local',
        fullName: 'Platform Admin',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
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

    vi.mocked(api.adminListProjects).mockResolvedValue(mockPageResponse);

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <AdminProjectsPage />
      </MemoryRouter>
    );

    expect(screen.getByText('Platform Administration')).toBeInTheDocument();
    expect(screen.getByText('Project Governance')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('Alpha Ecommerce App')).toBeInTheDocument();
      expect(screen.getByText('Beta Finance Portal')).toBeInTheDocument();
      expect(screen.getByText('Alice Owner')).toBeInTheDocument();
      expect(screen.getByText('Bob Departed')).toBeInTheDocument();
      expect(screen.getByText('ACTIVE')).toBeInTheDocument();
      expect(screen.getByText('SUSPENDED')).toBeInTheDocument();
    });

    expect(api.adminListProjects).toHaveBeenCalledWith('', 'ALL', 0, 15);
  });

  it('handles search and owner status filter updates', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'admin-1',
        email: 'admin@openautomate.local',
        fullName: 'Platform Admin',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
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

    vi.mocked(api.adminListProjects).mockResolvedValue(mockPageResponse);

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <AdminProjectsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Alpha Ecommerce App')).toBeInTheDocument();
    });

    const searchInput = screen.getByPlaceholderText('Search projects by name or owner email...');
    fireEvent.change(searchInput, { target: { value: 'Alpha' } });

    await waitFor(() => {
      expect(api.adminListProjects).toHaveBeenCalledWith('Alpha', 'ALL', 0, 15);
    });

    const statusSelect = screen.getByRole('combobox');
    fireEvent.change(statusSelect, { target: { value: 'SUSPENDED' } });

    await waitFor(() => {
      expect(api.adminListProjects).toHaveBeenCalledWith('Alpha', 'SUSPENDED', 0, 15);
    });
  });

  it('opens transfer modal, validates reason, and submits ownership transfer', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'admin-1',
        email: 'admin@openautomate.local',
        fullName: 'Platform Admin',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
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

    vi.mocked(api.adminListProjects).mockResolvedValue(mockPageResponse);
    vi.mocked(api.adminGetProjectMembers).mockResolvedValue(mockMembers);
    const mockTransferResponse: AdminTransferOwnershipResponse = {
      projectId: 'proj-alpha-123',
      previousOwnerId: 'user-owner-1',
      newOwnerId: 'user-member-2',
      newOwnerEmail: 'engineer@openautomate.local',
      newOwnerRole: 'OWNER',
      transferredAt: '2026-10-23T12:00:00Z',
    };
    vi.mocked(api.adminTransferProjectOwnership).mockResolvedValue(mockTransferResponse);

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <AdminProjectsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Alpha Ecommerce App')).toBeInTheDocument();
    });

    // Click "Transfer Ownership" on the first project
    const transferButtons = screen.getAllByRole('button', { name: /Transfer Ownership/i });
    fireEvent.click(transferButtons[0]);

    // Modal opens
    await waitFor(() => {
      expect(screen.getByText('Reassign Project Ownership')).toBeInTheDocument();
      expect(screen.getByText('Administrative Governance Override')).toBeInTheDocument();
    });

    // Check members loaded
    await waitFor(() => {
      expect(api.adminGetProjectMembers).toHaveBeenCalledWith('proj-alpha-123');
      expect(screen.getByRole('option', { name: /Evan Engineer/i })).toBeInTheDocument();
    });

    // Fill in audit reason
    const reasonInput = screen.getByPlaceholderText(/Provide a mandatory reason/i);
    fireEvent.change(reasonInput, { target: { value: 'Reorganizing team responsibilities' } });

    // Submit transfer
    const confirmButton = screen.getByRole('button', { name: /Confirm Ownership Override/i });
    expect(confirmButton).not.toBeDisabled();
    fireEvent.click(confirmButton);

    await waitFor(() => {
      expect(api.adminTransferProjectOwnership).toHaveBeenCalledWith('proj-alpha-123', {
        newOwnerUserId: 'user-member-2',
        reason: 'Reorganizing team responsibilities',
      });
    });

    // Modal closes and success banner appears
    await waitFor(() => {
      expect(screen.getByText(/Successfully reassigned ownership of project 'Alpha Ecommerce App'/i)).toBeInTheDocument();
    });
  });

  it('clicking member count opens project members modal and lists members', async () => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'admin-1',
        email: 'admin@openautomate.local',
        fullName: 'Platform Admin',
        roles: ['ROLE_ADMIN', 'ROLE_USER'],
        mustChangePassword: false,
        status: 'ACTIVE',
        lastLoginAt: '2026-10-23T09:00:00Z',
      },
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(api.adminListProjects).mockResolvedValue(mockPageResponse);
    vi.mocked(api.adminGetProjectMembers).mockResolvedValue(mockMembers);

    render(
      <MemoryRouter initialEntries={['/admin/projects']}>
        <AdminProjectsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Alpha Ecommerce App')).toBeInTheDocument();
    });

    // Find the member count button for Alpha Ecommerce App
    const memberBtn = screen.getByTitle('View 3 member(s) of Alpha Ecommerce App');
    expect(memberBtn).toBeInTheDocument();
    fireEvent.click(memberBtn);

    // Modal opens
    await waitFor(() => {
      expect(screen.getByText('Project Members')).toBeInTheDocument();
      expect(api.adminGetProjectMembers).toHaveBeenCalledWith('proj-alpha-123');
    });

    // Verify member entries are shown
    expect(screen.getAllByText('Alice Owner').length).toBeGreaterThanOrEqual(2);
    expect(screen.getByText('Evan Engineer')).toBeInTheDocument();
    expect(screen.getByText('Ian Inactive')).toBeInTheDocument();
    expect(screen.getByText('Primary Owner')).toBeInTheDocument();

    // Close modal
    const closeBtn = screen.getByTitle('Close modal');
    fireEvent.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByTitle('Close modal')).not.toBeInTheDocument();
    });
  });
});
