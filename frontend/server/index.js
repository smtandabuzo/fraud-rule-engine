import {randomBytes, timingSafeEqual} from "node:crypto";
import {existsSync} from "node:fs";
import path from "node:path";
import {fileURLToPath} from "node:url";
import express from "express";
import session from "express-session";
import helmet from "helmet";
import {RedisStore} from "connect-redis";
import {createClient} from "redis";
import * as oidc from "openid-client";
import dotenv from "dotenv";
import {hasPermission} from "./authorization.js";
import {signActorAssertion} from "./actor-assertion.js";

function required(name) {
    const value = process.env[name];
    if (!value) throw new Error(`Missing required environment variable: ${name}`);
    return value;
}

export function createOidcDiscoveryOptions(issuer, isProduction, internalOrigin, fetchImpl = fetch) {
    let options = {};
    if (!isProduction && issuer.protocol === "http:" && ["localhost", "127.0.0.1", "[::1]"].includes(issuer.hostname)) {
        options = {execute: [oidc.allowInsecureRequests]};
    } else if (issuer.protocol !== "https:") {
        throw new Error("OIDC_ISSUER must use HTTPS except for localhost during development.");
    }

    if (!internalOrigin) return options;

    if (internalOrigin.username || internalOrigin.password || internalOrigin.pathname !== "/"
        || internalOrigin.search || internalOrigin.hash) {
        throw new Error("OIDC_INTERNAL_ORIGIN must be an origin without credentials, path, query, or fragment.");
    }

    return {
        ...options,
        [oidc.customFetch]: (input, init) => {
            const requestUrl = new URL(input instanceof Request ? input.url : input);
            if (requestUrl.origin !== issuer.origin) return fetchImpl(input, init);
            requestUrl.protocol = internalOrigin.protocol;
            requestUrl.host = internalOrigin.host;
            return fetchImpl(requestUrl, init);
        },
    };
}

