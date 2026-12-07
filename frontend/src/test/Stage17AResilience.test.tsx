import React from 'react';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent, act } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import {
  api,
  authFetch,
  ApiClientError,
  isAbortError,
  registerUnauthorizedHandler,
  resetUnauthorizedNotification,
} from '../api/client';
import { fetchDlqRecords } from '../api/adminDlq';
import { fetchIncidents } from '../api/adminIncidents';
import { queryLogs } from '../api/adminLogs';
import { fetchGridWorkers, cancelQueuedExecution } from '../api/gridAdmin';
import { AuthProvider } from '../context/AuthContext';
import { ProtectedRoute } from '../components/auth/ProtectedRoute';
import { RootErrorBoundary } from '../components/common/RootErrorBoundary';
import { ChunkErrorBoundary } from '../components/admin/architecture/ChunkErrorBoundary';
import { LogContextModal } from '../components/admin/logs/LogContextModal';
import { IncidentsPage } from '../pages/admin/IncidentsPage';

function jsonResponse(body: unknown, status: number): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('Stage 17A — Auth, API Error Handling, ErrorBoundary & Request Lifecycle', () => {
  const originalFetch = window.fetch;

  beforeEach(() => {
    resetUnauthorizedNotification();
    registerUnauthorizedHandler(null);
  });

  afterEach(() => {
    window.fetch = originalFetch;
    vi.restoreAllMocks();
    resetUnauthorizedNotification();
    registerUnauthorizedHandler(null);
  });

  describe('F16A-01: Centralized HTTP 401 & session-expiration handling', () => {
    it('deduplicates concurrent 401 responses on protected endpoints and ignores auth-exempt endpoints and 403', async () => {
      const handler = vi.fn();
      const unregister = registerUnauthorizedHandler(handler);

      window.fetch = vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes('/auth/me') || url.includes('/auth/login')) {
          return jsonResponse({ message: 'Unauthorized' }, 401);
        }
        if (url.includes('/forbidden')) {
          return jsonResponse({ message: 'Forbidden' }, 403);
        }
        return jsonResponse({ message: 'Session expired' }, 401);
      }) as typeof window.fetch;

      // Auth-exempt endpoints must not trigger session expiry handler
      await authFetch('/api/v1/auth/me');
      await authFetch('/api/v1/auth/login', { method: 'POST' });
      expect(handler).not.toHaveBeenCalled();

      // 403 Forbidden must not trigger session expiry handler
      await authFetch('/api/v1/forbidden');
      expect(handler).not.toHaveBeenCalled();

      // Concurrent 401s on protected endpoints trigger handler only once
      await Promise.all([
        authFetch('/api/v1/projects'),
        authFetch('/api/v1/admin/users'),
        authFetch('/api/v1/admin/audit-events'),
      ]);
      expect(handler).toHaveBeenCalledTimes(1);

      // Resetting on fresh login allows future session expiry detection
      resetUnauthorizedNotification();
      await authFetch('/api/v1/projects');
      expect(handler).toHaveBeenCalledTimes(2);

      unregister();
    });

    it('clears AuthContext user on 401 and redirects ProtectedRoute to /login', async () => {
      const mockUser = {
        id: 'u-1',
        username: 'admin',
        email: 'admin@example.com',
        fullName: 'Admin User',
        roles: ['ROLE_ADMIN'],
        status: 'ACTIVE',
        mustChangePassword: false,
      };

      window.fetch = vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes('/auth/csrf')) {
          return jsonResponse({ token: 'csrf-1' }, 200);
        }
        if (url.includes('/auth/me')) {
          return jsonResponse(mockUser, 200);
        }
        if (url.includes('/projects')) {
          return jsonResponse({ message: 'Token expired' }, 401);
        }
        return jsonResponse({}, 200);
      }) as typeof window.fetch;

      const ProtectedProbe: React.FC = () => {
        const [err, setErr] = React.useState<string>('');
        return (
          <div>
            <span>Protected Dashboard</span>
            <button
              type="button"
              onClick={() => {
                api.listProjects().catch((e) => setErr(e.message));
              }}
            >
              Trigger 401
            </button>
            {err && <span>{err}</span>}
          </div>
        );
      };

      render(
        <MemoryRouter initialEntries={['/']}>
          <AuthProvider>
            <Routes>
              <Route path="/login" element={<div>Login Page</div>} />
              <Route element={<ProtectedRoute />}>
                <Route path="/" element={<ProtectedProbe />} />
              </Route>
            </Routes>
          </AuthProvider>
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(screen.getByText('Protected Dashboard')).toBeInTheDocument();
      });

      fireEvent.click(screen.getByText('Trigger 401'));

      await waitFor(() => {
        expect(screen.getByText('Login Page')).toBeInTheDocument();
      });
    });
  });

  describe('F16A-02: Consistent admin API error parsing via handleResponse', () => {
    it('parses structured ApiError message and validationErrors across all 4 admin API modules', async () => {
      window.fetch = vi.fn(async () =>
        jsonResponse(
          {
            message: 'Validation failed',
            validationErrors: { status: 'must be a valid enum' },
          },
          400
        )
      ) as typeof window.fetch;

      await expect(fetchDlqRecords('BAD')).rejects.toMatchObject({
        name: 'ApiClientError',
        status: 400,
        message: 'Validation failed: status: must be a valid enum',
      });

      await expect(fetchIncidents('BAD')).rejects.toMatchObject({
        name: 'ApiClientError',
        status: 400,
        message: 'Validation failed: status: must be a valid enum',
      });

      await expect(queryLogs({ source: 'all', page: 0, size: 50 })).rejects.toMatchObject({
        name: 'ApiClientError',
        status: 400,
        message: 'Validation failed: status: must be a valid enum',
      });

      await expect(fetchGridWorkers(false)).rejects.toMatchObject({
        name: 'ApiClientError',
        status: 400,
        message: 'Validation failed: status: must be a valid enum',
      });
    });

    it('handles 204 No Content cleanly in cancelQueuedExecution', async () => {
      window.fetch = vi.fn(async () => new Response(null, { status: 204 })) as typeof window.fetch;
      await expect(cancelQueuedExecution('exec-123')).resolves.toBeUndefined();
    });
  });

  describe('F16A-03: RootErrorBoundary', () => {
    it('catches rendering errors without leaking raw exception messages in DOM or diagnostic logs and recovers on Try Again', () => {
      const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
      let shouldThrow = true;

      const Bomb: React.FC = () => {
        if (shouldThrow) {
          throw new Error('Sensitive internal stack detail https://internal.local/token=secret');
        }
        return <div>Recovered App Content</div>;
      };

      render(
        <RootErrorBoundary>
          <Bomb />
        </RootErrorBoundary>
      );

      const alert = screen.getByRole('alert');
      expect(alert).toBeInTheDocument();
      expect(screen.getByText('Something went wrong')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Reload Page/i })).toBeInTheDocument();
      expect(alert.textContent).not.toContain('Sensitive internal stack detail');
      expect(alert.textContent).not.toContain('token=secret');

      const rootBoundaryCalls = consoleErrorSpy.mock.calls.filter(
        (call) => typeof call[0] === 'string' && call[0].includes('[RootErrorBoundary]')
      );
      expect(rootBoundaryCalls.length).toBeGreaterThanOrEqual(1);
      const serializedLogs = JSON.stringify(rootBoundaryCalls);
      expect(serializedLogs).not.toContain('Sensitive internal stack detail');
      expect(serializedLogs).not.toContain('token=secret');
      expect(serializedLogs).toContain('render_boundary');

      shouldThrow = false;
      fireEvent.click(screen.getByRole('button', { name: /Try Again/i }));
      expect(screen.getByText('Recovered App Content')).toBeInTheDocument();

      consoleErrorSpy.mockRestore();
    });

    it('preserves ChunkErrorBoundary behavior for lazy-loaded architecture guide chunks', () => {
      const consoleErrorSpy = vi.spyOn(console, 'error').mockImplementation(() => {});
      const ChunkBomb: React.FC = () => {
        throw new Error('Failed to fetch dynamically imported module: /assets/chunk-123.js');
      };

      render(
        <ChunkErrorBoundary sectionLabel="Frontend Architecture">
          <ChunkBomb />
        </ChunkErrorBoundary>
      );

      expect(screen.getByText(/Unable to load/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Retry/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Reload Page/i })).toBeInTheDocument();
      consoleErrorSpy.mockRestore();
    });
  });

  describe('F16A-04: Request cancellation & stale-response protection', () => {
    it('detects AbortError correctly via isAbortError', () => {
      expect(isAbortError(new DOMException('The operation was aborted.', 'AbortError'))).toBe(true);
      expect(isAbortError({ name: 'AbortError' })).toBe(true);
      expect(isAbortError(new ApiClientError('Server error', 500))).toBe(false);
    });

    it('aborts in-flight LogContextModal request on unmount without throwing', async () => {
      let capturedSignal: AbortSignal | undefined;
      window.fetch = vi.fn((_input: RequestInfo | URL, init?: RequestInit) => {
        capturedSignal = init?.signal ?? undefined;
        return new Promise<Response>((_resolve, reject) => {
          init?.signal?.addEventListener('abort', () => {
            reject(new DOMException('Aborted', 'AbortError'));
          });
        });
      }) as typeof window.fetch;

      const targetEntry = {
        id: 'log-1',
        timestamp: '2026-01-01T00:00:00Z',
        level: 'INFO' as const,
        source: 'backend',
        logger: 'App',
        threadName: 'main',
        appName: 'openautomate-backend',
        appVersion: '1.0.0',
        nodeId: 'node-1',
        message: 'Started',
      };

      const { unmount } = render(
        <LogContextModal targetEntry={targetEntry} onClose={() => {}} onSelectEntry={() => {}} />
      );

      await waitFor(() => {
        expect(capturedSignal).toBeDefined();
      });
      expect(capturedSignal?.aborted).toBe(false);

      unmount();
      expect(capturedSignal?.aborted).toBe(true);
    });

    it('aborts prior fetchIncidents request on rapid filter change in IncidentsPage without showing AbortError', async () => {
      const signals: AbortSignal[] = [];
      let callCount = 0;

      window.fetch = vi.fn((_input: RequestInfo | URL, init?: RequestInit) => {
        callCount += 1;
        if (init?.signal) signals.push(init.signal);
        if (callCount === 1) {
          return new Promise<Response>((_resolve, reject) => {
            init?.signal?.addEventListener('abort', () => {
              reject(new DOMException('Aborted', 'AbortError'));
            });
          });
        }
        return Promise.resolve(
          jsonResponse(
            [
              {
                id: 'inc-2',
                fingerprint: 'fp-2',
                incidentType: 'SYSTEM',
                severity: 'HIGH',
                sourceService: 'backend',
                title: 'Resolved Filter Incident',
                description: 'Fresh response',
                status: 'RESOLVED',
                firstSeenAt: '2026-01-01T00:00:00Z',
                lastSeenAt: '2026-01-01T00:01:00Z',
                createdAt: '2026-01-01T00:00:00Z',
                updatedAt: '2026-01-01T00:01:00Z',
              },
            ],
            200
          )
        );
      }) as typeof window.fetch;

      render(
        <MemoryRouter>
          <IncidentsPage />
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(signals.length).toBe(1);
      });

      const statusSelect = screen.getAllByRole('combobox')[0];
      await act(async () => {
        fireEvent.change(statusSelect, { target: { value: 'RESOLVED' } });
      });

      await waitFor(() => {
        expect(signals.length).toBe(2);
      });
      expect(signals[0].aborted).toBe(true);
      await waitFor(() => {
        expect(screen.getByText('Resolved Filter Incident')).toBeInTheDocument();
      });
      expect(screen.queryByText(/Aborted/i)).not.toBeInTheDocument();
    });
  });
});
