import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, act, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AdminMetricsPage } from '../pages/AdminMetricsPage';
import { api } from '../api/client';
import { SystemTelemetryResponse } from '../types/metrics';

vi.mock('../api/client', () => ({
  api: {
    getSystemTelemetry: vi.fn(),
    triggerGarbageCollection: vi.fn(),
  },
}));

const mockTelemetry: SystemTelemetryResponse = {
  timestamp: new Date().toISOString(),
  overallStatus: 'UP',
  uptimeSeconds: 7200,
  startTime: new Date(Date.now() - 7200000).toISOString(),
  javaVersion: '17.0.16',
  jvmVendor: 'Eclipse Adoptium',
  springBootVersion: '3.3.5',
  node: {
    nodeId: 'node-1',
    hostname: 'test-cluster-host',
    ipAddress: '192.168.1.100',
    port: 8080,
    incarnationId: 'inc-abc12345',
    clusterActiveNodes: 1,
  },
  subsystems: [
    {
      name: 'PostgreSQL Database',
      status: 'UP',
      description: 'Authoritative state, executions, artifacts metadata',
      latencyMs: 3,
      details: { engine: 'PostgreSQL 14+', pool: 'HikariPool-1' },
    },
    {
      name: 'Workspace Directory',
      status: 'UP',
      description: 'Local volume partition mount for workspace directory',
      latencyMs: null,
      details: { usedPercent: '30.0%', freeGb: '70.00 GB', totalGb: '100.00 GB' },
    },
    {
      name: 'Playwright Browser Engine',
      status: 'UP',
      description: 'Headless and headed browser execution and CDP inspection core',
      latencyMs: null,
      details: { driverVersion: '1.48.0' },
    },
  ],
  heap: {
    usedBytes: 268435456, // 256 MB
    committedBytes: 536870912, // 512 MB
    maxBytes: 1073741824, // 1024 MB
    usedPercent: 25.0,
  },
  nonHeap: {
    usedBytes: 67108864, // 64 MB
    committedBytes: 134217728, // 128 MB
    maxBytes: 268435456, // 256 MB
    usedPercent: 25.0,
  },
  cpu: {
    processCpuPercent: 2.5,
    systemCpuPercent: 6.0,
    availableProcessors: 8,
    systemLoadAverage: 1.15,
  },
  threads: {
    liveThreads: 34,
    peakThreads: 48,
    daemonThreads: 14,
    states: {
      RUNNABLE: 12,
      WAITING: 18,
      TIMED_WAITING: 4,
      BLOCKED: 0,
    },
  },
  gc: {
    collectionCount: 16,
    collectionTimeMs: 240,
    memoryAllocatedBytes: 10737418240, // 10 GB
  },
  database: {
    poolName: 'HikariPool-1',
    activeConnections: 2,
    idleConnections: 8,
    totalConnections: 10,
    maxPoolSize: 10,
    minIdleConnections: 10,
    threadsAwaitingConnection: 0,
    poolSaturationPercent: 20.0,
    validationLatencyMs: 3,
  },
  storage: [
    {
      name: 'Workspace Directory',
      path: '/data/open-automate/workspaces',
      totalBytes: 107374182400,
      freeBytes: 75161927680,
      usableBytes: 75161927680,
      usedBytes: 32212254720,
      usedPercent: 30.0,
      status: 'UP',
    },
    {
      name: 'Artifacts Storage',
      path: '/data/open-automate/artifacts',
      totalBytes: 107374182400,
      freeBytes: 85899345920,
      usableBytes: 85899345920,
      usedBytes: 21474836480,
      usedPercent: 20.0,
      status: 'UP',
    },
  ],
  http: {
    totalRequests: 2450,
    qps: 0.34,
    status2xx: 2400,
    status3xx: 10,
    status4xx: 38,
    status5xx: 2,
    avgLatencyMs: 14.2,
    maxLatencyMs: 110.0,
    p95LatencyMs: 25.5,
    topEndpoints: [
      { uri: '/api/v1/projects', method: 'GET', count: 850, avgDurationMs: 10.5 },
      { uri: '/api/v1/admin/logs', method: 'GET', count: 420, avgDurationMs: 22.1 },
    ],
  },
  history: [
    {
      timestamp: Date.now() - 10000,
      timeLabel: '12:00:00',
      processCpu: 2.5,
      systemCpu: 6.0,
      heapUsedPercent: 25.0,
      activeConnections: 2,
      liveThreads: 34,
      qps: 0.34,
    },
    {
      timestamp: Date.now() - 5000,
      timeLabel: '12:00:05',
      processCpu: 2.8,
      systemCpu: 6.2,
      heapUsedPercent: 25.4,
      activeConnections: 2,
      liveThreads: 34,
      qps: 0.36,
    },
  ],
};

