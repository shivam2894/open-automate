import React, { useMemo, useState } from 'react';
import { Crosshair, Play, Search } from 'lucide-react';
import {
  BROWSER_ACTIONS,
  LOCATOR_STRATEGIES,
  type ActionCategoryId,
  type BrowserAction,
  type LearningLevel,
  type LocatorStrategy,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface LocatorActionExplorerProps {
  learningLevel: LearningLevel;
}

const ACTION_CATEGORIES: ReadonlyArray<'ALL' | ActionCategoryId> = [
  'ALL',
  'Navigation',
  'Click & Interaction',
  'Text & Forms',
  'Checkbox & Radio',
  'HTML5 Controls',
  'File Upload & Download',
  'Dialogs, Tabs & Frames',
  'Waits',
  'Assertions',
  'Advanced Elements',
  'Browser Permissions & Network',
];

export const LocatorActionExplorer: React.FC<LocatorActionExplorerProps> = ({
  learningLevel,
}) => {
  const [selectedStrategyId, setSelectedStrategyId] = useState<string>(LOCATOR_STRATEGIES[0].id);
  const [actionSearch, setActionSearch] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | ActionCategoryId>('ALL');
  const [selectedActionId, setSelectedActionId] = useState<string>(BROWSER_ACTIONS[1].id);
  const [walkthroughAction, setWalkthroughAction] = useState<'CLICK' | 'SET_TEXT' | 'SELECT_OPTION' | 'WAIT_FOR_ELEMENT_VISIBLE'>('CLICK');

  const activeStrategy: LocatorStrategy =
    LOCATOR_STRATEGIES.find((s) => s.id === selectedStrategyId) ?? LOCATOR_STRATEGIES[0];

  const filteredActions = useMemo(() => {
    const q = actionSearch.trim().toLowerCase();
    return BROWSER_ACTIONS.filter((a) => {
      if (categoryFilter !== 'ALL' && a.category !== categoryFilter) return false;
      if (!q) return true;
      return (
        a.actionType.toLowerCase().includes(q) ||
        a.purpose.toLowerCase().includes(q) ||
        a.implementationHandler.toLowerCase().includes(q)
      );
    });
  }, [actionSearch, categoryFilter]);

  const activeAction: BrowserAction =
    filteredActions.find((a) => a.id === selectedActionId) ??
    filteredActions[0] ??
    BROWSER_ACTIONS[0];

  const walkthroughSamples: Record<typeof walkthroughAction, { params: string; locator: string; api: string; result: string; failure: string }> = {
    CLICK: {
      params: 'targetObjectId="obj-login-btn", timeoutMs=30000',
      locator: 'TEST_ID("login-submit-btn") -> count == 1',
      api: 'resolvedLocator.click(ClickOptions.setTimeout(timeoutMs))',
      result: 'StepExecutionResult(PASSED)',
      failure: 'TimeoutError while DISPATCHED_IN_FLIGHT sets uncertain=true',
    },
    SET_TEXT: {
      params: 'targetObjectId="obj-email", text="qa@example.test"',
      locator: 'LABEL("Email Address") -> count == 1',
      api: 'resolvedLocator.fill("qa@example.test", FillOptions.setTimeout(timeoutMs))',
      result: 'StepExecutionResult(PASSED)',
      failure: 'LOCATOR_TIMEOUT if element not ATTACHED within perLocatorTimeoutMs',
    },
    SELECT_OPTION: {
      params: 'targetObjectId="obj-role", option="ADMIN"',
      locator: 'CSS("#role-select") -> count == 1',
      api: 'resolvedLocator.selectOption("ADMIN", SelectOptionOptions.setTimeout(timeoutMs))',
      result: 'StepExecutionResult(PASSED)',
      failure: 'PlaywrightException if option value/label does not exist',
    },
    WAIT_FOR_ELEMENT_VISIBLE: {
      params: 'targetObjectId="obj-banner", timeoutMs=10000',
      locator: 'buildScopedLocator() (no immediate DOM check)',
      api: 'WaitActionHandler -> locator.waitFor(VISIBLE, timeoutMs)',
      result: 'StepExecutionResult(PASSED)',
      failure: 'WaitExecutionException -> FAILED',
    },
  };

  return (
    <div className="space-y-6">
      {/* A. Locator Resolution Strategies */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-4">
        <div>
          <h3 className="text-base font-semibold text-foreground flex items-center gap-2">
            <Crosshair className="w-4 h-4 text-sky-400" aria-hidden="true" />
            Locator Resolution Strategies ({LOCATOR_STRATEGIES.length} Verified Strategies)
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            {learningLevel === 'understand'
              ? 'OpenAutomate tries enabled locators in priority order until one matches uniquely.'
              : 'PlaywrightLocatorResolver supports ROOT_DOCUMENT, ACTIVE_FRAME_SCOPE, and EXPLICIT_FRAME_ANCESTRY (max depth 10), using perLocatorTimeoutMs = clamp(overall / count, 1000, 4000).'}
          </p>
        </div>

        <div className="flex flex-wrap gap-1.5" role="tablist" aria-label="Locator strategies">
          {LOCATOR_STRATEGIES.map((st) => (
            <button
              key={st.id}
              type="button"
              role="tab"
              aria-selected={st.id === activeStrategy.id}
              onClick={() => setSelectedStrategyId(st.id)}
              className={`rounded-lg border px-2.5 py-1.5 text-xs font-mono cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                st.id === activeStrategy.id
                  ? 'border-primary bg-primary/15 text-primary font-semibold'
                  : 'border-border/70 bg-background/70 text-muted-foreground hover:text-foreground'
              }`}
            >
              {st.enumValue}
            </button>
          ))}
        </div>

        <div
          className="rounded-xl border border-border/70 bg-background/60 p-4 space-y-2.5 text-xs"
          role="region"
          aria-label="Selected locator strategy inspector"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <h4 className="text-sm font-semibold text-foreground">
              {activeStrategy.displayName} (<code className="font-mono text-sky-700 dark:text-sky-300">{activeStrategy.enumValue}</code>)
            </h4>
            <span className="font-mono text-[11px] text-muted-foreground">
              Syntax: {activeStrategy.inputSyntax}
            </span>
          </div>
          <div className="rounded border border-border/60 bg-[var(--surface-card-muted)] p-2 font-mono text-[11px] text-emerald-700 dark:text-emerald-300">
            {activeStrategy.playwrightApi}
          </div>
          <p className="text-foreground/90">{activeStrategy.resolutionBehavior}</p>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-[11px]">
            <div>
              <span className="font-semibold text-muted-foreground">Priority & Timeout: </span>
              <span className="text-foreground/90">
                {activeStrategy.priorityAndFallback} {activeStrategy.timeoutBehavior}
              </span>
            </div>
            <div>
              <span className="font-semibold text-muted-foreground">Failure Behavior: </span>
              <span className="text-amber-800 dark:text-amber-200">{activeStrategy.failureBehavior}</span>
            </div>
          </div>
          <SourceRefList refs={activeStrategy.sourceRefs} />
        </div>
      </div>

      {/* B. Browser Action Catalog (71 Actions) */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-base font-semibold text-foreground">
              Browser Action Catalog ({BROWSER_ACTIONS.length} Verified ActionTypes)
            </h3>
            <p className="text-xs text-muted-foreground">
              Every enum value in <code className="font-mono">ActionType.java</code> dispatched by{' '}
              <code className="font-mono">StepExecutor.executeStep()</code>.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative flex-1 min-w-[200px]">
            <Search
              className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2"
              aria-hidden="true"
            />
            <input
              type="search"
              value={actionSearch}
              onChange={(e) => setActionSearch(e.target.value)}
              placeholder="Search ActionType, handler, or purpose..."
              aria-label="Search browser actions"
              className="w-full rounded-lg border border-border/80 bg-background/80 pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            />
          </div>

          <select
            value={categoryFilter}
            onChange={(e) => setCategoryFilter(e.target.value as 'ALL' | ActionCategoryId)}
            aria-label="Filter actions by category"
            className="rounded-lg border border-border/80 bg-background/80 px-2.5 py-1.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          >
            {ACTION_CATEGORIES.map((cat) => (
              <option key={cat} value={cat}>
                {cat === 'ALL' ? `All Categories (${BROWSER_ACTIONS.length})` : cat}
              </option>
            ))}
          </select>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-6 max-h-[320px] overflow-y-auto space-y-1.5 pr-1">
            {filteredActions.length === 0 ? (
              <div className="rounded-lg border border-border/60 bg-background/50 p-4 text-center text-xs text-muted-foreground">
                No actions match "{actionSearch}".
              </div>
            ) : (
              filteredActions.map((act) => (
                <button
                  key={act.id}
                  type="button"
                  onClick={() => setSelectedActionId(act.id)}
                  aria-current={act.id === activeAction.id ? 'true' : undefined}
                  className={`w-full text-left rounded-lg border p-2.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                    act.id === activeAction.id
                      ? 'border-primary bg-primary/15'
                      : 'border-border/70 bg-background/60 hover:border-primary/40'
                  }`}
                >
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-mono font-semibold text-foreground">{act.actionType}</span>
                    <span className="text-[10px] font-mono text-sky-700 dark:text-sky-300">{act.category}</span>
                  </div>
                  <div className="text-[11px] text-muted-foreground mt-0.5">{act.purpose}</div>
                </button>
              ))
            )}
          </div>

          <div className="lg:col-span-6">
            <div
              className="rounded-xl border border-border/70 bg-background/60 p-4 space-y-3 text-xs"
              role="region"
              aria-label="Selected action inspector"
            >
              <div>
                <span className="text-[10px] font-mono uppercase text-primary">
                  {activeAction.category} • {activeAction.requiresLocator ? 'Requires Locator' : 'Page/Context Action'}
                </span>
                <h4 className="text-sm font-bold font-mono text-foreground mt-0.5">
                  {activeAction.actionType}
                </h4>
              </div>
              <p className="text-foreground/90">{activeAction.purpose}</p>
              <div className="font-mono text-[11px] text-sky-700 dark:text-sky-300 bg-[var(--surface-card-muted)] rounded p-2 border border-border/60">
                Handler: {activeAction.implementationHandler}
              </div>
              {activeAction.parameters.length > 0 && (
                <div>
                  <div className="text-[10px] font-semibold uppercase text-muted-foreground mb-1">
                    Parameters
                  </div>
                  <ul className="space-y-1 text-[11px]">
                    {activeAction.parameters.map((p) => (
                      <li key={p.name}>
                        <code className="font-mono text-amber-700 dark:text-amber-300">{p.name}</code>{' '}
                        ({p.required ? 'required' : 'optional'}): {p.description}
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              <SourceRefList refs={activeAction.sourceRefs} />
            </div>
          </div>
        </div>
      </div>

      {/* C. Illustrative Action Walkthrough */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h4 className="text-sm font-semibold text-foreground flex items-center gap-1.5">
            <Play className="w-3.5 h-3.5 text-emerald-400" aria-hidden="true" />
            Illustrative Action Walkthrough (Static Example — Does Not Launch Playwright)
          </h4>
          <div className="flex flex-wrap gap-1.5">
            {(['CLICK', 'SET_TEXT', 'SELECT_OPTION', 'WAIT_FOR_ELEMENT_VISIBLE'] as const).map((act) => (
              <button
                key={act}
                type="button"
                onClick={() => setWalkthroughAction(act)}
                aria-pressed={walkthroughAction === act}
                className={`rounded border px-2 py-1 text-[11px] font-mono cursor-pointer ${
                  walkthroughAction === act
                    ? 'border-primary bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-background/60 text-muted-foreground'
                }`}
              >
                {act}
              </button>
            ))}
          </div>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-5 gap-2 text-[11px]">
          <div className="rounded border border-border/60 bg-background/60 p-2">
            <div className="font-semibold text-muted-foreground">1. Config</div>
            <div className="font-mono text-foreground/90 mt-0.5">{walkthroughSamples[walkthroughAction].params}</div>
          </div>
          <div className="rounded border border-border/60 bg-background/60 p-2">
            <div className="font-semibold text-muted-foreground">2. Locator</div>
            <div className="font-mono text-sky-700 dark:text-sky-300 mt-0.5">{walkthroughSamples[walkthroughAction].locator}</div>
          </div>
          <div className="rounded border border-border/60 bg-background/60 p-2">
            <div className="font-semibold text-muted-foreground">3. Playwright API</div>
            <div className="font-mono text-emerald-700 dark:text-emerald-300 mt-0.5">{walkthroughSamples[walkthroughAction].api}</div>
          </div>
          <div className="rounded border border-border/60 bg-background/60 p-2">
            <div className="font-semibold text-muted-foreground">4. Success</div>
            <div className="font-mono text-foreground/90 mt-0.5">{walkthroughSamples[walkthroughAction].result}</div>
          </div>
          <div className="rounded border border-border/60 bg-background/60 p-2">
            <div className="font-semibold text-muted-foreground">5. Failure</div>
            <div className="font-mono text-amber-800 dark:text-amber-200 mt-0.5">{walkthroughSamples[walkthroughAction].failure}</div>
          </div>
        </div>
      </div>
    </div>
  );
};
