import React from 'react';
import {
  Globe,
  Zap,
  Clock,
  BarChart3,
  Sparkles,
} from 'lucide-react';
import { SystemTelemetryResponse } from '../../../types/metrics';
import { TimeseriesChart } from './TimeseriesChart';

interface HttpTrafficTabProps {
  telemetry: SystemTelemetryResponse;
}

export const HttpTrafficTab: React.FC<HttpTrafficTabProps> = ({ telemetry }) => {
  const http = telemetry.http;
  const total = http?.totalRequests || 0;

  const s2xx = http?.status2xx || 0;
  const s3xx = http?.status3xx || 0;
  const s4xx = http?.status4xx || 0;
  const s5xx = http?.status5xx || 0;

  const pct2xx = total > 0 ? (s2xx / total) * 100 : 100;
  const pct3xx = total > 0 ? (s3xx / total) * 100 : 0;
  const pct4xx = total > 0 ? (s4xx / total) * 100 : 0;
  const pct5xx = total > 0 ? (s5xx / total) * 100 : 0;

  const getMethodBadgeClass = (method: string) => {
    switch (method?.toUpperCase()) {
      case 'GET':
        return 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30';
      case 'POST':
        return 'bg-sky-500/10 text-sky-400 border-sky-500/30';
      case 'PUT':
        return 'bg-amber-500/10 text-amber-400 border-amber-500/30';
      case 'DELETE':
        return 'bg-rose-500/10 text-rose-400 border-rose-500/30';
      default:
        return 'bg-surface-raised text-foreground/85 border-border';
    }
  };

  return (
    <div className="space-y-6">
      {/* Top HTTP KPI Ribbon */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-5 gap-4">
        {/* Total Requests */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-sky-500/30 rounded-2xl p-4 space-y-2 transition-all duration-300">
          <div className="flex items-center gap-2 text-muted-foreground text-xs">
            <Globe className="w-3.5 h-3.5 text-sky-400" />
            <span>Total Requests</span>
          </div>
          <div className="text-xl font-bold text-foreground font-mono">
            {total.toLocaleString()}
          </div>
          <div className="text-[11px] text-muted-foreground">Since application startup</div>
        </div>

        {/* QPS Throughput */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-emerald-500/30 rounded-2xl p-4 space-y-2 transition-all duration-300">
          <div className="flex items-center gap-2 text-muted-foreground text-xs">
            <Zap className="w-3.5 h-3.5 text-emerald-400" />
            <span>Throughput (QPS)</span>
          </div>
          <div className="text-xl font-bold text-emerald-400 font-mono">
            {http?.qps?.toFixed(2) || '0.00'} <span className="text-xs font-normal text-muted-foreground">req/s</span>
          </div>
          <div className="text-[11px] text-muted-foreground">Estimated throughput rate</div>
        </div>

        {/* Avg Latency */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-purple-500/30 rounded-2xl p-4 space-y-2 transition-all duration-300">
          <div className="flex items-center gap-2 text-muted-foreground text-xs">
            <Clock className="w-3.5 h-3.5 text-purple-400" />
            <span>Avg Response Time</span>
          </div>
          <div className="text-xl font-bold text-purple-400 font-mono">
            {http?.avgLatencyMs?.toFixed(1) || '0.0'} <span className="text-xs font-normal text-muted-foreground">ms</span>
          </div>
          <div className="text-[11px] text-muted-foreground">Mean request execution</div>
        </div>

        {/* P95 Latency */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-indigo-500/30 rounded-2xl p-4 space-y-2 transition-all duration-300">
          <div className="flex items-center gap-2 text-muted-foreground text-xs">
            <Clock className="w-3.5 h-3.5 text-indigo-400" />
            <span>P95 Latency</span>
          </div>
          <div className="text-xl font-bold text-indigo-400 font-mono">
            {http?.p95LatencyMs?.toFixed(1) || '0.0'} <span className="text-xs font-normal text-muted-foreground">ms</span>
          </div>
          <div className="text-[11px] text-muted-foreground">95th percentile latency</div>
        </div>

        {/* Max Latency */}
        <div className="bg-card/85 backdrop-blur-md border border-border/70 hover:border-amber-500/30 rounded-2xl p-4 space-y-2 transition-all duration-300">
          <div className="flex items-center gap-2 text-muted-foreground text-xs">
            <Clock className="w-3.5 h-3.5 text-amber-400" />
            <span>Max Recorded</span>
          </div>
          <div className="text-xl font-bold text-amber-400 font-mono">
            {http?.maxLatencyMs?.toFixed(1) || '0.0'} <span className="text-xs font-normal text-muted-foreground">ms</span>
          </div>
          <div className="text-[11px] text-muted-foreground">Peak observed duration</div>
        </div>
      </div>

      {/* HTTP Status Code Spectrum */}
      <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 shadow-xl">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <BarChart3 className="w-4 h-4 text-purple-400" />
            <h4 className="text-xs font-semibold text-foreground">HTTP Status Code Distribution</h4>
          </div>
          <span className="text-xs font-mono text-muted-foreground">
            {total.toLocaleString()} Responses Sampled
          </span>
        </div>

        {/* Proportional Segmented Progress Bar */}
        <div className="space-y-1.5">
          <div className="w-full h-3 rounded-full bg-surface overflow-hidden border border-border flex shadow-inner">
            <div
              className="h-full bg-emerald-500 transition-all duration-700"
              style={{ width: `${pct2xx}%` }}
              title={`2xx Success: ${s2xx} (${pct2xx.toFixed(1)}%)`}
            />
            <div
              className="h-full bg-sky-500 transition-all duration-700"
              style={{ width: `${pct3xx}%` }}
              title={`3xx Redirect: ${s3xx} (${pct3xx.toFixed(1)}%)`}
            />
            <div
              className="h-full bg-amber-500 transition-all duration-700"
              style={{ width: `${pct4xx}%` }}
              title={`4xx Client Error: ${s4xx} (${pct4xx.toFixed(1)}%)`}
            />
            <div
              className="h-full bg-rose-500 transition-all duration-700"
              style={{ width: `${pct5xx}%` }}
              title={`5xx Server Error: ${s5xx} (${pct5xx.toFixed(1)}%)`}
            />
          </div>
        </div>

        <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
          <div className="p-3 rounded-xl bg-surface/80 border border-emerald-500/30 hover:border-emerald-500/60 transition-colors">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-emerald-400">2xx Success</span>
              <span className="text-[10px] font-mono text-muted-foreground">{pct2xx.toFixed(1)}%</span>
            </div>
            <div className="text-lg font-bold text-foreground font-mono mt-1">
              {s2xx.toLocaleString()}
            </div>
          </div>

          <div className="p-3 rounded-xl bg-surface/80 border border-sky-500/30 hover:border-sky-500/60 transition-colors">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-sky-400">3xx Redirect</span>
              <span className="text-[10px] font-mono text-muted-foreground">{pct3xx.toFixed(1)}%</span>
            </div>
            <div className="text-lg font-bold text-foreground font-mono mt-1">
              {s3xx.toLocaleString()}
            </div>
          </div>

          <div className="p-3 rounded-xl bg-surface/80 border border-amber-500/30 hover:border-amber-500/60 transition-colors">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-amber-400">4xx Client Error</span>
              <span className="text-[10px] font-mono text-muted-foreground">{pct4xx.toFixed(1)}%</span>
            </div>
            <div className="text-lg font-bold text-foreground font-mono mt-1">
              {s4xx.toLocaleString()}
            </div>
          </div>

          <div className="p-3 rounded-xl bg-surface/80 border border-rose-500/30 hover:border-rose-500/60 transition-colors">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-rose-400">5xx Server Error</span>
              <span className="text-[10px] font-mono text-muted-foreground">{pct5xx.toFixed(1)}%</span>
            </div>
            <div className="text-lg font-bold text-foreground font-mono mt-1">
              {s5xx.toLocaleString()}
            </div>
          </div>
        </div>
      </div>

      {/* Top Endpoints Table */}
      <div className="bg-card/85 backdrop-blur-md border border-border/70 rounded-2xl p-5 space-y-4 shadow-xl">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Sparkles className="w-4 h-4 text-purple-400" />
            <h4 className="text-xs font-semibold text-foreground">
              Top Active REST Endpoints
            </h4>
          </div>
          <span className="text-xs text-muted-foreground font-mono">
            {http?.topEndpoints?.length || 0} Endpoints Monitored
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs font-mono">
            <thead>
              <tr className="border-b border-border/70 text-muted-foreground text-[11px]">
                <th className="pb-3 font-medium">METHOD</th>
                <th className="pb-3 font-medium">URI Endpoint</th>
                <th className="pb-3 font-medium text-right">TOTAL INVOCATIONS</th>
                <th className="pb-3 font-medium text-right">MEAN DURATION</th>
                <th className="pb-3 font-medium text-right">PERFORMANCE</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/60">
              {http?.topEndpoints && http.topEndpoints.length > 0 ? (
                http.topEndpoints.map((ep, idx) => {
                  const isFast = ep.avgDurationMs < 20;
                  const isModerate = ep.avgDurationMs < 100;

                  return (
                    <tr key={idx} className="hover:bg-surface-raised/80 transition-colors group">
                      <td className="py-3">
                        <span
                          className={`px-2 py-0.5 rounded text-[10px] font-bold border ${getMethodBadgeClass(
                            ep.method
                          )}`}
                        >
                          {ep.method}
                        </span>
                      </td>
                      <td className="py-3 text-foreground font-semibold group-hover:text-purple-700 dark:text-purple-300 transition-colors">
                        {ep.uri}
                      </td>
                      <td className="py-3 text-right text-foreground/85">
                        {ep.count.toLocaleString()}
                      </td>
                      <td className="py-3 text-right text-foreground/85">
                        {ep.avgDurationMs.toFixed(1)} ms
                      </td>
                      <td className="py-3 text-right">
                        <span
                          className={`px-2 py-0.5 rounded-full text-[10px] font-bold uppercase tracking-wider border ${
                            isFast
                              ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                              : isModerate
                              ? 'bg-sky-500/10 text-sky-400 border-sky-500/30'
                              : 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                          }`}
                        >
                          {isFast ? 'FAST' : isModerate ? 'MODERATE' : 'SLOW'}
                        </span>
                      </td>
                    </tr>
                  );
                })
              ) : (
                <tr>
                  <td colSpan={5} className="py-6 text-center text-muted-foreground text-xs">
                    No endpoint traffic recorded yet.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* HTTP QPS Timeseries Chart */}
      <TimeseriesChart
        title="HTTP Traffic Throughput (QPS)"
        subtitle="Live request volume sampled every 5s"
        data={telemetry.history || []}
        height={220}
        series={[
          {
            key: 'qps',
            label: 'Request Throughput (QPS)',
            color: '#818cf8',
            unit: ' req/s',
            maxValue: 5,
          },
        ]}
      />
    </div>
  );
};
