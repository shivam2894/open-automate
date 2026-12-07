import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { installMockApi } from './fixtures/mockApi';

test.describe('Stage 17D.1 — Mobile Drawer Navigation (Chromium)', () => {
  test('desktop viewport keeps sidebar visible and hides mobile trigger', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Open navigation menu' })).toBeHidden();
    await expect(page.getByRole('button', { name: /Collapse sidebar|Expand sidebar/i })).toBeVisible();
  });

  test('mobile viewport opens drawer, navigates without overflow, closes on Escape/route, and passes axe-core', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const mock = await installMockApi(page, { initiallyAuthenticated: true });

    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth > window.innerWidth
    );
    expect(overflow).toBe(false);

    const trigger = page.getByRole('button', { name: 'Open navigation menu' });
    await expect(trigger).toBeVisible();
    await trigger.click();

    const drawer = page.getByRole('dialog', { name: 'Navigation menu' });
    await expect(drawer).toBeVisible();

    const bodyOverflowLocked = await page.evaluate(() => document.body.style.overflow);
    expect(bodyOverflowLocked).toBe('hidden');

    // Run axe-core on open mobile drawer with zero rule suppressions
    const a11yResults = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze();
    expect(a11yResults.violations).toEqual([]);

    // Escape closes drawer and restores focus & body scroll
    await page.keyboard.press('Escape');
    await expect(drawer).toBeHidden();
    const bodyOverflowRestored = await page.evaluate(() => document.body.style.overflow);
    expect(bodyOverflowRestored).toBe('');

    // Re-open, expand Admin Console, navigate to Admin Grid Workers, and verify drawer auto-closes
    await trigger.click();
    await expect(drawer).toBeVisible();
    await drawer.getByRole('button', { name: 'Admin Console', exact: true }).click();
    await drawer.getByText('Grid Workers').click();
    await expect(page).toHaveURL(/\/admin\/grid\/workers/);
    await expect(drawer).toBeHidden();
    expect(mock.getPageErrors()).toEqual([]);
  });
});
