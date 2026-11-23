import { expect, test, type Page } from "@playwright/test";

/**
 * Browser-contract tests: REAL Chromium + React; FAKE deterministic BFF.
 * Not a substitute for independently authenticated Keycloak/BFF/DB/ATM E2E.
 * No external services, DB writes, application credentials or historical RRNs.
 */
const admin = { id: "e2e-admin", name: "E2E Admin", email: "e2e@example.test", roles: ["SSO_Admin"] };
const auditor = { ...admin, roles: ["SSO_Auditor"] };
const editor = { ...admin, roles: ["SSO_Editor"] };
const dashboard = {
  evaluations: { totalEvaluations: 2, approved: 1, flagged: 0, blocked: 1, averageRiskScore: 40 },
  rules: { totalRules: 3, activeRules: 3, rulesByCategory: {}, activeRulesByCategory: {} },
  activeRules: [], recentEvaluations: [],
};
const payment = {
  paymentId: "11111111-1111-4111-8111-111111111111",
  terminalId: "ATMTEST1",
  rrn: "E2E000000001",
  stan: 101,
  amountMinor: 75000,
  authorizationStatus: "APPROVED",
  issuerResponseCode: "00",
  dispenseStatus: "NOT_STARTED",
  reversalStatus: "NOT_REQUIRED",
  createdAt: "2026-11-23T10:43:16Z",
  updatedAt: "2026-11-23T10:43:17Z",
  fraudEvaluation: {
    availability: "PERSISTED", source: "payment_atm_fraud_evidence",
    correlationId: "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
    evaluatedAt: "2026-11-23T10:43:16Z", policyVersion: "ATM-V1",
    finalDecision: "APPROVED",
    ruleResults: [
      { ruleName: "AMOUNT_THRESHOLD", triggered: false },
      { ruleName: "COUNTRY_BLOCKLIST", triggered: false },
      { ruleName: "TIME_OF_DAY", triggered: false },
    ],
  },
};
const blocked = {
  ...payment, paymentId: "22222222-2222-4222-8222-222222222222",
  rrn: "E2E000000002", authorizationStatus: "DECLINED",
  issuerResponseCode: null,
  fraudEvaluation: {
    ...payment.fraudEvaluation, correlationId: "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
    finalDecision: "BLOCKED",
    ruleResults: [
      { ruleName: "AMOUNT_THRESHOLD", triggered: false },
      { ruleName: "COUNTRY_BLOCKLIST", triggered: true },
    ],
  },
};
const historical = {
  ...payment, paymentId: "33333333-3333-4333-8333-333333333333",
  rrn: "E2E000000003",
  fraudEvaluation: { availability: "UNAVAILABLE", source: "NO_PERSISTED_ATM_EVIDENCE" },
};

async function mockReadOnlyBff(page: Page, options: {
  role?: "admin" | "auditor" | "editor";
  feedStatus?: number;
} = {}) {
  const session = options.role === "editor" ? editor : options.role === "auditor" ? auditor : admin;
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

test("PW-003: deep link navigates to live ATM history and displays persisted read-model rows", async ({ page }) => {
  await mockReadOnlyBff(page);
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByRole("heading", { name: "ATM Transactions — Live" })).toBeVisible();
  await expect(panel.getByText("Live feed connected")).toBeVisible();
  await expect(panel.getByText("E2E000000001")).toBeVisible();
  await expect(page.getByRole("link", { name: "ATM transactions (live)" })).toHaveAttribute("aria-current", "location");
  await expect(panel).toBeInViewport();
});

test("PW-004: approved payment displays all three real fixture rule outcomes separately from issuer authorization", async ({ page }) => {
  await mockReadOnlyBff(page);
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByText("E2E000000001")).toBeVisible();
  await panel.getByLabel("Filter by RRN").fill("E2E000000001");
  await panel.getByRole("button", { name: "View details" }).click();
  const detail = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(detail).toContainText("11111111-1111-4111-8111-111111111111");
  await expect(detail).toContainText("Issuer response: 00");
  await expect(detail).toContainText("Correlation ID: aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
  await expect(detail.getByRole("region", { name: "Fraud evaluation" }).getByText("APPROVED", { exact: true })).toHaveClass(/approved/);
  await expect(detail.getByRole("table", { name: "Actual ATM rule outcomes" }).getByText("NOT TRIGGERED")).toHaveCount(3);
});

test("PW-005: country-blocked fraud is distinct from a missing issuer response and omitted rules", async ({ page }) => {
  await mockReadOnlyBff(page);
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await panel.getByLabel("Filter by RRN").fill("E2E000000002");
  await panel.getByRole("button", { name: "View details" }).click();
  const detail = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(detail).toContainText("Authorization: DECLINED");
  await expect(detail).toContainText("Issuer response: Not persisted");
  await expect(detail).toContainText("Correlation ID: bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
  await expect(detail.getByText("BLOCKED", { exact: true })).toHaveClass(/blocked/);
  const outcomes = detail.getByRole("table", { name: "Actual ATM rule outcomes" });
  await expect(outcomes.getByText("TRIGGERED", { exact: true })).toHaveClass(/triggered/);
  await expect(outcomes.getByText("TIME_OF_DAY")).toHaveCount(0);
});

test("PW-006: missing historical evidence remains unavailable, not an inferred approval", async ({ page }) => {
  await mockReadOnlyBff(page);
  await page.goto("/#atm-transactions");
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
  await page.goto("/");
  await expect(page.getByText("Good day, E2E")).toBeVisible();
  await expect(page.getByRole("link", { name: "ATM transactions (live)" })).toHaveCount(0);
  await expect(page.getByRole("region", { name: "Live ATM transaction history" })).toHaveCount(0);
});

test("PW-010: history failure is disconnected, not a fabricated empty or approved feed", async ({ page }) => {
  await mockReadOnlyBff(page, { feedStatus: 503 });
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByText("Feed disconnected")).toBeVisible();
  await expect(panel.getByRole("alert")).toContainText("ATM payment history unavailable");
  await expect(panel.getByText("E2E000000001")).toHaveCount(0);
  await expect(panel.getByText("Live feed connected")).toHaveCount(0);
});
