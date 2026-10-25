import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { ExecutionAnalyticsSection } from '../components/analytics/ExecutionAnalyticsSection';
import { api } from '../api/client';
import { ProjectExecutionAnalyticsResponse } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getProjectExecutionAnalytics: vi.fn(),
    getExecution: vi.fn(),
  },
}));

const mockAnalyticsData: ProjectExecutionAnalyticsResponse = {
  projectId: 'proj-1',
  timeRange: '7d',
  periodStart: '2026-10-18T00:00:00Z',
  periodEnd: '2026-10-25T00:00:00Z',
  totalExecutions: 24,
  passedExecutions: 18,
  failedExecutions: 4,
  errorExecutions: 2,
  cancelledExecutions: 0,
  activeExecutions: 0,
  passRate: 75.0,
  totalDistinctTestCases: 6,
  totalIterationsExecuted: 12,
  averageDurationMs: 2500,
  totalSuiteExecutions: 3,
  passedSuiteExecutions: 2,
  failedSuiteExecutions: 1,
  suitePassRate: 66.7,
  averageSuiteDurationMs: 8400,
  periodComparison: {
    hasPreviousPeriod: true,
    passRateDelta: 5.2,
    failedExecutionsDeltaPercent: -20.0,
    averageDurationDeltaPercent: 4.1,
    totalExecutionsDeltaPercent: 10.0,
  },
  outcomeDistribution: [
    { status: 'PASSED', count: 18, percentage: 75.0 },
    { status: 'FAILED', count: 4, percentage: 16.7 },
    { status: 'ERROR', count: 2, percentage: 8.3 },
  ],
  timeSeries: [
    {
      timestamp: '2026-10-18T00:00:00Z',
      label: 'Oct 18',
      total: 5,
      passed: 4,
      failed: 1,
      error: 0,
      cancelled: 0,
      passRate: 80.0,
    },
    {
      timestamp: '2026-10-19T00:00:00Z',
      label: 'Oct 19',
      total: 8,
      passed: 6,
      failed: 2,
      error: 0,
      cancelled: 0,
      passRate: 75.0,
    },
  ],
  durationMetrics: {
    averageDurationMs: 2500,
    medianDurationMs: 2100,
    p90DurationMs: 4500,
    minDurationMs: 800,
    maxDurationMs: 5200,
    sampleCount: 24,
  },
  slowestTestCases: [
    {
      testCaseId: 'tc-checkout',
      testCaseName: 'Checkout Flow',
      executionCount: 5,
      averageDurationMs: 4500,
      maxDurationMs: 5200,
      mostRecentStatus: 'PASSED',
    },
  ],
  failureProneTestCases: [
    {
      testCaseId: 'tc-payment',
      testCaseName: 'Payment Gateway Test',
      failureCount: 3,
      executionCount: 4,
      failureRate: 75.0,
      mostRecentFailureAt: '2026-10-24T18:00:00Z',
      lowSample: false,
    },
  ],
  recentExecutions: [
    {
      executionId: 'exec-101',
      testCaseId: 'tc-payment',
      testCaseName: 'Payment Gateway Test',
      status: 'FAILED',
      startTime: '2026-10-24T18:00:00Z',
      durationMs: 3200,
      browser: 'Chromium',
      dataDriven: true,
      iterationIndex: 2,
      totalIterations: 5,
    },
  ],
};

