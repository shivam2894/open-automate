import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ProjectMembersSection } from '../components/projects/ProjectMembersSection';
import { api, ApiClientError } from '../api/client';
import { ProjectMember } from '../types';

// Mock AuthContext
const mockUseAuth = vi.fn();
vi.mock('../context/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

// Mock api client
vi.mock('../api/client', async () => {
  const actual = await vi.importActual('../api/client');
  return {
    ...actual,
    api: {
      getProjectMembers: vi.fn(),
      addProjectMember: vi.fn(),
      updateProjectMemberRole: vi.fn(),
      removeProjectMember: vi.fn(),
      transferProjectOwnership: vi.fn(),
    },
  };
});

const mockMembers: ProjectMember[] = [
  {
    membershipId: 'mem-1',
    userId: 'user-1',
    email: 'owner@example.com',
    fullName: 'Alice Owner',
    role: 'OWNER',
    createdAt: '2026-10-01T00:00:00Z',
  },
  {
    membershipId: 'mem-2',
    userId: 'user-2',
    email: 'maintainer@example.com',
    fullName: 'Bob Maintainer',
    role: 'MAINTAINER',
    createdAt: '2026-10-02T00:00:00Z',
  },
  {
    membershipId: 'mem-3',
    userId: 'user-3',
    email: 'viewer@example.com',
    fullName: 'Charlie Viewer',
    role: 'VIEWER',
    createdAt: '2026-10-03T00:00:00Z',
  },
];

describe('ProjectMembersSection (Stage 8E5)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUseAuth.mockReturnValue({
      user: {
        id: 'user-1',
        email: 'owner@example.com',
        fullName: 'Alice Owner',
        roles: ['ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: null,
      },
    });
    vi.mocked(api.getProjectMembers).mockResolvedValue(mockMembers);
  });

  it('renders members list with roles and badges for authorized owner', async () => {
    render(<ProjectMembersSection projectId="proj-1" />);

    expect(screen.getByText(/Loading project members/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('Alice Owner')).toBeInTheDocument();
    });

    expect(screen.getByText('owner@example.com')).toBeInTheDocument();
    expect(screen.getByText('Bob Maintainer')).toBeInTheDocument();
    expect(screen.getByText('Charlie Viewer')).toBeInTheDocument();

    // Role badges
    expect(screen.getByText('Owner')).toBeInTheDocument();
    expect(screen.getByText('Maintainer')).toBeInTheDocument();
    expect(screen.getByText('Viewer')).toBeInTheDocument();

    // Management buttons should be visible for Owner
    expect(screen.getByRole('button', { name: /Add Member/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Transfer Ownership/i })).toBeInTheDocument();
  });

  it('allows owner to open Add Member modal and submit new member', async () => {
    const user = userEvent.setup();
    const newMember: ProjectMember = {
      membershipId: 'mem-4',
      userId: 'user-4',
      email: 'newuser@example.com',
      fullName: 'New User',
      role: 'VIEWER',
      createdAt: '2026-10-22T00:00:00Z',
    };
    vi.mocked(api.addProjectMember).mockResolvedValue(newMember);

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Add Member/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /Add Member/i }));

    expect(screen.getByRole('heading', { name: 'Add Project Member' })).toBeInTheDocument();

    const emailInput = screen.getByPlaceholderText('collaborator@example.com');
    await user.type(emailInput, 'newuser@example.com');

    const submitBtn = screen.getByRole('button', { name: 'Confirm Add Member' });
    await user.click(submitBtn);

    await waitFor(() => {
      expect(api.addProjectMember).toHaveBeenCalledWith('proj-1', {
        email: 'newuser@example.com',
        role: 'VIEWER',
      });
    });
  });

  it('allows owner to change role of a member', async () => {
    const user = userEvent.setup();
    const updatedMember: ProjectMember = {
      ...mockMembers[1],
      role: 'VIEWER',
    };
    vi.mocked(api.updateProjectMemberRole).mockResolvedValue(updatedMember);

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Bob Maintainer')).toBeInTheDocument();
    });

    const changeRoleBtns = screen.getAllByRole('button', { name: /Change Role/i });
    expect(changeRoleBtns.length).toBeGreaterThan(0);

    await user.click(changeRoleBtns[0]);

    expect(screen.getByRole('heading', { name: 'Change Member Role' })).toBeInTheDocument();

    const saveRoleBtn = screen.getByRole('button', { name: 'Save Role' });
    await user.click(saveRoleBtn);

    await waitFor(() => {
      expect(api.updateProjectMemberRole).toHaveBeenCalledWith('proj-1', 'mem-2', {
        role: 'VIEWER',
      });
    });
  });

  it('allows owner to remove a non-owner member', async () => {
    const user = userEvent.setup();
    vi.mocked(api.removeProjectMember).mockResolvedValue(undefined);

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Bob Maintainer')).toBeInTheDocument();
    });

    const removeBtn = screen.getByRole('button', { name: 'Remove maintainer@example.com' });
    await user.click(removeBtn);

    expect(screen.getByRole('heading', { name: 'Remove Project Member' })).toBeInTheDocument();

    const confirmBtn = screen.getByRole('button', { name: 'Confirm Remove' });
    await user.click(confirmBtn);

    await waitFor(() => {
      expect(api.removeProjectMember).toHaveBeenCalledWith('proj-1', 'mem-2');
    });
  });

  it('allows owner to initiate ownership transfer', async () => {
    const user = userEvent.setup();
    const transferredOwner: ProjectMember = {
      membershipId: 'mem-2',
      userId: 'user-2',
      email: 'maintainer@example.com',
      fullName: 'Bob Maintainer',
      role: 'OWNER',
      createdAt: '2026-10-02T00:00:00Z',
    };
    vi.mocked(api.transferProjectOwnership).mockResolvedValue(transferredOwner);

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Transfer Ownership/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /Transfer Ownership/i }));

    expect(screen.getByRole('heading', { name: 'Transfer Project Ownership' })).toBeInTheDocument();

    const emailInput = screen.getByPlaceholderText('newowner@example.com');
    await user.type(emailInput, 'maintainer@example.com');

    const transferBtn = screen.getByRole('button', { name: 'Confirm Transfer Ownership' });
    await user.click(transferBtn);

    await waitFor(() => {
      expect(api.transferProjectOwnership).toHaveBeenCalledWith('proj-1', {
        newOwnerEmail: 'maintainer@example.com',
      });
    });
  });

  it('hides management buttons when user is only a VIEWER', async () => {
    mockUseAuth.mockReturnValue({
      user: {
        id: 'user-3',
        email: 'viewer@example.com',
        fullName: 'Charlie Viewer',
        roles: ['ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: null,
      },
    });

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Charlie Viewer')).toBeInTheDocument();
    });

    // Add Member and Transfer Ownership should NOT be rendered
    expect(screen.queryByRole('button', { name: /Add Member/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Transfer Ownership/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Change Role/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Remove/i })).not.toBeInTheDocument();

    // Read-only indicator should be present
    expect(screen.getAllByText(/Read-only/i).length).toBeGreaterThan(0);
  });

  it('displays API error message when loading members fails', async () => {
    vi.mocked(api.getProjectMembers).mockRejectedValueOnce(
      new ApiClientError('Access denied to project members', 403)
    );

    render(<ProjectMembersSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Access denied to project members')).toBeInTheDocument();
    });
  });
});
