import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import {
  COMPOSE_MANIFESTS,
  DEPLOYMENT_ENVIRONMENTS,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  HOST_PREREQUISITES,
  PERSISTENT_VOLUMES,
} from '../data/architecture-guide';
import { DeploymentExplorerSection } from '../components/admin/architecture/deployment/DeploymentExplorerSection';
import { DeploymentTopologyGraph } from '../components/admin/architecture/deployment/DeploymentTopologyGraph';
import ArchitectureGuidePage from '../pages/admin/ArchitectureGuidePage';

if (typeof globalThis.ResizeObserver === 'undefined') {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
}

vi.mock('../components/magicui', () => ({
  BlurFade: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));

describe('Stage 10C — Deployment Explorer UI & Routing', () => {
  it('routes to Deployment Explorer tab and handles direct subsection + item deep links and invalid params', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=deployment&sub=services&item=svc-control-plane']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Deployment Explorer' })).toBeInTheDocument();
    });

    expect(screen.getByRole('heading', { name: 'openautomate-control-plane' })).toBeInTheDocument();
    expect(screen.getByText(/<private-registry>\/openautomate\/control-plane/i)).toBeInTheDocument();

    // Navigating to Overview subsection within Deployment Explorer
    const subNav = screen.getByRole('navigation', { name: 'Deployment Explorer Subsections' });
    fireEvent.click(within(subNav).getByRole('button', { name: 'Overview' }));
    expect(screen.getByText(/Documented Architecture Baseline/i)).toBeInTheDocument();
  });

  it('gracefully falls back to overview when URL contains an invalid sub or item', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=deployment&sub=nonexistent-sub&item=bad-id']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/Documented Architecture Baseline/i)).toBeInTheDocument();
    });
  });

  it('renders all 10 subsections and exposes all 19 services, cross-stage links, and quick search', () => {
    const onNavigateSub = vi.fn();
    const onOpenArch = vi.fn();
    const onOpenStage = vi.fn();

    const { rerender } = render(
      <DeploymentExplorerSection
        activeSubSection="overview"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
        onOpenArchitectureComponent={onOpenArch}
        onOpenStage={onOpenStage}
      />
    );

    // Overview inventory cards
    expect(screen.getByText('Canonical Services')).toBeInTheDocument();
    expect(screen.getByText('19')).toBeInTheDocument();
    expect(screen.getByText('Compose Manifests')).toBeInTheDocument();
    expect(screen.getByText('Docker Networks')).toBeInTheDocument();
    expect(screen.getByText('Persistent Volumes')).toBeInTheDocument();

    // Quick search across services/findings/configs
    const searchInput = screen.getByLabelText('Search deployment explorer');
    fireEvent.change(searchInput, { target: { value: 'F10A-03' } });
    expect(screen.getByRole('region', { name: 'Deployment search results' })).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /F10A-03: No Flyway Undo/i }));
    expect(onNavigateSub).toHaveBeenCalledWith('troubleshooting', 'F10A-03');

    // Services Explorer: 19 services + cross-stage links
    rerender(
      <DeploymentExplorerSection
        activeSubSection="services"
        selectedItemId="svc-control-plane"
        onNavigateSubSection={onNavigateSub}
        onOpenArchitectureComponent={onOpenArch}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByText(`Services (${DEPLOYMENT_SERVICES.length} / ${DEPLOYMENT_SERVICES.length})`)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /dep-control-plane/i }));
    expect(onOpenArch).toHaveBeenCalledWith('dep-control-plane');

    fireEvent.click(screen.getByRole('button', { name: 'spring.profiles.active' }));
    expect(onOpenStage).toHaveBeenCalledWith('config', 'inventory', 'cfg-spring-profiles-active');

    fireEvent.click(screen.getByRole('button', { name: /Control Plane \(Spring Boot Actuator & OTel SDK\)/i }));
    expect(onOpenStage).toHaveBeenCalledWith('observability', 'overview', 'obs-comp-control-plane');
  });

  it('renders manifests (7), networks (9), storage (10), config-secrets, environments (4/6), and findings (8)', () => {
    const onNavigateSub = vi.fn();
    const onOpenStage = vi.fn();

    const { rerender } = render(
      <DeploymentExplorerSection
        activeSubSection="manifests"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
      />
    );
    for (const m of COMPOSE_MANIFESTS) {
      expect(screen.getAllByText(m.path).length).toBeGreaterThan(0);
    }

    rerender(
      <DeploymentExplorerSection
        activeSubSection="networks"
        selectedItemId="net-frontend"
        onNavigateSubSection={onNavigateSub}
      />
    );
    expect(screen.getByText(/Network Membership ≠ Application Authorization/i)).toBeInTheDocument();
    for (const n of DOCKER_NETWORKS) {
      expect(screen.getAllByText(n.name).length).toBeGreaterThan(0);
    }

    rerender(
      <DeploymentExplorerSection
        activeSubSection="storage"
        selectedItemId="vol-postgres-data"
        onNavigateSubSection={onNavigateSub}
      />
    );
    for (const v of PERSISTENT_VOLUMES) {
      expect(screen.getAllByText(v.name).length).toBeGreaterThan(0);
    }

    rerender(
      <DeploymentExplorerSection
        activeSubSection="config-secrets"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
        onOpenStage={onOpenStage}
      />
    );
    expect(screen.getByText(/Deployment Configuration & Secrets Mapping/i)).toBeInTheDocument();
    expect(screen.getAllByText('Secret').length).toBeGreaterThan(0);

    rerender(
      <DeploymentExplorerSection
        activeSubSection="environments"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
      />
    );
    for (const env of DEPLOYMENT_ENVIRONMENTS) {
      expect(screen.getByText(env.name)).toBeInTheDocument();
    }
    for (const hp of HOST_PREREQUISITES) {
      expect(screen.getByText(hp.title)).toBeInTheDocument();
    }

    rerender(
      <DeploymentExplorerSection
        activeSubSection="troubleshooting"
        selectedItemId="F10A-01"
        onNavigateSubSection={onNavigateSub}
      />
    );
    for (const f of DEPLOYMENT_FINDINGS) {
      expect(screen.getAllByText(f.id).length).toBeGreaterThan(0);
    }
    fireEvent.click(screen.getByRole('button', { name: 'HIGH' }));
    expect(screen.getAllByText('HIGH').length).toBeGreaterThan(0);
  });

  it('supports deterministic step-through in CI/CD Pipeline and Lifecycle Explorers including Flyway rollback warning', () => {
    const onNavigateSub = vi.fn();

    const { rerender } = render(
      <DeploymentExplorerSection
        activeSubSection="pipeline"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
      />
    );
    expect(screen.getByText(/Step 1 of 4:/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Next step' }));
    expect(screen.getByText(/Step 2 of 4:/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Previous step' }));
    expect(screen.getByText(/Step 1 of 4:/i)).toBeInTheDocument();

    rerender(
      <DeploymentExplorerSection
        activeSubSection="lifecycle"
        selectedItemId={null}
        onNavigateSubSection={onNavigateSub}
      />
    );
    expect(screen.getByText(/Database Rollback Limitation \(F10A-03\)/i)).toBeInTheDocument();
    expect(screen.getByText(/does NOT automatically reverse Flyway database migrations/i)).toBeInTheDocument();
  });

  it('provides accessible textual equivalent and viewport controls on DeploymentTopologyGraph', () => {
    const onSelectNode = vi.fn();
    render(
      <DeploymentTopologyGraph
        mode="topology"
        selectedId="svc-nginx"
        onSelectNode={onSelectNode}
        title="Test Topology"
      />
    );

    expect(screen.getByRole('button', { name: 'Fit graph to view' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reset graph viewport' })).toBeInTheDocument();

    const toggleBtn = screen.getByRole('button', { name: /Textual Equivalent/i });
    fireEvent.click(toggleBtn);
    expect(screen.getByRole('region', { name: 'Textual graph equivalent' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /control-plane/i }));
    expect(onSelectNode).toHaveBeenCalledWith('service', 'svc-control-plane');
  });
});
