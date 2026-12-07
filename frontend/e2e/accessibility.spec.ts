import { test, expect, type Page, type TestInfo } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { installMockApi } from './fixtures/mockApi';

interface FormattedViolation {
  id: string;
  impact: string;
  help: string;
  helpUrl: string;
  targets: string[];
}

/**
 * All Stage 17B pre-existing accessibility findings (A11Y-17B-01, A11Y-17B-02,
 * A11Y-17B-03) have been remediated in Stage 17E.1; zero rule suppressions remain.
 */
async function runAccessibilityAudit(
  page: Page,
  testInfo: TestInfo,
  screenName: string
): Promise<void> {
  const builder = new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']);

  const results = await builder.analyze();
  const formatted: FormattedViolation[] = results.violations.map((v) => ({
    id: v.id,
    impact: v.impact ?? 'unknown',
    help: v.help,
    helpUrl: v.helpUrl,
    targets: v.nodes.map((n) => n.target.join(' > ')),
  }));

  await testInfo.attach(`a11y-${screenName.replace(/[^a-z0-9]+/gi, '-').toLowerCase()}`, {
    body: JSON.stringify({ screenName, disabledRules: [], violations: formatted }, null, 2),
    contentType: 'application/json',
  });

  expect(
    formatted,
    `Accessibility violations on ${screenName}:\n${JSON.stringify(formatted, null, 2)}`
  ).toEqual([]);
}

test.describe('Automated Accessibility Audit (axe-core + Chromium)', () => {
  test('audits Login page', async ({ page }, testInfo) => {
    await installMockApi(page, { initiallyAuthenticated: false });
    await page.goto('/login');
    await expect(page.getByPlaceholder('you@company.com')).toBeVisible();
    await runAccessibilityAudit(page, testInfo, 'LoginPage');
  });

  test('audits Projects List, Main Navigation, and Create Project modal', async ({ page }, testInfo) => {
    await installMockApi(page, { initiallyAuthenticated: true });
    await page.goto('/');
    await expect(page.getByText('Checkout Regression Suite')).toBeVisible();
    await runAccessibilityAudit(page, testInfo, 'ProjectsListPage + AppLayout');

    await page.getByRole('button', { name: /New Project|Create Project/i }).first().click();
    await expect(page.getByText('Create New Automation Project')).toBeVisible();
    await runAccessibilityAudit(page, testInfo, 'CreateProjectModal');
  });

  test('audits Project Workspace (Object Repository & Test Cases)', async ({ page }, testInfo) => {
    await installMockApi(page, { initiallyAuthenticated: true });
    await page.goto('/workspace/proj-1?tab=tests');
    await expect(page.getByText('Verify Login Navigation')).toBeVisible();
    await runAccessibilityAudit(page, testInfo, 'ProjectWorkspacePage (Test Cases)');
  });

  test('audits Admin Grid Workers and Architecture Guide', async ({ page }, testInfo) => {
    await installMockApi(page, { initiallyAuthenticated: true });
    await page.goto('/admin/grid/workers');
    await expect(page.getByText('e2e-worker-01')).toBeVisible();
    await runAccessibilityAudit(page, testInfo, 'GridWorkersPage');

    await page.goto('/admin/architecture');
    await expect(page.getByText(/Architecture & Engineering Guide/i).first()).toBeVisible({
      timeout: 15000,
    });
    await runAccessibilityAudit(page, testInfo, 'ArchitectureGuidePage');
  });
});
