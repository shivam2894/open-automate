import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AdminLogExplorerPage } from '../pages/AdminLogExplorerPage';
import { LogRecordInspector } from '../components/admin/logs/LogRecordInspector';
import * as adminLogsApi from '../api/adminLogs';
import { LogSource, LogPageResponse, LogEntry } from '../types/logs';

vi.mock('../api/adminLogs', () => ({
  fetchLogSources: vi.fn(),
  queryLogs: vi.fn(),
  fetchNearbyEntries: vi.fn(),
  getExportUrl: vi.fn(),
  createLogEventSource: vi.fn(),
}));

const mockSources: LogSource[] = [
  {
    id: 'application',
    name: 'General Application',
    filename: 'application.log',
    sizeBytes: 1024,
    lastModified: '2026-10-26T12:00:00Z',
    available: true,
    active: true,
    nodeId: 'node-1',
  },
  {
    id: 'api',
    name: 'API & HTTP Requests',
    filename: 'api.log',
    sizeBytes: 2048,
    lastModified: '2026-10-26T12:05:00Z',
    available: true,
    active: true,
    nodeId: 'node-1',
  },
];

const mockEntries: LogEntry[] = [
  {
    id: 'application:1698321600000:1',
    timestamp: '2026-10-26T12:00:00.000Z',
    level: 'ERROR',
    logger: 'com.openautomate.service.ProjectService',
    threadName: 'exec-1',
    message: 'Failed to create project workspace directory',
    appName: 'openautomate-backend',
    appVersion: '0.1.0-SNAPSHOT',
    nodeId: 'node-1',
    correlationId: 'corr-1111',
    projectId: 'proj-ecommerce',
    testCaseId: null,
    suiteId: null,
    executionId: 'exec-999',
    exception: 'java.io.IOException',
    exceptionMessage: 'Permission denied',
    stackTrace: 'java.io.IOException: Permission denied\n\tat com.openautomate...',
    source: 'application',
  },
  {
    id: 'application:1698321660000:2',
    timestamp: '2026-10-26T12:01:00.000Z',
    level: 'INFO',
    logger: 'com.openautomate.service.UserService',
    threadName: 'http-nio-8080-exec-2',
    message: 'User authentication successful for alice@openautomate.local',
    appName: 'openautomate-backend',
    appVersion: '0.1.0-SNAPSHOT',
    nodeId: 'node-1',
    correlationId: 'corr-2222',
    projectId: null,
    testCaseId: null,
    suiteId: null,
    executionId: null,
    exception: null,
    exceptionMessage: null,
    stackTrace: null,
    source: 'application',
  },
];

const mockPageResponse: LogPageResponse = {
  content: mockEntries,
  page: 0,
  size: 50,
  totalMatches: 2,
  hasMore: false,
  summary: {
    totalMatches: 2,
    errorCount: 1,
    warnCount: 0,
    infoCount: 1,
    debugCount: 0,
    traceCount: 0,
  },
  histogram: [
    {
      bucketStart: '2026-10-26T12:00:00.000Z',
      bucketEnd: '2026-10-26T12:05:00.000Z',
      total: 2,
      error: 1,
      warn: 0,
      info: 1,
      debug: 0,
      trace: 0,
    },
  ],
};

