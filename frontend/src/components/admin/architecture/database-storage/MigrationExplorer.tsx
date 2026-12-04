import React from 'react';
import { FileCode2, ShieldAlert } from 'lucide-react';
import type { MigrationDefinition } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface MigrationExplorerProps {
  migrations: readonly MigrationDefinition[];
}

export const MigrationExplorer: React.FC<MigrationExplorerProps> = ({ migrations }) => {
  return (
    <div className="space-y-4" data-testid="stage6-migration-explorer">
      {migrations.map((m) => (
        <div
          key={m.id}
          className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-5 space-y-4"
        >
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <div className="inline-flex items-center gap-2 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-xs font-mono text-emerald-300">
                <FileCode2 className="h-3.5 w-3.5" />
                {m.version} • {m.migrationType}
              </div>
              <h3 className="mt-2 text-base font-semibold text-slate-100">{m.description}</h3>
              <div className="mt-1 font-mono text-xs text-slate-400">{m.filePath}</div>
            </div>
            <div className="rounded-lg border border-slate-800 bg-slate-950/60 px-3 py-2 text-xs">
              <div className="text-slate-400">Baseline Scope</div>
              <div className="mt-0.5 font-semibold text-slate-100">
                {m.tablesCreated.length} tables • {m.triggersCreated.length} triggers
              </div>
            </div>
          </div>

          {/* Safety Notes */}
          <div className="rounded-lg border border-amber-500/30 bg-amber-500/5 p-3 space-y-1.5">
            <div className="flex items-center gap-2 text-xs font-semibold text-amber-300">
              <ShieldAlert className="h-4 w-4" />
              Flyway Safety &amp; Production Discipline
            </div>
            <ul className="list-disc pl-5 space-y-1 text-xs text-slate-300">
              {m.safetyNotes.map((note) => (
                <li key={note}>{note}</li>
              ))}
            </ul>
          </div>

          {/* Triggers Created */}
          <div>
            <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400 mb-2">
              Database Triggers ({m.triggersCreated.length})
            </h4>
            <div className="flex flex-wrap gap-2">
              {m.triggersCreated.map((tr) => (
                <span
                  key={tr}
                  className="rounded-lg border border-slate-700 bg-slate-950/70 px-2.5 py-1 font-mono text-xs text-sky-300"
                >
                  {tr}
                </span>
              ))}
            </div>
          </div>

          {/* Tables Created */}
          <div>
            <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400 mb-2">
              Tables Created ({m.tablesCreated.length})
            </h4>
            <div className="flex flex-wrap gap-1.5">
              {m.tablesCreated.map((tbl) => (
                <span
                  key={tbl}
                  className="rounded border border-slate-800 bg-slate-950/60 px-2 py-0.5 font-mono text-[11px] text-slate-300"
                >
                  {tbl}
                </span>
              ))}
            </div>
          </div>

          <SourceRefList refs={[m.sourceRef]} />
        </div>
      ))}
    </div>
  );
};
