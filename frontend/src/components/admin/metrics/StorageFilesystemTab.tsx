import React from 'react';
import {
  HardDrive,
  FolderKanban,
  FileText,
  Archive,
  CheckCircle2,
  AlertTriangle,
} from 'lucide-react';
import { SystemTelemetryResponse } from '../../../types/metrics';
import { AnimatedRadialGauge } from './AnimatedRadialGauge';

interface StorageFilesystemTabProps {
  telemetry: SystemTelemetryResponse;
}

export const StorageFilesystemTab: React.FC<StorageFilesystemTabProps> = ({ telemetry }) => {
  const formatGb = (bytes: number) => {
    return (bytes / (1024 * 1024 * 1024)).toFixed(2);
  };

  const getStorageIcon = (name: string) => {
    if (name.includes('Workspace')) return <FolderKanban className="w-5 h-5 text-purple-400" />;
    if (name.includes('Artifacts')) return <Archive className="w-5 h-5 text-sky-400" />;
    return <FileText className="w-5 h-5 text-emerald-400" />;
  };

  const partitions = telemetry.storage || [];

  return (
    <div className="space-y-6">
      {/* Storage Architecture Overview Banner */}
      <div className="relative overflow-hidden rounded-2xl bg-gradient-to-r from-purple-500/10 via-card/95 to-card/90 dark:from-purple-950/40 dark:via-card/90 dark:to-card/85 border border-purple-500/20 p-5 backdrop-blur-md shadow-xl flex items-start gap-4">
        <div className="p-3 rounded-2xl bg-purple-500/10 border border-purple-500/30 text-purple-600 dark:text-purple-400 shrink-0 shadow-inner">
          <HardDrive className="w-6 h-6" />
        </div>
        <div>
          <h4 className="text-xs font-semibold text-foreground flex items-center gap-2">
            OpenAutomate Authoritative Volume Partitions
            <span className="px-2 py-0.5 rounded-full text-[10px] font-mono bg-purple-500/10 border border-purple-500/30 text-purple-700 dark:text-purple-300">
              POSIX Filesystem
            </span>
          </h4>
          <p className="text-xs text-muted-foreground mt-1 leading-relaxed">
            All persistent project assets, JGit workspaces, Playwright traces, and Log4j 2 rotational archives are strictly bound to mounted volume directories. Storage partitions report real-time OS filesystem byte allocations and free space.
          </p>
        </div>
      </div>

      {/* Partitions Grid */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
        {partitions.map((part, idx) => {
          const usedPct = part.usedPercent || 0;
          const isWarning = usedPct >= 80;
          const isCritical = usedPct >= 90;
          const progressColor = isCritical
            ? 'bg-gradient-to-r from-rose-600 to-rose-400'
            : isWarning
            ? 'bg-gradient-to-r from-amber-600 to-amber-400'
            : 'bg-gradient-to-r from-emerald-600 to-emerald-400';

          return (
            <div
              key={idx}
              className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 hover:border-purple-500/30 hover:shadow-xl hover:shadow-purple-500/5 transition-all duration-300 group flex flex-col justify-between"
            >
              <div>
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2.5">
                    <div className="p-2 rounded-xl bg-surface border border-border group-hover:scale-105 transition-transform duration-300">
                      {getStorageIcon(part.name)}
                    </div>
                    <div>
                      <h5 className="text-xs font-semibold text-foreground">{part.name}</h5>
                      <span className="text-[10px] text-muted-foreground font-mono">Volume Partition</span>
                    </div>
                  </div>

                  <span
                    className={`px-2.5 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider border flex items-center gap-1 ${
                      part.status === 'UP'
                        ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                        : part.status === 'DEGRADED'
                        ? 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                        : 'bg-rose-500/10 text-rose-400 border-rose-500/30'
                    }`}
                  >
                    {part.status === 'UP' ? (
                      <CheckCircle2 className="w-3 h-3" />
                    ) : (
                      <AlertTriangle className="w-3 h-3" />
                    )}
                    {part.status}
                  </span>
                </div>

                {/* Central Radial Mini-Gauge & Stats */}
                <div className="flex items-center justify-center my-4 py-2">
                  <AnimatedRadialGauge
                    value={usedPct}
                    size={110}
                    strokeWidth={8}
                    label="Disk Used"
                    unit="%"
                    warningThreshold={80}
                    dangerThreshold={90}
                  />
                </div>

                {/* Disk Progress Meter */}
                <div className="space-y-1.5">
                  <div className="flex justify-between text-xs font-mono">
                    <span className="text-muted-foreground font-medium">{formatGb(part.usedBytes)} GB Used</span>
                    <span className="text-foreground/85 font-bold">{usedPct.toFixed(1)}%</span>
                  </div>
                  <div className="w-full h-2.5 rounded-full bg-surface overflow-hidden border border-border p-0.5">
                    <div
                      className={`h-full rounded-full transition-all duration-700 ease-out ${progressColor}`}
                      style={{ width: `${Math.min(100, Math.max(0, usedPct))}%` }}
                    />
                  </div>
                  <div className="flex justify-between text-[11px] text-muted-foreground font-mono">
                    <span>Free: {formatGb(part.freeBytes)} GB</span>
                    <span>Total: {formatGb(part.totalBytes)} GB</span>
                  </div>
                </div>
              </div>

              {/* Path metadata */}
              <div className="space-y-2 pt-2">
                <div className="p-2.5 rounded-xl bg-surface/80 border border-border/70 text-[11px] font-mono space-y-1 shadow-inner">
                  <div className="text-muted-foreground text-[10px] uppercase tracking-wider">Mount Path</div>
                  <div className="text-foreground/85 truncate font-mono text-[11px]" title={part.path}>
                    {part.path}
                  </div>
                </div>

                {isWarning && (
                  <div className="p-2.5 rounded-xl bg-amber-500/10 border border-amber-500/30 text-amber-700 dark:text-amber-300 text-xs flex items-center gap-2">
                    <AlertTriangle className="w-4 h-4 shrink-0" />
                    <span>Partition utilization exceeds 80%. Run Workspace Maintenance to reclaim space.</span>
                  </div>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
