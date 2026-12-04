import React, { Suspense, useCallback, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Activity, BookOpen, Compass, Container, Cpu, Database, GitCompare, GraduationCap, Layers, LayoutGrid, Network, Shield, Sliders, Wrench } from 'lucide-react';
import { BlurFade } from '../../components/magicui';
import {
  ARCHITECTURE_COMPONENTS,
  GUIDE_SECTIONS,
  type DiagramViewId,
  type LearningLevel,
  type Stage4SubSectionId,
  type Stage5SubSectionId,
  type Stage6SubSectionId,
  type Stage7SubSectionId,
  type Stage8SubSectionId,
  type Stage9SubSectionId,
  type Stage10SubSectionId,
  type Stage11DecisionsSubSectionId,
  type Stage11ExtensionsSubSectionId,
} from '../../data/architecture-guide';
import { GuideHero } from '../../components/admin/architecture/GuideHero';
import { LearningLevels } from '../../components/admin/architecture/LearningLevels';
import { GuideSectionGrid } from '../../components/admin/architecture/GuideSectionGrid';
import { SystemOverviewSection } from '../../components/admin/architecture/SystemOverviewSection';
import { OnboardingPathSection } from '../../components/admin/architecture/OnboardingPathSection';
import { ArchitectureExplorerSection } from '../../components/admin/architecture/ArchitectureExplorerSection';
import { ChunkErrorBoundary } from '../../components/admin/architecture/ChunkErrorBoundary';
import { createRetryableLazy } from '../../components/admin/architecture/retryableLazy';

const featureCatalogLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/FeatureCatalogSection')
);
const FeatureCatalogSection = featureCatalogLazy.Component;

const dataFlowSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/DataFlowSection')
);
const DataFlowSection = dataFlowSectionLazy.Component;

const executionEngineSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/execution-engine/ExecutionEngineSection')
);
const ExecutionEngineSection = executionEngineSectionLazy.Component;

const databaseStorageSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/database-storage/DatabaseStorageSection')
);
const DatabaseStorageSection = databaseStorageSectionLazy.Component;

const securityArchitectureSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/security/SecurityArchitectureSection')
);
const SecurityArchitectureSection = securityArchitectureSectionLazy.Component;

const configurationExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/configuration/ConfigurationExplorerSection')
);
const ConfigurationExplorerSection = configurationExplorerSectionLazy.Component;

const monitoringObservabilitySectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/observability/MonitoringObservabilitySection')
);
const MonitoringObservabilitySection = monitoringObservabilitySectionLazy.Component;

const deploymentExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/deployment/DeploymentExplorerSection')
);
const DeploymentExplorerSection = deploymentExplorerSectionLazy.Component;

const decisionsAndGlossarySectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/decisions-extensions/DecisionsAndGlossarySection')
);
const DecisionsAndGlossarySection = decisionsAndGlossarySectionLazy.Component;

const developerExtensionSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/decisions-extensions/DeveloperExtensionSection')
);
const DeveloperExtensionSection = developerExtensionSectionLazy.Component;

type GuideTab =
  | 'home'
  | 'overview'
  | 'onboarding'
  | 'explorer'
  | 'features'
  | 'flows'
  | 'engine'
  | 'storage'
  | 'security'
  | 'config'
  | 'observability'
  | 'deployment'
  | 'decisions'
  | 'extensions';

