import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { api, getCookie, authFetch, ApiClientError } from '../api/client';

describe('Auth & API Client (Stage 8E4)', () => {
  const originalFetch = globalThis.fetch;

  beforeEach(() => {
    vi.restoreAllMocks();
    // Clear cookies
    document.cookie.split(';').forEach((c) => {
      document.cookie = c.replace(/^ +/, '').replace(/=.*/, '=;expires=' + new Date().toUTCString() + ';path=/');
    });
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
  });

  it('getCookie extracts token correctly from document.cookie', () => {
    document.cookie = 'foo=bar';
    document.cookie = 'XSRF-TOKEN=test-token-123';
    document.cookie = 'session=abc';
    expect(getCookie('XSRF-TOKEN')).toBe('test-token-123');
    expect(getCookie('nonexistent')).toBeNull();
  });

  it('authFetch attaches credentials: include and X-XSRF-TOKEN header on POST request', async () => {
    document.cookie = 'XSRF-TOKEN=csrf-secret-999; path=/';

    const mockFetch = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ success: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      })
    );
    globalThis.fetch = mockFetch;

    await authFetch('/api/v1/test', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ key: 'value' }),
    });

    expect(mockFetch).toHaveBeenCalledTimes(1);
    const [url, init] = mockFetch.mock.calls[0];
    expect(url).toBe('/api/v1/test');
    expect(init.credentials).toBe('include');

    const headers = new Headers(init.headers);
    expect(headers.get('X-XSRF-TOKEN')).toBe('csrf-secret-999');
    expect(headers.get('Content-Type')).toBe('application/json');
  });

  it('authFetch does NOT attach X-XSRF-TOKEN header on GET request', async () => {
    document.cookie = 'XSRF-TOKEN=csrf-secret-999; path=/';

    const mockFetch = vi.fn().mockResolvedValue(new Response('{}', { status: 200 }));
    globalThis.fetch = mockFetch;

    await authFetch('/api/v1/test', { method: 'GET' });

    expect(mockFetch).toHaveBeenCalledTimes(1);
    const [, init] = mockFetch.mock.calls[0];
    const headers = new Headers(init.headers);
    expect(headers.get('X-XSRF-TOKEN')).toBeNull();
  });

  it('api.login sends credentials and returns safe user profile', async () => {
    const userProfile = {
      id: 'user-1',
      email: 'admin@openautomate.local',
      fullName: 'Administrator',
      roles: ['ROLE_ADMIN'],
      status: 'ACTIVE',
      mustChangePassword: false,
      lastLoginAt: '2026-10-22T10:00:00Z',
    };

    globalThis.fetch = vi.fn().mockResolvedValue(
      new Response(JSON.stringify(userProfile), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      })
    );

    const result = await api.login({
      email: 'admin@openautomate.local',
      password: 'StrongPassword123!',
    });

    expect(result).toEqual(userProfile);
    expect(globalThis.fetch).toHaveBeenCalledWith(
      '/api/v1/auth/login',
      expect.objectContaining({
        method: 'POST',
        credentials: 'include',
      })
    );
  });

  it('api.getCurrentUser handles 401 unauthorized cleanly without crashing', async () => {
    globalThis.fetch = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(
          JSON.stringify({
            status: 401,
            error: 'Unauthorized',
            message: 'Full authentication is required to access this resource',
          }),
          {
            status: 401,
            headers: { 'Content-Type': 'application/json' },
          }
        )
      )
    );

    await expect(api.getCurrentUser()).rejects.toThrow(ApiClientError);
    await expect(api.getCurrentUser()).rejects.toMatchObject({
      status: 401,
      message: 'Full authentication is required to access this resource',
    });
  });

  it('api.changePassword sends PUT/POST and parses response', async () => {
    globalThis.fetch = vi.fn().mockResolvedValue(
      new Response('', { status: 200 })
    );

    await expect(
      api.changePassword({
        currentPassword: 'old-password',
        newPassword: 'new-password-1234',
        confirmPassword: 'new-password-1234',
      })
    ).resolves.toBeUndefined();
  });

  it('api.logout calls /api/v1/auth/logout', async () => {
    globalThis.fetch = vi.fn().mockResolvedValue(
      new Response('', { status: 200 })
    );

    await expect(api.logout()).resolves.toBeUndefined();
    expect(globalThis.fetch).toHaveBeenCalledWith(
      '/api/v1/auth/logout',
      expect.objectContaining({ method: 'POST', credentials: 'include' })
    );
  });
});