describe('AdminLogExplorerPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(adminLogsApi.fetchLogSources).mockResolvedValue(mockSources);
    vi.mocked(adminLogsApi.queryLogs).mockResolvedValue(mockPageResponse);
    vi.mocked(adminLogsApi.fetchNearbyEntries).mockResolvedValue(mockEntries);
    vi.mocked(adminLogsApi.getExportUrl).mockReturnValue('/api/v1/admin/logs/export?format=csv');
  });

  it('renders page title, summary metrics, and sources sidebar', async () => {
    render(<AdminLogExplorerPage />);

    expect(screen.getByText('Application Log Explorer')).toBeInTheDocument();
    expect(screen.getByText(/Explore application events/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('General Application')).toBeInTheDocument();
      expect(screen.getByText('API & HTTP Requests')).toBeInTheDocument();
    });

    // Check summary cards
    await waitFor(() => {
      expect(screen.getByText('Matching Events')).toBeInTheDocument();
      expect(screen.getByText('Errors & Fatal')).toBeInTheDocument();
    });
  });

  it('renders LogRecordInspector directly', () => {
    render(
      <LogRecordInspector
        entry={mockEntries[0]}
        onClose={() => {}}
      />
    );
    expect(screen.getByText('Metadata Fields')).toBeInTheDocument();
  });

  it('renders log entries inside stream table', async () => {
    render(<AdminLogExplorerPage />);

    await waitFor(() => {
      expect(screen.getByText('Failed to create project workspace directory')).toBeInTheDocument();
      expect(screen.getByText(/User authentication successful for alice/i)).toBeInTheDocument();
      expect(screen.getAllByText('ERROR').length).toBeGreaterThanOrEqual(1);
      expect(screen.getAllByText('INFO').length).toBeGreaterThanOrEqual(1);
    });
  });

  it('opens record details inspector when a row is clicked and allows closing', async () => {
    render(<AdminLogExplorerPage />);

    await waitFor(() => {
      expect(screen.getAllByTestId('log-entry-row')).toHaveLength(2);
    });

    const rows = screen.getAllByTestId('log-entry-row');
    fireEvent.click(rows[0]);

    // Inspector should open with metadata and copy buttons
    await waitFor(() => {
      expect(screen.getByText('Metadata Fields')).toBeInTheDocument();
      expect(screen.getByText('Copy JSON')).toBeInTheDocument();
      expect(screen.getByText('Permission denied')).toBeInTheDocument();
    });

    // Click close inspector button
    const closeBtn = screen.getByTitle('Close Inspector (Esc)');
    fireEvent.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByText('Metadata Fields')).not.toBeInTheDocument();
    });
  });

  it('filters by search input when Enter is pressed', async () => {
    render(<AdminLogExplorerPage />);

    const searchInput = screen.getByPlaceholderText(/Search messages, loggers/i);
    fireEvent.change(searchInput, { target: { value: 'workspace' } });
    fireEvent.keyDown(searchInput, { key: 'Enter', code: 'Enter' });

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          search: 'workspace',
          page: 0,
        })
      );
    });
  });

  it('toggles severity filter buttons', async () => {
    render(<AdminLogExplorerPage />);

    // Click ERROR severity button
    const errorBtn = screen.getAllByRole('button', { name: 'ERROR' })[0];
    fireEvent.click(errorBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          levels: ['ERROR'],
        })
      );
    });
  });

  it('starts and stops Live Tail stream', async () => {
    const mockEventSource = {
      addEventListener: vi.fn(),
      close: vi.fn(),
      readyState: 1,
    } as unknown as EventSource;

    vi.mocked(adminLogsApi.createLogEventSource).mockReturnValue(mockEventSource);

    render(<AdminLogExplorerPage />);

    const liveBtn = screen.getByTitle('Start Live Tail stream');
    fireEvent.click(liveBtn);

    await waitFor(() => {
      expect(adminLogsApi.createLogEventSource).toHaveBeenCalled();
    });

    // Should display Connecting or Live status
    expect(screen.getByText(/CONNECTING|LIVE/)).toBeInTheDocument();

    // Click Stop button
    const stopBtn = screen.getByTitle('Stop live tail stream');
    fireEvent.click(stopBtn);

    expect(mockEventSource.close).toHaveBeenCalled();
    expect(screen.getByText('STOPPED')).toBeInTheDocument();
  });

  it('opens surrounding context modal when View Context is clicked', async () => {
    render(<AdminLogExplorerPage />);

    await waitFor(() => {
      expect(screen.getAllByTestId('log-entry-row')).toHaveLength(2);
    });

    const rows = screen.getAllByTestId('log-entry-row');
    fireEvent.click(rows[0]);

    await waitFor(() => {
      expect(screen.getByText('View Context')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('View Context'));

    await waitFor(() => {
      expect(screen.getByText('Event Context Explorer')).toBeInTheDocument();
      expect(adminLogsApi.fetchNearbyEntries).toHaveBeenCalledWith('application', '2026-10-26T12:00:00.000Z', 10);
    });
  });

  it('allows single-day historical log selection and triggers query with derived boundaries', async () => {
    render(<AdminLogExplorerPage />);

    // Open time dropdown
    const timeBtn = screen.getByLabelText(/Time and Date Range Selector/i);
    fireEvent.click(timeBtn);

    // Click Single Day tab
    const singleDayTab = screen.getByRole('button', { name: 'Single Day' });
    fireEvent.click(singleDayTab);

    // Click Yesterday quick button
    const yesterdayBtn = screen.getByRole('button', { name: 'Yesterday' });
    fireEvent.click(yesterdayBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          from: expect.any(String),
          to: expect.any(String),
          page: 0,
        })
      );
    });

    // Check that historical mode stepper is displayed
    expect(screen.getByTitle('Previous Day')).toBeInTheDocument();
    expect(screen.getByTitle('Next Day')).toBeInTheDocument();
    expect(screen.getByTitle(/Return to latest live activity/i)).toBeInTheDocument();
  });

  it('navigates to previous day using stepper', async () => {
    render(<AdminLogExplorerPage />);

    // Switch to single day mode
    const timeBtn = screen.getByLabelText(/Time and Date Range Selector/i);
    fireEvent.click(timeBtn);
    fireEvent.click(screen.getByRole('button', { name: 'Single Day' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yesterday' }));

    await waitFor(() => {
      expect(screen.getByTitle('Previous Day')).toBeInTheDocument();
    });

    // Click Previous Day button
    const prevDayBtn = screen.getByTitle('Previous Day');
    fireEvent.click(prevDayBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledTimes(3); // mount + yesterday + prevDay
    });
  });

  it('renders full date and time in log table rows', async () => {
    render(<AdminLogExplorerPage />);

    await waitFor(() => {
      expect(screen.getAllByTestId('log-entry-row')).toHaveLength(2);
    });

    // The table header should say Date & Time
    expect(screen.getByText('Date & Time')).toBeInTheDocument();
    // And rows should show formatted date
    expect(screen.getAllByText(/26 Oct 2026/).length).toBeGreaterThanOrEqual(1);
  });

  it('transitions back to live activity when Return to Live is clicked', async () => {
    render(<AdminLogExplorerPage />);

    // Switch to historical
    const timeBtn = screen.getByLabelText(/Time and Date Range Selector/i);
    fireEvent.click(timeBtn);
    fireEvent.click(screen.getByRole('button', { name: 'Single Day' }));
    fireEvent.click(screen.getByRole('button', { name: 'Yesterday' }));

    await waitFor(() => {
      expect(screen.getByTitle(/Return to latest live activity/i)).toBeInTheDocument();
    });

    // Click Return to Live button
    const returnToLiveBtn = screen.getByTitle(/Return to latest live activity/i);
    fireEvent.click(returnToLiveBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          from: undefined,
          to: undefined,
          page: 0,
        })
      );
    });
  });

  it('switches between Log Stream and Visual Analytics views smoothly', async () => {
    render(<AdminLogExplorerPage />);

    // Verify initial stream view
    expect(screen.getByRole('button', { name: /Log Stream/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Visual Analytics/i })).toBeInTheDocument();

    // Click Visual Analytics tab
    const analyticsBtn = screen.getByRole('button', { name: /Visual Analytics/i });
    fireEvent.click(analyticsBtn);

    // Verify Grafana analytics components are displayed
    await waitFor(() => {
      expect(screen.getByText('Reliability Score')).toBeInTheDocument();
      expect(screen.getByText('Log Severity Composition')).toBeInTheDocument();
      expect(screen.getByText('Subsystem Log Chatter Breakdown')).toBeInTheDocument();
      expect(screen.getByText('Exception & Failure Signatures')).toBeInTheDocument();
      expect(screen.getByText('Top Active Loggers & Services')).toBeInTheDocument();
    });

    // Click an exception card to filter
    const exceptionCard = screen.getByText('IOException');
    expect(exceptionCard).toBeInTheDocument();
    fireEvent.click(exceptionCard);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          search: 'IOException',
          page: 0,
        })
      );
    });

    // Switch back to Log Stream view
    const streamBtn = screen.getByRole('button', { name: /Log Stream/i });
    fireEvent.click(streamBtn);

    await waitFor(() => {
      expect(screen.getByText('Date & Time')).toBeInTheDocument();
      expect(screen.queryByText('Log Severity Composition')).not.toBeInTheDocument();
    });
  });

  it('allows drill-down on subsystem chatter and navigating back to all categories', async () => {
    render(<AdminLogExplorerPage />);

    // Switch to Visual Analytics
    const analyticsBtn = screen.getByRole('button', { name: /Visual Analytics/i });
    fireEvent.click(analyticsBtn);

    await waitFor(() => {
      expect(screen.getByText('Subsystem Log Chatter Breakdown')).toBeInTheDocument();
    });

    // Click General Application subsystem row inside the breakdown
    const subsystemRow = screen.getAllByText('General Application').find(el => el.closest('.group'));
    expect(subsystemRow).toBeTruthy();
    fireEvent.click(subsystemRow!);

    await waitFor(() => {
      // Both the top banner and card header "Back" buttons should appear
      expect(screen.getByRole('button', { name: /Back to All Categories/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Back to All Subsystems/i })).toBeInTheDocument();
    });

    // Click "Back to All Subsystems" button
    const backBtn = screen.getByRole('button', { name: /Back to All Subsystems/i });
    fireEvent.click(backBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.objectContaining({
          source: 'all',
          page: 0,
        })
      );
      expect(screen.queryByRole('button', { name: /Back to All Subsystems/i })).not.toBeInTheDocument();
    });
  });

  it('allows filtering by active logger and clearing logger filter to go back', async () => {
    render(<AdminLogExplorerPage />);

    // Switch to Visual Analytics
    const analyticsBtn = screen.getByRole('button', { name: /Visual Analytics/i });
    fireEvent.click(analyticsBtn);

    await waitFor(() => {
      expect(screen.getByText('Top Active Loggers & Services')).toBeInTheDocument();
    });

    // Click ProjectService logger
    const loggerRow = screen.getByText('ProjectService');
    fireEvent.click(loggerRow);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Back to All Loggers/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Back to All Categories/i })).toBeInTheDocument();
    });

    // Click "Back to All Loggers" button
    const backLoggerBtn = screen.getByRole('button', { name: /Back to All Loggers/i });
    fireEvent.click(backLoggerBtn);

    await waitFor(() => {
      expect(adminLogsApi.queryLogs).toHaveBeenCalledWith(
        expect.not.objectContaining({
          logger: expect.anything(),
        })
      );
      expect(screen.queryByRole('button', { name: /Back to All Loggers/i })).not.toBeInTheDocument();
    });
  });
});
