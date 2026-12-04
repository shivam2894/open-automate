import type { FeatureTestRef, LearningLevel, SourceReference } from '../types';

export type Stage10SubSectionId =
  | 'overview'
  | 'services'
  | 'manifests'
  | 'networks'
  | 'storage'
  | 'config-secrets'
  | 'pipeline'
  | 'lifecycle'
  | 'host'
  | 'environments'
  | 'troubleshooting';

export type DeploymentManifestClassification =
  | 'canonical-production'
  | 'active-secondary'
  | 'deprecated-legacy';

export type DeploymentNetworkExposure = 'internal-only' | 'external-bridge';

export type DeploymentVerificationStatus =
  | 'verified-source'
  | 'verified-config'
  | 'partially-verified'
  | 'runtime-unverified';

export type DeploymentFindingSeverity = 'HIGH' | 'MEDIUM' | 'LOW';

export type DeploymentFindingStatus = 'open' | 'partially-resolved';

export type DeploymentEnvironmentId =
  | 'local-dev'
  | 'local-verify'
  | 'mac-dev'
  | 'prod-single-vm';

export interface ComposeManifestDefinition {
  id: string;
  path: string;
  classification: DeploymentManifestClassification;
  purpose: string;
  serviceCount: number;
  networkCount: number;
  volumeCount: number;
  verificationStatus: DeploymentVerificationStatus;
  sourceFiles: readonly SourceReference[];
}

export interface DockerNetworkDefinition {
  id: string;
  name: string;
  internal: boolean;
  exposure: DeploymentNetworkExposure;
  purpose: string;
  bridgeName?: string;
  ipv6Disabled?: boolean;
  sourceFiles: readonly SourceReference[];
}

export interface PersistentVolumeDefinition {
  id: string;
  name: string;
  hostBindPath: string;
  containerMountPath: string;
  selinuxLabel: ':Z' | ':z' | 'none';
  ownerServiceId: string;
  persistenceNotes: string;
  sourceFiles: readonly SourceReference[];
}

export interface ServiceResourceLimits {
  cpus: string;
  memory: string;
  pids: number;
  reservationsCpus: string;
  reservationsMemory: string;
}

export interface DeploymentServiceDefinition {
  id: string;
  serviceName: string;
  containerName: string;
  imageOrBuild: string;
  tier: 'edge' | 'application' | 'worker' | 'datastore' | 'observability' | 'management';
  role: string;
  publishedPorts: readonly string[];
  internalPorts: readonly string[];
  networkIds: readonly string[];
  volumeIds: readonly string[];
  bindMounts: readonly string[];
  healthCheckSummary: string;
  dependsOnServiceIds: readonly string[];
  restartPolicy: 'unless-stopped' | 'always' | 'no';
  resources: ServiceResourceLimits;
  verificationStatus: DeploymentVerificationStatus;
  relatedStage2Ids: readonly string[];
  relatedConfigIds: readonly string[];
  relatedObservabilityIds: readonly string[];
  relatedFindingIds: readonly string[];
  sourceFiles: readonly SourceReference[];
}

export interface DeploymentFinding {
  id: string;
  title: string;
  severity: DeploymentFindingSeverity;
  status: DeploymentFindingStatus;
  category: 'security' | 'operational' | 'ci-cd' | 'infrastructure' | 'lifecycle' | 'documentation';
  summary: string;
  impact: string;
  recommendation: string;
  remediationScope: 'stage-10-documentation' | 'separate-remediation';
  runtimeVerified: boolean;
  sourceFiles: readonly SourceReference[];
}

export interface DeploymentFlowStep {
  id: string;
  order: number;
  title: string;
  responsibleComponent: string;
  input: string;
  output: string;
  failureCondition: string;
  recoveryAction: string;
  sourceFiles: readonly SourceReference[];
}

export interface DeploymentFlow {
  id: string;
  name: string;
  category: 'ci-cd' | 'startup' | 'worker-lifecycle' | 'shutdown' | 'rollback' | 'verification';
  learningLevel: LearningLevel;
  description: string;
  runtimeVerified: boolean;
  steps: readonly DeploymentFlowStep[];
  relatedServiceIds: readonly string[];
  sourceFiles: readonly SourceReference[];
}

export interface DeploymentRelationship {
  id: string;
  fromType: 'service' | 'pipeline-step' | 'finding';
  fromId: string;
  relationship:
    | 'attaches-to-network'
    | 'mounts-volume'
    | 'depends-on-service'
    | 'uses-config'
    | 'monitored-by'
    | 'affected-by-finding'
    | 'cross-stage-link';
  toType: 'network' | 'volume' | 'service' | 'config' | 'observability' | 'finding' | 'stage-2';
  toId: string;
  notes: string;
  sourceFiles: readonly SourceReference[];
}

export interface HostPrerequisite {
  id: string;
  category: 'os-selinux' | 'compute-storage' | 'toolchain' | 'filesystem' | 'network-tls' | 'systemd-host';
  title: string;
  requirement: string;
  providedByCompose: boolean;
  verificationStatus: DeploymentVerificationStatus;
  sourceFiles: readonly SourceReference[];
}

export interface DeploymentEnvironmentProfile {
  id: DeploymentEnvironmentId;
  name: string;
  manifestPath: string;
  summary: string;
  serviceCount: number;
  observabilityIncluded: boolean;
  tlsTermination: string;
  verificationStatus: DeploymentVerificationStatus;
  sourceFiles: readonly SourceReference[];
}

export interface Stage10MetadataCounts {
  canonicalServices: number;
  canonicalManifests: number;
  activeSecondaryManifests: number;
  deprecatedLegacyManifests: number;
  additionalManifests: number;
  totalManifests: number;
  networks: number;
  internalNetworks: number;
  externalNetworks: number;
  namedVolumes: number;
  findings: number;
  highFindings: number;
  mediumFindings: number;
  lowFindings: number;
  flows: number;
  flowSteps: number;
  relationships: number;
  hostPrerequisites: number;
  environments: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}

export type DeploymentTestRef = FeatureTestRef;
