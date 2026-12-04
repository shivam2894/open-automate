import type {
  ArchitectureComponent,
  FeatureCatalogEntry,
  SourceReference,
} from './types';
import type {
  DataFlow,
  DatabaseInteraction,
  EventDefinition,
  ExecutionState,
  ExecutionTransition,
  MessagingEndpoint,
  MessagingRelationship,
  SequenceDiagram,
  Stage4MetadataCounts,
} from './stage4Types';

export interface Stage4ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage4MetadataCounts;
}

function validateSourceRef(
  ref: SourceReference,
  context: string,
  errors: string[]
): void {
  if (!ref.path || ref.path.trim().length === 0) {
    errors.push(`${context}: empty source reference path`);
  }
  if (!/^[0-9a-f]{40}$/.test(ref.commitSha)) {
    errors.push(`${context}: invalid commitSha '${ref.commitSha}'`);
  }
}

export function computeStage4MetadataCounts(params: {
  dataFlows: readonly DataFlow[];
  sequenceDiagrams: readonly SequenceDiagram[];
  messagingEndpoints: readonly MessagingEndpoint[];
  messagingRelationships: readonly MessagingRelationship[];
  eventDefinitions: readonly EventDefinition[];
  databaseInteractions: readonly DatabaseInteraction[];
  executionStates: readonly ExecutionState[];
  executionTransitions: readonly ExecutionTransition[];
}): Stage4MetadataCounts {
  const uniqueSources = new Set<string>();
  const uniqueTests = new Set<string>();

  const addSrc = (refs: readonly SourceReference[]) => {
    for (const r of refs) uniqueSources.add(`${r.path}#${r.symbol ?? ''}`);
  };

  let dataFlowNodes = 0;
  let dataFlowEdges = 0;
  for (const df of params.dataFlows) {
    dataFlowNodes += df.nodes.length;
    dataFlowEdges += df.edges.length;
    for (const n of df.nodes) {
      addSrc(n.sourceRefs);
      for (const t of n.testRefs) uniqueTests.add(t.path);
    }
    for (const e of df.edges) addSrc(e.sourceRefs);
  }

  let participants = 0;
  let messages = 0;
  for (const seq of params.sequenceDiagrams) {
    participants += seq.participants.length;
    messages += seq.messages.length;
    for (const m of seq.messages) addSrc(m.sourceRefs);
    for (const t of seq.testRefs) uniqueTests.add(t.path);
  }

  for (const ep of params.messagingEndpoints) addSrc(ep.sourceRefs);
  for (const ev of params.eventDefinitions) {
    addSrc(ev.sourceRefs);
    for (const t of ev.testRefs) uniqueTests.add(t.path);
  }

  let transactionBoundaries = 0;
  for (const db of params.databaseInteractions) {
    transactionBoundaries += db.boundaries.length;
    uniqueSources.add(`${db.migrationFile}#migration`);
    for (const b of db.boundaries) addSrc(b.sourceRefs);
    for (const t of db.testRefs) uniqueTests.add(t.path);
  }

  for (const st of params.executionStates) {
    addSrc(st.sourceRefs);
    for (const t of st.testRefs) uniqueTests.add(t.path);
  }
  for (const tr of params.executionTransitions) addSrc(tr.sourceRefs);

  return {
    dataFlows: params.dataFlows.length,
    dataFlowNodes,
    dataFlowEdges,
    sequenceDiagrams: params.sequenceDiagrams.length,
    participants,
    messages,
    eventDefinitions: params.eventDefinitions.length,
    messagingEndpoints: params.messagingEndpoints.length,
    messagingRelationships: params.messagingRelationships.length,
    databaseInteractions: params.databaseInteractions.length,
    transactionBoundaries,
    executionStates: params.executionStates.length,
    executionTransitions: params.executionTransitions.length,
    uniqueSourceRefs: uniqueSources.size,
    uniqueTestRefs: uniqueTests.size,
  };
}

