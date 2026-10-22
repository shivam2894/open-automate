import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { CreateProjectModal } from '../components/projects/CreateProjectModal';
import { api, ApiClientError } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    createProject: vi.fn(),
    getDefaultWorkspace: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    apiError?: { message: string; validationErrors?: Record<string, string> };
    constructor(msg: string, status: number, apiError?: { message: string; validationErrors?: Record<string, string> }) {
      super(msg);
      this.status = status;
      this.apiError = apiError;
    }
  },
}));

describe('CreateProjectModal', () => {
  const onProjectCreated = vi.fn();
  const onClose = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.getDefaultWorkspace).mockResolvedValue({
      defaultLocation: '/Users/test/workspace',
    });
  });

  it('validates empty project name and displays inline error', async () => {
    const user = userEvent.setup();

    render(
      <CreateProjectModal
        isOpen={true}
        onClose={onClose}
        onProjectCreated={onProjectCreated}
      />
    );

    const submitBtn = screen.getByRole('button', { name: /Create Project/i });
    await user.click(submitBtn);

    expect(screen.getByText('Project name is required')).toBeInTheDocument();
    expect(api.createProject).not.toHaveBeenCalled();
  });

  it('submits valid project payload successfully', async () => {
    const user = userEvent.setup();
    vi.mocked(api.createProject).mockResolvedValue({
      id: 'new-id',
      name: 'ValidProject',
      description: 'Desc',
      projectType: 'WEB',
      path: '/Users/test/workspace/ValidProject',
      createdAt: '2026-10-19T10:00:00Z',
    });

    render(
      <CreateProjectModal
        isOpen={true}
        onClose={onClose}
        onProjectCreated={onProjectCreated}
      />
    );

    const nameInput = screen.getByLabelText(/Project Name/i);
    await user.type(nameInput, 'ValidProject');

    const submitBtn = screen.getByRole('button', { name: /Create Project/i });
    await user.click(submitBtn);

    await waitFor(() => {
      expect(api.createProject).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'ValidProject',
          projectType: 'WEB',
        })
      );
    });

    expect(onProjectCreated).toHaveBeenCalledWith(
      expect.objectContaining({ id: 'new-id', name: 'ValidProject' })
    );
    expect(onClose).toHaveBeenCalled();
  });

  it('displays API error banner when creation fails', async () => {
    const user = userEvent.setup();
    vi.mocked(api.createProject).mockRejectedValue(
      new ApiClientError('A directory already exists at project location', 409)
    );

    render(
      <CreateProjectModal
        isOpen={true}
        onClose={onClose}
        onProjectCreated={onProjectCreated}
      />
    );

    const nameInput = screen.getByLabelText(/Project Name/i);
    await user.type(nameInput, 'ExistingProject');

    const submitBtn = screen.getByRole('button', { name: /Create Project/i });
    await user.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByText(/A directory already exists at project location/i)).toBeInTheDocument();
    });
  });
});
