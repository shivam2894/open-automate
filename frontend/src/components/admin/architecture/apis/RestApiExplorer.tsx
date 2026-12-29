import React, { useMemo, useState } from 'react';
import { Filter, RotateCcw, Search } from 'lucide-react';
import {
  FRONTEND_API_MODULES,
  REST_CONTROLLERS,
  REST_ENDPOINTS,
  type ApiVerificationStatus,
  type AuthMechanismKind,
  type HttpMethod,
  type RestEndpointEntry,
  type RestFunctionalDomain,
} from '../../../../data/architecture-guide/apis';
import type { OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';
import {
  ApiCrossStageLinks,
  ApiSourceRefList,
  CopyCodeButton,
  MethodBadge,
  VerificationBadge,
} from './ApiSharedPrimitives';

interface RestApiExplorerProps {
  selectedItemId?: string | null;
  onSelectItem: (id: string | null) => void;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}

const DOMAIN_LABELS: Record<RestFunctionalDomain, string> = {
  'auth-tokens-workspace': 'Auth, Tokens & Workspace',
  'projects-git-resources': 'Projects, Git & Resources',
  'test-authoring-datasets': 'Test Authoring & Datasets',
  'suites-executions-artifacts': 'Suites, Executions & Artifacts',
  'admin-observability-grid': 'Admin, Observability & Grid',
  'infrastructure-health': 'Infrastructure & Health',
};

type DetailTab =
  | 'overview'
  | 'request'
  | 'response'
  | 'security'
  | 'implementation'
  | 'tests'
  | 'related';

export const RestApiExplorer: React.FC<RestApiExplorerProps> = ({
  selectedItemId,
  onSelectItem,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const [search, setSearch] = useState('');
  const [domainFilter, setDomainFilter] = useState<RestFunctionalDomain | 'all'>('all');
  const [methodFilter, setMethodFilter] = useState<HttpMethod | 'all'>('all');
  const [authFilter, setAuthFilter] = useState<AuthMechanismKind | 'all'>('all');
  const [statusFilter, setStatusFilter] = useState<ApiVerificationStatus | 'all'>('all');
  const [controllerFilter, setControllerFilter] = useState<string>('all');
  const [frontendUsageFilter, setFrontendUsageFilter] = useState<'all' | 'mapped' | 'unmapped'>('all');
  const [detailTab, setDetailTab] = useState<DetailTab>('overview');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return REST_ENDPOINTS.filter((ep) => {
      if (domainFilter !== 'all' && ep.domain !== domainFilter) return false;
      if (methodFilter !== 'all' && ep.method !== methodFilter && !ep.aliasMethods?.includes(methodFilter)) {
        return false;
      }
      if (authFilter !== 'all' && !ep.authMechanisms.includes(authFilter)) return false;
      if (statusFilter !== 'all' && ep.verificationStatus !== statusFilter) return false;
      if (controllerFilter !== 'all' && ep.controllerClass !== controllerFilter) return false;
      if (frontendUsageFilter === 'mapped' && ep.traceability.frontendMethods.length === 0) return false;
      if (frontendUsageFilter === 'unmapped' && ep.traceability.frontendMethods.length > 0) return false;
      if (!q) return true;
      const haystack = [
        ep.name,
        ep.path,
        ...(ep.aliasPaths ?? []),
        ep.method,
        ep.controllerClass,
        ep.handlerMethod,
        ep.purpose,
        ep.requestDto?.name ?? '',
        ep.responseDto?.name ?? '',
        ep.projectPermission ?? '',
        ...ep.traceability.frontendMethods,
        ...ep.traceability.serviceRefs,
      ]
        .join(' ')
        .toLowerCase();
      return haystack.includes(q);
    });
  }, [
    search,
    domainFilter,
    methodFilter,
    authFilter,
    statusFilter,
    controllerFilter,
    frontendUsageFilter,
  ]);

  const activeEndpoint: RestEndpointEntry | null = useMemo(() => {
    if (selectedItemId) {
      return REST_ENDPOINTS.find((e) => e.id === selectedItemId) ?? filtered[0] ?? null;
    }
    return filtered[0] ?? null;
  }, [selectedItemId, filtered]);

  const resetFilters = () => {
    setSearch('');
    setDomainFilter('all');
    setMethodFilter('all');
    setAuthFilter('all');
    setStatusFilter('all');
    setControllerFilter('all');
    setFrontendUsageFilter('all');
  };

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border bg-card p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Filter className="h-4 w-4 text-cyan" aria-hidden="true" />
            <span className="text-xs font-semibold text-foreground">
              REST API Catalog ({filtered.length} / {REST_ENDPOINTS.length} handler mappings across {REST_CONTROLLERS.length} controllers)
            </span>
          </div>
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex items-center gap-1 rounded-lg border border-border bg-background/70 px-2.5 py-1 font-mono text-[11px] text-muted-foreground hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            <RotateCcw className="h-3 w-3" aria-hidden="true" />
            <span>Reset Filters</span>
          </button>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 lg:grid-cols-7 gap-2">
          <label className="relative md:col-span-2">
            <span className="sr-only">Search REST endpoints</span>
            <Search className="pointer-events-none absolute left-2.5 top-2.5 h-3.5 w-3.5 text-muted-foreground" aria-hidden="true" />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search path, controller, DTO, service..."
              className="w-full rounded-lg border border-border bg-background/80 pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
          </label>

          <select
            aria-label="Filter by domain"
            value={domainFilter}
            onChange={(e) => setDomainFilter(e.target.value as RestFunctionalDomain | 'all')}
            className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Domains</option>
            {Object.entries(DOMAIN_LABELS).map(([k, v]) => (
              <option key={k} value={k}>{v}</option>
            ))}
          </select>

          <select
            aria-label="Filter by HTTP method"
            value={methodFilter}
            onChange={(e) => setMethodFilter(e.target.value as HttpMethod | 'all')}
            className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Methods</option>
            {(['GET', 'POST', 'PUT', 'PATCH', 'DELETE'] as const).map((m) => (
              <option key={m} value={m}>{m}</option>
            ))}
          </select>

          <select
            aria-label="Filter by authentication"
            value={authFilter}
            onChange={(e) => setAuthFilter(e.target.value as AuthMechanismKind | 'all')}
            className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Auth</option>
            <option value="session-csrf">Session + CSRF</option>
            <option value="pat-token">PAT (oat_p_*)</option>
            <option value="service-account-token">Service Account (oat_s_*)</option>
            <option value="public">Public (permitAll)</option>
            <option value="webhook-secret">Webhook Secret</option>
          </select>

          <select
            aria-label="Filter by controller"
            value={controllerFilter}
            onChange={(e) => setControllerFilter(e.target.value)}
            className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Controllers</option>
            {REST_CONTROLLERS.map((c) => (
              <option key={c.id} value={c.className}>{c.className}</option>
            ))}
          </select>

          <select
            aria-label="Filter by verification status"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as ApiVerificationStatus | 'all')}
            className="rounded-lg border border-border bg-background/80 px-2.5 py-1.5 text-xs text-foreground"
          >
            <option value="all">All Statuses</option>
            <option value="verified">Verified</option>
            <option value="partially-verified">Partially Verified</option>
          </select>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-[11px] text-muted-foreground">
          <span>Frontend usage:</span>
          {(['all', 'mapped', 'unmapped'] as const).map((val) => (
            <button
              key={val}
              type="button"
              onClick={() => setFrontendUsageFilter(val)}
              className={`rounded px-2 py-0.5 font-mono text-[10px] border ${
                frontendUsageFilter === val
                  ? 'border-cyan/40 bg-cyan/15 text-cyan'
                  : 'border-border bg-background/60 text-muted-foreground'
              }`}
            >
              {val === 'all' ? 'All' : val === 'mapped' ? 'Has Frontend Caller' : 'No Caller Mapped'}
            </button>
          ))}
          <span className="ml-auto font-mono text-[10px]">
            Frontend Modules: {FRONTEND_API_MODULES.map((m) => `${m.filePath.split('/').pop()} (${m.functionCount})`).join(' · ')}
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 rounded-xl border border-border bg-card overflow-hidden">
          <div className="max-h-[560px] overflow-y-auto divide-y divide-border/60">
            {filtered.length === 0 ? (
              <div className="p-6 text-center text-xs text-muted-foreground">
                No REST endpoints match the active filters.
              </div>
            ) : (
              filtered.map((ep) => {
                const isSelected = activeEndpoint?.id === ep.id;
                return (
                  <button
                    key={ep.id}
                    type="button"
                    onClick={() => onSelectItem(ep.id)}
                    className={`w-full text-left px-3.5 py-2.5 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                      isSelected ? 'bg-cyan/10 border-l-2 border-l-cyan' : 'hover:bg-muted/30'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-2 min-w-0">
                        <MethodBadge method={ep.method} />
                        <span className="truncate font-mono text-[11px] text-foreground">{ep.path}</span>
                      </div>
                      <VerificationBadge status={ep.verificationStatus} />
                    </div>
                    <div className="mt-1 flex items-center justify-between gap-2 text-[11px] text-muted-foreground">
                      <span className="truncate font-medium text-foreground/85">{ep.name}</span>
                      <span className="shrink-0 font-mono text-[10px]">{ep.controllerClass}</span>
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border bg-card p-4">
          {activeEndpoint ? (
            <div className="space-y-4">
              <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border/70 pb-3">
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <MethodBadge method={activeEndpoint.method} />
                    <code className="font-mono text-xs text-foreground break-all">
                      {activeEndpoint.path}
                    </code>
                    <VerificationBadge status={activeEndpoint.verificationStatus} />
                  </div>
                  <h4 className="text-sm font-semibold text-foreground">{activeEndpoint.name}</h4>
                  <p className="text-xs text-muted-foreground">{activeEndpoint.purpose}</p>
                </div>
              </div>

              <div className="flex flex-wrap gap-1 border-b border-border/70 pb-2" role="tablist" aria-label="Endpoint detail sections">
                {(
                  [
                    ['overview', 'Overview'],
                    ['request', 'Request'],
                    ['response', 'Response'],
                    ['security', 'Security'],
                    ['implementation', 'Implementation'],
                    ['tests', 'Tests'],
                    ['related', 'Related Architecture'],
                  ] as const
                ).map(([id, label]) => (
                  <button
                    key={id}
                    type="button"
                    role="tab"
                    aria-selected={detailTab === id}
                    onClick={() => setDetailTab(id)}
                    className={`rounded-md px-2.5 py-1 font-mono text-[11px] transition-colors ${
                      detailTab === id
                        ? 'bg-primary text-primary-foreground font-semibold'
                        : 'text-muted-foreground hover:text-foreground'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>

              {detailTab === 'overview' && (
                <div className="space-y-3 text-xs">
                  <dl className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                      <dt className="font-mono text-[10px] text-muted-foreground uppercase">Domain</dt>
                      <dd className="mt-0.5 font-medium text-foreground">{DOMAIN_LABELS[activeEndpoint.domain]}</dd>
                    </div>
                    <div className="rounded-lg border border-border/70 bg-background/50 p-2.5">
                      <dt className="font-mono text-[10px] text-muted-foreground uppercase">Controller & Handler</dt>
                      <dd className="mt-0.5 font-mono text-foreground">
                        {activeEndpoint.controllerClass}.{activeEndpoint.handlerMethod}
                      </dd>
                    </div>
                  </dl>
                  {activeEndpoint.overloadedMappingNote && (
                    <div className="rounded-lg border border-amber-500/35 bg-amber-500/10 p-2.5 text-[11px] text-amber-800 dark:text-amber-200">
                      {activeEndpoint.overloadedMappingNote}
                      {activeEndpoint.aliasPaths && ` Alias paths: ${activeEndpoint.aliasPaths.join(', ')}`}
                    </div>
                  )}
                  {activeEndpoint.safeExample && (
                    <div className="rounded-lg border border-border/70 bg-background/70 p-3 space-y-2">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono text-[11px] font-semibold text-cyan">
                          {activeEndpoint.safeExample.title}
                        </span>
                        <CopyCodeButton text={activeEndpoint.safeExample.requestSnippet} label="Copy curl" />
                      </div>
                      <pre className="overflow-x-auto font-mono text-[11px] text-foreground whitespace-pre-wrap">
                        {activeEndpoint.safeExample.requestSnippet}
                      </pre>
                    </div>
                  )}
                </div>
              )}

              {detailTab === 'request' && (
                <div className="space-y-3 text-xs">
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Request Contract</div>
                    <div className="font-mono text-foreground">
                      {activeEndpoint.requestDto ? `${activeEndpoint.requestDto.name} (${activeEndpoint.requestDto.location})` : 'No request body'}
                    </div>
                  </div>
                  {activeEndpoint.pathVariables && activeEndpoint.pathVariables.length > 0 && (
                    <div className="rounded-lg border border-border/70 bg-background/50 p-3">
                      <div className="font-mono text-[10px] uppercase text-muted-foreground">Path Variables</div>
                      <div className="mt-1 font-mono text-foreground">{activeEndpoint.pathVariables.join(', ')}</div>
                    </div>
                  )}
                  {activeEndpoint.queryParams && activeEndpoint.queryParams.length > 0 && (
                    <div className="rounded-lg border border-border/70 bg-background/50 p-3">
                      <div className="font-mono text-[10px] uppercase text-muted-foreground">Query Parameters</div>
                      <div className="mt-1 font-mono text-foreground">{activeEndpoint.queryParams.join(', ')}</div>
                    </div>
                  )}
                  {activeEndpoint.requestDto?.fields && (
                    <table className="w-full text-left border-collapse border border-border/70 text-[11px]">
                      <thead className="bg-muted/40 font-mono text-[10px] uppercase text-muted-foreground">
                        <tr>
                          <th className="p-2 border-b border-border/70">Field</th>
                          <th className="p-2 border-b border-border/70">Type</th>
                          <th className="p-2 border-b border-border/70">Required</th>
                          <th className="p-2 border-b border-border/70">Constraint</th>
                        </tr>
                      </thead>
                      <tbody>
                        {activeEndpoint.requestDto.fields.map((f) => (
                          <tr key={f.name} className="border-b border-border/50">
                            <td className="p-2 font-mono text-foreground">{f.name}</td>
                            <td className="p-2 font-mono text-cyan">{f.type}</td>
                            <td className="p-2">{f.required ? 'Yes' : 'Optional'}</td>
                            <td className="p-2 font-mono text-muted-foreground">{f.validationConstraint ?? '—'}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  )}
                </div>
              )}

              {detailTab === 'response' && (
                <div className="space-y-3 text-xs">
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Response Type</div>
                    <div className="mt-1 font-mono text-foreground">{activeEndpoint.responseDto?.name ?? 'Void'}</div>
                  </div>
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Mapped HTTP Error Statuses</div>
                    <div className="mt-1.5 flex flex-wrap gap-1.5">
                      {activeEndpoint.errorStatuses.map((s) => (
                        <span key={s} className="rounded border border-border bg-card px-2 py-0.5 font-mono text-[11px]">
                          HTTP {s}
                        </span>
                      ))}
                    </div>
                  </div>
                </div>
              )}

              {detailTab === 'security' && (
                <div className="space-y-3 text-xs">
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Authorization Rule</div>
                    <div className="font-mono text-foreground">{activeEndpoint.authorizationRule}</div>
                  </div>
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Authentication Mechanisms</div>
                    <div className="flex flex-wrap gap-1.5 mt-1">
                      {activeEndpoint.authMechanisms.map((a) => (
                        <span key={a} className="rounded border border-emerald/30 bg-emerald/10 px-2 py-0.5 font-mono text-[10px] text-emerald">
                          {a}
                        </span>
                      ))}
                    </div>
                  </div>
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">Project Permission</div>
                    <div className="font-mono text-foreground">
                      {activeEndpoint.projectPermission ?? 'Not project-scoped / enforced in service'}
                    </div>
                  </div>
                </div>
              )}

              {detailTab === 'implementation' && (
                <div className="space-y-3 text-xs">
                  <div className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-2">
                    <div className="font-mono text-[10px] uppercase text-muted-foreground">
                      End-to-End Traceability Chain
                    </div>
                    <div className="space-y-1.5 font-mono text-[11px]">
                      <div>
                        <span className="text-muted-foreground">Frontend: </span>
                        {activeEndpoint.traceability.frontendMethods.length > 0
                          ? activeEndpoint.traceability.frontendMethods.join(', ')
                          : 'No frontend caller mapped in current metadata'}
                      </div>
                      <div>
                        <span className="text-muted-foreground">Controller: </span>
                        {activeEndpoint.controllerClass}.{activeEndpoint.handlerMethod}
                      </div>
                      <div>
                        <span className="text-muted-foreground">Service: </span>
                        {activeEndpoint.traceability.serviceRefs.length > 0
                          ? activeEndpoint.traceability.serviceRefs.join(', ')
                          : 'Not mapped at endpoint level in current metadata'}
                      </div>
                      <div>
                        <span className="text-muted-foreground">Repository / DB: </span>
                        {activeEndpoint.traceability.databaseTables.length > 0
                          ? `${activeEndpoint.traceability.repositoryRefs.join(', ')} -> ${activeEndpoint.traceability.databaseTables.join(', ')}`
                          : 'Not mapped at endpoint level in current metadata'}
                      </div>
                    </div>
                  </div>
                  <ApiSourceRefList
                    refs={[activeEndpoint.handlerSourceRef, activeEndpoint.controllerSourceRef]}
                    title="Controller & Handler Source"
                  />
                </div>
              )}

              {detailTab === 'tests' && (
                <ApiSourceRefList
                  refs={activeEndpoint.traceability.testRefs}
                  title="Backend & Security Tests"
                />
              )}

              {detailTab === 'related' && (
                <ApiCrossStageLinks
                  links={activeEndpoint.crossStageLinks}
                  onOpenStage={onOpenStage}
                  onOpenArchitectureComponent={onOpenArchitectureComponent}
                  onOpenDecisions={onOpenDecisions}
                  onOpenTroubleshooting={onOpenTroubleshooting}
                />
              )}
            </div>
          ) : (
            <div className="p-8 text-center text-xs text-muted-foreground">
              Select a REST endpoint from the list to inspect its contract and traceability.
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
