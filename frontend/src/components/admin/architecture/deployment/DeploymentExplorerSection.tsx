import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Container,
  FileCode2,
  GitBranch,
  Globe,
  HardDrive,
  Network,
  RefreshCw,
  Search,
  Server,
  Sliders,
  Stethoscope,
} from 'lucide-react';
import {
  ARCHITECTURE_COMPONENTS,
  COMPOSE_MANIFESTS,
  CONFIGURATION_ENTRIES,
  DEPLOYMENT_ENVIRONMENTS,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_FLOWS,
  DEPLOYMENT_RELATIONSHIPS,
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  HEALTH_CHECKS,
  HOST_PREREQUISITES,
  OBSERVABILITY_COMPONENTS,
  OBSERVABILITY_FINDINGS,
  PERSISTENT_VOLUMES,
  validateStage10Metadata,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';
import { DeploymentOverview } from './DeploymentOverview';
import { DeploymentServiceExplorer } from './DeploymentServiceExplorer';
import { DeploymentManifestExplorer } from './DeploymentManifestExplorer';
import { DeploymentNetworkExplorer } from './DeploymentNetworkExplorer';
import { DeploymentStorageExplorer } from './DeploymentStorageExplorer';
import { DeploymentConfigurationExplorer } from './DeploymentConfigurationExplorer';
import { DeploymentFlowPlayer } from './DeploymentFlowPlayer';
import { DeploymentEnvironmentExplorer } from './DeploymentEnvironmentExplorer';
import { DeploymentTroubleshootingExplorer } from './DeploymentTroubleshootingExplorer';

interface DeploymentExplorerSectionProps {
  activeSubSection: Stage10SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: (
    tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config' | 'observability',
    sub?: string,
    itemId?: string
  ) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage10SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'Overview', Icon: Container },
  { id: 'services', label: 'Services (19)', Icon: Server },
  { id: 'manifests', label: 'Manifests (7)', Icon: FileCode2 },
  { id: 'networks', label: 'Networks (9)', Icon: Network },
  { id: 'storage', label: 'Storage (10)', Icon: HardDrive },
  { id: 'config-secrets', label: 'Config & Secrets', Icon: Sliders },
  { id: 'pipeline', label: 'CI/CD Pipeline', Icon: GitBranch },
  { id: 'lifecycle', label: 'Lifecycle & Rollback', Icon: RefreshCw },
  { id: 'environments', label: 'Environments & Host', Icon: Globe },
  { id: 'troubleshooting', label: 'Troubleshooting (8)', Icon: Stethoscope },
];

