import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { ProjectWorkspacePage } from '../pages/ProjectWorkspacePage';
import { api } from '../api/client';
import { ProjectDetails } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getProject: vi.fn(),
    listObjects: vi.fn(),
    listTestCases: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('ProjectWorkspacePage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listObjects).mockResolvedValue([]);
    vi.mocked(api.listTestCases).mockResolvedValue([]);
  });

  it('renders project metadata, default object repository tab, and switches to test cases and structure tabs', async () => {
    const mockDetails: ProjectDetails = {
      id: 'proj-123',
      name: 'CheckoutTests',
      description: 'End-to-end checkout automation',
      projectType: 'WEB',
      path: '/workspace/CheckoutTests',
      createdAt: '2026-10-19T10:00:00Z',
      updatedAt: '2026-10-19T10:00:00Z',
      folders: ['objects', 'tests', 'suites', 'data', 'keywords', 'reports', '.automate'],
      descriptor: {
        schemaVersion: '1.0',
        name: 'CheckoutTests',
        description: 'End-to-end checkout automation',
        projectType: 'WEB',
        createdAt: '2026-10-19T10:00:00Z',
      },
      valid: true,
    };

    vi.mocked(api.getProject).mockResolvedValue(mockDetails);

    render(
      <MemoryRouter initialEntries={['/workspace/proj-123']}>
        <Routes>
          <Route path="/workspace/:id" element={<ProjectWorkspacePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 1, name: 'CheckoutTests' })).toBeInTheDocument();
    });

    expect(screen.getByText('End-to-end checkout automation')).toBeInTheDocument();
    expect(screen.getByText('/workspace/CheckoutTests')).toBeInTheDocument();
    expect(screen.getByText('Valid')).toBeInTheDocument();

    // Default tab should be Object Repository
    expect(screen.getAllByText('Object Repository').length).toBeGreaterThan(0);
    expect(await screen.findByText('Object Repository is empty')).toBeInTheDocument();

    // Switch to Test Cases tab
    fireEvent.click(screen.getByRole('button', { name: /Test Cases/i }));
    expect(await screen.findByText('Test Cases repository is empty')).toBeInTheDocument();

    // Switch to Project Overview & Files tab
    fireEvent.click(screen.getByRole('button', { name: /Project Overview & Files/i }));

    expect(screen.getByText('automate.yaml Descriptor')).toBeInTheDocument();
    expect(screen.getByText('Standard Project Folders')).toBeInTheDocument();
  });

  it('renders error state when project is not found', async () => {
    vi.mocked(api.getProject).mockRejectedValue(new Error('Project not found with ID: bad-id'));

    render(
      <MemoryRouter initialEntries={['/workspace/bad-id']}>
        <Routes>
          <Route path="/workspace/:id" element={<ProjectWorkspacePage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Project Unavailable')).toBeInTheDocument();
    });
    expect(screen.getByText('Project not found with ID: bad-id')).toBeInTheDocument();
  });
});
