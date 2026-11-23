import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";

const session = {
  id: "local-admin",
  name: "Local Admin",
  email: "admin@example.test",
  roles: ["SSO_Admin"],
};

const dashboard = {
  evaluations: {
    totalEvaluations: 100,
    approved: 80,
    flagged: 12,
    blocked: 8,
    averageRiskScore: 18.5,
  },
  rules: {
    totalRules: 9,
    activeRules: 8,
    rulesByCategory: {
      "Transaction & Amount Risk": 1,
      "Account Risk": 1,
    },
    activeRulesByCategory: {
      "Transaction & Amount Risk": 1,
      "Account Risk": 1,
    },
  },
  activeRules: [
    { name: "AMOUNT_THRESHOLD", description: "Flags transactions exceeding R50000", category: "Transaction & Amount Risk", maxScore: 50 },
  ],
  recentEvaluations: [{
    evaluationId: "e-1",
    transactionId: "txn-100",
    customerId: "cust-1",
    decision: "APPROVED",
    riskScore: 0,
    evaluatedAt: "2026-11-10T12:00:00Z",
  }],
};

const atmPaymentHistory = {
  source: "payment_lifecycle",
  payments: [{paymentId:"p1",terminalId:"ATM00001",rrn:"SYN000000909",
    stan:909,amountMinor:75000,authorizationStatus:"APPROVED",
    issuerResponseCode:"00",dispenseStatus:"NOT_STARTED",
    reversalStatus:"NOT_REQUIRED",createdAt:"2026-11-18T16:59:00Z",
    updatedAt:"2026-11-18T17:00:00Z",fraudEvaluation:{
      availability:"PERSISTED",source:"payment_atm_fraud_evidence",
      correlationId:"11111111-1111-4111-8111-111111111111",
      evaluatedAt:"2026-11-18T16:59:30Z",policyVersion:"ATM-V1",finalDecision:"APPROVED",
      ruleResults:[
        {ruleName:"AMOUNT_THRESHOLD",triggered:false},
        {ruleName:"TIME_OF_DAY",triggered:false},
        {ruleName:"COUNTRY_BLOCKLIST",triggered:false},
      ]}}],
};

// After the initial dashboard/ATM feed requests, explicit detail views need
// an isolated CSRF grant, durable access acknowledgement and audit-log refresh.
function auditedAtmDetailStub(url: string | URL | Request): Promise<Response> {
  const pathname = new URL(typeof url === "string" ? url : url instanceof URL ? url.href : url.url,
    window.location.origin).pathname;
  if (pathname === "/bff/csrf") return Promise.resolve(Response.json({token: "unit-csrf"}));
  if (/^\/bff\/atm\/payments\/[^/]+\/access$/.test(pathname)) {
    return Promise.resolve(new Response(null, {status: 204}));
  }
  if (pathname === "/bff/audit-events") return Promise.resolve(Response.json({content: []}));
  return Promise.reject(new Error("Unexpected request in ATM detail test: " + pathname));
}

