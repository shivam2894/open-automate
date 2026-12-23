import React, { useState, useEffect, useMemo } from 'react';
import {
  X,
  Clock,
  Plus,
  Play,
  Trash2,
  Edit2,
  CheckCircle2,
  AlertCircle,
  Globe,
  GitBranch,
  RefreshCw,
  Sliders,
} from 'lucide-react';
import { api } from '../../api/client';
import { getUserFriendlyError } from '../../utils/errorHandler';
import {
  SuiteSchedule,
  TestSuite,
  CreateSchedulePayload,
  UpdateSchedulePayload,
  MisfirePolicy,
  SuiteBrowserMode,
  FailurePolicy,
} from '../../types';
import { ConfirmModal } from '../common/ConfirmModal';

interface ScheduleManagementModalProps {
  isOpen: boolean;
  onClose: () => void;
  projectId: string;
  initialSuiteId?: string | null;
  suites: TestSuite[];
}

const CRON_PRESETS = [
  { label: 'Every Hour', expression: '0 0 * * * ?', desc: 'At the start of every hour' },
  { label: 'Daily at Midnight', expression: '0 0 0 * * ?', desc: 'Every day at 00:00:00' },
  { label: 'Daily at 9 AM', expression: '0 0 9 * * ?', desc: 'Every day at 09:00:00' },
  { label: 'Weekdays at 9 AM', expression: '0 0 9 ? * MON-FRI', desc: 'Monday through Friday at 09:00:00' },
  { label: 'Every 15 Minutes', expression: '0 0/15 * * * ?', desc: 'Every 15 minutes past the hour' },
];

const COMMON_TIMEZONES = [
  'UTC',
  'America/New_York',
  'America/Chicago',
  'America/Denver',
  'America/Los_Angeles',
  'Europe/London',
  'Europe/Paris',
  'Europe/Berlin',
  'Asia/Tokyo',
  'Asia/Shanghai',
  'Asia/Kolkata',
  'Asia/Singapore',
  'Australia/Sydney',
];

