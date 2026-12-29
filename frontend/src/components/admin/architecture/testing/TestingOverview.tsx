import React from 'react';
import { AlertTriangle, CheckCircle2, Cpu, Database, Layers, Server, Terminal } from 'lucide-react';
import {
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  TESTING_SURFACES,
  TEST_INFRASTRUCTURE_CATALOG,
} from '../../../../data/architecture-guide/testing';
import type { TestingSurfaceId } from '../../../../data/architecture-guide/testing';
import { TestingSourceReferences } from './TestingSharedPrimitives';

interface TestingOverviewProps {
  onSelectSurface?: (surfaceId: TestingSurfaceId) => void;
  onOpenCiGates?: () => void;
  onOpenSuites?: () => void;
}

const RUNNER_LABELS: Record<string, string> = {
  'maven-surefire': 'Maven Surefire',
  'maven-failsafe': 'Maven Failsafe',
  'vitest-jsdom': 'Vitest (jsdom)',
  'vitest-node': 'Vitest (Node)',
  'python-unittest': 'Python unittest',
  'k6-cli': 'k6 CLI',
  'shell-script': 'Shell Script',
  'not-wired-in-pom': 'Not wired in POM',
};

const CASE_UNIT_LABELS: Record<string, string> = {
  'junit-test-annotations': 'JUnit @Test annotations',
  'vitest-test-calls': 'Vitest it()/test() calls',
  'python-unittest-methods': 'Python def test_* methods',
  'k6-scenarios': 'k6 scenarios',
};

