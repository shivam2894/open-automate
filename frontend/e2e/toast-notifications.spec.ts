import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { installMockApi } from './fixtures/mockApi';

test.describe('Stage 17D.2 — Global Toast Notifications (Chromium)', () => {
  test('displays and dismisses global toast on project creation without overflow or a11y violations', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    await page.getByRole('button', { name: /New Project|Create Project/i }).first().click();
    await expect(page.getByText('Create New Automation Project')).toBeVisible();

    await page.getByLabel(/Project Name/i).fill('E2E Toast Project');
    await page.getByRole('button', { name: /Create Project/i }).click();

    const toastRegion = page.getByTestId('global-toast-region');
    await expect(toastRegion).toBeVisible();
    await expect(toastRegion.getByText('Project Created')).toBeVisible();
    await expect(toastRegion.getByText('Project "E2E Toast Project" created.')).toBeVisible();

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > window.innerWidth
    );
    expect(overflow).toBe(false);

    const a11yResults = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze();
    expect(a11yResults.violations).toEqual([]);

    await toastRegion.getByRole('button', { name: 'Dismiss notification' }).click();
    await expect(toastRegion).toBeHidden();
    expect(mock.getPageErrors()).toEqual([]);
  });
});