describe('AdminMetricsPage Component', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders loading state initially and then displays telemetry header and KPI cards', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    expect(screen.getByText(/Connecting to Spring Boot Actuator probes/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });

    // Verify Overall Status Badge
    expect(screen.getAllByText('UP').length).toBeGreaterThan(0);
    expect(screen.getByText('Actuator 3.3.5')).toBeInTheDocument();

    // Verify KPI Cards
    expect(screen.getByText('Process CPU')).toBeInTheDocument();
    expect(screen.getByText('Heap Memory')).toBeInTheDocument();
    expect(screen.getByText('Hikari Database Pool')).toBeInTheDocument();
    expect(screen.getByText('HTTP API Traffic')).toBeInTheDocument();
  });

  it('renders Overview tab with subsystem health cards and node details', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/Subsystem Health Status Matrix/i)).toBeInTheDocument();
    });

    expect(screen.getByText('PostgreSQL Database')).toBeInTheDocument();
    expect(screen.getByText('Playwright Browser Engine')).toBeInTheDocument();
    expect(screen.getByText(/Cluster Node:/i)).toBeInTheDocument();
    expect(screen.getByText('test-cluster-host')).toBeInTheDocument();
  });

  it('switches to JVM & Compute Runtime tab and allows triggering manual GC', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);
    vi.mocked(api.triggerGarbageCollection).mockResolvedValue({
      status: 'SUCCESS',
      reclaimedBytes: 10485760, // 10 MB
      beforeUsedBytes: 268435456,
      afterUsedBytes: 257949696,
      timestamp: new Date().toISOString(),
    });

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });

    // Switch to JVM tab
    const jvmTabBtn = screen.getByRole('button', { name: /JVM & Compute Runtime/i });
    await act(async () => {
      fireEvent.click(jvmTabBtn);
    });

    expect(screen.getByText('Garbage Collector Telemetry')).toBeInTheDocument();
    expect(screen.getByText('Thread Pool State Distribution')).toBeInTheDocument();
    expect(screen.getByText('RUNNABLE')).toBeInTheDocument();

    // Trigger GC
    const gcBtn = screen.getByRole('button', { name: /Trigger GC/i });
    await act(async () => {
      fireEvent.click(gcBtn);
    });

    expect(api.triggerGarbageCollection).toHaveBeenCalledTimes(1);
    await waitFor(() => {
      expect(screen.getByText(/Garbage collection completed/i)).toBeInTheDocument();
    });
  });

  it('switches to Database & HikariCP tab and renders pool metrics', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });

    // Switch to Database tab
    const dbTabBtn = screen.getByRole('button', { name: /Database & HikariCP/i });
    await act(async () => {
      fireEvent.click(dbTabBtn);
    });

    expect(screen.getByText('Pool Saturation')).toBeInTheDocument();
    expect(screen.getByText('20.0%')).toBeInTheDocument();
    expect(screen.getByText('Ping Latency')).toBeInTheDocument();
    expect(screen.getByText('3 ms')).toBeInTheDocument();
    expect(screen.getByText('Queue & Contention')).toBeInTheDocument();
  });

  it('switches to Storage & Partitions tab and renders volume partition cards', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });

    // Switch to Storage tab
    const storageTabBtn = screen.getByRole('button', { name: /Storage & Partitions/i });
    await act(async () => {
      fireEvent.click(storageTabBtn);
    });

    expect(screen.getByText('OpenAutomate Authoritative Volume Partitions')).toBeInTheDocument();
    expect(screen.getByText('/data/open-automate/workspaces')).toBeInTheDocument();
    expect(screen.getByText('/data/open-automate/artifacts')).toBeInTheDocument();
  });

  it('switches to HTTP & Traffic Analytics tab and renders throughput & status code breakdown', async () => {
    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });

    // Switch to Traffic tab
    const trafficTabBtn = screen.getByRole('button', { name: /HTTP & Traffic Analytics/i });
    await act(async () => {
      fireEvent.click(trafficTabBtn);
    });

    expect(screen.getByText('Throughput (QPS)')).toBeInTheDocument();
    expect(screen.getByText('HTTP Status Code Distribution')).toBeInTheDocument();
    expect(screen.getByText('2xx Success')).toBeInTheDocument();
    expect(screen.getByText('Top Active REST Endpoints')).toBeInTheDocument();
    expect(screen.getByText('/api/v1/projects')).toBeInTheDocument();
  });

  it('displays error banner and retry action when telemetry request fails', async () => {
    vi.mocked(api.getSystemTelemetry).mockRejectedValue(new Error('Connection timeout to actuator'));

    render(
      <MemoryRouter>
        <AdminMetricsPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Connection timeout to actuator')).toBeInTheDocument();
    });

    const retryBtn = screen.getByRole('button', { name: /Retry/i });
    expect(retryBtn).toBeInTheDocument();

    vi.mocked(api.getSystemTelemetry).mockResolvedValue(mockTelemetry);
    await act(async () => {
      fireEvent.click(retryBtn);
    });

    await waitFor(() => {
      expect(screen.getByText('System Health & Metrics')).toBeInTheDocument();
    });
  });
});
