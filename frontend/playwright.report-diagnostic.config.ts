import { defineConfig } from "@playwright/test";
export default defineConfig({
  testDir: "./e2e/report-diagnostic",
  workers: 1,
  retries: 0,
  metadata: process.env.PROBE_METADATA_ENABLED === "yes" ? { diagnostic: String.fromCharCode(115, 121, 110, 116, 104, 101, 116, 105, 99, 45, 109, 101, 116, 97, 100, 97, 116, 97, 45, 99, 97, 110, 97, 114, 121, 45, 52, 98, 56, 99, 57, 50) } : {},
  reporter: [["html", { outputFolder: process.env.PROBE_REPORT!, open: "never" }]],
  use: { browserName: "chromium", trace: "off", screenshot: "off", video: "off" },
});
