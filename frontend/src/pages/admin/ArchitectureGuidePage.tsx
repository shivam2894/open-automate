import React, { Suspense, useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { Activity, BookOpen, Cable, Code2, Compass, Container, Cpu, Database, FlaskConical, Gauge, GitCompare, GraduationCap, Layers, LayoutGrid, Network, Shield, Sliders, Stethoscope, Wrench } from 'lucide-react';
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
import { GlobalGuideSearch } from '../../components/admin/architecture/shared/GlobalGuideSearch';
import { PlainLanguageExplainer } from '../../components/admin/architecture/shared/PlainLanguageExplainer';
import { SECTION_PLAIN_LANGUAGE_GUIDES } from '../../data/architecture-guide/sectionPlainLanguageGuides';
import type { Stage13ApiSubSectionId } from '../../components/admin/architecture/apis/ApiExplorerSection';
import type { Stage14TestingSubSectionId } from '../../components/admin/architecture/testing/TestingExplorerSection';
import type { Stage15PerformanceSubSectionId } from '../../components/admin/architecture/performance/PerformanceExplorerSection';
import type { Stage16FrontendSubSectionId } from '../../components/admin/architecture/frontend/FrontendExplorerSection';
import type { LocalAgentSubSectionId } from '../../data/architecture-guide/local-agent/localAgentArchitectureCatalog';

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

const apiExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/apis/ApiExplorerSection')
);
const ApiExplorerSection = apiExplorerSectionLazy.Component;

const troubleshootingSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/troubleshooting/TroubleshootingSection')
);
const TroubleshootingSection = troubleshootingSectionLazy.Component;

const testingExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/testing/TestingExplorerSection')
);
const TestingExplorerSection = testingExplorerSectionLazy.Component;

const performanceExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/performance/PerformanceExplorerSection')
);
const PerformanceExplorerSection = performanceExplorerSectionLazy.Component;

const frontendExplorerSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/frontend/FrontendExplorerSection')
);
const FrontendExplorerSection = frontendExplorerSectionLazy.Component;

