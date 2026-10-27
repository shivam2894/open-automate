export interface LogSource {
  id: string;
  name: string;
  filename: string;
  sizeBytes: number;
  lastModified: string | null;
  available: boolean;
  active: boolean;
  nodeId: string;
}

export interface LogEntry {
  id: string;
  timestamp: string;
  level: string;
  logger: string;
  threadName: string;
  message: string;
  appName: string;
  appVersion: string;
  nodeId: string;
  correlationId?: string | null;
  projectId?: string | null;
  testCaseId?: string | null;
  suiteId?: string | null;
  executionId?: string | null;
  exception?: string | null;
  exceptionMessage?: string | null;
  stackTrace?: string | null;
  source: string;
}

export interface LogSummary {
  totalMatches: number;
  errorCount: number;
  warnCount: number;
  infoCount: number;
  debugCount: number;
  traceCount: number;
}

export interface LogHistogramBucket {
  bucketStart: string;
  bucketEnd: string;
  total: number;
  error: number;
  warn: number;
  info: number;
  debug: number;
  trace: number;
}

export interface LogPageResponse {
  content: LogEntry[];
  page: number;
  size: number;
  totalMatches: number;
  hasMore: boolean;
  summary: LogSummary;
  histogram: LogHistogramBucket[];
  scanTruncated?: boolean;
  filesSearched?: number;
  archivesSearched?: number;
}

export interface LogQueryFilter {
  source: string;
  levels?: string[];
  from?: string;
  to?: string;
  search?: string;
  correlationId?: string;
  projectId?: string;
  testCaseId?: string;
  suiteId?: string;
  executionId?: string;
  logger?: string;
  nodeId?: string;
  page?: number;
  size?: number;
  sortOrder?: 'ASC' | 'DESC';
}
