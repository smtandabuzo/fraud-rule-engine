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
    // The hosted runner may expose en-US@posix; Grafana's Intl code rejects
    // that non-BCP-47 language tag and leaves its application unbootstrapped.
    locale: 'en-US',
  });
  const page = await context.newPage();
  const browserErrors = [];
  page.on('pageerror', err => {
    if (browserErrors.length < 8) browserErrors.push((err.name + ': ' + err.message).slice(0, 350));
  });
  page.on('response', response => {
    if (response.status() >= 400 && browserErrors.length < 8) {
      // Status code and same-origin path only; never record cookies or query strings.
      try {
        const u = new URL(response.url());
        if (u.origin === base) browserErrors.push('HTTP ' + response.status() + ' ' + u.pathname);
      } catch { /* don't log arbitrary URLs */ }
    }
  });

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
    const bodyText = (await page.locator('body').innerText({ timeout: 5000 }).catch(() => 'unavailable'))
      .replace(/\s+/g, ' ').slice(0, 420);
    const headings = await page.locator('h1, h2, h3').allTextContents().catch(() => []);
    console.error('OA-02 Grafana UI did not render required payment panels: path='
      + new URL(page.url()).pathname + ' title=' + (await page.title()).slice(0, 100)
      + ' body=' + JSON.stringify(bodyText)
      + ' headings=' + JSON.stringify(headings.slice(0, 12).map(s => s.slice(0, 70)))
      + ' browserErrors=' + JSON.stringify(browserErrors));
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
