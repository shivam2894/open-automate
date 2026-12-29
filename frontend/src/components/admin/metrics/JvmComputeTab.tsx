import React, { useState } from 'react';
import {
  Cpu,
  Trash2,
  RefreshCw,
  Activity,
  Layers,
  Zap,
  CheckCircle2,
  AlertCircle,
  Sparkles,
} from 'lucide-react';
import { motion, AnimatePresence } from 'motion/react';
import { SystemTelemetryResponse, ManualGcResult } from '../../../types/metrics';
import { api } from '../../../api/client';
import { getUserFriendlyError } from '../../../utils/errorHandler';
import { TimeseriesChart } from './TimeseriesChart';
import { AnimatedRadialGauge } from './AnimatedRadialGauge';

interface JvmComputeTabProps {
  telemetry: SystemTelemetryResponse;
  onRefreshTelemetry: () => void;
}

export const JvmComputeTab: React.FC<JvmComputeTabProps> = ({
  telemetry,
  onRefreshTelemetry,
}) => {
  const [isTriggeringGc, setIsTriggeringGc] = useState(false);
  const [gcResult, setGcResult] = useState<ManualGcResult | null>(null);
  const [gcError, setGcError] = useState<string | null>(null);

  const formatMb = (bytes: number) => {
    return (bytes / (1024 * 1024)).toFixed(1);
  };

  const formatGb = (bytes: number) => {
    return (bytes / (1024 * 1024 * 1024)).toFixed(2);
  };

  const handleTriggerGc = async () => {
    setIsTriggeringGc(true);
    setGcResult(null);
    setGcError(null);
    try {
      const result = await api.triggerGarbageCollection();
      setGcResult(result);
      onRefreshTelemetry();
    } catch (err: unknown) {
      setGcError(getUserFriendlyError(err, 'Unable to trigger garbage collection. Please try again.', 'JvmComputeTab.triggerGc'));
    } finally {
      setIsTriggeringGc(false);
    }
  };

  const heap = telemetry.heap;
  const nonHeap = telemetry.nonHeap;
  const cpu = telemetry.cpu;
  const threads = telemetry.threads;
  const gc = telemetry.gc;

  const heapUsedPercent = heap?.usedPercent || 0;
  const heapProgressColor =
    heapUsedPercent > 85
      ? 'bg-rose-500'
      : heapUsedPercent > 70
      ? 'bg-amber-500'
      : 'bg-emerald-500';

  const nonHeapUsedPercent = Math.min(
    100,
    ((nonHeap?.usedBytes || 0) / Math.max(1, nonHeap?.committedBytes || 1)) * 100
  );

  // Thread distribution calculations
  const totalThreadStates =
    (threads?.states?.RUNNABLE || 0) +
    (threads?.states?.WAITING || 0) +
    (threads?.states?.TIMED_WAITING || 0) +
    (threads?.states?.BLOCKED || 0);

  const pctRunnable = totalThreadStates > 0 ? ((threads?.states?.RUNNABLE || 0) / totalThreadStates) * 100 : 0;
  const pctWaiting = totalThreadStates > 0 ? ((threads?.states?.WAITING || 0) / totalThreadStates) * 100 : 0;
  const pctTimedWaiting = totalThreadStates > 0 ? ((threads?.states?.TIMED_WAITING || 0) / totalThreadStates) * 100 : 0;
  const pctBlocked = totalThreadStates > 0 ? ((threads?.states?.BLOCKED || 0) / totalThreadStates) * 100 : 0;

  return (
    <div className="space-y-6">
      {/* Visual Radial Gauges Executive Bar */}
      <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 shadow-xl">
        <div className="flex items-center justify-between mb-4 border-b border-border/70 pb-3">
          <div className="flex items-center gap-2">
            <Sparkles className="w-4 h-4 text-purple-400" />
            <h4 className="text-xs font-semibold text-foreground tracking-wide">
              JVM & Compute Runtime Vital Signs
            </h4>
          </div>
          <span className="text-[11px] text-muted-foreground font-mono">
            {cpu?.availableProcessors || 4} Hardware Threads • {telemetry.jvmVendor || 'JVM'}
          </span>
        </div>

        <div className="grid grid-cols-2 md:grid-cols-4 gap-6 py-2">
          <div className="flex flex-col items-center p-3 rounded-xl bg-surface/80 border border-border/70 hover:border-sky-500/30 transition-colors">
            <AnimatedRadialGauge
              value={cpu?.processCpuPercent || 0}
              size={120}
              strokeWidth={9}
              label="Process CPU"
              unit="%"
              color="#38bdf8"
            />
            <span className="text-[11px] text-muted-foreground font-mono mt-2">
              Process Load
            </span>
          </div>

          <div className="flex flex-col items-center p-3 rounded-xl bg-surface/80 border border-border/70 hover:border-emerald-500/30 transition-colors">
            <AnimatedRadialGauge
              value={cpu?.systemCpuPercent || 0}
              size={120}
              strokeWidth={9}
              label="System CPU"
              unit="%"
              color="#10b981"
            />
            <span className="text-[11px] text-muted-foreground font-mono mt-2">
              System Wide
            </span>
          </div>

          <div className="flex flex-col items-center p-3 rounded-xl bg-surface/80 border border-border/70 hover:border-purple-500/30 transition-colors">
            <AnimatedRadialGauge
              value={heapUsedPercent}
              size={120}
              strokeWidth={9}
              label="Heap Saturation"
              unit="%"
              color="#a855f7"
            />
            <span className="text-[11px] text-muted-foreground font-mono mt-2">
              {formatMb(heap?.usedBytes || 0)} / {formatMb(heap?.maxBytes || 0)} MB
            </span>
          </div>

          <div className="flex flex-col items-center p-3 rounded-xl bg-surface/80 border border-border/70 hover:border-indigo-500/30 transition-colors">
            <AnimatedRadialGauge
              value={nonHeapUsedPercent}
              size={120}
              strokeWidth={9}
              label="Metaspace"
              unit="%"
              color="#6366f1"
            />
            <span className="text-[11px] text-muted-foreground font-mono mt-2">
              {formatMb(nonHeap?.usedBytes || 0)} MB Active
            </span>
          </div>
        </div>
      </div>

      {/* Top Compute KPI Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Heap Memory Card */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-emerald-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                <Layers className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Heap Memory</span>
            </div>
            <span className="text-xs font-bold text-emerald-400 font-mono">
              {heapUsedPercent.toFixed(1)}%
            </span>
          </div>

          <div>
            <div className="flex justify-between text-xs mb-1.5 font-mono">
              <span className="text-muted-foreground">{formatMb(heap?.usedBytes || 0)} MB Used</span>
              <span className="text-muted-foreground">{formatMb(heap?.maxBytes || 0)} MB Max</span>
            </div>
            <div className="w-full h-2.5 rounded-full bg-surface overflow-hidden border border-border">
              <div
                className={`h-full transition-all duration-700 ease-out ${heapProgressColor}`}
                style={{ width: `${Math.min(100, Math.max(0, heapUsedPercent))}%` }}
              />
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Committed: {formatMb(heap?.committedBytes || 0)} MB</span>
            <span>Free: {formatMb(Math.max(0, (heap?.maxBytes || 0) - (heap?.usedBytes || 0)))} MB</span>
          </div>
        </div>

        {/* Non-Heap / Metaspace Card */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-purple-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-purple-500/10 text-purple-400 border border-purple-500/20">
                <Layers className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Non-Heap / Metaspace</span>
            </div>
            <span className="text-xs font-bold text-purple-400 font-mono">
              {formatMb(nonHeap?.usedBytes || 0)} MB
            </span>
          </div>

          <div>
            <div className="flex justify-between text-xs mb-1.5 font-mono">
              <span className="text-muted-foreground">Committed: {formatMb(nonHeap?.committedBytes || 0)} MB</span>
            </div>
            <div className="w-full h-2.5 rounded-full bg-surface overflow-hidden border border-border">
              <div
                className="h-full bg-gradient-to-r from-purple-500 to-indigo-500 transition-all duration-700 ease-out"
                style={{ width: `${nonHeapUsedPercent}%` }}
              />
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Classes & Metadata</span>
            <span>JIT Code Cache</span>
          </div>
        </div>

        {/* CPU Utilization Card */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-sky-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-sky-500/10 text-sky-400 border border-sky-500/20">
                <Cpu className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">CPU Compute Load</span>
            </div>
            <span className="text-xs font-bold text-sky-400 font-mono">
              {cpu?.processCpuPercent?.toFixed(1) || '0.0'}%
            </span>
          </div>

          <div className="space-y-1.5 font-mono text-xs">
            <div className="flex justify-between">
              <span className="text-muted-foreground">Process CPU:</span>
              <span className="text-sky-700 dark:text-sky-300 font-semibold">{cpu?.processCpuPercent?.toFixed(1)}%</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted-foreground">System CPU:</span>
              <span className="text-foreground/85">{cpu?.systemCpuPercent?.toFixed(1)}%</span>
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Cores: {cpu?.availableProcessors || 4}</span>
            <span>Load Avg: {cpu?.systemLoadAverage && cpu.systemLoadAverage >= 0 ? cpu.systemLoadAverage.toFixed(2) : 'N/A'}</span>
          </div>
        </div>

        {/* Live Threads Card */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-amber-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-amber-500/10 text-amber-400 border border-amber-500/20">
                <Activity className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">JVM Threads</span>
            </div>
            <span className="text-xs font-bold text-amber-400 font-mono">
              {threads?.liveThreads || 0} Live
            </span>
          </div>

          <div className="space-y-1.5 font-mono text-xs">
            <div className="flex justify-between">
              <span className="text-muted-foreground">Peak Threads:</span>
              <span className="text-foreground">{threads?.peakThreads || 0}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted-foreground">Daemon Threads:</span>
              <span className="text-muted-foreground">{threads?.daemonThreads || 0}</span>
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Runnable: {threads?.states?.RUNNABLE || 0}</span>
            <span>Waiting: {(threads?.states?.WAITING || 0) + (threads?.states?.TIMED_WAITING || 0)}</span>
          </div>
        </div>
      </div>

      {/* Garbage Collection & Thread States Breakdown */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Garbage Collection Panel */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 shadow-xl">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="p-2 rounded-xl bg-purple-500/10 border border-purple-500/30 text-purple-400">
                <Trash2 className="w-4 h-4" />
              </div>
              <div>
                <h4 className="text-xs font-semibold text-foreground">Garbage Collector Telemetry</h4>
                <p className="text-[11px] text-muted-foreground">JVM G1GC / ZGC execution cycles and pause metrics</p>
              </div>
            </div>

            <button
              type="button"
              onClick={handleTriggerGc}
              disabled={isTriggeringGc}
              className="flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-gradient-to-r from-purple-600 to-indigo-600 hover:from-purple-500 hover:to-indigo-500 disabled:opacity-50 text-white text-xs font-semibold transition-all shadow-md shadow-purple-950/40 active:scale-95 cursor-pointer"
              title="Request JVM to run System.gc() to reclaim unused heap memory"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isTriggeringGc ? 'animate-spin' : ''}`} />
              <span>{isTriggeringGc ? 'Collecting...' : 'Trigger GC'}</span>
            </button>
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div className="p-3 rounded-xl bg-surface/80 border border-border/70 shadow-inner">
              <span className="text-[11px] text-muted-foreground">Total Collections</span>
              <div className="text-lg font-bold text-foreground font-mono mt-1">
                {gc?.collectionCount || 0}
              </div>
            </div>

            <div className="p-3 rounded-xl bg-surface/80 border border-border/70 shadow-inner">
              <span className="text-[11px] text-muted-foreground">Total Pause Time</span>
              <div className="text-lg font-bold text-sky-400 font-mono mt-1">
                {gc?.collectionTimeMs || 0} ms
              </div>
            </div>

            <div className="p-3 rounded-xl bg-surface/80 border border-border/70 shadow-inner">
              <span className="text-[11px] text-muted-foreground">Memory Allocated</span>
              <div className="text-lg font-bold text-purple-400 font-mono mt-1 truncate">
                {gc?.memoryAllocatedBytes ? formatGb(gc.memoryAllocatedBytes) + ' GB' : 'N/A'}
              </div>
            </div>
          </div>

          {/* GC Result Toast */}
          <AnimatePresence>
            {gcResult && (
              <motion.div
                initial={{ opacity: 0, scale: 0.96, y: -4 }}
                animate={{ opacity: 1, scale: 1, y: 0 }}
                exit={{ opacity: 0, scale: 0.96, y: -4 }}
                className="p-3.5 rounded-xl bg-emerald-500/10 border border-emerald-500/30 text-emerald-700 dark:text-emerald-300 text-xs flex items-center justify-between gap-2 shadow-lg shadow-emerald-950/30"
              >
                <div className="flex items-center gap-2.5">
                  <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" />
                  <span>
                    Garbage collection completed! Reclaimed{' '}
                    <strong className="font-mono text-emerald-800 dark:text-emerald-200 font-bold">{formatMb(gcResult.reclaimedBytes)} MB</strong> of heap memory.
                  </span>
                </div>
                <span className="font-mono text-[10px] text-muted-foreground">{new Date(gcResult.timestamp).toLocaleTimeString()}</span>
              </motion.div>
            )}
          </AnimatePresence>

          {gcError && (
            <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-700 dark:text-rose-300 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-rose-400 shrink-0" />
              <span>{gcError}</span>
            </div>
          )}
        </div>

        {/* Live Thread States Matrix */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 shadow-xl">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="p-2 rounded-xl bg-sky-500/10 border border-sky-500/30 text-sky-400">
                <Zap className="w-4 h-4" />
              </div>
              <div>
                <h4 className="text-xs font-semibold text-foreground">Thread Pool State Distribution</h4>
                <p className="text-[11px] text-muted-foreground">Active worker thread execution states</p>
              </div>
            </div>
            <span className="text-[11px] font-mono text-muted-foreground">
              {threads?.liveThreads || 0} Total Active
            </span>
          </div>

          {/* Proportional Segmented Thread Bar */}
          <div className="space-y-1.5">
            <div className="w-full h-3 rounded-full bg-surface overflow-hidden border border-border flex">
              <div
                className="h-full bg-emerald-500 transition-all duration-700"
                style={{ width: `${pctRunnable}%` }}
                title={`RUNNABLE: ${threads?.states?.RUNNABLE || 0} (${pctRunnable.toFixed(0)}%)`}
              />
              <div
                className="h-full bg-sky-500 transition-all duration-700"
                style={{ width: `${pctWaiting}%` }}
                title={`WAITING: ${threads?.states?.WAITING || 0} (${pctWaiting.toFixed(0)}%)`}
              />
              <div
                className="h-full bg-purple-500 transition-all duration-700"
                style={{ width: `${pctTimedWaiting}%` }}
                title={`TIMED_WAITING: ${threads?.states?.TIMED_WAITING || 0} (${pctTimedWaiting.toFixed(0)}%)`}
              />
              <div
                className="h-full bg-rose-500 transition-all duration-700"
                style={{ width: `${pctBlocked}%` }}
                title={`BLOCKED: ${threads?.states?.BLOCKED || 0} (${pctBlocked.toFixed(0)}%)`}
              />
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
            <div className="p-3 rounded-xl bg-surface/80 border border-emerald-500/30 hover:border-emerald-500/60 transition-colors">
              <span className="text-[11px] text-emerald-400 font-medium">RUNNABLE</span>
              <div className="text-lg font-bold text-foreground font-mono mt-1">
                {threads?.states?.RUNNABLE || 0}
              </div>
            </div>

            <div className="p-3 rounded-xl bg-surface/80 border border-sky-500/30 hover:border-sky-500/60 transition-colors">
              <span className="text-[11px] text-sky-400 font-medium">WAITING</span>
              <div className="text-lg font-bold text-foreground font-mono mt-1">
                {threads?.states?.WAITING || 0}
              </div>
            </div>

            <div className="p-3 rounded-xl bg-surface/80 border border-purple-500/30 hover:border-purple-500/60 transition-colors">
              <span className="text-[11px] text-purple-400 font-medium">TIMED_WAITING</span>
              <div className="text-lg font-bold text-foreground font-mono mt-1">
                {threads?.states?.TIMED_WAITING || 0}
              </div>
            </div>

            <div className="p-3 rounded-xl bg-surface/80 border border-rose-500/30 hover:border-rose-500/60 transition-colors">
              <span className="text-[11px] text-rose-400 font-medium">BLOCKED</span>
              <div className="text-lg font-bold text-foreground font-mono mt-1">
                {threads?.states?.BLOCKED || 0}
              </div>
            </div>
          </div>

          <div className="p-3 rounded-xl bg-surface/80 border border-border text-[11px] text-muted-foreground flex items-center justify-between font-mono">
            <span>Peak Concurrent Threads:</span>
            <span className="text-foreground font-semibold">{threads?.peakThreads || 0}</span>
          </div>
        </div>
      </div>

      {/* CPU & Memory Timeseries Chart */}
      <TimeseriesChart
        title="CPU Utilization & JVM Memory Timeseries"
        subtitle="Tracking Process CPU %, System CPU %, and Heap Saturation"
        data={telemetry.history || []}
        height={260}
        series={[
          {
            key: 'processCpu',
            label: 'Process CPU Load',
            color: '#10b981',
            unit: '%',
            maxValue: 100,
          },
          {
            key: 'systemCpu',
            label: 'System CPU Load',
            color: '#38bdf8',
            unit: '%',
            maxValue: 100,
          },
          {
            key: 'heapUsedPercent',
            label: 'JVM Heap Saturation',
            color: '#a855f7',
            unit: '%',
            maxValue: 100,
          },
        ]}
      />
    </div>
  );
};
