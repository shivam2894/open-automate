import type { SourceReference } from '../types';
import type {
  BrowserAction,
  BrowserLifecycleEvent,
  ControlFlowFeature,
  EngineDependency,
  ExecutionEngineComponent,
  ExecutionErrorCategory,
  LocatorStrategy,
  PipelineStage,
  RetryPolicyInfo,
  SimulatorScenario,
  Stage5MetadataCounts,
} from './executionEngineTypes';

export interface Stage5ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage5MetadataCounts;
}

export function computeStage5MetadataCounts(params: {
  engineComponents: readonly ExecutionEngineComponent[];
  engineDependencies: readonly EngineDependency[];
  pipelineStages: readonly PipelineStage[];
  browserLifecycleEvents: readonly BrowserLifecycleEvent[];
  locatorStrategies: readonly LocatorStrategy[];
  browserActions: readonly BrowserAction[];
  controlFlowFeatures: readonly ControlFlowFeature[];
  errorCategories: readonly ExecutionErrorCategory[];
  retryPolicies: readonly RetryPolicyInfo[];
  simulatorScenarios: readonly SimulatorScenario[];
}): Stage5MetadataCounts {
  const sources = new Set<string>();
  const tests = new Set<string>();

  const addRefs = (refs: readonly SourceReference[]) => {
    for (const r of refs) sources.add(`${r.path}#${r.symbol ?? ''}`);
  };

  for (const c of params.engineComponents) {
    addRefs(c.sourceRefs);
    for (const t of c.testRefs) tests.add(t.path);
  }
  for (const p of params.pipelineStages) {
    addRefs(p.sourceRefs);
    for (const t of p.testRefs) tests.add(t.path);
  }
  for (const b of params.browserLifecycleEvents) {
    addRefs(b.sourceRefs);
    for (const t of b.testRefs) tests.add(t.path);
  }
  for (const l of params.locatorStrategies) {
    addRefs(l.sourceRefs);
    for (const t of l.testRefs) tests.add(t.path);
  }
  for (const a of params.browserActions) {
    addRefs(a.sourceRefs);
    for (const t of a.testRefs) tests.add(t.path);
  }
  for (const cf of params.controlFlowFeatures) {
    addRefs(cf.sourceRefs);
    for (const t of cf.testRefs) tests.add(t.path);
  }
  for (const er of params.errorCategories) {
    addRefs(er.sourceRefs);
    for (const t of er.testRefs) tests.add(t.path);
  }
  for (const rp of params.retryPolicies) addRefs(rp.sourceRefs);

  let simulatorSteps = 0;
  for (const sc of params.simulatorScenarios) {
    simulatorSteps += sc.steps.length;
    for (const st of sc.steps) addRefs(st.sourceRefs);
  }

  return {
    engineComponents: params.engineComponents.length,
    engineDependencies: params.engineDependencies.length,
    pipelineStages: params.pipelineStages.length,
    browserLifecycleEvents: params.browserLifecycleEvents.length,
    locatorStrategies: params.locatorStrategies.length,
    browserActions: params.browserActions.length,
    controlFlowFeatures: params.controlFlowFeatures.length,
    errorCategories: params.errorCategories.length,
    retryPolicies: params.retryPolicies.length,
    simulatorScenarios: params.simulatorScenarios.length,
    simulatorSteps,
    uniqueSourceRefs: sources.size,
    uniqueTestRefs: tests.size,
  };
}

export function validateStage5Metadata(params: {
  engineComponents: readonly ExecutionEngineComponent[];
  engineDependencies: readonly EngineDependency[];
  pipelineStages: readonly PipelineStage[];
  browserLifecycleEvents: readonly BrowserLifecycleEvent[];
  locatorStrategies: readonly LocatorStrategy[];
  browserActions: readonly BrowserAction[];
  controlFlowFeatures: readonly ControlFlowFeature[];
  errorCategories: readonly ExecutionErrorCategory[];
  retryPolicies: readonly RetryPolicyInfo[];
  simulatorScenarios: readonly SimulatorScenario[];
}): Stage5ValidationResult {
  const errors: string[] = [];

  const checkUnique = (items: readonly { id: string }[], label: string) => {
    const seen = new Set<string>();
    for (const item of items) {
      if (seen.has(item.id)) errors.push(`Duplicate ${label} id '${item.id}'`);
      seen.add(item.id);
    }
    return seen;
  };

  const compIds = checkUnique(params.engineComponents, 'ExecutionEngineComponent');
  checkUnique(params.pipelineStages, 'PipelineStage');
  checkUnique(params.browserLifecycleEvents, 'BrowserLifecycleEvent');
  checkUnique(params.locatorStrategies, 'LocatorStrategy');
  checkUnique(params.browserActions, 'BrowserAction');
  checkUnique(params.controlFlowFeatures, 'ControlFlowFeature');
  checkUnique(params.errorCategories, 'ExecutionErrorCategory');
  const retryIds = checkUnique(params.retryPolicies, 'RetryPolicyInfo');
  checkUnique(params.simulatorScenarios, 'SimulatorScenario');

  for (const dep of params.engineDependencies) {
    if (!compIds.has(dep.fromComponentId)) {
      errors.push(`EngineDependency '${dep.id}': missing fromComponentId '${dep.fromComponentId}'`);
    }
    if (!compIds.has(dep.toComponentId)) {
      errors.push(`EngineDependency '${dep.id}': missing toComponentId '${dep.toComponentId}'`);
    }
  }

  for (const comp of params.engineComponents) {
    for (const depId of comp.dependencies) {
      if (!compIds.has(depId)) {
        errors.push(`ExecutionEngineComponent '${comp.id}': unknown dependency '${depId}'`);
      }
    }
  }

  for (const err of params.errorCategories) {
    if (err.retryPolicyId && !retryIds.has(err.retryPolicyId)) {
      errors.push(`ExecutionErrorCategory '${err.id}': unknown retryPolicyId '${err.retryPolicyId}'`);
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: computeStage5MetadataCounts(params),
  };
}
