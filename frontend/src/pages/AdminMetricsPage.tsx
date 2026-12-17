import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  Activity,
  HeartPulse,
  Cpu,
  Database,
  HardDrive,
  Globe,
  RefreshCw,
  Clock,
  AlertCircle,
  Radio,
} from 'lucide-react';
import { motion } from 'motion/react';
import { ElectricBorder } from '../components/reactbits';
import { ds } from '../styles/design-system';
import { SystemTelemetryResponse } from '../types/metrics';
import { api } from '../api/client';
import { getUserFriendlyError } from '../utils/errorHandler';
import { SystemHealthOverviewTab } from '../components/admin/metrics/SystemHealthOverviewTab';
import { JvmComputeTab } from '../components/admin/metrics/JvmComputeTab';
import { DatabaseHikariTab } from '../components/admin/metrics/DatabaseHikariTab';
import { StorageFilesystemTab } from '../components/admin/metrics/StorageFilesystemTab';
import { HttpTrafficTab } from '../components/admin/metrics/HttpTrafficTab';

type TabKey = 'overview' | 'jvm' | 'database' | 'storage' | 'traffic';

export const AdminMetricsPage: React.FC = () => {
  const [telemetry, setTelemetry] = useState<SystemTelemetryResponse | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [isRefreshing, setIsRefreshing] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<TabKey>('overview');
  const [refreshInterval, setRefreshInterval] = useState<number>(5000);
  const [lastRefreshed, setLastRefreshed] = useState<Date | null>(null);

  const timerRef = useRef<number | null>(null);

  const fetchTelemetry = useCallback(async (showRefreshingSpinner = false) => {
    if (showRefreshingSpinner) setIsRefreshing(true);
    try {
      const data = await api.getSystemTelemetry();
      setTelemetry(data);
      setError(null);
      setLastRefreshed(new Date());
    } catch (err: unknown) {
      setError(
        getUserFriendlyError(err, 'Unable to fetch system telemetry and health metrics. Please try again.', 'AdminMetricsPage.fetchMetrics'),
      );
    } finally {
      setIsLoading(false);
      if (showRefreshingSpinner) setIsRefreshing(false);
    }
  }, []);

  // Initial fetch
  useEffect(() => {
    fetchTelemetry();
  }, [fetchTelemetry]);

  // Periodic polling
  useEffect(() => {
    if (refreshInterval <= 0) {
      if (timerRef.current) clearInterval(timerRef.current);
      return;
    }

    timerRef.current = window.setInterval(() => {
      fetchTelemetry(false);
    }, refreshInterval);

    return () => {
      if (timerRef.current) clearInterval(timerRef.current);
    };
  }, [refreshInterval, fetchTelemetry]);

  const tabs: { key: TabKey; label: string; icon: React.ComponentType<{ className?: string }> }[] = [
    { key: 'overview', label: 'Overview & Subsystems', icon: HeartPulse },
    { key: 'jvm', label: 'JVM & Compute Runtime', icon: Cpu },
    { key: 'database', label: 'Database & HikariCP', icon: Database },
    { key: 'storage', label: 'Storage & Partitions', icon: HardDrive },
    { key: 'traffic', label: 'HTTP & Traffic Analytics', icon: Globe },
  ];

  const overallStatus = telemetry?.overallStatus || 'UP';
  const isHealthy = overallStatus === 'UP';
  const isDegraded = overallStatus === 'DEGRADED';

  const formatUptime = (seconds?: number) => {
    if (!seconds) return '0s';
    const days = Math.floor(seconds / 86400);
    const hrs = Math.floor((seconds % 86400) / 3600);
    const mins = Math.floor((seconds % 3600) / 60);
    if (days > 0) return `${days}d ${hrs}h`;
    if (hrs > 0) return `${hrs}h ${mins}m`;
    return `${mins}m`;
  };

  return (
    <div className="relative flex-1 overflow-y-auto bg-background text-foreground p-6 space-y-6">
      {/* Ambient background glow accents */}
      <div className="pointer-events-none absolute -top-24 right-1/4 w-96 h-96 bg-purple-600/10 rounded-full blur-3xl -z-10" />
      <div className="pointer-events-none absolute top-1/3 -left-20 w-80 h-80 bg-sky-600/10 rounded-full blur-3xl -z-10" />

      {/* Header with Title, Status Badges & Controls */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-border pb-5">
        <div className="space-y-1">
          <div className="flex items-center gap-3">
            <ElectricBorder
              active={isHealthy}
              color="#7df9ff"
              glowColor="#10b981"
              speed={1}
              chaos={0.5}
              spread={0.6}
              strands={3}
              thickness={1.5}
              borderRadius={12}
            >
              <div className="relative p-2.5 rounded-xl bg-gradient-to-br from-purple-500/20 to-indigo-500/10 border border-purple-500/30 text-purple-600 dark:text-purple-400 shadow-md">
                <Activity className="w-6 h-6" />
                <span className="absolute -top-1 -right-1 flex h-3 w-3">
                  <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75" />
                  <span className="relative inline-flex rounded-full h-3 w-3 bg-emerald-500" />
                </span>
              </div>
            </ElectricBorder>
            <div>
              <div className="flex items-center gap-2.5">
                <h1 className="text-xl font-bold tracking-tight text-foreground flex items-center gap-2">
                  System Health & Metrics
                </h1>
                <span
                  className={`px-2.5 py-0.5 rounded-full text-xs font-bold uppercase tracking-wider border flex items-center gap-1.5 transition-all duration-300 ${
                    isHealthy
                      ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 border-emerald-500/30 shadow-sm shadow-emerald-500/20'
                      : isDegraded
                      ? 'bg-amber-500/10 text-amber-700 dark:text-amber-400 border-amber-500/30'
                      : 'bg-rose-500/10 text-rose-700 dark:text-rose-400 border-rose-500/30'
                  }`}
                >
                  <span
                    className={`w-2 h-2 rounded-full ${
                      isHealthy
                        ? 'bg-emerald-500 dark:bg-emerald-400 animate-pulse'
                        : isDegraded
                        ? 'bg-amber-500 dark:bg-amber-400'
                        : 'bg-rose-500 dark:bg-rose-400'
                    }`}
                  />
                  {overallStatus}
                </span>
                <span className="px-2 py-0.5 rounded-md text-[10px] font-mono font-medium bg-card border border-border text-muted-foreground flex items-center gap-1">
                  <Radio className="w-2.5 h-2.5 text-purple-600 dark:text-purple-400" />
                  Actuator 3.3.5
                </span>
              </div>
              <p className="text-xs text-muted-foreground mt-0.5">
                Live Spring Boot Actuator telemetry, JVM runtime compute, database connection pooling, storage partitions, and HTTP analytics
              </p>
            </div>
          </div>
        </div>

        {/* Polling & Manual Refresh Controls */}
        <div className="flex items-center gap-3">
          {/* Polling Interval Selector */}
          <div className={`flex items-center gap-2 px-3 py-1.5 text-xs ${ds.card.flat}`}>
            <span className="text-muted-foreground text-[11px]">Auto-Refresh:</span>
            <select
              value={refreshInterval}
              onChange={(e) => setRefreshInterval(Number(e.target.value))}
              className="bg-transparent text-foreground font-medium focus:outline-none cursor-pointer"
            >
              <option value={3000} className="bg-card text-foreground">Every 3s (Live)</option>
              <option value={5000} className="bg-card text-foreground">Every 5s</option>
              <option value={10000} className="bg-card text-foreground">Every 10s</option>
              <option value={30000} className="bg-card text-foreground">Every 30s</option>
              <option value={0} className="bg-card text-foreground">Paused (Off)</option>
            </select>
          </div>

          {/* Manual Refresh Button */}
          <button
            type="button"
            onClick={() => fetchTelemetry(true)}
            disabled={isRefreshing}
            className={ds.button.primary}
            title="Refresh telemetry immediately"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isRefreshing ? 'animate-spin' : ''}`} />
            <span>{isRefreshing ? 'Refreshing...' : 'Refresh Now'}</span>
          </button>
        </div>
      </div>

      {/* Error Banner */}
      {error && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-300 text-xs flex items-center justify-between gap-3 animate-in fade-in duration-200">
          <div className="flex items-center gap-2.5">
            <AlertCircle className="w-5 h-5 text-rose-400 shrink-0" />
            <span>{error}</span>
          </div>
          <button
            type="button"
            onClick={() => fetchTelemetry(true)}
            className="px-3 py-1 rounded-lg bg-rose-900/60 hover:bg-rose-800 text-rose-100 font-semibold transition-colors"
          >
            Retry
          </button>
        </div>
      )}

      {/* Top Quick KPI Ribbon */}
      {telemetry && (
        <div className="grid grid-cols-2 md:grid-cols-5 gap-3.5">
          <div className="group relative p-3.5 rounded-2xl bg-card/85 backdrop-blur-md border border-border hover:border-emerald-500/40 hover:shadow-lg hover:shadow-emerald-500/5 transition-all duration-300 space-y-1">
            <span className="text-[11px] text-muted-foreground font-medium">System Status</span>
            <div className="flex items-center gap-2">
              <span className={`w-2.5 h-2.5 rounded-full ${isHealthy ? 'bg-emerald-500 dark:bg-emerald-400 shadow-sm shadow-emerald-400' : 'bg-amber-500 dark:bg-amber-400'}`} />
              <span className="text-base font-bold text-foreground font-mono tracking-tight">{overallStatus}</span>
            </div>
            <span className="text-[10px] text-muted-foreground font-mono block">
              {formatUptime(telemetry.uptimeSeconds)} Uptime
            </span>
          </div>

          <div className="group relative p-3.5 rounded-2xl bg-card/85 backdrop-blur-md border border-border hover:border-sky-500/40 hover:shadow-lg hover:shadow-sky-500/5 transition-all duration-300 space-y-1">
            <span className="text-[11px] text-muted-foreground font-medium">Process CPU</span>
            <div className="text-base font-bold text-sky-600 dark:text-sky-400 font-mono tracking-tight">
              {telemetry.cpu?.processCpuPercent?.toFixed(1) || '0.0'}%
            </div>
            <span className="text-[10px] text-muted-foreground font-mono block">
              {telemetry.cpu?.availableProcessors || 4} Cores ({telemetry.cpu?.systemCpuPercent?.toFixed(1)}% Sys)
            </span>
          </div>

          <div className="group relative p-3.5 rounded-2xl bg-card/85 backdrop-blur-md border border-border hover:border-purple-500/40 hover:shadow-lg hover:shadow-purple-500/5 transition-all duration-300 space-y-1">
            <span className="text-[11px] text-muted-foreground font-medium">Heap Memory</span>
            <div className="text-base font-bold text-purple-600 dark:text-purple-400 font-mono tracking-tight">
              {telemetry.heap?.usedPercent?.toFixed(1) || '0.0'}%
            </div>
            <span className="text-[10px] text-muted-foreground font-mono block">
              {(telemetry.heap?.usedBytes ? telemetry.heap.usedBytes / (1024 * 1024) : 0).toFixed(0)} MB /{' '}
              {(telemetry.heap?.maxBytes ? telemetry.heap.maxBytes / (1024 * 1024) : 0).toFixed(0)} MB
            </span>
          </div>

          <div className="group relative p-3.5 rounded-2xl bg-card/85 backdrop-blur-md border border-border hover:border-emerald-500/40 hover:shadow-lg hover:shadow-emerald-500/5 transition-all duration-300 space-y-1">
            <span className="text-[11px] text-muted-foreground font-medium">Hikari Database Pool</span>
            <div className="text-base font-bold text-emerald-600 dark:text-emerald-400 font-mono tracking-tight">
              {telemetry.database?.activeConnections || 0} / {telemetry.database?.maxPoolSize || 10}
            </div>
            <span className="text-[10px] text-muted-foreground font-mono block">
              {telemetry.database?.validationLatencyMs !== null && telemetry.database?.validationLatencyMs !== undefined
                ? `${telemetry.database.validationLatencyMs} ms ping`
                : 'Connected'}
            </span>
          </div>

          <div className="group relative p-3.5 rounded-2xl bg-card/85 backdrop-blur-md border border-border hover:border-indigo-500/40 hover:shadow-lg hover:shadow-indigo-500/5 transition-all duration-300 space-y-1">
            <span className="text-[11px] text-muted-foreground font-medium">HTTP API Traffic</span>
            <div className="text-base font-bold text-indigo-600 dark:text-indigo-400 font-mono tracking-tight">
              {telemetry.http?.qps?.toFixed(2) || '0.00'} QPS
            </div>
            <span className="text-[10px] text-muted-foreground font-mono block">
              {telemetry.http?.avgLatencyMs?.toFixed(1) || '0.0'} ms avg latency
            </span>
          </div>
        </div>
      )}

      {/* Tabs Navigation with Animated Gliding Slider */}
      <div className="border-b border-border">
        <nav className="flex space-x-2 overflow-x-auto pb-1" aria-label="Metrics Tabs">
          {tabs.map((tab) => {
            const Icon = tab.icon;
            const isActive = activeTab === tab.key;
            return (
              <button
                key={tab.key}
                type="button"
                onClick={() => setActiveTab(tab.key)}
                className={`relative flex items-center gap-2 px-4 py-2.5 rounded-xl text-xs font-semibold transition-colors whitespace-nowrap cursor-pointer ${
                  isActive
                    ? 'text-purple-900 dark:text-white'
                    : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised/60'
                }`}
              >
                {isActive && (
                  <motion.div
                    layoutId="activeMetricsTab"
                    className="absolute inset-0 bg-purple-500/15 dark:bg-gradient-to-r dark:from-purple-600/30 dark:via-indigo-600/30 dark:to-purple-600/20 border border-purple-500/40 dark:border-purple-500/50 rounded-xl shadow-sm -z-10"
                    transition={{ type: 'spring', stiffness: 450, damping: 35 }}
                  />
                )}
                <Icon className={`w-4 h-4 transition-colors ${isActive ? 'text-purple-600 dark:text-purple-400' : 'text-muted-foreground'}`} />
                <span>{tab.label}</span>
              </button>
            );
          })}
        </nav>
      </div>

      {/* Tab Contents with Animated Transitions */}
      {isLoading && !telemetry ? (
        <div className="flex flex-col items-center justify-center py-24 space-y-4">
          <div className="relative">
            <RefreshCw className="w-10 h-10 text-purple-600 dark:text-purple-400 animate-spin" />
            <div className="absolute inset-0 rounded-full blur-md bg-purple-500/30 animate-pulse" />
          </div>
          <p className="text-xs text-muted-foreground font-mono">Connecting to Spring Boot Actuator probes...</p>
        </div>
      ) : telemetry ? (
        <div key={activeTab} className="animate-in fade-in duration-200">
          {activeTab === 'overview' && <SystemHealthOverviewTab telemetry={telemetry} />}
          {activeTab === 'jvm' && (
            <JvmComputeTab telemetry={telemetry} onRefreshTelemetry={() => fetchTelemetry(false)} />
          )}
          {activeTab === 'database' && <DatabaseHikariTab telemetry={telemetry} />}
          {activeTab === 'storage' && <StorageFilesystemTab telemetry={telemetry} />}
          {activeTab === 'traffic' && <HttpTrafficTab telemetry={telemetry} />}
        </div>
      ) : null}

      {/* Footer Timestamp */}
      {lastRefreshed && (
        <div className="flex items-center justify-between text-[11px] text-muted-foreground font-mono pt-4 border-t border-border">
          <div className="flex items-center gap-1.5">
            <Clock className="w-3.5 h-3.5" />
            <span>Last polled: {lastRefreshed.toLocaleTimeString()}</span>
          </div>
          <span className="flex items-center gap-1.5">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
            Spring Boot Actuator Telemetry Engine
          </span>
        </div>
      )}
    </div>
  );
};
