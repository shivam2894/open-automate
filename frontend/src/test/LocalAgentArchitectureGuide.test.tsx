import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';
import {
  EXECUTION_TARGET_COMPARISON,
  LOCAL_AGENT_DIAGRAMS,
  LOCAL_AGENT_TRACEABILITY,
  PLATFORM_VERIFICATION_MATRIX,
} from '../data/architecture-guide/local-agent/localAgentArchitectureCatalog';
import { GUIDE_SECTIONS } from '../data/architecture-guide';
import * as AuthContextModule from '../context/AuthContext';

vi.mock('../api/client', () => ({
  api: {
    listProjects: vi.fn(),
    getProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
}));

describe('Local Agent Architecture Guide Synchronization', () => {
  beforeEach(() => {
    vi.spyOn(AuthContextModule, 'useAuth').mockReturnValue({
      user: {
        id: 'user-1',
        email: 'devadmin@openautomate.local',
        fullName: 'Dev Admin',
        status: 'ACTIVE',
        mustChangePassword: false,
        lastLoginAt: null,
        roles: ['DEV_ADMIN'],
      },
      isAuthenticated: true,
      isLoading: false,
      mustChangePassword: false,
      login: vi.fn(),
      logout: vi.fn(),
      changePassword: vi.fn(),
      refreshSession: vi.fn(),
    });
  });

  it('registers Section 18 and 10 source-grounded diagrams with 3 execution targets', () => {
    expect(GUIDE_SECTIONS.some((s) => s.id === 'local-agent-desktop-architecture' && s.status === 'available')).toBe(true);
    expect(LOCAL_AGENT_DIAGRAMS).toHaveLength(10);
    expect(EXECUTION_TARGET_COMPARISON.map((r) => r.target)).toEqual([
      'LOCAL_ENGINE',
      'DISTRIBUTED_GRID',
      'PERSONAL_AGENT',
    ]);
    expect(LOCAL_AGENT_TRACEABILITY.length).toBeGreaterThanOrEqual(6);
    expect(PLATFORM_VERIFICATION_MATRIX).toHaveLength(4);
    expect(PLATFORM_VERIFICATION_MATRIX.find((r) => r.platform.includes('macOS Intel'))?.credentialStore).toContain(
      'MacOsKeychainCredentialStoreProvider'
    );
    expect(PLATFORM_VERIFICATION_MATRIX.find((r) => r.platform.includes('Linux'))?.artifact).toContain(
      'linux-x86_64.deb'
    );
  });

  it('renders ?tab=local-agent, switches subsections, and navigates all 10 diagrams with accessible labels', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture-guide?tab=local-agent']}>
        <Routes>
          <Route path="/admin/architecture-guide" element={<ArchitectureGuidePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Local Agent, Desktop GUI & Local IPC Architecture/i })).toBeInTheDocument();
    });
    expect(screen.getByText(/Desktop Application — Seven Implemented Screens/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /3 Execution Targets/i }));
    await waitFor(() => {
      expect(screen.getByText('PERSONAL_AGENT')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Local IPC & Security/i }));
    await waitFor(() => {
      expect(screen.getByText(/Windows — Win32 Named Pipe IPC/i)).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /10 Diagrams & Verification/i }));
    await waitFor(() => {
      expect(screen.getByRole('tablist', { name: /Local Agent Architecture Diagrams/i })).toBeInTheDocument();
    });

    const diag5 = screen.getByRole('tab', { name: /5\. Electron GUI/i });
    fireEvent.click(diag5);
    expect(diag5).toHaveAttribute('aria-selected', 'true');
    expect(screen.getAllByText(/contextBridge/i).length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText('NOT VERIFIED').length).toBeGreaterThanOrEqual(2);
  });
});
