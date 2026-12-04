import React, { useMemo, useState } from 'react';
import { Filter, Key, Search, Table2 } from 'lucide-react';
import type {
  DatabaseDomainId,
  DatabaseTable,
  ForeignKeyRelationship,
  Stage4SubSectionId,
} from '../../../../data/architecture-guide';

interface SchemaExplorerProps {
  tables: readonly DatabaseTable[];
  foreignKeys: readonly ForeignKeyRelationship[];
  initialTableName?: string | null;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

const DOMAINS: readonly ('ALL' | DatabaseDomainId)[] = [
  'ALL',
  'Identity & Security',
  'Projects, Suites & Datasets',
  'Execution, Grid & Telemetry',
  'Artifacts & Traces',
  'Cluster, Messaging & Operations',
];

export const SchemaExplorer: React.FC<SchemaExplorerProps> = ({
  tables,
  foreignKeys,
  initialTableName,
  onOpenStage4,
}) => {
  const [search, setSearch] = useState('');
  const [domainFilter, setDomainFilter] = useState<'ALL' | DatabaseDomainId>('ALL');
  const [onlyWithFk, setOnlyWithFk] = useState(false);
  const [onlyWithIndexes, setOnlyWithIndexes] = useState(false);
  const [onlyWithEntity, setOnlyWithEntity] = useState(false);
  const [showTextualSummary, setShowTextualSummary] = useState(false);

  const [selectedTableName, setSelectedTableName] = useState<string>(
    initialTableName && tables.some((t) => t.name === initialTableName)
      ? initialTableName
      : tables[0]?.name ?? 'users'
  );

  const filteredTables = useMemo(() => {
    const q = search.trim().toLowerCase();
    return tables.filter((t) => {
      if (domainFilter !== 'ALL' && t.domain !== domainFilter) return false;
      if (onlyWithFk && !t.columns.some((c) => c.isForeignKey)) return false;
      if (onlyWithIndexes && t.indexes.length === 0) return false;
      if (onlyWithEntity && !t.entityClass) return false;
      if (!q) return true;
      return (
        t.name.toLowerCase().includes(q) ||
        t.purpose.toLowerCase().includes(q) ||
        (t.entityClass?.toLowerCase().includes(q) ?? false) ||
        t.columns.some((c) => c.name.toLowerCase().includes(q))
      );
    });
  }, [tables, search, domainFilter, onlyWithFk, onlyWithIndexes, onlyWithEntity]);

  const selectedTable =
    tables.find((t) => t.name === selectedTableName) ?? filteredTables[0] ?? tables[0];

  const relatedFks = useMemo(() => {
    if (!selectedTable) return { outgoing: [], incoming: [] };
    return {
      outgoing: foreignKeys.filter((fk) => fk.fromTable === selectedTable.name),
      incoming: foreignKeys.filter((fk) => fk.toTable === selectedTable.name),
    };
  }, [foreignKeys, selectedTable]);

  return (
    <div className="space-y-4" data-testid="stage6-schema-explorer">
      {/* Filter Bar */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3">
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative flex-1 min-w-[220px]">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search table, column, or JPA entity..."
              aria-label="Search schema tables and columns"
              className="w-full rounded-lg border border-slate-700 bg-slate-950/80 pl-9 pr-3 py-1.5 text-sm text-slate-100 placeholder:text-slate-500 focus:border-sky-500 focus:outline-none"
            />
          </div>
          <div className="flex items-center gap-2">
            <Filter className="h-4 w-4 text-slate-400" />
            <select
              value={domainFilter}
              onChange={(e) => setDomainFilter(e.target.value as 'ALL' | DatabaseDomainId)}
              aria-label="Filter by schema domain"
              className="rounded-lg border border-slate-700 bg-slate-950/80 px-3 py-1.5 text-xs text-slate-200 focus:border-sky-500 focus:outline-none"
            >
              {DOMAINS.map((d) => (
                <option key={d} value={d}>
                  {d === 'ALL' ? 'All Domains (40 tables)' : d}
                </option>
              ))}
            </select>
          </div>
          <button
            type="button"
            onClick={() => setShowTextualSummary((v) => !v)}
            className="rounded-lg border border-slate-700 bg-slate-800/70 px-3 py-1.5 text-xs text-slate-200 hover:bg-slate-800"
          >
            {showTextualSummary ? 'Hide Textual Inventory' : 'Textual Inventory'}
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-4 text-xs text-slate-300">
          <label className="inline-flex items-center gap-1.5 cursor-pointer">
            <input
              type="checkbox"
              checked={onlyWithFk}
              onChange={(e) => setOnlyWithFk(e.target.checked)}
              className="rounded border-slate-600 bg-slate-900 text-sky-500"
            />
            Has Foreign Keys
          </label>
          <label className="inline-flex items-center gap-1.5 cursor-pointer">
            <input
              type="checkbox"
              checked={onlyWithIndexes}
              onChange={(e) => setOnlyWithIndexes(e.target.checked)}
              className="rounded border-slate-600 bg-slate-900 text-sky-500"
            />
            Has Explicit Indexes
          </label>
          <label className="inline-flex items-center gap-1.5 cursor-pointer">
            <input
              type="checkbox"
              checked={onlyWithEntity}
              onChange={(e) => setOnlyWithEntity(e.target.checked)}
              className="rounded border-slate-600 bg-slate-900 text-sky-500"
            />
            Mapped to JPA Entity
          </label>
          <span className="ml-auto text-slate-400">
            Showing {filteredTables.length} of {tables.length} tables
          </span>
        </div>
      </div>

      {showTextualSummary && (
        <div className="rounded-xl border border-slate-700/80 bg-slate-950/70 p-4 text-xs text-slate-300 space-y-2">
          <div className="font-semibold text-slate-100">
            Textual Schema Inventory ({filteredTables.length} tables)
          </div>
          <ul className="grid gap-1 sm:grid-cols-2 lg:grid-cols-3">
            {filteredTables.map((t) => (
              <li key={t.id} className="font-mono">
                {t.name} ({t.columns.length} cols, {t.indexes.length} idx) — {t.domain}
              </li>
            ))}
          </ul>
        </div>
      )}

      {/* Split Pane: Table List + Inspector */}
      <div className="grid gap-4 lg:grid-cols-12">
        <div className="lg:col-span-4 rounded-xl border border-slate-700/80 bg-slate-900/60 p-2 max-h-[680px] overflow-y-auto space-y-1">
          {filteredTables.map((table) => {
            const active = selectedTable?.name === table.name;
            return (
              <button
                key={table.id}
                type="button"
                onClick={() => setSelectedTableName(table.name)}
                className={`w-full text-left rounded-lg px-3 py-2 transition-colors ${
                  active
                    ? 'bg-sky-500/15 border border-sky-500/40 text-sky-200'
                    : 'hover:bg-slate-800/60 border border-transparent text-slate-300'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-xs font-semibold truncate">{table.name}</span>
                  <span className="text-[11px] text-slate-400 shrink-0">
                    {table.columns.length} cols
                  </span>
                </div>
                <div className="mt-0.5 flex items-center justify-between text-[11px] text-slate-400">
                  <span className="truncate">{table.domain}</span>
                  {table.entityClass && (
                    <span className="font-mono text-emerald-400/90 shrink-0">{table.entityClass}</span>
                  )}
                </div>
              </button>
            );
          })}
          {filteredTables.length === 0 && (
            <div className="p-4 text-center text-xs text-slate-400">
              No tables match the current filters.
            </div>
          )}
        </div>

        {/* Table Detail Inspector */}
        {selectedTable && (
          <div className="lg:col-span-8 rounded-xl border border-slate-700/80 bg-slate-900/60 p-5 space-y-5">
            <div className="flex flex-wrap items-start justify-between gap-3 border-b border-slate-800 pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <Table2 className="h-4 w-4 text-sky-400" />
                  <h3 className="font-mono text-base font-semibold text-slate-100">
                    {selectedTable.name}
                  </h3>
                  <span className="rounded-full border border-slate-700 bg-slate-800 px-2 py-0.5 text-[11px] text-slate-300">
                    {selectedTable.domain}
                  </span>
                </div>
                <p className="mt-1.5 text-xs text-slate-300">{selectedTable.purpose}</p>
              </div>
              {selectedTable.relatedStage4Sub && (
                <button
                  type="button"
                  onClick={() =>
                    onOpenStage4(
                      selectedTable.relatedStage4Sub!,
                      selectedTable.relatedStage4ItemId ?? null
                    )
                  }
                  className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-2.5 py-1 text-xs text-sky-300 hover:bg-sky-500/20"
                >
                  Open Stage 4 Flow
                </button>
              )}
            </div>

            {/* Ownership & Flyway Location */}
            <div className="grid gap-2 sm:grid-cols-3 text-xs">
              <div className="rounded-lg bg-slate-950/60 p-2.5">
                <div className="text-slate-400">JPA Entity</div>
                <div className="mt-0.5 font-mono text-emerald-300">
                  {selectedTable.entityClass ?? 'None'}
                </div>
              </div>
              <div className="rounded-lg bg-slate-950/60 p-2.5">
                <div className="text-slate-400">Repository</div>
                <div className="mt-0.5 font-mono text-sky-300">
                  {selectedTable.repositoryInterface ?? 'None'}
                </div>
              </div>
              <div className="rounded-lg bg-slate-950/60 p-2.5">
                <div className="text-slate-400">Flyway Source</div>
                <div className="mt-0.5 font-mono text-slate-200">
                  V1__init...sql:{selectedTable.lineRange.start}-{selectedTable.lineRange.end}
                </div>
              </div>
            </div>

            {selectedTable.jdbcServices.length > 0 && (
              <div className="rounded-lg border border-amber-500/30 bg-amber-500/5 px-3 py-2 text-xs text-amber-200">
                <span className="font-semibold">Direct JdbcTemplate Services:</span>{' '}
                <span className="font-mono">{selectedTable.jdbcServices.join(', ')}</span>
              </div>
            )}

            {/* Columns Table */}
            <div>
              <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400 mb-2">
                Columns ({selectedTable.columns.length})
              </h4>
              <div className="overflow-x-auto rounded-lg border border-slate-800">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-950/80 text-slate-400">
                    <tr>
                      <th className="px-3 py-2">Column</th>
                      <th className="px-3 py-2">Type</th>
                      <th className="px-3 py-2">Null</th>
                      <th className="px-3 py-2">Default</th>
                      <th className="px-3 py-2">Keys / Target</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/80">
                    {selectedTable.columns.map((col) => (
                      <tr key={col.name} className="hover:bg-slate-800/30">
                        <td className="px-3 py-1.5 font-mono text-slate-100">{col.name}</td>
                        <td className="px-3 py-1.5 font-mono text-sky-300">{col.dataType}</td>
                        <td className="px-3 py-1.5 text-slate-400">
                          {col.nullable ? 'YES' : 'NOT NULL'}
                        </td>
                        <td className="px-3 py-1.5 font-mono text-slate-400 max-w-[160px] truncate">
                          {col.defaultValue ?? '—'}
                        </td>
                        <td className="px-3 py-1.5">
                          <div className="flex flex-wrap gap-1">
                            {col.isPrimaryKey && (
                              <span className="inline-flex items-center gap-0.5 rounded bg-amber-500/20 px-1.5 py-0.5 text-[10px] font-mono text-amber-300">
                                <Key className="h-2.5 w-2.5" /> PK
                              </span>
                            )}
                            {col.isForeignKey && (
                              <span className="rounded bg-indigo-500/20 px-1.5 py-0.5 text-[10px] font-mono text-indigo-300">
                                FK {col.foreignKeyTarget ? `→ ${col.foreignKeyTarget}` : ''}
                              </span>
                            )}
                            {col.isUnique && (
                              <span className="rounded bg-emerald-500/20 px-1.5 py-0.5 text-[10px] font-mono text-emerald-300">
                                UNIQUE
                              </span>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>

            {/* Indexes */}
            {selectedTable.indexes.length > 0 && (
              <div>
                <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400 mb-2">
                  Indexes ({selectedTable.indexes.length})
                </h4>
                <div className="space-y-1.5">
                  {selectedTable.indexes.map((idx, i) => (
                    <div
                      key={`${idx.name}-${i}`}
                      className="rounded-lg border border-slate-800 bg-slate-950/50 px-3 py-2 text-xs flex flex-wrap items-center justify-between gap-2"
                    >
                      <span className="font-mono text-slate-200">{idx.name}</span>
                      <span className="font-mono text-sky-300">
                        {idx.method} ({idx.columns})
                        {idx.unique ? ' • UNIQUE' : ''}
                        {idx.partialCondition ? ` • WHERE ${idx.partialCondition}` : ''}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            )}

            {/* Foreign Keys */}
            {(relatedFks.outgoing.length > 0 || relatedFks.incoming.length > 0) && (
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="rounded-lg border border-slate-800 bg-slate-950/50 p-3 space-y-1.5">
                  <div className="text-xs font-semibold text-slate-300">
                    Outgoing Foreign Keys ({relatedFks.outgoing.length})
                  </div>
                  {relatedFks.outgoing.map((fk) => (
                    <div key={fk.id} className="text-xs font-mono text-indigo-300">
                      {fk.fromColumn} → {fk.toTable}.{fk.toColumn}
                    </div>
                  ))}
                  {relatedFks.outgoing.length === 0 && (
                    <div className="text-xs text-slate-500">None</div>
                  )}
                </div>
                <div className="rounded-lg border border-slate-800 bg-slate-950/50 p-3 space-y-1.5">
                  <div className="text-xs font-semibold text-slate-300">
                    Referenced By ({relatedFks.incoming.length})
                  </div>
                  {relatedFks.incoming.map((fk) => (
                    <div key={fk.id} className="text-xs font-mono text-emerald-300">
                      {fk.fromTable}.{fk.fromColumn} → {fk.toColumn}
                    </div>
                  ))}
                  {relatedFks.incoming.length === 0 && (
                    <div className="text-xs text-slate-500">None</div>
                  )}
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
};
