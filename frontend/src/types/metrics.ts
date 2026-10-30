export interface NodeInfo {
  nodeId: string;
  hostname: string;
  ipAddress: string;
  port: number;
  incarnationId: string;
  clusterActiveNodes: number;
}

export interface SubsystemHealth {
  name: string;
  status: 'UP' | 'DEGRADED' | 'DOWN';
  description?: string;
  latencyMs?: number | null;
  details?: Record<string, any>;
}

export interface MemoryTelemetry {
  usedBytes: number;
  committedBytes: number;
  maxBytes: number;
  usedPercent: number;
}

export interface CpuTelemetry {
  processCpuPercent: number;
  systemCpuPercent: number;
  availableProcessors: number;
  systemLoadAverage: number;
}

export interface ThreadsTelemetry {
  liveThreads: number;
  peakThreads: number;
  daemonThreads: number;
  states?: Record<string, number>;
}

export interface GcTelemetry {
  collectionCount: number;
  collectionTimeMs: number;
  memoryAllocatedBytes: number;
}

export interface HikariPoolTelemetry {
  poolName: string;
  activeConnections: number;
  idleConnections: number;
  totalConnections: number;
  maxPoolSize: number;
  minIdleConnections: number;
  threadsAwaitingConnection: number;
  poolSaturationPercent: number;
  validationLatencyMs?: number | null;
}

export interface StorageTelemetry {
  name: string;
  path: string;
  totalBytes: number;
  freeBytes: number;
  usableBytes: number;
  usedBytes: number;
  usedPercent: number;
  status: 'UP' | 'DEGRADED' | 'DOWN';
}

export interface EndpointMetric {
  uri: string;
  method: string;
  count: number;
  avgDurationMs: number;
}

export interface HttpTrafficTelemetry {
  totalRequests: number;
  qps: number;
  status2xx: number;
  status3xx: number;
  status4xx: number;
  status5xx: number;
  avgLatencyMs: number;
  maxLatencyMs: number;
  p95LatencyMs: number;
  topEndpoints: EndpointMetric[];
}

export interface TelemetryTimeseriesPoint {
  timestamp: number;
  timeLabel: string;
  processCpu: number;
  systemCpu: number;
  heapUsedPercent: number;
  activeConnections: number;
  liveThreads: number;
  qps: number;
}

export interface SystemTelemetryResponse {
  timestamp: string;
  overallStatus: 'UP' | 'DEGRADED' | 'DOWN';
  uptimeSeconds: number;
  startTime: string;
  javaVersion: string;
  jvmVendor: string;
  springBootVersion: string;
  node: NodeInfo;
  subsystems: SubsystemHealth[];
  heap: MemoryTelemetry;
  nonHeap: MemoryTelemetry;
  cpu: CpuTelemetry;
  threads: ThreadsTelemetry;
  gc: GcTelemetry;
  database: HikariPoolTelemetry;
  storage: StorageTelemetry[];
  http: HttpTrafficTelemetry;
  history: TelemetryTimeseriesPoint[];
}

export interface ManualGcResult {
  status: string;
  reclaimedBytes: number;
  beforeUsedBytes: number;
  afterUsedBytes: number;
  timestamp: string;
}