const localAgentSectionLazy = createRetryableLazy(
  () => import('../../components/admin/architecture/local-agent/LocalAgentArchitectureSection')
);
const LocalAgentArchitectureSection = localAgentSectionLazy.Component;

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
  | 'troubleshooting'
  | 'decisions'
  | 'extensions'
  | 'apis'
  | 'testing'
  | 'performance'
  | 'frontend'
  | 'local-agent';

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
  'troubleshooting',
  'decisions',
  'extensions',
  'apis',
  'testing',
  'performance',
  'frontend',
  'local-agent',
]);
const VALID_LOCAL_AGENT_SUBS = new Set<LocalAgentSubSectionId>([
  'overview',
  'execution-targets',
  'ipc-security',
  'lifecycle-credentials',
  'packaging-distribution',
  'diagrams-verification',
]);
const VALID_STAGE13_SUBS = new Set<Stage13ApiSubSectionId>([
  'overview',
  'rest',
  'worker',
  'websocket',
  'rabbitmq',
  'integrations',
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
const VALID_STAGE14_SUBS = new Set<Stage14TestingSubSectionId>([
  'overview',
  'architecture',
  'suites',
  'environments',
  'ci-gates',
  'traceability',
  'playbooks',
]);
const VALID_STAGE15_SUBS = new Set<Stage15PerformanceSubSectionId>([
  'overview',
  'architecture',
  'load-tests',
  'metrics',
  'scalability',
  'troubleshooting',
  'playbooks',
]);
const VALID_STAGE16_SUBS = new Set<Stage16FrontendSubSectionId>([
  'overview',
  'bootstrap-routing',
  'security-api',
  'state-data',
  'components-design',
  'realtime-resilience',
  'testing-build',
  'workflows',
]);

const GUIDE_TABS: ReadonlyArray<{
  id: GuideTab;
  label: string;
  group: 'Foundations' | 'Runtime & Data' | 'Security & Ops' | 'Engineering & Scale';
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'home', label: 'Guide Home', group: 'Foundations', Icon: LayoutGrid },
  { id: 'overview', label: 'System Overview', group: 'Foundations', Icon: Compass },
  { id: 'onboarding', label: 'Developer Onboarding', group: 'Foundations', Icon: GraduationCap },
  { id: 'explorer', label: '3-View Explorer', group: 'Foundations', Icon: Network },
  { id: 'features', label: 'Feature Catalog', group: 'Runtime & Data', Icon: Layers },
  { id: 'flows', label: 'Data Flows & Sequences', group: 'Runtime & Data', Icon: GitCompare },
  { id: 'engine', label: 'Execution Engine', group: 'Runtime & Data', Icon: Cpu },
  { id: 'storage', label: 'Database & Storage', group: 'Runtime & Data', Icon: Database },
  { id: 'security', label: 'Security Architecture', group: 'Security & Ops', Icon: Shield },
  { id: 'config', label: 'Configuration Explorer', group: 'Security & Ops', Icon: Sliders },
  { id: 'observability', label: 'Monitoring & Observability', group: 'Security & Ops', Icon: Activity },
  { id: 'deployment', label: 'Deployment Explorer', group: 'Security & Ops', Icon: Container },
  { id: 'troubleshooting', label: 'Troubleshooting', group: 'Engineering & Scale', Icon: Stethoscope },
  { id: 'decisions', label: 'ADRs & Glossary', group: 'Engineering & Scale', Icon: BookOpen },
  { id: 'extensions', label: 'Extension Guide', group: 'Engineering & Scale', Icon: Wrench },
  { id: 'apis', label: 'API & Integrations', group: 'Engineering & Scale', Icon: Cable },
  { id: 'testing', label: 'Testing & Quality', group: 'Engineering & Scale', Icon: FlaskConical },
  { id: 'performance', label: 'Performance & Scale', group: 'Engineering & Scale', Icon: Gauge },
  { id: 'frontend', label: 'Frontend Architecture', group: 'Engineering & Scale', Icon: Code2 },
  { id: 'local-agent', label: 'Local Agent & Desktop', group: 'Runtime & Data', Icon: Cpu },
];

const GUIDE_NAV_GROUPS = ['Foundations', 'Runtime & Data', 'Security & Ops', 'Engineering & Scale'] as const;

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
  const activeStage13Sub: Stage13ApiSubSectionId =
    rawSub && VALID_STAGE13_SUBS.has(rawSub as Stage13ApiSubSectionId)
      ? (rawSub as Stage13ApiSubSectionId)
      : 'overview';
  const invalidStage13SubFallback =
    activeTab === 'apis' && Boolean(rawSub) && !VALID_STAGE13_SUBS.has(rawSub as Stage13ApiSubSectionId);
  const activeStage14Sub: Stage14TestingSubSectionId =
    rawSub && VALID_STAGE14_SUBS.has(rawSub as Stage14TestingSubSectionId)
      ? (rawSub as Stage14TestingSubSectionId)
      : 'overview';
  const invalidStage14SubFallback =
    activeTab === 'testing' &&
    Boolean(rawSub) &&
    !VALID_STAGE14_SUBS.has(rawSub as Stage14TestingSubSectionId);
  const activeStage15Sub: Stage15PerformanceSubSectionId =
    rawSub && VALID_STAGE15_SUBS.has(rawSub as Stage15PerformanceSubSectionId)
      ? (rawSub as Stage15PerformanceSubSectionId)
      : 'overview';
  const invalidStage15SubFallback =
    activeTab === 'performance' &&
    Boolean(rawSub) &&
    !VALID_STAGE15_SUBS.has(rawSub as Stage15PerformanceSubSectionId);
  const activeStage16Sub: Stage16FrontendSubSectionId =
    rawSub && VALID_STAGE16_SUBS.has(rawSub as Stage16FrontendSubSectionId)
      ? (rawSub as Stage16FrontendSubSectionId)
      : 'overview';
  const invalidStage16SubFallback =
    activeTab === 'frontend' &&
    Boolean(rawSub) &&
    !VALID_STAGE16_SUBS.has(rawSub as Stage16FrontendSubSectionId);
  const rawStep = searchParams.get('step');
  const parsedStep = rawStep ? Number.parseInt(rawStep, 10) : NaN;
  const selectedStepNumber = Number.isInteger(parsedStep) && parsedStep >= 1 ? parsedStep : null;
  const selectedScenarioId =
    activeTab === 'troubleshooting' ? searchParams.get('scenario') ?? searchParams.get('item') : null;
  const selectedDiagnosticNodeId =
    activeTab === 'troubleshooting' ? searchParams.get('node') : null;
  const selectedItemId =
    activeTab === 'flows' ||
    activeTab === 'engine' ||
    activeTab === 'storage' ||
    activeTab === 'security' ||
    activeTab === 'config' ||
    activeTab === 'observability' ||
    activeTab === 'deployment' ||
    activeTab === 'decisions' ||
    activeTab === 'extensions' ||
    activeTab === 'apis' ||
    activeTab === 'testing' ||
    activeTab === 'performance' ||
    activeTab === 'frontend'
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
        next.delete('scenario');
        next.delete('node');
      } else {
        next.set('tab', tab);
        if (tab === 'features' && featureId) {
          next.set('feature', featureId);
        } else {
          next.delete('feature');
        }
        if (tab !== 'troubleshooting') {
          next.delete('scenario');
          next.delete('node');
        }
        if (
          tab !== activeTab ||
          (tab !== 'flows' &&
            tab !== 'engine' &&
            tab !== 'storage' &&
            tab !== 'security' &&
            tab !== 'config' &&
            tab !== 'observability' &&
            tab !== 'deployment' &&
            tab !== 'troubleshooting' &&
            tab !== 'decisions' &&
            tab !== 'extensions' &&
            tab !== 'apis' &&
            tab !== 'testing' &&
            tab !== 'performance' &&
            tab !== 'frontend')
        ) {
          next.delete('sub');
          next.delete('item');
          next.delete('term');
          next.delete('step');
        }
      }
      setSearchParams(next);
    },
    [activeTab, searchParams, setSearchParams]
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

  const navigateToTroubleshooting = useCallback(
    (scenarioId?: string | null, nodeId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'troubleshooting');
      next.delete('feature');
      next.delete('sub');
      next.delete('item');
      next.delete('term');
      next.delete('step');
      if (scenarioId) {
        next.set('scenario', scenarioId);
      } else {
        next.delete('scenario');
      }
      if (nodeId) {
        next.set('node', nodeId);
      } else {
        next.delete('node');
      }
      setSearchParams(next);
    },
    [searchParams, setSearchParams]
  );

  const navigateToApis = useCallback(
    (sub: Stage13ApiSubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'apis');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.delete('scenario');
      next.delete('node');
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

  const navigateToTesting = useCallback(
    (sub: Stage14TestingSubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'testing');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.delete('scenario');
      next.delete('node');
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

  const navigateToPerformance = useCallback(
    (sub: Stage15PerformanceSubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'performance');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.delete('scenario');
      next.delete('node');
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

  const navigateToFrontend = useCallback(
    (sub: Stage16FrontendSubSectionId, itemId?: string | null) => {
      const next = new URLSearchParams(searchParams);
      next.set('tab', 'frontend');
      next.delete('feature');
      next.delete('term');
      next.delete('step');
      next.delete('scenario');
      next.delete('node');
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
    } else if (sectionId === 'troubleshooting-trees') {
      navigateToTroubleshooting();
    } else if (sectionId === 'adrs-glossary') {
      navigateToDecisions('adrs');
    } else if (sectionId === 'developer-extension-guide') {
      navigateToExtensions('playbooks');
    } else if (sectionId === 'api-integration-explorer') {
      navigateToApis('overview');
    } else if (sectionId === 'testing-quality-explorer') {
      navigateToTesting('overview');
    } else if (sectionId === 'performance-scalability-explorer') {
      navigateToPerformance('overview');
    } else if (sectionId === 'frontend-architecture-explorer') {
      navigateToFrontend('overview');
    } else if (sectionId === 'local-agent-desktop-architecture') {
      navigateToTab('local-agent');
    }
  };

  const handleOpenArchitectureComponent = (componentId: string) => {
    const comp = ARCHITECTURE_COMPONENTS.find((c) => c.id === componentId);
    const targetView = comp?.viewIds[0] ?? 'logical-architecture';
    handleOpenExplorer(targetView, componentId);
  };

  useEffect(() => {
    const handleOpenGlossary = (event: Event) => {
      const custom = event as CustomEvent<{ termId?: string }>;
      if (custom.detail?.termId) {
        navigateToDecisions('glossary', custom.detail.termId);
      }
    };
    window.addEventListener('openautomate:open-glossary-term', handleOpenGlossary);
    return () => {
      window.removeEventListener('openautomate:open-glossary-term', handleOpenGlossary);
    };
  }, [navigateToDecisions]);

  const activePlainGuide =
    activeTab !== 'home' ? SECTION_PLAIN_LANGUAGE_GUIDES[activeTab] : undefined;

  return (
    <div className="architecture-guide space-y-6 pb-12 max-w-7xl mx-auto">
      <BlurFade duration={0.3} offset={6}>
        <div className="space-y-6">
          <GuideHero />

          {/* Primary Top-Level Section Navigation (Visually distinct from Subsection Nav) */}
          <div className="rounded-2xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
            <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-3 border-b border-border/60 pb-3">
              <div className="space-y-0.5">
                <p className="text-[11px] font-semibold uppercase tracking-wider text-primary">
                  Major Guide Sections
                </p>
                <p className="text-xs text-muted-foreground">
                  Choose a platform area below, or search across all 18 sections and glossary terms.
                </p>
              </div>
              <GlobalGuideSearch
                onNavigateTab={(tabId) => navigateToTab(tabId as GuideTab)}
                onOpenGlossaryTerm={(termId) => navigateToDecisions('glossary', termId)}
              />
            </div>

            <nav aria-label="Architecture Guide Sections" className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-3">
              {GUIDE_NAV_GROUPS.map((group) => (
                <div key={group} className="space-y-1.5">
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-muted-foreground px-1">
                    {group}
                  </p>
                  <div className="flex flex-wrap gap-1.5">
                    {GUIDE_TABS.filter((t) => t.group === group).map(({ id, label, Icon }) => {
                      const isActive = activeTab === id;
                      return (
                        <button
                          key={id}
                          type="button"
                          onClick={() => navigateToTab(id)}
                          aria-current={isActive ? 'page' : undefined}
                          className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                            isActive
                              ? 'border-primary/70 bg-primary/15 text-primary font-semibold shadow-xs'
                              : 'border-border/70 bg-card/70 text-muted-foreground hover:text-foreground hover:border-input-strong'
                          }`}
                        >
                          <Icon className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                          <span>{label}</span>
                        </button>
                      );
                    })}
                  </div>
                </div>
              ))}
            </nav>
          </div>

          {activePlainGuide && <PlainLanguageExplainer key={activeTab} guide={activePlainGuide} />}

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

          {activeTab === 'troubleshooting' && (
            <ChunkErrorBoundary
              sectionLabel="Troubleshooting & Diagnostic Trees"
              onRetry={troubleshootingSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Troubleshooting &amp; Diagnostic Trees...
                  </div>
                }
              >
                <TroubleshootingSection
                  selectedScenarioId={selectedScenarioId}
                  selectedNodeId={selectedDiagnosticNodeId}
                  onSelectScenario={(scenarioId, nodeId) => navigateToTroubleshooting(scenarioId, nodeId)}
                  onSelectNode={(nodeId) =>
                    navigateToTroubleshooting(selectedScenarioId ?? 'diag-exec-stuck-queued', nodeId)
                  }
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenDecisions={navigateToDecisions}
                  onOpenExtensions={navigateToExtensions}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('scenario');
                    next.delete('node');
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

          {activeTab === 'apis' && (
            <ChunkErrorBoundary
              sectionLabel="API & Integration Explorer"
              onRetry={apiExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading API &amp; Integration Explorer...
                  </div>
                }
              >
                <ApiExplorerSection
                  activeSubSection={activeStage13Sub}
                  selectedItemId={selectedItemId}
                  invalidSubFallback={invalidStage13SubFallback}
                  onNavigateSubSection={navigateToApis}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenDecisions={(adrId) => navigateToDecisions('adrs', adrId)}
                  onOpenTroubleshooting={(scenarioId) => navigateToTroubleshooting(scenarioId)}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    next.delete('scenario');
                    next.delete('node');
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

          {activeTab === 'testing' && (
            <ChunkErrorBoundary
              sectionLabel="Testing & Quality Engineering Explorer"
              onRetry={testingExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Testing &amp; Quality Engineering Explorer...
                  </div>
                }
              >
                <TestingExplorerSection
                  activeSubSection={activeStage14Sub}
                  selectedItemId={selectedItemId}
                  invalidSubFallback={invalidStage14SubFallback}
                  onNavigateSubSection={navigateToTesting}
                  onOpenArchitectureComponent={handleOpenArchitectureComponent}
                  onOpenDecisions={(adrId) => navigateToDecisions('adrs', adrId)}
                  onOpenTroubleshooting={(scenarioId) => navigateToTroubleshooting(scenarioId)}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    next.delete('scenario');
                    next.delete('node');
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

          {activeTab === 'performance' && (
            <ChunkErrorBoundary
              sectionLabel="Performance, Load Testing & Scalability"
              onRetry={performanceExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Performance, Load Testing &amp; Scalability Explorer...
                  </div>
                }
              >
                <PerformanceExplorerSection
                  activeSubSection={activeStage15Sub}
                  selectedItemId={selectedItemId}
                  invalidSubFallback={invalidStage15SubFallback}
                  onNavigateSubSection={navigateToPerformance}
                  onOpenTroubleshooting={(scenarioId) => navigateToTroubleshooting(scenarioId)}
                  onOpenApis={(sub, itemId) =>
                    navigateToApis(sub as Stage13ApiSubSectionId, itemId)
                  }
                  onOpenTesting={(sub, itemId) =>
                    navigateToTesting(sub as Stage14TestingSubSectionId, itemId)
                  }
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    next.delete('scenario');
                    next.delete('node');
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

          {activeTab === 'frontend' && (
            <ChunkErrorBoundary
              sectionLabel="Frontend Architecture & Engineering"
              onRetry={frontendExplorerSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Frontend Architecture &amp; Engineering Explorer...
                  </div>
                }
              >
                <FrontendExplorerSection
                  activeSubSection={activeStage16Sub}
                  selectedItemId={selectedItemId}
                  invalidSubFallback={invalidStage16SubFallback}
                  onNavigateSubSection={navigateToFrontend}
                  onOpenStage={(tab, sub, itemId) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', tab);
                    next.delete('term');
                    next.delete('step');
                    next.delete('scenario');
                    next.delete('node');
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

          {activeTab === 'local-agent' && (
            <ChunkErrorBoundary
              sectionLabel="Local Agent, Desktop GUI & Local IPC"
              onRetry={localAgentSectionLazy.reset}
            >
              <Suspense
                fallback={
                  <div className="rounded-xl border border-border/70 bg-surface/60 p-8 text-center text-xs font-mono text-muted-foreground">
                    Loading Local Agent &amp; Desktop Architecture...
                  </div>
                }
              >
                <LocalAgentArchitectureSection
                  activeSubSection={
                    rawSub && VALID_LOCAL_AGENT_SUBS.has(rawSub as LocalAgentSubSectionId)
                      ? (rawSub as LocalAgentSubSectionId)
                      : 'overview'
                  }
                  onSelectSubSection={(sub) => {
                    const next = new URLSearchParams(searchParams);
                    next.set('tab', 'local-agent');
                    next.set('sub', sub);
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
