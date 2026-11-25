import { expect, test, type Page } from "@playwright/test";

/**
 * Browser-contract tests: REAL Chromium + React; FAKE deterministic BFF.
 * Not a substitute for independently authenticated Keycloak/BFF/DB/ATM E2E.
 * No external services, DB writes, application credentials or historical RRNs.
 */
import { admin, auditor, editor, dashboard, payment, blocked, historical } from "./spec16-fixtures";

// Remote Safari uses a loopback-only CI fixture server, not browser request
// interception, which is not consistently honoured by remote WebKit sessions.
const browserStackFixture = process.env.SPEC16_BROWSER_CONTRACT === "true";

async function mockReadOnlyBff(page: Page, options: {
  role?: "admin" | "auditor" | "editor";
  feedStatus?: number;
} = {}) {
  const session = options.role === "editor" ? editor : options.role === "auditor" ? auditor : admin;
  if (browserStackFixture) {
    const fixture = options.role === "editor" ? "editor"
      : options.role === "auditor" ? "auditor"
      : options.feedStatus === 503 ? "unavailable" : "admin";
    // Establish fixture identity via a same-origin HTTP 302 Set-Cookie.
    // This works with Safari's native cookie jar and never relies on CDP
    // cookie injection or network request interception.
    await page.goto(`/__spec16/fixture?case=${fixture}`);
    const status = await page.evaluate(async () => {
      try {
        return (await fetch("/bff/session", { credentials: "same-origin" })).status;
      } catch {
        return 0; // Network error; diagnostics must not include credentials.
      }
    });
    expect(status, "Remote browser must establish isolated synthetic BFF session").toBe(200);
    return;
  }
  await page.route("**/bff/**", async (route) => {
    const url = new URL(route.request().url());
    const endpoint = url.pathname;
    const respond = (body: unknown, status = 200) =>
      route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
    if (endpoint === "/bff/session") return respond(session);
    if (endpoint === "/bff/csrf") return respond({token: "isolated-browser-contract-csrf"});
    if (/^\/bff\/atm\/payments\/[a-f0-9-]{36}\/access$/.test(endpoint)) {
      if (route.request().method() !== "POST") return respond({message: "Method not allowed"}, 405);
      return route.fulfill({status: 204, body: ""});
    }
    if (endpoint === "/bff/dashboard") return respond(dashboard);
    if (endpoint === "/bff/atm/payments") {
      if (session.roles.includes("SSO_Editor")) return respond({ message: "Forbidden" }, 403);
      if (options.feedStatus) return respond({ message: "ATM payment history unavailable" }, options.feedStatus);
      return respond({ source: "payment_lifecycle", payments: [payment, blocked, historical] });
    }
    if (endpoint === "/bff/rule-configs") return respond({});
    if (endpoint.startsWith("/bff/proposals")) return respond({ content: [] });
    if (endpoint.startsWith("/bff/audit-events")) return respond({ content: [] });
    if (endpoint.startsWith("/bff/evaluations")) return respond({ content: [] });
    return respond({ message: "Unexpected BFF route in isolated browser fixture" }, 404);
  });
}

// Remote BrowserStack fixtures already redirect into the application root
// while establishing the synthetic cookie. Avoid a second full document
// navigation, which caused detached controls on macOS WebKit in the full run.
// Local Chromium still navigates to a fresh URL to check cold-start behavior.
async function openSyntheticAtmHistory(page: Page): Promise<void> {
  if (browserStackFixture) {
    await page.evaluate(() => { window.location.hash = "#atm-transactions"; });
    expect(await page.evaluate(() => window.location.hash === "#atm-transactions"),
      "Remote browser must navigate to the ATM history section").toBe(true);
  } else {
    await page.goto("/#atm-transactions");
  }
}

async function assertClassPresent(locator: ReturnType<Page["locator"]>, className: string): Promise<void> {
  // BrowserStack's remote iOS driver does not implement expect.toHaveClass().
  // Check the same class token in the browser DOM; never accept missing nodes.
  await expect.poll(
    () => locator.evaluate((element, expectedClass) => element.classList.contains(expectedClass), className),
    { message: `Expected visible outcome to have CSS class ${className}` }
  ).toBe(true);
}

