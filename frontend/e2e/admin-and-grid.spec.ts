import { test, expect } from '@playwright/test';
import { installMockApi } from './fixtures/mockApi';

test.describe('Admin, Grid & Architecture Guide Views (Real Browser + Mocked API)', () => {
  test('renders Grid Workers, Grid Queue, DLQ Records, and Architecture Guide', async ({ page }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/admin/grid/workers');
    await expect(page.getByText('e2e-worker-01')).toBeVisible();

    await page.goto('/admin/grid/queue');
    await expect(page.getByText('exec-queued-1')).toBeVisible();

    await page.goto('/admin/dlq');
    await expect(page.getByText('Fixture timeout during dispatch')).toBeVisible();

    await page.goto('/admin/architecture');
    await expect(page.getByText(/Architecture & Engineering Guide/i).first()).toBeVisible();

    expect(mock.getPageErrors()).toEqual([]);
  });
});
