import { defineConfig } from "@playwright/test";
import { readFileSync } from "node:fs";

export default defineConfig({
  testDir: "./e2e/report-diagnostic",
  workers: 1,
  retries: 0,
  metadata: process.env.PROBE_METADATA_ENABLED === "yes"
    ? { diagnostic: readFileSync(process.env.PROBE_METADATA_FILE!, "utf8").trim() }
    : {},
  reporter: [["html", { outputFolder: process.env.PROBE_REPORT!, open: "never" }]],
  use: { browserName: "chromium", trace: "off", screenshot: "off", video: "off" },
});
