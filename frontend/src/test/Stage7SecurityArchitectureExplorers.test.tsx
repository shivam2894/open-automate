import React from 'react';
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import {
  API_TOKEN_DEFINITIONS,
  AUTHORIZATION_MATRIX,
  AUTHORIZATION_ROLES,
  AUTH_FLOW_STEPS,
  AUTH_MECHANISMS,
  BROWSER_SECURITY_EXEMPTIONS,
  ENCRYPTION_DEFINITIONS,
  NGINX_ROUTES,
  PROJECT_ISOLATION_RULES,
  SECRET_DEFINITIONS,
  SECURITY_COMPONENTS,
  SECURITY_CONTROLS,
  SECURITY_FINDINGS,
  SECURITY_TESTS,
  THREAT_CATALOG,
  TRUST_BOUNDARIES,
  WORKER_SECURITY_DEFINITIONS,
  validateStage7Metadata,
} from '../data/architecture-guide';
import { SecurityArchitectureSection } from '../components/admin/architecture/security/SecurityArchitectureSection';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';

vi.mock('@xyflow/react', async () => {
  const ReactMod = await import('react');
  return {
    ReactFlow: ({
      nodes,
      edges,
      onEdgeClick,
    }: {
      nodes: Array<{ id: string }>;
      edges: Array<{ id: string }>;
      onEdgeClick?: (_e: unknown, edge: { id: string }) => void;
    }) => (
      <div data-testid="mock-stage7-reactflow">
        <span>Nodes: {nodes.length}</span>
        <span>Edges: {edges.length}</span>
        {edges[0] && (
          <button type="button" onClick={() => onEdgeClick?.({}, edges[0])}>
            Select First Trust Boundary
          </button>
        )}
      </div>
    ),
    Background: () => null,
    BackgroundVariant: { Dots: 'dots', Lines: 'lines', Cross: 'cross' },
    Controls: () => null,
    MiniMap: () => null,
    BaseEdge: () => null,
    EdgeLabelRenderer: ({ children }: { children?: React.ReactNode }) => <>{children}</>,
    getBezierPath: () => ['M 0 0 L 10 10', 5, 5],
    getSmoothStepPath: () => ['M 0 0 L 10 10', 5, 5],
    useNodesState: <T,>(initial: T[]) => {
      const [nodes, setNodes] = ReactMod.useState<T[]>(initial);
      return [nodes, setNodes, () => {}] as const;
    },
    useEdgesState: <T,>(initial: T[]) => {
      const [edges, setEdges] = ReactMod.useState<T[]>(initial);
      return [edges, setEdges, () => {}] as const;
    },
    MarkerType: { ArrowClosed: 'arrowclosed' },
  };
});

describe('Stage 7 — Security Architecture Explorer Metadata & UI', () => {
  it('validates complete Stage 7 security metadata with zero errors and no secret literals', () => {
    const res = validateStage7Metadata({
      securityComponents: SECURITY_COMPONENTS,
      trustBoundaries: TRUST_BOUNDARIES,
      authMechanisms: AUTH_MECHANISMS,
      authFlowSteps: AUTH_FLOW_STEPS,
      roles: AUTHORIZATION_ROLES,
      authorizationRules: AUTHORIZATION_MATRIX,
      projectIsolationRules: PROJECT_ISOLATION_RULES,
      apiTokenDefinitions: API_TOKEN_DEFINITIONS,
      workerSecurityDefinitions: WORKER_SECURITY_DEFINITIONS,
      browserExemptions: BROWSER_SECURITY_EXEMPTIONS,
      nginxRoutes: NGINX_ROUTES,
      secretCategories: SECRET_DEFINITIONS,
      encryptionMechanisms: ENCRYPTION_DEFINITIONS,
      securityControls: SECURITY_CONTROLS,
      securityTests: SECURITY_TESTS,
      threats: THREAT_CATALOG,
      findings: SECURITY_FINDINGS,
    });

    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.securityComponents).toBe(8);
    expect(res.counts.trustBoundaries).toBe(8);
    expect(res.counts.roles).toBe(5);
    expect(res.counts.findings).toBe(7);
    expect(res.counts.uniqueSourceRefs).toBeGreaterThanOrEqual(70);
  });

  it('renders all 9 Stage 7 security sub-views without exposing raw tokens', () => {
    const onNavigate = vi.fn();
    const onOpenStage4 = vi.fn();
    const onOpenStage6 = vi.fn();

    const { rerender } = render(
      <SecurityArchitectureSection
        activeSubSection="overview"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );

    expect(screen.getByTestId('stage7-overview-explorer')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Textual Trust Map'));
    expect(screen.getByText('Textual Trust Boundary Summary')).toBeInTheDocument();

    // Auth & Sessions
    rerender(
      <SecurityArchitectureSection
        activeSubSection="authentication"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-authentication-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/JSESSIONID/i).length).toBeGreaterThan(0);

    // Roles & RBAC
    rerender(
      <SecurityArchitectureSection
        activeSubSection="authorization"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-authorization-explorer')).toBeInTheDocument();
    expect(screen.getByText(/DevAdminRoute \(UI Guard\) vs\. Backend & Nginx Enforcement/i)).toBeInTheDocument();

    // Project Isolation
    rerender(
      <SecurityArchitectureSection
        activeSubSection="project-isolation"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-isolation-explorer')).toBeInTheDocument();

    // oat_ & owk_ Tokens
    rerender(
      <SecurityArchitectureSection
        activeSubSection="tokens-worker"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-tokens-worker-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/<REDACTED>/).length).toBeGreaterThan(0);

    // CSRF / CORS / WS
    rerender(
      <SecurityArchitectureSection
        activeSubSection="browser-security"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-browser-explorer')).toBeInTheDocument();

    // Nginx & Ports
    rerender(
      <SecurityArchitectureSection
        activeSubSection="infrastructure"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-infra-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/9000:9000/).length).toBeGreaterThan(0);

    // Secrets & Crypto
    rerender(
      <SecurityArchitectureSection
        activeSubSection="secrets-encryption"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-secrets-explorer')).toBeInTheDocument();
    expect(screen.getByText(/Encoding \(Not Encryption\)/i)).toBeInTheDocument();

    // Controls, Tests & Risks
    rerender(
      <SecurityArchitectureSection
        activeSubSection="controls-threats"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
        onOpenStage6={onOpenStage6}
      />
    );
    expect(screen.getByTestId('stage7-controls-threats-explorer')).toBeInTheDocument();
    expect(screen.getByText('F7-01')).toBeInTheDocument();
  });

  it('deep-links to ?tab=security&sub=controls-threats via ArchitectureGuidePage', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=security&sub=controls-threats']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('security-architecture-section')).toBeInTheDocument();
      expect(screen.getByTestId('stage7-controls-threats-explorer')).toBeInTheDocument();
    });
  });
});
