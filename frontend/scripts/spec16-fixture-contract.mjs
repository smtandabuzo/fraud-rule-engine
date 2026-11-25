#!/usr/bin/env node
// Run on fresh GitHub CI before using external BrowserStack sessions.
// Validates synthetic-only BFF responses without authentic credentials, DB,
// Keycloak, Docker, or remote-browser minutes.
import { spawn } from "node:child_process";
import assert from "node:assert/strict";
import { setTimeout as delay } from "node:timers/promises";

if (process.env.CI !== "true" || process.env.GITHUB_ACTIONS !== "true"
    || process.env.SPEC16_BROWSER_CONTRACT !== "true") {
  throw new Error("Spec16 fixture contract is restricted to isolated CI");
}
const base = "http://127.0.0.1:5173";
const child = spawn(process.execPath, ["node_modules/vite/bin/vite.js", "--config", "vite.spec16.config.ts", "--host",
  "127.0.0.1", "--port", "5173", "--strictPort"], {
  stdio: "ignore", env: process.env,
});
async function read(path, mode, method = "GET") {
  const response = await fetch(base + path, {
    method,
    headers: mode ? { Cookie: "spec16_case=" + mode } : {},
    signal: AbortSignal.timeout(4000),
  });
  const body = response.status === 204 ? null : await response.json();
  return { status: response.status, body };
}
try {
  let ready = false;
  for (let i = 0; i < 30; i += 1) {
    if (child.exitCode !== null) throw new Error("Fixture server exited before ready");
    try {
      const response = await fetch(base + "/", { signal: AbortSignal.timeout(800) });
      if (response.ok) { ready = true; break; }
    } catch { /* wait for Vite on isolated loopback */ }
    await delay(500);
  }
  assert.ok(ready, "Synthetic Vite server never started");
  // BrowserStack forwards the Safari-compatible host header through its tunnel.
  // Reject a Vite host allowlist regression before consuming remote minutes.
  const forwardedHost = await fetch(base + "/__spec16/fixture?case=admin", {
    headers: { Host: "bs-local.com:5173" }, redirect: "manual",
    signal: AbortSignal.timeout(4000),
  });
  assert.equal(forwardedHost.status, 302, "BrowserStack host must reach the fixture bootstrap");
  // Validate the actual browser-compatible session establishment mechanism.
  // Redirect handling is disabled to inspect the Set-Cookie response without
  // using BrowserStack minutes, credentials or real session material.
  const bootstrap = await fetch(base + "/__spec16/fixture?case=admin", {
    redirect: "manual", signal: AbortSignal.timeout(4000),
  });
  assert.equal(bootstrap.status, 302);
  assert.equal(bootstrap.headers.get("location"), "/");
  assert.match(bootstrap.headers.get("set-cookie") ?? "",
    /^spec16_case=admin; Path=\/; HttpOnly; SameSite=Lax$/);
  const invalid = await fetch(base + "/__spec16/fixture?case=unknown", {
    redirect: "manual", signal: AbortSignal.timeout(4000),
  });
  assert.equal(invalid.status, 400);
  assert.equal(invalid.headers.get("set-cookie"), null);
  assert.equal((await read("/bff/session")).status, 401);
  assert.equal((await read("/bff/session", "admin")).body.roles[0], "SSO_Admin");
  assert.equal((await read("/bff/session", "editor")).body.roles[0], "SSO_Editor");
  assert.equal((await read("/bff/atm/payments", "editor")).status, 403);
  assert.equal((await read("/bff/atm/payments", "unavailable")).status, 503);
  const payments = await read("/bff/atm/payments", "admin");
  assert.equal(payments.status, 200);
  assert.equal(payments.body.payments.length, 3);
  assert.equal(payments.body.payments[1].fraudEvaluation.finalDecision, "BLOCKED");
  assert.equal((await read("/bff/atm/payments/11111111-1111-4111-8111-111111111111/access",
    "admin", "POST")).status, 204);
  assert.equal((await read("/bff/unknown", "admin")).status, 404);
  console.log("PASS: Spec16 CI-only BFF fixture contract (no BrowserStack sessions consumed)");
} finally {
  child.kill("SIGTERM");
}
