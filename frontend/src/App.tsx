import { Fragment, useEffect, useRef, useState, type FormEvent } from "react";
import {
  ApiError,
  approveProposal,
  recordAtmPaymentDetailAccess,
  getDashboard,
  getAtmPaymentHistory,
  getEvaluation,
  getEvaluations,
  getProposals,
  getRuleConfigs,
  getSession,
  getSystemAuditEvents,
  rejectProposal,
  signOut,
  submitRuleProposal,
} from "./api";
import type {
  AtmPayment,
  AtmPaymentHistory,
  DashboardData,
  EvaluationDetail,
  EvaluationFilter,
  EvaluationAuditEvent,
  Page,
  RuleChangeProposal,
  RuleConfigs,
  SessionUser,
  SystemAuditEvent,
} from "./types";

function initials(name: string): string {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join("");
}

function formatNumber(value: number): string {
  return new Intl.NumberFormat("en-ZA").format(value);
}

// ATM-V1 uses these three required rule configurations. Unlike the general
// fraud-engine scoring path, ATM screening blocks if ANY rule triggers.
const ATM_RULES = ["AMOUNT_THRESHOLD", "TIME_OF_DAY", "COUNTRY_BLOCKLIST"] as const;
type RuleScope = "atm" | "general";
const isAtmRule = (name: string): boolean => ATM_RULES.some((rule) => rule === name);

function atmRuleLabel(name: string): string {
  const labels: Record<string, string> = {
    AMOUNT_THRESHOLD: "Withdrawal amount threshold",
    TIME_OF_DAY: "Restricted hours (SAST)",
    COUNTRY_BLOCKLIST: "Blocked terminal countries",
  };
  return labels[name] ?? name;
}

/** Explanations describe the persisted rule result, not a reconstruction of historical parameters. */
function atmOutcomeExplanation(name: string, triggered: boolean): string {
  const descriptions: Record<string, [string, string]> = {
    AMOUNT_THRESHOLD: ["Withdrawal amount exceeded the configured threshold at evaluation time.", "Withdrawal amount did not exceed the configured threshold."],
    TIME_OF_DAY: ["Withdrawal occurred within the configured restricted-hours window (SAST).", "Withdrawal occurred outside the configured restricted-hours window."],
    COUNTRY_BLOCKLIST: ["Trusted terminal country matched the configured country blocklist.", "Trusted terminal country did not match the configured country blocklist."],
  };
  const description = descriptions[name];
  return description ? description[triggered ? 0 : 1] : "Rule explanation unavailable.";
}

function atmParameterSummary(name: string, params: Record<string, string>): string {
  if (name === "AMOUNT_THRESHOLD") return `ZAR ${params.threshold ?? "not configured"} (blocks above)`;
  if (name === "TIME_OF_DAY") return `${params["start-hour"] ?? "?"}:00–${params["end-hour"] ?? "?"}:00 Africa/Johannesburg`;
  if (name === "COUNTRY_BLOCKLIST") return params["blocked-countries"] || "No country codes configured";
  return JSON.stringify(params);
}

