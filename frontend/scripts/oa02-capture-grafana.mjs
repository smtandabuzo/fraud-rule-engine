// OA-02: Capture the actual provisioned Grafana dashboard on the disposable CI runner.
// Credentials are fixture-only and are never written to screenshots or artifacts.
import { chromium } from '@playwright/test';
import { mkdir } from 'node:fs/promises';

const password = process.env.GRAFANA_PASSWORD;
if (!password || process.env.GITHUB_ACTIONS !== 'true') {
  throw new Error('CI-only Grafana capture requires disposable fixture login');
}
const base = 'http://127.0.0.1:3000';
const browser = await chromium.launch({ headless: true });
try {
  const context = await browser.newContext({ viewport: { width: 1600, height: 1050 } });
  const response = await context.request.post(base + '/login', {
    data: { user: 'admin', password },
    timeout: 10000,
  });
  if (!response.ok()) {
    throw new Error('Grafana fixture login failed with HTTP ' + response.status());
  }

  const page = await context.newPage();
  await page.goto(base + '/d/synthetic-payment-oa02/synthetic-payment-lifecycle-oa-02?orgId=1', {
    waitUntil: 'domcontentloaded', timeout: 20000,
  });
  await page.getByText('Synthetic Payment Lifecycle (OA-02)', { exact: false })
    .first().waitFor({ state: 'visible', timeout: 20000 });
  await page.getByText('Reconciliation observations', { exact: true })
    .first().waitFor({ state: 'visible', timeout: 20000 });
  // Datasource query is asserted by the previous CI step. This is evidence
  // of authentic browser rendering, not an invented dashboard image.
  await page.waitForTimeout(5000);
  await mkdir('reversal-evidence', { recursive: true });
  await page.screenshot({ path: 'reversal-evidence/oa02-grafana-dashboard.png',
    fullPage: true, animations: 'disabled' });
  console.log('OA-02 PASS authentic Grafana dashboard screenshot captured');
} finally {
  await browser.close();
}