describe("Fraud Operations dashboard", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    window.history.replaceState({}, "", "/");
  });

  it("shows SSO sign-in when there is no authenticated session", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ message: "Unauthorized" }), { status: 401 }),
    ));

    render(<App />);

    expect(await screen.findByRole("link", { name: /continue with sso/i })).toHaveAttribute("href", "/auth/login");
  });

  it("shows metrics and admin navigation for an SSO admin", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({ content: [{
        eventId: "audit-1", actorId: "another-user", actorRoles: ["SSO_Editor"],
        actionType: "RULE_PROPOSED", targetResourceId: "proposal-1",
        beforeState: {}, afterState: {}, correlationId: "corr-1", occurredAt: "2026-11-10T12:00:00Z",
      }] }))
      .mockResolvedValueOnce(Response.json({ content: [
        { proposalId: "own", ruleName: "AMOUNT_THRESHOLD", proposerId: "local-admin", proposerRoles: ["SSO_Admin"], weight: 55, enabled: true, parameters: {}, status: "PENDING", approverId: null, rejectionReason: null, createdAt: "2026-11-10T12:00:00Z", updatedAt: "2026-11-10T12:00:00Z" },
        { proposalId: "other", ruleName: "AMOUNT_THRESHOLD", proposerId: "another-user", proposerRoles: ["SSO_Editor"], weight: 60, enabled: false, parameters: {}, status: "PENDING", approverId: null, rejectionReason: null, createdAt: "2026-11-10T12:00:00Z", updatedAt: "2026-11-10T12:00:00Z" },
      ] }))
      .mockResolvedValueOnce(Response.json({
        AMOUNT_THRESHOLD: { ruleName: "AMOUNT_THRESHOLD", weight: 50, enabled: true, parameters: { threshold: "50000" }, updatedAt: "2026-11-10T12:00:00Z" },
        TIME_OF_DAY: { ruleName: "TIME_OF_DAY", weight: 40, enabled: true, parameters: { "start-hour": "0", "end-hour": "5" }, updatedAt: "2026-11-10T12:00:00Z" },
        COUNTRY_BLOCKLIST: { ruleName: "COUNTRY_BLOCKLIST", weight: 60, enabled: true, parameters: { "blocked-countries": "NG,KP,IR" }, updatedAt: "2026-11-10T12:00:00Z" },
        VELOCITY_CHECK: { ruleName: "VELOCITY_CHECK", weight: 25, enabled: true, parameters: {}, updatedAt: "2026-11-10T12:00:00Z" },
      })));

    render(<App />);

    expect(await screen.findByText("Good day, Local")).toBeInTheDocument();
    expect(screen.getByText("Rules by category")).toBeInTheDocument();
    expect(screen.getByText("Evaluation audit log")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Evaluations" })).toHaveAttribute("href", "#evaluations");
    expect(screen.getByText("Configuration changes require independent approval")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "ATM rule changes & maker–checker" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "ATM fraud controls — effective policy" })).toBeInTheDocument();
    expect(screen.getByText("Flags transactions exceeding the currently configured amount threshold")).toBeInTheDocument();
    expect(screen.queryByText("Flags transactions exceeding R50000")).not.toBeInTheDocument();
    expect(screen.getByText("ZAR 50000 (blocks above)")).toBeInTheDocument();
    expect(screen.getByText("0:00–5:00 Africa/Johannesburg")).toBeInTheDocument();
    expect(screen.getByText("NG,KP,IR")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "ATM controls" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByLabelText("General scoring weight (unused by ATM-V1)")).toHaveValue(50);
    expect(screen.getByRole("heading", { name: "System audit log" })).toBeInTheDocument();
    expect(screen.getByText("RULE_PROPOSED")).toBeInTheDocument();
    const approvalButtons = screen.getAllByRole("button", { name: "Approve" });
    expect(approvalButtons[0]).toBeDisabled();
    expect(approvalButtons[1]).toBeEnabled();
    expect(screen.getByText("Independent approver required")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole("button", { name: "Submit proposal" })).toBeEnabled());
    expect(screen.getByText("SSO_Admin")).toBeInTheDocument();
    expect(screen.getByText("80")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("AMOUNT THRESHOLD")).toBeInTheDocument());
    const navigationColors = [
      ["ATM fraud controls", "active-rules"],
      ["Rule approvals", "active-proposals"],
      ["System audit", "active-system-audit"],
      ["Evaluations", "active-evaluations"],
    ];
    for (const [label, selectedClass] of navigationColors) {
      const link = screen.getByRole("link", { name: label });
      fireEvent.click(link);
      await waitFor(() => expect(link).toHaveClass(selectedClass));
    }
  });

  it("refreshes durable denied-action records when the System Audit tab opens", async () => {
    const fetched = vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({content: []}))
      .mockResolvedValueOnce(Response.json({content: []}))
      .mockResolvedValueOnce(Response.json({}))
      .mockResolvedValueOnce(Response.json({content: [{
        eventId: "audit-denied", actorId: "editor-oidc", actorRoles: ["SSO_Editor"],
        actionType: "RULE_ACTION_DENIED", targetResourceId: "RULE_PROPOSAL_CREATE",
        beforeState: {}, afterState: {roles: ["SSO_Editor"]},
        correlationId: "corr-denied", occurredAt: "2026-11-23T10:43:16Z",
      }]}));
    vi.stubGlobal("fetch", fetched);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.click(screen.getByRole("link", {name: "System audit"}));
    expect(await screen.findByText("RULE_ACTION_DENIED")).toBeInTheDocument();
    expect(screen.getByText("RULE_PROPOSAL_CREATE")).toBeInTheDocument();
    expect(screen.getByText("editor-oidc")).toBeInTheDocument();
    expect(fetched.mock.calls.filter(([url]) => url === "/bff/audit-events?page=0&size=100"))
      .toHaveLength(2);
  });

  it("does not show privileged navigation to a normal user", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json({ ...session, roles: ["User"] }))
      .mockResolvedValueOnce(Response.json(dashboard)));

    render(<App />);

    await screen.findByText("Good day, Local");
    expect(screen.queryByText("SSO_Admin")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /manage rules/i })).not.toBeInTheDocument();
  });

  it("limits ATM maker-checker proposals to mandatory controls and separates general rules", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({ content: [] }))
      .mockResolvedValueOnce(Response.json({ content: [
        { proposalId: "atm", ruleName: "AMOUNT_THRESHOLD", proposerId: "maker-atm", weight: 20, enabled: true, status: "PENDING" },
        { proposalId: "general", ruleName: "VELOCITY_CHECK", proposerId: "maker-general", weight: 30, enabled: true, status: "PENDING" },
      ] }))
      .mockResolvedValueOnce(Response.json({
        AMOUNT_THRESHOLD: {ruleName: "AMOUNT_THRESHOLD", weight: 20, enabled: true, parameters: {threshold: "50000"}, updatedAt: "2026-11-10T12:00:00Z"},
        TIME_OF_DAY: {ruleName: "TIME_OF_DAY", weight: 30, enabled: true, parameters: {"start-hour": "0", "end-hour": "5"}, updatedAt: "2026-11-10T12:00:00Z"},
        COUNTRY_BLOCKLIST: {ruleName: "COUNTRY_BLOCKLIST", weight: 40, enabled: true, parameters: {"blocked-countries": "NG,KP,IR"}, updatedAt: "2026-11-10T12:00:00Z"},
        VELOCITY_CHECK: {ruleName: "VELOCITY_CHECK", weight: 25, enabled: true, parameters: {}, updatedAt: "2026-11-10T12:00:00Z"},
      })));
    render(<App />);
    await screen.findByText("Good day, Local");
    expect(screen.getByText("ZAR 50000 (blocks above)")).toBeInTheDocument();
    expect(screen.getByText("maker-atm")).toBeInTheDocument();
    expect(screen.queryByText("maker-general")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "General fraud rules" }));
    expect(screen.getByRole("button", { name: "General fraud rules" })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByText("maker-general")).toBeInTheDocument();
    expect(screen.queryByText("maker-atm")).not.toBeInTheDocument();
    expect(screen.getByLabelText("Weight")).toHaveValue(25);
    expect(screen.getByRole("combobox", { name: "Rule" })).toHaveValue("VELOCITY_CHECK");
  });

  it("warns for disabled mandatory ATM configuration and before submitting a disable proposal", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({ content: [] }))
      .mockResolvedValueOnce(Response.json({ content: [] }))
      .mockResolvedValueOnce(Response.json({
        AMOUNT_THRESHOLD: {ruleName: "AMOUNT_THRESHOLD", weight: 20, enabled: true, parameters: {threshold: "50000"}, updatedAt: "2026-11-10T12:00:00Z"},
        TIME_OF_DAY: {ruleName: "TIME_OF_DAY", weight: 30, enabled: false, parameters: {"start-hour": "0", "end-hour": "5"}, updatedAt: "2026-11-10T12:00:00Z"},
        COUNTRY_BLOCKLIST: {ruleName: "COUNTRY_BLOCKLIST", weight: 40, enabled: true, parameters: {"blocked-countries": "NG,KP,IR"}, updatedAt: "2026-11-10T12:00:00Z"},
      })));
    render(<App />);
    await screen.findByText("Good day, Local");
    expect(screen.getByText(/ATM screening UNAVAILABLE/)).toBeInTheDocument();
    fireEvent.click(screen.getByLabelText("Enabled"));
    expect(screen.getByText(/Disabling a required ATM rule will make ATM screening UNAVAILABLE/)).toBeInTheDocument();
  });

  it("does not offer maker-checker actions or request privileged configs for SSO editors", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({ ...session, roles: ["SSO_Editor"] }))
      .mockResolvedValueOnce(Response.json(dashboard));
    vi.stubGlobal("fetch", fetchMock);

    render(<App />);

    await screen.findByText("Good day, Local");
    expect(screen.getByRole("heading", { name: "ATM rule changes & maker–checker" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Submit proposal" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Approve" })).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([url]) => String(url)))
      .not.toContain("/bff/rule-configs");
    expect(fetchMock.mock.calls.map(([url]) => String(url)))
      .not.toContain("/bff/proposals?page=0&size=100");
  });

  it("scrolls to a directly linked ATM history panel after async dashboard initialization", async () => {
    window.history.replaceState({}, "", "/#atm-transactions");
    const scroll = vi.fn();
    const oldScroll = Element.prototype.scrollIntoView;
    Element.prototype.scrollIntoView = scroll;
    try {
      vi.stubGlobal("fetch", vi.fn()
        .mockResolvedValueOnce(Response.json(session))
        .mockResolvedValueOnce(Response.json(dashboard))
        .mockResolvedValueOnce(Response.json({content: []}))
        .mockResolvedValueOnce(Response.json({content: []}))
        .mockResolvedValueOnce(Response.json({}))
        .mockResolvedValueOnce(Response.json(atmPaymentHistory))
        .mockImplementation(auditedAtmDetailStub));
      render(<App />);
      expect(await screen.findByText("SYN000000909")).toBeInTheDocument();
      expect(scroll).toHaveBeenCalledWith({behavior: "smooth", block: "start"});
      const payment = screen.getByRole("region", {name: "Live ATM transaction history"});
      fireEvent.click(within(payment).getByRole("button", {name: "View details"}));
      expect(await screen.findByRole("region", {name: "Selected ATM payment details"})).toBeInTheDocument();
      await waitFor(() => expect(scroll).toHaveBeenCalledWith({behavior: "smooth", block: "nearest"}));
    } finally {
      if (oldScroll) Element.prototype.scrollIntoView = oldScroll;
      else delete (Element.prototype as unknown as {scrollIntoView?: unknown}).scrollIntoView;
    }
  });

  it("shows real synthetic ATM payments retrieved from the authenticated BFF", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({ content: [] }))
      .mockResolvedValueOnce(Response.json({ content: [] }))
      .mockResolvedValueOnce(Response.json({}))
      .mockResolvedValueOnce(Response.json(atmPaymentHistory))
        .mockImplementation(auditedAtmDetailStub);
    vi.stubGlobal("fetch", fetchMock);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.click(screen.getByRole("link", {name: "ATM transactions (live)"}));
    expect(await screen.findByText("SYN000000909")).toBeInTheDocument();
    expect(screen.getByText("750,00")).toBeInTheDocument();
    expect(screen.getByText("STAN 909")).toBeInTheDocument();
    expect(within(screen.getByRole("region", {name: "Live ATM transaction history"})).getByText("APPROVED")).toHaveClass("atm-status", "approved");
    expect(screen.getByText("NOT_STARTED")).toHaveClass("atm-status", "not_started");
    expect(screen.getByText("Live feed connected")).toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([url]) => String(url))).toContain("/bff/atm/payments");
    const atmSection = screen.getByRole("region", {name: "Live ATM transaction history"});
    fireEvent.click(within(atmSection).getByRole("button", {name: "View details"}));
    expect(await screen.findByText(/Payment ID: p1/)).toBeInTheDocument();
    expect(screen.getByRole("region", {name: "Payment lifecycle"})).toBeInTheDocument();
    expect(screen.getByRole("region", {name: "Fraud evaluation"})).toBeInTheDocument();
    expect(screen.getByText(/Correlation ID: 11111111-1111-4111-8111-111111111111/)).toBeInTheDocument();
    expect(screen.getByText("Evaluated — No rules triggered.")).toBeInTheDocument();
    expect(within(screen.getByRole("table", {name: "Actual ATM rule outcomes"}))
      .getAllByText("NOT TRIGGERED")).toHaveLength(3);
    expect(screen.getByText("Withdrawal amount did not exceed the configured threshold.")).toBeInTheDocument();
    expect(screen.getByText("Withdrawal occurred outside the configured restricted-hours window.")).toBeInTheDocument();
    expect(screen.getByText("Trusted terminal country did not match the configured country blocklist.")).toBeInTheDocument();
  });

  it("explains a persisted blocked-country result without inventing other rule outcomes", async () => {
    const blocked = {source: "payment_lifecycle", payments: [{
      ...atmPaymentHistory.payments[0], authorizationStatus: "DECLINED", issuerResponseCode: null,
      fraudEvaluation: {...atmPaymentHistory.payments[0].fraudEvaluation, finalDecision: "BLOCKED",
        ruleResults: [
          {ruleName: "AMOUNT_THRESHOLD", triggered: false},
          {ruleName: "COUNTRY_BLOCKLIST", triggered: true},
        ]},
    }]};
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({content: []}))
      .mockResolvedValueOnce(Response.json({content: []}))
      .mockResolvedValueOnce(Response.json({}))
      .mockResolvedValueOnce(Response.json(blocked))
      .mockImplementation(auditedAtmDetailStub));
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.click(screen.getByRole("link", {name: "ATM transactions (live)"}));
    const section = screen.getByRole("region", {name: "Live ATM transaction history"});
    fireEvent.click(await within(section).findByRole("button", {name: "View details"}));
    const table = await screen.findByRole("table", {name: "Actual ATM rule outcomes"});
    expect(within(table).getByText("Trusted terminal country matched the configured country blocklist.")).toBeInTheDocument();
    expect(within(table).getAllByRole("row")).toHaveLength(3); // header + only two executed rules
    expect(within(table).getByText("TRIGGERED")).toHaveClass("atm-status", "triggered");
    expect(within(section).getAllByText("BLOCKED")[0]).toHaveClass("atm-status", "blocked");
    expect(within(table).queryByText("TIME_OF_DAY")).not.toBeInTheDocument();
    expect(screen.queryByText("Evaluated — No rules triggered.")).not.toBeInTheDocument();
  });

  it("never misrepresents issuer approval as fraud evidence when no record exists", async () => {
    const withoutEvidence = {source:"payment_lifecycle", payments:[{
      ...atmPaymentHistory.payments[0], fraudEvaluation:{
        availability:"UNAVAILABLE",source:"NO_PERSISTED_ATM_EVIDENCE"},
    }]};
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json(session))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({content:[]}))
      .mockResolvedValueOnce(Response.json({content:[]}))
      .mockResolvedValueOnce(Response.json({}))
      .mockResolvedValueOnce(Response.json(withoutEvidence))
      .mockImplementation(auditedAtmDetailStub);
    vi.stubGlobal("fetch", fetchMock);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.click(screen.getByRole("link", {name:"ATM transactions (live)"}));
    const section = screen.getByRole("region", {name:"Live ATM transaction history"});
    fireEvent.click(await within(section).findByRole("button", {name:"View details"}));
    expect(await screen.findByText(/no persisted ATM assessment evidence for this payment/)).toBeInTheDocument();
    expect(screen.getByText("UNAVAILABLE")).toHaveClass("atm-status", "unavailable");
    expect(screen.queryByText("Evaluated — No rules triggered.")).not.toBeInTheDocument();
  });

  it("does not expose the live ATM feed navigation to editors", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json({...session, roles:["SSO_Editor"]}))
      .mockResolvedValueOnce(Response.json(dashboard)));
    render(<App />);
    await screen.findByText("Good day, Local");
    expect(screen.queryByRole("link", {name:"ATM transactions (live)"})).not.toBeInTheDocument();
  });

  it("loads filtered transactions and full rule details from dashboard metrics", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({ ...session, roles: ["User"] }))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({
        content: [{
          evaluationId: "e-flagged",
          transactionId: "txn-flagged",
          customerId: "cust-2",
          decision: "FLAGGED",
          riskScore: 42,
          evaluatedAt: "2026-11-10T12:00:00Z",
        }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }))
      .mockResolvedValueOnce(Response.json({
        evaluationId: "e-flagged",
        transactionId: "txn-flagged",
        customerId: "cust-2",
        decision: "FLAGGED",
        riskScore: 42,
        evaluatedAt: "2026-11-10T12:00:00Z",
        ruleResults: [{ ruleName: "VELOCITY_CHECK", triggered: true, score: 42, reason: "Unusual transaction frequency" }],
      }))
      .mockResolvedValueOnce(Response.json({
        content: [{ evaluationId: "e-all", transactionId: "txn-all", customerId: "cust-3", decision: "APPROVED", riskScore: 0, evaluatedAt: "2026-11-10T12:00:00Z" }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }))
      .mockResolvedValueOnce(Response.json({
        content: [{ evaluationId: "e-blocked", transactionId: "txn-blocked", customerId: "cust-4", decision: "BLOCKED", riskScore: 90, evaluatedAt: "2026-11-10T12:00:00Z" }],
        totalElements: 1,
        totalPages: 1,
        number: 0,
        size: 20,
      }));
    vi.stubGlobal("fetch", fetchMock);
    const lastFetchUrl = () => {
      const lastCall = fetchMock.mock.lastCall;
      if (!lastCall) {
        throw new Error("Expected fetch to have been called");
      }
      return new URL(lastCall[0], window.location.origin);
    };

    render(<App />);

    expect(await screen.findByRole("link", { name: "Total evaluations: 100. View transactions" })).toHaveAttribute("href", "#evaluations");
    expect(screen.getByRole("link", { name: "Blocked transactions: 8. Review blocked" })).toHaveAttribute("href", "#evaluations");
    const activeRulesMetric = screen.getByRole("link", { name: "Active fraud rules: 8. View rules" });
    expect(activeRulesMetric).toHaveAttribute("href", "#rules");
    fireEvent.click(screen.getByRole("link", { name: "Flagged transactions: 12. Review flagged" }));

    expect(await screen.findByText("txn-flagged")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenLastCalledWith(
      expect.stringContaining("decision=FLAGGED"),
      expect.objectContaining({ credentials: "same-origin" }),
    );

    fireEvent.click(screen.getByRole("button", { name: "View details" }));
    expect(await screen.findByText("Unusual transaction frequency")).toBeInTheDocument();
    expect(screen.getByText("VELOCITY_CHECK")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("link", { name: "Total evaluations: 100. View transactions" }));
    expect(await screen.findByText("txn-all")).toBeInTheDocument();
    const allEvaluationsUrl = lastFetchUrl();
    expect(allEvaluationsUrl.pathname).toBe("/bff/evaluations");
    expect(allEvaluationsUrl.searchParams.has("decision")).toBe(false);

    fireEvent.click(screen.getByRole("link", { name: "Blocked transactions: 8. Review blocked" }));
    expect(await screen.findByText("txn-blocked")).toBeInTheDocument();
    const blockedEvaluationsUrl = lastFetchUrl();
    expect(blockedEvaluationsUrl.searchParams.get("decision")).toBe("BLOCKED");

    fireEvent.click(activeRulesMetric);
    await waitFor(() => expect(window.location.hash).toBe("#rules"));
  });

  it("retrieves a generated core evaluation by exact ID, not from the ATM payment feed", async () => {
    const id = "e75bdb32-8407-4475-abbd-13eaf0e47e78";
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({...session, roles: ["User"]}))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json({
        evaluationId: id, transactionId: "SUBMISSION-synthetic-abc",
        customerId: "SYNTHETIC-abc", decision: "FLAGGED", riskScore: 42,
        evaluatedAt: "2026-11-18T17:00:00Z",
        ruleResults: [{ruleName: "AMOUNT_THRESHOLD", triggered: true, score: 42,
          reason: "Test threshold exceeded"}],
      }));
    vi.stubGlobal("fetch", fetchMock);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.change(screen.getByLabelText("Find a core synthetic evaluation by ID"), {target: {value: id}});
    fireEvent.click(screen.getByRole("button", {name: "Find evaluation"}));
    const found = await screen.findByRole("region", {name: "Found core fraud evaluation"});
    expect(found).toHaveTextContent("SUBMISSION-synthetic-abc");
    expect(found).toHaveTextContent("FLAGGED");
    expect(found).toHaveTextContent("AMOUNT_THRESHOLD: Triggered");
    expect(fetchMock).toHaveBeenLastCalledWith(
      `/bff/evaluations/${id}`, expect.objectContaining({credentials: "same-origin"}),
    );
    expect(fetchMock.mock.calls.map(([url]) => String(url))).not.toContain("/bff/atm/payments");
  });

  it("rejects invalid evaluation IDs without sending a request", async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({...session, roles: ["User"]}))
      .mockResolvedValueOnce(Response.json(dashboard));
    vi.stubGlobal("fetch", fetchMock);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.change(screen.getByLabelText("Find a core synthetic evaluation by ID"), {target: {value: "SYN000009913"}});
    fireEvent.click(screen.getByRole("button", {name: "Find evaluation"}));
    expect(await screen.findByText("Enter a valid core fraud evaluation UUID from the smoke script.")).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("refreshes core dashboard metrics and persisted evaluations through existing BFF paths", async () => {
    const current = {...dashboard, evaluations: {...dashboard.evaluations, totalEvaluations: 101}};
    const fetchMock = vi.fn()
      .mockResolvedValueOnce(Response.json({...session, roles: ["User"]}))
      .mockResolvedValueOnce(Response.json(dashboard))
      .mockResolvedValueOnce(Response.json(current))
      .mockResolvedValueOnce(Response.json({
        content: [{evaluationId: "e-new", transactionId: "SUBMISSION-new", customerId: "SYNTHETIC-new",
          decision: "APPROVED", riskScore: 0, evaluatedAt: "2026-11-18T17:00:00Z"}],
        totalElements: 1, totalPages: 1, number: 0, size: 20,
      }));
    vi.stubGlobal("fetch", fetchMock);
    render(<App />);
    await screen.findByText("Good day, Local");
    fireEvent.click(screen.getByRole("button", {name: "Refresh core results"}));
    expect(await screen.findByText("SUBMISSION-new")).toBeInTheDocument();
    expect(screen.getByRole("link", {name: "Total evaluations: 101. View transactions"})).toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([url]) => String(url)))
      .toContain("/bff/evaluations?page=0&size=20&sort=evaluatedAt%2Cdesc");
    expect(fetchMock.mock.calls.map(([url]) => String(url))).not.toContain("/bff/atm/payments");
  });

  it("updates the selected workspace navigation section", async () => {
    vi.stubGlobal("fetch", vi.fn()
      .mockResolvedValueOnce(Response.json({ ...session, roles: ["User"] }))
      .mockResolvedValueOnce(Response.json(dashboard)));

    render(<App />);

    const rulesLink = await screen.findByRole("link", { name: "ATM fraud controls" });
    fireEvent.click(rulesLink);
    await waitFor(() => expect(rulesLink).toHaveAttribute("aria-current", "location"));
    expect(screen.getByRole("link", { name: "Evaluations" })).not.toHaveAttribute("aria-current", "location");
  });
});
