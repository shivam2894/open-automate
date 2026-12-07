import type { SourceReference } from '../types';

export type Stage16EvidenceStatus =
  | 'VERIFIED'
  | 'PARTIALLY VERIFIED'
  | 'HISTORICAL CONTEXT'
  | 'NOT VERIFIED'
  | 'NOT FOUND IN CURRENT REPOSITORY';

export interface FrontendAppEntry {
  readonly id: string;
  readonly name: string;
  readonly rootDirectory: string;
  readonly packageName: string | null;
  readonly packageVersion: string | null;
  readonly relationship: 'primary-web-app' | 'vendored-static-viewer' | 'separate-extension' | 'non-app-archive' | 'absent';
  readonly framework: string;
  readonly language: string;
  readonly buildTool: string;
  readonly entryPoints: readonly string[];
  readonly plainLanguageSummary: string;
  readonly responsibilities: readonly string[];
  readonly bridgeProtocol?: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly absenceOrHistoricalNote?: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendDirectoryEntry {
  readonly id: string;
  readonly path: string;
  readonly fileCount: number;
  readonly countDefinition: string;
  readonly responsibility: string;
  readonly keyExamples: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendRouteReconciliation {
  readonly totalRouteElementsInAppTsx: number;
  readonly wrapperRouteElements: number;
  readonly leafRouteElements: number;
  readonly concreteNavigablePaths: number;
  readonly catchAllFallbackRoutes: number;
  readonly pageComponentFilesTotal: number;
  readonly topLevelPageFiles: number;
  readonly adminSubdirPageFiles: number;
  readonly reusedPageComponents: readonly {
    readonly componentName: string;
    readonly filePath: string;
    readonly mountedPaths: readonly string[];
  }[];
  readonly reconciliationNote: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendRouteEntry {
  readonly id: string;
  readonly path: string;
  readonly routeKind: 'public' | 'authenticated' | 'admin' | 'dev-admin' | 'catch-all';
  readonly guardComponent: string;
  readonly layoutComponent: string | null;
  readonly targetComponent: string;
  readonly roleRequirement: string;
  readonly lazyLoaded: boolean;
  readonly urlQueryParams: readonly string[];
  readonly plainLanguagePurpose: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendBootstrapStep {
  readonly id: string;
  readonly order: number;
  readonly title: string;
  readonly symbol: string;
  readonly plainLanguageExplanation: string;
  readonly failureMode: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendAuthSecurityEntry {
  readonly id: string;
  readonly title: string;
  readonly category:
    | 'session-init'
    | 'csrf'
    | 'login-logout'
    | 'route-guard'
    | 'forced-password'
    | 'session-expiry'
    | 'api-credentials';
  readonly plainLanguageExplanation: string;
  readonly frontendMechanism: string;
  readonly backendAuthorityBoundary: string;
  readonly keySymbols: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendStateMechanismEntry {
  readonly id: string;
  readonly category: 'react-context' | 'domain-hook' | 'url-query' | 'browser-storage' | 'local-state';
  readonly title: string;
  readonly purpose: string;
  readonly owningSymbol: string;
  readonly consumers: readonly string[];
  readonly updateMechanism: string;
  readonly persistenceBehavior: string;
  readonly storageKeys?: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendApiModuleEntry {
  readonly id: string;
  readonly filePath: string;
  readonly lineCount: number;
  readonly exportedSurface: string;
  readonly usesHandleResponse: boolean;
  readonly csrfAndCredentials: string;
  readonly errorNormalization: string;
  readonly capabilities: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendDataFlowStep {
  readonly order: number;
  readonly stage:
    | 'User Interaction'
    | 'Component'
    | 'Hook/API Method'
    | 'HTTP Request'
    | 'Backend Endpoint'
    | 'Response Handling'
    | 'UI Update';
  readonly actorOrSymbol: string;
  readonly detail: string;
}

export interface FrontendDataFlowEntry {
  readonly id: string;
  readonly title: string;
  readonly plainLanguageSummary: string;
  readonly steps: readonly FrontendDataFlowStep[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendDesignSystemEntry {
  readonly id: string;
  readonly area:
    | 'tailwind-tokens'
    | 'css-variables'
    | 'ds-registry'
    | 'primitives-cn'
    | 'icons-motion'
    | 'shared-components';
  readonly title: string;
  readonly plainLanguageExplanation: string;
  readonly keySymbols: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendFormPatternEntry {
  readonly id: string;
  readonly patternName: string;
  readonly representativeComponent: string;
  readonly stateApproach: string;
  readonly validationMechanism: string;
  readonly errorAndA11yHandling: string;
  readonly libraryNote: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendRealtimeChannelEntry {
  readonly id: string;
  readonly transport: 'websocket-stomp' | 'sse-eventsource' | 'http-polling' | 'extension-postmessage';
  readonly title: string;
  readonly endpointOrChannel: string;
  readonly owningSymbol: string;
  readonly resilienceAndLimits: string;
  readonly cleanupOnUnmount: string;
  readonly backendRabbitMqDistinction: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendErrorResilienceEntry {
  readonly id: string;
  readonly title: string;
  readonly scope: 'global-root' | 'chunk-boundary' | 'api-errors' | 'session-expiry' | 'cancellation' | 'loading-empty-retry' | 'notifications';
  readonly currentBehavior: string;
  readonly gapOrTradeoff: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface Stage16FindingEntry {
  readonly id: string;
  readonly severity: 'high' | 'medium' | 'low';
  readonly status: 'open-documented-gap';
  readonly title: string;
  readonly summary: string;
  readonly impact: string;
  readonly recommendedDirection: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendTestingMetrics {
  readonly testFiles: number;
  readonly unitTsFiles: number;
  readonly componentTsxFiles: number;
  readonly declaredTestCalls: number;
  readonly executedTestCases: number;
  readonly skippedTests: number;
  readonly todoTests: number;
  readonly usesMocks: boolean;
  readonly realBrowserTests: number;
  readonly automatedA11yTests: number;
  readonly countMethodology: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendTestingTopicEntry {
  readonly id: string;
  readonly title: string;
  readonly plainLanguageExplanation: string;
  readonly keyFilesAndPatterns: readonly string[];
  readonly knownGap?: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendBuildDeployEntry {
  readonly id: string;
  readonly stage: 'vite-config' | 'typescript-config' | 'env-vars' | 'nginx-routing' | 'jenkins-deploy';
  readonly title: string;
  readonly plainLanguageExplanation: string;
  readonly keyBehaviors: readonly string[];
  readonly relatedFindings: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendAccessibilityEntry {
  readonly id: string;
  readonly topic: 'semantic-html' | 'keyboard-focus' | 'aria-dialogs' | 'reduced-motion' | 'responsive-nav' | 'accesslens-boundary';
  readonly title: string;
  readonly verifiedState: string;
  readonly limitationOrBoundary: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly absenceNote?: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendCommandEntry {
  readonly id: string;
  readonly command: string;
  readonly category: 'npm-script' | 'direct-executable' | 'recommended-sequence' | 'unsupported';
  readonly workingDirectory: string;
  readonly purpose: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendWorkflowStep {
  readonly order: number;
  readonly action: string;
  readonly detail: string;
}

export interface FrontendWorkflowPlaybook {
  readonly id: string;
  readonly order: number;
  readonly title: string;
  readonly beginnerFriendlyExplanation: string;
  readonly whenToUse: string;
  readonly prerequisites: readonly string[];
  readonly steps: readonly FrontendWorkflowStep[];
  readonly sourceFiles: readonly string[];
  readonly keySymbols: readonly string[];
  readonly testsToAddOrUpdate: readonly string[];
  readonly verifiedCommands: readonly string[];
  readonly commonMistakes: readonly string[];
  readonly relatedGuideLinks: readonly string[];
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendDiagramNode {
  readonly id: string;
  readonly order: number;
  readonly label: string;
  readonly role: string;
  readonly layer: string;
  readonly description: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendDiagramEdge {
  readonly id: string;
  readonly source: string;
  readonly target: string;
  readonly label: string;
  readonly protocolOrMechanism: string;
}

export interface FrontendDiagramSpec {
  readonly id: string;
  readonly title: string;
  readonly plainLanguagePurpose: string;
  readonly questionAnswered: string;
  readonly nodes: readonly FrontendDiagramNode[];
  readonly edges: readonly FrontendDiagramEdge[];
  readonly interactionModes: readonly string[];
  readonly scenarioFilters: readonly string[];
  readonly textualEquivalent: readonly string[];
  readonly accessibilityDescription: string;
  readonly responsiveLayoutGuidance: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface FrontendCrossStageLink {
  readonly id: string;
  readonly sourceEntityId: string;
  readonly targetTab: string;
  readonly targetSubSection?: string;
  readonly targetCatalogId: string;
  readonly targetScope: 'item' | 'catalog';
  readonly targetExists: boolean;
  readonly navigableInGuide: boolean;
  readonly relationship: string;
  readonly evidenceStatus: Stage16EvidenceStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface Stage16ValidationIssue {
  readonly severity: 'error' | 'warning';
  readonly code: string;
  readonly message: string;
  readonly entityId?: string;
}

export interface Stage16ValidationResult {
  readonly valid: boolean;
  readonly errors: readonly Stage16ValidationIssue[];
  readonly warnings: readonly Stage16ValidationIssue[];
  readonly counts: {
    readonly applications: number;
    readonly directories: number;
    readonly routes: number;
    readonly bootstrapSteps: number;
    readonly authSecurityEntries: number;
    readonly stateMechanisms: number;
    readonly apiModules: number;
    readonly dataFlows: number;
    readonly designSystemEntries: number;
    readonly formPatterns: number;
    readonly realtimeChannels: number;
    readonly errorResilienceEntries: number;
    readonly findings: number;
    readonly testingTopics: number;
    readonly buildDeployEntries: number;
    readonly accessibilityEntries: number;
    readonly commands: number;
    readonly workflows: number;
    readonly diagrams: number;
    readonly crossStageLinks: number;
  };
}