const VALID_TABS = new Set<GuideTab>([
  'home',
  'overview',
  'onboarding',
  'explorer',
  'features',
  'flows',
  'engine',
  'storage',
  'security',
  'config',
  'observability',
  'deployment',
  'decisions',
  'extensions',
]);
const VALID_STAGE4_SUBS = new Set<Stage4SubSectionId>([
  'data-flows',
  'sequences',
  'messaging',
  'database',
  'lifecycle',
]);
const VALID_STAGE5_SUBS = new Set<Stage5SubSectionId>([
  'architecture',
  'pipeline',
  'browser-lifecycle',
  'locators-actions',
  'control-flow',
  'errors-results',
  'simulator',
]);
const VALID_STAGE6_SUBS = new Set<Stage6SubSectionId>([
  'overview',
  'schema',
  'er-diagram',
  'migrations',
  'entities-repos',
  'redis',
  'rabbitmq',
  'artifacts',
  'unified-map',
]);
const VALID_STAGE7_SUBS = new Set<Stage7SubSectionId>([
  'overview',
  'authentication',
  'authorization',
  'project-isolation',
  'tokens-worker',
  'browser-security',
  'infrastructure',
  'secrets-encryption',
  'controls-threats',
]);
const VALID_STAGE8_SUBS = new Set<Stage8SubSectionId>([
  'inventory',
  'env-comparison',
  'dependency-graph',
  'resolution-walkthrough',
  'precedence-secrets',
]);
const VALID_STAGE9_SUBS = new Set<Stage9SubSectionId>([
  'overview',
  'metrics',
  'tracing',
  'logging',
  'dashboards',
  'rules-alerts',
  'health',
  'execution',
  'security',
  'troubleshooting',
]);
const VALID_STAGE10_SUBS = new Set<Stage10SubSectionId>([
  'overview',
  'services',
  'manifests',
  'networks',
  'storage',
  'config-secrets',
  'pipeline',
  'lifecycle',
  'environments',
  'troubleshooting',
]);
const VALID_DECISIONS_SUBS = new Set<Stage11DecisionsSubSectionId>([
  'adrs',
  'reconciliation',
  'glossary',
]);
const VALID_EXTENSIONS_SUBS = new Set<Stage11ExtensionsSubSectionId>([
  'playbooks',
  'local-setup',
  'checklists',
]);

const GUIDE_TABS: ReadonlyArray<{
  id: GuideTab;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'home', label: 'Guide Home', Icon: LayoutGrid },
  { id: 'overview', label: 'System Overview', Icon: Compass },
  { id: 'onboarding', label: 'Developer Onboarding', Icon: GraduationCap },
  { id: 'explorer', label: '3-View Explorer', Icon: Network },
  { id: 'features', label: 'Feature Catalog', Icon: Layers },
  { id: 'flows', label: 'Data Flows & Sequences', Icon: GitCompare },
  { id: 'engine', label: 'Execution Engine', Icon: Cpu },
  { id: 'storage', label: 'Database & Storage', Icon: Database },
  { id: 'security', label: 'Security Architecture', Icon: Shield },
  { id: 'config', label: 'Configuration Explorer', Icon: Sliders },
  { id: 'observability', label: 'Monitoring & Observability', Icon: Activity },
  { id: 'deployment', label: 'Deployment Explorer', Icon: Container },
  { id: 'decisions', label: 'ADRs & Glossary', Icon: BookOpen },
  { id: 'extensions', label: 'Extension Guide', Icon: Wrench },
];

