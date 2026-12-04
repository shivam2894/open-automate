import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  FolderLock,
  Globe,
  Key,
  KeyRound,
  LockKeyhole,
  Network,
  Shield,
  Users,
} from 'lucide-react';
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
  computeStage7MetadataCounts,
  type LearningLevel,
  type Stage4SubSectionId,
  type Stage6SubSectionId,
  type Stage7SubSectionId,
} from '../../../../data/architecture-guide';
import { AuthenticationExplorer } from './AuthenticationExplorer';
import { AuthorizationExplorer } from './AuthorizationExplorer';
import { BrowserSecurityExplorer } from './BrowserSecurityExplorer';
import { ControlsThreatsExplorer } from './ControlsThreatsExplorer';
import { InfrastructureSecurityExplorer } from './InfrastructureSecurityExplorer';
import { ProjectIsolationExplorer } from './ProjectIsolationExplorer';
import { SecretsEncryptionExplorer } from './SecretsEncryptionExplorer';
import { SecurityOverviewExplorer } from './SecurityOverviewExplorer';
import { TokensAndWorkerExplorer } from './TokensAndWorkerExplorer';

interface SecurityArchitectureSectionProps {
  activeSubSection: Stage7SubSectionId;
  onNavigateSubSection: (sub: Stage7SubSectionId, itemId?: string | null) => void;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
  onOpenStage6: (sub: Stage6SubSectionId, itemId?: string | null) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage7SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'Security Overview', Icon: Shield },
  { id: 'authentication', label: 'Auth & Sessions', Icon: KeyRound },
  { id: 'authorization', label: 'Roles & RBAC', Icon: Users },
  { id: 'project-isolation', label: 'Project Isolation', Icon: FolderLock },
  { id: 'tokens-worker', label: 'oat_ & owk_ Tokens', Icon: Key },
  { id: 'browser-security', label: 'CSRF / CORS / WS', Icon: Globe },
  { id: 'infrastructure', label: 'Nginx & Ports', Icon: Network },
  { id: 'secrets-encryption', label: 'Secrets & Crypto', Icon: LockKeyhole },
  { id: 'controls-threats', label: 'Controls, Tests & Risks', Icon: AlertTriangle },
];

export const SecurityArchitectureSection: React.FC<SecurityArchitectureSectionProps> = ({
  activeSubSection,
  onNavigateSubSection,
  onOpenStage4,
  onOpenStage6,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('engineer');

  const counts = useMemo(
    () =>
      computeStage7MetadataCounts({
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
      }),
    []
  );

  return (
    <div className="space-y-5" data-testid="security-architecture-section">
      {/* Header + Learning Level */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-base font-semibold text-slate-100">
            Stage 7 — Security Architecture Explorer
          </h1>
          <p className="text-xs text-slate-400 mt-0.5">
            {counts.trustBoundaries} trust boundaries • {counts.roles} roles •{' '}
            {counts.projectIsolationRules} isolation rules • {counts.findings} documented findings •{' '}
            {counts.uniqueSourceRefs} verified source refs
          </p>
        </div>
        <div className="flex items-center gap-1.5" role="group" aria-label="Security explanation depth">
          {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
            <button
              key={lvl}
              type="button"
              onClick={() => setLearningLevel(lvl)}
              className={`rounded-lg px-2.5 py-1 text-xs capitalize transition-colors ${
                learningLevel === lvl
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-800/70 border border-slate-700 text-slate-300 hover:bg-slate-800'
              }`}
            >
              {lvl}
            </button>
          ))}
        </div>
      </div>

      {/* Sub-Navigation */}
      <nav
        aria-label="Security architecture sub-sections"
        className="flex flex-wrap gap-2 border-b border-slate-800 pb-3"
      >
        {SUB_TABS.map(({ id, label, Icon }) => {
          const active = activeSubSection === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onNavigateSubSection(id, null)}
              aria-current={active ? 'page' : undefined}
              className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                active
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-900/60 border border-slate-800 text-slate-300 hover:bg-slate-800/80'
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              {label}
            </button>
          );
        })}
      </nav>

      {activeSubSection === 'overview' && (
        <SecurityOverviewExplorer
          components={SECURITY_COMPONENTS}
          boundaries={TRUST_BOUNDARIES}
          counts={counts}
        />
      )}

      {activeSubSection === 'authentication' && (
        <AuthenticationExplorer mechanisms={AUTH_MECHANISMS} flowSteps={AUTH_FLOW_STEPS} />
      )}

      {activeSubSection === 'authorization' && (
        <AuthorizationExplorer roles={AUTHORIZATION_ROLES} matrix={AUTHORIZATION_MATRIX} />
      )}

      {activeSubSection === 'project-isolation' && (
        <ProjectIsolationExplorer rules={PROJECT_ISOLATION_RULES} onOpenStage6={onOpenStage6} />
      )}

      {activeSubSection === 'tokens-worker' && (
        <TokensAndWorkerExplorer
          apiTokens={API_TOKEN_DEFINITIONS}
          workerDefs={WORKER_SECURITY_DEFINITIONS}
          onOpenStage4={onOpenStage4}
          onOpenStage6={onOpenStage6}
        />
      )}

      {activeSubSection === 'browser-security' && (
        <BrowserSecurityExplorer exemptions={BROWSER_SECURITY_EXEMPTIONS} />
      )}

      {activeSubSection === 'infrastructure' && (
        <InfrastructureSecurityExplorer routes={NGINX_ROUTES} />
      )}

      {activeSubSection === 'secrets-encryption' && (
        <SecretsEncryptionExplorer
          secrets={SECRET_DEFINITIONS}
          encryptions={ENCRYPTION_DEFINITIONS}
        />
      )}

      {activeSubSection === 'controls-threats' && (
        <ControlsThreatsExplorer
          controls={SECURITY_CONTROLS}
          tests={SECURITY_TESTS}
          threats={THREAT_CATALOG}
          findings={SECURITY_FINDINGS}
          onOpenStage4={onOpenStage4}
          onOpenStage6={onOpenStage6}
        />
      )}
    </div>
  );
};

export default SecurityArchitectureSection;
