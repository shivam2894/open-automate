import type {
  FeatureTestRef,
  SourceReference,
} from '../types';
import type { Stage4SubSectionId } from '../stage4Types';
import type { Stage5SubSectionId } from '../execution-engine/executionEngineTypes';
import type { Stage6SubSectionId } from '../database-storage/databaseStorageTypes';

export type Stage7SubSectionId =
  | 'overview'
  | 'authentication'
  | 'authorization'
  | 'project-isolation'
  | 'tokens-worker'
  | 'browser-security'
  | 'infrastructure'
  | 'secrets-encryption'
  | 'controls-threats';

export type SecurityVerificationStatus =
  | 'VERIFIED CONTROL'
  | 'PARTIALLY IMPLEMENTED'
  | 'NOT IMPLEMENTED'
  | 'UNKNOWN'
  | 'OPERATIONAL VERIFICATION REQUIRED';

export type AuthMatrixStatus =
  | 'ALLOWED'
  | 'DENIED'
  | 'CONDITIONAL'
  | 'NOT VERIFIED'
  | 'NOT APPLICABLE';

export type SecuritySeverity =
  | 'CRITICAL'
  | 'HIGH'
  | 'MEDIUM'
  | 'LOW'
  | 'INFORMATIONAL';

export type TrustBoundaryCategory =
  | 'authenticated-authorized'
  | 'authenticated-separate-authz'
  | 'internal-trusted'
  | 'public-entry'
  | 'explicit-permit-all'
  | 'unverified-boundary';

export interface SecurityComponent {
  id: string;
  name: string;
  layer: 'edge' | 'control-plane' | 'data-store' | 'worker' | 'browser';
  description: string;
  trustZone: string;
  sourceRefs: readonly SourceReference[];
}

export interface TrustBoundary {
  id: string;
  fromComponentId: string;
  toComponentId: string;
  category: TrustBoundaryCategory;
  authenticationMechanism: string;
  authorizationMechanism: string;
  credentialType: string;
  status: SecurityVerificationStatus;
  notes: string;
  sourceRefs: readonly SourceReference[];
}

