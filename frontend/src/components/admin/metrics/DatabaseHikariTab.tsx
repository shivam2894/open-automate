import React from 'react';
import {
  Database,
  Activity,
  Layers,
  Clock,
  ShieldCheck,
  Server,
  Zap,
} from 'lucide-react';
import { SystemTelemetryResponse } from '../../../types/metrics';
import { TimeseriesChart } from './TimeseriesChart';
import { AnimatedRadialGauge } from './AnimatedRadialGauge';

interface DatabaseHikariTabProps {
  telemetry: SystemTelemetryResponse;
}

export const DatabaseHikariTab: React.FC<DatabaseHikariTabProps> = ({ telemetry }) => {
  const db = telemetry.database;
  const isHealthy = db?.validationLatencyMs !== null && db?.validationLatencyMs !== undefined && db.validationLatencyMs >= 0;

  const saturation = db?.poolSaturationPercent || 0;
  const saturationColor =
    saturation > 85 ? 'text-rose-400' : saturation > 60 ? 'text-amber-400' : 'text-emerald-400';
  const saturationBg =
    saturation > 85 ? 'bg-rose-500' : saturation > 60 ? 'bg-amber-500' : 'bg-emerald-500';

  const maxPoolSize = db?.maxPoolSize || 10;
  const activeConnections = db?.activeConnections || 0;
  const idleConnections = db?.idleConnections || 0;
  const awaitingThreads = db?.threadsAwaitingConnection || 0;

  // Generate visual rack slots
  const rackSlots = Array.from({ length: maxPoolSize }, (_, i) => {
    if (i < activeConnections) return 'active';
    if (i < activeConnections + idleConnections) return 'idle';
    return 'unallocated';
  });

  return (
    <div className="space-y-6">
      {/* Top Database Health & Connection Overview */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Pool Saturation */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-emerald-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
                <Database className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Pool Saturation</span>
            </div>
            <span className={`text-xs font-bold font-mono ${saturationColor}`}>
              {saturation.toFixed(1)}%
            </span>
          </div>

          <div>
            <div className="flex justify-between text-xs mb-1.5 font-mono">
              <span className="text-muted-foreground">{activeConnections} Active</span>
              <span className="text-muted-foreground">{maxPoolSize} Max Capacity</span>
            </div>
            <div className="w-full h-2.5 rounded-full bg-surface overflow-hidden border border-border">
              <div
                className={`h-full transition-all duration-700 ease-out ${saturationBg}`}
                style={{ width: `${Math.min(100, Math.max(0, saturation))}%` }}
              />
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Idle: {idleConnections}</span>
            <span>Total: {db?.totalConnections || 0}</span>
          </div>
        </div>

        {/* Validation Latency */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-sky-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-sky-500/10 text-sky-400 border border-sky-500/20">
                <Clock className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Ping Latency</span>
            </div>
            <span className="text-xs font-bold text-sky-400 font-mono">
              {isHealthy ? `${db.validationLatencyMs} ms` : 'Offline'}
            </span>
          </div>

          <div className="space-y-1.5 text-xs font-mono">
            <div className="flex justify-between">
              <span className="text-muted-foreground">Connection Valid:</span>
              <span className={isHealthy ? 'text-emerald-400 font-semibold' : 'text-rose-400 font-semibold'}>
                {isHealthy ? 'YES (Valid)' : 'NO (Failed)'}
              </span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted-foreground">Probe Timeout:</span>
              <span className="text-foreground/85">2000 ms</span>
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Protocol: JDBC Socket</span>
            <span>Response: Fast</span>
          </div>
        </div>

        {/* Pending Connection Queue */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-purple-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-purple-500/10 text-purple-400 border border-purple-500/20">
                <Activity className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Queue & Contention</span>
            </div>
            <span
              className={`text-xs font-bold font-mono ${
                awaitingThreads > 0 ? 'text-amber-400' : 'text-muted-foreground'
              }`}
            >
              {awaitingThreads} Queued
            </span>
          </div>

          <div className="space-y-1.5 text-xs font-mono">
            <div className="flex justify-between">
              <span className="text-muted-foreground">Awaiting Acquisition:</span>
              <span className="text-foreground">{awaitingThreads}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted-foreground">Min Idle Required:</span>
              <span className="text-foreground/85">{db?.minIdleConnections || 10}</span>
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Acquisition: Non-blocking</span>
            <span>Fair Queue</span>
          </div>
        </div>

        {/* Pool Metadata */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-indigo-500/30 rounded-2xl p-4 space-y-3 transition-all duration-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-xl bg-indigo-500/10 text-indigo-400 border border-indigo-500/20">
                <Layers className="w-4 h-4" />
              </div>
              <span className="text-xs font-semibold text-foreground/85">Hikari Configuration</span>
            </div>
            <span className="text-[10px] font-mono px-2 py-0.5 rounded-full bg-surface border border-border text-muted-foreground">
              v5.1.0
            </span>
          </div>

          <div className="space-y-1.5 text-xs font-mono">
            <div className="flex justify-between">
              <span className="text-muted-foreground">Pool Name:</span>
              <span className="text-indigo-700 dark:text-indigo-300 truncate max-w-[120px] font-semibold">{db?.poolName || 'HikariPool-1'}</span>
            </div>
            <div className="flex justify-between">
              <span className="text-muted-foreground">Isolation Level:</span>
              <span className="text-foreground/85">TRANSACTION_READ_COMMITTED</span>
            </div>
          </div>

          <div className="flex justify-between text-[11px] text-muted-foreground font-mono pt-1 border-t border-border/70">
            <span>Leak Detection: Active</span>
            <span>JMX: Enabled</span>
          </div>
        </div>
      </div>

      {/* Visual JDBC Connection Rack & Gauge Panel */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Radial Pool Saturation Gauge */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 flex flex-col items-center justify-center space-y-3 shadow-xl">
          <div className="flex items-center gap-2 self-start mb-2">
            <Zap className="w-4 h-4 text-emerald-400" />
            <h4 className="text-xs font-semibold text-foreground">
              HikariCP Pool Saturation
            </h4>
          </div>
          <AnimatedRadialGauge
            value={saturation}
            size={150}
            strokeWidth={12}
            label="Pool Load"
            unit="%"
            warningThreshold={70}
            dangerThreshold={85}
          />
          <p className="text-xs text-muted-foreground text-center max-w-[220px]">
            {activeConnections} active of {maxPoolSize} maximum leased JDBC sockets
          </p>
        </div>

        {/* Physical Connection Rack Visualizer */}
        <div className="lg:col-span-2 bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 shadow-xl">
          <div className="flex items-center justify-between border-b border-border/70 pb-3">
            <div className="flex items-center gap-2">
              <Server className="w-4 h-4 text-sky-400" />
              <div>
                <h4 className="text-xs font-semibold text-foreground">
                  Physical JDBC Connection Rack
                </h4>
                <p className="text-[11px] text-muted-foreground">
                  Live connection slot state representation ({db?.poolName || 'HikariPool-1'})
                </p>
              </div>
            </div>

            <div className="flex items-center gap-3 text-xs font-mono">
              <div className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-emerald-500 shadow-sm shadow-emerald-400" />
                <span className="text-foreground/85">Active ({activeConnections})</span>
              </div>
              <div className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-sky-500 shadow-sm shadow-sky-400" />
                <span className="text-foreground/85">Idle ({idleConnections})</span>
              </div>
            </div>
          </div>

          {/* Connection Slots Grid */}
          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3 pt-2">
            {rackSlots.map((status, index) => {
              const isActive = status === 'active';
              const isIdle = status === 'idle';

              return (
                <div
                  key={index}
                  className={`p-3 rounded-xl border transition-all duration-300 flex flex-col justify-between h-20 ${
                    isActive
                      ? 'bg-emerald-500/10 dark:bg-emerald-950/60 border-emerald-500/40 shadow-sm shadow-emerald-500/10'
                      : isIdle
                      ? 'bg-surface/80 border-sky-500/30'
                      : 'bg-surface/80 border-border/70 opacity-40'
                  }`}
                >
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-mono text-muted-foreground">
                      SLOT #{index + 1}
                    </span>
                    <span
                      className={`w-2 h-2 rounded-full ${
                        isActive
                          ? 'bg-emerald-400 animate-pulse'
                          : isIdle
                          ? 'bg-sky-400'
                          : 'bg-slate-600'
                      }`}
                    />
                  </div>

                  <div>
                    <div
                      className={`text-xs font-semibold font-mono ${
                        isActive
                          ? 'text-emerald-700 dark:text-emerald-300'
                          : isIdle
                          ? 'text-sky-700 dark:text-sky-300'
                          : 'text-muted-foreground'
                      }`}
                    >
                      {isActive ? 'LEASED' : isIdle ? 'IDLE POOL' : 'OFFLINE'}
                    </div>
                    <div className="text-[9px] text-muted-foreground font-mono">
                      {isActive ? 'PostgreSQL Tx' : isIdle ? 'Ready' : 'Unallocated'}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          <div className="p-3 rounded-xl bg-surface/80 border border-border flex items-center justify-between text-xs text-muted-foreground font-mono">
            <div className="flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-emerald-400" />
              <span>PostgreSQL 14+ Operational Store Connected</span>
            </div>
            <span className="text-foreground/85">
              {isHealthy ? `${db?.validationLatencyMs || 0} ms response` : 'Disconnected'}
            </span>
          </div>
        </div>
      </div>

      {/* Database Pool History Chart */}
      <TimeseriesChart
        title="HikariCP Connection Pool Saturation Stream"
        subtitle="Active connections leased to transactions vs. queue threads awaiting connection"
        data={telemetry.history || []}
        height={240}
        series={[
          {
            key: 'activeConnections',
            label: 'Active Leased Connections',
            color: '#10b981',
            unit: ' conn',
            maxValue: Math.max(10, maxPoolSize),
          },
        ]}
      />
    </div>
  );
};
