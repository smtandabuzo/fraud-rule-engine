import { expect, test, type Page } from "@playwright/test";
import { readFileSync } from "node:fs";

/**
 * REAL ephemeral Keycloak 26, React, Redis session BFF, Java gateway,
 * payment-history API and PostgreSQL. No page.route(), mocked sessions,
 * synthetic row insertion, retained operator volume or privileged browser API key.
 */
const approvedRrn = process.env.E2E_ATM_APPROVED_RRN;
const blockedRrn = process.env.E2E_ATM_BLOCKED_RRN;
const coreEvaluationId = process.env.E2E_CORE_EVALUATION_ID;
const passwordPath = process.env.E2E_KEYCLOAK_PASSWORD_FILE;
const password = passwordPath ? readFileSync(passwordPath, "utf8").trim() : undefined;
if (!approvedRrn || !blockedRrn || !coreEvaluationId || !password) {
  throw new Error("Missing isolated CI acceptance identifiers or login credential");
}

async function signIn(page: Page, username: string) {
  await page.goto("/");
  await expect(page.getByRole("link", { name: /Continue with SSO/i })).toBeVisible();
  await page.getByRole("link", { name: /Continue with SSO/i }).click();
  await expect(page).toHaveURL(/localhost:8180\/realms\/fraud-local/);
  await page.getByLabel(/username/i).fill(username);
  // Native HTML reporters can include fill arguments in step titles.
  // Keep the secret out of the action title while exercising the real login form.
  const passwordInput = page.locator('input#password[type="password"]');
  await expect(passwordInput).toBeEditable();
  await passwordInput.evaluate((element, value) => {
    const input = element as HTMLInputElement;
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
    if (!setter) throw new Error("Password input setter unavailable");
    setter.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
  }, password!);
  await page.getByRole("button", { name: /sign in/i }).click();
  await expect(page).toHaveURL(/^http:\/\/localhost:5173\//);
  await expect(page.getByRole("navigation", { name: "Main navigation" })).toBeVisible();
}

test("PW-001-REAL: Keycloak authorization code sign-in creates an authenticated BFF session", async ({ page }) => {
  await signIn(page, "local-admin");
  const response = await page.request.get("/bff/session");
  expect(response.status()).toBe(200);
  const session = await response.json();
  expect(session.roles).toContain("SSO_Admin");
  expect(session.id).toBeTruthy();
});

test("PW-002-REAL: exact persisted core fraud evaluation is retrieved through the actual BFF", async ({ page }) => {
  await signIn(page, "local-admin");
  await page.goto("/#evaluations");
  await page.getByLabel("Find a core synthetic evaluation by ID").fill(coreEvaluationId!);
  await page.getByRole("button", { name: "Find evaluation" }).click();
  const result = page.getByRole("region", { name: "Found core fraud evaluation" });
  await expect(result).toContainText(coreEvaluationId!);
  await expect(result).toContainText("Decision:");
});

test("PW-004/005-REAL: new approved and blocked ISO payments carry the real persisted ATM fraud evidence", async ({ page }) => {
  await signIn(page, "local-admin");
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await expect(panel.getByText("Live feed connected")).toBeVisible();
  await expect(panel).toBeInViewport();

  await panel.getByLabel("Filter by RRN").fill(approvedRrn!);
  const approvedRow = panel.getByRole("row").filter({ hasText: approvedRrn! });
  await expect(approvedRow).toContainText("APPROVED");
  await expect(approvedRow).toContainText("00");
  await approvedRow.getByRole("button", { name: "View details" }).click();
  const details = page.getByRole("region", { name: "Selected ATM payment details" });
  await expect(details).toContainText("Evidence: PERSISTED");
  await expect(details).toContainText("Policy: ATM-V1");
  await expect(details).toContainText("Fraud decision: APPROVED");
  const approvedRules = details.getByRole("table", { name: "Actual ATM rule outcomes" });
  await expect(approvedRules.getByText("NOT TRIGGERED")).toHaveCount(3);
  await expect(details).toContainText("Reversal: NOT_REQUIRED");
  await details.screenshot({ path: "reversal-evidence/original-approved.png" });

  await panel.getByLabel("Filter by RRN").fill(blockedRrn!);
  const blockedRow = panel.getByRole("row").filter({ hasText: blockedRrn! });
  await expect(blockedRow).toContainText("DECLINED");
  await blockedRow.getByRole("button", { name: "View details" }).click();
  await expect(details).toContainText("Issuer response: Not persisted");
  await expect(details).toContainText("Evidence: PERSISTED");
  await expect(details).toContainText("Fraud decision: BLOCKED");
  const blockedRules = details.getByRole("table", { name: "Actual ATM rule outcomes" });
  await expect(blockedRules.getByRole("row").filter({ hasText: "COUNTRY_BLOCKLIST" })).toContainText("TRIGGERED");
  await expect(blockedRules.getByText("TIME_OF_DAY")).toHaveCount(0);
});

test("PW-007-REAL: separately authenticated Editor is forbidden by BFF, not just hidden UI controls", async ({ page }) => {
  await signIn(page, "local-editor");
  await expect(page.getByRole("link", { name: "ATM transactions (live)" })).toHaveCount(0);
  const blocked = await page.request.get("/bff/atm/payments");
  expect(blocked.status()).toBe(403);
  const forbiddenConfigs = await page.request.get("/bff/rule-configs");
  expect(forbiddenConfigs.status()).toBe(403);
  // No POST or mutation is attempted in the retained-policy analogue.
});

test("REV-UI: confirmed reversal preserves original fraud evidence in real React", async ({ page }) => {
  test.skip(process.env.REVERSAL_UI_DEMO !== "true", "Run only after hosted reversal fixture");
  await signIn(page, "local-admin");
  await page.goto("/#atm-transactions");
  const panel = page.getByRole("region", { name: "Live ATM transaction history" });
  await panel.getByLabel("Filter by RRN").fill(approvedRrn!);
  const row = panel.getByRole("row").filter({ hasText: approvedRrn! });
  await expect(row).toContainText("CONFIRMED");
  await expect(row).toContainText("FAILED");
  await row.getByRole("button", { name: "View details" }).click();
  const details = page.getByRole("region", { name: "Selected ATM payment details" });
  for (const value of ["Authorization: APPROVED", "Issuer response: 00", "Dispense: FAILED",
    "Reversal: CONFIRMED", "Evidence: PERSISTED", "Policy: ATM-V1", "Fraud decision: APPROVED"]) {
    await expect(details).toContainText(value);
  }
  await expect(details.getByRole("table", { name: "Actual ATM rule outcomes" }).getByText("NOT TRIGGERED")).toHaveCount(3);
  await row.screenshot({ path: "reversal-evidence/confirmed-row.png" });
  await details.screenshot({ path: "reversal-evidence/confirmed-details.png" });
});
