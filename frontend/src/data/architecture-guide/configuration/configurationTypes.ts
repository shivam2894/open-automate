import type { FeatureTestRef, SourceReference } from '../types';

export type Stage8SubSectionId =
  | 'inventory'
  | 'env-comparison'
  | 'dependency-graph'
  | 'resolution-walkthrough'
  | 'precedence-secrets';

export type ConfigProductArea =
  | 'backend'
  | 'worker'
  | 'frontend'
  | 'extension'
  | 'infrastructure'
  | 'observability';

export type ConfigCategoryId =
  | 'application'
  | 'database-flyway'
  | 'redis'
  | 'rabbitmq'
  | 'execution-engine'
  | 'worker'
  | 'auth-security'
  | 'websocket-realtime'
  | 'artifact-storage'
  | 'frontend-extension'
  | 'observability'
  | 'infra-deployment';

export type ConfigValueType =
  | 'string'
  | 'integer'
  | 'boolean'
  | 'duration'
  | 'list'
  | 'enum'
  | 'path';

export type ConfigEvidenceStatus =
  | 'verified-source'
  | 'partially-verified'
  | 'runtime-pending';

export type ConfigurableAtPhase = 'application' | 'deployment' | 'build' | 'runtime';

export type ConfigRelationshipKind =
  | 'overrides'
  | 'supplies-env'
  | 'loads-config'
  | 'consumes-config'
  | 'depends-on-external'
  | 'provides-runtime-state';

export type ConfigMechanismKind =
  | 'property-precedence'
  | 'compose-interpolation-and-env'
  | 'mounted-service-config'
  | 'tls-and-dynamic-authz'
  | 'build-time-vs-runtime-state';

export interface ConfigurationEntry {
  id: string;
  key: string;
  displayName: string;
  description: string;
  category: ConfigCategoryId;
  productArea: ConfigProductArea;
  component: string;
  sourceFiles: readonly SourceReference[];
  defaultValue: string;
  valueType: ConfigValueType;
  required: boolean;
  secret: boolean;
  configurableAt: ConfigurableAtPhase;
  overrideSources: readonly string[];
  profiles: readonly string[];
  restartRequired: boolean;
  validationRules: string;
  failureBehavior: string;
  devBehavior: string;
  prodBehavior: string;
  dependencies: readonly string[];
  relatedFeatures: readonly string[];
  relatedTests: readonly FeatureTestRef[];
  evidenceStatus: ConfigEvidenceStatus;
}

export interface ConfigPrecedenceModel {
  id: string;
  subsystem: string;
  productArea: ConfigProductArea;
  mechanismKind: ConfigMechanismKind;
  precedenceOrder: readonly string[];
  notes: string;
  sourceRefs: readonly SourceReference[];
}

export interface ConfigResolutionStep {
  stepNumber: number;
  title: string;
  mechanism: string;
  hypotheticalExample: string;
  notes: string;
}

export interface Stage8MetadataCounts {
  totalEntries: number;
  secretEntries: number;
  requiredEntries: number;
  byProductArea: Record<ConfigProductArea, number>;
  byCategory: Record<ConfigCategoryId, number>;
  byEvidenceStatus: Record<ConfigEvidenceStatus, number>;
  precedenceModels: number;
  dependencyEdges: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}
