import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ScheduleManagementModal } from '../components/suites/ScheduleManagementModal';
import { api } from '../api/client';
import { SuiteSchedule, TestSuite } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listSchedules: vi.fn(),
    getSchedule: vi.fn(),
    createSchedule: vi.fn(),
    updateSchedule: vi.fn(),
    toggleSchedule: vi.fn(),
    deleteSchedule: vi.fn(),
    triggerSchedule: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    apiError?: any;
    constructor(msg: string, status: number, apiError?: any) {
      super(msg);
      this.status = status;
      this.apiError = apiError;
    }
  },
}));

const mockSuites: TestSuite[] = [
  {
    schemaVersion: '1.0',
    id: 'suite-001',
    name: 'Smoke Test Suite',
    description: 'Critical smoke tests',
    tags: ['smoke'],
    failurePolicy: 'CONTINUE_ON_FAILURE',
    browserMode: 'ISOLATED',
    testCasesCount: 2,
    testCases: [],
    createdAt: '2026-10-20T10:00:00Z',
    updatedAt: '2026-10-20T10:00:00Z',
  },
  {
    schemaVersion: '1.0',
    id: 'suite-002',
    name: 'Regression Suite',
    description: 'Full regression',
    tags: ['regression'],
    failurePolicy: 'STOP_ON_FAILURE',
    browserMode: 'ISOLATED',
    testCasesCount: 5,
    testCases: [],
    createdAt: '2026-10-20T10:00:00Z',
    updatedAt: '2026-10-20T10:00:00Z',
  },
];

const mockSchedules: SuiteSchedule[] = [
  {
    id: 'sched-1',
    projectId: 'proj-1',
    suiteId: 'suite-001',
    name: 'Nightly Smoke Run',
    description: 'Runs daily at midnight',
    cronExpression: '0 0 0 * * ?',
    timeZone: 'UTC',
    enabled: true,
    parallelWorkers: 2,
    headless: true,
    browserMode: 'ISOLATED',
    failurePolicy: 'CONTINUE_ON_FAILURE',
    gitRevision: 'main',
    misfirePolicy: 'FIRE_ONCE_ON_RESTART',
    nextRunAt: '2026-10-25T00:00:00Z',
    lastRunAt: '2026-10-24T00:00:00Z',
    lastRunStatus: 'PASSED',
  },
  {
    id: 'sched-2',
    projectId: 'proj-1',
    suiteId: 'suite-002',
    name: 'Hourly Sanity',
    description: 'Runs every hour',
    cronExpression: '0 0 * * * ?',
    timeZone: 'America/New_York',
    enabled: false,
    parallelWorkers: 1,
    headless: true,
    browserMode: 'ISOLATED',
    failurePolicy: 'STOP_ON_FAILURE',
    gitRevision: 'HEAD',
    misfirePolicy: 'IGNORE',
    nextRunAt: undefined,
    lastRunAt: '2026-10-24T12:00:00Z',
    lastRunStatus: 'FAILED',
  },
];