export interface AuthenticationMechanism {
  id: string;
  name: string;
  mechanismType: 'stateful-session' | 'api-token' | 'worker-token' | 'bootstrap-secret';
  tokenOrCookieFormat: string;
  storageOrValidation: string;
  expirationPolicy: string;
  status: SecurityVerificationStatus;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface AuthenticationFlowStep {
  stepNumber: number;
  actor: string;
  target: string;
  action: string;
  endpointOrFilter: string;
  securityCheck: string;
  sourceRef: SourceReference;
}

export interface CookieConfiguration {
  name: string;
  httpOnly: string;
  secure: string;
  sameSite: string;
  path: string;
  purpose: string;
  notes: string;
  sourceRef: SourceReference;
}

export interface SessionConfiguration {
  policy: string;
  idleTimeout: string;
  absoluteMaxLifetime: string;
  fixationProtection: string;
  revocationCache: string;
  failClosedBehavior: string;
  sourceRefs: readonly SourceReference[];
}

export interface AuthorizationRole {
  id: string;
  name: string;
  scope: 'platform' | 'project' | 'worker';
  purpose: string;
  assignedIn: string;
  checkedIn: string;
  endpoints: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface AuthorizationRule {
  id: string;
  resourceAction: string;
  enforcementLayer: 'URL + Method' | 'URL Filter' | 'Method @PreAuthorize' | 'Service Ownership' | 'Nginx + Backend';
  unauthenticated: AuthMatrixStatus;
  authenticatedUser: AuthMatrixStatus;
  projectMember: AuthMatrixStatus;
  admin: AuthMatrixStatus;
  devAdmin: AuthMatrixStatus;
  notes: string;
  sourceRef: SourceReference;
}

export interface ProjectIsolationRule {
  id: string;
  resourceType: string;
  projectOwnershipField: string;
  repositoryScope: string;
  serviceCheck: string;
  controllerEntryPoint: string;
  idorSafeguard: string;
  status: SecurityVerificationStatus;
  sourceRef: SourceReference;
  testRef: FeatureTestRef;
  stage6Table?: string;
}

export interface ApiTokenDefinition {
  id: string;
  family: string;
  prefixPattern: string;
  entropyAndFormat: string;
  storageHashing: string;
  verificationMethod: string;
  privilegeAndScopeRules: string;
  rotationAndRevocation: string;
  status: SecurityVerificationStatus;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface WorkerCredentialDefinition {
  id: string;
  phase: string;
  credentialType: string;
  headerOrTransport: string;
  validationService: string;
  fencingOrReplayGuard: string;
  status: SecurityVerificationStatus;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface BrowserSecurityExemption {
  id: string;
  mechanism: 'CSRF Exemption' | 'PermitAll Route' | 'CORS Policy' | 'WebSocket / STOMP';
  pattern: string;
  reason: string;
  compensatingControls: string;
  status: SecurityVerificationStatus;
  sourceRef: SourceReference;
  testRef?: FeatureTestRef;
}

export interface NginxRouteRule {
  id: string;
  routePattern: string;
  upstreamTarget: string;
  authGuard: string;
  headerSanitization: string;
  publishedPortExposure: string;
  status: SecurityVerificationStatus;
  notes: string;
  sourceRef: SourceReference;
}

export interface SecretDefinition {
  id: string;
  secretCategory: string;
  owner: string;
  creationAndStorage: string;
  runtimeConsumer: string;
  validationOrEncryption: string;
  rotationOrRevocation: string;
  exposureRisk: string;
  sourceRefs: readonly SourceReference[];
}

export interface EncryptionDefinition {
  id: string;
  name: string;
  kind: 'Password Hashing' | 'Token Digest' | 'Authenticated Encryption' | 'Transport Encryption' | 'Encoding (Not Encryption)';
  algorithm: string;
  keyOrSaltHandling: string;
  whatItProtects: string;
  whatItDoesNotProtect: string;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface SecurityControlRow {
  id: string;
  domain: string;
  control: string;
  enforcementLocation: string;
  evidenceSummary: string;
  testRef?: FeatureTestRef;
  sourceRef: SourceReference;
  status: SecurityVerificationStatus;
}

export interface SecurityTestReference {
  id: string;
  testFile: string;
  securityProperty: string;
  positiveAndNegativeCoverage: string;
  implementationTarget: string;
  testRef: FeatureTestRef;
}

export interface ThreatDefinition {
  id: string;
  threatName: string;
  asset: string;
  entryPoint: string;
  trustBoundaryId: string;
  existingControls: string;
  residualRisk: string;
  status: SecurityVerificationStatus;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface SecurityFinding {
  id: string;
  title: string;
  severity: SecuritySeverity;
  findingType:
    | 'Confirmed code defect'
    | 'Missing security control'
    | 'Configuration concern'
    | 'Operational action pending'
    | 'Runtime behavior not verified'
    | 'Documentation limitation';
  affectedComponent: string;
  threatCategory: string;
  actualBehavior: string;
  existingMitigation: string;
  residualRisk: string;
  recommendedRemediation: string;
  status: SecurityVerificationStatus;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  crossLink?: {
    stage4Sub?: Stage4SubSectionId;
    stage5Sub?: Stage5SubSectionId;
    stage6Sub?: Stage6SubSectionId;
    stage6Item?: string;
  };
}

export interface Stage7MetadataCounts {
  securityComponents: number;
  trustBoundaries: number;
  authMechanisms: number;
  authFlowSteps: number;
  roles: number;
  authorizationRules: number;
  projectIsolationRules: number;
  apiTokenDefinitions: number;
  workerSecurityDefinitions: number;
  browserExemptions: number;
  nginxRoutes: number;
  secretCategories: number;
  encryptionMechanisms: number;
  securityControls: number;
  securityTests: number;
  threats: number;
  findings: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}
