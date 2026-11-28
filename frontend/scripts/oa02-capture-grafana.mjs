// OA-02: authentic screenshot of the actual disposable Grafana dashboard.
// The workflow separately verifies the dashboard API and real PromQL values.
// This browser test must prove interactive authenticated UI rendering.
import { chromium } from '@playwright/test';
import { mkdir } from 'node:fs/promises';

const password = process.env.GRAFANA_PASSWORD;
if (!password || process.env.GITHUB_ACTIONS !== 'true') {
  throw new Error('CI-only Grafana capture requires disposable fixture login');
}
const base = 'http://127.0.0.1:3000';
const dashboard = '/d/synthetic-payment-oa02/synthetic-payment-lifecycle-oa-02?orgId=1';
const browser = await chromium.launch({ headless: true });
try {
  const context = await browser.newContext({
    viewport: { width: 1600, height: 1050 },
  });
  const page = await context.newPage();

  // Grafana's login UI is version-dependent. Authenticate through the
  // supported POST /login endpoint using the browser context's shared
  // request cookie jar; then validate genuine browser-rendered panels.
  const login = await context.request.post(base + '/login', {
    data: { user: 'admin', password },
    timeout: 15000,
    failOnStatusCode: false,
  });
  if (!login.ok()) {
    throw new Error('Grafana session creation failed (HTTP ' + login.status() + ')');
  }
  const cookies = await context.cookies(base);
  if (!cookies.some(cookie => cookie.name.startsWith('grafana_session'))) {
    throw new Error('Grafana login did not issue an authenticated browser session');
  }
  await page.goto(base + dashboard, { waitUntil: 'domcontentloaded', timeout: 30000 });

  try {
    await page.getByText('Reconciliation observations', { exact: true })
      .first().waitFor({ state: 'visible', timeout: 60000 });
    await page.getByText('ISO requests/s', { exact: true })
      .first().waitFor({ state: 'visible', timeout: 20000 });
  } catch (error) {
    console.error('OA-02 Grafana UI did not render required payment panels: path='
      + new URL(page.url()).pathname + ' title=' + (await page.title()).slice(0, 100));
    throw error;
  }
  if (!new URL(page.url()).pathname.startsWith('/d/synthetic-payment-oa02')) {
    throw new Error('Refusing login/other-page screenshot as payment evidence');
  }
  await page.waitForTimeout(5000);
  await mkdir('reversal-evidence', { recursive: true });
  await page.screenshot({
    path: 'reversal-evidence/oa02-grafana-dashboard.png',
    fullPage: true, animations: 'disabled',
  });
  console.log('OA-02 PASS authenticated Grafana payment dashboard screenshot captured');
} finally {
  await browser.close();
}
