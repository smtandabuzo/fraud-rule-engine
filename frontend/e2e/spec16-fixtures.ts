/** Deterministic, purely synthetic ATM browser-contract data.
 * Used by Playwright's local Chromium mock and the CI-only Vite BFF fixture.
 * No production credentials, live payment records or stored customer data.
 */
export const admin = { id: "e2e-admin", name: "E2E Admin", email: "e2e@example.test", roles: ["SSO_Admin"] };
export const auditor = { ...admin, roles: ["SSO_Auditor"] };
export const editor = { ...admin, roles: ["SSO_Editor"] };
export const dashboard = {
  evaluations: { totalEvaluations: 2, approved: 1, flagged: 0, blocked: 1, averageRiskScore: 40 },
  rules: { totalRules: 3, activeRules: 3, rulesByCategory: {}, activeRulesByCategory: {} },
  activeRules: [], recentEvaluations: [],
};
export const payment = {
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
export const blocked = {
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
export const historical = {
  ...payment, paymentId: "33333333-3333-4333-8333-333333333333",
  rrn: "E2E000000003",
  fraudEvaluation: { availability: "UNAVAILABLE", source: "NO_PERSISTED_ATM_EVIDENCE" },
};