describe('ExecutionAnalyticsSection', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders summary KPI cards, duration benchmarks, and charts when analytics data is loaded', async () => {
    vi.mocked(api.getProjectExecutionAnalytics).mockResolvedValueOnce(mockAnalyticsData);

    render(<ExecutionAnalyticsSection projectId="proj-1" />);

    expect(screen.getByText(/Execution Analytics/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getAllByText('24').length).toBeGreaterThan(0); // Total runs
      expect(screen.getAllByText('18').length).toBeGreaterThan(0); // Passed
      expect(screen.getAllByText('4').length).toBeGreaterThan(0); // Failed
      expect(screen.getAllByText('75%').length).toBeGreaterThan(0); // Pass rate
    });

    // Verify delta badges
    expect(screen.getByText('+5.2pp')).toBeInTheDocument();
    expect(screen.getByText('-20.0%')).toBeInTheDocument();

    // Verify Suite summary banner
    expect(screen.getByText(/Suite Runs Summary/i)).toBeInTheDocument();
    expect(screen.getByText('66.7%')).toBeInTheDocument();

    // Verify Slowest and Failure-Prone tables
    expect(screen.getByText('Checkout Flow')).toBeInTheDocument();
    expect(screen.getAllByText('Payment Gateway Test').length).toBeGreaterThan(0);

    // Verify Recent Execution Activity table
    expect(screen.getByText('Iteration 2/5')).toBeInTheDocument();
  });

  it('renders appropriate empty state when project has no execution history', async () => {
    const emptyData: ProjectExecutionAnalyticsResponse = {
      ...mockAnalyticsData,
      totalExecutions: 0,
      passedExecutions: 0,
      failedExecutions: 0,
      errorExecutions: 0,
      passRate: null,
      totalDistinctTestCases: 0,
      totalIterationsExecuted: 0,
      totalSuiteExecutions: 0,
      outcomeDistribution: [],
      timeSeries: [],
      slowestTestCases: [],
      failureProneTestCases: [],
      recentExecutions: [],
    };
    vi.mocked(api.getProjectExecutionAnalytics).mockResolvedValueOnce(emptyData);

    render(<ExecutionAnalyticsSection projectId="proj-empty" />);

    await waitFor(() => {
      expect(screen.getByText(/No Execution History Found/i)).toBeInTheDocument();
    });
  });

  it('reloads analytics when user clicks another time range', async () => {
    vi.mocked(api.getProjectExecutionAnalytics).mockResolvedValue(mockAnalyticsData);

    render(<ExecutionAnalyticsSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByText('24').length).toBeGreaterThan(0);
    });

    // Click 'Last 24h'
    const last24hBtn = screen.getByRole('button', { name: /Last 24h/i });
    fireEvent.click(last24hBtn);

    expect(api.getProjectExecutionAnalytics).toHaveBeenCalledWith('proj-1', '24h', undefined, undefined);
  });

  it('filters recent executions table when an outcome item is clicked', async () => {
    vi.mocked(api.getProjectExecutionAnalytics).mockResolvedValue(mockAnalyticsData);

    render(<ExecutionAnalyticsSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getAllByText('Payment Gateway Test').length).toBeGreaterThan(0);
    });

    // Click PASSED in the legend (item is FAILED, so PASSED filter should filter it out)
    const passedBtn = screen.getByRole('button', { name: /PASSED/i });
    fireEvent.click(passedBtn);

    expect(screen.getByText(/Filtered by: PASSED/i)).toBeInTheDocument();
    expect(screen.getByText(/No recent executions matching filter/i)).toBeInTheDocument();
  });

  it('supports selecting custom date range and applying it', async () => {
    vi.mocked(api.getProjectExecutionAnalytics).mockResolvedValue(mockAnalyticsData);

    render(<ExecutionAnalyticsSection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Last 7d')).toBeInTheDocument();
    });

    const customBtn = screen.getByRole('button', { name: /Custom/i });
    fireEvent.click(customBtn);

    expect(screen.getByText(/Custom Range:/i)).toBeInTheDocument();
    const applyBtn = screen.getByRole('button', { name: /Apply Range/i });
    expect(applyBtn).toBeInTheDocument();

    fireEvent.click(applyBtn);

    expect(api.getProjectExecutionAnalytics).toHaveBeenCalledWith(
      'proj-1',
      'custom',
      expect.any(String),
      expect.any(String)
    );
  });
});
