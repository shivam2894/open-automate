import {
  SuiteExecutionResult,
  TestCaseGroupSummary,
  TestCaseExecutionSummaryStatus,
} from '../types';

/**
 * Determines whether a suite execution is data-driven based on authoritative metadata
 * or presence of data provider configurations.
 */
export function isDataDrivenSuite(execution?: SuiteExecutionResult | null): boolean {
  if (!execution) return false;
  if (execution.dataDriven === true) return true;
  if (execution.isDataDriven === true) return true;
  if (execution.datasetPath && execution.datasetPath.trim().length > 0) return true;
  if (execution.datasetSha256 && execution.datasetSha256.trim().length > 0) return true;
  if (execution.testCaseGroups && execution.testCaseGroups.some((g) => g.dataDriven)) return true;

  if (execution.testCaseResults && execution.testCaseResults.length > 0) {
    return execution.testCaseResults.some(
      (tc) =>
        (tc.totalIterations !== undefined && tc.totalIterations !== null && tc.totalIterations > 1) ||
        (tc.iterationIndex !== undefined && tc.iterationIndex !== null && tc.iterationIndex > 1) ||
        Boolean(tc.datasetPath && tc.datasetPath.trim().length > 0) ||
        Boolean(tc.iterationDataSummary && tc.iterationDataSummary.trim().length > 0)
    );
  }

  return false;
}

/**
 * Groups raw TestCaseExecutionSummary iteration records into distinct test case summaries.
 * Each data-driven test case aggregates all its iterations into one card, while non-data-driven
 * test cases remain single execution units.
 */
export function getTestCaseGroups(execution?: SuiteExecutionResult | null): TestCaseGroupSummary[] {
  if (!execution) return [];

  // If server pre-populated testCaseGroups, return them
  if (execution.testCaseGroups && execution.testCaseGroups.length > 0) {
    return execution.testCaseGroups;
  }

  const summaries = execution.testCaseResults || [];
  if (summaries.length === 0) return [];

  const groups: TestCaseGroupSummary[] = [];
  let currentGroup: TestCaseGroupSummary | null = null;

  for (const summary of summaries) {
    const isDataDriven =
      (summary.totalIterations !== undefined && summary.totalIterations !== null && summary.totalIterations > 1) ||
      (summary.iterationIndex !== undefined && summary.iterationIndex !== null && summary.iterationIndex > 1) ||
      Boolean(summary.datasetPath && summary.datasetPath.trim().length > 0) ||
      Boolean(summary.iterationDataSummary && summary.iterationDataSummary.trim().length > 0);

    const baseName = summary.testCaseName
      ? summary.testCaseName.replace(/\s*\[\d+\/\d+\]$/, '')
      : summary.testCaseId;

    if (isDataDriven) {
      const continuesCurrent =
        currentGroup !== null &&
        currentGroup.dataDriven &&
        summary.testCaseId === currentGroup.testCaseId &&
        currentGroup.iterations.length < currentGroup.totalIterations;

      if (!continuesCurrent || currentGroup === null) {
        currentGroup = {
          testCaseId: summary.testCaseId,
          testCaseName: baseName,
          dataDriven: true,
          datasetPath: summary.datasetPath || execution.datasetPath || null,
          totalIterations: summary.totalIterations && summary.totalIterations > 0 ? summary.totalIterations : 1,
          completedIterations: 0,
          passedCount: 0,
          failedCount: 0,
          runningCount: 0,
          pendingCount: 0,
          cancelledCount: 0,
          errorCount: 0,
          status: 'QUEUED',
          durationMs: 0,
          errorMessage: null,
          iterations: [],
        };
        groups.push(currentGroup);
      }

      currentGroup.iterations.push(summary);
    } else {
      currentGroup = {
        testCaseId: summary.testCaseId,
        testCaseName: baseName,
        dataDriven: false,
        datasetPath: null,
        totalIterations: 1,
        completedIterations: 0,
        passedCount: 0,
        failedCount: 0,
        runningCount: 0,
        pendingCount: 0,
        cancelledCount: 0,
        errorCount: 0,
        status: summary.status || 'QUEUED',
        durationMs: summary.durationMs || 0,
        errorMessage: summary.errorMessage || null,
        executionId: summary.executionId || null,
        traceArtifact: summary.traceArtifact || null,
        iterations: [summary],
      };
      groups.push(currentGroup);
    }
  }

  // Aggregate counters for each group
  for (const group of groups) {
    let passed = 0;
    let failed = 0;
    let running = 0;
    let pending = 0;
    let cancelled = 0;
    let errors = 0;
    let duration = 0;
    let firstError: string | null = null;

    for (const iter of group.iterations) {
      duration += iter.durationMs || 0;
      if (!firstError && iter.errorMessage && iter.errorMessage.trim().length > 0) {
        firstError = iter.errorMessage;
      }

      const st: TestCaseExecutionSummaryStatus = iter.status || 'QUEUED';
      switch (st) {
        case 'PASSED':
          passed++;
          break;
        case 'FAILED':
          failed++;
          break;
        case 'ERROR':
          failed++;
          errors++;
          break;
        case 'RUNNING':
        case 'CANCEL_PENDING':
          running++;
          break;
        case 'CANCELLED':
          cancelled++;
          break;
        case 'QUEUED':
        case 'NOT_RUN':
        default:
          pending++;
          break;
      }
    }

    group.passedCount = passed;
    group.failedCount = failed;
    group.runningCount = running;
    group.pendingCount = pending;
    group.cancelledCount = cancelled;
    group.errorCount = errors;
    // Running iterations are NOT completed!
    group.completedIterations = passed + failed + cancelled;
    group.durationMs = duration;
    if (!group.errorMessage) {
      group.errorMessage = firstError;
    }

    if (group.dataDriven) {
      if (running > 0) {
        group.status = 'RUNNING';
      } else if (failed > 0) {
        group.status = 'FAILED';
      } else if (cancelled > 0) {
        group.status = 'CANCELLED';
      } else if (passed > 0 && passed === group.totalIterations) {
        group.status = 'PASSED';
      } else if (passed > 0 && pending === 0) {
        group.status = 'PASSED';
      } else if (pending === group.totalIterations) {
        group.status = 'QUEUED';
      } else {
        group.status = 'QUEUED';
      }
    } else if (group.iterations.length > 0) {
      group.status = group.iterations[0].status || 'QUEUED';
    }
  }

  return groups;
}

