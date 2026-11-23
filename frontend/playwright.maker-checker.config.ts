import { defineConfig, devices } from "@playwright/test";

// Policy-mutating E2E: ONLY within a guarded fresh GitHub-hosted Compose environment.
// No auth traces, screenshots or videos; browser artifacts could contain OIDC data.
export default defineConfig({
  testDir: "./e2e/integration",
  testMatch: "**/maker-checker.spec.ts",
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  workers: 1,
  timeout: 95_000,
  expect: { timeout: 20_000 },
  reporter: "list",
  use: {
    baseURL: "http://localhost:5173",
    trace: "off",
    screenshot: "off",
    video: "off",
  },
  projects: [{ name: "maker-checker-chromium", use: { ...devices["Desktop Chrome"] } }],
  outputDir: "test-results-maker-checker",
});
