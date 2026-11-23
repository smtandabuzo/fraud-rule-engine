import type {
  AtmPaymentHistory,
  DashboardData,
  EvaluationAuditEvent,
  EvaluationDetail,
  Page,
  RuleChangeProposal,
  RuleConfigChange,
  RuleConfigs,
  SessionUser,
  SystemAuditEvent,
} from "./types";

export class ApiError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    credentials: "same-origin",
    headers: { Accept: "application/json", ...init?.headers },
    ...init,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => undefined);
    throw new ApiError(body?.message ?? `Request failed (${response.status})`, response.status);
  }
  return response.json() as Promise<T>;
}

export async function getSession(): Promise<SessionUser> {
  return request<SessionUser>("/bff/session");
}

export async function getDashboard(): Promise<DashboardData> {
  return request<DashboardData>("/bff/dashboard");
}

export async function getEvaluations(page: number, decision?: string): Promise<Page<EvaluationAuditEvent>> {
  const query = new URLSearchParams({
    page: String(page),
    size: "20",
    sort: "evaluatedAt,desc",
  });
  if (decision) query.set("decision", decision);
  return request<Page<EvaluationAuditEvent>>(`/bff/evaluations?${query}`);
}

export async function getEvaluation(evaluationId: string): Promise<EvaluationDetail> {
  return request<EvaluationDetail>(`/bff/evaluations/${encodeURIComponent(evaluationId)}`);
}

export async function getProposals(): Promise<Page<RuleChangeProposal>> {
  return request<Page<RuleChangeProposal>>("/bff/proposals?page=0&size=100");
}

export async function getSystemAuditEvents(): Promise<Page<SystemAuditEvent>> {
  return request<Page<SystemAuditEvent>>("/bff/audit-events?page=0&size=100");
}

export async function getRuleConfigs(): Promise<RuleConfigs> {
  return request<RuleConfigs>("/bff/rule-configs");
}

async function post<T>(path: string, body?: unknown): Promise<T> {
  const token = await getCsrfToken();
  return request<T>(path, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-CSRF-Token": token },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
}

export async function submitRuleProposal(ruleName: string, change: RuleConfigChange): Promise<RuleChangeProposal> {
  return post<RuleChangeProposal>(`/bff/rules/${encodeURIComponent(ruleName)}/proposals`, change);
}

export async function approveProposal(proposalId: string): Promise<RuleChangeProposal> {
  return post<RuleChangeProposal>(`/bff/proposals/${encodeURIComponent(proposalId)}/approve`);
}

export async function rejectProposal(proposalId: string): Promise<RuleChangeProposal> {
  return post<RuleChangeProposal>(`/bff/proposals/${encodeURIComponent(proposalId)}/reject`, {});
}

export async function getCsrfToken(): Promise<string> {
  const result = await request<{ token: string }>("/bff/csrf");
  return result.token;
}

export async function signOut(): Promise<void> {
  const token = await getCsrfToken();
  const form = document.createElement("form");
  form.method = "POST";
  form.action = "/auth/logout";
  const input = document.createElement("input");
  input.type = "hidden";
  input.name = "csrf_token";
  input.value = token;
  form.append(input);
  document.body.append(form);
  form.submit();
}

/** Explicit, audited access gate before displaying an ATM payment's detail panel.
 * The trusted BFF validates the payment UUID/RRN against its private read-model
 * source and persists a signed, server-derived OIDC audit event.
 */
export async function recordAtmPaymentDetailAccess(paymentId: string, rrn: string): Promise<void> {
  const token = await getCsrfToken();
  const response = await fetch(`/bff/atm/payments/${encodeURIComponent(paymentId)}/access`, {
    method: "POST",
    credentials: "same-origin",
    headers: { "Content-Type": "application/json", "X-CSRF-Token": token },
    body: JSON.stringify({ rrn }),
  });
  if (!response.ok) {
    throw new ApiError("Payment details could not be verified and audited.", response.status);
  }
}

/** Live, read-only synthetic ATM lifecycle history; no browser-to-DB access. */
export async function getAtmPaymentHistory(rrn?: string): Promise<AtmPaymentHistory> {
  const query = rrn ? `?rrn=${encodeURIComponent(rrn)}` : "";
  return request<AtmPaymentHistory>(`/bff/atm/payments${query}`);
}