export default function App() {
  const [user, setUser] = useState<SessionUser | null>(null);
  const [dashboard, setDashboard] = useState<DashboardData | null>(null);
  const [proposals, setProposals] = useState<RuleChangeProposal[]>([]);
  const [ruleConfigs, setRuleConfigs] = useState<RuleConfigs>({});
  const [systemAuditEvents, setSystemAuditEvents] = useState<SystemAuditEvent[]>([]);
  const [evaluationFilter, setEvaluationFilter] = useState<EvaluationFilter>("recent");
  const [evaluationPage, setEvaluationPage] = useState<Page<EvaluationAuditEvent> | null>(null);
  const [evaluationLoading, setEvaluationLoading] = useState(false);
  const [selectedEvaluation, setSelectedEvaluation] = useState<EvaluationDetail | null>(null);
  const [detailLoadingId, setDetailLoadingId] = useState<string | null>(null);
  const [lookupEvaluationId, setLookupEvaluationId] = useState("");
  const [lookupResult, setLookupResult] = useState<EvaluationDetail | null>(null);
  const [lookupLoading, setLookupLoading] = useState(false);
  const [refreshingResults, setRefreshingResults] = useState(false);
  const [atmHistory, setAtmHistory] = useState<AtmPaymentHistory | null>(null);
  const [atmFeedError, setAtmFeedError] = useState<string | null>(null);
  const [atmAccessError, setAtmAccessError] = useState<string | null>(null);
  const [atmAccessPendingId, setAtmAccessPendingId] = useState<string | null>(null);
  const [atmFeedLoading, setAtmFeedLoading] = useState(false);
  const [atmSelectedPayment, setAtmSelectedPayment] = useState<AtmPayment | null>(null);
  const lastAtmSectionScroll = useRef(false);
  const [atmRrnFilter, setAtmRrnFilter] = useState("");
  const [activeSection, setActiveSection] = useState(() => window.location.hash.slice(1) || "overview");
  const evaluationRequestId = useRef(0);
  const detailRequestId = useRef(0);
  const [ruleScope, setRuleScope] = useState<RuleScope>("atm");
  const [selectedRule, setSelectedRule] = useState("");
  const [weight, setWeight] = useState(0);
  const [enabled, setEnabled] = useState(true);
  const [parametersText, setParametersText] = useState("{}");
  const [submittingProposal, setSubmittingProposal] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  const canPropose = user?.roles.some((role) => ["SSO_Admin", "SSO_RiskManager"].includes(role)) ?? false;
  const canApprove = user?.roles.some((role) => ["SSO_Admin", "SSO_RiskManager"].includes(role)) ?? false;
  const canReadAtmPayments = user?.roles.some((role) => ["SSO_Admin", "SSO_RiskManager", "SSO_Auditor"].includes(role)) ?? false;
  const canReadAudit = user?.roles.some((role) => ["SSO_Admin", "SSO_RiskManager", "SSO_Auditor"].includes(role)) ?? false;
  const eligibleConfigs = Object.values(ruleConfigs)
    .filter((config) => (ruleScope === "atm") === isAtmRule(config.ruleName))
    .sort((a, b) => a.ruleName.localeCompare(b.ruleName));
  const visibleProposals = proposals.filter((proposal) => (ruleScope === "atm") === isAtmRule(proposal.ruleName));
  const atmUnavailable = canPropose && ATM_RULES.some((name) => !ruleConfigs[name]?.enabled);
  const evaluationRows = evaluationPage?.content
    ?? (evaluationFilter === "recent" ? dashboard?.recentEvaluations ?? [] : []);

  useEffect(() => {
    const updateActiveSection = () => setActiveSection(window.location.hash.slice(1) || "overview");
    window.addEventListener("hashchange", updateActiveSection);
    return () => window.removeEventListener("hashchange", updateActiveSection);
  }, []);

  // Hash navigation can run before the dashboard is loaded, so scroll once the
  // actual payment-history section exists (including a directly opened URL).
  useEffect(() => {
    if (activeSection !== "atm-transactions") {
      lastAtmSectionScroll.current = false;
      return;
    }
    if (!dashboard || !canReadAtmPayments || lastAtmSectionScroll.current) return;
    const panel = document.getElementById("atm-transactions");
    if (!panel) return;
    lastAtmSectionScroll.current = true;
    panel.scrollIntoView?.({ behavior: "smooth", block: "start" });
  }, [activeSection, dashboard, canReadAtmPayments]);

  // Bring the selected payment and its independent fraud evidence into view;
  // polling replaces payment objects, but the selected payment ID stays stable.
  useEffect(() => {
    if (!atmSelectedPayment) return;
    document.getElementById("atm-payment-detail")?.scrollIntoView?.({ behavior: "smooth", block: "nearest" });
  }, [atmSelectedPayment?.paymentId]);

  // Poll only while the user is actively viewing ATM transactions.
  useEffect(() => {
    if (!user || !canReadAtmPayments || activeSection !== "atm-transactions") return;
    let active = true;
    let inFlight = false;
    async function poll() {
      if (!active || inFlight || document.hidden) return;
      inFlight = true;
      setAtmFeedLoading(true);
      try {
        const data = await getAtmPaymentHistory();
        if (!active) return;
        setAtmHistory(data);
        setAtmFeedError(null);
        setAtmSelectedPayment((previous) =>
          previous ? data.payments.find((payment) => payment.paymentId === previous.paymentId) ?? null : null);
      } catch (cause) {
        if (!active) return;
        setAtmHistory(null);
        setAtmFeedError(cause instanceof Error ? cause.message : "Live ATM history is unavailable.");
      } finally {
        inFlight = false;
        if (active) setAtmFeedLoading(false);
      }
    }
    void poll();
    const interval = window.setInterval(() => void poll(), 3000);
    const onVisible = () => { if (!document.hidden) void poll(); };
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      active = false;
      window.clearInterval(interval);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [user?.id, canReadAtmPayments, activeSection]);

  // Always read the durable audit source when an authorized user opens the
  // System Audit tab. A list captured during initial login may be stale after
  // another authenticated user has just been denied or approved.
  useEffect(() => {
    if (!user || !canReadAudit || activeSection !== "system-audit") return;
    let current = true;
    getSystemAuditEvents()
      .then((events) => { if (current) setSystemAuditEvents(events.content); })
      .catch(() => {
        // Keep existing records visible; avoid substituting fabricated events.
        if (current) setError("System audit could not be refreshed.");
      });
    return () => { current = false; };
  }, [user?.id, canReadAudit, activeSection]);

  const atmVisiblePayments = atmHistory?.payments.filter((payment) =>
    payment.rrn.includes(atmRrnFilter.trim().toUpperCase())) ?? [];

  async function handleAtmPaymentDetails(payment: AtmPayment) {
    setAtmAccessError(null);
    if (atmSelectedPayment?.paymentId === payment.paymentId) {
      setAtmSelectedPayment(null);
      return;
    }
    setAtmAccessPendingId(payment.paymentId);
    setAtmSelectedPayment(null);
    try {
      // Never reveal the detail panel when the trusted audit write fails.
      await recordAtmPaymentDetailAccess(payment.paymentId, payment.rrn);
      setAtmSelectedPayment(payment);
      if (canReadAudit) {
        // Audit persistence succeeded already; a read-only refresh must not
        // misrepresent the actual access event as an audit-write failure.
        try {
          const events = await getSystemAuditEvents();
          setSystemAuditEvents(events.content);
        } catch {
          // Keep the detail visible; an explicit System Audit refresh can retry.
        }
      }
    } catch (cause) {
      setAtmAccessError(cause instanceof Error ? cause.message : "ATM payment detail access could not be audited.");
    } finally {
      setAtmAccessPendingId(null);
    }
  }

  async function handleSignOut() {
    try {
      await signOut();
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not sign out.");
    }
  }

  useEffect(() => {
    let active = true;
    getSession()
      .then(async (session) => {
        if (!active) return;
        setUser(session);
        const data = await getDashboard();
        const auditRequest = session.roles.some((role) => [
          "SSO_Admin", "SSO_RiskManager", "SSO_Auditor",
        ].includes(role))
          ? getSystemAuditEvents()
          : Promise.resolve({ content: [] as SystemAuditEvent[] });
        const proposalAccess = session.roles.some((role) => [
          "SSO_Admin", "SSO_RiskManager",
        ].includes(role));
        const [proposalPage, configs, auditPage] = await Promise.all([
          proposalAccess ? getProposals() : Promise.resolve({ content: [] as RuleChangeProposal[] }),
          proposalAccess ? getRuleConfigs() : Promise.resolve({}),
          auditRequest,
        ]);
        if (!active) return;
        setDashboard(data);
        setProposals(proposalPage.content);
        setRuleConfigs(configs);
        setSystemAuditEvents(auditPage.content);

        const ruleConfigEntries = Object.values(configs) as Array<{
          ruleName: string;
          weight: number;
          enabled: boolean;
          parameters: Record<string, string>;
        }>;
        const firstRuleConfig = ruleConfigEntries
          .filter((config) => isAtmRule(config.ruleName))
          .sort((a, b) => a.ruleName.localeCompare(b.ruleName))[0];

        if (firstRuleConfig) {
          setSelectedRule(firstRuleConfig.ruleName);
          setWeight(firstRuleConfig.weight);
          setEnabled(firstRuleConfig.enabled);
          setParametersText(JSON.stringify(firstRuleConfig.parameters, null, 2));
        }
      })
      .catch((cause: unknown) => {
        if (active && !(cause instanceof ApiError && cause.status === 401)
          && cause instanceof Error) {
          setError(cause.message);
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  function changeRuleScope(scope: RuleScope) {
    setRuleScope(scope);
    const first = Object.values(ruleConfigs)
      .filter((config) => (scope === "atm") === isAtmRule(config.ruleName))
      .sort((a, b) => a.ruleName.localeCompare(b.ruleName))[0];
    handleRuleSelection(first?.ruleName ?? "");
  }

  function handleRuleSelection(ruleName: string) {
    setSelectedRule(ruleName);
    if (!ruleName) return;
    const config = ruleConfigs[ruleName];
    if (!config) return;
    setWeight(config.weight);
    setEnabled(config.enabled);
    setParametersText(JSON.stringify(config.parameters, null, 2));
  }

  async function loadEvaluations(filter: EvaluationFilter, page: number) {
    const requestId = ++evaluationRequestId.current;
    detailRequestId.current += 1;
    setEvaluationFilter(filter);
    setEvaluationPage(null);
    setSelectedEvaluation(null);
    setDetailLoadingId(null);
    setEvaluationLoading(true);
    setError(null);
    try {
      const result = await getEvaluations(page, filter === "all" || filter === "recent" ? undefined : filter);
      if (requestId === evaluationRequestId.current) setEvaluationPage(result);
    } catch (cause) {
      if (requestId === evaluationRequestId.current) {
        setError(cause instanceof Error ? cause.message : "Could not load transaction evaluations.");
      }
    } finally {
      if (requestId === evaluationRequestId.current) setEvaluationLoading(false);
    }
  }

  // The core categorized-fraud audit and ATM payment lifecycle are deliberately distinct.
  // Refresh only reads the existing authenticated core evaluation endpoints.
  async function refreshEvaluationResults() {
    const requestId = ++evaluationRequestId.current;
    detailRequestId.current += 1;
    setRefreshingResults(true);
    setError(null);
    try {
      const [metrics, page] = await Promise.all([getDashboard(), getEvaluations(0)]);
      if (requestId !== evaluationRequestId.current) return;
      setDashboard(metrics);
      setEvaluationFilter("all");
      setEvaluationPage(page);
      setSelectedEvaluation(null);
      setDetailLoadingId(null);
    } catch (cause) {
      if (requestId === evaluationRequestId.current)
        setError(cause instanceof Error ? cause.message : "Could not refresh core fraud evaluations.");
    } finally {
      if (requestId === evaluationRequestId.current) setRefreshingResults(false);
    }
  }

  async function findEvaluationById(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const evaluationId = lookupEvaluationId.trim();
    if (!/^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/.test(evaluationId)) {
      setLookupResult(null);
      setError("Enter a valid core fraud evaluation UUID from the smoke script.");
      return;
    }
    setLookupResult(null);
    setLookupLoading(true);
    setError(null);
    try {
      const result = await getEvaluation(evaluationId);
      setLookupResult(result);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Evaluation could not be found.");
    } finally {
      setLookupLoading(false);
    }
  }

  async function handleEvaluationDetails(event: EvaluationAuditEvent) {
    if (selectedEvaluation?.evaluationId === event.evaluationId) {
      detailRequestId.current += 1;
      setSelectedEvaluation(null);
      return;
    }
    const requestId = ++detailRequestId.current;
    setDetailLoadingId(event.evaluationId);
    setError(null);
    try {
      const details = await getEvaluation(event.evaluationId);
      if (requestId === detailRequestId.current) setSelectedEvaluation(details);
    } catch (cause) {
      if (requestId === detailRequestId.current) {
        setError(cause instanceof Error ? cause.message : "Could not load transaction details.");
      }
    } finally {
      if (requestId === detailRequestId.current) setDetailLoadingId(null);
    }
  }

  async function handleProposalSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedRule) return;
    let parameters: Record<string, string>;
    let parsed: unknown;
    try {
      parsed = JSON.parse(parametersText);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Parameters must be valid JSON.");
      return;
    }
    if (parsed === null || typeof parsed !== "object" || Array.isArray(parsed)) {
      setError("Parameters must be a JSON object with string values.");
      return;
    }
    parameters = {};
    for (const [key, value] of Object.entries(parsed)) {
      if (typeof value !== "string") {
        setError("Parameters must be a JSON object with string values.");
        return;
      }
      parameters[key] = value;
    }
    setSubmittingProposal(true);
    setError(null);
    try {
      const proposal = await submitRuleProposal(selectedRule, { weight, enabled, parameters });
      setProposals((current) => [proposal, ...current]);
      // Refresh the append-only audit view without reloading the page.
      if (canReadAudit) {
        try {
          const auditPage = await getSystemAuditEvents();
          setSystemAuditEvents(auditPage.content);
        } catch (refreshError) {
          setError(refreshError instanceof Error ? refreshError.message : "Proposal saved, but the audit log could not be refreshed.");
        }
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not submit the rule proposal.");
    } finally {
      setSubmittingProposal(false);
    }
  }

  async function handleProposalDecision(proposalId: string, action: "approve" | "reject") {
    try {
      const updated = action === "approve"
        ? await approveProposal(proposalId)
        : await rejectProposal(proposalId);
      setProposals((current) => current.map((proposal) =>
        proposal.proposalId === proposalId ? updated : proposal));
      setError(null);
      // Approval may activate a new configuration; both views must reflect it.
      const refreshes = await Promise.allSettled([
        getProposals(),
        getRuleConfigs(),
        ...(canReadAudit ? [getSystemAuditEvents()] : []),
      ]);
      if (refreshes[0].status === "fulfilled") setProposals(refreshes[0].value.content);
      if (refreshes[1].status === "fulfilled") setRuleConfigs(refreshes[1].value);
      if (canReadAudit && refreshes[2]?.status === "fulfilled") {
        setSystemAuditEvents(refreshes[2].value.content);
      }
      if (refreshes.some((result) => result.status === "rejected")) {
        setError("Decision saved, but some views could not be refreshed. Reload to see the latest state.");
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : `Could not ${action} the proposal.`);
    }
  }

  if (loading) {
    return (
      <main className="screen-state" aria-live="polite">
        <div className="loader" />
        <p>Connecting to Fraud Operations…</p>
      </main>
    );
  }

  if (!user) {
    return (
      <main className="login-screen">
        <div className="login-card">
          <div className="brand-mark">F</div>
          <p className="eyebrow">CAPITEC · FRAUD OPERATIONS</p>
          <h1>Stronger decisions.<br />Safer transactions.</h1>
          <p className="login-copy">
            Sign in with your organisation account to view fraud activity and rule
            performance.
          </p>
          {error && <p className="error-banner" role="alert">{error}</p>}
          <a className="button button-primary login-button" href="/auth/login">
            Continue with SSO <span aria-hidden="true">→</span>
          </a>
          <p className="login-footnote">Access is governed by your assigned SSO role.</p>
        </div>
        <div className="login-ornament" aria-hidden="true"><span /><span /><span /></div>
      </main>
    );
  }

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <a className="brand" href="/" aria-label="Fraud Operations home">
          <span className="brand-mark">F</span>
          <span className="brand-name">fraud<span>ops</span></span>
        </a>
        <p className="nav-label">WORKSPACE</p>
        <nav className="main-nav" aria-label="Main navigation">
          <a className={`nav-item ${activeSection === "overview" ? "active active-overview" : ""}`} href="#overview" aria-current={activeSection === "overview" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">◫</span> Overview</a>
          <a className={`nav-item ${activeSection === "rules" ? "active active-rules" : ""}`} href="#rules" aria-current={activeSection === "rules" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">⌘</span> ATM fraud controls</a>
          <a className={`nav-item ${activeSection === "general-rules" ? "active active-rules" : ""}`} href="#general-rules" aria-current={activeSection === "general-rules" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">≡</span> General fraud rules</a>
          <a className={`nav-item ${activeSection === "proposals" ? "active active-proposals" : ""}`} href="#proposals" aria-current={activeSection === "proposals" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">⇄</span> Rule approvals</a>
          {canReadAudit && <a className={`nav-item ${activeSection === "system-audit" ? "active active-system-audit" : ""}`} href="#system-audit" aria-current={activeSection === "system-audit" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">▣</span> System audit</a>}
          <a className={`nav-item ${activeSection === "evaluations" ? "active active-evaluations" : ""}`} href="#evaluations" aria-current={activeSection === "evaluations" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">▤</span> Evaluations</a>
          {canReadAtmPayments && <a className={`nav-item ${activeSection === "atm-transactions" ? "active active-evaluations" : ""}`} href="#atm-transactions" onClick={() => {
            document.getElementById("atm-transactions")?.scrollIntoView?.({ behavior: "smooth", block: "start" });
          }} aria-current={activeSection === "atm-transactions" ? "location" : undefined}><span className="nav-icon" aria-hidden="true">▣</span> ATM transactions (live)</a>}
        </nav>
        <div className="sidebar-bottom">
          <div className="environment-tag"><span className="status-dot" /> LOCAL ENVIRONMENT</div>
          <div className="sidebar-help">
            <span className="help-icon">?</span>
            <span><strong>Need a hand?</strong><small>Contact your risk team</small></span>
          </div>
        </div>
      </aside>

      <main className="main-content">
        <header className="topbar">
          <div className="breadcrumbs"><span>Workspace</span><span className="crumb-slash">/</span><strong>Overview</strong></div>
          <div className="user-menu">
            <span className="environment-pill"><span className="status-dot" /> Operational</span>
            <div className="user-avatar" aria-hidden="true">{initials(user.name)}</div>
            <div className="user-details"><strong>{user.name}</strong><span>{user.roles.join(" · ")}</span></div>
            <button className="sign-out" onClick={() => void handleSignOut()} aria-label="Sign out">↗</button>
          </div>
        </header>

        <section className="page-content" id="overview">
          <div className="page-heading">
            <div>
              <p className="eyebrow">FRAUD INTELLIGENCE</p>
              <h1>Good day, {user.name.split(" ")[0]}</h1>
              <p className="subtitle">Here’s what’s happening across your fraud operations today.</p>
            </div>
            <a className="button button-primary" href="#rules"><span aria-hidden="true">⌕</span> View active rules</a>
          </div>

          {error && <div className="error-banner" role="alert">{error}</div>}
          {!dashboard && !error && <div className="loading-panel">Loading operational metrics…</div>}
          {dashboard && (
            <>
              <div className="section-title-row">
                <div><h2>At a glance</h2><p>Live totals from the fraud decision engine</p></div>
                <span className="updated-label"><span className="status-dot" /> Data available</span>
              </div>
              <section className="metric-grid" aria-label="Fraud metrics">
                <MetricCard label="Total evaluations" value={formatNumber(dashboard.evaluations.totalEvaluations)} detail="All recorded decisions" action="View transactions" href="#evaluations" onClick={() => void loadEvaluations("all", 0)} icon="↗" tone="blue" />
                <MetricCard label="Active fraud rules" value={formatNumber(dashboard.rules.activeRules)} detail={`${dashboard.rules.totalRules} rules configured`} action="View rules" href="#rules" icon="⌘" tone="violet" />
                <MetricCard label="Flagged transactions" value={formatNumber(dashboard.evaluations.flagged)} detail="Requiring attention" action="Review flagged" href="#evaluations" onClick={() => void loadEvaluations("FLAGGED", 0)} icon="⚑" tone="amber" />
                <MetricCard label="Blocked transactions" value={formatNumber(dashboard.evaluations.blocked)} detail={`Avg. risk score ${dashboard.evaluations.averageRiskScore.toFixed(1)}`} action="Review blocked" href="#evaluations" onClick={() => void loadEvaluations("BLOCKED", 0)} icon="◈" tone="red" />
              </section>

              <section className="dashboard-grid">
                <article className="panel category-panel">
                  <div className="panel-heading">
                    <div><h2>Rules by category</h2><p>Active coverage across fraud domains</p></div>
                    <span className="panel-icon violet-icon">⌘</span>
                  </div>
                  <div className="category-list">
                    {Object.entries(dashboard.rules.activeRulesByCategory)
                      .filter(([, count]) => count > 0)
                      .sort((a, b) => b[1] - a[1])
                      .map(([category, count]) => (
                        <div className="category-row" key={category}>
                          <div className="category-label"><span>{category}</span><strong>{count}</strong></div>
                          <div className="progress-track"><span style={{ width: `${Math.max(8, (count / Math.max(dashboard.rules.activeRules, 1)) * 100)}%` }} /></div>
                        </div>
                      ))}
                    {dashboard.rules.activeRules === 0 && <p className="empty-state">No active rules are configured.</p>}
                  </div>
                </article>

                <article className="panel decision-panel">
                  <div className="panel-heading">
                    <div><h2>Decision outcomes</h2><p>Evaluation distribution</p></div>
                    <span className="panel-icon blue-icon">◉</span>
                  </div>
                  <div className="decision-list">
                    <DecisionRow label="Approved" count={dashboard.evaluations.approved} total={dashboard.evaluations.totalEvaluations} tone="green" />
                    <DecisionRow label="Flagged" count={dashboard.evaluations.flagged} total={dashboard.evaluations.totalEvaluations} tone="amber" />
                    <DecisionRow label="Blocked" count={dashboard.evaluations.blocked} total={dashboard.evaluations.totalEvaluations} tone="red" />
                  </div>
                  <div className="decision-foot"><span>Average risk score</span><strong>{dashboard.evaluations.averageRiskScore.toFixed(1)} <small>/ 100</small></strong></div>
                </article>
              </section>

              <section className="panel audit-panel" id="evaluations">
                <div className="panel-heading rules-heading">
                  <div>
                    <h2>Evaluation audit log</h2>
                    <p>{evaluationFilter === "recent" ? "Recent append-only fraud decisions" : {
                      all: "All recorded decisions",
                      FLAGGED: "Flagged transactions requiring attention",
                      BLOCKED: "Blocked transactions",
                    }[evaluationFilter]}</p>
                  </div>
                  <button className="text-action" type="button" onClick={() => void refreshEvaluationResults()} disabled={refreshingResults}>
                    {refreshingResults ? "Refreshing…" : "Refresh core results"}
                  </button>
                  {evaluationFilter === "recent"
                    ? <button className="text-action" type="button" onClick={() => void loadEvaluations("all", 0)}>View all transactions</button>
                    : <button className="text-action" type="button" onClick={() => {
                      setEvaluationFilter("recent");
                      evaluationRequestId.current += 1;
                      setEvaluationPage(null);
                      setEvaluationLoading(false);
                      detailRequestId.current += 1;
                      setDetailLoadingId(null);
                      setSelectedEvaluation(null);
                    }}>Show recent</button>}
                  <span className="audit-readonly">READ ONLY</span>
                </div>
                <p className="audit-disclaimer">Core categorized fraud evaluations (MCC/weighted scoring) are separate from the <a href="#atm-transactions">synthetic ATM payment history</a>. ATM ISO transactions are not stored in this evaluation list.</p>
                <form className="evaluation-lookup" onSubmit={(event) => void findEvaluationById(event)}>
                  <label htmlFor="evaluation-lookup-id">Find a core synthetic evaluation by ID</label>
                  <input id="evaluation-lookup-id" value={lookupEvaluationId}
                    onChange={(event) => { setLookupEvaluationId(event.target.value); setLookupResult(null); }}
                    placeholder="ASSESSOR_EVALUATION_ID from core smoke" />
                  <button className="button button-primary" type="submit"
                    disabled={lookupLoading || !lookupEvaluationId.trim()}>{lookupLoading ? "Finding…" : "Find evaluation"}</button>
                </form>
                {lookupResult && <div className="evaluation-lookup-result" role="region" aria-label="Found core fraud evaluation">
                  <strong>Persisted core fraud evaluation found</strong>
                  <p>Transaction: {lookupResult.transactionId}</p>
                  <p>Evaluation ID: {lookupResult.evaluationId}</p>
                  <p>Customer: {lookupResult.customerId}</p>
                  <p>Decision: {lookupResult.decision} · Risk score: {lookupResult.riskScore}</p>
                  <strong>Rule breakdown</strong>
                  {lookupResult.ruleResults.length > 0
                    ? <ul>{lookupResult.ruleResults.map((rule) =>
                        <li key={rule.ruleName}>{rule.ruleName}: {rule.triggered ? "Triggered" : "Not triggered"} ({rule.score} points){rule.reason ? ` — ${rule.reason}` : ""}</li>
                      )}</ul>
                    : <p>No rule results were recorded for this evaluation.</p>}
                </div>}
                <div className="table-wrap">
                  <table>
                    <thead><tr><th>Time</th><th>Transaction</th><th>Customer</th><th>Decision</th><th>Risk score</th><th>Details</th></tr></thead>
                    <tbody>
                      {evaluationLoading && <tr><td colSpan={6} className="empty-table">Loading transaction evaluations…</td></tr>}
                      {!evaluationLoading && evaluationRows.map((event) => (
                        <Fragment key={event.evaluationId}>
                          <tr>
                            <td>{new Date(event.evaluatedAt).toLocaleString()}</td>
                            <td><span className="rule-name">{event.transactionId}</span></td>
                            <td>{event.customerId}</td>
                            <td><span className={`decision-badge ${event.decision.toLowerCase()}`}>{event.decision}</span></td>
                            <td>{event.riskScore}</td>
                            <td><button className="text-action" type="button" aria-expanded={selectedEvaluation?.evaluationId === event.evaluationId}
                              onClick={() => void handleEvaluationDetails(event)}>
                              {detailLoadingId === event.evaluationId ? "Loading…" : selectedEvaluation?.evaluationId === event.evaluationId ? "Hide details" : "View details"}
                            </button></td>
                          </tr>
                          {selectedEvaluation?.evaluationId === event.evaluationId && (
                            <tr key={`${event.evaluationId}-details`}>
                              <td colSpan={6}>
                                <div className="evaluation-details">
                                  <strong>Rule breakdown</strong>
                                  {selectedEvaluation.ruleResults.length > 0
                                    ? <ul>{selectedEvaluation.ruleResults.map((rule) => (
                                      <li key={rule.ruleName}><span>{rule.ruleName}</span><span>{rule.triggered ? "Triggered" : "Not triggered"} · {rule.score} points</span><small>{rule.reason ?? "No explanation provided."}</small></li>
                                    ))}</ul>
                                    : <p>No rule results were recorded for this evaluation.</p>}
                                </div>
                              </td>
                            </tr>
                          )}
                        </Fragment>
                      ))}
                      {!evaluationLoading && evaluationRows.length === 0 && (
                        <tr><td colSpan={6} className="empty-table">No evaluation audit events have been recorded.</td></tr>
                      )}
                    </tbody>
                  </table>
                </div>
                {evaluationPage && (
                  <div className="table-footer">
                    <span>Showing {evaluationPage.totalElements === 0 ? 0 : evaluationPage.number * evaluationPage.size + 1}–{Math.min((evaluationPage.number + 1) * evaluationPage.size, evaluationPage.totalElements)} of {formatNumber(evaluationPage.totalElements)} transactions</span>
                    <span>
                      <button className="text-action" type="button" disabled={evaluationPage.number === 0 || evaluationLoading}
                        onClick={() => void loadEvaluations(evaluationFilter, evaluationPage.number - 1)}>Previous</button>
                      <button className="text-action" type="button" disabled={evaluationPage.number + 1 >= evaluationPage.totalPages || evaluationLoading}
                        onClick={() => void loadEvaluations(evaluationFilter, evaluationPage.number + 1)}>Next</button>
                    </span>
                  </div>
                )}
                <div className="audit-disclaimer">This view records evaluation decisions. Rule and access changes require a separate immutable change-audit workflow.</div>
              </section>

              {canReadAtmPayments && (
                <section className="panel audit-panel" id="atm-transactions" aria-label="Live ATM transaction history">
                  <div className="panel-heading rules-heading">
                    <div><h2>ATM Transactions — Live</h2>
                      <p>Read-only persisted synthetic ATM payment lifecycle · refreshes every 3 seconds while open</p></div>
                    <span className="audit-readonly">READ ONLY</span>
                  </div>
                  <div className="atm-feed-toolbar">
                    <label htmlFor="atm-rrn-filter">Filter by RRN</label>
                    <input id="atm-rrn-filter" value={atmRrnFilter} maxLength={12}
                      placeholder="SYN000000001" onChange={(event) => setAtmRrnFilter(event.target.value)} />
                    <span className={`atm-feed-status ${atmFeedError ? "disconnected" : atmHistory ? "connected" : "loading"}`} role="status">{atmFeedLoading ? "Checking for new transactions…" :
                      atmFeedError ? "Feed disconnected" : atmHistory ? "Live feed connected" : "Open this section to load"}</span>
                  </div>
                  {atmFeedError && <p className="atm-policy-warning" role="alert">ATM history unavailable: {atmFeedError}. Existing payment rows have not been replaced with simulated UI data.</p>}
                  {atmAccessError && <p className="atm-policy-warning" role="alert">{atmAccessError} No payment details were opened.</p>}
                  <div className="table-wrap">
                    <table>
                      <thead><tr><th>Updated</th><th>RRN / STAN</th><th>Amount (ZAR)</th><th>Authorization</th><th>Issuer code</th><th>Dispense</th><th>Reversal</th><th>Details</th></tr></thead>
                      <tbody>
                        {atmVisiblePayments.map((payment) => (
                          <tr key={payment.paymentId} className={atmSelectedPayment?.paymentId === payment.paymentId ? "atm-row-selected" : undefined}>
                            <td>{new Date(payment.updatedAt).toLocaleString("en-ZA")}</td>
                            <td><span className="rule-name">{payment.rrn}</span><br />STAN {payment.stan}</td>
                            <td>{(payment.amountMinor / 100).toLocaleString("en-ZA", {minimumFractionDigits: 2, maximumFractionDigits: 2})}</td>
                            <td><span className={`decision-badge atm-status ${payment.authorizationStatus.toLowerCase()}`}>{payment.authorizationStatus}</span></td>
                            <td><span className={`atm-status ${payment.issuerResponseCode === "00" ? "approved" : "neutral"}`}>{payment.issuerResponseCode ?? "—"}</span></td>
                            <td><span className={`atm-status ${payment.dispenseStatus.toLowerCase()}`}>{payment.dispenseStatus}</span></td>
                            <td><span className={`atm-status ${payment.reversalStatus.toLowerCase()}`}>{payment.reversalStatus}</span></td>
                            <td><button type="button" className="text-action"
                              disabled={atmAccessPendingId !== null}
                              onClick={() => void handleAtmPaymentDetails(payment)}>
                              {atmAccessPendingId === payment.paymentId ? "Auditing…" :
                                atmSelectedPayment?.paymentId === payment.paymentId ? "Hide details" : "View details"}
                            </button></td>
                          </tr>
                        ))}
                        {!atmFeedError && atmHistory && atmVisiblePayments.length === 0 &&
                          <tr><td colSpan={8} className="empty-table">No matching persisted synthetic ATM transactions.</td></tr>}
                        {!atmHistory && !atmFeedError &&
                          <tr><td colSpan={8} className="empty-table">Open ATM transactions to load the live payment history.</td></tr>}
                      </tbody>
                    </table>
                  </div>
                  {atmSelectedPayment && <div className="evaluation-details atm-payment-detail" id="atm-payment-detail" role="region" aria-label="Selected ATM payment details">
                    <section aria-label="Payment lifecycle">
                      <h3>Payment lifecycle</h3>
                      <p>Payment ID: {atmSelectedPayment.paymentId}</p>
                      <p>Terminal: {atmSelectedPayment.terminalId} · RRN: {atmSelectedPayment.rrn} · STAN: {atmSelectedPayment.stan}</p>
                      <p>Authorization: <span className={`atm-status ${atmSelectedPayment.authorizationStatus.toLowerCase()}`}>{atmSelectedPayment.authorizationStatus}</span> · Issuer response: <span className={`atm-status ${atmSelectedPayment.issuerResponseCode === "00" ? "approved" : "neutral"}`}>{atmSelectedPayment.issuerResponseCode ?? "Not persisted"}</span></p>
                      <p>Dispense: <span className={`atm-status ${atmSelectedPayment.dispenseStatus.toLowerCase()}`}>{atmSelectedPayment.dispenseStatus}</span> · Reversal: <span className={`atm-status ${atmSelectedPayment.reversalStatus.toLowerCase()}`}>{atmSelectedPayment.reversalStatus}</span></p>
                      <p>Created: {new Date(atmSelectedPayment.createdAt).toLocaleString("en-ZA")} · Updated: {new Date(atmSelectedPayment.updatedAt).toLocaleString("en-ZA")}</p>
                    </section>
                    <section aria-label="Fraud evaluation">
                      <h3>Fraud evaluation (independent of issuer authorization)</h3>
                      {atmSelectedPayment.fraudEvaluation?.availability === "PERSISTED" ? <>
                        <p>Evidence: <span className="atm-status approved">PERSISTED</span> · Source: {atmSelectedPayment.fraudEvaluation.source}</p>
                        <p>Correlation ID: {atmSelectedPayment.fraudEvaluation.correlationId}</p>
                        <p>Evaluated: {atmSelectedPayment.fraudEvaluation.evaluatedAt
                          ? new Date(atmSelectedPayment.fraudEvaluation.evaluatedAt).toLocaleString("en-ZA") : "Unavailable"}</p>
                        <p>Policy: {atmSelectedPayment.fraudEvaluation.policyVersion} · Fraud decision: <span className={`atm-status ${(atmSelectedPayment.fraudEvaluation.finalDecision ?? "UNAVAILABLE").toLowerCase()}`}>{atmSelectedPayment.fraudEvaluation.finalDecision}</span></p>
                        <table aria-label="Actual ATM rule outcomes"><thead><tr><th>Evaluated rule</th><th>Outcome</th><th>What this result means</th></tr></thead>
                          <tbody>{atmSelectedPayment.fraudEvaluation.ruleResults?.map((rule) =>
                            <tr key={rule.ruleName}><td>{rule.ruleName}</td><td><span className={`atm-status ${rule.triggered ? "triggered" : "not-triggered"}`}>{rule.triggered ? "TRIGGERED" : "NOT TRIGGERED"}</span></td><td>{atmOutcomeExplanation(rule.ruleName, rule.triggered)}</td></tr>)}
                          </tbody></table>
                        {atmSelectedPayment.fraudEvaluation.ruleResults?.length === 0 &&
                          <p>No individual rule evaluations recorded; do not interpret this as no rules triggered.</p>}
                        {atmSelectedPayment.fraudEvaluation.finalDecision === "APPROVED" &&
                          atmSelectedPayment.fraudEvaluation.ruleResults?.length === 3 &&
                          atmSelectedPayment.fraudEvaluation.ruleResults.every((rule) => !rule.triggered) &&
                          <p>Evaluated — No rules triggered.</p>}
                      </> : <p role="status"><span className="atm-status unavailable">UNAVAILABLE</span> — no persisted ATM assessment evidence for this payment.</p>}
                    </section>
                  </div>}
                  <div className="audit-disclaimer">The payment DB stores authorization and lifecycle outcomes. A null issuer code does not mean ISO 05 or 91. Fraud evaluation evidence is stored separately and is shown only when actually persisted against this payment. This feed is not a cash-dispense or settlement record.</div>
                </section>
              )}

              <section className="panel rules-panel" id="rules">
                <div className="panel-heading rules-heading">
                  <div><h2>ATM fraud controls — effective policy</h2><p>ATM-V1: any triggered control blocks a synthetic ATM withdrawal. General fraud scoring weights do not change ATM decisions.</p></div>
                  <span className="permission-note">Configuration changes require independent approval</span>
                </div>
                {canPropose ? (
                  <>
                    {atmUnavailable && <p className="atm-policy-warning" role="alert">ATM screening UNAVAILABLE: at least one mandatory rule is missing or disabled. The ATM service fails closed.</p>}
                    <div className="table-wrap">
                      <table>
                        <thead><tr><th>Required ATM control</th><th>Enabled</th><th>Effective configuration</th><th>Updated (UTC)</th></tr></thead>
                        <tbody>
                          {ATM_RULES.map((name) => {
                            const config = ruleConfigs[name];
                            return (
                              <tr key={name}>
                                <td><strong>{atmRuleLabel(name)}</strong><small className="atm-rule-id">{name}</small></td>
                                <td>{config?.enabled ? "Enabled" : "Missing / disabled"}</td>
                                <td>{config ? atmParameterSummary(name, config.parameters) : "No configuration — fails closed"}</td>
                                <td>{config?.updatedAt ? new Date(config.updatedAt).toLocaleString("en-ZA", { timeZone: "UTC" }) : "—"}</td>
                              </tr>
                            );
                          })}
                        </tbody>
                      </table>
                    </div>
                    <p className="atm-policy-note">Values are read from the current backend configuration; not hard-coded defaults. Policy family ATM-V1 is not a version-pinned configuration snapshot.</p>
                  </>
                ) : <p className="atm-policy-note">Effective ATM configuration is available only to authorized risk managers and administrators.</p>}
              </section>

              <section className="panel rules-panel" id="general-rules">
                <div className="panel-heading rules-heading">
                  <div><h2>General fraud rules</h2><p>Core fraud-engine transaction rules and weighted scoring (distinct from ATM-V1 controls).</p></div>
                </div>
                <div className="table-wrap">
                  <table>
                    <thead><tr><th>Rule</th><th>Category</th><th>Description</th><th>Max score</th><th>Status</th></tr></thead>
                    <tbody>
                      {dashboard.activeRules.map((rule) => (
                        <tr key={rule.name}>
                          <td><span className="rule-name">{rule.name.replaceAll("_", " ")}</span></td>
                          <td><span className="category-chip">{rule.category}</span></td>
                          <td className="rule-description">{rule.name === "AMOUNT_THRESHOLD" ? "Flags transactions exceeding the currently configured amount threshold" : rule.description}</td>
                          <td><strong>{rule.maxScore}</strong></td>
                          <td><span className="active-badge"><span /> Active</span></td>
                        </tr>
                      ))}
                      {dashboard.activeRules.length === 0 && <tr><td colSpan={5} className="empty-table">No active fraud rules.</td></tr>}
                    </tbody>
                  </table>
                </div>
                <div className="table-footer"><span>Showing {dashboard.activeRules.length} active rules</span><a href="#rules">View rule metrics <span aria-hidden="true">→</span></a></div>
              </section>

              <section className="panel proposals-panel" id="proposals">
                <div className="panel-heading rules-heading">
                  <div><h2>ATM rule changes &amp; maker–checker</h2><p>Choose ATM controls or general rules. All changes require independent approval.</p></div>
                  <span className="audit-readonly">DUAL CONTROL</span>
                </div>
                {canPropose && (
                  <div className="atm-scope-switch" role="group" aria-label="Rule administration scope">
                    <button type="button" className={ruleScope === "atm" ? "active" : ""} aria-pressed={ruleScope === "atm"} onClick={() => changeRuleScope("atm")}>ATM controls</button>
                    <button type="button" className={ruleScope === "general" ? "active" : ""} aria-pressed={ruleScope === "general"} onClick={() => changeRuleScope("general")}>General fraud rules</button>
                  </div>
                )}
                {canPropose && ruleScope === "atm" && <p className="atm-policy-note">Mandatory ATM controls: amount threshold, restricted hours (SAST), blocked terminal countries. No merchant category or merchant rule is used for ATM-V1 screening.</p>}
                {canPropose && (
                  <form className="proposal-form" onSubmit={(event) => void handleProposalSubmit(event)}>
                    <label>Rule
                      <select value={selectedRule} onChange={(event) => handleRuleSelection(event.target.value)} required>
                        <option value="" disabled>Select a rule</option>
                        {eligibleConfigs.map((config) => <option key={config.ruleName} value={config.ruleName}>{ruleScope === "atm" ? atmRuleLabel(config.ruleName) : config.ruleName}</option>)}
                      </select>
                    </label>
                    <label>{ruleScope === "atm" ? "General scoring weight (unused by ATM-V1)" : "Weight"}
                      <input type="number" min="0" max="100" value={weight}
                        onChange={(event) => setWeight(Number(event.target.value))} required />
                    </label>
                    <label className="enabled-field">
                      <input type="checkbox" checked={enabled} onChange={(event) => setEnabled(event.target.checked)} /> Enabled
                    </label>
                    {ruleScope === "atm" && !enabled && <p className="atm-policy-warning" role="alert">Disabling a required ATM rule will make ATM screening UNAVAILABLE after approval, not bypass fraud checks.</p>}
                    <label className="parameters-field">{ruleScope === "atm" ? "ATM rule parameters (JSON)" : "Parameters (JSON)"}
                      <textarea value={parametersText} onChange={(event) => setParametersText(event.target.value)} rows={3} />
                    </label>
                    <button className="button button-primary" type="submit" disabled={submittingProposal || !selectedRule || !eligibleConfigs.length}>
                      {submittingProposal ? "Submitting…" : "Submit proposal"}
                    </button>
                  </form>
                )}
                <div className="table-wrap">
                  <table>
                    <thead><tr><th>Rule</th><th>Proposed by</th><th>Weight</th><th>Enabled</th><th>Status</th><th>Actions</th></tr></thead>
                    <tbody>
                      {visibleProposals.map((proposal) => {
                        const ownProposal = proposal.proposerId === user.id;
                        return (
                          <tr key={proposal.proposalId}>
                            <td><span className="rule-name">{proposal.ruleName}</span></td>
                            <td>{proposal.proposerId}</td>
                            <td>{proposal.weight}</td>
                            <td>{proposal.enabled ? "Yes" : "No"}</td>
                            <td><span className={`proposal-status ${proposal.status.toLowerCase()}`}>{proposal.status}</span></td>
                            <td className="proposal-actions">
                              {canApprove && proposal.status === "PENDING" && (
                                <>
                                  <button className="text-action" type="button" disabled={ownProposal}
                                    title={ownProposal ? "Another user must approve your proposal" : undefined}
                                    onClick={() => void handleProposalDecision(proposal.proposalId, "approve")}>Approve</button>
                                  <button className="text-action reject-action" type="button"
                                    onClick={() => void handleProposalDecision(proposal.proposalId, "reject")}>Reject</button>
                                  {ownProposal && <small className="self-approval-note">Independent approver required</small>}
                                </>
                              )}
                              {!canApprove && proposal.status === "PENDING" && <span className="muted-action">Awaiting review</span>}
                              {proposal.rejectionReason && <span>{proposal.rejectionReason}</span>}
                            </td>
                          </tr>
                        );
                      })}
                      {visibleProposals.length === 0 && <tr><td colSpan={6} className="empty-table">No {ruleScope === "atm" ? "ATM" : "general"} rule change proposals found.</td></tr>}
                    </tbody>
                  </table>
                </div>
              </section>

              {canReadAudit && (
                <section className="panel system-audit-panel" id="system-audit">
                  <div className="panel-heading rules-heading">
                    <div><h2>System audit log</h2><p>SSO activity, ATM payment-detail access, denied rule actions and governed changes</p></div>
                    <span className="audit-readonly">READ ONLY</span>
                  </div>
                  <div className="table-wrap">
                    <table>
                      <thead><tr><th>Time</th><th>Actor</th><th>Action</th><th>Target</th><th>Correlation ID</th><th>State change</th></tr></thead>
                      <tbody>
                        {systemAuditEvents.map((event) => (
                          <tr key={event.eventId}>
                            <td>{new Date(event.occurredAt).toLocaleString()}</td>
                            <td>{event.actorId}<small className="audit-roles">{event.actorRoles.join(", ")}</small></td>
                            <td><span className="rule-name">{event.actionType}</span></td>
                            <td>{event.targetResourceId}</td>
                            <td>{event.correlationId}</td>
                            <td><details><summary>View state</summary><pre>{JSON.stringify({ before: event.beforeState, after: event.afterState }, null, 2)}</pre></details></td>
                          </tr>
                        ))}
                        {systemAuditEvents.length === 0 && <tr><td colSpan={6} className="empty-table">No user activity or system changes have been recorded.</td></tr>}
                      </tbody>
                    </table>
                  </div>
                  <div className="audit-disclaimer">Events are append-only and cannot be changed or deleted.</div>
                </section>
              )}
              <footer className="page-footer">Fraud Operations <span>·</span> Access and actions are governed by your assigned SSO role.</footer>
            </>
          )}
        </section>
      </main>
    </div>
  );
}

function MetricCard({ label, value, detail, action, href, onClick, icon, tone }: {
  label: string;
  value: string;
  detail: string;
  action: string;
  href: string;
  onClick?: () => void;
  icon: string;
  tone: string;
}) {
  return (
    <a className={`metric-card metric-card-${tone}`} href={href} onClick={onClick} aria-label={`${label}: ${value}. ${action}`}>
      <div className={`metric-icon ${tone}`}>{icon}</div>
      <p className="metric-label">{label}</p>
      <p className="metric-value">{value}</p>
      <p className="metric-detail">{detail}</p>
      <span className="metric-link">{action} <span aria-hidden="true">→</span></span>
    </a>
  );
}

function DecisionRow({ label, count, total, tone }: { label: string; count: number; total: number; tone: string }) {
  const percentage = total > 0 ? Math.round((count / total) * 100) : 0;
  return (
    <div className="decision-row">
      <div className="decision-meta"><span><i className={`decision-dot ${tone}`} />{label}</span><strong>{formatNumber(count)} <small>{percentage}%</small></strong></div>
      <div className="progress-track"><span className={tone} style={{ width: `${percentage}%` }} /></div>
    </div>
  );
}
