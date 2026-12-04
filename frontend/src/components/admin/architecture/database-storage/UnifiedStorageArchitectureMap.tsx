import React from 'react';
import { Layers } from 'lucide-react';
import type {
  Stage6MetadataCounts,
  Stage6SubSectionId,
  StorageSystemRow,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface UnifiedStorageArchitectureMapProps {
  systems: readonly StorageSystemRow[];
  counts: Stage6MetadataCounts;
  onNavigateSubSection: (sub: Stage6SubSectionId) => void;
}

const SYSTEM_TO_SUB: Record<string, Stage6SubSectionId> = {
  'pg-main': 'schema',
  'redis-cache': 'redis',
  'redis-state': 'redis',
  'rabbitmq-quorum': 'rabbitmq',
  'artifact-fs': 'artifacts',
};

export const UnifiedStorageArchitectureMap: React.FC<UnifiedStorageArchitectureMapProps> = ({
  systems,
  counts,
  onNavigateSubSection,
}) => {
  return (
    <div className="space-y-5" data-testid="stage6-unified-map">
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-2">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <Layers className="h-4 w-4 text-sky-400" />
          Unified Storage Architecture Map
        </div>
        <p className="text-xs text-slate-300">
          Comparison of all {systems.length} OpenAutomate storage subsystems across{' '}
          {counts.tables} PostgreSQL tables, {counts.redisInstances} Redis instances,{' '}
          {counts.rabbitMqQueues} RabbitMQ Quorum queues, and {counts.artifactCategories} artifact
          categories.
        </p>
      </div>

      <div className="overflow-x-auto rounded-xl border border-slate-700/80 bg-slate-900/60">
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-950/80 text-slate-400">
            <tr>
              <th className="px-4 py-3">Storage System</th>
              <th className="px-4 py-3">Primary Responsibility</th>
              <th className="px-4 py-3">Durability / Persistence</th>
              <th className="px-4 py-3">Primary Consumers</th>
              <th className="px-4 py-3">Retention / Eviction</th>
              <th className="px-4 py-3">Inspect</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800">
            {systems.map((row) => (
              <tr key={row.id} className="hover:bg-slate-800/30">
                <td className="px-4 py-3 font-semibold text-slate-100 whitespace-nowrap">
                  {row.system}
                </td>
                <td className="px-4 py-3 text-slate-300">{row.responsibility}</td>
                <td className="px-4 py-3 font-mono text-sky-300">{row.persistence}</td>
                <td className="px-4 py-3 text-slate-300">{row.primaryConsumers}</td>
                <td className="px-4 py-3 text-slate-400">{row.retentionOrEviction}</td>
                <td className="px-4 py-3">
                  <button
                    type="button"
                    onClick={() => onNavigateSubSection(SYSTEM_TO_SUB[row.id] ?? 'overview')}
                    className="rounded border border-sky-500/40 bg-sky-500/10 px-2 py-1 text-[11px] text-sky-300 hover:bg-sky-500/20"
                  >
                    Open
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="grid gap-3 md:grid-cols-2">
        {systems.map((row) => (
          <div
            key={`${row.id}-refs`}
            className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-3 space-y-2"
          >
            <div className="text-xs font-semibold text-slate-200">{row.system} — Evidence</div>
            <SourceRefList refs={row.sourceRefs} />
          </div>
        ))}
      </div>
    </div>
  );
};