test("PW-003: deep link navigates to live ATM history and displays persisted read-model rows", async ({ page }) => {
  // Test-only, synthetic-path metadata. Observe the application's own BFF
  // traffic before navigating; the late manual /bff/atm/payments probe cannot
  // establish whether React requested, received, or rendered that response.
  // Never record URLs with query strings, headers, cookies, request/response
  // bodies, console messages or authentic application data.
  const bffResponses: Array<{ path: string; status: number }> = [];
  let mainFrameNavigations = 0;
  // Sanitized main-frame navigation metadata, never full URLs or query strings.
  const mainFrameLocations: Array<{ path: string; hash: boolean }> = [];
  if (browserStackFixture) {
    page.on("response", (response) => {
      try {
        const url = new URL(response.url());
        const knownSyntheticPaths = new Set([
          "/bff/session", "/bff/dashboard", "/bff/rule-configs",
          "/bff/proposals", "/bff/audit-events", "/bff/atm/payments",
        ]);
        if (knownSyntheticPaths.has(url.pathname) && bffResponses.length < 30) {
          bffResponses.push({ path: url.pathname, status: response.status() });
        }
      } catch { /* A non-HTTP or invalid URL is not diagnostic evidence. */ }
    });
    page.on("framenavigated", (frame) => {
      if (frame !== page.mainFrame()) return;
      mainFrameNavigations += 1;
      if (mainFrameLocations.length >= 10) return;
      try {
        const url = new URL(frame.url());
        mainFrameLocations.push({
          path: url.origin === "http://bs-local.com:5173" ? url.pathname : "<other-origin>",
          hash: url.hash === "#atm-transactions",
        });
      } catch {
        mainFrameLocations.push({ path: "<non-http>", hash: false });
      }
    });
  }
  await mockReadOnlyBff(page);
  if (browserStackFixture) {
    // The CI-only fixture bootstrap has already navigated to the application
    // origin and set its same-origin cookie. A second page.goto() can trigger
    // a full remote WebKit document replacement; navigate by hash in the same
    // document instead, preserving the production hashchange/deep-link path.
    await page.evaluate(() => { window.location.hash = "#atm-transactions"; });
    expect(await page.evaluate(() => window.location.hash === "#atm-transactions"),
      "Safari must navigate to the ATM history deep-link hash").toBe(true);
  } else {
    // Local Chromium deliberately retains a fresh-page deep-link check.
    await page.goto("/#atm-transactions");
  }
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByRole("heading", { name: "ATM Transactions — Live" })).toBeVisible();
  // The live poll runs every 3 seconds: while refreshing, React temporarily
  // replaces "Live feed connected" with "Checking for new transactions…".
  // Check the stable connected state instead of racing that transient label.
  // The next assertion still requires the actual synthetic payment row.
  // Assert application state using DOM classList rather than BrowserStack's
  // unsupported remote matcher "toHaveClass". The requirement remains that
  // payment history was loaded, not merely that a temporary label appeared.
  // page.bringToFront() requests foreground visibility, without mocking the
  // browser visibility API or modifying production polling behaviour.
  if (browserStackFixture) await page.bringToFront();
  try {
    await expect.poll(
      () => panel.getByRole("status").evaluate((element) => element.classList.contains("connected")),
      { message: "ATM history must enter the connected state", timeout: 20_000 }
    ).toBe(true);
    await expect(panel.getByText("E2E000000001")).toBeVisible();
  } catch (error) {
    if (browserStackFixture) {
      // Diagnostic only: preserve the failed assertion and inspect synthetic
      // response shape without exposing cookies, tokens or payment details.
      const diagnostic = await page.evaluate(async () => {
        try {
          const response = await fetch("/bff/atm/payments", { credentials: "same-origin" });
          const body = response.ok ? await response.json() : null;
          const rows = Array.isArray(body?.payments) ? body.payments : [];
          return { httpStatus: response.status, rowCount: rows.length,
            expectedFixturePresent: rows.some((row: { rrn?: string }) => row.rrn === "E2E000000001") };
        } catch {
          return { httpStatus: 0, rowCount: 0, expectedFixturePresent: false };
        }
      });
      const uiState = await page.evaluate(() => {
        const status = document.querySelector(".atm-feed-status");
        const history = document.querySelector('[aria-label="Live ATM transaction history"]');
        return {
          visibilityState: document.visibilityState,
          hidden: document.hidden,
          hash: window.location.hash === "#atm-transactions",
          statusClass: status?.className ?? null,
          statusText: status?.textContent?.trim() ?? null,
          historyPanelFound: Boolean(history),
          appShellPresent: Boolean(document.querySelector(".app-shell")),
          loadingScreenPresent: Boolean(document.querySelector(".screen-state")),
          loginScreenPresent: Boolean(document.querySelector(".login-screen")),
          rootPresent: Boolean(document.getElementById("root")),
          viteErrorOverlayPresent: Boolean(document.querySelector("vite-error-overlay")),
          domReadyState: document.readyState,
          bodyPresent: Boolean(document.body),
          rootCount: document.querySelectorAll("#root").length,
          statusCount: document.querySelectorAll(".atm-feed-status").length,
          historySectionCount: document.querySelectorAll("#atm-transactions").length,
          // Avoid logging page content, raw URLs, cookies or payment details.
          bodyTextLength: document.body?.textContent?.length ?? 0,
        };
      }).catch(() => ({ browserStateUnavailable: true }));
      const locatorState = {
        rootCount: await page.locator("#root").count().catch(() => -1),
        historyRegionCount: await panel.count().catch(() => -1),
      };
      console.log("SPEC16 synthetic history diagnostic:", JSON.stringify({
        ...diagnostic,
        uiState,
        locatorState,
        appBffResponses: bffResponses,
        mainFrameNavigations,
        mainFrameLocations,
      }));
    }
    throw error;
  }
  await expect(page.getByRole("link", { name: "ATM transactions (live)" })).toHaveAttribute("aria-current", "location");
  // BrowserStack's iOS driver does not implement expect.toBeInViewport().
  // The application scrolls to this hash target smoothly after dashboard
  // initialization. Retry the *same* viewport-intersection predicate while
  // that scroll settles, rather than accepting an offscreen panel.
  await expect.poll(
    () => panel.evaluate((el) => {
      const rect = el.getBoundingClientRect();
      return rect.width > 0 && rect.height > 0 &&
        rect.bottom > 0 && rect.right > 0 &&
        rect.top < window.innerHeight && rect.left < window.innerWidth;
    }),
    { message: "ATM history must intersect the visible viewport", timeout: 10_000 }
  ).toBe(true);
});

