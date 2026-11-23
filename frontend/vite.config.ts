import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      "/auth": "http://localhost:3001",
      "/bff": "http://localhost:3001",
      "/healthz": "http://localhost:3001",
    },
  },
  test: {
    // Playwright specs use the real browser runner, never Vitest.
    exclude: ["e2e/**", "**/node_modules/**", "**/dist/**"],
    environment: "jsdom",
    setupFiles: ["./src/test-setup.ts"],
  },
});
