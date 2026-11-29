import { expect, test, type Browser, type Page } from "@playwright/test";
import { readFileSync } from "node:fs";

/**
 * Real isolated acceptance only: Keycloak users, Redis BFF sessions, signed
 * actor assertions at Spring, PostgreSQL rules/audit, synthetic ATM ISO path.
 * NO page.route, mocked BFF, hard-coded actual business records or real funds.
 *
 * The two phases run as separate Playwright invocations, surrounding a fresh
 * local-atm.sh run executed by the CI workflow against a disposable database.
 */
const base = "http://localhost:5173";
const passwordPath = process.env.E2E_KEYCLOAK_PASSWORD_FILE;
const password = passwordPath ? readFileSync(passwordPath, "utf8").trim() : undefined;
const governedRrn = process.env.E2E_ATM_GOVERNED_RRN;
if (!password || !governedRrn || !/^[A-Z0-9]{12}$/.test(governedRrn)) {
  throw new Error("Required disposable CI password or unique governed RRN absent");
}

async function login(page: Page, user: "local-admin" | "local-approver" | "local-editor") {
  await page.goto("/");
  await page.getByRole("link", { name: /Continue with SSO/i }).click();
  await expect(page).toHaveURL(/localhost:8180\/realms\/fraud-local/);
  await page.locator('input#username').fill(user);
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

async function sessionPage(browser: Browser, user: "local-admin" | "local-approver" | "local-editor") {
  const ctx = await browser.newContext({ baseURL: base });
  const page = await ctx.newPage();
  await login(page, user);
  return { page, ctx };
}
async function csrf(page: Page): Promise<string> {
  const r = await page.request.get("/bff/csrf");
  expect(r.status()).toBe(200);
  const json = await r.json();
  expect(json.token).toBeTruthy();
  return json.token;
}
async function config(page: Page) {
  const r = await page.request.get("/bff/rule-configs");
  expect(r.status()).toBe(200);
  const all = await r.json();
  expect(all.AMOUNT_THRESHOLD).toBeDefined();
  return all.AMOUNT_THRESHOLD as { weight: number; enabled: boolean; parameters: { threshold: string } };
}
async function post(page: Page, endpoint: string, body: unknown = {}) {
  return page.request.post(endpoint, {
    headers: { "X-CSRF-Token": await csrf(page) },
    data: body,
  });
}
const proposalPath = "/bff/rules/AMOUNT_THRESHOLD/proposals";
function change(threshold: string, baseline: { weight: number; enabled: boolean }) {
  return { weight: baseline.weight, enabled: baseline.enabled, parameters: { threshold } };
}

test("MC-PRE: distinct signed Keycloak identities, negative paths, reject and stale proposals, approval", async ({ browser }) => {
  const maker = await sessionPage(browser, "local-admin");
  const checker = await sessionPage(browser, "local-approver");
  const editor = await sessionPage(browser, "local-editor");
  try {
    const makerSession = await (await maker.page.request.get("/bff/session")).json();
    const checkerSession = await (await checker.page.request.get("/bff/session")).json();
    expect(makerSession.roles).toContain("SSO_Admin");
    expect(checkerSession.roles).toContain("SSO_Admin");
    expect(makerSession.id).not.toBe(checkerSession.id);

    const original = await config(maker.page);
    // Fresh, unmodified CI seed: test assumes only disposable database.
    expect(original.parameters.threshold).toBe("50000");
    expect(original.enabled).toBe(true);

    // Editor cannot propose even when carrying an otherwise valid CSRF token.
    const editorResponse = await post(editor.page, proposalPath, change("50", original));
    expect(editorResponse.status()).toBe(403);
    const editorSession = await (await editor.page.request.get("/bff/session")).json();
    const editorDeniedAudit = await checker.page.request.get("/bff/audit-events?page=0&size=100");
    expect(editorDeniedAudit.status()).toBe(200);
    expect((await editorDeniedAudit.json()).content).toEqual(expect.arrayContaining([
      expect.objectContaining({
        actionType: "RULE_ACTION_DENIED",
        targetResourceId: "RULE_PROPOSAL_CREATE",
        actorId: editorSession.id,
      }),
    ]));
    await checker.page.goto("/#system-audit");
    await expect(checker.page.locator("#system-audit")).toContainText("RULE_ACTION_DENIED");
    await expect(checker.page.locator("#system-audit")).toContainText("RULE_PROPOSAL_CREATE");

    // Invalid parameters are rejected before any pending proposal is persisted.
    const invalid = await post(maker.page, proposalPath, {
      ...change("50", original), parameters: { threshold: "-1" },
    });
    expect(invalid.status()).toBe(400);
    expect((await config(maker.page)).parameters.threshold).toBe("50000");

    const primary = await post(maker.page, proposalPath, change("50", original));
    expect(primary.status()).toBe(201);
    const primaryData = await primary.json();
    expect(primaryData.status).toBe("PENDING");
    expect(primaryData.proposerId).toBe(makerSession.id);

    const stale = await post(maker.page, proposalPath, change("60", original));
    expect(stale.status()).toBe(201);
    const staleData = await stale.json();

    const rejected = await post(maker.page, proposalPath, change("70", original));
    expect(rejected.status()).toBe(201);
    const rejectedData = await rejected.json();

    // Proposal is pending until another identity approves it.
    expect((await config(checker.page)).parameters.threshold).toBe("50000");
    const selfApprove = await post(maker.page, `/bff/proposals/${primaryData.proposalId}/approve`);
    expect(selfApprove.status()).toBe(403);
    expect((await config(maker.page)).parameters.threshold).toBe("50000");
    const selfDeniedEvents = await checker.page.request.get("/bff/audit-events?page=0&size=100");
    expect(selfDeniedEvents.status()).toBe(200);
    expect((await selfDeniedEvents.json()).content).toEqual(expect.arrayContaining([
      expect.objectContaining({
        actionType: "RULE_ACTION_DENIED",
        targetResourceId: "RULE_PROPOSAL_APPROVE",
        actorId: makerSession.id,
      }),
    ]));

    // Rejection must not activate the proposed threshold.
    const reject = await post(checker.page, `/bff/proposals/${rejectedData.proposalId}/reject`,
      { reason: "Automated isolated negative acceptance" });
    expect(reject.status()).toBe(200);
    expect((await reject.json()).status).toBe("REJECTED");
    expect((await config(checker.page)).parameters.threshold).toBe("50000");

    // Approver is a second real OIDC subject, forwarded with a signed assertion.
    const approve = await post(checker.page, `/bff/proposals/${primaryData.proposalId}/approve`);
    expect(approve.status()).toBe(200);
    const approvedData = await approve.json();
    expect(approvedData.status).toBe("APPROVED");
    expect(approvedData.proposerId).toBe(makerSession.id);
    expect(approvedData.approverId).toBe(checkerSession.id);
    expect(approvedData.approverId).not.toBe(approvedData.proposerId);
    expect((await config(maker.page)).parameters.threshold).toBe("50");

    // A proposal captured against the original rule revision cannot overwrite it.
    const staleResponse = await post(checker.page, `/bff/proposals/${staleData.proposalId}/approve`);
    expect(staleResponse.status()).toBe(409);
    expect((await config(checker.page)).parameters.threshold).toBe("50");

    const list = await checker.page.request.get("/bff/proposals?page=0&size=100");
    expect(list.status()).toBe(200);
    const entries = (await list.json()).content as Array<{proposalId: string; status: string}>;
    expect(entries.find(x => x.proposalId === primaryData.proposalId)?.status).toBe("APPROVED");
    expect(entries.find(x => x.proposalId === staleData.proposalId)?.status).toBe("PENDING");
    expect(entries.find(x => x.proposalId === rejectedData.proposalId)?.status).toBe("REJECTED");

    const audit = await checker.page.request.get("/bff/audit-events?page=0&size=100");
    expect(audit.status()).toBe(200);
    const events = (await audit.json()).content as Array<{ actionType: string; targetResourceId: string }>;
    expect(events.some(x => x.actionType === "RULE_APPROVED" && x.targetResourceId === primaryData.proposalId)).toBe(true);
    expect(events.some(x => x.actionType === "RULE_REJECTED" && x.targetResourceId === rejectedData.proposalId)).toBe(true);

    console.log("MC-PRE PASS: distinct OIDC identities; editor and self-approval 403; invalid 400; rejected unchanged; independent approval; stale 409; effective threshold 50; audit correlated.");
  } finally {
    await Promise.all([maker.ctx.close(), checker.ctx.close(), editor.ctx.close()]);
  }
});

test("MC-POST: fresh ISO payment is blocked by approved amount threshold and is visibly persisted", async ({ browser }) => {
  const maker = await sessionPage(browser, "local-admin");
  try {
    expect((await config(maker.page)).parameters.threshold).toBe("50");

    await maker.page.goto("/#atm-transactions");
    const panel = maker.page.getByRole("region", { name: "Live ATM transaction history" });
    await expect(panel.getByText("Live feed connected")).toBeVisible();
    await panel.getByLabel("Filter by RRN").fill(governedRrn!);
    const row = panel.getByRole("row").filter({ hasText: governedRrn! });
    await expect(row).toContainText("DECLINED");
    await row.getByRole("button", { name: "View details" }).click();

    const details = maker.page.getByRole("region", { name: "Selected ATM payment details" });
    await expect(details).toContainText("Authorization: DECLINED");
    const shownPaymentId = (await details.textContent())?.match(/Payment ID: ([0-9a-f-]{36})/)?.[1];
    expect(shownPaymentId).toMatch(/^[0-9a-f-]{36}$/);
    const auditApi = await maker.page.request.get("/bff/audit-events?page=0&size=100");
    expect(auditApi.status()).toBe(200);
    const accessed = (await auditApi.json()).content.find(
      (item: { actionType: string; targetResourceId: string; actorId: string }) =>
        item.actionType === "ATM_PAYMENT_DETAILS_VIEWED" && item.targetResourceId === shownPaymentId,
    );
    expect(accessed).toBeDefined();
    const makerSession = await (await maker.page.request.get("/bff/session")).json();
    expect(accessed.actorId).toBe(makerSession.id);
    // React's own system audit view must render the durable event, not a
    // synthetic UI-only activity entry.
    await maker.page.goto("/#system-audit");
    await expect(maker.page.locator("#system-audit")).toContainText("ATM_PAYMENT_DETAILS_VIEWED");
    await expect(maker.page.locator("#system-audit")).toContainText(shownPaymentId!);
    await expect(details).toContainText("Issuer response: Not persisted");
    await expect(details).toContainText("Evidence: PERSISTED");
    await expect(details).toContainText("Policy: ATM-V1");
    await expect(details).toContainText("Fraud decision: BLOCKED");
    const outcomes = details.getByRole("table", { name: "Actual ATM rule outcomes" });
    const threshold = outcomes.getByRole("row").filter({ hasText: "AMOUNT_THRESHOLD" });
    await expect(threshold.getByText("TRIGGERED", { exact: true })).toBeVisible();
    await expect(outcomes.getByText("COUNTRY_BLOCKLIST")).toHaveCount(0);
    console.log("MC-POST PASS: distinct fresh ISO RRN has persisted BLOCKED amount-threshold evidence after an independently approved policy change.");
  } finally {
    await maker.ctx.close();
  }
});