test("PW-004: approved payment displays all three real fixture rule outcomes separately from issuer authorization", async ({ page }) => {
  await mockReadOnlyBff(page);
  await openSyntheticAtmHistory(page);
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByText("E2E000000001")).toBeVisible();
  await panel.getByLabel("Filter by RRN").fill("E2E000000001");
  await panel.getByRole("button", { name: "View details" }).click();
  const detail = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(detail).toContainText("11111111-1111-4111-8111-111111111111");
  await expect(detail).toContainText("Issuer response: 00");
  await expect(detail).toContainText("Correlation ID: aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
  await assertClassPresent(detail.getByRole("region", { name: "Fraud evaluation" }).getByText("APPROVED", { exact: true }), "approved");
  await expect(detail.getByRole("table", { name: "Actual ATM rule outcomes" }).getByText("NOT TRIGGERED")).toHaveCount(3);
});

test("PW-005: country-blocked fraud is distinct from a missing issuer response and omitted rules", async ({ page }) => {
  await mockReadOnlyBff(page);
  await openSyntheticAtmHistory(page);
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await panel.getByLabel("Filter by RRN").fill("E2E000000002");
  await panel.getByRole("button", { name: "View details" }).click();
  const detail = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(detail).toContainText("Authorization: DECLINED");
  await expect(detail).toContainText("Issuer response: Not persisted");
  await expect(detail).toContainText("Correlation ID: bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
  await assertClassPresent(detail.getByText("BLOCKED", { exact: true }), "blocked");
  const outcomes = detail.getByRole("table", { name: "Actual ATM rule outcomes" });
  await assertClassPresent(outcomes.getByText("TRIGGERED", { exact: true }), "triggered");
  await expect(outcomes.getByText("TIME_OF_DAY")).toHaveCount(0);
});

test("PW-006: missing historical evidence remains unavailable, not an inferred approval", async ({ page }) => {
  await mockReadOnlyBff(page);
  await openSyntheticAtmHistory(page);
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await panel.getByLabel("Filter by RRN").fill("E2E000000003");
  await panel.getByRole("button", { name: "View details" }).click();
  const detail = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(detail).toContainText("Authorization: APPROVED");
  await expect(detail).toContainText("UNAVAILABLE");
  await expect(detail).toContainText("no persisted ATM assessment evidence");
  await expect(detail.getByRole("table", { name: "Actual ATM rule outcomes" })).toHaveCount(0);
});

test("PW-007: editor cannot access privileged ATM history UI", async ({ page }) => {
  await mockReadOnlyBff(page, { role: "editor" });
  if (!browserStackFixture) await page.goto("/");
  await expect(page.getByText("Good day, E2E")).toBeVisible();
  await expect(page.getByRole("link", { name: "ATM transactions (live)" })).toHaveCount(0);
  await expect(page.getByRole("region", { name: "Live ATM transaction history" })).toHaveCount(0);
});

test("PW-010: history failure is disconnected, not a fabricated empty or approved feed", async ({ page }) => {
  await mockReadOnlyBff(page, { feedStatus: 503 });
  await openSyntheticAtmHistory(page);
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByText("Feed disconnected")).toBeVisible();
  await expect(panel.getByRole("alert")).toContainText("ATM payment history unavailable");
  await expect(panel.getByText("E2E000000001")).toHaveCount(0);
  await expect(panel.getByText("Live feed connected")).toHaveCount(0);
});
