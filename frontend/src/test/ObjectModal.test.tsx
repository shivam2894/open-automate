import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { ObjectModal } from '../components/objects/ObjectModal';
import { api } from '../api/client';
import { TestObject } from '../types';

vi.mock('../api/client', () => ({
  api: {
    createObject: vi.fn(),
    updateObject: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('ObjectModal', () => {
  const projectId = 'proj-xyz';
  const onCloseMock = vi.fn();
  const onSavedMock = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders create modal with default single locator row', () => {
    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
      />
    );

    expect(screen.getByText('New Web Object')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('e.g. Login_Button')).toBeInTheDocument();
    expect(screen.getByText('Test ID (TEST_ID)')).toBeInTheDocument();
  });

  it('shows error when submitting without an object name', async () => {
    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
      />
    );

    // Provide a locator value but leave name empty
    const locatorInputs = screen.getAllByRole('textbox');
    // First textbox is name, second is category, third is description, fourth is locator value
    const locatorInput = locatorInputs[3];
    fireEvent.change(locatorInput, { target: { value: 'my-test-id' } });

    // Submit form
    const saveBtn = screen.getByRole('button', { name: /Create Object/i });
    fireEvent.click(saveBtn);

    expect(await screen.findByText('Object name is required')).toBeInTheDocument();
    expect(api.createObject).not.toHaveBeenCalled();
  });

  it('shows error when submitting without any locator values', async () => {
    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
      />
    );

    // Fill object name
    const nameInput = screen.getByPlaceholderText('e.g. Login_Button');
    fireEvent.change(nameInput, { target: { value: 'ValidObjectName' } });

    const saveBtn = screen.getByRole('button', { name: /Create Object/i });
    fireEvent.click(saveBtn);

    expect(await screen.findByText('Locator #1 value cannot be blank')).toBeInTheDocument();
    expect(api.createObject).not.toHaveBeenCalled();
  });

  it('allows adding, reordering, and deleting locators', async () => {
    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
      />
    );

    // Click Add Locator
    const addBtn = screen.getByRole('button', { name: /Add Locator/i });
    fireEvent.click(addBtn);

    // Priority badges show 1 and 2
    expect(screen.getByText('1')).toBeInTheDocument();
    expect(screen.getByText('2')).toBeInTheDocument();

    // Fill first and second locator values
    const textboxes = screen.getAllByRole('textbox');
    // Locator 1 is textboxes[3], Locator 2 is textboxes[4]
    fireEvent.change(textboxes[3], { target: { value: 'first-locator' } });
    fireEvent.change(textboxes[4], { target: { value: 'second-locator' } });

    // Move first down
    const downButtons = screen.getAllByTitle('Move priority down');
    fireEvent.click(downButtons[0]);

    // Check that priorities are maintained
    expect(screen.getByText('1')).toBeInTheDocument();
    expect(screen.getByText('2')).toBeInTheDocument();

    // Remove one locator
    const removeButtons = screen.getAllByTitle('Remove locator');
    fireEvent.click(removeButtons[0]);

    // Only 1 locator remaining
    expect(screen.queryByText('2')).not.toBeInTheDocument();
  });

  it('submits valid new object payload successfully', async () => {
    const createdObject: TestObject = {
      schemaVersion: '2.0',
      id: 'checkout-btn',
      name: 'CheckoutButton',
      description: 'Proceed to checkout',
      category: 'Cart',
      targetScope: 'ROOT_DOCUMENT',
      isIframeContainer: false,
      frameAncestry: [],
      locators: [
        {
          id: 'loc-1',
          strategy: 'TEST_ID',
          value: 'btn-checkout',
          priority: 1,
          enabled: true,
          exact: false,
        },
      ],
      createdAt: '2026-10-19T10:00:00Z',
      updatedAt: '2026-10-19T10:00:00Z',
    };

    vi.mocked(api.createObject).mockResolvedValue(createdObject);

    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
      />
    );

    // Name
    fireEvent.change(screen.getByPlaceholderText('e.g. Login_Button'), {
      target: { value: 'CheckoutButton' },
    });
    // Category
    fireEvent.change(screen.getByPlaceholderText('e.g. Authentication, Header'), {
      target: { value: 'Cart' },
    });
    // Description
    fireEvent.change(screen.getByPlaceholderText(/e\.g\. Primary call-to-action/i), {
      target: { value: 'Proceed to checkout' },
    });
    // Locator value
    const textboxes = screen.getAllByRole('textbox');
    fireEvent.change(textboxes[3], {
      target: { value: 'btn-checkout' },
    });

    const saveBtn = screen.getByRole('button', { name: /Create Object/i });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(api.createObject).toHaveBeenCalledWith(projectId, expect.objectContaining({
        name: 'CheckoutButton',
        category: 'Cart',
        description: 'Proceed to checkout',
        targetScope: 'ROOT_DOCUMENT',
        isIframeContainer: false,
        frameAncestry: [],
        locators: [
          expect.objectContaining({
            strategy: 'TEST_ID',
            value: 'btn-checkout',
            priority: 1,
            enabled: true,
          }),
        ],
      }));
      expect(onSavedMock).toHaveBeenCalled();
      expect(onCloseMock).toHaveBeenCalled();
    });
  });

  it('populates fields and calls updateObject when editing', async () => {
    const existingObject: TestObject = {
      schemaVersion: '2.0',
      id: 'existing-obj-1',
      name: 'SearchField',
      description: 'Main product search bar',
      category: 'Header',
      targetScope: 'ROOT_DOCUMENT',
      isIframeContainer: false,
      frameAncestry: [],
      locators: [
        {
          id: 'l-1',
          strategy: 'ROLE',
          value: 'searchbox',
          priority: 1,
          enabled: true,
          exact: true,
        },
      ],
      createdAt: '2026-10-19T10:00:00Z',
      updatedAt: '2026-10-19T10:00:00Z',
    };

    vi.mocked(api.updateObject).mockResolvedValue({
      ...existingObject,
      name: 'GlobalSearchField',
    });

    render(
      <ObjectModal
        isOpen={true}
        onClose={onCloseMock}
        onSaved={onSavedMock}
        projectId={projectId}
        initialObject={existingObject}
      />
    );

    expect(screen.getByText('Edit Web Object')).toBeInTheDocument();
    expect(screen.getByDisplayValue('SearchField')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Main product search bar')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Header')).toBeInTheDocument();
    expect(screen.getByDisplayValue('searchbox')).toBeInTheDocument();

    // Modify name
    fireEvent.change(screen.getByDisplayValue('SearchField'), {
      target: { value: 'GlobalSearchField' },
    });

    const saveBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(api.updateObject).toHaveBeenCalledWith(projectId, 'existing-obj-1', expect.objectContaining({
        name: 'GlobalSearchField',
        category: 'Header',
        description: 'Main product search bar',
        targetScope: 'ROOT_DOCUMENT',
        isIframeContainer: false,
        frameAncestry: [],
        locators: [
          expect.objectContaining({
            strategy: 'ROLE',
            value: 'searchbox',
            priority: 1,
            enabled: true,
            exact: true,
          }),
        ],
      }));
      expect(onSavedMock).toHaveBeenCalled();
    });
  });
});
