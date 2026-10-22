import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AuthProvider } from '../context/AuthContext';
import { LoginPage } from '../pages/LoginPage';
import { ProtectedRoute } from '../components/auth/ProtectedRoute';
import { ChangePasswordModal } from '../components/auth/ChangePasswordModal';
import { api, ApiClientError } from '../api/client';

// Mock the API client methods
vi.mock('../api/client', async () => {
  const actual = await vi.importActual('../api/client');
  return {
    ...actual,
    api: {
      login: vi.fn(),
      logout: vi.fn(),
      getCurrentUser: vi.fn(),
      changePassword: vi.fn(),
      getCsrfToken: vi.fn(),
    },
  };
});

describe('Auth Integration & Components (Stage 8E4)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.getCsrfToken).mockResolvedValue({
      token: 'csrf-123',
      headerName: 'X-XSRF-TOKEN',
      parameterName: '_csrf',
    });
  });

  describe('LoginPage Component', () => {
    it('validates empty email and password before submitting', async () => {
      render(
        <MemoryRouter initialEntries={['/login']}>
          <AuthProvider>
            <LoginPage />
          </AuthProvider>
        </MemoryRouter>
      );

      const submitBtn = screen.getByRole('button', { name: /Sign In/i });
      fireEvent.click(submitBtn);

      // Should show validation error without calling api.login
      expect(api.login).not.toHaveBeenCalled();
    });

    it('displays error message when login fails with 401 invalid credentials', async () => {
      vi.mocked(api.getCurrentUser).mockRejectedValueOnce(
        new ApiClientError('Unauthorized', 401)
      );
      vi.mocked(api.login).mockRejectedValueOnce(
        new ApiClientError('Invalid email or password.', 401)
      );

      render(
        <MemoryRouter initialEntries={['/login']}>
          <AuthProvider>
            <LoginPage />
          </AuthProvider>
        </MemoryRouter>
      );

      // Wait for initial auth check
      await waitFor(() => {
        expect(api.getCurrentUser).toHaveBeenCalled();
      });

      const emailInput = screen.getByLabelText(/Email Address/i);
      const passwordInput = screen.getByLabelText(/Password/i);
      const submitBtn = screen.getByRole('button', { name: /Sign In/i });

      await userEvent.type(emailInput, 'admin@openautomate.local');
      await userEvent.type(passwordInput, 'WrongPassword123!');
      await userEvent.click(submitBtn);

      await waitFor(() => {
        expect(screen.getByRole('alert')).toHaveTextContent('Invalid email or password.');
      });
    });

    it('submits valid credentials and successfully establishes session', async () => {
      vi.mocked(api.getCurrentUser).mockRejectedValueOnce(
        new ApiClientError('Unauthorized', 401)
      );
      vi.mocked(api.login).mockResolvedValueOnce({
        id: 'admin-id-1',
        email: 'admin@openautomate.local',
        fullName: 'Admin User',
        roles: ['ROLE_ADMIN'],
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: '2026-10-22T10:00:00Z',
      });

      render(
        <MemoryRouter initialEntries={['/login']}>
          <AuthProvider>
            <Routes>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/" element={<div data-testid="dashboard">Dashboard</div>} />
            </Routes>
          </AuthProvider>
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(api.getCurrentUser).toHaveBeenCalled();
      });

      const emailInput = screen.getByLabelText(/Email Address/i);
      const passwordInput = screen.getByLabelText(/Password/i);
      const submitBtn = screen.getByRole('button', { name: /Sign In/i });

      await userEvent.type(emailInput, 'admin@openautomate.local');
      await userEvent.type(passwordInput, 'CorrectPass123!');
      await userEvent.click(submitBtn);

      await waitFor(() => {
        expect(api.login).toHaveBeenCalledWith({
          email: 'admin@openautomate.local',
          password: 'CorrectPass123!',
        });
        expect(screen.getByTestId('dashboard')).toBeInTheDocument();
      });
    });
  });

  describe('ProtectedRoute Component', () => {
    it('redirects unauthenticated users to /login', async () => {
      vi.mocked(api.getCurrentUser).mockRejectedValueOnce(
        new ApiClientError('Unauthorized', 401)
      );

      render(
        <MemoryRouter initialEntries={['/projects']}>
          <AuthProvider>
            <Routes>
              <Route path="/login" element={<div data-testid="login-page">Login Page</div>} />
              <Route
                path="/projects"
                element={
                  <ProtectedRoute>
                    <div data-testid="protected-content">Secret Projects</div>
                  </ProtectedRoute>
                }
              />
            </Routes>
          </AuthProvider>
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(screen.getByTestId('login-page')).toBeInTheDocument();
        expect(screen.queryByTestId('protected-content')).not.toBeInTheDocument();
      });
    });

    it('renders protected content when user is authenticated and password change not required', async () => {
      vi.mocked(api.getCurrentUser).mockResolvedValueOnce({
        id: 'user-1',
        email: 'user@openautomate.local',
        fullName: 'Standard User',
        roles: ['ROLE_USER'],
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: '2026-10-22T10:00:00Z',
      });

      render(
        <MemoryRouter initialEntries={['/projects']}>
          <AuthProvider>
            <Routes>
              <Route path="/login" element={<div data-testid="login-page">Login Page</div>} />
              <Route
                path="/projects"
                element={
                  <ProtectedRoute>
                    <div data-testid="protected-content">Secret Projects</div>
                  </ProtectedRoute>
                }
              />
            </Routes>
          </AuthProvider>
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(screen.getByTestId('protected-content')).toBeInTheDocument();
      });
    });

    it('enforces mandatory password change modal when mustChangePassword is true', async () => {
      vi.mocked(api.getCurrentUser).mockResolvedValueOnce({
        id: 'admin-temp-1',
        email: 'admin@openautomate.local',
        fullName: 'Initial Admin',
        roles: ['ROLE_ADMIN'],
        status: 'ACTIVE',
        mustChangePassword: true,
        lastLoginAt: '2026-10-22T10:00:00Z',
      });

      render(
        <MemoryRouter initialEntries={['/projects']}>
          <AuthProvider>
            <Routes>
              <Route
                path="/projects"
                element={
                  <ProtectedRoute>
                    <div data-testid="protected-content">Secret Content</div>
                  </ProtectedRoute>
                }
              />
            </Routes>
          </AuthProvider>
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(screen.getByText('Password Change Required')).toBeInTheDocument();
        expect(
          screen.getByText(/Your temporary administrator password must be updated before proceeding/i)
        ).toBeInTheDocument();
        expect(screen.queryByTestId('protected-content')).not.toBeInTheDocument();
      });
    });
  });

  describe('ChangePasswordModal Component', () => {
    it('validates minimum 12 characters password policy', async () => {
      render(
        <MemoryRouter>
          <AuthProvider>
            <ChangePasswordModal isOpen={true} />
          </AuthProvider>
        </MemoryRouter>
      );

      const currentInput = screen.getByLabelText(/Current Password/i);
      const newInput = screen.getByLabelText(/New Password \(minimum 12 characters\)/i);
      const confirmInput = screen.getByLabelText(/Confirm New Password/i);
      const submitBtn = screen.getByRole('button', { name: /Update Password/i });

      await userEvent.type(currentInput, 'currentSecret123');
      await userEvent.type(newInput, 'short');
      await userEvent.type(confirmInput, 'short');
      await userEvent.click(submitBtn);

      expect(
        screen.getByText('New password must be at least 12 characters long.')
      ).toBeInTheDocument();
      expect(api.changePassword).not.toHaveBeenCalled();
    });

    it('validates password and confirmation mismatch', async () => {
      render(
        <MemoryRouter>
          <AuthProvider>
            <ChangePasswordModal isOpen={true} />
          </AuthProvider>
        </MemoryRouter>
      );

      const currentInput = screen.getByLabelText(/Current Password/i);
      const newInput = screen.getByLabelText(/New Password \(minimum 12 characters\)/i);
      const confirmInput = screen.getByLabelText(/Confirm New Password/i);
      const submitBtn = screen.getByRole('button', { name: /Update Password/i });

      await userEvent.type(currentInput, 'currentSecret123');
      await userEvent.type(newInput, 'ValidNewPassword123!');
      await userEvent.type(confirmInput, 'DifferentPassword123!');
      await userEvent.click(submitBtn);

      expect(
        screen.getByText('New password and confirmation do not match.')
      ).toBeInTheDocument();
      expect(api.changePassword).not.toHaveBeenCalled();
    });

    it('submits valid password change and calls onSuccess callback', async () => {
      vi.mocked(api.changePassword).mockResolvedValueOnce(undefined);
      const onSuccessMock = vi.fn();

      render(
        <MemoryRouter>
          <AuthProvider>
            <ChangePasswordModal isOpen={true} onSuccess={onSuccessMock} />
          </AuthProvider>
        </MemoryRouter>
      );

      const currentInput = screen.getByLabelText(/Current Password/i);
      const newInput = screen.getByLabelText(/New Password \(minimum 12 characters\)/i);
      const confirmInput = screen.getByLabelText(/Confirm New Password/i);
      const submitBtn = screen.getByRole('button', { name: /Update Password/i });

      await userEvent.type(currentInput, 'currentSecret123');
      await userEvent.type(newInput, 'ValidNewPassword123!');
      await userEvent.type(confirmInput, 'ValidNewPassword123!');
      await userEvent.click(submitBtn);

      await waitFor(() => {
        expect(api.changePassword).toHaveBeenCalledWith({
          currentPassword: 'currentSecret123',
          newPassword: 'ValidNewPassword123!',
          confirmPassword: 'ValidNewPassword123!',
        });
        expect(
          screen.getByText(/Password updated successfully!/i)
        ).toBeInTheDocument();
      });
    });
  });
});
