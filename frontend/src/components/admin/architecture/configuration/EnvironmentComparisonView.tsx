import React from 'react';
import { GitCompare } from 'lucide-react';
import type { ConfigurationEntry } from '../../../../data/architecture-guide';

interface EnvironmentComparisonViewProps {
  entries: readonly ConfigurationEntry[];
}

export const EnvironmentComparisonView: React.FC<EnvironmentComparisonViewProps> = ({ entries }) => {
  return (
    <div className="space-y-4" data-testid="stage8-env-comparison">
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-1">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <GitCompare className="h-4 w-4 text-sky-400" />
          Environment Comparison Matrix (Dev vs. Production vs. Build/Runtime)
        </div>
        <p className="text-xs text-slate-400">
          Secrets always display masked supply status (`Secret supplied externally`). Repository
          config presence does not imply live deployed runtime verification.
        </p>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-700/80 bg-slate-900/60">
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-950/80 text-slate-400">
            <tr>
              <th className="px-3 py-2.5">Key</th>
              <th className="px-3 py-2.5">Phase</th>
              <th className="px-3 py-2.5">Development</th>
              <th className="px-3 py-2.5">Production</th>
              <th className="px-3 py-2.5">Restart</th>
              <th className="px-3 py-2.5">Evidence</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800">
            {entries.map((e) => (
              <tr key={e.id} className="hover:bg-slate-800/30">
                <td className="px-3 py-2.5 font-mono text-sky-300">{e.key}</td>
                <td className="px-3 py-2.5 text-slate-300">{e.configurableAt}</td>
                <td className="px-3 py-2.5 text-slate-300">{e.devBehavior}</td>
                <td className="px-3 py-2.5 text-amber-300">{e.prodBehavior}</td>
                <td className="px-3 py-2.5 text-slate-300">
                  {e.restartRequired ? 'Yes' : 'No'}
                </td>
                <td className="px-3 py-2.5 font-mono text-[11px] text-emerald-300">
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
