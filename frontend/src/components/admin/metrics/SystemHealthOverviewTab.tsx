import React, { useRef } from 'react';
import {
  Database,
  HardDrive,
  Cpu,
  GitBranch,
  Layers,
  Server,
  CheckCircle2,
  AlertTriangle,
  AlertCircle,
  Clock,
  Sparkles,
  Wifi,
  ShieldCheck,
} from 'lucide-react';
import { motion } from 'motion/react';
import { SystemTelemetryResponse } from '../../../types/metrics';
import { TimeseriesChart } from './TimeseriesChart';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import { AnimatedBeam } from '../../magicui';

interface SystemHealthOverviewTabProps {
  telemetry: SystemTelemetryResponse;
}

export const SystemHealthOverviewTab: React.FC<SystemHealthOverviewTabProps> = ({ telemetry }) => {
  const topologyContainerRef = useRef<HTMLDivElement>(null);
  const controlPlaneRef = useRef<HTMLDivElement>(null);
  const workerPlaneRef = useRef<HTMLDivElement>(null);
  const storageRef = useRef<HTMLDivElement>(null);
  const getSubsystemIcon = (name: string) => {
    if (name.includes('Database')) return <Database className="w-4 h-4 text-sky-400" />;
    if (name.includes('Workspace') || name.includes('Artifacts') || name.includes('Logs'))
      return <HardDrive className="w-4 h-4 text-emerald-400" />;
    if (name.includes('Playwright')) return <Layers className="w-4 h-4 text-purple-400" />;
    if (name.includes('Git')) return <GitBranch className="w-4 h-4 text-indigo-400" />;
    return <Cpu className="w-4 h-4 text-amber-400" />;
  };

  const formatUptime = (seconds: number) => {
    const days = Math.floor(seconds / 86400);
    const hrs = Math.floor((seconds % 86400) / 3600);
    const mins = Math.floor((seconds % 3600) / 60);
    const secs = seconds % 60;
    if (days > 0) return `${days}d ${hrs}h ${mins}m`;
    if (hrs > 0) return `${hrs}h ${mins}m ${secs}s`;
    return `${mins}m ${secs}s`;
  };

  const containerVariants = {
    hidden: { opacity: 0 },
    show: {
      opacity: 1,
      transition: {
        staggerChildren: 0.05,
      },
    },
  };

  const itemVariants = {
    hidden: { opacity: 0, y: 10 },
    show: { opacity: 1, y: 0, transition: { duration: 0.3 } },
  };

  return (
    <div className="space-y-6">
      {/* Node & Architecture Summary Banner */}
      <div className={`${ds.card.base} overflow-hidden p-5 flex flex-wrap items-center justify-between gap-4`}>
        <TopCardHighlight />

        <div className="flex items-center gap-4 relative z-10">
          <div className="relative p-3.5 bg-primary/10 border border-primary/30 rounded-2xl text-primary shadow-inner">
            <Server className="w-6 h-6" />
            <span className="absolute -top-1 -right-1 flex h-2.5 w-2.5">
              <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75" />
              <span className="relative inline-flex rounded-full h-2.5 w-2.5 bg-emerald-500" />
            </span>
          </div>
          <div>
            <div className="flex items-center gap-2.5">
              <h3 className="text-sm font-semibold text-foreground flex items-center gap-1.5">
                Cluster Node: <span className="font-mono text-primary font-bold">{telemetry.node?.nodeId || 'node-1'}</span>
              </h3>
              <span className={ds.badge.success}>
                <ShieldCheck className="w-3 h-3" />
                Active Leader
              </span>
            </div>
            <p className="text-xs text-muted-foreground mt-1 flex items-center gap-1.5 flex-wrap">
              <span>Host:</span>
              <span className={ds.typography.codeSnippet}>
                {telemetry.node?.hostname || 'localhost'}
              </span>
              <span className="text-border">•</span>
              <span className="font-mono text-foreground/80">
                {telemetry.node?.ipAddress || '127.0.0.1'}:{telemetry.node?.port || 8080}
              </span>
              <span className="text-border">•</span>
              <span>Incarnation:</span>
              <span className={ds.typography.codeSnippet}>
                {telemetry.node?.incarnationId?.slice(0, 8) || 'local'}
              </span>
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3 text-xs font-mono relative z-10 flex-wrap">
          <div className={`px-3.5 py-2 ${ds.card.flat} flex items-center gap-2 text-foreground/90`}>
            <Clock className="w-3.5 h-3.5 text-primary" />
            <span>Uptime: <strong className="text-foreground font-semibold">{formatUptime(telemetry.uptimeSeconds)}</strong></span>
          </div>
          <div className={`px-3.5 py-2 ${ds.card.flat} text-foreground/90`}>
            Spring Boot: <span className="text-primary font-semibold">{telemetry.springBootVersion || '3.3.5'}</span>
          </div>
          <div className={`px-3.5 py-2 ${ds.card.flat} text-foreground/90`}>
            Java: <span className="text-cyan font-semibold">{telemetry.javaVersion || '17'}</span>
          </div>
        </div>
      </div>

      {/* Live Control-Plane Topology Strip */}
      <div
        ref={topologyContainerRef}
        className={`${ds.card.base} p-5 relative overflow-hidden`}
      >
        <TopCardHighlight />
        <div className="flex items-center justify-between mb-4">
          <p className={ds.typography.categoryPreHeader}>Platform Topology</p>
          <span className={ds.badge.cyan}>Control Plane ↔ Execution Plane</span>
        </div>
        <div className="relative z-10 grid grid-cols-1 md:grid-cols-3 gap-4 items-center">
          <div
            ref={storageRef}
            className={`${ds.card.flat} p-3.5 flex items-center gap-3`}
          >
            <div className="p-2 rounded-lg bg-cyan/10 border border-cyan/25 text-cyan">
              <Database className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="text-xs font-semibold text-foreground">PostgreSQL &amp; Artifacts</div>
              <div className="text-[11px] font-mono text-muted-foreground truncate">State &amp; Trace Store</div>
            </div>
          </div>

          <div
            ref={controlPlaneRef}
            className={`${ds.card.flat} p-3.5 border-primary/40 flex items-center gap-3`}
          >
            <div className="p-2 rounded-lg bg-primary/10 border border-primary/30 text-primary">
              <Server className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="text-xs font-semibold text-foreground">Control Plane</div>
              <div className="text-[11px] font-mono text-primary truncate">
                {telemetry.node?.nodeId || 'node-1'} · Spring Boot
              </div>
            </div>
          </div>

          <div
            ref={workerPlaneRef}
            className={`${ds.card.flat} p-3.5 flex items-center gap-3`}
          >
            <div className="p-2 rounded-lg bg-emerald-500/10 border border-emerald-500/25 text-emerald-400">
              <Layers className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <div className="text-xs font-semibold text-foreground">Playwright Workers</div>
              <div className="text-[11px] font-mono text-muted-foreground truncate">Execution Plane Grid</div>
            </div>
          </div>
        </div>
        <AnimatedBeam
          containerRef={topologyContainerRef}
          fromRef={storageRef}
          toRef={controlPlaneRef}
          pathColor="var(--border)"
          pathOpacity={0.45}
          gradientStartColor="#22d3ee"
          gradientStopColor="#10b981"
          duration={4.5}
        />
        <AnimatedBeam
          containerRef={topologyContainerRef}
          fromRef={controlPlaneRef}
          toRef={workerPlaneRef}
          pathColor="var(--border)"
          pathOpacity={0.45}
          gradientStartColor="#10b981"
          gradientStopColor="#22d3ee"
          duration={4.5}
        />
      </div>

      {/* Subsystem Health Matrix Grid */}
      <div>
        <div className="flex items-center justify-between mb-3.5">
          <h4 className="text-xs font-semibold text-foreground/85 uppercase tracking-wider flex items-center gap-1.5">
            <Sparkles className="w-3.5 h-3.5 text-purple-600 dark:text-purple-400" />
            Subsystem Health Status Matrix
          </h4>
          <span className="text-xs text-muted-foreground font-mono">
            {telemetry.subsystems?.length || 0} Subsystems Monitored via Spring Actuator Probes
          </span>
        </div>

        <motion.div
          variants={containerVariants}
          initial="hidden"
          animate="show"
          className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4"
        >
          {telemetry.subsystems?.map((sub, idx) => {
            const isUp = sub.status === 'UP';
            const isDegraded = sub.status === 'DEGRADED';
            const statusBadgeClass = isUp
              ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border-emerald-500/30'
              : isDegraded
              ? 'bg-amber-500/10 text-amber-700 dark:text-amber-400 border-amber-500/30'
              : 'bg-rose-500/10 text-rose-700 dark:text-rose-400 border-rose-500/30';

            return (
              <motion.div
                key={idx}
                variants={itemVariants}
                className="group relative bg-card/85 backdrop-blur-md border border-border hover:border-purple-500/30 hover:shadow-lg hover:shadow-purple-500/5 rounded-2xl p-4 space-y-3 transition-all duration-300"
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2.5">
                    <div className="p-2 rounded-xl bg-surface border border-border group-hover:scale-105 transition-transform duration-300">
                      {getSubsystemIcon(sub.name)}
                    </div>
                    <div>
                      <h5 className="text-xs font-semibold text-foreground">{sub.name}</h5>
                      <span className="text-[10px] text-muted-foreground font-mono">Spring Health Probe</span>
                    </div>
                  </div>

                  <span
                    className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider border flex items-center gap-1 ${statusBadgeClass}`}
                  >
                    {isUp ? (
                      <CheckCircle2 className="w-3 h-3" />
                    ) : isDegraded ? (
                      <AlertTriangle className="w-3 h-3" />
                    ) : (
                      <AlertCircle className="w-3 h-3" />
                    )}
                    {sub.status}
                  </span>
                </div>

                <p className="text-xs text-muted-foreground line-clamp-2 min-h-[32px] leading-relaxed">
                  {sub.description}
                </p>

                {/* Subsystem Details & Micro Latency */}
                <div className="pt-2 border-t border-border/60 flex items-center justify-between text-[11px] font-mono">
                  {sub.latencyMs !== null && sub.latencyMs !== undefined ? (
                    <div className="flex items-center gap-1.5 text-sky-600 dark:text-sky-400">
                      <Wifi className="w-3 h-3" />
                      <span>{sub.latencyMs} ms latency</span>
                    </div>
                  ) : (
                    <span className="text-muted-foreground">Autonomous</span>
                  )}

                  {sub.details && Object.keys(sub.details).length > 0 && (
                    <div className="text-muted-foreground truncate max-w-[170px]" title={JSON.stringify(sub.details)}>
                      {Object.entries(sub.details)
                        .slice(0, 2)
                        .map(([k, v]) => `${k}: ${v}`)
                        .join(' • ')}
                    </div>
                  )}
                </div>
              </motion.div>
            );
          })}
        </motion.div>
      </div>

      {/* Real-time Timeseries Chart (Process CPU & JVM Heap) */}
      <TimeseriesChart
        title="Live Process Performance Stream (60 Samples)"
        subtitle="Process CPU Utilization % and JVM Heap Saturation sampled every 5s"
        data={telemetry.history || []}
        height={240}
        series={[
          {
            key: 'processCpu',
            label: 'Process CPU Load',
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
          {
            key: 'activeConnections',
            label: 'Active DB Connections',
            color: '#10b981',
            unit: ' conn',
            maxValue: Math.max(10, telemetry.database?.maxPoolSize || 10),
          },
        ]}
      />
    </div>
  );
};