export const DeploymentExplorerSection: React.FC<DeploymentExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const [quickSearch, setQuickSearch] = useState('');

  const validation = useMemo(
    () =>
      validateStage10Metadata({
        manifests: COMPOSE_MANIFESTS,
        networks: DOCKER_NETWORKS,
        volumes: PERSISTENT_VOLUMES,
        services: DEPLOYMENT_SERVICES,
        findings: DEPLOYMENT_FINDINGS,
        flows: DEPLOYMENT_FLOWS,
        relationships: DEPLOYMENT_RELATIONSHIPS,
        hostPrerequisites: HOST_PREREQUISITES,
        environments: DEPLOYMENT_ENVIRONMENTS,
        validStage2Ids: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
        validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
        validObservabilityIds: new Set([
          ...OBSERVABILITY_COMPONENTS.map((c) => c.id),
          ...HEALTH_CHECKS.map((h) => h.id),
          ...OBSERVABILITY_FINDINGS.map((f) => f.id),
        ]),
      }),
    []
  );

  const searchResults = useMemo(() => {
    const q = quickSearch.trim().toLowerCase();
    if (!q) return [];
    const hits: Array<{ id: string; label: string; kind: string; sub: Stage10SubSectionId }> = [];

    for (const s of DEPLOYMENT_SERVICES) {
      if (
        s.serviceName.toLowerCase().includes(q) ||
        s.containerName.toLowerCase().includes(q) ||
        s.role.toLowerCase().includes(q)
      ) {
        hits.push({ id: s.id, label: `${s.serviceName} (${s.tier})`, kind: 'Service', sub: 'services' });
      }
    }
    for (const m of COMPOSE_MANIFESTS) {
      if (m.path.toLowerCase().includes(q) || m.purpose.toLowerCase().includes(q)) {
        hits.push({ id: m.id, label: m.path, kind: 'Manifest', sub: 'manifests' });
      }
    }
    for (const n of DOCKER_NETWORKS) {
      if (n.name.toLowerCase().includes(q) || n.purpose.toLowerCase().includes(q)) {
        hits.push({ id: n.id, label: n.name, kind: 'Network', sub: 'networks' });
      }
    }
    for (const v of PERSISTENT_VOLUMES) {
      if (v.name.toLowerCase().includes(q) || v.hostBindPath.toLowerCase().includes(q)) {
        hits.push({ id: v.id, label: v.name, kind: 'Volume', sub: 'storage' });
      }
    }
    for (const c of CONFIGURATION_ENTRIES) {
      if (c.id.toLowerCase().includes(q) || c.key.toLowerCase().includes(q)) {
        hits.push({ id: c.id, label: `${c.id}: ${c.key}`, kind: 'Config', sub: 'config-secrets' });
      }
    }
    for (const f of DEPLOYMENT_FINDINGS) {
      if (f.id.toLowerCase().includes(q) || f.title.toLowerCase().includes(q)) {
        hits.push({ id: f.id, label: `${f.id}: ${f.title}`, kind: 'Finding', sub: 'troubleshooting' });
      }
    }
    for (const fl of DEPLOYMENT_FLOWS) {
      for (const st of fl.steps) {
        if (st.title.toLowerCase().includes(q) || st.responsibleComponent.toLowerCase().includes(q)) {
          hits.push({
            id: fl.id,
            label: `${fl.name} → Step ${st.order}: ${st.title}`,
            kind: 'Pipeline Step',
            sub: fl.category === 'ci-cd' || fl.category === 'verification' ? 'pipeline' : 'lifecycle',
          });
        }
      }
    }
    for (const env of DEPLOYMENT_ENVIRONMENTS) {
      if (env.name.toLowerCase().includes(q) || env.id.toLowerCase().includes(q)) {
        hits.push({ id: env.id, label: env.name, kind: 'Environment', sub: 'environments' });
      }
    }
    for (const hp of HOST_PREREQUISITES) {
      if (hp.title.toLowerCase().includes(q) || hp.requirement.toLowerCase().includes(q)) {
        hits.push({ id: hp.id, label: hp.title, kind: 'Host Prerequisite', sub: 'environments' });
      }
    }

    return hits.slice(0, 14);
  }, [quickSearch]);

  return (
    <div className="space-y-5">
      <div className="rounded-2xl border border-border/80 bg-card/80 p-5 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div>
            <div className="flex items-center gap-2">
              <Container className="w-5 h-5 text-primary" aria-hidden="true" />
              <h2 className="text-lg font-semibold text-foreground">
                Deployment Explorer
              </h2>
            </div>
            <p className="text-xs text-muted-foreground mt-1">
              Source-backed 19-service, 9-network, 10-volume Compose topology, CI/CD release pipeline,
              lifecycle &amp; rollback flows, and operational findings.
            </p>
          </div>

          <div className="relative w-full lg:w-96">
            <Search
              className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2"
              aria-hidden="true"
            />
            <input
              type="search"
              value={quickSearch}
              onChange={(e) => setQuickSearch(e.target.value)}
              placeholder="Search services, manifests, networks, volumes, cfg-*, F10A-*..."
              aria-label="Search deployment explorer"
              className="w-full rounded-xl border border-border bg-surface pl-8 pr-3 py-2 text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary"
            />
          </div>
        </div>

        {searchResults.length > 0 && (
          <div
            className="rounded-xl border border-cyan/40 bg-surface/90 p-3 space-y-1.5"
            role="region"
            aria-label="Deployment search results"
          >
            <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
              Quick Jump Results ({searchResults.length})
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-1.5">
              {searchResults.map((hit, idx) => (
                <button
                  key={`${hit.sub}-${hit.id}-${idx}`}
                  type="button"
                  onClick={() => {
                    onNavigateSubSection(hit.sub, hit.id);
                    setQuickSearch('');
                  }}
                  className="flex items-center justify-between gap-2 rounded-lg border border-border/70 bg-card px-2.5 py-1.5 text-left text-xs hover:border-primary cursor-pointer"
                >
                  <span className="truncate text-foreground font-mono">{hit.label}</span>
                  <span className="shrink-0 rounded bg-primary/15 px-1.5 py-0.5 text-[10px] font-mono text-primary">
                    {hit.kind}
                  </span>
                </button>
              ))}
            </div>
          </div>
        )}

        {!validation.valid && (
          <div
            role="alert"
            className="rounded-xl border border-rose-500/50 bg-rose-500/15 p-3 text-xs text-rose-200 flex items-start gap-2"
          >
            <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" aria-hidden="true" />
            <div>
              <div className="font-semibold">Stage 10 Metadata Validation Error</div>
              <ul className="mt-1 list-disc list-inside font-mono">
                {validation.errors.map((err) => (
                  <li key={err}>{err}</li>
                ))}
              </ul>
            </div>
          </div>
        )}

        <nav
          aria-label="Deployment Explorer Subsections"
          className="flex flex-wrap gap-1.5 pt-1 border-t border-border/60"
        >
          {SUB_TABS.map(({ id, label, Icon }) => {
            const isActive = activeSubSection === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => onNavigateSubSection(id)}
                aria-current={isActive ? 'page' : undefined}
                className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  isActive
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-surface text-muted-foreground hover:text-foreground hover:border-cyan/40'
                }`}
              >
                <Icon className="w-3.5 h-3.5" aria-hidden="true" />
                <span>{label}</span>
              </button>
            );
          })}
        </nav>
      </div>

      {activeSubSection === 'overview' && (
        <DeploymentOverview
          counts={validation.counts}
          onNavigateSubSection={onNavigateSubSection}
          onOpenStage={onOpenStage}
        />
      )}

      {activeSubSection === 'services' && (
        <DeploymentServiceExplorer
          selectedItemId={selectedItemId}
          onSelectService={(id) => onNavigateSubSection('services', id)}
          onNavigateSubSection={onNavigateSubSection}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      )}

      {activeSubSection === 'manifests' && (
        <DeploymentManifestExplorer
          selectedItemId={selectedItemId}
          onSelectManifest={(id) => onNavigateSubSection('manifests', id)}
        />
      )}

      {activeSubSection === 'networks' && (
        <DeploymentNetworkExplorer
          selectedItemId={selectedItemId}
          onSelectNetwork={(id) => onNavigateSubSection('networks', id)}
          onNavigateSubSection={onNavigateSubSection}
        />
      )}

      {activeSubSection === 'storage' && (
        <DeploymentStorageExplorer
          selectedItemId={selectedItemId}
          onSelectVolume={(id) => onNavigateSubSection('storage', id)}
          onNavigateSubSection={onNavigateSubSection}
        />
      )}

      {activeSubSection === 'config-secrets' && (
        <DeploymentConfigurationExplorer
          selectedItemId={selectedItemId}
          onNavigateSubSection={onNavigateSubSection}
          onOpenStage={onOpenStage}
        />
      )}

      {activeSubSection === 'pipeline' && (
        <DeploymentFlowPlayer
          categories={['ci-cd', 'verification']}
          selectedFlowId={selectedItemId}
          onSelectFlow={(id) => onNavigateSubSection('pipeline', id)}
          onOpenService={(svcId) => onNavigateSubSection('services', svcId)}
          title="CI/CD Build, Release & Five-Gate Verification Pipeline"
          subtitle="Explanatory step-through of Jenkinsfile, assemble_release_bundle.sh, orchestrate_deploy.sh, and verify_gates.py."
        />
      )}

      {activeSubSection === 'lifecycle' && (
        <DeploymentFlowPlayer
          categories={['startup', 'worker-lifecycle', 'shutdown', 'rollback']}
          selectedFlowId={selectedItemId}
          onSelectFlow={(id) => onNavigateSubSection('lifecycle', id)}
          onOpenService={(svcId) => onNavigateSubSection('services', svcId)}
          title="Deployment Lifecycle, Worker Drain & Rollback Flows"
          subtitle="3-tier Compose startup, Flyway initialization, worker bootstrap/SIGUSR1 drain, execute_rollback, and boot crash reconciliation."
          rollbackNotice
        />
      )}

      {activeSubSection === 'environments' && (
        <DeploymentEnvironmentExplorer selectedItemId={selectedItemId} />
      )}

      {activeSubSection === 'troubleshooting' && (
        <DeploymentTroubleshootingExplorer
          selectedItemId={selectedItemId}
          onSelectFinding={(id) => onNavigateSubSection('troubleshooting', id)}
          onNavigateSubSection={onNavigateSubSection}
        />
      )}
    </div>
  );
};

export default DeploymentExplorerSection;
