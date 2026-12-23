import React, { useEffect, useState } from 'react';
import {
  Server,
  Network,
  Laptop,
  CheckCircle2,
  Clock,
  WifiOff,
  ShieldOff,
  AlertTriangle,
  RefreshCw,
  ExternalLink,
  Eye,
} from 'lucide-react';
import { BrowserEngine, ExecutionTarget, LocalAgentSummary } from '../../types';
import {
  fetchLocalAgents,
  getLocalAgentFriendlyStatus,
} from '../../api/localAgents';

interface ExecutionTargetSelectorProps {
  executionTarget: ExecutionTarget;
  targetWorkerId?: string;
  headless?: boolean;
  browserEngine?: BrowserEngine;
  isSuiteMode?: boolean;
  agentsOverride?: LocalAgentSummary[];
  onChange: (updates: {
    executionTarget: ExecutionTarget;
    distributed: boolean;
    targetWorkerId?: string;
    headless?: boolean;
  }) => void;
  onManageLocalAgents?: () => void;
}

export const ExecutionTargetSelector: React.FC<ExecutionTargetSelectorProps> = ({
  executionTarget,
  targetWorkerId,
  headless,
  browserEngine = 'CHROMIUM',
  isSuiteMode = false,
  agentsOverride,
  onChange,
  onManageLocalAgents,
}) => {
  const [agents, setAgents] = useState<LocalAgentSummary[]>(agentsOverride ?? []);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);

  const loadAgents = async () => {
    if (agentsOverride) {
      setAgents(agentsOverride);
      return;
    }
    setLoading(true);
    setLoadError(null);
    try {
      const list = await fetchLocalAgents();
      setAgents(Array.isArray(list) ? list : []);
    } catch (err) {
      setLoadError(err instanceof Error ? err.message : 'Unable to load Local Agents');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (agentsOverride) {
      setAgents(agentsOverride);
      return;
    }
    if (executionTarget === 'PERSONAL_AGENT') {
      void loadAgents();
    }
  }, [executionTarget, agentsOverride]);

  const eligibleAgents = agents.filter((a) => getLocalAgentFriendlyStatus(a).eligible);
  const selectedAgent =
    agents.find((a) => a.workerId === targetWorkerId) ||
    (eligibleAgents.length > 0 ? eligibleAgents[0] : undefined);

  useEffect(() => {
    if (executionTarget !== 'PERSONAL_AGENT' || loading || agents.length === 0) {
      return;
    }
    const matchesExisting = Boolean(targetWorkerId && agents.some((a) => a.workerId === targetWorkerId));
    if (!matchesExisting && eligibleAgents.length > 0 && eligibleAgents[0].workerId !== targetWorkerId) {
      onChange({
        executionTarget: 'PERSONAL_AGENT',
        distributed: true,
        targetWorkerId: eligibleAgents[0].workerId,
        headless: headless ?? false,
      });
    }
  }, [executionTarget, loading, agents, targetWorkerId, eligibleAgents, headless, onChange]);

  const selectedAgentBrowserMismatch =
    executionTarget === 'PERSONAL_AGENT' &&
    selectedAgent &&
    Array.isArray(selectedAgent.browserCapabilities) &&
    selectedAgent.browserCapabilities.length > 0 &&
    !selectedAgent.browserCapabilities.some(
      (c) => (c.browserEngine || '').toUpperCase() === browserEngine
    );

  const handleSelectTarget = (target: ExecutionTarget) => {
    if (target === 'LOCAL_ENGINE') {
      onChange({
        executionTarget: 'LOCAL_ENGINE',
        distributed: false,
        targetWorkerId: undefined,
      });
      return;
    }
    if (target === 'DISTRIBUTED_GRID') {
      onChange({
        executionTarget: 'DISTRIBUTED_GRID',
        distributed: true,
        targetWorkerId: undefined,
      });
      return;
    }
    const autoAgent =
      eligibleAgents.find((a) => a.workerId === targetWorkerId) || eligibleAgents[0];
    onChange({
      executionTarget: 'PERSONAL_AGENT',
      distributed: true,
      targetWorkerId: autoAgent?.workerId,
      headless: headless ?? false,
    });
  };

  return (
    <div className="space-y-3" data-testid="execution-target-selector">
      <div className="flex items-center justify-between gap-2">
        <span className="text-xs font-bold uppercase tracking-wider text-muted-foreground">
          Execution Target
        </span>
        <span
          className={`text-[11px] font-mono px-2 py-0.5 rounded border ${
            executionTarget === 'PERSONAL_AGENT'
              ? 'bg-sky-500/10 text-sky-700 dark:text-sky-300 border-sky-500/30'
              : executionTarget === 'DISTRIBUTED_GRID'
                ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                : 'bg-surface-raised text-foreground border-border'
          }`}
        >
          {executionTarget === 'PERSONAL_AGENT'
            ? 'MY LOCAL PC'
            : executionTarget === 'DISTRIBUTED_GRID'
              ? 'DISTRIBUTED GRID'
              : 'LOCAL ENGINE'}
        </span>
      </div>

      {/* 3-Target Cards */}
      <div
        role="radiogroup"
        aria-label="Execution Target"
        className="grid grid-cols-1 sm:grid-cols-3 gap-2.5"
      >
        <button
          type="button"
          role="radio"
          aria-checked={executionTarget === 'LOCAL_ENGINE'}
          onClick={() => handleSelectTarget('LOCAL_ENGINE')}
          className={`flex flex-col text-left p-3 rounded-xl border transition-[border-color,background-color,transform] duration-150 active:scale-[0.98] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400 ${
            executionTarget === 'LOCAL_ENGINE'
              ? 'bg-surface-raised border-sky-500 text-foreground ring-1 ring-sky-500'
              : 'bg-surface border-border text-foreground/85 hover:bg-surface-raised hover:border-border'
          }`}
        >
          <div className="flex items-center justify-between w-full mb-1">
            <span className="text-xs font-semibold flex items-center gap-1.5">
              <Server className="w-3.5 h-3.5 text-muted-foreground" />
              Local Engine
            </span>
          </div>
          <span className="text-[11px] text-muted-foreground leading-snug">
            Run tests using the OpenAutomate server.
          </span>
        </button>

        <button
          type="button"
          role="radio"
          aria-checked={executionTarget === 'DISTRIBUTED_GRID'}
          onClick={() => handleSelectTarget('DISTRIBUTED_GRID')}
          className={`flex flex-col text-left p-3 rounded-xl border transition-[border-color,background-color,transform] duration-150 active:scale-[0.98] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400 ${
            executionTarget === 'DISTRIBUTED_GRID'
              ? 'bg-emerald-500/10 dark:bg-emerald-950/40 border-emerald-500 text-foreground ring-1 ring-emerald-500'
              : 'bg-surface border-border text-foreground/85 hover:bg-surface-raised hover:border-border'
          }`}
        >
          <div className="flex items-center justify-between w-full mb-1">
            <span className="text-xs font-semibold flex items-center gap-1.5">
              <Network className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
              Distributed Grid
            </span>
          </div>
          <span className="text-[11px] text-muted-foreground leading-snug">
            Run tests using available shared execution workers.
          </span>
        </button>

        <button
          type="button"
          role="radio"
          aria-checked={executionTarget === 'PERSONAL_AGENT'}
          onClick={() => handleSelectTarget('PERSONAL_AGENT')}
          className={`flex flex-col text-left p-3 rounded-xl border transition-[border-color,background-color,transform] duration-150 active:scale-[0.98] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-400 ${
            executionTarget === 'PERSONAL_AGENT'
              ? 'bg-sky-500/10 dark:bg-sky-950/50 border-sky-500 text-foreground ring-1 ring-sky-500'
              : 'bg-surface border-border text-foreground/85 hover:bg-surface-raised hover:border-border'
          }`}
        >
          <div className="flex items-center justify-between w-full mb-1">
            <span className="text-xs font-semibold flex items-center gap-1.5">
              <Laptop className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400" />
              My Local PC
            </span>
          </div>
          <span className="text-[11px] text-muted-foreground leading-snug">
            Run tests using one of your connected computers.
          </span>
        </button>
      </div>

      {/* Personal Agent Selection Panel */}
      {executionTarget === 'PERSONAL_AGENT' && (
        <div className="p-3.5 rounded-xl bg-[var(--surface-card-muted)] border border-border space-y-3">
          <div className="flex items-center justify-between gap-2">
            <span className="text-xs font-semibold text-foreground">
              Select Connected Computer
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => void loadAgents()}
                disabled={loading}
                className="inline-flex items-center gap-1 text-[11px] text-foreground/85 hover:text-foreground px-2 py-1 rounded-md bg-surface border border-border transition-colors"
                aria-label="Refresh connected computers"
              >
                <RefreshCw className={`w-3 h-3 ${loading ? 'animate-spin' : ''}`} />
                Refresh
              </button>
              {onManageLocalAgents && (
                <button
                  type="button"
                  onClick={onManageLocalAgents}
                  className="inline-flex items-center gap-1 text-[11px] text-sky-700 dark:text-sky-300 hover:underline px-2 py-1 rounded-md bg-sky-500/10 border border-sky-500/30 transition-colors"
                >
                  Manage Local Agents
                  <ExternalLink className="w-3 h-3" />
                </button>
              )}
            </div>
          </div>

          {loadError && (
            <div
              role="alert"
              className="flex items-start gap-2 p-2.5 rounded-lg bg-rose-500/10 border border-rose-500/30 text-xs text-rose-700 dark:text-rose-200"
            >
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-rose-600 dark:text-rose-400" />
              <span>{loadError}</span>
            </div>
          )}

          {!loading && !loadError && agents.length === 0 && (
            <div className="p-3 rounded-lg bg-surface border border-border text-xs text-muted-foreground space-y-1.5">
              <p className="font-medium text-foreground">No paired computers found</p>
              <p className="text-muted-foreground">
                Pair your computer in Local Agents to run tests on your own machine and local network.
              </p>
            </div>
          )}

          {!loading && agents.length > 0 && eligibleAgents.length === 0 && (
            <div
              role="alert"
              className="flex items-start gap-2 p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-xs text-amber-800 dark:text-amber-200"
            >
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-600 dark:text-amber-400" />
              <span>
                No connected computers are currently online. Start the Local Agent on your PC and click Refresh.
              </span>
            </div>
          )}

          {agents.length > 0 && (
            <div className="space-y-1.5" role="listbox" aria-label="Paired Personal Agents">
              {agents.map((agent) => {
                const st = getLocalAgentFriendlyStatus(agent);
                const isSelected = selectedAgent?.workerId === agent.workerId && st.eligible;
                return (
                  <button
                    key={agent.workerId}
                    type="button"
                    role="option"
                    aria-selected={isSelected}
                    disabled={!st.eligible}
                    onClick={() =>
                      onChange({
                        executionTarget: 'PERSONAL_AGENT',
                        distributed: true,
                        targetWorkerId: agent.workerId,
                        headless: headless ?? false,
                      })
                    }
                    className={`w-full flex items-center justify-between gap-3 p-2.5 rounded-lg border text-left transition-colors ${
                      !st.eligible
                        ? 'opacity-55 cursor-not-allowed bg-surface/60 border-border text-muted-foreground'
                        : isSelected
                          ? 'bg-sky-500/10 dark:bg-sky-950/60 border-sky-500 text-foreground'
                          : 'bg-surface border-border text-foreground hover:border-border/80'
                    }`}
                  >
                    <div className="min-w-0">
                      <div className="text-xs font-semibold truncate">{agent.displayName}</div>
                      <div className="text-[11px] text-muted-foreground truncate">
                        {[agent.os, agent.arch, agent.agentVersion ? `v${agent.agentVersion}` : null]
                          .filter(Boolean)
                          .join(' · ') || 'Personal Computer'}
                      </div>
                    </div>
                    <span
                      className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-medium shrink-0 border ${
                        st.tone === 'online'
                          ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 border-emerald-500/30'
                          : st.tone === 'busy'
                            ? 'bg-amber-500/10 text-amber-800 dark:text-amber-300 border-amber-500/30'
                            : st.tone === 'revoked'
                              ? 'bg-rose-500/10 text-rose-700 dark:text-rose-300 border-rose-500/30'
                              : 'bg-surface-raised text-muted-foreground border-border'
                      }`}
                    >
                      {st.tone === 'online' && <CheckCircle2 className="w-3 h-3" />}
                      {st.tone === 'busy' && <Clock className="w-3 h-3" />}
                      {st.tone === 'offline' && <WifiOff className="w-3 h-3" />}
                      {st.tone === 'revoked' && <ShieldOff className="w-3 h-3" />}
                      {st.label}
                    </span>
                  </button>
                );
              })}
            </div>
          )}

          {selectedAgentBrowserMismatch && (
            <div
              role="alert"
              className="flex items-start gap-2 p-2.5 rounded-lg bg-amber-500/10 border border-amber-500/30 text-xs text-amber-800 dark:text-amber-200"
            >
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5 text-amber-600 dark:text-amber-400" />
              <span>
                Selected computer does not report {browserEngine} support. Switch browser engine or choose another computer.
              </span>
            </div>
          )}

          {isSuiteMode && (
            <p className="text-[11px] text-sky-700 dark:text-sky-300 bg-sky-500/10 border border-sky-500/25 rounded-lg px-2.5 py-2">
              All tests in this suite will run sequentially on this pinned computer. If it disconnects, remaining tests are marked Not Run.
            </p>
          )}

          {/* Headed / Headless option for My Local PC */}
          <label className="flex items-center justify-between gap-3 p-2.5 rounded-lg bg-surface border border-border cursor-pointer">
            <div className="flex items-center gap-2">
              <Eye className="w-4 h-4 text-sky-600 dark:text-sky-400" />
              <div>
                <div className="text-xs font-medium text-foreground">Show browser window on My Local PC</div>
                <div className="text-[11px] text-muted-foreground">
                  Run in headed mode so you can watch test steps live on your screen.
                </div>
              </div>
            </div>
            <input
              type="checkbox"
              checked={!(headless ?? false)}
              onChange={(e) =>
                onChange({
                  executionTarget: 'PERSONAL_AGENT',
                  distributed: true,
                  targetWorkerId: selectedAgent?.workerId,
                  headless: !e.target.checked,
                })
              }
              className="w-4 h-4 rounded border-border bg-surface text-sky-500 focus:ring-sky-500"
            />
          </label>
        </div>
      )}
    </div>
  );
};
