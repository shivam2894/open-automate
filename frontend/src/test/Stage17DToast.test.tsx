import React from 'react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import { ToastProvider, useToast } from '../context/ToastContext';
import { CreateProjectModal } from '../components/projects/CreateProjectModal';
import { api, ApiClientError } from '../api/client';

vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>();
  return {
    ...actual,
    api: {
      ...actual.api,
      createProject: vi.fn(),
    },
  };
});

const ToastProbe: React.FC = () => {
  const toast = useToast();
  return (
    <div>
      <input aria-label="Focus anchor" />
      <button type="button" onClick={() => toast.success('Saved changes', 'Success Title')}>
        Trigger Success
      </button>
      <button type="button" onClick={() => toast.error('Network failure', 'Error Title')}>
        Trigger Error
      </button>
      <button type="button" onClick={() => toast.warning('Check inputs', 'Warning Title')}>
        Trigger Warning
      </button>
      <button type="button" onClick={() => toast.info('Sync started', 'Info Title')}>
        Trigger Info
      </button>
      <button
        type="button"
        onClick={() => toast.info('Persistent notice', 'Pinned', null)}
      >
        Trigger Persistent
      </button>
      <button
        type="button"
        onClick={() => toast.info('Short notice', 'Short', 1200)}
      >
        Trigger Short
      </button>
      <button
        type="button"
        onClick={() => toast.info('<script>alert("xss")</script>')}
      >
        Trigger HTML Payload
      </button>
      <button
        type="button"
        onClick={() => {
          toast.info('Toast 1');
          toast.info('Toast 2');
          toast.info('Toast 3');
          toast.info('Toast 4');
          toast.info('Toast 5');
        }}
      >
        Trigger Burst
      </button>
    </div>
  );
};

describe('Stage 17D.2 — F16A-12 Global Toast Notification System', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('mounts once even if nested, renders all severities with correct live-region semantics, and does not steal focus', () => {
    render(
      <ToastProvider>
        <ToastProvider>
          <ToastProbe />
        </ToastProvider>
      </ToastProvider>
    );

    const input = screen.getByLabelText('Focus anchor');
    input.focus();
    expect(document.activeElement).toBe(input);

    fireEvent.click(screen.getByText('Trigger Success'));
    const statusToast = screen.getByRole('status');
    expect(statusToast).toHaveAttribute('aria-live', 'polite');
    expect(statusToast).toHaveAttribute('aria-atomic', 'true');
    expect(screen.getByText('Success Title')).toBeInTheDocument();
    expect(screen.getByText('Saved changes')).toBeInTheDocument();
    expect(document.activeElement).toBe(input);

    fireEvent.click(screen.getByText('Trigger Error'));
    const alertToast = screen.getByRole('alert');
    expect(alertToast).toHaveAttribute('aria-live', 'assertive');
    expect(screen.getByText('Error Title')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Trigger Warning'));
    expect(screen.getByText('Warning Title')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Trigger Info'));
    expect(screen.getByText('Info Title')).toBeInTheDocument();

    expect(screen.getAllByTestId('global-toast-region')).toHaveLength(1);
  });

  it('supports manual dismissal, auto-dismiss, custom duration, pause-on-hover, persistent toasts, max cap, and unmount cleanup', () => {
    vi.useFakeTimers();

    const { unmount } = render(
      <ToastProvider>
        <ToastProbe />
      </ToastProvider>
    );

    // Custom duration
    fireEvent.click(screen.getByText('Trigger Short'));
    expect(screen.getByText('Short notice')).toBeInTheDocument();

    // Pause on hover prevents auto-dismiss while hovered
    const toastCard = screen.getByRole('status');
    fireEvent.mouseEnter(toastCard);
    act(() => {
      vi.advanceTimersByTime(3000);
    });
    expect(screen.getByText('Short notice')).toBeInTheDocument();

    // Resume on mouseLeave dismisses after remaining duration
    fireEvent.mouseLeave(toastCard);
    act(() => {
      vi.advanceTimersByTime(1300);
    });
    expect(screen.queryByText('Short notice')).not.toBeInTheDocument();

    // Persistent toast stays visible across long intervals until manually dismissed
    fireEvent.click(screen.getByText('Trigger Persistent'));
    act(() => {
      vi.advanceTimersByTime(60_000);
    });
    expect(screen.getByText('Persistent notice')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Dismiss notification' }));
    expect(screen.queryByText('Persistent notice')).not.toBeInTheDocument();

    // Max visible stack cap (4) evicts oldest
    fireEvent.click(screen.getByText('Trigger Burst'));
    expect(screen.queryByText('Toast 1')).not.toBeInTheDocument();
    expect(screen.getByText('Toast 2')).toBeInTheDocument();
    expect(screen.getByText('Toast 5')).toBeInTheDocument();

    // Unmount cleans up active timers without error
    unmount();
    act(() => {
      vi.advanceTimersByTime(10_000);
    });
  });

  it('renders HTML-like payloads safely as plain text', () => {
    const { container } = render(
      <ToastProvider>
        <ToastProbe />
      </ToastProvider>
    );

    fireEvent.click(screen.getByText('Trigger HTML Payload'));
    expect(screen.getByText('<script>alert("xss")</script>')).toBeInTheDocument();
    expect(container.querySelector('script')).toBeNull();
  });

  it('integrates with CreateProjectModal for success and API error while preserving inline validation', async () => {
    vi.mocked(api.createProject)
      .mockRejectedValueOnce(new ApiClientError('Project name already exists', 409))
      .mockResolvedValueOnce({
        id: 'proj-99',
        name: 'Toast Verified Project',
        description: '',
        projectType: 'WEB',
        path: '/workspace/toast-verified',
        createdAt: '2026-12-06T00:00:00Z',
      });

    const onClose = vi.fn();
    const onProjectCreated = vi.fn();

    render(
      <ToastProvider>
        <CreateProjectModal isOpen={true} onClose={onClose} onProjectCreated={onProjectCreated} />
      </ToastProvider>
    );

    // Inline validation still works when name is empty
    fireEvent.click(screen.getByRole('button', { name: /Create Project/i }));
    expect(screen.getByText('Project name is required')).toBeInTheDocument();
    expect(api.createProject).not.toHaveBeenCalled();

    // Failed API mutation displays inline modal error AND error toast
    fireEvent.change(screen.getByLabelText(/Project Name/i), {
      target: { value: 'Toast Verified Project' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Create Project/i }));

    expect(await screen.findByText('Project Creation Failed')).toBeInTheDocument();
    expect(screen.getAllByText('Project name already exists').length).toBeGreaterThanOrEqual(1);

    // Successful mutation displays one success toast
    fireEvent.click(screen.getByRole('button', { name: /Create Project/i }));
    expect(await screen.findByText('Project Created')).toBeInTheDocument();
    expect(screen.getByText('Project "Toast Verified Project" created.')).toBeInTheDocument();
    expect(onProjectCreated).toHaveBeenCalledTimes(1);
    expect(onClose).toHaveBeenCalledTimes(1);
  });
});
