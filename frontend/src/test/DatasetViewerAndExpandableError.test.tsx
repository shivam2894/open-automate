import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { DatasetViewerModal } from '../components/common/DatasetViewerModal';
import { ExpandableErrorMessage } from '../components/common/ExpandableErrorMessage';

describe('Global Dataset Preview & Expandable Error Message Components', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    Object.assign(navigator, {
      clipboard: {
        writeText: vi.fn().mockImplementation(() => Promise.resolve()),
      },
    });
  });

  describe('DatasetViewerModal', () => {
    it('renders null when isOpen is false', () => {
      const { container } = render(
        <DatasetViewerModal
          isOpen={false}
          onClose={vi.fn()}
          iterationIndex={1}
          datasetSummary='{"username":"admin"}'
        />
      );
      expect(container.firstChild).toBeNull();
    });

    it('parses JSON dataset variables and displays them in structured table', () => {
      const jsonSummary = JSON.stringify({
        username: 'standard_user',
        email: 'user@example.com',
        role: 'tester',
      });

      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={vi.fn()}
          iterationIndex={3}
          totalIterations={5}
          testCaseName="Login Flow"
          datasetSummary={jsonSummary}
        />
      );

      // Header context
      expect(screen.getByText(/Login Flow — Iteration #3 \/ 5 Dataset/i)).toBeInTheDocument();
      expect(screen.getByText(/Masked dataset variables/i)).toBeInTheDocument();

      // Table columns & values
      expect(screen.getByText('username')).toBeInTheDocument();
      expect(screen.getByText('standard_user')).toBeInTheDocument();
      expect(screen.getByText('email')).toBeInTheDocument();
      expect(screen.getByText('user@example.com')).toBeInTheDocument();
      expect(screen.getByText('role')).toBeInTheDocument();
      expect(screen.getByText('tester')).toBeInTheDocument();
    });

    it('strictly masks sensitive fields (passwords, tokens) in dataset view', () => {
      const sensitiveSummary = JSON.stringify({
        username: 'admin',
        password: 'unmaskedSuperSecretPassword123!',
        apiToken: 'ghp_REAL_SECRET_TOKEN_XYZ',
      });

      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={vi.fn()}
          iterationIndex={1}
          datasetSummary={sensitiveSummary}
        />
      );

      // Raw passwords must NEVER be displayed
      expect(screen.queryByText('unmaskedSuperSecretPassword123!')).not.toBeInTheDocument();
      expect(screen.queryByText('ghp_REAL_SECRET_TOKEN_XYZ')).not.toBeInTheDocument();

      // Masked badges must be present
      const protectedBadges = screen.getAllByText('[PROTECTED]');
      expect(protectedBadges.length).toBeGreaterThanOrEqual(2);
    });

    it('parses comma-delimited key=value datasets cleanly', () => {
      const kvSummary = 'query=laptop, category=electronics, price=999';

      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={vi.fn()}
          iterationIndex={2}
          datasetSummary={kvSummary}
        />
      );

      expect(screen.getByText('query')).toBeInTheDocument();
      expect(screen.getByText('laptop')).toBeInTheDocument();
      expect(screen.getByText('category')).toBeInTheDocument();
      expect(screen.getByText('electronics')).toBeInTheDocument();
      expect(screen.getByText('price')).toBeInTheDocument();
      expect(screen.getByText('999')).toBeInTheDocument();
    });

    it('supports variable filtering when dataset contains multiple fields', () => {
      const multiFieldSummary = JSON.stringify({
        field_alpha: 'first_value',
        field_beta: 'second_value',
        field_gamma: 'third_value',
        field_delta: 'fourth_value',
      });

      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={vi.fn()}
          iterationIndex={1}
          datasetSummary={multiFieldSummary}
        />
      );

      const searchInput = screen.getByPlaceholderText(/Filter variables by name or value/i);
      expect(searchInput).toBeInTheDocument();

      // Filter by 'gamma'
      fireEvent.change(searchInput, { target: { value: 'gamma' } });
      expect(screen.getByText('field_gamma')).toBeInTheDocument();
      expect(screen.queryByText('field_alpha')).not.toBeInTheDocument();
    });

    it('copies dataset as JSON and closes on Escape key', async () => {
      const onClose = vi.fn();
      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={onClose}
          iterationIndex={1}
          datasetSummary='{"env":"production"}'
        />
      );

      const copyBtn = screen.getByRole('button', { name: /Copy JSON/i });
      fireEvent.click(copyBtn);

      expect(navigator.clipboard.writeText).toHaveBeenCalled();
      await waitFor(() => {
        expect(screen.getByText('Copied!')).toBeInTheDocument();
      });

      // Press Escape
      fireEvent.keyDown(window, { key: 'Escape' });
      expect(onClose).toHaveBeenCalled();
    });

    it('handles empty or blank dataset gracefully', () => {
      render(
        <DatasetViewerModal
          isOpen={true}
          onClose={vi.fn()}
          iterationIndex={1}
          datasetSummary=""
        />
      );

      expect(screen.getByText(/No dataset variables recorded for this iteration/i)).toBeInTheDocument();
    });
  });

  describe('ExpandableErrorMessage', () => {
    it('returns null for empty or whitespace error messages', () => {
      const { container } = render(<ExpandableErrorMessage message="" />);
      expect(container.firstChild).toBeNull();
    });

    it('renders short message without truncation or View Full button', () => {
      const shortMsg = 'Step 2 failed: Element timed out';
      render(<ExpandableErrorMessage message={shortMsg} />);

      expect(screen.getByText(shortMsg)).toBeInTheDocument();
      expect(screen.queryByText('View Full')).not.toBeInTheDocument();
      expect(screen.queryByText(/\.\.\./)).not.toBeInTheDocument();
    });

    it('truncates message exceeding limit with ellipsis and View Full badge', () => {
      const longMsg =
        'Step 10 (Click btn_remove_sauce_labs_bolt_t_shirt) failed: The target element ' +
        "'btn_remove_sauce_labs_bolt_t_shirt' could not be located on the page after cascading 8 locator strategies within timeout limit.";

      render(
        <ExpandableErrorMessage
          message={longMsg}
          maxPreviewLength={100}
          contextTitle="Custom Failure Context"
        />
      );

      // Truncated preview text ends with ...
      expect(screen.getByText(/\.\.\./)).toBeInTheDocument();
      expect(screen.getByText('View Full')).toBeInTheDocument();

      // Full message is available in hover overlay
      const allMatches = screen.getAllByText(longMsg);
      expect(allMatches.length).toBeGreaterThanOrEqual(1);
    });

    it('clicking preview button opens modal with full formatted message and copy action', async () => {
      const longMsg =
        'AssertionError: Expected text "Welcome Admin" but got "Login Failed" at step 4 in test execution workflow.';

      render(
        <ExpandableErrorMessage
          message={longMsg}
          maxPreviewLength={50}
          contextTitle="Step 4 Assertion Failure"
        />
      );

      const triggerBtn = screen.getByRole('button', {
        name: /Click to view full un-truncated error message/i,
      });
      fireEvent.click(triggerBtn);

      // Full dialog is opened
      await waitFor(() => {
        const dialog = screen.getByRole('dialog', { name: /Step 4 Assertion Failure/i });
        expect(dialog).toBeInTheDocument();
        expect(within(dialog).getByText(longMsg)).toBeInTheDocument();
      });

      // Copy message
      const copyBtn = screen.getByRole('button', { name: /Copy Message/i });
      fireEvent.click(copyBtn);
      expect(navigator.clipboard.writeText).toHaveBeenCalledWith(longMsg);

      // Close modal on Escape
      fireEvent.keyDown(window, { key: 'Escape' });
      await waitFor(() => {
        expect(screen.queryByRole('dialog', { name: /Step 4 Assertion Failure/i })).not.toBeInTheDocument();
      });
    });

    it('masks passwords in long error messages', () => {
      const secretError =
        'Execution failure occurred while authenticating: password="superSecretPassword123!" ' +
        'failed authentication check with status code 401 Unauthorized against authentication gateway server.';

      render(<ExpandableErrorMessage message={secretError} maxPreviewLength={60} />);

      expect(screen.queryByText(/superSecretPassword123!/)).not.toBeInTheDocument();
      expect(screen.getAllByText(/\[PROTECTED\]/).length).toBeGreaterThanOrEqual(1);
    });
  });
});
