import { test, expect } from '@playwright/test';
import { installMockApi, E2E_TEST_EMAIL, E2E_TEST_PASSWORD } from './fixtures/mockApi';

test.describe('Application Startup, Routing & Authentication (Real Browser + Mocked API)', () => {
  test('redirects unauthenticated root access to /login and handles invalid credentials', async ({ page }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: false });

    await page.goto('/');
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByPlaceholder('you@company.com')).toBeVisible();

    await page.getByPlaceholder('you@company.com').fill(E2E_TEST_EMAIL);
    await page.getByPlaceholder('Enter your password').fill('wrong-password');
    await page.getByRole('button', { name: /Sign in/i }).click();

    await expect(page.getByText(/Invalid email or password/i)).toBeVisible();
    await expect(page).toHaveURL(/\/login$/);
    expect(mock.getPageErrors()).toEqual([]);
  });

  test('logs in with valid test credentials, falls back unknown routes to /, and logs out cleanly', async ({ page }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: false });

    await page.goto('/login');
    await page.getByPlaceholder('you@company.com').fill(E2E_TEST_EMAIL);
    await page.getByPlaceholder('Enter your password').fill(E2E_TEST_PASSWORD);
    await page.getByRole('button', { name: /Sign in/i }).click();

    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    // Unknown route falls back to /
    await page.goto('/unknown-nonexistent-route');
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    // Logout via user menu dropdown returns to /login
    await page.locator('button[aria-haspopup="true"]').click();
    await page.getByRole('button', { name: 'Sign Out' }).click();
    await expect(page).toHaveURL(/\/login$/);
    expect(mock.getPageErrors()).toEqual([]);
  });

  test('preserves session on HTTP 403 and redirects to /login on mid-session HTTP 401', async ({ page }) => {
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    // HTTP 403 on projects refresh must NOT trigger 401 session-expiry redirect
    mock.setProjectsStatusOverride(403);
    await page.reload();
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByText(/Forbidden resource/i)).toBeVisible();

    // HTTP 401 on protected endpoint clears session and redirects to /login
    mock.setProjectsStatusOverride(401);
    await page.getByRole('button', { name: /Try Again|Retry|Refresh/i }).first().click().catch(async () => {
      await page.goto('/');
    });
    await expect(page).toHaveURL(/\/login$/);
    expect(mock.getPageErrors()).toEqual([]);
  });
});
