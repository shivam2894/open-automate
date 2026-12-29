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
  temporaryPassword?: string | null;
  emailSent?: boolean;
  emailStatusMessage?: string;
}

export interface ResetPasswordResponse {
  userId: string;
  email: string;
  temporaryPassword?: string | null;
  emailSent?: boolean;
  emailStatusMessage?: string;
}

export interface UpdateUserStatusPayload {
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
}

export interface UpdateUserProfilePayload {
  email: string;
  fullName: string;
}

export interface EmailSettingsResponse {
  enabled: boolean;
  host: string;
  port: number;
  username?: string | null;
  hasPassword: boolean;
  smtpAuth: boolean;
  starttlsEnabled: boolean;
  fromAddress: string;
  appBaseUrl: string;
  source: 'DATABASE' | 'PROPERTIES' | 'UNCONFIGURED' | string;
  updatedAt?: string;
  updatedBy?: string;
}

export interface UpdateEmailSettingsPayload {
  enabled: boolean;
  host: string;
  port: number;
  username?: string;
  password?: string;
  clearPassword?: boolean;
  smtpAuth: boolean;
  starttlsEnabled: boolean;
  fromAddress: string;
  appBaseUrl?: string;
}

export interface TestEmailSettingsPayload {
  recipientEmail: string;
  host?: string;
  port?: number;
  username?: string;
  password?: string;
  smtpAuth?: boolean;
  starttlsEnabled?: boolean;
  fromAddress?: string;
}

export interface TestEmailSettingsResponse {
  success: boolean;
  message: string;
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

export interface SecurityAuditEvent {
  id: string;
  eventType: string;
  userId?: string | null;
  userEmail?: string | null;
  ipAddress?: string | null;
  userAgent?: string | null;
  projectId?: string | null;
  serviceAccountId?: string | null;
  details?: string | null;
  createdAt: string;
}

export interface AuditPageResponse {
  content: SecurityAuditEvent[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface AuditQueryParams {
  from?: string;
  to?: string;
  actor?: string;
  eventType?: string;
  projectId?: string;
  page?: number;
  size?: number;
}

// Milestone 12 Phase 3: Workspace Maintenance & Quarantine Management
export interface OrphanedDirectoryInfo {
  dirName: string;
  path: string;
  classification: string;
  hasLease: boolean;
  leaseExpired: boolean;
  lastModified?: string | null;
}

export interface QuarantineResult {
  dirName: string;
  quarantinedPath: string;
  status: string;
  message: string;
}

export interface QuarantinedDirectoryInfo {
  quarantineId: string;
  originalDirName: string;
  quarantinedAt: string;
  quarantinedBy: string;
  classification: string;
  reason: string;
  directorySizeBytes: number;
  fileCount: number;
  metadataValid: boolean;
  purgeEligible: boolean;
  ineligibilityReason?: string | null;
}

export interface QuarantinedPageResponse {
  content: QuarantinedDirectoryInfo[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface PurgeQuarantinePayload {
  confirmation: string;
}

