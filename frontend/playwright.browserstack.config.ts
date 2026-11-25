import { defineConfig, devices } from "@playwright/test";

// BrowserStack SDK supplies the actual remote browser/platform projects.
// This suite uses ONLY deterministic fixtures hosted by the CI-only Vite BFF server.
// Remote Safari/WebKit does not depend on page.route() interception.
// Use BrowserStack Local's Safari-compatible bs-local.com hostname, not the
// remote device's own localhost/127.0.0.1. The server stays isolated to CI.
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
    baseURL: "http://bs-local.com:5173",
    trace: "off",
    screenshot: "off",
    video: "off",
  },
  webServer: {
    command: "npx vite --config vite.spec16.config.ts --host 127.0.0.1 --port 5173 --strictPort",
    url: "http://127.0.0.1:5173",
    reuseExistingServer: false,
    timeout: 90_000,
  },
  outputDir: "test-results-browserstack",
});
