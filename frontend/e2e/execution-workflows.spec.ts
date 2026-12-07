import { test, expect } from '@playwright/test';
import { installMockApi } from './fixtures/mockApi';

test.describe('Stage 17E.2 — E2E-17B-01 Execution Status & Completed Result Coverage (Mocked API)', () => {
  test('renders execution history with supported statuses and opens completed PASSED & FAILED result modals', async ({
    page,
  }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await page.getByRole('button', { name: /Open Workspace/i }).first().click();
    await expect(page).toHaveURL(/\/workspace\/proj-1/);

    await page.getByRole('button', { name: /Executions/i }).first().click();
    await expect(page.getByRole('heading', { name: 'Execution History' })).toBeVisible();
    await expect(page.getByText('6 runs')).toBeVisible();

    // Verify all supported representative statuses visibly render
    for (const status of ['PASSED', 'RUNNING', 'QUEUED', 'CANCELLED']) {
      await expect(page.getByText(status, { exact: true }).first()).toBeVisible();
    }
    expect(await page.getByText('FAILED', { exact: true }).count()).toBeGreaterThanOrEqual(2);

    // Open completed PASSED execution result modal
    const viewReportButtons = page.getByRole('button', { name: /View Report/i });
    await viewReportButtons.nth(0).click();
    await expect(page.getByTestId('execution-tree-viewer').getByText('Open Home Page')).toBeVisible();
    await page.getByRole('button', { name: /Close/i }).first().click();

    // Open FAILED execution result modal with error details
    await viewReportButtons.nth(1).click();
    await expect(page.getByTestId('execution-tree-viewer').getByText('Click Checkout')).toBeVisible();
    await expect(
      page.getByText('Element #checkout-btn not found within 5000ms').first()
    ).toBeVisible();
    await page.getByRole('button', { name: /Close/i }).first().click();

    // Open FAILED execution without optional errorMessage safely
    await viewReportButtons.nth(2).click();
    await expect(page.getByTestId('execution-tree-viewer').getByText('Submit Payment')).toBeVisible();
    await page.getByRole('button', { name: /Close/i }).first().click();

    expect(mock.getPageErrors()).toEqual([]);
  });

  test('handles execution history loading, empty, error/retry, and missing detail states safely', async ({
    page,
  }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: true });
    mock.setExecutionsOverride({ items: [], delayMs: 350 });

    await page.goto('/workspace/proj-1?tab=executions');
    await expect(page.getByText('Loading execution records...')).toBeVisible();
    await expect(page.getByText('No Executions Recorded Yet')).toBeVisible();

    // API error state + Retry recovery
    mock.setExecutionsOverride({ status: 500 });
    await page.getByRole('button', { name: /Refresh/i }).click();
    await expect(page.getByText('Execution history unavailable')).toBeVisible();

    mock.setExecutionsOverride({ items: undefined, status: undefined });
    await page.getByRole('button', { name: /Retry/i }).click();
    await expect(page.getByText('Verify Login Navigation').first()).toBeVisible();

    // Missing / failed execution detail state
    mock.setExecutionDetailStatusOverride(404);
    await page.getByRole('button', { name: /View Report/i }).first().click();
    await expect(page.getByText(/Execution result not found/i).first()).toBeVisible();

    expect(mock.getPageErrors()).toEqual([]);
  });
});