export function validateStage4Metadata(params: {
  dataFlows: readonly DataFlow[];
  sequenceDiagrams: readonly SequenceDiagram[];
  messagingEndpoints: readonly MessagingEndpoint[];
  messagingRelationships: readonly MessagingRelationship[];
  eventDefinitions: readonly EventDefinition[];
  databaseInteractions: readonly DatabaseInteraction[];
  executionStates: readonly ExecutionState[];
  executionTransitions: readonly ExecutionTransition[];
  components: readonly ArchitectureComponent[];
  features: readonly FeatureCatalogEntry[];
}): Stage4ValidationResult {
  const errors: string[] = [];
  const componentIds = new Set(params.components.map((c) => c.id));
  const featureIds = new Set(params.features.map((f) => f.id));
  const sequenceIds = new Set(params.sequenceDiagrams.map((s) => s.id));
  const dataFlowIds = new Set(params.dataFlows.map((d) => d.id));

  // 1. Data Flows
  const seenDfIds = new Set<string>();
  for (const df of params.dataFlows) {
    if (seenDfIds.has(df.id)) errors.push(`Duplicate DataFlow id '${df.id}'`);
    seenDfIds.add(df.id);

    const nodeIds = new Set<string>();
    for (const n of df.nodes) {
      if (nodeIds.has(n.id)) errors.push(`DataFlow '${df.id}': duplicate node '${n.id}'`);
      nodeIds.add(n.id);
      if (n.componentId && !componentIds.has(n.componentId)) {
        errors.push(`DataFlow '${df.id}' node '${n.id}': unknown componentId '${n.componentId}'`);
      }
      for (const r of n.sourceRefs) validateSourceRef(r, `DataFlow '${df.id}' node '${n.id}'`, errors);
    }
    for (const e of df.edges) {
      if (!nodeIds.has(e.fromNodeId)) errors.push(`DataFlow '${df.id}' edge '${e.id}': missing fromNodeId '${e.fromNodeId}'`);
      if (!nodeIds.has(e.toNodeId)) errors.push(`DataFlow '${df.id}' edge '${e.id}': missing toNodeId '${e.toNodeId}'`);
      for (const r of e.sourceRefs) validateSourceRef(r, `DataFlow '${df.id}' edge '${e.id}'`, errors);
    }
    for (const sid of df.relatedSequenceIds) {
      if (!sequenceIds.has(sid)) errors.push(`DataFlow '${df.id}': unknown relatedSequenceId '${sid}'`);
    }
    for (const fid of df.relatedFeatureIds) {
      if (!featureIds.has(fid)) errors.push(`DataFlow '${df.id}': unknown relatedFeatureId '${fid}'`);
    }
    if (df.textualFlow.length === 0) {
      errors.push(`DataFlow '${df.id}': missing textualFlow`);
    }
  }

  // 2. Sequence Diagrams
  const seenSeqIds = new Set<string>();
  for (const seq of params.sequenceDiagrams) {
    if (seenSeqIds.has(seq.id)) errors.push(`Duplicate SequenceDiagram id '${seq.id}'`);
    seenSeqIds.add(seq.id);

    const participantIds = new Set<string>();
    for (const p of seq.participants) {
      if (participantIds.has(p.id)) errors.push(`Sequence '${seq.id}': duplicate participant '${p.id}'`);
      participantIds.add(p.id);
      if (p.componentId && !componentIds.has(p.componentId)) {
        errors.push(`Sequence '${seq.id}' participant '${p.id}': unknown componentId '${p.componentId}'`);
      }
    }

    const messageIds = new Set(seq.messages.map((m) => m.id));
    const branchIds = new Set(seq.branches.map((b) => b.id));
    for (const br of seq.branches) {
      if (br.targetStepId && !messageIds.has(br.targetStepId)) {
        errors.push(`Sequence '${seq.id}' branch '${br.id}': unknown targetStepId '${br.targetStepId}'`);
      }
    }

    for (const m of seq.messages) {
      if (!participantIds.has(m.fromParticipantId)) {
        errors.push(`Sequence '${seq.id}' msg '${m.id}': invalid fromParticipantId '${m.fromParticipantId}'`);
      }
      if (!participantIds.has(m.toParticipantId)) {
        errors.push(`Sequence '${seq.id}' msg '${m.id}': invalid toParticipantId '${m.toParticipantId}'`);
      }
      if (m.branchId && !branchIds.has(m.branchId)) {
        errors.push(`Sequence '${seq.id}' msg '${m.id}': unknown branchId '${m.branchId}'`);
      }
      for (const r of m.sourceRefs) validateSourceRef(r, `Sequence '${seq.id}' msg '${m.id}'`, errors);
    }

    if (seq.relatedDataFlowId && !dataFlowIds.has(seq.relatedDataFlowId)) {
      errors.push(`Sequence '${seq.id}': unknown relatedDataFlowId '${seq.relatedDataFlowId}'`);
    }
    for (const fid of seq.relatedFeatureIds) {
      if (!featureIds.has(fid)) errors.push(`Sequence '${seq.id}': unknown relatedFeatureId '${fid}'`);
    }
  }

  // 3. Messaging Endpoints, Relationships & Events
  const endpointIds = new Set<string>();
  for (const ep of params.messagingEndpoints) {
    if (endpointIds.has(ep.id)) errors.push(`Duplicate MessagingEndpoint id '${ep.id}'`);
    endpointIds.add(ep.id);
    if (ep.componentId && !componentIds.has(ep.componentId)) {
      errors.push(`MessagingEndpoint '${ep.id}': unknown componentId '${ep.componentId}'`);
    }
    for (const r of ep.sourceRefs) validateSourceRef(r, `MessagingEndpoint '${ep.id}'`, errors);
  }
  for (const rel of params.messagingRelationships) {
    if (!endpointIds.has(rel.fromEndpointId)) errors.push(`MessagingRelationship '${rel.id}': missing fromEndpointId '${rel.fromEndpointId}'`);
    if (!endpointIds.has(rel.toEndpointId)) errors.push(`MessagingRelationship '${rel.id}': missing toEndpointId '${rel.toEndpointId}'`);
  }
  const eventIds = new Set<string>();
  for (const ev of params.eventDefinitions) {
    if (eventIds.has(ev.id)) errors.push(`Duplicate EventDefinition id '${ev.id}'`);
    eventIds.add(ev.id);
    if (!endpointIds.has(ev.producerEndpointId)) errors.push(`Event '${ev.id}': unknown producerEndpointId '${ev.producerEndpointId}'`);
    if (!endpointIds.has(ev.consumerEndpointId)) errors.push(`Event '${ev.id}': unknown consumerEndpointId '${ev.consumerEndpointId}'`);
    for (const r of ev.sourceRefs) validateSourceRef(r, `Event '${ev.id}'`, errors);
  }

  // 4. Database Interactions
  const dbIds = new Set<string>();
  for (const db of params.databaseInteractions) {
    if (dbIds.has(db.id)) errors.push(`Duplicate DatabaseInteraction id '${db.id}'`);
    dbIds.add(db.id);
    if (!db.migrationFile) errors.push(`DatabaseInteraction '${db.id}': missing migrationFile`);
    for (const b of db.boundaries) {
      for (const r of b.sourceRefs) validateSourceRef(r, `DatabaseInteraction '${db.id}' boundary '${b.id}'`, errors);
    }
    for (const sid of db.relatedSequenceIds) {
      if (!sequenceIds.has(sid)) errors.push(`DatabaseInteraction '${db.id}': unknown relatedSequenceId '${sid}'`);
    }
  }

  // 5. Execution Lifecycle States & Transitions
  const stateIds = new Set<string>();
  for (const st of params.executionStates) {
    if (stateIds.has(st.id)) errors.push(`Duplicate ExecutionState id '${st.id}'`);
    stateIds.add(st.id);
    for (const r of st.sourceRefs) validateSourceRef(r, `ExecutionState '${st.id}'`, errors);
  }
  for (const tr of params.executionTransitions) {
    if (!stateIds.has(tr.fromStateId)) errors.push(`ExecutionTransition '${tr.id}': missing fromStateId '${tr.fromStateId}'`);
    if (!stateIds.has(tr.toStateId)) errors.push(`ExecutionTransition '${tr.id}': missing toStateId '${tr.toStateId}'`);
    if (tr.relatedSequenceId && !sequenceIds.has(tr.relatedSequenceId)) {
      errors.push(`ExecutionTransition '${tr.id}': unknown relatedSequenceId '${tr.relatedSequenceId}'`);
    }
    for (const r of tr.sourceRefs) validateSourceRef(r, `ExecutionTransition '${tr.id}'`, errors);
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: computeStage4MetadataCounts(params),
  };
}
