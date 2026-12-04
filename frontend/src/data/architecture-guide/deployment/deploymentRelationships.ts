import type { SourceReference } from '../types';
import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import { DEPLOYMENT_SERVICES } from './deploymentCatalog';
import type { DeploymentRelationship } from './deploymentTypes';

const DC_REF: SourceReference = {
  path: 'docker/docker-compose.yml',
  symbol: 'canonical compose relationships',
  lineRange: { start: 1, end: 1155 },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType: 'config',
};

export const DEPLOYMENT_RELATIONSHIPS: readonly DeploymentRelationship[] = [
  ...DEPLOYMENT_SERVICES.flatMap((svc) => [
    ...svc.networkIds.map(
      (netId): DeploymentRelationship => ({
        id: `rel-${svc.id}-${netId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'attaches-to-network',
        toType: 'network',
        toId: netId,
        notes: `${svc.serviceName} attaches to ${netId}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.volumeIds.map(
      (volId): DeploymentRelationship => ({
        id: `rel-${svc.id}-${volId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'mounts-volume',
        toType: 'volume',
        toId: volId,
        notes: `${svc.serviceName} mounts persistent volume ${volId}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.dependsOnServiceIds.map(
      (depId): DeploymentRelationship => ({
        id: `rel-${svc.id}-dep-${depId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'depends-on-service',
        toType: 'service',
        toId: depId,
        notes: `${svc.serviceName} waits for ${depId} (service_healthy)`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.relatedConfigIds.map(
      (cfgId): DeploymentRelationship => ({
        id: `rel-${svc.id}-cfg-${cfgId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'uses-config',
        toType: 'config',
        toId: cfgId,
        notes: `${svc.serviceName} consumes Stage 8 config ${cfgId}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.relatedObservabilityIds.map(
      (obsId): DeploymentRelationship => ({
        id: `rel-${svc.id}-obs-${obsId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'monitored-by',
        toType: 'observability',
        toId: obsId,
        notes: `${svc.serviceName} links to Stage 9 ${obsId}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.relatedFindingIds.map(
      (findId): DeploymentRelationship => ({
        id: `rel-${svc.id}-find-${findId}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'affected-by-finding',
        toType: 'finding',
        toId: findId,
        notes: `${svc.serviceName} is affected by ${findId}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
    ...svc.relatedStage2Ids.map(
      (s2Id): DeploymentRelationship => ({
        id: `rel-${svc.id}-s2-${s2Id}`,
        fromType: 'service',
        fromId: svc.id,
        relationship: 'cross-stage-link',
        toType: 'stage-2',
        toId: s2Id,
        notes: `${svc.serviceName} maps to Stage 2 deployment component ${s2Id}`,
        sourceFiles: [svc.sourceFiles[0] ?? DC_REF],
      })
    ),
  ]),
];
