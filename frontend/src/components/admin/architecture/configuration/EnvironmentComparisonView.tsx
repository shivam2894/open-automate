import React from 'react';
import { GitCompare } from 'lucide-react';
import type { ConfigurationEntry } from '../../../../data/architecture-guide';

interface EnvironmentComparisonViewProps {
  entries: readonly ConfigurationEntry[];
}

export const EnvironmentComparisonView: React.FC<EnvironmentComparisonViewProps> = ({ entries }) => {
  return (
    <div className="space-y-4" data-testid="stage8-env-comparison">
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-1">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <GitCompare className="h-4 w-4 text-sky-400" />
          Environment Comparison Matrix (Dev vs. Production vs. Build/Runtime)
        </div>
        <p className="text-xs text-muted-foreground">
          Secrets always display masked supply status (`Secret supplied externally`). Repository
          config presence does not imply live deployed runtime verification.
        </p>
      </div>

      <div className="overflow-x-auto rounded-xl border border-border bg-card/85">
        <table className="w-full text-left text-xs">
          <thead className="bg-surface/80 text-muted-foreground">
            <tr>
              <th className="px-3 py-2.5">Key</th>
              <th className="px-3 py-2.5">Phase</th>
              <th className="px-3 py-2.5">Development</th>
              <th className="px-3 py-2.5">Production</th>
              <th className="px-3 py-2.5">Restart</th>
              <th className="px-3 py-2.5">Evidence</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-border">
            {entries.map((e) => (
              <tr key={e.id} className="hover:bg-surface-raised/80">
                <td className="px-3 py-2.5 font-mono text-sky-700 dark:text-sky-300">{e.key}</td>
                <td className="px-3 py-2.5 text-foreground/85">{e.configurableAt}</td>
                <td className="px-3 py-2.5 text-foreground/85">{e.devBehavior}</td>
                <td className="px-3 py-2.5 text-amber-700 dark:text-amber-300">{e.prodBehavior}</td>
                <td className="px-3 py-2.5 text-foreground/85">
                  {e.restartRequired ? 'Yes' : 'No'}
                </td>
                <td className="px-3 py-2.5 font-mono text-[11px] text-emerald-700 dark:text-emerald-300">
                  {e.evidenceStatus}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};
