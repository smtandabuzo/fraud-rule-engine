import { defineConfig, devices } from "@playwright/test";

// Only for ephemeral CI Compose: a real OIDC, BFF, Java services and PostgreSQL.
// Browser recording is deliberately disabled: OIDC responses can contain secrets.
export default defineConfig({
  testDir: "./e2e/integration",
  // The maker-checker suite mutates policy and has a separate isolated workflow.
  testIgnore: "**/maker-checker.spec.ts",
  fullyParallel: false,
  forbidOnly: Boolean(process.env.CI),
  retries: 0,
  workers: 1,
  timeout: 75_000,
  expect: { timeout: 20_000 },
  reporter: process.env.PW_VIS_REPORT_DIR
    ? [["list"], ["html", { outputFolder: process.env.PW_VIS_REPORT_DIR, open: "never" }]]
    : "list",
  use: {
    baseURL: "http://localhost:5173",
    trace: "off",
    screenshot: "off",
    video: "off",
  },
  projects: [{ name: "real-chromium", use: { ...devices["Desktop Chrome"] } }],
  outputDir: "test-results-integration",
});
