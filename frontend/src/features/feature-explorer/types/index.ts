export type FeatureCategoryId =
  | 'getting-started'
  | 'projects'
  | 'capturing-elements'
  | 'test-case-editor'
  | 'suites-data'
  | 'running-results';

export type GuideLearningMode = 'learn' | 'quick';

export type VisualPreviewId =
  | 'welcome-workspace'
  | 'projects-create'
  | 'web-spy-inspect'
  | 'web-recorder-capture'
  | 'editor-action-step'
  | 'editor-if-condition'
  | 'execution-results'
  | 'object-repository-manage'
  | 'web-spy-locators'
  | 'web-recorder-workflow'
  | 'execution-settings-modal'
  | 'web-testing-recovery'
  | 'editor-basics-validation'
  | 'editor-actions-interactive'
  | 'editor-waits-assertions-interactive'
  | 'editor-conditional-interactive'
  | 'editor-variables-interactive'
  | 'editor-loops-recovery-interactive'
  | 'editor-components-datadriven'
  | 'editor-e2e-walkthrough'
  | 'suites-builder-interactive'
  | 'schedules-cron-interactive'
  | 'data-manager-grid-preview'
  | 'test-resources-preview'
  | 'analytics-dashboard-interactive'
  | 'git-collaboration-interactive'
  | 'git-collaboration-step-2'
  | 'git-collaboration-step-3'
  | 'git-collaboration-step-4'
  | 'git-collaboration-step-5'
  | 'git-collaboration-step-6'
  | 'git-collaboration-step-7'
  | 'team-roles-comparison'
  | 'team-roles-step-2'
  | 'team-roles-step-3'
  | 'team-roles-step-4'
  | 'team-roles-step-5'
  | 'tokens-service-accounts-preview'
  | 'local-agent-macos-install'
  | 'local-agent-windows-install';

export interface GuideCategory {
  id: FeatureCategoryId;
  name: string;
  shortDescription: string;
  iconName: 'Compass' | 'FolderKanban' | 'Crosshair' | 'Workflow' | 'Layers' | 'PlayCircle';
  accentClass: string;
  order: number;
}

export interface GuideAnnotation {
  number: number;
  targetId: string;
  label: string;
}

export interface GuideStep {
  id: string;
  stepNumber: number;
  title: string;
  instruction: string;
  whatToDo: string;
  whatHappensNext: string;
  tip?: string;
  warning?: string;
  previewId: VisualPreviewId;
  highlightTargetId: string;
  callouts: GuideAnnotation[];
  previewAltText: string;
}

export interface FeatureGuide {
  id: string;
  categoryId: FeatureCategoryId;
  title: string;
  plainSummary: string;
  accessLabel: string;
  estimatedMinutes: number;
  iconName:
    | 'Compass'
    | 'FolderPlus'
    | 'Crosshair'
    | 'Radio'
    | 'Sliders'
    | 'GitBranch'
    | 'BarChart2'
    | 'Target'
    | 'Settings'
    | 'LifeBuoy'
    | 'MousePointerClick'
    | 'ShieldCheck'
    | 'Variable'
    | 'Repeat'
    | 'Boxes'
    | 'CheckCircle2'
    | 'CalendarClock'
    | 'FileSpreadsheet'
    | 'FolderUp'
    | 'GitMerge'
    | 'KeyRound'
    | 'Layers'
    | 'Users';
  featured?: boolean;
  searchKeywords: string[];
  commonQuestions: string[];
  learningObjectives: string[];
  steps: GuideStep[];
  relatedGuideIds: string[];
  sourceFiles: string[];
}

export interface GlossaryTerm {
  id: string;
  term: string;
  plainExplanation: string;
  example?: string;
  relatedGuideId?: string;
}
