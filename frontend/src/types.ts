export type AppRole = "SSO_Admin" | "SSO_RiskManager" | "SSO_Auditor" | "SSO_Editor" | "User";

export interface SessionUser {
  id: string;
  name: string;
  email: string;
  roles: string[];
}

export interface EvaluationStats {
  totalEvaluations: number;
  approved: number;
  flagged: number;
  blocked: number;
  averageRiskScore: number;
}

export interface RuleStats {
  totalRules: number;
  activeRules: number;
  rulesByCategory: Record<string, number>;
  activeRulesByCategory: Record<string, number>;
}

export interface RuleMetadata {
  name: string;
  description: string;
  category: string;
  maxScore: number;
}

export interface DashboardData {
  evaluations: EvaluationStats;
  rules: RuleStats;
  activeRules: RuleMetadata[];
  recentEvaluations: EvaluationAuditEvent[];
}

export interface EvaluationAuditEvent {
  evaluationId: string;
  transactionId: string;
  customerId: string;
  decision: string;
  riskScore: number;
  evaluatedAt: string;
}

export interface EvaluationRuleResult {
  ruleName: string;
  triggered: boolean;
  score: number;
  reason: string | null;
}

export interface EvaluationDetail extends EvaluationAuditEvent {
  ruleResults: EvaluationRuleResult[];
}

export type EvaluationFilter = "recent" | "all" | "FLAGGED" | "BLOCKED";

export type ProposalStatus = "PENDING" | "APPROVED" | "REJECTED";

export interface RuleChangeProposal {
  proposalId: string;
  ruleName: string;
  proposerId: string;
  proposerRoles: string[];
  weight: number;
  enabled: boolean;
  parameters: Record<string, string>;
  status: ProposalStatus;
  approverId: string | null;
  rejectionReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SystemAuditEvent {
  eventId: string;
  actorId: string;
  actorRoles: string[];
  actionType: string;
  targetResourceId: string;
  beforeState: Record<string, unknown>;
  afterState: Record<string, unknown>;
  correlationId: string;
  occurredAt: string;
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export interface RuleConfig {
  ruleName: string;
  weight: number;
  enabled: boolean;
  parameters: Record<string, string>;
  updatedAt: string;
}

export type RuleConfigs = Record<string, RuleConfig>;

export interface RuleConfigChange {
  weight: number;
  enabled: boolean;
  parameters: Record<string, string>;
}

export interface AtmFraudEvaluation {
  availability: "PERSISTED" | "UNAVAILABLE";
  source: "payment_atm_fraud_evidence" | "NO_PERSISTED_ATM_EVIDENCE";
  correlationId?: string;
  evaluatedAt?: string;
  policyVersion?: string;
  finalDecision?: "APPROVED" | "BLOCKED" | "UNAVAILABLE";
  ruleResults?: { ruleName: string; triggered: boolean }[];
}
/** Payment-owned synthetic lifecycle state, separate from core fraud evaluations. */
export interface AtmPayment {
  paymentId: string;
  terminalId: string;
  rrn: string;
  stan: number;
  amountMinor: number;
  authorizationStatus: string;
  issuerResponseCode: string | null;
  dispenseStatus: string;
  reversalStatus: string;
  createdAt: string;
  updatedAt: string;
  fraudEvaluation: AtmFraudEvaluation;
}
export interface AtmPaymentHistory {
  source: "payment_lifecycle";
  payments: AtmPayment[];
}
