import React from 'react';
import { Radio, Zap } from 'lucide-react';
import type {
  RedisChannel,
  RedisInstance,
  RedisKeyPattern,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface RedisStorageExplorerProps {
  instances: readonly RedisInstance[];
  keyPatterns: readonly RedisKeyPattern[];
  channels: readonly RedisChannel[];
}

export const RedisStorageExplorer: React.FC<RedisStorageExplorerProps> = ({
  instances,
  keyPatterns,
  channels,
}) => {
  return (
    <div className="space-y-6" data-testid="stage6-redis-explorer">
      {/* Dual Redis Instance Architecture */}
      <div className="grid gap-4 lg:grid-cols-2">
        {instances.map((inst) => (
          <div
            key={inst.id}
            className="rounded-xl border border-border bg-card/85 p-4 space-y-3"
          >
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Zap className="h-4 w-4 text-rose-400" />
                <h3 className="text-sm font-semibold text-foreground">{inst.name}</h3>
              </div>
              <span className="rounded-full border border-rose-500/40 bg-rose-500/10 px-2.5 py-0.5 font-mono text-xs text-rose-700 dark:text-rose-300">
                Port {inst.port}
              </span>
            </div>
            <p className="text-xs text-foreground/85">{inst.purpose}</p>
            <dl className="grid grid-cols-2 gap-2 text-xs">
              <div className="rounded-lg bg-surface/80 p-2">
                <dt className="text-muted-foreground">Eviction Policy</dt>
                <dd className="font-mono text-amber-700 dark:text-amber-300">{inst.evictionPolicy}</dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2">
                <dt className="text-muted-foreground">Persistence</dt>
                <dd className="font-mono text-foreground">{inst.persistence}</dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2">
                <dt className="text-muted-foreground">Max Memory</dt>
                <dd className="font-mono text-foreground">{inst.maxMemory}</dd>
              </div>
              <div className="rounded-lg bg-surface/80 p-2">
                <dt className="text-muted-foreground">Pool Config</dt>
                <dd className="font-mono text-foreground">{inst.poolConfig}</dd>
              </div>
            </dl>
            <SourceRefList refs={inst.sourceRefs} />
          </div>
        ))}
      </div>

      {/* Note on @Cacheable */}
      <div className="rounded-xl border border-sky-500/30 bg-sky-500/5 px-4 py-3 text-xs text-sky-800 dark:text-sky-200">
        Spring `@Cacheable` / `@CacheEvict` annotations are not used in this codebase; all Redis
        reads, writes, and Pub/Sub broadcasts are implemented explicitly via `StringRedisTemplate`
        services.
      </div>

      {/* Key Patterns */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <h3 className="text-sm font-semibold text-foreground">
          Verified Redis Key Patterns ({keyPatterns.length})
        </h3>
        <div className="space-y-3">
          {keyPatterns.map((kp) => (
            <div
              key={kp.id}
              className="rounded-lg border border-border bg-surface/80 p-3 space-y-2"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-rose-700 dark:text-rose-300">{kp.pattern}</span>
                <div className="flex items-center gap-2 text-[11px]">
                  <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-foreground/85">
                    {kp.instanceId}
                  </span>
                  <span className="rounded bg-surface-raised px-2 py-0.5 font-mono text-sky-700 dark:text-sky-300">
                    {kp.dataType} • TTL: {kp.ttl}
                  </span>
                </div>
              </div>
              <p className="text-xs text-foreground/85">{kp.purpose}</p>
              <div className="text-xs text-muted-foreground">
                Owner: <span className="font-mono text-foreground">{kp.owningService}</span> •
                Fallback: {kp.fallbackBehavior}
              </div>
              <SourceRefList refs={[kp.sourceRef]} />
            </div>
          ))}
        </div>
      </div>

      {/* Pub/Sub Channels */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <Radio className="h-4 w-4 text-emerald-400" />
          Redis Pub/Sub Channels ({channels.length})
        </div>
        {channels.map((ch) => (
          <div
            key={ch.id}
            className="rounded-lg border border-border bg-surface/80 p-3 space-y-2"
          >
            <div className="font-mono text-xs font-semibold text-emerald-700 dark:text-emerald-300">
              {ch.channelPattern}
            </div>
            <p className="text-xs text-foreground/85">{ch.purpose}</p>
            <div className="text-xs text-muted-foreground">
              Publisher: <span className="font-mono text-foreground">{ch.publisher}</span> →
              Subscriber: <span className="font-mono text-foreground">{ch.subscriber}</span>
            </div>
            <div className="text-xs text-muted-foreground">Fallback: {ch.fallbackBehavior}</div>
            <SourceRefList refs={[ch.sourceRef]} />
          </div>
        ))}
      </div>
    </div>
  );
};