export const TestingOverview: React.FC<TestingOverviewProps> = ({
  onSelectSurface,
  onOpenCiGates,
  onOpenSuites,
}) => {
  const configuredStagesCount = CI_QUALITY_GATE_STAGES.filter(
    (s) => s.status === 'configured-in-jenkinsfile'
  ).length;

  return (
    <div className="space-y-6">
      {/* Semantic disclaimer banner: never combine unlike units */}
      <div className="rounded-xl border border-cyan/30 bg-cyan/5 p-4 text-xs text-foreground">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="font-mono text-[11px] font-semibold uppercase tracking-wider text-cyan">
              What Testing Exists vs. What Actually Executes
            </div>
            <p className="max-w-4xl leading-relaxed text-muted-foreground">
              OpenAutomate spans <strong>6 distinct testing surfaces</strong> using heterogeneous
              frameworks (JUnit 5, Playwright, Vitest, Python unittest, and k6). Static file
              counts, JUnit <code className="font-mono text-foreground">@Test</code> annotations,
              and Vitest <code className="font-mono text-foreground">it()</code> declarations are
              reported separately per surface and are <strong>never</strong> summed into a single
              executed-test total.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            {onOpenSuites && (
              <button
                type="button"
                onClick={onOpenSuites}
                className="rounded-lg border border-emerald/35 bg-emerald/10 px-3 py-1.5 font-mono text-[11px] text-emerald transition-colors hover:bg-emerald/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
              >
                Explore 24 Representative Suites
              </button>
            )}
            {onOpenCiGates && (
              <button
                type="button"
                onClick={onOpenCiGates}
                className="rounded-lg border border-amber-500/35 bg-amber-500/10 px-3 py-1.5 font-mono text-[11px] text-amber-700 dark:text-amber-300 transition-colors hover:bg-amber-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-400/70"
              >
                Inspect CI Gates ({CI_QUALITY_GAP_FINDINGS.length} Findings)
              </button>
            )}
          </div>
        </div>
      </div>

      {/* High-level ecosystem posture */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Layers className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
            <span>Testing Surfaces</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {TESTING_SURFACES.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            Backend, Execution Core, Worker, Frontend, Extension, Ops/Load
          </div>
        </div>

        <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Server className="h-3.5 w-3.5 text-cyan" aria-hidden="true" />
            <span>Jenkins Stages</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {CI_QUALITY_GATE_STAGES.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            {configuredStagesCount} configured · 1 broken/unconfigured (Stage 2)
          </div>
        </div>

        <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <Database className="h-3.5 w-3.5 text-emerald" aria-hidden="true" />
            <span>Test Infra Components</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-foreground">
            {TEST_INFRASTRUCTURE_CATALOG.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            PostgreSQL _test, Dual Redis, RabbitMQ, Playwright, jsdom/Node
          </div>
        </div>

        <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
          <div className="flex items-center gap-2 font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            <AlertTriangle className="h-3.5 w-3.5 text-amber-700 dark:text-amber-300" aria-hidden="true" />
            <span>Audit Findings</span>
          </div>
          <div className="mt-1.5 font-mono text-2xl font-bold text-amber-700 dark:text-amber-300">
            {CI_QUALITY_GAP_FINDINGS.length}
          </div>
          <div className="mt-1 text-[11px] text-muted-foreground">
            Includes skipped execution-core ITs, unwired extension/ops, 2 empty files
          </div>
        </div>
      </div>

      {/* 6 Testing Surfaces Grid */}
      <div className="space-y-3">
        <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-muted-foreground">
          Six Testing Surfaces (Mutually Exclusive File Partitions)
        </h3>
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
          {TESTING_SURFACES.map((surface) => {
            const isUnwired =
              surface.id === 'extension' ||
              surface.id === 'ops-and-load' ||
              surface.runners.includes('not-wired-in-pom');
            return (
              <section
                key={surface.id}
                aria-label={surface.name}
                className="flex flex-col justify-between gap-4 rounded-xl border border-border/80 bg-surface/70 p-4 transition-colors hover:border-emerald/40"
              >
                <div className="space-y-3">
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div>
                      <h4 className="text-sm font-semibold text-foreground">{surface.name}</h4>
                      <div className="mt-0.5 font-mono text-[11px] text-cyan">
                        {surface.directory}
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      <span className="rounded border border-border bg-background/70 px-2 py-0.5 font-mono text-xs font-bold text-foreground">
                        {surface.totalTestFiles} files
                      </span>
                      {isUnwired ? (
                        <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-2 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
                          <AlertTriangle className="h-3 w-3" aria-hidden="true" />
                          <span>Partial / Unwired CI</span>
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-2 py-0.5 font-mono text-[10px] text-emerald">
                          <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
                          <span>In Jenkinsfile</span>
                        </span>
                      )}
                    </div>
                  </div>

                  {/* Runners & Case Metric */}
                  <div className="flex flex-wrap items-center gap-2 text-[11px]">
                    <span className="rounded border border-border/70 bg-background/60 px-2 py-0.5 font-mono text-muted-foreground">
                      Build: {surface.buildTool}
                    </span>
                    <span className="rounded border border-cyan/30 bg-cyan/10 px-2 py-0.5 font-mono text-cyan">
                      {surface.caseMetric.count}{' '}
                      {CASE_UNIT_LABELS[surface.caseMetric.unit] ?? surface.caseMetric.unit}
                    </span>
                    {surface.runners.map((r) => (
                      <span
                        key={r}
                        className="rounded border border-border/70 bg-muted/40 px-2 py-0.5 font-mono text-[10px] text-foreground"
                      >
                        {RUNNER_LABELS[r] ?? r}
                      </span>
                    ))}
                  </div>
                  <p className="text-[11px] text-muted-foreground">{surface.caseMetric.note}</p>

                  {/* Primary Mutually Exclusive Breakdown */}
                  <div className="space-y-1.5">
                    <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                      Primary Categories (Sum = {surface.totalTestFiles})
                    </div>
                    <div className="space-y-1.5">
                      {surface.primaryCategories.map((cat) => {
                        const pct =
                          surface.totalTestFiles > 0
                            ? Math.round((cat.fileCount / surface.totalTestFiles) * 100)
                            : 0;
                        const isPlaceholderOrHarness =
                          cat.category === 'placeholder-empty' || cat.category === 'harness';
                        return (
                          <div key={cat.category} className="space-y-0.5">
                            <div className="flex items-center justify-between text-[11px]">
                              <span
                                className={
                                  isPlaceholderOrHarness
                                    ? 'font-mono text-amber-700 dark:text-amber-300'
                                    : 'font-medium text-foreground'
                                }
                              >
                                {cat.label}
                              </span>
                              <span className="font-mono text-muted-foreground">
                                {cat.fileCount} ({pct}%)
                              </span>
                            </div>
                            <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted/50">
                              <div
                                className={`h-full rounded-full ${
                                  isPlaceholderOrHarness ? 'bg-amber-400/80' : 'bg-emerald/80'
                                }`}
                                style={{ width: `${Math.max(pct, 2)}%` }}
                              />
                            </div>
                            <p className="text-[10px] text-muted-foreground">{cat.description}</p>
                          </div>
                        );
                      })}
                    </div>
                  </div>

                  {/* Secondary Tags & Key Qualifications */}
                  {surface.secondaryTags.length > 0 && (
                    <div className="space-y-1 rounded-lg border border-border/60 bg-background/40 p-2.5">
                      <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                        Runner Overlap &amp; Qualifications
                      </div>
                      {surface.secondaryTags.map((tag) => (
                        <div key={tag.tag} className="text-[11px] text-muted-foreground">
                          <span className="font-mono text-foreground">{tag.tag}</span> (
                          {tag.fileCount}): {tag.note}
                        </div>
                      ))}
                    </div>
                  )}

                  {surface.keyNotes.length > 0 && (
                    <ul className="space-y-1 text-[11px] text-muted-foreground">
                      {surface.keyNotes.map((note, idx) => (
                        <li key={idx} className="flex items-start gap-1.5">
                          <Terminal
                            className="mt-0.5 h-3 w-3 shrink-0 text-cyan"
                            aria-hidden="true"
                          />
                          <span>{note}</span>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>

                <div className="space-y-3 border-t border-border/60 pt-3">
                  <TestingSourceReferences refs={surface.sourceRefs} />
                  {onSelectSurface && (
                    <button
                      type="button"
                      onClick={() => onSelectSurface(surface.id)}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-background/70 px-3 py-1.5 font-mono text-[11px] text-foreground transition-colors hover:border-emerald/40 hover:text-emerald focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
                    >
                      <Cpu className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>Filter Suites for {surface.id}</span>
                    </button>
                  )}
                </div>
              </section>
            );
          })}
        </div>
      </div>

      {/* Testing Pyramid & Local vs CI Matrix */}
      <div className="rounded-xl border border-border/80 bg-surface/60 p-4">
        <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-muted-foreground">
          Testing Layers: Local vs. Jenkins Execution &amp; Infrastructure Dependency
        </h3>
        <div className="mt-3 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-border/80 font-mono text-[10px] uppercase text-muted-foreground">
                <th className="py-2 pr-4">Layer</th>
                <th className="py-2 pr-4">Surfaces</th>
                <th className="py-2 pr-4">External Infra Required?</th>
                <th className="py-2">Jenkins CI Execution</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border/50 text-[11px]">
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">Unit &amp; Pure Logic</td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  backend (92), execution-core (21), worker (16)
                </td>
                <td className="py-2 pr-4 text-emerald">No (Mockito / JDK HttpServer)</td>
                <td className="py-2 text-emerald">Stage 3 Surefire</td>
              </tr>
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">Controller Slices</td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  backend @WebMvcTest (16)
                </td>
                <td className="py-2 pr-4 text-emerald">No (MockMvc, addFilters = false)</td>
                <td className="py-2 text-emerald">Stage 3 Surefire</td>
              </tr>
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">
                  Full-Context &amp; Cluster
                </td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  backend @SpringBootTest (112) + MultiNode (7)
                </td>
                <td className="py-2 pr-4 text-amber-700 dark:text-amber-300">
                  Yes (PostgreSQL _test, Dual Redis, RabbitMQ)
                </td>
                <td className="py-2 text-cyan">
                  85 Failsafe (Stage 4) + 27 Surefire (Stage 3)
                </td>
              </tr>
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">Playwright Browser</td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  execution-core (28 browser-launching)
                </td>
                <td className="py-2 pr-4 text-amber-700 dark:text-amber-300">Playwright browser binaries</td>
                <td className="py-2 text-amber-700 dark:text-amber-300">
                  18 Surefire (Stage 3); 10 *IntegrationTest skipped (F14A-02)
                </td>
              </tr>
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">Frontend &amp; Extension</td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  frontend (79), extension (11)
                </td>
                <td className="py-2 pr-4 text-emerald">No (jsdom / Node)</td>
                <td className="py-2 text-amber-700 dark:text-amber-300">
                  Frontend Stage 5; Extension &amp; validate:guide unwired (F14A-04)
                </td>
              </tr>
              <tr>
                <td className="py-2 pr-4 font-semibold text-foreground">Ops &amp; Load</td>
                <td className="py-2 pr-4 font-mono text-muted-foreground">
                  scripts/deployment (2), load-tests (4 k6)
                </td>
                <td className="py-2 pr-4 text-cyan">
                  Python mocked / k6 targets live stack
                </td>
                <td className="py-2 text-rose-700 dark:text-rose-300">Unwired from Jenkinsfile (F14A-04)</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};