export interface SuiteAggregatedMetrics {
  totalConfiguredTestCases: number;
  totalPlannedUnits: number;
  completedUnits: number;
  passedUnits: number;
  failedUnits: number;
  errorUnits: number;
  runningUnits: number;
  pendingUnits: number;
  cancelledUnits: number;
  percentComplete: number;
  passRate: number | null;
  totalDurationMs: number;
}

/**
 * Calculates unified suite-level execution metrics across mixed data-driven and non-data-driven test cases.
 */
export function calculateSuiteExecutionMetrics(
  groups: TestCaseGroupSummary[]
): SuiteAggregatedMetrics {
  const totalConfiguredTestCases = groups.length;
  let totalPlannedUnits = 0;
  let passedUnits = 0;
  let failedUnits = 0;
  let errorUnits = 0;
  let runningUnits = 0;
  let pendingUnits = 0;
  let cancelledUnits = 0;
  let completedUnits = 0;
  let totalDurationMs = 0;

  for (const g of groups) {
    totalPlannedUnits += g.totalIterations;
    passedUnits += g.passedCount;
    failedUnits += g.failedCount;
    errorUnits += g.errorCount || 0;
    runningUnits += g.runningCount;
    pendingUnits += g.pendingCount;
    cancelledUnits += g.cancelledCount;
    completedUnits += g.completedIterations;
    totalDurationMs += g.durationMs || 0;
  }

  // Handle initialization failure or 0 planned iterations safely without dividing by zero
  const percentComplete =
    totalPlannedUnits > 0 ? Math.min(100, Math.round((completedUnits / totalPlannedUnits) * 100)) : 0;

  // Pass Rate = Passed / Completed Terminal Units * 100 (excluding RUNNING or PENDING)
  const terminalUnits = passedUnits + failedUnits + cancelledUnits;
  const passRate =
    terminalUnits > 0 ? Math.round((passedUnits / terminalUnits) * 100) : null;

  return {
    totalConfiguredTestCases,
    totalPlannedUnits,
    completedUnits,
    passedUnits,
    failedUnits,
    errorUnits,
    runningUnits,
    pendingUnits,
    cancelledUnits,
    percentComplete,
    passRate,
    totalDurationMs,
  };
}