describe('ScheduleManagementModal Component', () => {
  const onClose = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listSchedules).mockResolvedValue([...mockSchedules]);
  });

  it('renders modal with list of schedules and status badges', async () => {
    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    expect(screen.getByText('Suite Schedules')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByText('Nightly Smoke Run')).toBeInTheDocument();
      expect(screen.getByText('Hourly Sanity')).toBeInTheDocument();
    });

    expect(screen.getByText('ACTIVE')).toBeInTheDocument();
    expect(screen.getByText('DISABLED')).toBeInTheDocument();
    expect(screen.getByText('0 0 0 * * ?')).toBeInTheDocument();
    expect(screen.getByText('PASSED')).toBeInTheDocument();
    expect(screen.getByText('FAILED')).toBeInTheDocument();
  });

  it('filters schedules by test suite', async () => {
    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Nightly Smoke Run')).toBeInTheDocument();
    });

    // Select filter: suite-002
    const filterSelect = screen.getByRole('combobox');
    fireEvent.change(filterSelect, { target: { value: 'suite-002' } });

    expect(screen.queryByText('Nightly Smoke Run')).not.toBeInTheDocument();
    expect(screen.getByText('Hourly Sanity')).toBeInTheDocument();
  });

  it('validates required fields when creating schedule', async () => {
    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('New Schedule')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('New Schedule'));

    expect(screen.getByText('Create New Suite Schedule')).toBeInTheDocument();

    // Clear name and try submitting
    const submitBtn = screen.getByText('Create Schedule');
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Schedule name is required')).toBeInTheDocument();
    expect(api.createSchedule).not.toHaveBeenCalled();
  });

  it('creates a new schedule with cron preset selection and submits successfully', async () => {
    const newSchedule: SuiteSchedule = {
      id: 'sched-new',
      projectId: 'proj-1',
      suiteId: 'suite-001',
      name: 'Daily 9 AM Run',
      cronExpression: '0 0 9 * * ?',
      timeZone: 'UTC',
      enabled: true,
      parallelWorkers: 1,
      headless: true,
      browserMode: 'ISOLATED',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      gitRevision: 'main',
      misfirePolicy: 'FIRE_ONCE_ON_RESTART',
    };
    vi.mocked(api.createSchedule).mockResolvedValue(newSchedule);

    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('New Schedule')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('New Schedule'));

    // Fill form
    const nameInput = screen.getByPlaceholderText('e.g. Nightly Regression');
    fireEvent.change(nameInput, { target: { value: 'Daily 9 AM Run' } });

    // Click cron preset "Daily at 9 AM"
    const presetBtn = screen.getByText('Daily at 9 AM');
    fireEvent.click(presetBtn);

    const cronInput = screen.getByPlaceholderText('e.g. 0 0 0 * * ?') as HTMLInputElement;
    expect(cronInput.value).toBe('0 0 9 * * ?');

    const submitBtn = screen.getByText('Create Schedule');
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(api.createSchedule).toHaveBeenCalledWith(
        'proj-1',
        expect.objectContaining({
          name: 'Daily 9 AM Run',
          cronExpression: '0 0 9 * * ?',
          suiteId: 'suite-001',
          parallelWorkers: 1,
          headless: true,
        })
      );
    });

    expect(await screen.findByText('Daily 9 AM Run')).toBeInTheDocument();
  });

  it('toggles schedule enabled state and triggers API call', async () => {
    const toggledSchedule = { ...mockSchedules[0], enabled: false };
    vi.mocked(api.toggleSchedule).mockResolvedValue(toggledSchedule);

    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Nightly Smoke Run')).toBeInTheDocument();
    });

    const activeBadge = screen.getByText('ACTIVE');
    fireEvent.click(activeBadge);

    await waitFor(() => {
      expect(api.toggleSchedule).toHaveBeenCalledWith('proj-1', 'sched-1', false);
    });
  });

  it('triggers schedule immediately via Run Now button', async () => {
    vi.mocked(api.triggerSchedule).mockResolvedValue(undefined);

    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Nightly Smoke Run')).toBeInTheDocument();
    });

    const runNowButtons = screen.getAllByText('Run Now');
    fireEvent.click(runNowButtons[0]);

    await waitFor(() => {
      expect(api.triggerSchedule).toHaveBeenCalledWith('proj-1', 'sched-1');
    });

    expect(await screen.findByText(/Execution triggered successfully/)).toBeInTheDocument();
  });

  it('deletes a schedule after confirmation', async () => {
    vi.mocked(api.deleteSchedule).mockResolvedValue(undefined);

    render(
      <ScheduleManagementModal
        isOpen={true}
        onClose={onClose}
        projectId="proj-1"
        suites={mockSuites}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Nightly Smoke Run')).toBeInTheDocument();
    });

    const deleteButtons = screen.getAllByTitle('Delete Schedule');
    fireEvent.click(deleteButtons[0]);

    expect(screen.getByText(/Are you sure you want to delete the schedule/)).toBeInTheDocument();

    const confirmBtns = screen.getAllByRole('button', { name: 'Delete Schedule' });
    fireEvent.click(confirmBtns[confirmBtns.length - 1]);

    await waitFor(() => {
      expect(api.deleteSchedule).toHaveBeenCalledWith('proj-1', 'sched-1');
    });
  });
});
