import { defineConfig, devices } from "@playwright/test";

// BrowserStack SDK supplies the actual remote browser/platform projects.
// This suite uses ONLY the deterministic BFF fixtures in e2e/atm-history.spec.ts.
// It deliberately disables captures: BrowserStack remote sessions must never
// collect authentic session cookies, API keys or payment/customer data.
export default defineConfig({
  testDir: "./e2e",
  testMatch: "atm-history.spec.ts",
  testIgnore: "**/integration/**",
  fullyParallel: false,
  forbidOnly: true,
  retries: 0,
  workers: 1,
  timeout: 60_000,
  expect: { timeout: 20_000 },
  reporter: "list",
  use: {
    ...devices["Desktop Chrome"],
    baseURL: "http://127.0.0.1:5173",
    trace: "off",
    screenshot: "off",
    video: "off",
  },
  webServer: {
    command: "npm run dev:ui -- --host 127.0.0.1 --port 5173 --strictPort",
    url: "http://127.0.0.1:5173",
    reuseExistingServer: false,
    timeout: 90_000,
  },
  outputDir: "test-results-browserstack",
});
