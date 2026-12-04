import React, { useMemo, useState } from 'react';
import { Search, ShieldCheck, Users } from 'lucide-react';
import type {
  AuthMatrixStatus,
  AuthorizationRole,
  AuthorizationRule,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface AuthorizationExplorerProps {
  roles: readonly AuthorizationRole[];
  matrix: readonly AuthorizationRule[];
}

const STATUS_BADGE: Record<AuthMatrixStatus, string> = {
  ALLOWED: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40',
  DENIED: 'bg-rose-500/15 text-rose-300 border-rose-500/40',
  CONDITIONAL: 'bg-amber-500/15 text-amber-300 border-amber-500/40',
  'NOT VERIFIED': 'bg-slate-700/40 text-slate-300 border-slate-600',
  'NOT APPLICABLE': 'bg-slate-800/60 text-slate-400 border-slate-700',
};

export const AuthorizationExplorer: React.FC<AuthorizationExplorerProps> = ({
  roles,
  matrix,
}) => {
  const [search, setSearch] = useState('');

  const filteredRoles = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return roles;
    return roles.filter(
      (r) =>
        r.name.toLowerCase().includes(q) ||
        r.purpose.toLowerCase().includes(q) ||
        r.endpoints.some((e) => e.toLowerCase().includes(q))
    );
  }, [roles, search]);

  return (
    <div className="space-y-6" data-testid="stage7-authorization-explorer">
      {/* Role Catalog */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
            <Users className="h-4 w-4 text-indigo-400" />
            Role &amp; Authority Catalog ({roles.length})
          </div>
          <div className="relative min-w-[220px]">
            <Search className="pointer-events-none absolute left-3 top-2 h-3.5 w-3.5 text-slate-400" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search roles or endpoints..."
              aria-label="Search authorization roles"
              className="w-full rounded-lg border border-slate-700 bg-slate-950/80 pl-8 pr-3 py-1 text-xs text-slate-100 placeholder:text-slate-500"
            />
          </div>
        </div>

        <div className="grid gap-3 md:grid-cols-2">
          {filteredRoles.map((role) => (
            <div
              key={role.id}
              className="rounded-lg border border-slate-800 bg-slate-950/60 p-3 space-y-2"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-mono text-xs font-semibold text-indigo-300">{role.name}</span>
                <span className="rounded bg-slate-800 px-2 py-0.5 text-[10px] uppercase text-slate-300">
                  {role.scope}
                </span>
              </div>
              <p className="text-xs text-slate-300">{role.purpose}</p>
              <div className="text-xs text-slate-400">
                Checked in: <span className="font-mono text-slate-200">{role.checkedIn}</span>
              </div>
              <SourceRefList refs={role.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Authorization Matrix */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/60 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-slate-100">
          <ShieldCheck className="h-4 w-4 text-emerald-400" />
          Backend Authorization Matrix (URL + Method + Object Ownership)
        </div>
        <div className="overflow-x-auto rounded-lg border border-slate-800">
          <table className="w-full text-left text-xs">
            <thead className="bg-slate-950/80 text-slate-400">
              <tr>
                <th className="px-3 py-2">Resource / Action</th>
                <th className="px-3 py-2">Layer</th>
                <th className="px-3 py-2">Unauth</th>
                <th className="px-3 py-2">User</th>
                <th className="px-3 py-2">Member</th>
                <th className="px-3 py-2">Admin</th>
                <th className="px-3 py-2">Dev Admin</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800">
              {matrix.map((row) => (
                <tr key={row.id}>
                  <td className="px-3 py-2 text-slate-100">
                    <div className="font-medium">{row.resourceAction}</div>
                    <div className="text-[11px] text-slate-400 mt-0.5">{row.notes}</div>
                  </td>
                  <td className="px-3 py-2 font-mono text-sky-300 whitespace-nowrap">
                    {row.enforcementLayer}
                  </td>
                  {[
                    row.unauthenticated,
                    row.authenticatedUser,
                    row.projectMember,
                    row.admin,
                    row.devAdmin,
                  ].map((cell, idx) => (
                    <td key={idx} className="px-3 py-2">
                      <span
                        className={`inline-block rounded border px-1.5 py-0.5 text-[10px] font-mono ${STATUS_BADGE[cell]}`}
                      >
                        {cell}
                      </span>
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* DevAdminRoute vs Backend vs Nginx */}
      <div className="rounded-xl border border-amber-500/30 bg-amber-500/5 p-4 text-xs text-slate-300 space-y-1.5">
        <div className="font-semibold text-amber-300">
          DevAdminRoute (UI Guard) vs. Backend &amp; Nginx Enforcement
        </div>
        <p>
          `DevAdminRoute.tsx` only hides or redirects browser routes in React. Real enforcement is
          applied independently by Spring Security (`@PreAuthorize(&quot;hasAuthority(&apos;ROLE_DEV_ADMIN&apos;)&quot;)`)
          and Nginx `auth_request /api/v1/auth/verify-dev-admin`. Frontend route guards never
          protect backend endpoints.
        </p>
      </div>
    </div>
  );
};
