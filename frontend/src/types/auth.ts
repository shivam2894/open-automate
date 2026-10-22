export interface UserSafeProfile {
  id: string;
  email: string;
  fullName: string;
  roles: string[];
  status: 'ACTIVE' | 'SUSPENDED' | 'LOCKED' | 'DEACTIVATED';
  mustChangePassword: boolean;
  lastLoginAt: string | null;
}

export interface LoginPayload {
  email: string;
  password: string;
}

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

export interface CsrfTokenResponse {
  token: string;
  headerName: string;
  parameterName: string;
}

export type ProjectRole = 'OWNER' | 'MAINTAINER' | 'VIEWER';

export interface ProjectMember {
  membershipId: string;
  userId: string;
  email: string;
  fullName: string;
  role: ProjectRole;
  createdAt: string;
}

export interface AddProjectMemberPayload {
  email: string;
  role: ProjectRole;
}

export interface UpdateProjectMemberRolePayload {
  role: ProjectRole;
}

export interface TransferProjectOwnershipPayload {
  newOwnerEmail: string;
}

