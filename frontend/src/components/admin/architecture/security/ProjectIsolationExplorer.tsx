import React from 'react';
import { FolderLock } from 'lucide-react';
import type {
  ProjectIsolationRule,
  Stage6SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ProjectIsolationExplorerProps {
  rules: readonly ProjectIsolationRule[];
  onOpenStage6: (sub: Stage6SubSectionId, itemId?: string | null) => void;
}

const ISOLATION_FLOW = [
  '1. Interactive human user or ServiceAccountPrincipal authenticated by Spring Security',
  '2. Target projectId resolved from path or resource entity',
  '3. Project existence verified (ProjectNotFoundException if missing)',
  '4. Platform admins (ROLE_ADMIN / ROLE_DEV_ADMIN) do NOT bypass project membership',
  '5. ServiceAccountPrincipal pinned strictly to sa.getProjectId() + scope intersection',
  '6. Human users checked against ProjectMembershipEntity + 23 ProjectPermissions',
  '7. verifyResourceBelongsToProject enforces resourceProjectId.equals(targetProjectId)',
];

export const ProjectIsolationExplorer: React.FC<ProjectIsolationExplorerProps> = ({
  rules,
  onOpenStage6,
}) => {
  return (
    <div className="space-y-6" data-testid="stage7-isolation-explorer">
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <FolderLock className="h-4 w-4 text-emerald-400" />
          Project Isolation Flow (`ProjectSecurityService`)
        </div>
        <ol className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4 text-xs">
          {ISOLATION_FLOW.map((step) => (
            <li
              key={step}
              className="rounded-lg border border-border bg-surface/80 p-2.5 text-foreground/85"
            >
              {step}
            </li>
          ))}
        </ol>
      </div>

      <div className="space-y-3">
        {rules.map((r) => (
          <div
            key={r.id}
            className="rounded-xl border border-border bg-card/85 p-4 space-y-2"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-sm font-semibold text-foreground">{r.resourceType}</span>
              <div className="flex items-center gap-2">
                <span className="rounded-full border border-border bg-surface-raised px-2.5 py-0.5 text-[11px] text-sky-700 dark:text-sky-300">
                  {r.status}
                </span>
                {r.stage6Table && (
                  <button
                    type="button"
                    onClick={() => onOpenStage6('schema', r.stage6Table)}
                    className="rounded border border-indigo-500/40 bg-indigo-500/10 px-2 py-0.5 text-[11px] text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/20"
                  >
                    Table: {r.stage6Table}
                  </button>
                )}
              </div>
            </div>
            <div className="grid gap-2 sm:grid-cols-2 text-xs text-foreground/85">
              <div>
                Controller: <span className="font-mono text-sky-700 dark:text-sky-300">{r.controllerEntryPoint}</span>
              </div>
              <div>
                Service Check: <span className="font-mono text-emerald-700 dark:text-emerald-300">{r.serviceCheck}</span>
              </div>
            </div>
            <div className="text-xs text-muted-foreground">IDOR Safeguard: {r.idorSafeguard}</div>
            <SourceRefList refs={[r.sourceRef]} />
          </div>
        ))}
      </div>
    </div>
  );
};
