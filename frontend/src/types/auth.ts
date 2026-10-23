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
  id?: string;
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

// Stage 8E10: Platform Administration Types
export interface AdminUser {
  id: string;
  email: string;
  fullName: string;
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
  roles: string[];
  mustChangePassword: boolean;
  failedLoginAttempts: number;
  lockedUntil: string | null;
  locked: boolean;
  lastLoginAt: string | null;
  createdAt: string;
  updatedAt: string;
  ownedProjectCount: number;
}

export interface CreateUserPayload {
  email: string;
  fullName: string;
  admin?: boolean;
}

export interface CreateUserResponse {
  user: AdminUser;
  temporaryPassword: string;
}

export interface ResetPasswordResponse {
  userId: string;
  email: string;
  temporaryPassword: string;
}

export interface UpdateUserStatusPayload {
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
}

export interface AdminUserPageResponse {
  content: AdminUser[];
  pageNumber: number;
  pageSize: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

// Stage 8E11: Platform Project Governance Types
export interface AdminProjectSummary {
  id: string;
  name: string;
  projectType: string;
  createdAt: string;
  updatedAt: string;
  ownerId: string;
  ownerEmail: string;
  ownerFullName: string;
  ownerStatus: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
  memberCount: number;
  createdById?: string;
  createdByEmail?: string;
  createdByFullName?: string;
}

export interface AdminProjectPageResponse {
  content: AdminProjectSummary[];
  totalElements: number;
  totalPages: number;
  pageNumber: number;
  pageSize: number;
}

export interface AdminProjectMember {
  membershipId: string;
  userId: string;
  email: string;
  fullName: string;
  role: 'OWNER' | 'MAINTAINER' | 'VIEWER';
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
  joinedAt?: string;
}

export interface AdminTransferOwnershipPayload {
  newOwnerUserId?: string;
  newOwnerEmail?: string;
  reason: string;
}

export interface AdminTransferOwnershipResponse {
  projectId: string;
  previousOwnerId: string;
  newOwnerId: string;
  newOwnerEmail: string;
  newOwnerRole: string;
  transferredAt: string;
}

// Stage 8E12: Service Accounts & API Tokens Types
export interface ServiceAccount {
  id: string;
  name: string;
  description?: string;
  projectId: string;
  role: ProjectRole;
  status: 'ACTIVE' | 'SUSPENDED' | 'REVOKED';
  createdAt: string;
  updatedAt: string;
}

export interface CreateServiceAccountPayload {
  name: string;
  description?: string;
  role: ProjectRole;
}

export interface UpdateServiceAccountPayload {
  description?: string;
  role?: ProjectRole;
  status?: 'ACTIVE' | 'SUSPENDED' | 'REVOKED';
}

export interface ApiTokenSummary {
  id: string;
  keyId: string;
  name: string;
  tokenType: string;
  serviceAccountId?: string;
  userId?: string;
  scopes?: string;
  revoked: boolean;
  revokedAt?: string;
  expired: boolean;
  expiresAt: string;
  lastUsedAt?: string;
  createdAt: string;
}

export interface CreateApiTokenPayload {
  name: string;
  expiresInDays?: number;
  scopes?: string;
}

export interface CreatePersonalTokenPayload {
  name: string;
  expiresInDays?: number;
}

export interface RotateApiTokenPayload {
  expiresInDays?: number;
}

export interface CreateApiTokenResponse {
  id: string;
  keyId: string;
  name: string;
  tokenType: string;
  rawToken: string;
  scopes?: string;
  expiresAt: string;
  createdAt: string;
}