export const ScheduleManagementModal: React.FC<ScheduleManagementModalProps> = ({
  isOpen,
  onClose,
  projectId,
  initialSuiteId,
  suites,
}) => {
  const [schedules, setSchedules] = useState<SuiteSchedule[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  // Filter suite ID
  const [selectedSuiteFilter, setSelectedSuiteFilter] = useState<string>(initialSuiteId || 'ALL');

  // Form mode: 'LIST' | 'CREATE' | 'EDIT'
  const [viewMode, setViewMode] = useState<'LIST' | 'CREATE' | 'EDIT'>('LIST');
  const [editingSchedule, setEditingSchedule] = useState<SuiteSchedule | null>(null);

  // Form states
  const [formSuiteId, setFormSuiteId] = useState<string>('');
  const [formName, setFormName] = useState<string>('');
  const [formDescription, setFormDescription] = useState<string>('');
  const [formCron, setFormCron] = useState<string>('0 0 0 * * ?');
  const [formTimeZone, setFormTimeZone] = useState<string>('UTC');
  const [formCustomTimeZone, setFormCustomTimeZone] = useState<string>('');
  const [formGitRevision, setFormGitRevision] = useState<string>('main');
  const [formParallelWorkers, setFormParallelWorkers] = useState<number>(1);
  const [formHeadless, setFormHeadless] = useState<boolean>(true);
  const [formBrowserMode, setFormBrowserMode] = useState<SuiteBrowserMode>('ISOLATED');
  const [formFailurePolicy, setFormFailurePolicy] = useState<FailurePolicy>('CONTINUE_ON_FAILURE');
  const [formMisfirePolicy, setFormMisfirePolicy] = useState<MisfirePolicy>('FIRE_ONCE_ON_RESTART');
  const [formEnabled, setFormEnabled] = useState<boolean>(true);
  const [formSubmitting, setFormSubmitting] = useState(false);
  const [formErrors, setFormErrors] = useState<Record<string, string>>({});

  // Deletion modal state
  const [scheduleToDelete, setScheduleToDelete] = useState<SuiteSchedule | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);

  // Triggering state
  const [triggeringId, setTriggeringId] = useState<string | null>(null);

  // Load schedules
  const loadSchedules = async () => {
    setIsLoading(true);
    setErrorMessage(null);
    try {
      const data = await api.listSchedules(projectId);
      setSchedules(data);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to load schedules. Please try again.', 'ScheduleManagementModal.loadSchedules'),
      );
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    if (isOpen) {
      loadSchedules();
      if (initialSuiteId) {
        setSelectedSuiteFilter(initialSuiteId);
      } else {
        setSelectedSuiteFilter('ALL');
      }
      setViewMode('LIST');
      setErrorMessage(null);
      setSuccessMessage(null);
    }
  }, [isOpen, projectId, initialSuiteId]);

  // Filtered schedules list
  const filteredSchedules = useMemo(() => {
    if (selectedSuiteFilter === 'ALL') {
      return schedules;
    }
    return schedules.filter((s) => s.suiteId === selectedSuiteFilter);
  }, [schedules, selectedSuiteFilter]);

  // Suite lookup map
  const suiteMap = useMemo(() => {
    const map = new Map<string, TestSuite>();
    suites.forEach((s) => map.set(s.id, s));
    return map;
  }, [suites]);

  // Reset form to defaults
  const resetForm = (suiteIdDefault?: string) => {
    const fallbackSuiteId = suiteIdDefault || (suites.length > 0 ? suites[0].id : '');
    setFormSuiteId(fallbackSuiteId);
    setFormName('');
    setFormDescription('');
    setFormCron('0 0 0 * * ?');
    setFormTimeZone('UTC');
    setFormCustomTimeZone('');
    setFormGitRevision('main');
    setFormParallelWorkers(1);
    setFormHeadless(true);
    setFormBrowserMode('ISOLATED');
    setFormFailurePolicy('CONTINUE_ON_FAILURE');
    setFormMisfirePolicy('FIRE_ONCE_ON_RESTART');
    setFormEnabled(true);
    setFormErrors({});
  };

  // Open Create Mode
  const handleOpenCreate = () => {
    const defaultSuite = selectedSuiteFilter !== 'ALL' ? selectedSuiteFilter : (suites[0]?.id || '');
    resetForm(defaultSuite);
    setEditingSchedule(null);
    setViewMode('CREATE');
    setErrorMessage(null);
    setSuccessMessage(null);
  };

  // Open Edit Mode
  const handleOpenEdit = (schedule: SuiteSchedule) => {
    setEditingSchedule(schedule);
    setFormSuiteId(schedule.suiteId);
    setFormName(schedule.name);
    setFormDescription(schedule.description || '');
    setFormCron(schedule.cronExpression);
    if (COMMON_TIMEZONES.includes(schedule.timeZone)) {
      setFormTimeZone(schedule.timeZone);
      setFormCustomTimeZone('');
    } else {
      setFormTimeZone('CUSTOM');
      setFormCustomTimeZone(schedule.timeZone);
    }
    setFormGitRevision(schedule.gitRevision || 'main');
    setFormParallelWorkers(schedule.parallelWorkers || 1);
    setFormHeadless(schedule.headless ?? true);
    setFormBrowserMode(schedule.browserMode || 'ISOLATED');
    setFormFailurePolicy(schedule.failurePolicy || 'CONTINUE_ON_FAILURE');
    setFormMisfirePolicy(schedule.misfirePolicy || 'FIRE_ONCE_ON_RESTART');
    setFormEnabled(schedule.enabled);
    setFormErrors({});
    setViewMode('EDIT');
    setErrorMessage(null);
    setSuccessMessage(null);
  };

  // Validate form
  const validateForm = (): boolean => {
    const errors: Record<string, string> = {};
    if (!formName.trim()) {
      errors.name = 'Schedule name is required';
    }
    if (!formSuiteId) {
      errors.suiteId = 'Target test suite is required';
    }
    if (!formCron.trim()) {
      errors.cron = 'Cron expression is required';
    } else {
      const parts = formCron.trim().split(/\s+/);
      if (parts.length < 6 || parts.length > 7) {
        errors.cron = 'Spring cron expression must have 6 fields (sec min hour day month dow)';
      }
    }
    const effectiveTz = formTimeZone === 'CUSTOM' ? formCustomTimeZone.trim() : formTimeZone;
    if (!effectiveTz) {
      errors.timeZone = 'Timezone is required';
    }
    if (formParallelWorkers > 1 && formBrowserMode === 'SHARED_SESSION') {
      errors.parallelWorkers = 'Parallel execution (workers > 1) requires ISOLATED browser mode';
    }
    if (formParallelWorkers < 1 || formParallelWorkers > 8) {
      errors.parallelWorkers = 'Workers must be between 1 and 8';
    }

    setFormErrors(errors);
    return Object.keys(errors).length === 0;
  };

  // Submit Create or Edit
  const handleSubmitForm = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!validateForm()) return;

    setFormSubmitting(true);
    setErrorMessage(null);
    const effectiveTz = formTimeZone === 'CUSTOM' ? formCustomTimeZone.trim() : formTimeZone;

    try {
      if (viewMode === 'CREATE') {
        const payload: CreateSchedulePayload = {
          suiteId: formSuiteId,
          name: formName.trim(),
          description: formDescription.trim() || undefined,
          cronExpression: formCron.trim(),
          timeZone: effectiveTz,
          enabled: formEnabled,
          parallelWorkers: formParallelWorkers,
          headless: formHeadless,
          browserMode: formBrowserMode,
          failurePolicy: formFailurePolicy,
          gitRevision: formGitRevision.trim() || 'main',
          misfirePolicy: formMisfirePolicy,
        };
        const created = await api.createSchedule(projectId, payload);
        setSchedules((prev) => [created, ...prev]);
        setSuccessMessage(`Schedule "${created.name}" created successfully`);
      } else if (viewMode === 'EDIT' && editingSchedule) {
        const payload: UpdateSchedulePayload = {
          name: formName.trim(),
          description: formDescription.trim() || undefined,
          cronExpression: formCron.trim(),
          timeZone: effectiveTz,
          enabled: formEnabled,
          parallelWorkers: formParallelWorkers,
          headless: formHeadless,
          browserMode: formBrowserMode,
          failurePolicy: formFailurePolicy,
          gitRevision: formGitRevision.trim() || 'main',
          misfirePolicy: formMisfirePolicy,
        };
        const updated = await api.updateSchedule(projectId, editingSchedule.id, payload);
        setSchedules((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
        setSuccessMessage(`Schedule "${updated.name}" updated successfully`);
      }
      setViewMode('LIST');
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to save schedule. Please check the cron expression and try again.', 'ScheduleManagementModal.saveSchedule'),
      );
    } finally {
      setFormSubmitting(false);
    }
  };

  // Toggle Schedule Enabled State
  const handleToggle = async (schedule: SuiteSchedule) => {
    const nextState = !schedule.enabled;
    // Optimistic UI update
    setSchedules((prev) =>
      prev.map((s) => (s.id === schedule.id ? { ...s, enabled: nextState } : s))
    );

    try {
      const updated = await api.toggleSchedule(projectId, schedule.id, nextState);
      setSchedules((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
      setSuccessMessage(
        `Schedule "${schedule.name}" is now ${nextState ? 'enabled' : 'disabled'}`
      );
    } catch (err: any) {
      // Revert optimistic update
      setSchedules((prev) =>
        prev.map((s) => (s.id === schedule.id ? { ...s, enabled: schedule.enabled } : s))
      );
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to update schedule status. Please try again.', 'ScheduleManagementModal.toggleSchedule'),
      );
    }
  };

  // Trigger Schedule Now
  const handleTriggerNow = async (schedule: SuiteSchedule) => {
    setTriggeringId(schedule.id);
    setErrorMessage(null);
    setSuccessMessage(null);
    try {
      await api.triggerSchedule(projectId, schedule.id);
      setSuccessMessage(`Execution triggered successfully for "${schedule.name}"`);
      await loadSchedules();
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, `Unable to trigger schedule "${schedule.name}". Please try again.`, 'ScheduleManagementModal.triggerSchedule'),
      );
    } finally {
      setTriggeringId(null);
    }
  };

  // Delete Schedule Confirm
  const handleDeleteConfirm = async () => {
    if (!scheduleToDelete) return;
    setIsDeleting(true);
    try {
      await api.deleteSchedule(projectId, scheduleToDelete.id);
      setSchedules((prev) => prev.filter((s) => s.id !== scheduleToDelete.id));
      setSuccessMessage(`Schedule "${scheduleToDelete.name}" deleted successfully`);
      setScheduleToDelete(null);
    } catch (err: unknown) {
      setErrorMessage(
        getUserFriendlyError(err, 'Unable to delete schedule. Please try again.', 'ScheduleManagementModal.deleteSchedule'),
      );
    } finally {
      setIsDeleting(false);
    }
  };

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-fadeIn">
      <div className="relative w-full max-w-4xl max-h-[90vh] bg-[var(--surface-card)] border border-border rounded-2xl shadow-2xl flex flex-col text-foreground overflow-hidden">
        {/* Modal Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-border bg-[var(--surface-card-muted)]">
          <div className="flex items-center gap-3">
            <div className="p-2.5 rounded-xl bg-purple-500/10 text-purple-400 border border-purple-500/20">
              <Clock className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h3 className="text-lg font-bold text-foreground">Suite Schedules</h3>
                <span className="text-xs px-2 py-0.5 rounded-full bg-surface-raised text-foreground font-mono">
                  {filteredSchedules.length} {filteredSchedules.length === 1 ? 'schedule' : 'schedules'}
                </span>
              </div>
              <p className="text-xs text-muted-foreground mt-0.5">
                Automated time-triggered suite executions with timezone support and Git revision pinning
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            {viewMode === 'LIST' && (
              <button
                onClick={handleOpenCreate}
                disabled={suites.length === 0}
                className="flex items-center gap-1.5 px-3 py-1.5 bg-purple-600 hover:bg-purple-500 disabled:opacity-50 text-white text-xs font-semibold rounded-xl transition-all shadow-md shadow-purple-600/20"
              >
                <Plus className="w-3.5 h-3.5" />
                <span>New Schedule</span>
              </button>
            )}
            <button
              onClick={onClose}
              className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised rounded-xl transition-colors"
              aria-label="Close"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Global Feedback Banners */}
        {errorMessage && (
          <div className="mx-6 mt-4 p-3 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-700 dark:text-rose-300 text-xs flex items-center justify-between">
            <div className="flex items-center gap-2">
              <AlertCircle className="w-4 h-4 shrink-0" />
              <span>{errorMessage}</span>
            </div>
            <button onClick={() => setErrorMessage(null)} className="p-1 hover:text-foreground">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {successMessage && (
          <div className="mx-6 mt-4 p-3 rounded-xl bg-emerald-500/10 border border-emerald-500/20 text-emerald-700 dark:text-emerald-300 text-xs flex items-center justify-between">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 shrink-0" />
              <span>{successMessage}</span>
            </div>
            <button onClick={() => setSuccessMessage(null)} className="p-1 hover:text-foreground">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {/* Content Area */}
        <div className="flex-1 overflow-y-auto p-6 space-y-4">
          {viewMode === 'LIST' ? (
            <>
              {/* Suite Filter Bar */}
              <div className="flex items-center justify-between gap-4 pb-2">
                <div className="flex items-center gap-2">
                  <span className="text-xs text-muted-foreground font-medium">Filter by Suite:</span>
                  <select
                    value={selectedSuiteFilter}
                    onChange={(e) => setSelectedSuiteFilter(e.target.value)}
                    className="bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-1.5 focus:outline-none focus:border-purple-500"
                  >
                    <option value="ALL">All Suites ({schedules.length})</option>
                    {suites.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name} ({s.id})
                      </option>
                    ))}
                  </select>
                </div>

                <button
                  onClick={loadSchedules}
                  disabled={isLoading}
                  className="flex items-center gap-1.5 text-xs text-muted-foreground hover:text-foreground p-1.5 rounded-lg hover:bg-surface-raised transition-colors"
                  title="Refresh schedules"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${isLoading ? 'animate-spin' : ''}`} />
                  <span>Refresh</span>
                </button>
              </div>

              {/* Schedules List or Empty State */}
              {isLoading ? (
                <div className="py-16 text-center text-muted-foreground text-sm flex flex-col items-center justify-center gap-2">
                  <RefreshCw className="w-6 h-6 animate-spin text-purple-400" />
                  <span>Loading schedules...</span>
                </div>
              ) : filteredSchedules.length === 0 ? (
                <div className="py-16 text-center border-2 border-dashed border-border rounded-2xl p-8">
                  <Clock className="w-10 h-10 text-muted-foreground mx-auto mb-3" />
                  <h4 className="text-sm font-semibold text-foreground">No schedules configured</h4>
                  <p className="text-xs text-muted-foreground mt-1 max-w-sm mx-auto">
                    {selectedSuiteFilter !== 'ALL'
                      ? 'No active schedules found for this test suite.'
                      : 'Set up time-based cron triggers to run test suites automatically.'}
                  </p>
                  <button
                    onClick={handleOpenCreate}
                    disabled={suites.length === 0}
                    className="mt-4 inline-flex items-center gap-1.5 px-3.5 py-2 bg-purple-600 hover:bg-purple-500 text-white text-xs font-semibold rounded-xl transition-all shadow-md shadow-purple-600/20"
                  >
                    <Plus className="w-4 h-4" />
                    <span>Create Schedule</span>
                  </button>
                </div>
              ) : (
                <div className="space-y-3">
                  {filteredSchedules.map((schedule) => {
                    const suite = suiteMap.get(schedule.suiteId);
                    const isTriggering = triggeringId === schedule.id;

                    return (
                      <div
                        key={schedule.id}
                        className={`p-4 rounded-xl border transition-all ${
                          schedule.enabled
                            ? 'bg-[var(--surface-card)] border-border hover:border-border'
                            : 'bg-[var(--surface-card-muted)] border-border opacity-70'
                        }`}
                      >
                        <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
                          {/* Schedule Info */}
                          <div className="space-y-2 flex-1">
                            <div className="flex items-center gap-2 flex-wrap">
                              <h4 className="text-sm font-bold text-foreground">{schedule.name}</h4>
                              <button
                                onClick={() => handleToggle(schedule)}
                                className={`text-xs px-2 py-0.5 rounded-full font-semibold flex items-center gap-1 transition-colors ${
                                  schedule.enabled
                                    ? 'bg-emerald-500/10 text-emerald-400 border border-emerald-500/20'
                                    : 'bg-surface-raised/50 text-muted-foreground border border-border'
                                }`}
                                title="Click to toggle schedule"
                              >
                                {schedule.enabled ? 'ACTIVE' : 'DISABLED'}
                              </button>
                              <span className="text-[11px] px-2 py-0.5 rounded bg-purple-500/10 dark:bg-purple-950/80 text-purple-700 dark:text-purple-300 border border-purple-800/60 font-mono">
                                Suite: {suite ? suite.name : schedule.suiteId}
                              </span>
                              <span className="text-[11px] px-2 py-0.5 rounded bg-surface-raised text-muted-foreground font-mono">
                                {schedule.id}
                              </span>
                            </div>

                            {schedule.description && (
                              <p className="text-xs text-muted-foreground">{schedule.description}</p>
                            )}

                            {/* Schedule metadata badges */}
                            <div className="flex flex-wrap items-center gap-2 pt-1 text-[11px] text-foreground">
                              <span className="flex items-center gap-1 bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border font-mono text-purple-700 dark:text-purple-300">
                                <Clock className="w-3 h-3 text-purple-400" />
                                {schedule.cronExpression}
                              </span>
                              <span className="flex items-center gap-1 bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border">
                                <Globe className="w-3 h-3 text-muted-foreground" />
                                {schedule.timeZone}
                              </span>
                              <span className="flex items-center gap-1 bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border">
                                <GitBranch className="w-3 h-3 text-indigo-400" />
                                {schedule.gitRevision || 'main'}
                              </span>
                              <span className="bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border">
                                Workers: {schedule.parallelWorkers}
                              </span>
                              <span className="bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border">
                                {schedule.headless ? 'Headless' : 'Visible'}
                              </span>
                              <span className="bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border">
                                {schedule.browserMode}
                              </span>
                              <span className="bg-[var(--surface-card)] px-2 py-0.5 rounded border border-border text-[10px] text-muted-foreground">
                                Misfire: {schedule.misfirePolicy}
                              </span>
                            </div>

                            {/* Run Status & Next Run Timestamps */}
                            <div className="flex flex-wrap items-center gap-4 pt-2 text-xs border-t border-border">
                              <div>
                                <span className="text-muted-foreground">Next Run: </span>
                                <span className="font-semibold text-foreground">
                                  {schedule.nextRunAt
                                    ? new Date(schedule.nextRunAt).toLocaleString()
                                    : 'Not scheduled'}
                                </span>
                              </div>

                              {schedule.lastRunAt && (
                                <div className="flex items-center gap-1.5">
                                  <span className="text-muted-foreground">Last Run: </span>
                                  <span className="text-foreground">
                                    {new Date(schedule.lastRunAt).toLocaleString()}
                                  </span>
                                  {schedule.lastRunStatus && (
                                    <span
                                      className={`text-[10px] px-1.5 py-0.2 rounded font-semibold ${
                                        schedule.lastRunStatus === 'PASSED'
                                          ? 'bg-emerald-500/10 dark:bg-emerald-950 text-emerald-400 border border-emerald-800'
                                          : schedule.lastRunStatus === 'FAILED'
                                          ? 'bg-rose-500/10 dark:bg-rose-950 text-rose-400 border border-rose-800'
                                          : 'bg-amber-500/10 dark:bg-amber-950 text-amber-400 border border-amber-800'
                                      }`}
                                    >
                                      {schedule.lastRunStatus}
                                    </span>
                                  )}
                                </div>
                              )}
                            </div>
                          </div>

                          {/* Action Buttons */}
                          <div className="flex items-center gap-2 shrink-0 self-end sm:self-center">
                            <button
                              onClick={() => handleTriggerNow(schedule)}
                              disabled={isTriggering}
                              className="flex items-center gap-1.5 px-3 py-1.5 bg-emerald-600/90 hover:bg-emerald-500 disabled:opacity-50 text-white text-xs font-semibold rounded-xl transition-all shadow-sm"
                              title="Trigger execution immediately"
                            >
                              <Play className="w-3 h-3 fill-white" />
                              <span>{isTriggering ? 'Triggering...' : 'Run Now'}</span>
                            </button>

                            <button
                              onClick={() => handleOpenEdit(schedule)}
                              className="p-1.5 text-muted-foreground hover:text-foreground hover:bg-surface-raised/60 rounded-xl border border-border transition-colors"
                              title="Edit Schedule"
                            >
                              <Edit2 className="w-3.5 h-3.5" />
                            </button>

                            <button
                              onClick={() => setScheduleToDelete(schedule)}
                              className="p-1.5 text-muted-foreground hover:text-rose-400 hover:bg-surface-raised/60 rounded-xl border border-border transition-colors"
                              title="Delete Schedule"
                            >
                              <Trash2 className="w-3.5 h-3.5" />
                            </button>
                          </div>
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </>
          ) : (
            /* Create / Edit Form */
            <form onSubmit={handleSubmitForm} className="space-y-5">
              <div className="flex items-center justify-between pb-3 border-b border-border">
                <h4 className="text-sm font-bold text-foreground flex items-center gap-2">
                  <Sliders className="w-4 h-4 text-purple-400" />
                  <span>{viewMode === 'CREATE' ? 'Create New Suite Schedule' : `Edit Schedule: ${editingSchedule?.name}`}</span>
                </h4>
                <button
                  type="button"
                  onClick={() => setViewMode('LIST')}
                  className="text-xs text-muted-foreground hover:text-foreground"
                >
                  Back to Schedules
                </button>
              </div>

              {/* Form Grid */}
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                {/* Suite Selection */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">
                    Target Suite <span className="text-rose-400">*</span>
                  </label>
                  <select
                    value={formSuiteId}
                    onChange={(e) => setFormSuiteId(e.target.value)}
                    disabled={viewMode === 'EDIT'}
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500 disabled:opacity-50"
                  >
                    {suites.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name} ({s.id})
                      </option>
                    ))}
                  </select>
                  {formErrors.suiteId && (
                    <span className="text-[11px] text-rose-400 mt-1 block">{formErrors.suiteId}</span>
                  )}
                </div>

                {/* Schedule Name */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">
                    Schedule Name <span className="text-rose-400">*</span>
                  </label>
                  <input
                    type="text"
                    value={formName}
                    onChange={(e) => setFormName(e.target.value)}
                    placeholder="e.g. Nightly Regression"
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  />
                  {formErrors.name && (
                    <span className="text-[11px] text-rose-400 mt-1 block">{formErrors.name}</span>
                  )}
                </div>

                {/* Description */}
                <div className="md:col-span-2">
                  <label className="block text-xs font-medium text-foreground mb-1">Description</label>
                  <input
                    type="text"
                    value={formDescription}
                    onChange={(e) => setFormDescription(e.target.value)}
                    placeholder="Optional details about this scheduled run"
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  />
                </div>

                {/* Cron Expression & Presets */}
                <div className="md:col-span-2 space-y-2">
                  <label className="block text-xs font-medium text-foreground">
                    Cron Expression (Spring 6-part format: sec min hour day month dow) <span className="text-rose-400">*</span>
                  </label>

                  {/* Presets */}
                  <div className="flex flex-wrap gap-1.5 pb-1">
                    {CRON_PRESETS.map((preset) => (
                      <button
                        key={preset.label}
                        type="button"
                        onClick={() => setFormCron(preset.expression)}
                        className={`text-[11px] px-2.5 py-1 rounded-lg border transition-colors ${
                          formCron === preset.expression
                            ? 'bg-purple-500/10 dark:bg-purple-950 text-purple-700 dark:text-purple-300 border-purple-700 font-semibold'
                            : 'bg-[var(--surface-card)] text-muted-foreground border-border hover:text-foreground'
                        }`}
                        title={preset.desc}
                      >
                        {preset.label}
                      </button>
                    ))}
                  </div>

                  <input
                    type="text"
                    value={formCron}
                    onChange={(e) => setFormCron(e.target.value)}
                    placeholder="e.g. 0 0 0 * * ?"
                    className="w-full bg-surface-raised border border-border font-mono text-purple-700 dark:text-purple-300 text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  />
                  {formErrors.cron && (
                    <span className="text-[11px] text-rose-400 mt-1 block">{formErrors.cron}</span>
                  )}
                </div>

                {/* TimeZone */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">Timezone</label>
                  <select
                    value={formTimeZone}
                    onChange={(e) => setFormTimeZone(e.target.value)}
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  >
                    {COMMON_TIMEZONES.map((tz) => (
                      <option key={tz} value={tz}>
                        {tz}
                      </option>
                    ))}
                    <option value="CUSTOM">Custom Timezone...</option>
                  </select>

                  {formTimeZone === 'CUSTOM' && (
                    <input
                      type="text"
                      value={formCustomTimeZone}
                      onChange={(e) => setFormCustomTimeZone(e.target.value)}
                      placeholder="e.g. Europe/Stockholm"
                      className="mt-2 w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                    />
                  )}
                  {formErrors.timeZone && (
                    <span className="text-[11px] text-rose-400 mt-1 block">{formErrors.timeZone}</span>
                  )}
                </div>

                {/* Git Revision Pinning */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">
                    Git Revision (Branch, Tag, or Commit SHA)
                  </label>
                  <input
                    type="text"
                    value={formGitRevision}
                    onChange={(e) => setFormGitRevision(e.target.value)}
                    placeholder="main, release-1.0, or commit SHA"
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  />
                </div>

                {/* Parallel Workers */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">
                    Parallel Workers: <span className="font-bold text-foreground">{formParallelWorkers}</span>
                  </label>
                  <input
                    type="range"
                    min="1"
                    max="8"
                    step="1"
                    value={formParallelWorkers}
                    onChange={(e) => setFormParallelWorkers(parseInt(e.target.value, 10))}
                    className="w-full accent-purple-500 cursor-pointer block"
                  />
                  <div className="flex justify-between text-[10px] font-mono select-none mt-1">
                    {[1, 2, 3, 4, 5, 6, 7, 8].map((num) => (
                      <button
                        key={num}
                        type="button"
                        onClick={() => setFormParallelWorkers(num)}
                        className={`w-4 text-center transition-colors cursor-pointer hover:text-purple-700 dark:text-purple-300 ${
                          formParallelWorkers === num
                            ? 'text-purple-400 font-bold'
                            : 'text-muted-foreground'
                        }`}
                        title={`${num} worker${num > 1 ? 's' : ''}${num === 1 ? ' (Sequential)' : num === 8 ? ' (Max)' : ''}`}
                      >
                        {num}
                      </button>
                    ))}
                  </div>
                  <div className="flex justify-between text-[9px] text-muted-foreground font-mono select-none">
                    <span>Sequential</span>
                    <span>Max</span>
                  </div>
                  {formErrors.parallelWorkers && (
                    <span className="text-[11px] text-rose-400 mt-1 block">{formErrors.parallelWorkers}</span>
                  )}
                </div>

                {/* Browser Mode */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">Browser Mode</label>
                  <select
                    value={formBrowserMode}
                    onChange={(e) => setFormBrowserMode(e.target.value as SuiteBrowserMode)}
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  >
                    <option value="ISOLATED">ISOLATED (Fresh browser per test)</option>
                    <option value="SHARED_SESSION">SHARED_SESSION (Single browser session)</option>
                  </select>
                </div>

                {/* Failure Policy */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">Failure Policy</label>
                  <select
                    value={formFailurePolicy}
                    onChange={(e) => setFormFailurePolicy(e.target.value as FailurePolicy)}
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  >
                    <option value="CONTINUE_ON_FAILURE">CONTINUE_ON_FAILURE</option>
                    <option value="STOP_ON_FAILURE">STOP_ON_FAILURE</option>
                  </select>
                </div>

                {/* Misfire Policy */}
                <div>
                  <label className="block text-xs font-medium text-foreground mb-1">Misfire Policy</label>
                  <select
                    value={formMisfirePolicy}
                    onChange={(e) => setFormMisfirePolicy(e.target.value as MisfirePolicy)}
                    className="w-full bg-surface-raised border border-border text-foreground text-xs rounded-xl px-3 py-2 focus:outline-none focus:border-purple-500"
                  >
                    <option value="FIRE_ONCE_ON_RESTART">FIRE_ONCE_ON_RESTART (Execute once on reboot)</option>
                    <option value="IGNORE">IGNORE (Skip missed occurrences)</option>
                    <option value="FIRE_ALL_MISSED">FIRE_ALL_MISSED (Catch up on all missed)</option>
                  </select>
                </div>

                {/* Checkboxes: Headless & Enabled */}
                <div className="md:col-span-2 flex flex-wrap gap-6 pt-2">
                  <label className="flex items-center gap-2 text-xs text-foreground cursor-pointer">
                    <input
                      type="checkbox"
                      checked={formHeadless}
                      onChange={(e) => setFormHeadless(e.target.checked)}
                      className="rounded bg-surface-raised border-border text-purple-600 focus:ring-purple-500"
                    />
                    <span>Run Headless (Recommended for scheduled runs)</span>
                  </label>

                  <label className="flex items-center gap-2 text-xs text-foreground cursor-pointer">
                    <input
                      type="checkbox"
                      checked={formEnabled}
                      onChange={(e) => setFormEnabled(e.target.checked)}
                      className="rounded bg-surface-raised border-border text-purple-600 focus:ring-purple-500"
                    />
                    <span>Schedule Enabled</span>
                  </label>
                </div>
              </div>

              {/* Form Actions */}
              <div className="flex items-center justify-end gap-3 pt-4 border-t border-border">
                <button
                  type="button"
                  onClick={() => setViewMode('LIST')}
                  disabled={formSubmitting}
                  className="px-4 py-2 text-xs font-medium text-foreground hover:text-foreground hover:bg-surface-raised rounded-xl transition-colors"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={formSubmitting}
                  className="flex items-center gap-1.5 px-4 py-2 bg-purple-600 hover:bg-purple-500 disabled:opacity-50 text-white text-xs font-semibold rounded-xl transition-all shadow-md shadow-purple-600/20"
                >
                  {formSubmitting ? (
                    <>
                      <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                      <span>Saving...</span>
                    </>
                  ) : (
                    <span>{viewMode === 'CREATE' ? 'Create Schedule' : 'Save Changes'}</span>
                  )}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>

      {/* Delete Confirmation Modal */}
      <ConfirmModal
        isOpen={!!scheduleToDelete}
        title="Delete Schedule"
        message={`Are you sure you want to delete the schedule "${scheduleToDelete?.name}"? Scheduled executions will stop immediately.`}
        warningNote="This action cannot be undone."
        confirmLabel="Delete Schedule"
        isDanger={true}
        isLoading={isDeleting}
        onConfirm={handleDeleteConfirm}
        onCancel={() => setScheduleToDelete(null)}
      />
    </div>
  );
};
