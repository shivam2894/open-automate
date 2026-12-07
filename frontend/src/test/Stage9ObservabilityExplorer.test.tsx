import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  ALERT_ROUTINGS,
  ALERT_RULES,
  CONFIGURATION_ENTRIES,
  EXECUTION_OBSERVABILITY_STAGES,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  LOGGING_COMPONENTS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  OBSERVABILITY_FINDINGS,
  RECORDING_RULES,
  STAGE_0_BASELINE_SHA,
  TRACE_BOUNDARIES,
  TRACE_CONFIGURATIONS,
  TROUBLESHOOTING_SCENARIOS,
  validateSourceReferenceLineRange,
  validateStage9Metadata,
} from '../data/architecture-guide';
import { MonitoringObservabilitySection } from '../components/admin/architecture/observability/MonitoringObservabilitySection';
import ArchitectureGuidePage from '../pages/admin/ArchitectureGuidePage';

vi.mock('../components/magicui', () => ({
  BlurFade: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));

describe('Stage 9 — Monitoring & Observability Explorer', () => {
  it('validates complete Stage 9 metadata with zero errors and exact inventory counts', () => {
    const res = validateStage9Metadata({
      components: OBSERVABILITY_COMPONENTS,
      metrics: METRIC_DEFINITIONS,
      traceConfigs: TRACE_CONFIGURATIONS,
      traceBoundaries: TRACE_BOUNDARIES,
      loggingComponents: LOGGING_COMPONENTS,
      dashboards: GRAFANA_DASHBOARDS,
      recordingRules: RECORDING_RULES,
      alertRules: ALERT_RULES,
      alertRoutings: ALERT_ROUTINGS,
      healthChecks: HEALTH_CHECKS,
      executionStages: EXECUTION_OBSERVABILITY_STAGES,
      findings: OBSERVABILITY_FINDINGS,
      troubleshootingScenarios: TROUBLESHOOTING_SCENARIOS,
    });

    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.dashboards).toBe(14);
    expect(res.counts.totalDashboardPanels).toBe(245);
    expect(res.counts.totalDashboardPanels).toBe(
      GRAFANA_DASHBOARDS.reduce((sum, dashboard) => sum + dashboard.panelCount, 0)
    );
    expect(res.counts.recordingRules).toBe(27);
    expect(res.counts.alertRules).toBe(20);
    expect(res.counts.criticalAlerts).toBe(11);
    expect(res.counts.warningAlerts).toBe(9);
    expect(res.counts.troubleshootingScenarios).toBe(16);
    expect(res.counts.nonExportedMetrics).toBe(1);
  });

  it('rejects runtime-verified claims and exposed private IP literals', () => {
    const badMetric = { ...METRIC_DEFINITIONS[0], evidenceStatus: 'runtime-verified' as const };
    const res = validateStage9Metadata({
      components: OBSERVABILITY_COMPONENTS,
      metrics: [badMetric, ...METRIC_DEFINITIONS.slice(1)],
      traceConfigs: TRACE_CONFIGURATIONS,
      traceBoundaries: TRACE_BOUNDARIES,
      loggingComponents: LOGGING_COMPONENTS,
      dashboards: GRAFANA_DASHBOARDS,
      recordingRules: RECORDING_RULES,
      alertRules: ALERT_RULES,
      alertRoutings: ALERT_ROUTINGS,
      healthChecks: HEALTH_CHECKS,
      executionStages: EXECUTION_OBSERVABILITY_STAGES,
      findings: OBSERVABILITY_FINDINGS,
      troubleshootingScenarios: TROUBLESHOOTING_SCENARIOS,
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('runtime-verified'))).toBe(true);
  });

  it('renders all 10 Stage 9 sub-views, search, textual overview, and preserves gaps', () => {
    const onNavigate = vi.fn();
    const { rerender } = render(
      <MonitoringObservabilitySection
        activeSubSection="overview"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );

    expect(screen.getByTestId('stage9-overview-explorer')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Textual Architecture Summary'));
    expect(screen.getByText(/Textual Telemetry Architecture Summary/i)).toBeInTheDocument();

    // Quick search
    const search = screen.getByLabelText('Search observability catalog');
    fireEvent.change(search, { target: { value: 'oam-exec-slo' } });
    expect(screen.getByRole('listbox')).toBeInTheDocument();

    // Metrics
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="metrics"
        selectedItemId="metric-worker-telemetry-drops"
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-metrics-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/not-exported/i).length).toBeGreaterThan(0);

    // Tracing
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="tracing"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-tracing-explorer')).toBeInTheDocument();
    expect(screen.getByText(/W3C Trace Context Propagation/i)).toBeInTheDocument();

    // Logging
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="logging"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-logging-explorer')).toBeInTheDocument();
    expect(screen.getByText(/No Promtail and no ELK/i)).toBeInTheDocument();

    // Dashboards
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="dashboards"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-dashboards-explorer')).toBeInTheDocument();

    // Rules & Alerts
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="rules-alerts"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-rules-alerts-explorer')).toBeInTheDocument();
    fireEvent.click(screen.getByText(/Recording Rules \(27\)/i));
    expect(screen.getByText('openautomate:controlplane_inventory_valid:bool')).toBeInTheDocument();

    // Health
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="health"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-health-explorer')).toBeInTheDocument();

    // Execution
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="execution"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-execution-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/FOR UPDATE SKIP LOCKED/i).length).toBeGreaterThan(0);

    // Security
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="security"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-security-explorer')).toBeInTheDocument();

    // Troubleshooting
    rerender(
      <MonitoringObservabilitySection
        activeSubSection="troubleshooting"
        selectedItemId="ts-15-redis-memory-limit"
        onNavigateSubSection={onNavigate}
      />
    );
    expect(screen.getByTestId('stage9-troubleshooting-explorer')).toBeInTheDocument();
    expect(screen.getByText(/768 MiB cgroup v2/i)).toBeInTheDocument();
  });

  it('deep-links to ?tab=observability&sub=dashboards via ArchitectureGuidePage', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=observability&sub=dashboards']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('monitoring-observability-section')).toBeInTheDocument();
      expect(screen.getByTestId('stage9-dashboards-explorer')).toBeInTheDocument();
    });
  });

  it('validates cross-stage relatedConfigIds against canonical CONFIGURATION_ENTRIES (F9A-04)', () => {
    const validConfigIds = new Set(CONFIGURATION_ENTRIES.map((e) => e.id));
    const baseInput = {
      components: OBSERVABILITY_COMPONENTS,
      metrics: METRIC_DEFINITIONS,
      traceConfigs: TRACE_CONFIGURATIONS,
      traceBoundaries: TRACE_BOUNDARIES,
      loggingComponents: LOGGING_COMPONENTS,
      dashboards: GRAFANA_DASHBOARDS,
      recordingRules: RECORDING_RULES,
      alertRules: ALERT_RULES,
      alertRoutings: ALERT_ROUTINGS,
      healthChecks: HEALTH_CHECKS,
      executionStages: EXECUTION_OBSERVABILITY_STAGES,
      findings: OBSERVABILITY_FINDINGS,
      troubleshootingScenarios: TROUBLESHOOTING_SCENARIOS,
      validConfigIds,
    };

    // Positive: existing Stage 9 metadata passes with canonical IDs
    expect(validateStage9Metadata(baseInput).valid).toBe(true);

    // Negative: legacy broken IDs cfg-otlp-endpoint and cfg-management-port fail with clear messages
    const badComponents = [
      {
        ...OBSERVABILITY_COMPONENTS[0],
        relatedConfigIds: ['cfg-otlp-endpoint', 'cfg-management-port', ''],
      },
      ...OBSERVABILITY_COMPONENTS.slice(1),
    ];
    const badRes = validateStage9Metadata({ ...baseInput, components: badComponents });
    expect(badRes.valid).toBe(false);
    expect(badRes.errors.some((e) => e.includes('cfg-otlp-endpoint') && e.includes('Cross-stage config validation'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('cfg-management-port') && e.includes('Cross-stage config validation'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('empty relatedConfigIds'))).toBe(true);
  });

  it('validates SourceReference line ranges and path safety (F9A-04)', () => {
    const validRef = {
      path: 'backend/src/main/resources/application.properties',
      symbol: 'Historical descriptive label',
      lineRange: { start: 1, end: 25 },
      commitSha: STAGE_0_BASELINE_SHA,
      referenceType: 'config' as const,
    };
    expect(validateSourceReferenceLineRange(validRef, 100)).toBeNull();
    expect(validateSourceReferenceLineRange({ ...validRef, lineRange: { start: 0, end: 5 } }, 100)?.reason).toContain('start (0)');
    expect(validateSourceReferenceLineRange({ ...validRef, lineRange: { start: 10, end: 5 } }, 100)?.reason).toContain('>= start');
    expect(validateSourceReferenceLineRange({ ...validRef, lineRange: { start: 1, end: 150 } }, 100)?.reason).toContain('exceeds baseline file length');
    expect(validateSourceReferenceLineRange({ ...validRef, path: '../secret' }, 100)?.reason).toContain('traversal');
    expect(validateSourceReferenceLineRange({ ...validRef, path: '' }, 100)?.reason).toContain('empty');
  });

  it('navigates from Overview (cfg-mgmt-server-port) and Distributed Tracing (cfg-otel-endpoint) to Configuration Explorer', async () => {
    // Test A & C: Overview -> cfg-mgmt-server-port
    const { unmount } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=observability&sub=overview']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('stage9-overview-explorer')).toBeInTheDocument();
    });
    // Select Control Plane component and click cfg-mgmt-server-port
    fireEvent.click(screen.getAllByText('Control Plane (Spring Boot Actuator & OTel SDK)')[0]);
    fireEvent.click(screen.getByRole('button', { name: /Config: cfg-mgmt-server-port/i }));

    await waitFor(() => {
      expect(screen.getByTestId('configuration-explorer-section')).toBeInTheDocument();
      expect(screen.getAllByText(/Actuator Management Port/i).length).toBeGreaterThan(0);
    });
    unmount();

    // Test B: Distributed Tracing -> cfg-otel-endpoint
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=observability&sub=tracing']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('stage9-tracing-explorer')).toBeInTheDocument();
    });
    fireEvent.click(screen.getAllByRole('button', { name: /Inspect OTLP Endpoint Config/i })[0]);

    await waitFor(() => {
      expect(screen.getByTestId('configuration-explorer-section')).toBeInTheDocument();
      expect(screen.getAllByText(/OTLP Collector Endpoint/i).length).toBeGreaterThan(0);
    });
  });
});
