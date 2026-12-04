import React from 'react';
import { Network, Server } from 'lucide-react';
import type { NginxRouteRule } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface InfrastructureSecurityExplorerProps {
  routes: readonly NginxRouteRule[];
}

export const InfrastructureSecurityExplorer: React.FC<InfrastructureSecurityExplorerProps> = ({
  routes,
}) => {
  return (
    <div className="space-y-6" data-testid="stage7-infra-explorer">
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-2">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <Network className="h-4 w-4 text-orange-400" />
          Nginx Reverse-Proxy &amp; Docker Network Boundaries
        </div>
        <p className="text-xs text-slate-300 leading-relaxed">
          Canonical ingress (`docker/nginx/conf.d/default.conf`) terminates TLSv1.2/1.3, enforces
          security headers (`nosniff`, `SAMEORIGIN`, `frame-ancestors`), blocks `/actuator/*`
          (except health) and `/api/v1/incidents/webhook`, and gates `/grafana/`, `/rabbitmq/`, and
          `/portainer/` via `auth_request /api/v1/auth/verify-dev-admin`.
        </p>
      </div>

      <div className="space-y-3">
        {routes.map((r) => (
          <div
            key={r.id}
            className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-2 text-xs"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Server className="h-4 w-4 text-sky-400" />
                <span className="font-mono text-sm font-semibold text-sky-300">
                  {r.routePattern}
                </span>
                <span className="text-slate-400">→ {r.upstreamTarget}</span>
              </div>
              <span className="rounded-full border border-slate-700 bg-slate-800 px-2.5 py-0.5 text-[11px] text-amber-300">
                {r.status}
              </span>
            </div>
            <div className="text-slate-300">Auth Guard: {r.authGuard}</div>
            <div className="text-slate-300">Headers: {r.headerSanitization}</div>
            <div className="text-amber-300/90">Host Port Exposure: {r.publishedPortExposure}</div>
            <div className="text-slate-400">{r.notes}</div>
            <SourceRefList refs={[r.sourceRef]} />
          </div>
        ))}
      </div>
    </div>
  );
};
