// OA-02 — screenshot of the actual CI-hosted Grafana dashboard, not a mock.
// A screenshot is accepted only after authenticated navigation and visible
// payment-lifecycle panels. CI fixture credentials never appear in artifacts.
import { chromium } from '@playwright/test';
import { mkdir } from 'node:fs/promises';

const password = process.env.GRAFANA_PASSWORD;
if (!password || process.env.GITHUB_ACTIONS !== 'true') {
  throw new Error('CI-only Grafana capture requires disposable fixture login');
}

const base = 'http://127.0.0.1:3000';
const target = '/d/synthetic-payment-oa02/synthetic-payment-lifecycle-oa-02?orgId=1';
const browser = await chromium.launch({ headless: true });
try {
  const context = await browser.newContext({
    viewport: { width: 1600, height: 1050 },
    httpCredentials: { username: 'admin', password },
  });

  // Basic auth is verified independently of the UI, so a successful
  // unauthenticated redirect to /login cannot be mistaken for a dashboard.
  const api = await context.request.get(base + '/api/dashboards/uid/synthetic-payment-oa02', {
    timeout: 15000,
  });
  if (!api.ok() || (await api.json()).dashboard?.uid !== 'synthetic-payment-oa02') {
    throw new Error('Grafana authentication/dashboard API validation failed');
  }

  const page = await context.newPage();
  await page.goto(base + target, { waitUntil: 'domcontentloaded', timeout: 30000 });
  // Browser login is used if Grafana routes to its interactive login screen.
  // Only the disposed CI account is used; no secret is printed or captured.
  if (new URL(page.url()).pathname.startsWith('/login')) {
    await page.locator('input[name="user"]').fill('admin');
    await page.locator('input[name="password"]').fill(password);
    await page.getByRole('button', { name: /log in|sign in/i }).click();
    await page.goto(base + target, { waitUntil: 'domcontentloaded', timeout: 30000 });
  }

  try {
    await page.getByText('Reconciliation observations', { exact: true })
      .first().waitFor({ state: 'visible', timeout: 60000 });
    await page.getByText('ISO requests/s', { exact: true })
      .first().waitFor({ state: 'visible', timeout: 15000 });
  } catch (error) {
    // No screenshot accepted on failed dashboard rendering.
    console.error('Grafana browser validation failed: path='
      + new URL(page.url()).pathname
      + ' title=' + (await page.title()).slice(0, 100));
    throw error;
  }

  if (new URL(page.url()).pathname.startsWith('/login')) {
    throw new Error('Refusing Grafana login-page screenshot as monitoring evidence');
  }
  // The prior workflow step proves Prometheus query values. This step proves
  // actual authenticated browser rendering, without assuming screenshot data.
  await page.waitForTimeout(5000);
  await mkdir('reversal-evidence', { recursive: true });
  await page.screenshot({
    path: 'reversal-evidence/oa02-grafana-dashboard.png',
    fullPage: true,
    animations: 'disabled',
  });
  console.log('OA-02 PASS authenticated Grafana payment dashboard screenshot captured');
} finally {
  await browser.close();
}
