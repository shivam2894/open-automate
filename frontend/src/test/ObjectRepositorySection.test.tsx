import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { ObjectRepositorySection } from '../components/objects/ObjectRepositorySection';
import { api } from '../api/client';
import { TestObjectSummary, TestObject } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listObjects: vi.fn(),
    getObject: vi.fn(),
    createObject: vi.fn(),
    updateObject: vi.fn(),
    deleteObject: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('ObjectRepositorySection', () => {
  const projectId = 'proj-abc';

  const mockObjects: TestObjectSummary[] = [
    {
      id: 'login-btn',
      name: 'LoginButton',
      description: 'Primary submission button for login',
      category: 'Auth',
      locatorsCount: 2,
      primaryStrategy: 'TEST_ID',
      primaryValue: 'login-submit-btn',
      createdAt: '2026-10-19T10:00:00Z',
      updatedAt: '2026-10-19T10:00:00Z',
    },
    {
      id: 'username-input',
      name: 'UsernameInput',
      description: 'Email / username text field',
      category: 'Auth',
      locatorsCount: 3,
      primaryStrategy: 'ROLE',
      primaryValue: 'textbox',
      createdAt: '2026-10-19T10:05:00Z',
      updatedAt: '2026-10-19T10:05:00Z',
    },
    {
      id: 'cart-icon',
      name: 'CartBadge',
      description: 'Shopping cart indicator icon in navbar',
      category: 'Navigation',
      locatorsCount: 1,
      primaryStrategy: 'CSS',
      primaryValue: '.nav-cart-badge',
      createdAt: '2026-10-19T10:10:00Z',
      updatedAt: '2026-10-19T10:10:00Z',
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders loading state and displays objects', async () => {
    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('LoginButton')).toBeInTheDocument();
      expect(screen.getByText('UsernameInput')).toBeInTheDocument();
      expect(screen.getByText('CartBadge')).toBeInTheDocument();
    });

    expect(api.listObjects).toHaveBeenCalledWith(projectId);
    expect(screen.getByText('TEST_ID')).toBeInTheDocument();
    expect(screen.getByText('login-submit-btn')).toBeInTheDocument();
  });

  it('filters objects by search query', async () => {
    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('LoginButton')).toBeInTheDocument();
    });

    const searchInput = screen.getByPlaceholderText(/Search by name, locator, description/i);
    fireEvent.change(searchInput, { target: { value: 'cart' } });

    expect(screen.getByText('CartBadge')).toBeInTheDocument();
    expect(screen.queryByText('LoginButton')).not.toBeInTheDocument();
    expect(screen.queryByText('UsernameInput')).not.toBeInTheDocument();
  });

  it('filters objects by category dropdown', async () => {
    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('LoginButton')).toBeInTheDocument();
    });

    // Select 'Navigation' in category dropdown
    const categorySelect = screen.getByRole('combobox');
    fireEvent.change(categorySelect, { target: { value: 'Navigation' } });

    expect(screen.getByText('CartBadge')).toBeInTheDocument();
    expect(screen.queryByText('LoginButton')).not.toBeInTheDocument();
    expect(screen.queryByText('UsernameInput')).not.toBeInTheDocument();
  });

  it('opens details modal when clicking an object card view button', async () => {
    const fullObject: TestObject = {
      schemaVersion: '1.0',
      id: 'login-btn',
      name: 'LoginButton',
      description: 'Primary submission button for login',
      category: 'Auth',
      locators: [
        {
          id: 'loc-1',
          strategy: 'TEST_ID',
          value: 'login-submit-btn',
          priority: 1,
          enabled: true,
          exact: false,
        },
        {
          id: 'loc-2',
          strategy: 'XPATH',
          value: '//button[@type="submit"]',
          priority: 2,
          enabled: true,
          exact: false,
        },
      ],
      createdAt: '2026-10-19T10:00:00Z',
      updatedAt: '2026-10-19T10:00:00Z',
    };

    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);
    vi.mocked(api.getObject).mockResolvedValue(fullObject);

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('LoginButton')).toBeInTheDocument();
    });

    // Click View button on the LoginButton card
    const viewButton = screen.getByLabelText('View LoginButton');
    fireEvent.click(viewButton);

    await waitFor(() => {
      expect(api.getObject).toHaveBeenCalledWith(projectId, 'login-btn');
      expect(screen.getByText('Prioritized Locators Cascade (2)')).toBeInTheDocument();
      expect(screen.getByText('//button[@type="submit"]')).toBeInTheDocument();
    });
  });

  it('handles delete confirmation flow', async () => {
    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);
    vi.mocked(api.deleteObject).mockResolvedValue();

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('LoginButton')).toBeInTheDocument();
    });

    // Click delete on first item
    const deleteButton = screen.getByLabelText('Delete LoginButton');
    fireEvent.click(deleteButton);

    // Confirmation modal should appear
    expect(screen.getByText('Delete Test Object')).toBeInTheDocument();
    expect(screen.getByText(/Are you sure you want to delete/i)).toBeInTheDocument();

    // Confirm deletion
    const confirmBtn = screen.getByRole('button', { name: /Delete Object/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.deleteObject).toHaveBeenCalledWith(projectId, 'login-btn');
    });
  });

  it('renders empty state when no objects exist', async () => {
    vi.mocked(api.listObjects).mockResolvedValue([]);

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('Object Repository is empty')).toBeInTheDocument();
    });
  });

  it('renders error state on API failure', async () => {
    vi.mocked(api.listObjects).mockRejectedValue(new Error('Network connection failed'));

    render(<ObjectRepositorySection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('Object Repository Notice')).toBeInTheDocument();
      expect(screen.getByText('Network connection failed')).toBeInTheDocument();
    });
  });
});
