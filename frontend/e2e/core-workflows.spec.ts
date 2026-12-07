import { test, expect } from '@playwright/test';
import { installMockApi } from './fixtures/mockApi';

test.describe('Core Project, Workspace & Execution Result Workflows (Real Browser + Mocked API)', () => {
  test('opens a project workspace, inspects test cases and object repository, and views execution results', async ({ page }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    await page.getByRole('button', { name: /Open Workspace/i }).first().click();
    await expect(page).toHaveURL(/\/workspace\/proj-1/);

    // Verify Object Repository (default tab), Test Cases, and Executions navigation in workspace
    await expect(page.getByText('btn_submit')).toBeVisible();
    await page.getByRole('button', { name: /Test Cases/i }).first().click();
    await expect(page.getByText('Verify Login Navigation')).toBeVisible();

    // Switch to Executions and inspect fixture execution result without starting real execution
    await page.getByRole('button', { name: /Executions/i }).first().click();
    await expect(page.getByText('Verify Login Navigation').first()).toBeVisible();
    expect(mock.getPageErrors()).toEqual([]);
  });
});
