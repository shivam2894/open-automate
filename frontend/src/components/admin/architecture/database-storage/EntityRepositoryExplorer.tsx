import React, { useMemo, useState } from 'react';
import { Code2, Database, Search } from 'lucide-react';
import type {
  EntityMapping,
  QueryDefinition,
  RepositoryDefinition,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface EntityRepositoryExplorerProps {
  entities: readonly EntityMapping[];
  repositories: readonly RepositoryDefinition[];
  queries: readonly QueryDefinition[];
}

export const EntityRepositoryExplorer: React.FC<EntityRepositoryExplorerProps> = ({
  entities,
  repositories,
  queries,
}) => {
  const [subView, setSubView] = useState<'entities' | 'repositories' | 'queries'>('entities');
  const [search, setSearch] = useState('');

  const filteredEntities = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return entities;
    return entities.filter(
      (e) =>
        e.className.toLowerCase().includes(q) ||
        e.tableName.toLowerCase().includes(q) ||
        e.repositoryName.toLowerCase().includes(q)
    );
  }, [entities, search]);

  return (
    <div className="space-y-4" data-testid="stage6-entities-repos-explorer">
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          {[
            { id: 'entities' as const, label: `JPA Entities (${entities.length})` },
            { id: 'repositories' as const, label: `Repositories (${repositories.length})` },
            { id: 'queries' as const, label: `Critical Queries & Locks (${queries.length})` },
          ].map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setSubView(tab.id)}
              className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                subView === tab.id
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-800/70 border border-slate-700 text-slate-300 hover:bg-slate-800'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        {subView === 'entities' && (
          <div className="relative min-w-[220px]">
            <Search className="pointer-events-none absolute left-3 top-2 h-3.5 w-3.5 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filter entities or tables..."
              aria-label="Filter JPA entities"
              className="w-full rounded-lg border border-slate-700 bg-slate-950/80 pl-8 pr-3 py-1 text-xs text-slate-100 placeholder:text-slate-500"
            />
          </div>
        )}
      </div>

      {subView === 'entities' && (
        <div className="grid gap-3 md:grid-cols-2">
          {filteredEntities.map((ent) => (
            <div
              key={ent.id}
              className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-2"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 font-mono text-sm font-semibold text-emerald-300">
                  <Code2 className="h-4 w-4" />
                  {ent.className}
                </span>
                <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-sky-300">
                  @Table(&quot;{ent.tableName}&quot;)
                </span>
              </div>
              <div className="text-xs text-slate-400">
                PK: <span className="font-mono text-slate-200">{ent.primaryKey}</span> • Repo:{' '}
                <span className="font-mono text-slate-200">{ent.repositoryName}</span>
              </div>
              <SourceRefList refs={[ent.sourceRef]} />
            </div>
          ))}
        </div>
      )}

      {subView === 'repositories' && (
        <div className="space-y-3">
          {repositories.map((repo) => (
            <div
              key={repo.id}
              className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Database className="h-4 w-4 text-sky-400" />
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {repo.name}
                  </span>
                </div>
                <span className="rounded-full border border-indigo-500/40 bg-indigo-500/10 px-2.5 py-0.5 text-xs text-indigo-300">
                  {repo.kind}
                </span>
              </div>
              <div className="text-xs text-slate-300">
                Tables: <span className="font-mono text-sky-300">{repo.tableNames.join(', ')}</span>
              </div>
              <div className="text-xs text-slate-300">
                Key Methods:{' '}
                <span className="font-mono text-slate-200">{repo.keyMethods.join(', ')}</span>
              </div>
              <SourceRefList refs={[repo.sourceRef]} />
            </div>
          ))}
        </div>
      )}

      {subView === 'queries' && (
        <div className="space-y-3">
          {queries.map((q) => (
            <div
              key={q.id}
              className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-mono text-sm font-semibold text-amber-300">{q.name}</span>
                <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-slate-200">
                  {q.accessMode}
                </span>
              </div>
              <p className="text-xs text-slate-300">{q.purpose}</p>
              <div className="grid gap-2 sm:grid-cols-3 text-xs">
                <div className="rounded-lg bg-slate-950/60 p-2.5">
                  <div className="text-slate-400">Locking Behavior</div>
                  <div className="mt-0.5 text-slate-200">{q.lockingBehavior}</div>
                </div>
                <div className="rounded-lg bg-slate-950/60 p-2.5">
                  <div className="text-slate-400">Idempotency</div>
                  <div className="mt-0.5 text-slate-200">{q.idempotency}</div>
                </div>
                <div className="rounded-lg bg-slate-950/60 p-2.5">
                  <div className="text-slate-400">Transaction Context</div>
                  <div className="mt-0.5 font-mono text-sky-300">{q.transactionContext}</div>
                </div>
              </div>
              <SourceRefList refs={[q.sourceRef]} />
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
