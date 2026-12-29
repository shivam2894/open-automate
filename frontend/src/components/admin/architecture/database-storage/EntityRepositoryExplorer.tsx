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
      <div className="rounded-xl border border-border bg-card/85 p-4 flex flex-wrap items-center justify-between gap-3">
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
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-800 dark:text-sky-200'
                  : 'bg-surface-raised/80 border border-border text-foreground/85 hover:bg-surface-raised'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        {subView === 'entities' && (
          <div className="relative min-w-[220px]">
            <Search className="pointer-events-none absolute left-3 top-2 h-3.5 w-3.5 text-muted-foreground" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filter entities or tables..."
              aria-label="Filter JPA entities"
              className="w-full rounded-lg border border-border bg-surface/80 pl-8 pr-3 py-1 text-xs text-foreground placeholder:text-muted-foreground"
            />
          </div>
        )}
      </div>

      {subView === 'entities' && (
        <div className="grid gap-3 md:grid-cols-2">
          {filteredEntities.map((ent) => (
            <div
              key={ent.id}
              className="rounded-xl border border-border bg-card/85 p-4 space-y-2"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="inline-flex items-center gap-1.5 font-mono text-sm font-semibold text-emerald-700 dark:text-emerald-300">
                  <Code2 className="h-4 w-4" />
                  {ent.className}
                </span>
                <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-xs text-sky-700 dark:text-sky-300">
                  @Table(&quot;{ent.tableName}&quot;)
                </span>
              </div>
              <div className="text-xs text-muted-foreground">
                PK: <span className="font-mono text-foreground">{ent.primaryKey}</span> • Repo:{' '}
                <span className="font-mono text-foreground">{ent.repositoryName}</span>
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
              className="rounded-xl border border-border bg-card/85 p-4 space-y-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Database className="h-4 w-4 text-sky-400" />
                  <span className="font-mono text-sm font-semibold text-foreground">
                    {repo.name}
                  </span>
                </div>
                <span className="rounded-full border border-indigo-500/40 bg-indigo-500/10 px-2.5 py-0.5 text-xs text-indigo-700 dark:text-indigo-300">
                  {repo.kind}
                </span>
              </div>
              <div className="text-xs text-foreground/85">
                Tables: <span className="font-mono text-sky-700 dark:text-sky-300">{repo.tableNames.join(', ')}</span>
              </div>
              <div className="text-xs text-foreground/85">
                Key Methods:{' '}
                <span className="font-mono text-foreground">{repo.keyMethods.join(', ')}</span>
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
              className="rounded-xl border border-border bg-card/85 p-4 space-y-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-mono text-sm font-semibold text-amber-700 dark:text-amber-300">{q.name}</span>
                <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-xs text-foreground">
                  {q.accessMode}
                </span>
              </div>
              <p className="text-xs text-foreground/85">{q.purpose}</p>
              <div className="grid gap-2 sm:grid-cols-3 text-xs">
                <div className="rounded-lg bg-surface/80 p-2.5">
                  <div className="text-muted-foreground">Locking Behavior</div>
                  <div className="mt-0.5 text-foreground">{q.lockingBehavior}</div>
                </div>
                <div className="rounded-lg bg-surface/80 p-2.5">
                  <div className="text-muted-foreground">Idempotency</div>
                  <div className="mt-0.5 text-foreground">{q.idempotency}</div>
                </div>
                <div className="rounded-lg bg-surface/80 p-2.5">
                  <div className="text-muted-foreground">Transaction Context</div>
                  <div className="mt-0.5 font-mono text-sky-700 dark:text-sky-300">{q.transactionContext}</div>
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