export const ArchitectureGuidePage: React.FC = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const rawTab = searchParams.get('tab');
  const activeTab: GuideTab =
    rawTab && VALID_TABS.has(rawTab as GuideTab) ? (rawTab as GuideTab) : 'home';
  const selectedFeatureId = activeTab === 'features' ? searchParams.get('feature') : null;
  const rawSub = searchParams.get('sub');
  const activeStage4Sub: Stage4SubSectionId =
    rawSub && VALID_STAGE4_SUBS.has(rawSub as Stage4SubSectionId)
      ? (rawSub as Stage4SubSectionId)
      : 'data-flows';
  const activeStage5Sub: Stage5SubSectionId =
    rawSub && VALID_STAGE5_SUBS.has(rawSub as Stage5SubSectionId)
      ? (rawSub as Stage5SubSectionId)
      : 'architecture';
  const activeStage6Sub: Stage6SubSectionId =
    rawSub && VALID_STAGE6_SUBS.has(rawSub as Stage6SubSectionId)
      ? (rawSub as Stage6SubSectionId)
      : 'overview';
  const activeStage7Sub: Stage7SubSectionId =
    rawSub && VALID_STAGE7_SUBS.has(rawSub as Stage7SubSectionId)
      ? (rawSub as Stage7SubSectionId)
      : 'overview';
  const activeStage8Sub: Stage8SubSectionId =
    rawSub && VALID_STAGE8_SUBS.has(rawSub as Stage8SubSectionId)
      ? (rawSub as Stage8SubSectionId)
      : 'inventory';
  const activeStage9Sub: Stage9SubSectionId =
    rawSub && VALID_STAGE9_SUBS.has(rawSub as Stage9SubSectionId)
      ? (rawSub as Stage9SubSectionId)
      : 'overview';
  const activeStage10Sub: Stage10SubSectionId =
    rawSub && VALID_STAGE10_SUBS.has(rawSub as Stage10SubSectionId)
      ? (rawSub as Stage10SubSectionId)
      : 'overview';
  const rawTerm = searchParams.get('term');
  const activeDecisionsSub: Stage11DecisionsSubSectionId =
    rawSub && VALID_DECISIONS_SUBS.has(rawSub as Stage11DecisionsSubSectionId)
      ? (rawSub as Stage11DecisionsSubSectionId)
      : rawTerm
      ? 'glossary'
      : 'adrs';
  const activeExtensionsSub: Stage11ExtensionsSubSectionId =
    rawSub && VALID_EXTENSIONS_SUBS.has(rawSub as Stage11ExtensionsSubSectionId)
      ? (rawSub as Stage11ExtensionsSubSectionId)
      : 'playbooks';
  const rawStep = searchParams.get('step');
  const parsedStep = rawStep ? Number.parseInt(rawStep, 10) : NaN;
  const selectedStepNumber = Number.isInteger(parsedStep) && parsedStep >= 1 ? parsedStep : null;
  const selectedItemId =
    activeTab === 'flows' ||
    activeTab === 'engine' ||
    activeTab === 'storage' ||
    activeTab === 'security' ||
    activeTab === 'config' ||
    activeTab === 'observability' ||
    activeTab === 'deployment' ||
    activeTab === 'decisions' ||
    activeTab === 'extensions'
      ? searchParams.get('item') ?? (activeTab === 'decisions' ? rawTerm : null)
      : null;

  const [selectedLevel, setSelectedLevel] = useState<LearningLevel | 'all'>('all');
  const [explorerViewId, setExplorerViewId] = useState<DiagramViewId>('system-context');
  const [explorerComponentId, setExplorerComponentId] = useState<string | null>(null);

  const navigateToTab = useCallback(
    (tab: GuideTab, featureId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      if (tab === 'home') {
        next.delete('tab');
        next.delete('feature');
        next.delete('sub');
        next.delete('item');
      } else {
        next.set('tab', tab);
        if (tab === 'features' && featureId) {
          next.set('feature', featureId);
        } else {
          next.delete('feature');
        }
        if (
          tab !== 'flows' &&
          tab !== 'engine' &&
          tab !== 'storage' &&
          tab !== 'security' &&
          tab !== 'config' &&
          tab !== 'observability' &&
          tab !== 'deployment' &&
          tab !== 'decisions' &&
          tab !== 'extensions'
        ) {
          next.delete('sub');
          next.delete('item');
          next.delete('term');
          next.delete('step');
        }
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage4 = useCallback(
    (sub: Stage4SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'flows');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage5 = useCallback(
    (sub: Stage5SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'engine');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage6 = useCallback(
    (sub: Stage6SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'storage');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage7 = useCallback(
    (sub: Stage7SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'security');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage8 = useCallback(
    (sub: Stage8SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'config');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage9 = useCallback(
    (sub: Stage9SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'observability');
      next.delete('feature');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToStage10 = useCallback(
    (sub: Stage10SubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'deployment');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToDecisions = useCallback(
    (sub: Stage11DecisionsSubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'decisions');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToExtensions = useCallback(
    (sub: Stage11ExtensionsSubSectionId, itemId?: string | null, step?: number | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'extensions');
      next.delete('feature');
      next.delete('term');
      next.set('sub', sub);
      if (itemId) {
        next.set('item', itemId);
      } else {
        next.delete('item');
      }
      if (step && step >= 1) {
        next.set('step', String(step));
      } else {
        next.delete('step');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const handleOpenExplorer = (viewId?: DiagramViewId, componentId?: string) => {
    if (viewId) setExplorerViewId(viewId);
    setExplorerComponentId(componentId ?? null);
    navigateToTab('explorer');
  };

  const handleOpenSection = (sectionId: string) => {
    if (sectionId === 'system-overview') {
      navigateToTab('overview');
    } else if (sectionId === 'architecture-explorer') {
      navigateToTab('explorer');
    } else if (sectionId === 'feature-catalog') {
      navigateToTab('features');
    } else if (sectionId === 'data-flow-messaging') {
      navigateToStage4('data-flows');
    } else if (sectionId === 'execution-engine') {
      navigateToStage5('architecture');
    } else if (sectionId === 'database-storage') {
      navigateToStage6('overview');
    } else if (sectionId === 'security-architecture') {
      navigateToStage7('overview');
    } else if (sectionId === 'configuration-explorer') {
      navigateToStage8('inventory');
    } else if (sectionId === 'monitoring-observability') {
      navigateToStage9('overview');
    } else if (sectionId === 'deployment-explorer') {
      navigateToStage10('overview');
    } else if (sectionId === 'adrs-glossary') {
      navigateToDecisions('adrs');
    } else if (sectionId === 'developer-extension-guide') {
      navigateToExtensions('playbooks');
    }
  };

  const handleOpenArchitectureComponent = (componentId: string) => {
    const comp = ARCHITECTURE_COMPONENTS.find((c) => c.id === componentId);
    const targetView = comp?.viewIds[0] ?? 'logical-architecture';
    handleOpenExplorer(targetView, componentId);
  };

  return (
    <div className="space-y-6 pb-12 max-w-7xl mx-auto">
      <BlurFade duration={0.3} offset={6}>
        <div className="space-y-6">
          <GuideHero />

          {/* Stage 2 Primary Guide Navigation */}
          <nav aria-label="Architecture Guide Sections" className="flex flex-wrap gap-2">
            {GUIDE_TABS.map(({ id, label, Icon }) => {
              const isActive = activeTab === id;
              return (
                <button
                  key={id}
                  type="button"
                  onClick={() => navigateToTab(id)}
                  aria-current={isActive ? 'page' : undefined}
                  className={`inline-flex items-center gap-2 rounded-xl border px-4 py-2 text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                    isActive
                      ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                      : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground hover:border-input-strong'
                  }`}
                >
                  <Icon className="w-3.5 h-3.5" aria-hidden="true" />
                  <span>{label}</span>
                </button>
              );
            })}
          </nav>

          {activeTab === 'home' && (
            <div className="space-y-6">
              <LearningLevels
                selectedLevel={selectedLevel}
                onSelectLevel={setSelectedLevel}
              />
              <GuideSectionGrid
                sections={GUIDE_SECTIONS}
                selectedLevel={selectedLevel}
                onOpenSection={handleOpenSection}
              />
            </div>
          )}

          {activeTab === 'overview' && (
            <SystemOverviewSection
              onOpenExplorer={handleOpenExplorer}
              onOpenOnboarding={() => navigateToTab('onboarding')}
            />
          )}

          {activeTab === 'onboarding' && (
            <OnboardingPathSection
              onOpenExplorer={(viewId) => handleOpenExplorer(viewId)}
            />
          )}

          {activeTab === 'explorer' && (
            <ArchitectureExplorerSection
              activeViewId={explorerViewId}
              onChangeView={setExplorerViewId}
              initialSelectedComponentId={explorerComponentId}
              onOpenStage4={navigateToStage4}
            />
          )}

          {activeTab === 'features' && (
            <ChunkErrorBoundary
              sectionLabel="Feature-to-Code Catalog"
              onRetry={featureCatalogLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Feature-to-Code Catalog...
                  </div>
                }
              >
                <FeatureCatalogSection
                  selectedFeatureId={selectedFeatureId}
                  onSelectFeature={(featureId) => navigateToTab('features', featureId)}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenStage4={navigateToStage4}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'flows' && (
            <ChunkErrorBoundary
              sectionLabel="Data Flow, Sequences & Messaging"
              onRetry={dataFlowSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Data Flow & Sequence Explorer...
                  </div>
                }
              >
                <DataFlowSection
                  activeSubSection={activeStage4Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage4}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenFeature={(featureId) => navigateToTab('features', featureId)}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'engine' && (
            <ChunkErrorBoundary
              sectionLabel="Execution Engine Deep Dive & Simulators"
              onRetry={executionEngineSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Execution Engine Deep Dive...
                  </div>
                }
              >
                <ExecutionEngineSection
                  activeSubSection={activeStage5Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage5}
                  onOpenStage4={navigateToStage4}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'storage' && (
            <ChunkErrorBoundary
              sectionLabel="Database & Storage Explorer"
              onRetry={databaseStorageSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Database &amp; Storage Explorer...
                  </div>
                }
              >
                <DatabaseStorageSection
                  activeSubSection={activeStage6Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage6}
                  onOpenStage4={navigateToStage4}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'security' && (
            <ChunkErrorBoundary
              sectionLabel="Security Architecture Explorer"
              onRetry={securityArchitectureSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Security Architecture Explorer...
                  </div>
                }
              >
                <SecurityArchitectureSection
                  activeSubSection={activeStage7Sub}
                  onNavigateSubSection={navigateToStage7}
                  onOpenStage4={navigateToStage4}
                  onOpenStage6={navigateToStage6}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'config' && (
            <ChunkErrorBoundary
              sectionLabel="Configuration Explorer"
              onRetry={configurationExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Configuration Explorer...
                  </div>
                }
              >
                <ConfigurationExplorerSection
                  activeSubSection={activeStage8Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage8}
                  onOpenFeature={(featureId) => navigateToTab('features', featureId)}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'observability' && (
            <ChunkErrorBoundary
              sectionLabel="Monitoring & Observability Explorer"
              onRetry={monitoringObservabilitySectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Monitoring &amp; Observability Explorer...
                  </div>
                }
              >
                <MonitoringObservabilitySection
                  activeSubSection={activeStage9Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage9}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    if (sub) next.set('sub', sub);
                    else next.delete('sub');
                    if (itemId) next.set('item', itemId);
                    else next.delete('item');
                    setSearchParams(next);
                  }}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'deployment' && (
            <ChunkErrorBoundary
              sectionLabel="Deployment Explorer"
              onRetry={deploymentExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Deployment Explorer...
                  </div>
                }
              >
                <DeploymentExplorerSection
                  activeSubSection={activeStage10Sub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToStage10}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    if (sub) next.set('sub', sub);
                    else next.delete('sub');
                    if (itemId) next.set('item', itemId);
                    else next.delete('item');
                    setSearchParams(next);
                  }}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'decisions' && (
            <ChunkErrorBoundary
              sectionLabel="Architecture Decisions & Glossary"
              onRetry={decisionsAndGlossarySectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Architecture Decisions &amp; Glossary...
                  </div>
                }
              >
                <DecisionsAndGlossarySection
                  activeSubSection={activeDecisionsSub}
                  selectedItemId={selectedItemId}
                  onNavigateSubSection={navigateToDecisions}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    if (sub) next.set('sub', sub);
                    else next.delete('sub');
                    if (itemId) next.set('item', itemId);
                    else next.delete('item');
                    setSearchParams(next);
                  }}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}

          {activeTab === 'extensions' && (
            <ChunkErrorBoundary
              sectionLabel="Developer Extension Guide"
              onRetry={developerExtensionSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Developer Extension Guide...
                  </div>
                }
              >
                <DeveloperExtensionSection
                  activeSubSection={activeExtensionsSub}
                  selectedItemId={selectedItemId}
                  selectedStepNumber={selectedStepNumber}
                  onNavigateSubSection={navigateToExtensions}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenDecisions={(adrId) => navigateToDecisions('adrs', adrId)}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    if (sub) next.set('sub', sub);
                    else next.delete('sub');
                    if (itemId) next.set('item', itemId);
                    else next.delete('item');
                    setSearchParams(next);
                  }}
                />
              </Suspense>
            </ChunkErrorBoundary>
          )}
        </div>
      </BlurFade>
    </div>
  );
};

export default ArchitectureGuidePage;