export function createApp({
                              settings,
                              oidcClient,
                              sessionMiddleware,
                              fetchImpl = fetch,
                              staticDirectory,
                              isProduction = process.env.NODE_ENV === "production",
                          }) {
    const app = express();
    app.disable("x-powered-by");
    app.set("trust proxy", isProduction ? 1 : false);
    // Logout is submitted as a same-origin POST, then redirected to the OIDC provider.
    // Browsers enforce form-action across redirects, so allow only the configured issuer.
    app.use(helmet({
        contentSecurityPolicy: {
            directives: {
                formAction: ["'self'", settings.issuer.origin],
            },
        },
    }));
    app.use(express.json({limit: "64kb"}));
    app.use(express.urlencoded({extended: false, limit: "8kb"}));
    app.use(sessionMiddleware);

    function publicUser(user) {
        return {
            id: user.sub,
            name: user.name,
            email: user.email,
            roles: user.roles,
        };
    }

    function signedIn(req, res, next) {
        if (!req.session.user) {
            res.status(401).json({error: "UNAUTHENTICATED", message: "Sign in is required."});
            return;
        }
        next();
    }

    function requirePermission(permission) {
        return (req, res, next) => {
            if (!hasPermission(req.session.user, permission)) {
                res.status(403).json({error: "FORBIDDEN", message: "Your SSO role does not permit this action."});
                return;
            }
            next();
        };
    }

    // Denied administrative actions are security events, not RULE_PROPOSED or
    // RULE_APPROVED business transitions. Fail closed if durable audit fails.
    function requireAuditedRulePermission(permission, target) {
        return async (req, res, next) => {
            if (hasPermission(req.session.user, permission)) return next();
            try {
                await recordUserActivity(req.session.user, "RULE_ACTION_DENIED", target);
            } catch {
                res.status(503).json({error: "AUDIT_UNAVAILABLE",
                    message: "The security denial could not be recorded."});
                return;
            }
            res.status(403).json({error: "FORBIDDEN",
                message: "Your SSO role does not permit this action."});
        };
    }

    function validCsrfToken(req) {
        const expected = req.session.csrfToken;
        const supplied = req.get("X-CSRF-Token") ?? req.body?.csrf_token;
        if (typeof expected !== "string" || typeof supplied !== "string") return false;
        const expectedBuffer = Buffer.from(expected);
        const suppliedBuffer = Buffer.from(supplied);
        return expectedBuffer.length === suppliedBuffer.length
            && timingSafeEqual(expectedBuffer, suppliedBuffer);
    }

    function csrfProtected(req, res, next) {
        if (["GET", "HEAD", "OPTIONS"].includes(req.method) || validCsrfToken(req)) {
            next();
            return;
        }
        res.status(403).json({error: "CSRF_REJECTED", message: "A valid CSRF token is required."});
    }

    async function callFraudApi(pathname, {method = "GET", body, query, actor} = {}) {
        const target = new URL(pathname.replace(/^\//, ""), settings.apiBaseUrl);
        if (query) target.search = query.toString();
        const response = await fetchImpl(target, {
            method,
            headers: {
                Accept: "application/json",
                "X-API-Key": settings.apiKey,
                ...(actor ? signActorAssertion({
                    secret: settings.actorAssertionSecret,
                    clientName: "risk-management",
                    actor, method, path: target.pathname,
                }) : {}),
                ...(body === undefined ? {} : {"Content-Type": "application/json"}),
            },
            ...(body === undefined ? {} : {body: JSON.stringify(body)}),
            signal: AbortSignal.timeout(15_000),
        });
        const text = await response.text();
        let payload;
        if (text) {
            try {
                payload = JSON.parse(text);
            } catch {
                payload = {message: "The fraud service returned an invalid response."};
            }
        }
        return {status: response.status, payload};
    }

    async function sendFraudApi(req, res, pathname, options) {
        const {status, payload} = await callFraudApi(pathname, options);
        // The Java service rejects proposer self-approval with HTTP 403.
        // Record that security denial in a separate append-only transaction:
        // the rejected business transition itself must not emit RULE_APPROVED.
        const forbiddenDecision = /^\/api\/v1\/proposals\/[0-9a-f-]{36}\/(approve|reject)$/.exec(pathname);
        if (status === 403 && forbiddenDecision && options?.actor) {
            try {
                await recordUserActivity(req.session.user, "RULE_ACTION_DENIED",
                    forbiddenDecision[1] === "approve" ? "RULE_PROPOSAL_APPROVE" : "RULE_PROPOSAL_REJECT");
            } catch {
                res.status(503).json({error: "AUDIT_UNAVAILABLE",
                    message: "The rejected administrative action could not be audited."});
                return;
            }
        }
        res.status(status).json(payload ?? {});
    }

    async function recordUserActivity(user, actionType, targetResourceId) {
        const {status} = await callFraudApi("/api/v1/audit-events/activity", {
            method: "POST",
            body: targetResourceId === undefined ? {actionType} : {actionType, targetResourceId},
            actor: {id: user.sub, roles: user.roles},
        });
        if (status < 200 || status >= 300) {
            throw new Error(`Could not record SSO activity (${status}).`);
        }
    }

    app.get("/healthz", (_req, res) => res.json({status: "UP"}));

    app.get("/auth/login", async (req, res) => {
        const state = oidc.randomState();
        const nonce = oidc.randomNonce();
        const codeVerifier = oidc.randomPKCECodeVerifier();
        const codeChallenge = await oidc.calculatePKCECodeChallenge(codeVerifier);
        req.session.oidc = {state, nonce, codeVerifier};
        const target = oidc.buildAuthorizationUrl(oidcClient, {
            client_id: settings.clientId,
            redirect_uri: settings.redirectUri,
            response_type: "code",
            scope: "openid profile email",
            state,
            nonce,
            code_challenge: codeChallenge,
            code_challenge_method: "S256",
        });
        res.redirect(target.href);
    });

    app.get("/auth/callback", async (req, res) => {
        const flow = req.session.oidc;
        if (!flow) {
            res.status(400).send("The sign-in session expired. Start sign-in again.");
            return;
        }
        // Reject invalid callback parameters before contacting the token endpoint.
        // A state mismatch is a client-side authentication failure, not an upstream outage.
        if (typeof req.query.state !== "string" || req.query.state !== flow.state
            || typeof req.query.code !== "string" || !req.query.code) {
            res.status(400).json({
                error: "INVALID_OIDC_CALLBACK",
                message: "The sign-in response could not be verified. Start sign-in again.",
            });
            return;
        }
        const callbackUrl = new URL(req.originalUrl, settings.publicOrigin);
        const tokens = await oidc.authorizationCodeGrant(oidcClient, callbackUrl, {
            pkceCodeVerifier: flow.codeVerifier,
            expectedState: flow.state,
            expectedNonce: flow.nonce,
        });
        const claims = tokens.claims();
        if (!claims?.sub) {
            res.status(401).send("The identity provider did not return a valid user identity.");
            return;
        }
        const roles = claims.realm_access?.roles ?? [];
        const user = {
            sub: claims.sub,
            name: claims.name ?? claims.preferred_username ?? claims.sub,
            email: claims.email ?? "",
            roles: [...new Set(roles.filter((role) => [
                "SSO_Admin", "SSO_RiskManager", "SSO_Auditor", "SSO_Editor", "User",
            ].includes(role)))],
            idToken: tokens.id_token,
        };
        await recordUserActivity(user, "USER_SIGNED_IN");
        await new Promise((resolve, reject) => {
            req.session.regenerate((error) => error ? reject(error) : resolve());
        });
        req.session.user = user;
        await new Promise((resolve, reject) => {
            req.session.save((error) => error ? reject(error) : resolve());
        });
        res.redirect(new URL("/", settings.publicOrigin).href);
    });

    app.post("/auth/logout", signedIn, csrfProtected, async (req, res) => {
        const metadata = oidcClient.serverMetadata();
        if (!metadata.end_session_endpoint) {
            res.status(503).json({
                error: "LOGOUT_UNAVAILABLE",
                message: "The identity provider does not support sign-out."
            });
            return;
        }
        const state = randomBytes(32).toString("base64url");
        req.session.logoutState = state;
        // Persist the correlation value before the browser leaves for Keycloak.
        // Without this, a fast redirect can reach the callback before Redis is updated.
        await new Promise((resolve, reject) => {
            req.session.save((error) => error ? reject(error) : resolve());
        });
        const target = new URL(metadata.end_session_endpoint);
        target.searchParams.set("id_token_hint", req.session.user.idToken);
        target.searchParams.set("client_id", settings.clientId);
        target.searchParams.set("post_logout_redirect_uri", settings.logoutRedirectUri);
        target.searchParams.set("state", state);
        res.redirect(303, target.href);
    });

    app.get("/auth/logout/callback", async (req, res) => {
        if (!req.session.logoutState || req.query.state !== req.session.logoutState) {
            res.status(400).send("The sign-out response could not be verified.");
            return;
        }
        let auditFailure;
        try {
            await recordUserActivity(req.session.user, "USER_SIGNED_OUT");
        } catch (error) {
            auditFailure = error;
            console.error("Could not record SSO sign-out activity", {
                actorId: req.session.user.sub,
                error: error instanceof Error ? error.message : "unknown error",
            });
        }
        await new Promise((resolve, reject) => {
            req.session.destroy((error) => error ? reject(error) : resolve());
        });
        res.clearCookie("fraudops.sid", {httpOnly: true, sameSite: "lax", secure: isProduction});
        if (auditFailure) {
            res.status(503).send("You have been signed out, but the activity audit could not be recorded.");
            return;
        }
        res.redirect(new URL("/", settings.publicOrigin).href);
    });

    app.use("/bff", signedIn, csrfProtected);

    app.get("/bff/session", (req, res) => res.json(publicUser(req.session.user)));
    app.get("/bff/csrf", (req, res) => {
        req.session.csrfToken ??= randomBytes(32).toString("base64url");
        req.session.save((error) => {
            if (error) {
                res.status(500).json({error: "SESSION_ERROR", message: "Could not establish a secure session."});
                return;
            }
            res.json({token: req.session.csrfToken});
        });
    });

    app.get("/bff/dashboard", requirePermission("evaluation:read"), async (_req, res) => {
        const [evaluationResponse, ruleStatsResponse, rulesResponse, auditResponse] = await Promise.all([
            callFraudApi("/api/v1/evaluations/stats"),
            callFraudApi("/api/v1/rules/stats"),
            callFraudApi("/api/v1/rules"),
            callFraudApi("/api/v1/evaluations", {
                query: new URLSearchParams({page: "0", size: "8", sort: "evaluatedAt,desc"}),
            }),
        ]);
        const failed = [evaluationResponse, ruleStatsResponse, rulesResponse, auditResponse]
            .find((result) => result.status < 200 || result.status >= 300);
        if (failed) {
            res.status(failed.status).json(failed.payload ?? {message: "Could not load fraud dashboard data."});
            return;
        }
        res.json({
            evaluations: evaluationResponse.payload,
            rules: ruleStatsResponse.payload,
            activeRules: rulesResponse.payload,
            recentEvaluations: auditResponse.payload.content,
        });
    });


    // Separate payment-lifecycle read-model boundary: BFF session and role
    // required; never return payment DB credentials or internal service token.
    // Opening detail is a deliberate access event, not merely reading a feed
    // row. Verify payment identity against the private authoritative read API;
    // the browser cannot invent a UUID and cause a false audit trail.
    app.post("/bff/atm/payments/:paymentId/access", requirePermission("payment:read"), async (req, res) => {
        const paymentId = req.params.paymentId;
        const rrn = req.body?.rrn;
        if (!/^[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/i.test(paymentId)
            || typeof rrn !== "string" || !/^[A-Z0-9]{12}$/.test(rrn)) {
            res.status(400).json({error: "INVALID_PAYMENT_REFERENCE"});
            return;
        }
        if (!settings.paymentHistoryUrl || !settings.paymentHistoryToken) {
            res.status(503).json({error: "ATM_HISTORY_NOT_CONFIGURED"});
            return;
        }
        try {
            const target = new URL("/internal/atm/payments", settings.paymentHistoryUrl);
            target.searchParams.set("rrn", rrn);
            target.searchParams.set("limit", "50");
            const upstream = await fetchImpl(target, {
                headers: {Accept: "application/json",
                    Authorization: `Bearer ${settings.paymentHistoryToken}`},
                signal: AbortSignal.timeout(5_000),
            });
            if (!upstream.ok) throw new Error("Payment read unavailable");
            const result = await upstream.json();
            if (result?.source !== "payment_lifecycle" || !Array.isArray(result.payments)
                || !result.payments.some((payment) => payment.paymentId === paymentId
                    && payment.rrn === rrn)) {
                res.status(404).json({error: "PAYMENT_NOT_FOUND"});
                return;
            }
            await recordUserActivity(req.session.user, "ATM_PAYMENT_DETAILS_VIEWED", paymentId);
            res.set("Cache-Control", "no-store");
            res.status(204).end();
        } catch {
            res.status(503).json({error: "ATM_ACCESS_AUDIT_UNAVAILABLE",
                message: "Payment details access could not be verified and audited."});
        }
    });

    app.get("/bff/atm/payments", requirePermission("payment:read"), async (req, res) => {
        if (!settings.paymentHistoryUrl || !settings.paymentHistoryToken) {
            res.status(503).json({error: "ATM_HISTORY_NOT_CONFIGURED",
                message: "ATM payment history is not enabled in this local environment."});
            return;
        }
        const rrn = req.query.rrn;
        if (rrn !== undefined && (typeof rrn !== "string" || !/^[A-Z0-9]{12}$/.test(rrn))) {
            res.status(400).json({error: "INVALID_RRN", message: "A 12-character synthetic RRN is required."});
            return;
        }
        const target = new URL("/internal/atm/payments", settings.paymentHistoryUrl);
        target.searchParams.set("limit", "50");
        if (rrn) target.searchParams.set("rrn", rrn);
        try {
            const upstream = await fetchImpl(target, {
                headers: {Accept: "application/json",
                    Authorization: `Bearer ${settings.paymentHistoryToken}`},
                signal: AbortSignal.timeout(5_000),
            });
            if (!upstream.ok) {
                res.status(503).json({error: "ATM_HISTORY_UNAVAILABLE",
                    message: "Live ATM payment history could not be loaded."});
                return;
            }
            const data = await upstream.json();
            // Do not forward unspecified data fields even from internal services.
            if (data?.source !== "payment_lifecycle" || !Array.isArray(data?.payments)
                || data.payments.length > 50) throw new Error("Invalid payment history response");
            const payments = data.payments.map((payment) => ({
                paymentId: payment.paymentId,
                terminalId: payment.terminalId,
                rrn: payment.rrn,
                stan: payment.stan,
                amountMinor: payment.amountMinor,
                authorizationStatus: payment.authorizationStatus,
                issuerResponseCode: payment.issuerResponseCode,
                dispenseStatus: payment.dispenseStatus,
                reversalStatus: payment.reversalStatus,
                createdAt: payment.createdAt,
                updatedAt: payment.updatedAt,
                fraudEvaluation: payment.fraudEvaluation?.availability === "PERSISTED"
                    && payment.fraudEvaluation?.source === "payment_atm_fraud_evidence"
                    && /^[a-f0-9]{8}-[a-f0-9]{4}-[1-8][a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(payment.fraudEvaluation.correlationId ?? "")
                    && payment.fraudEvaluation.policyVersion === "ATM-V1"
                    && typeof payment.fraudEvaluation.evaluatedAt === "string"
                    && !Number.isNaN(Date.parse(payment.fraudEvaluation.evaluatedAt))
                    && ["APPROVED", "BLOCKED", "UNAVAILABLE"].includes(payment.fraudEvaluation.finalDecision)
                    && Array.isArray(payment.fraudEvaluation.ruleResults)
                    && payment.fraudEvaluation.ruleResults.length <= 3
                    && payment.fraudEvaluation.ruleResults.every((rule) =>
                        ["AMOUNT_THRESHOLD", "TIME_OF_DAY", "COUNTRY_BLOCKLIST"].includes(rule.ruleName)
                        && typeof rule.triggered === "boolean")
                    && new Set(payment.fraudEvaluation.ruleResults.map(({ruleName}) => ruleName)).size === payment.fraudEvaluation.ruleResults.length
                    && (payment.fraudEvaluation.finalDecision !== "APPROVED" ||
                        (payment.fraudEvaluation.ruleResults.length === 3 &&
                         payment.fraudEvaluation.ruleResults.every(({triggered}) => !triggered)))
                    && (payment.fraudEvaluation.finalDecision !== "BLOCKED" ||
                        payment.fraudEvaluation.ruleResults.some(({triggered}) => triggered))
                    ? {
                        availability: "PERSISTED",
                        source: "payment_atm_fraud_evidence",
                        correlationId: payment.fraudEvaluation.correlationId,
                        evaluatedAt: payment.fraudEvaluation.evaluatedAt,
                        policyVersion: payment.fraudEvaluation.policyVersion,
                        finalDecision: payment.fraudEvaluation.finalDecision,
                        ruleResults: payment.fraudEvaluation.ruleResults.map(({ruleName, triggered}) =>
                            ({ruleName, triggered})),
                    }
                    : {availability: "UNAVAILABLE", source: "NO_PERSISTED_ATM_EVIDENCE"},
            }));
            res.set("Cache-Control", "no-store");
            res.json({source: "payment_lifecycle", payments});
        } catch {
            res.status(503).json({error: "ATM_HISTORY_UNAVAILABLE",
                message: "Live ATM payment history is temporarily unavailable."});
        }
    });

    app.get("/bff/evaluations", requirePermission("evaluation:read"), async (req, res) => {
        const query = new URLSearchParams();
        for (const key of ["page", "size", "sort", "decision", "customerId"]) {
            const value = req.query[key];
            if (typeof value === "string" && value.length > 0) query.set(key, value);
        }
        await sendFraudApi(req, res, "/api/v1/evaluations", {query});
    });

    app.get("/bff/evaluations/:id", requirePermission("evaluation:read"), async (req, res) => {
        await sendFraudApi(req, res, `/api/v1/evaluations/${encodeURIComponent(req.params.id)}`);
    });

    app.post("/bff/evaluations/assess", requirePermission("evaluation:submit"), async (req, res) => {
        await sendFraudApi(req, res, "/api/v1/evaluations/assess", {method: "POST", body: req.body});
    });

    app.get("/bff/rules", requirePermission("rule:read"), async (req, res) => {
        await sendFraudApi(req, res, "/api/v1/rules");
    });

    app.get("/bff/rule-configs", requirePermission("rule:propose"), async (req, res) => {
        await sendFraudApi(req, res, "/api/v1/rules/configs");
    });

    app.get("/bff/proposals", requirePermission("rule:propose"), async (req, res) => {
        const query = new URLSearchParams();
        for (const key of ["page", "size", "status"]) {
            const value = req.query[key];
            if (typeof value === "string" && value.length > 0) query.set(key, value);
        }
        await sendFraudApi(req, res, "/api/v1/proposals", {query});
    });

    app.post("/bff/rules/:ruleName/proposals", requireAuditedRulePermission("rule:propose", "RULE_PROPOSAL_CREATE"), async (req, res) => {
        await sendFraudApi(req, res, `/api/v1/rules/${encodeURIComponent(req.params.ruleName)}/proposals`, {
            method: "POST",
            body: req.body,
            actor: {id: req.session.user.sub, roles: req.session.user.roles},
        });
    });

    app.post("/bff/proposals/:proposalId/approve", requireAuditedRulePermission("rule:approve", "RULE_PROPOSAL_APPROVE"), async (req, res) => {
        await sendFraudApi(req, res, `/api/v1/proposals/${encodeURIComponent(req.params.proposalId)}/approve`, {
            method: "POST",
            body: {},
            actor: {id: req.session.user.sub, roles: req.session.user.roles},
        });
    });

    app.post("/bff/proposals/:proposalId/reject", requireAuditedRulePermission("rule:approve", "RULE_PROPOSAL_REJECT"), async (req, res) => {
        await sendFraudApi(req, res, `/api/v1/proposals/${encodeURIComponent(req.params.proposalId)}/reject`, {
            method: "POST",
            body: req.body ?? {},
            actor: {id: req.session.user.sub, roles: req.session.user.roles},
        });
    });

    app.get("/bff/audit-events", requirePermission("audit:read"), async (req, res) => {
        const query = new URLSearchParams();
        for (const key of ["page", "size"]) {
            const value = req.query[key];
            if (typeof value === "string" && value.length > 0) query.set(key, value);
        }
        await sendFraudApi(req, res, "/api/v1/audit-events", {query});
    });

    if (staticDirectory && existsSync(staticDirectory)) {
        app.use(express.static(staticDirectory, {index: false, maxAge: isProduction ? "1h" : 0}));
        app.use((req, res, next) => {
            if (req.method === "GET" && req.accepts("html")) {
                res.sendFile(path.join(staticDirectory, "index.html"));
                return;
            }
            next();
        });
    }

    app.use((error, req, res, _next) => {
        console.error("BFF request failed", {
            method: req.method,
            path: req.path,
            error: error instanceof Error ? error.message : "unknown error",
        });
        if (res.headersSent) return;
        res.status(502).json({error: "UPSTREAM_FAILURE", message: "The requested service is temporarily unavailable."});
    });

    return app;
}

async function start() {
    dotenv.config({path: process.env.ENV_FILE ?? ".env.local"});
    const port = Number(process.env.PORT ?? 3001);
    const isProduction = process.env.NODE_ENV === "production";
    const settings = {
        apiBaseUrl: new URL(required("API_BASE_URL")),
        apiKey: required("API_KEY_RISK_MANAGEMENT"),
        actorAssertionSecret: required("ACTOR_ASSERTION_SECRET"),
        paymentHistoryUrl: process.env.PAYMENT_HISTORY_API_URL
            ? new URL(process.env.PAYMENT_HISTORY_API_URL) : null,
        paymentHistoryToken: process.env.PAYMENT_HISTORY_API_TOKEN || null,
        clientId: required("OIDC_CLIENT_ID"),
        clientSecret: required("OIDC_CLIENT_SECRET"),
        issuer: new URL(required("OIDC_ISSUER")),
        internalOidcOrigin: process.env.OIDC_INTERNAL_ORIGIN
            ? new URL(process.env.OIDC_INTERNAL_ORIGIN)
            : undefined,
        logoutRedirectUri: required("OIDC_LOGOUT_REDIRECT_URI"),
        publicOrigin: new URL(required("PUBLIC_ORIGIN")),
        redirectUri: required("OIDC_REDIRECT_URI"),
        sessionSecret: required("SESSION_SECRET"),
        redisUrl: required("REDIS_URL"),
    };

    if (settings.sessionSecret.length < 32) {
        throw new Error("SESSION_SECRET must contain at least 32 characters.");
    }
    if (settings.publicOrigin.protocol !== "https:" && isProduction) {
        throw new Error("PUBLIC_ORIGIN must use HTTPS in production.");
    }
    const discoveryOptions = createOidcDiscoveryOptions(
        settings.issuer,
        isProduction,
        settings.internalOidcOrigin,
    );

    const redisClient = createClient({url: settings.redisUrl});
    redisClient.on("error", (error) => console.error("Session store connection error", error));
    await redisClient.connect();

    const oidcClient = await oidc.discovery(
        settings.issuer,
        settings.clientId,
        settings.clientSecret,
        undefined,
        discoveryOptions,
    );
    const currentFile = fileURLToPath(import.meta.url);
    const app = createApp({
        settings,
        oidcClient,
        sessionMiddleware: session({
            name: "fraudops.sid",
            store: new RedisStore({client: redisClient, prefix: "fraudops:sess:"}),
            secret: settings.sessionSecret,
            resave: false,
            saveUninitialized: false,
            cookie: {
                httpOnly: true,
                secure: isProduction,
                sameSite: "lax",
                maxAge: 8 * 60 * 60 * 1000,
            },
        }),
        staticDirectory: path.resolve(path.dirname(currentFile), "../dist"),
        isProduction,
    });

    app.listen(port, "0.0.0.0", () => {
        console.log(`Fraud Operations BFF listening on port ${port}`);
    });
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
    await start();
}
